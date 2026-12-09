package com.hyper.onestep.feature.embedding;

import android.app.BroadcastOptions;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Process;
import android.os.RemoteException;
import android.os.SystemClock;
import android.os.UserHandle;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewTreeObserver;

import com.hyper.onestep.feature.logging.HookTrialProfiles;
import com.hyper.onestep.feature.logging.WorkspaceDiagnostics;
import com.hyper.onestep.feature.tasks.IWorkspaceRecentsCallback;
import com.hyper.onestep.feature.tasks.IWorkspaceWindowClient;
import com.hyper.onestep.feature.tasks.IWorkspaceWindowControl;
import com.hyper.onestep.feature.tasks.WorkspaceRunningTask;
import com.hyper.onestep.feature.tasks.WorkspaceTaskHistoryEntry;
import com.hyper.onestep.feature.tasks.WorkspaceWindowProtocol;
import com.hyper.onestep.model.LauncherApp;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** Sends one set of screen-space slot frames for each Van layout or animation frame. */
public final class WorkspaceTaskClient implements AutoCloseable {
    private static final String TAG = "VanStepNativeWindow";
    private static final int CONNECT_RETRY_MS = 500;
    private static final int MAX_CONNECTION_ATTEMPTS = 20;
    private final Context context;
    private final int hostTaskId;
    private final View root;
    private final Runnable stateChanged;
    private final Consumer<WorkspaceTaskHost> taskReady;
    private final Consumer<WorkspaceTaskHost> taskEnded;
    private final Runnable tasksReturnedOnReload;
    private final Consumer<WorkspaceTaskHost> systemHome;
    private final Consumer<WorkspaceTaskHost> directFocus;
    private final Runnable edgeBack;
    private final Consumer<NavigationPlacement> navigationTaskPlaced;
    private final Consumer<DesktopLaunch> desktopLaunch;
    private final Map<String, DesktopLaunchTicket> desktopLaunchTickets = new HashMap<>();
    private final BooleanSupplier animationRunning;
    private final IntSupplier mainSlot;
    private final IntSupplier activeMainSlot;
    private final IntSupplier ownedPinnedSlot;
    private final Supplier<Rect> launchCanvas;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final WorkspaceTaskHost[] tasks = new WorkspaceTaskHost[WorkspaceWindowProtocol.MAX_TASKS];
    private final Runnable connectRetry = this::connect;
    private final Runnable returnTimeout = () -> finishReturn(this.returnRequest, false);
    private final Runnable animationFrame = () -> publish(false);
    private final Runnable refreshTaskState = this::refreshTaskState;
    private final ViewTreeObserver.OnPreDrawListener presentation = this::presentSlots;
    private final int[] rootLocation = new int[2];
    private volatile IWorkspaceWindowControl control;
    private IBinder.DeathRecipient controlDeath;
    private boolean parkedReattachment;
    private boolean pinnedWindowSupported;
    private int pinnedAspectSlot = WorkspaceWindowProtocol.NO_TASK;
    private long pinnedAspectRequest;
    private float pinnedAspectRatio;
    private Runnable pinnedAspectChanged;
    private int connectionAttempts;
    private long connectionStartedAt;
    private long nextRequest;
    private long returnRequest;
    private Consumer<Boolean> returnResult;
    private FrameSet lastFrame = new FrameSet();
    private ExistingTaskExchange pendingExchange;
    private FrameSet nextFrame = new FrameSet();
    private boolean navigationActive;
    private boolean allWindowsTouch;
    private boolean preserveTaskCanvas;
    private boolean dockPresentation;
    private boolean windowImeEnabled;
    private boolean closed;
    private boolean taskStateRefreshQueued;
    private List<WorkspaceTaskHistoryEntry> history = List.of();

    private final IWorkspaceWindowClient callback = new IWorkspaceWindowClient.Stub() {
        @Override public void onConnected(IWorkspaceWindowControl channel, List<WorkspaceTaskHistoryEntry> history) {
            if (fromSystem() && channel != null) handler.post(() -> connected(channel, history));
        }

        @Override public void onBackendReloading(IWorkspaceWindowControl channel) {
            if (fromSystem() && channel != null) handler.post(() -> disconnected(channel, true));
        }

        @Override public void onTasksReturned(long operation, boolean success,
                                              List<WorkspaceTaskHistoryEntry> history) {
            if (!fromSystem()) return;
            handler.post(() -> {
                if (success && operation != 0 && operation == returnRequest) {
                    WorkspaceTaskClient.this.history = List.copyOf(history);
                }
                finishReturn(operation, success);
            });
        }

        @Override public void onTaskState(int slot, long request, int taskId, String error) {
            if (!fromSystem()) return;
            handler.post(() -> {
                WorkspaceTaskHost host = find(slot, request);
                if (host == null) return;
                boolean adopting = host.isAdopting();
                boolean hadTask = host.hasTask();
                host.onTaskState(taskId, error);
                if (!adopting) {
                    if (!hadTask && host.hasTask()) taskReady.accept(host);
                    else if (!host.hasTask() && (hadTask || error != null)) taskEnded.accept(host);
                }
                queueTaskStateRefresh();
            });
        }

        @Override public void onLaunchProfileResolved(int slot, long request, UserHandle user) {
            if (!fromSystem() || user == null) return;
            handler.post(() -> {
                WorkspaceTaskHost task = find(slot, request);
                if (task != null) task.setResolvedLaunchProfile(user);
            });
        }

        @Override public void onDesktopLaunch(IWorkspaceWindowControl channel, ComponentName component,
                                             UserHandle user, IBinder ticket) {
            if (!fromSystem() || component == null || user == null || ticket == null) return;
            handler.post(() -> {
                if (navigationActive && returnRequest == 0 && sameChannel(control, channel)) {
                    desktopLaunchTickets.put(component.flattenToString() + "@" + user.hashCode(),
                            new DesktopLaunchTicket(ticket, false));
                    desktopLaunch.accept(new DesktopLaunch(component, user, WorkspaceWindowProtocol.NO_TASK));
                }
            });
        }

        @Override public void onDesktopTaskLaunched(IWorkspaceWindowControl channel, ComponentName component,
                                                   UserHandle user, IBinder ticket, int taskId) {
            if (!fromSystem() || taskId < 0 || (ticket != null && (component == null || user == null))) return;
            handler.post(() -> {
                if (!navigationActive || returnRequest != 0 || !sameChannel(control, channel)) return;
                if (ticket != null) {
                    desktopLaunchTickets.put(component.flattenToString() + "@" + user.hashCode(),
                            new DesktopLaunchTicket(ticket, true));
                }
                desktopLaunch.accept(new DesktopLaunch(component, user, taskId));
            });
        }

        @Override public void onSystemHome(IWorkspaceWindowControl channel, int slot, long request) {
            if (fromSystem()) handler.post(() -> {
                if (!navigationActive || !sameChannel(control, channel)) return;
                WorkspaceTaskHost target = find(slot, request);
                if (slot < 0 || target != null) systemHome.accept(target);
            });
        }

        @Override public void onEdgeBack(IWorkspaceWindowControl channel) {
            if (fromSystem()) handler.post(() -> {
                if (navigationActive && returnRequest == 0 && sameChannel(control, channel)) edgeBack.run();
            });
        }

        @Override public void onDirectFocusChanged(IWorkspaceWindowControl channel, int slot, long request) {
            if (fromSystem()) handler.post(() -> {
                if (!navigationActive || returnRequest != 0 || !sameChannel(control, channel)) return;
                WorkspaceTaskHost target = find(slot, request);
                if (target == null) return;
                int pin = ownedPinnedSlot.getAsInt();
                if (allWindowsTouch || (pin >= 0
                        && (target.layoutSlot() == pin || target.layoutSlot() == activeMainSlot.getAsInt()))) {
                    directFocus.accept(target);
                }
            });
        }

        @Override public void onPinnedContentAspectRatio(IWorkspaceWindowControl channel, int slot,
                                                          long request, float ratio) {
            if (!fromSystem() || !Float.isFinite(ratio) || ratio <= 0f) return;
            handler.post(() -> {
                if (!navigationActive || returnRequest != 0 || !sameChannel(control, channel)) return;
                WorkspaceTaskHost target = find(slot, request);
                if (target == null || target.layoutSlot() != ownedPinnedSlot.getAsInt()) return;
                if (slot == pinnedAspectSlot && request == pinnedAspectRequest && ratio == pinnedAspectRatio) return;
                pinnedAspectSlot = slot;
                pinnedAspectRequest = request;
                pinnedAspectRatio = ratio;
                if (pinnedAspectChanged != null) pinnedAspectChanged.run();
            });
        }

        @Override public void onNavigationTaskPlaced(IWorkspaceWindowControl channel, int target, long targetRequest,
                                                     int source, long sourceRequest, WorkspaceTaskHistoryEntry task,
                                                     boolean home) {
            if (!fromSystem() || task == null) return;
            handler.post(() -> {
                if (!navigationActive || !sameChannel(control, channel)) return;
                WorkspaceTaskHost previousHost = find(source, sourceRequest);
                if (previousHost != null) {
                    tasks[source] = null;
                    previousHost.detachAfterNavigationMove();
                }
                navigationTaskPlaced.accept(new NavigationPlacement(
                        find(target, targetRequest), previousHost, task, home));
            });
        }

        @Override public void onSideMotion(int slot, long request, MotionEvent event) {
            if (!fromSystem() || event == null) return;
            handler.post(() -> {
                try {
                    WorkspaceTaskHost host = find(slot, request);
                    if (host == null || !root.isShown()) return;
                    root.getLocationOnScreen(rootLocation);
                    event.offsetLocation(event.getRawX() - event.getX() - rootLocation[0],
                            event.getRawY() - event.getY() - rootLocation[1]);
                    root.dispatchTouchEvent(event);
                } finally {
                    event.recycle();
                }
            });
        }
    };

    public WorkspaceTaskClient(Context context, int hostTaskId, View root, Runnable stateChanged,
                               Consumer<WorkspaceTaskHost> taskReady, Consumer<WorkspaceTaskHost> taskEnded,
                               Runnable tasksReturnedOnReload, Consumer<WorkspaceTaskHost> systemHome,
                               Consumer<WorkspaceTaskHost> directFocus,
                               Runnable edgeBack,
                               Consumer<NavigationPlacement> navigationTaskPlaced,
                               Consumer<DesktopLaunch> desktopLaunch,
                               BooleanSupplier animationRunning, IntSupplier mainSlot, IntSupplier activeMainSlot,
                               IntSupplier ownedPinnedSlot,
                               Supplier<Rect> launchCanvas) {
        this.context = context;
        this.hostTaskId = hostTaskId;
        this.root = root;
        this.stateChanged = stateChanged;
        this.taskReady = taskReady;
        this.taskEnded = taskEnded;
        this.tasksReturnedOnReload = tasksReturnedOnReload;
        this.systemHome = systemHome;
        this.directFocus = directFocus;
        this.edgeBack = edgeBack;
        this.navigationTaskPlaced = navigationTaskPlaced;
        this.desktopLaunch = desktopLaunch;
        this.animationRunning = animationRunning;
        this.mainSlot = mainSlot;
        this.activeMainSlot = activeMainSlot;
        this.ownedPinnedSlot = ownedPinnedSlot;
        this.launchCanvas = launchCanvas;
        root.getViewTreeObserver().addOnPreDrawListener(presentation);
        connect();
    }

    private static boolean fromSystem() { return Binder.getCallingUid() == Process.SYSTEM_UID; }

    private void connect() {
        if (closed || control != null) return;
        boolean legacy = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE;
        String transport = legacy ? "provider" : "broadcast";
        if (connectionAttempts == 0) {
            connectionStartedAt = SystemClock.elapsedRealtime();
            logConnection("connect_started", "transport=" + transport + " sdk=" + Build.VERSION.SDK_INT);
            Log.i(TAG, "Connecting workspace host #" + hostTaskId + " via " + transport
                    + " on SDK " + Build.VERSION.SDK_INT);
        }
        if (connectionAttempts >= MAX_CONNECTION_ATTEMPTS) {
            logConnection("connect_timed_out", "transport=" + transport);
            Log.w(TAG, "Workspace handshake timed out for host #" + hostTaskId + " via " + transport);
            stateChanged.run();
            return;
        }
        connectionAttempts++;
        if (!legacy) {
            Bundle extras = new Bundle();
            extras.putBinder(WorkspaceWindowProtocol.CLIENT, callback.asBinder());
            extras.putInt(WorkspaceWindowProtocol.HOST_TASK, hostTaskId);
            BroadcastOptions options = BroadcastOptions.makeBasic().setShareIdentityEnabled(true);
            context.sendBroadcast(new Intent(WorkspaceWindowProtocol.CONNECT).setPackage("android")
                    .addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY).putExtras(extras), null, options.toBundle());
        } else {
            WorkspaceHostedTaskProvider.requestLegacyConnection(context, hostTaskId, callback.asBinder());
        }
        handler.postDelayed(connectRetry, CONNECT_RETRY_MS);
    }

    private void logConnection(String stage, String detail) {
        WorkspaceDiagnostics.startup("app", stage, "host=" + hostTaskId + " attempts=" + connectionAttempts
                + " durationMs=" + (SystemClock.elapsedRealtime() - connectionStartedAt) + " " + detail);
    }

    public void retryIfDisconnected() {
        if (!closed && control == null && !handler.hasCallbacks(connectRetry)) {
            connectionAttempts = 0;
            connect();
        }
    }

    private void connected(IWorkspaceWindowControl channel, List<WorkspaceTaskHistoryEntry> history) {
        if (Build.VERSION.SDK_INT < 34) WorkspaceHostedTaskProvider.clearLegacyConnection(callback.asBinder());
        if (closed) {
            send(channel, IWorkspaceWindowControl::close);
            return;
        }
        if (sameChannel(control, channel)) return;
        clearControl();
        IBinder.DeathRecipient death = () -> handler.post(() -> disconnected(channel, false));
        try {
            channel.asBinder().linkToDeath(death, 0);
        } catch (RemoteException e) {
            logConnection("connect_channel_lost", "callback=received");
            Log.w(TAG, "Workspace channel closed during connection", e);
            return;
        }
        control = channel;
        controlDeath = death;
        try {
            parkedReattachment = channel.supportsParkedReattachment();
        } catch (RemoteException | RuntimeException ignored) {
            // Older loaded backends can restore a task once its slot is visible.
        }
        try {
            pinnedWindowSupported = channel.supportsPinnedWindow();
        } catch (RemoteException | RuntimeException ignored) {
            // Keep using the original placement command with older loaded backends.
        }
        this.history = List.copyOf(history);
        handler.removeCallbacks(connectRetry);
        if (preserveTaskCanvas) send(channel, remote -> remote.setPreserveTaskCanvas(true));
        if (dockPresentation) send(channel, remote -> remote.setDockPresentation(true));
        if (allWindowsTouch) send(channel, remote -> remote.setAllWindowsTouch(true));
        if (windowImeEnabled) send(channel, remote -> remote.setWindowImeEnabled(true));
        if (navigationActive) send(channel, remote -> remote.setNavigationActive(true));
        logConnection("connect_confirmed", "callback=accepted");
        Log.i(TAG, "Native workspace connected for host #" + hostTaskId);
        HookTrialProfiles.restore(context);
        stateChanged.run();
        root.invalidate();
    }

    private void disconnected(IWorkspaceWindowControl channel, boolean restored) {
        if (!sameChannel(control, channel)) return;
        clearControl();
        boolean pendingReturn = returnRequest != 0;
        if (pendingReturn) finishReturn(returnRequest, restored);
        for (WorkspaceTaskHost task : tasks.clone()) {
            if (task != null) task.onTaskState(WorkspaceWindowProtocol.NO_TASK, restored ? null : "Xposed 窗口服务已断开");
        }
        if (restored && !pendingReturn) tasksReturnedOnReload.run();
        stateChanged.run();
        root.requestLayout();
        retryIfDisconnected();
    }

    private static boolean sameChannel(IWorkspaceWindowControl first, IWorkspaceWindowControl second) {
        return first != null && second != null && first.asBinder().equals(second.asBinder());
    }

    private void clearControl() {
        if (control != null && controlDeath != null) control.asBinder().unlinkToDeath(controlDeath, 0);
        controlDeath = null;
        control = null;
        parkedReattachment = false;
        pinnedWindowSupported = false;
        boolean hadPinnedAspect = pinnedAspectRatio > 0f;
        pinnedAspectRatio = 0f;
        pinnedAspectSlot = WorkspaceWindowProtocol.NO_TASK;
        pinnedAspectRequest = 0L;
        if (!closed && hadPinnedAspect && pinnedAspectChanged != null) pinnedAspectChanged.run();
        desktopLaunchTickets.clear();
        pendingExchange = null;
        lastFrame.count = 0;
    }

    private void queueTaskStateRefresh() {
        if (taskStateRefreshQueued) return;
        taskStateRefreshQueued = true;
        handler.postDelayed(refreshTaskState, 16L);
    }

    private void refreshTaskState() {
        taskStateRefreshQueued = false;
        if (closed) return;
        stateChanged.run();
        root.requestLayout();
    }

    Rect launchCanvas(Rect fallback) {
        Rect canvas = launchCanvas.get();
        return canvas == null || canvas.isEmpty() ? fallback : canvas;
    }

    public boolean isConnected() {
        return control != null;
    }

    public List<WorkspaceRunningTask> runningTasks() {
        IWorkspaceWindowControl channel = control;
        if (channel == null) return null;
        try {
            return channel.getRunningTasks();
        } catch (RemoteException | RuntimeException failure) {
            return null;
        }
    }

    public android.graphics.Bitmap captureDockPreview(LauncherApp app, int preferredTaskId) {
        IWorkspaceWindowControl channel = control;
        if (channel == null || app == null) return null;
        try (android.hardware.HardwareBuffer buffer =
                     channel.captureDockPreview(app.componentName, app.userId(), preferredTaskId)) {
            return buffer == null ? null : android.graphics.Bitmap.wrapHardwareBuffer(buffer, null);
        } catch (RemoteException | RuntimeException failure) {
            return null;
        }
    }

    public int dismissDockTask(LauncherApp app, int preferredTaskId, boolean forceStop) {
        IWorkspaceWindowControl channel = control;
        if (channel == null) return WorkspaceWindowProtocol.NO_TASK;
        try {
            return channel.dismissDockTask(app.componentName, app.userId(), preferredTaskId, forceStop);
        } catch (RemoteException | RuntimeException failure) {
            WorkspaceDiagnostics.info("dock_dismiss", "stage=client_error type="
                    + failure.getClass().getSimpleName());
            return WorkspaceWindowProtocol.NO_TASK;
        }
    }

    public record DesktopLaunch(ComponentName component, UserHandle user, int taskId) {}

    public record NavigationPlacement(WorkspaceTaskHost target, WorkspaceTaskHost source,
                                      WorkspaceTaskHistoryEntry task, boolean home) {}

    private record DesktopLaunchTicket(IBinder binder, boolean started) {}

    public boolean hasStartedDesktopLaunch(LauncherApp app) {
        DesktopLaunchTicket ticket = desktopLaunchTickets.get(app.instanceKey());
        return ticket != null && ticket.started();
    }

    boolean hasDesktopLaunch(LauncherApp app) {
        return desktopLaunchTickets.containsKey(app.instanceKey());
    }

    public void discardDesktopLaunch(LauncherApp app) {
        desktopLaunchTickets.remove(app.instanceKey());
    }

    IBinder takeDesktopLaunch(LauncherApp app) {
        DesktopLaunchTicket ticket = desktopLaunchTickets.remove(app.instanceKey());
        return ticket == null ? null : ticket.binder();
    }

    int reserve(WorkspaceTaskHost task) {
        for (int i = 0; i < tasks.length; i++) {
            if (tasks[i] == null) {
                tasks[i] = task;
                root.invalidate();
                return i;
            }
        }
        return -1;
    }

    long newRequest() { return ++nextRequest; }

    private WorkspaceTaskHost find(int slot, long request) {
        if (closed || slot < 0 || slot >= tasks.length) return null;
        WorkspaceTaskHost host = tasks[slot];
        return host != null && host.requestId() == request ? host : null;
    }

    void forget(int index, WorkspaceTaskHost host, long request, boolean dismiss) {
        if (index < 0 || tasks[index] != host) return;
        tasks[index] = null;
        if (request != 0L) send(channel -> channel.release(index, request, dismiss));
        root.requestLayout();
    }

    boolean send(Command command) { return control != null && send(control, command); }

    private boolean send(IWorkspaceWindowControl channel, Command command) {
        try {
            command.run(channel);
            return true;
        } catch (RemoteException | RuntimeException e) {
            Log.w(TAG, "Workspace command failed", e);
            return false;
        }
    }

    public void setNavigationActive(boolean active) {
        if (closed || navigationActive == active) return;
        navigationActive = active;
        if (!active) {
            desktopLaunchTickets.clear();
            pendingExchange = null;
        }
        send(remote -> remote.setNavigationActive(active));
    }

    public void setAllWindowsTouch(boolean enabled) {
        if (closed || allWindowsTouch == enabled) return;
        allWindowsTouch = enabled;
        send(remote -> remote.setAllWindowsTouch(enabled));
    }

    public void setDockPresentation(boolean enabled) {
        if (closed || dockPresentation == enabled) return;
        dockPresentation = enabled;
        send(remote -> remote.setDockPresentation(enabled));
        lastFrame.count = 0;
    }

    public void deferCanvasForPinnedResize() {
        if (!closed && pinnedWindowSupported) send(IWorkspaceWindowControl::deferCanvasForPinnedResize);
    }

    public void setPreserveTaskCanvas(boolean enabled) {
        if (closed || preserveTaskCanvas == enabled) return;
        preserveTaskCanvas = enabled;
        send(remote -> remote.setPreserveTaskCanvas(enabled));
        lastFrame.count = 0;
        invalidateLayout();
    }

    public void setWindowImeEnabled(boolean enabled) {
        if (closed || windowImeEnabled == enabled) return;
        windowImeEnabled = enabled;
        send(remote -> remote.setWindowImeEnabled(enabled));
    }

    boolean dispatchNavigation(String method, Bundle extras) {
        IWorkspaceWindowControl channel = control;
        if (channel == null) return false;
        IBinder request = extras == null ? null : extras.getBinder(WorkspaceWindowProtocol.RECENTS_REQUEST);
        try {
            return switch (method) {
                case WorkspaceWindowProtocol.OWNS_BOTTOM_GESTURE -> channel.ownsBottomGesture();
                case WorkspaceWindowProtocol.OWNS_EDGE_BACK_GESTURE -> {
                    if (extras == null) yield channel.ownsEdgeBackGesture();
                    float x = extras.getFloat(WorkspaceWindowProtocol.EDGE_BACK_X, -1f);
                    float y = extras.getFloat(WorkspaceWindowProtocol.EDGE_BACK_Y, -1f);
                    long downTime = extras.getLong(WorkspaceWindowProtocol.EDGE_BACK_DOWN_TIME, -1L);
                    if (x >= 0f && y >= 0f) {
                        try {
                            yield channel.ownsEdgeBackGestureAt(x, y, downTime);
                        } catch (RemoteException olderHook) {
                            // An app update can precede a system_server hot reload.
                            if (isInputMethodTouch(x, y)) yield false;
                        }
                    }
                    yield downTime >= 0 ? channel.holdEdgeBackGesture(downTime) : channel.ownsEdgeBackGesture();
                }
                case WorkspaceWindowProtocol.COMMIT_HOME -> channel.dispatchHome();
                case WorkspaceWindowProtocol.COMMIT_RECENTS -> request != null && channel.dispatchRecents(
                        IWorkspaceRecentsCallback.Stub.asInterface(request));
                case WorkspaceWindowProtocol.SELECT_RECENTS_TASK -> request != null && channel.selectRecentTask(
                        request, extras.getInt(WorkspaceWindowProtocol.SELECTED_TASK_ID, WorkspaceWindowProtocol.NO_TASK));
                case WorkspaceWindowProtocol.PRESENT_RECENTS -> {
                    if (request == null) yield false;
                    channel.presentRecents(request);
                    yield true;
                }
                case WorkspaceWindowProtocol.FINISH_RECENTS -> {
                    if (request == null) yield false;
                    channel.finishRecents(request);
                    yield true;
                }
                default -> false;
            };
        } catch (RemoteException failure) {
            Log.w(TAG, "Cannot dispatch workspace navigation: " + method, failure);
            return false;
        }
    }

    public boolean isInputMethodTouch(float x, float y) {
        IWorkspaceWindowControl channel = control;
        if (channel == null) return false;
        try {
            return channel.isInputMethodTouch(x, y);
        } catch (RemoteException | RuntimeException failure) {
            Log.w(TAG, "Cannot check input method touch region", failure);
            return false;
        }
    }

    boolean ownsDesktopLaunch(int uid, int taskId) {
        IWorkspaceWindowControl channel = control;
        if (channel == null) return false;
        try {
            return channel.ownsDesktopLaunch(uid, taskId);
        } catch (RemoteException | RuntimeException failure) {
            return false;
        }
    }

    public boolean keepsWorkspaceOnStop() {
        IWorkspaceWindowControl channel = control;
        if (channel == null) return false;
        try {
            return channel.keepsWorkspaceOnStop();
        } catch (RemoteException failure) {
            Log.w(TAG, "Cannot check workspace visibility during Recents", failure);
            return false;
        }
    }

    public void dispatchBack() {
        if (!closed && returnRequest == 0) send(IWorkspaceWindowControl::dispatchBack);
    }

    public void focusWorkspaceSettings() {
        if (!closed && navigationActive && returnRequest == 0) send(IWorkspaceWindowControl::focusWorkspaceSettings);
    }

    public boolean isConnecting() { return control == null && handler.hasCallbacks(connectRetry); }

    public int historySize() { return history.size(); }

    public List<WorkspaceTaskHistoryEntry> takeHistory() {
        List<WorkspaceTaskHistoryEntry> snapshot = history;
        history = List.of();
        return snapshot;
    }

    public void setFullscreenExitTarget(EmbeddedAppHost focusedHost) {
        for (int slot = 0; slot < tasks.length; slot++) {
            WorkspaceTaskHost task = tasks[slot];
            if (task != null && task == focusedHost && task.hasTask()) {
                int target = slot;
                send(channel -> channel.setFullscreenExitTarget(target, task.requestId()));
                return;
            }
        }
        send(channel -> channel.setFullscreenExitTarget(-1, 0L));
    }

    public void returnTasks(EmbeddedAppHost focusedHost, List<Integer> layoutOrder, int pinnedSlot,
                            Consumer<Boolean> result) {
        if (closed || returnRequest != 0) {
            result.accept(false);
            return;
        }
        int protocolSlot = -1;
        long request = 0;
        int length = 0;
        int[] positions = new int[tasks.length];
        Arrays.fill(positions, -1);
        long[] requests = new long[tasks.length];
        for (int slot = 0; slot < tasks.length; slot++) {
            WorkspaceTaskHost task = tasks[slot];
            if (task == null || task.requestId() == 0) continue;
            length = slot + 1;
            positions[slot] = task.layoutSlot() == pinnedSlot
                    ? WorkspaceWindowProtocol.PINNED_HISTORY_POSITION : layoutOrder.indexOf(task.layoutSlot());
            requests[slot] = task.requestId();
            if (task == focusedHost) {
                protocolSlot = slot;
                request = task.requestId();
            }
        }
        if (length == 0 && !isConnected()) {
            result.accept(true);
            return;
        }
        long operation = newRequest();
        int focus = protocolSlot;
        long focusRequest = request;
        returnRequest = operation;
        returnResult = result;
        desktopLaunchTickets.clear();
        int wireLength = Math.max(length, WorkspaceWindowProtocol.NORMAL_TASK_CAPACITY);
        int[] wirePositions = Arrays.copyOf(positions, wireLength);
        long[] wireRequests = Arrays.copyOf(requests, wireLength);
        if (send(channel -> channel.returnTasks(operation, focus, focusRequest, wirePositions, wireRequests))) {
            handler.postDelayed(returnTimeout, 12_000L);
        } else {
            finishReturn(operation, false);
        }
    }

    private void finishReturn(long operation, boolean success) {
        if (operation != returnRequest || operation == 0) return;
        handler.removeCallbacks(returnTimeout);
        Consumer<Boolean> result = returnResult;
        returnResult = null;
        returnRequest = 0;
        if (!closed && result != null) result.accept(success);
    }

    public void settle() { invalidateLayout(); }
    void invalidateLayout() { root.invalidate(); }

    void flushAnimationFrame() {
        if (!handler.hasCallbacks(animationFrame)) return;
        handler.removeCallbacks(animationFrame);
        publish(false);
    }

    void scheduleAnimationFrame() {
        if (!closed && !handler.hasCallbacks(animationFrame)) handler.post(animationFrame);
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        if (Build.VERSION.SDK_INT < 34) WorkspaceHostedTaskProvider.clearLegacyConnection(callback.asBinder());
        handler.removeCallbacksAndMessages(null);
        ViewTreeObserver observer = root.getViewTreeObserver();
        if (observer.isAlive()) observer.removeOnPreDrawListener(presentation);
        send(IWorkspaceWindowControl::close);
        clearControl();
    }

    private boolean presentSlots() {
        if (closed || animationRunning.getAsBoolean()) return true;
        List<Reattachment> reattachments = null;
        for (WorkspaceTaskHost task : tasks) {
            if (task == null) continue;
            Reattachment entry = returnRequest == 0 ? task.pendingReattachment() : null;
            if (entry != null) {
                if (reattachments == null) reattachments = new ArrayList<>();
                reattachments.add(entry);
            } else {
                task.tryLaunch();
            }
        }
        if (reattachments != null) submitReattachments(reattachments);
        publish(true);
        return true;
    }

    record Reattachment(int slot, long request, int taskId, Rect frame) {}

    boolean canParkReattachment() {
        return supportsParkedReattachment() && navigationActive && returnRequest == 0;
    }

    public boolean supportsParkedReattachment() { return control != null && parkedReattachment; }

    public boolean supportsPinnedWindow() { return control != null && pinnedWindowSupported; }

    /** Resolved source width/height in the top page's orientation, or zero until the backend reports. */
    public float pinnedContentAspectRatio() {
        if (control == null || pinnedAspectRatio <= 0f) return 0f;
        WorkspaceTaskHost owner = find(pinnedAspectSlot, pinnedAspectRequest);
        return owner == null || !owner.hasTask() || owner.layoutSlot() != ownedPinnedSlot.getAsInt()
                ? 0f : pinnedAspectRatio;
    }

    /** Main-thread listener for optional system_server aspect updates. */
    public void setPinnedContentAspectRatioListener(Runnable listener) {
        pinnedAspectChanged = listener;
    }

    private void submitReattachments(List<Reattachment> entries) {
        int count = entries.size();
        boolean submitted = false;
        if (count > 1) {
            int[] slots = new int[count];
            long[] requests = new long[count];
            int[] taskIds = new int[count];
            List<Rect> frames = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                Reattachment entry = entries.get(i);
                slots[i] = entry.slot();
                requests[i] = entry.request();
                taskIds[i] = entry.taskId();
                frames.add(entry.frame());
            }
            IWorkspaceWindowControl channel = control;
            if (channel != null) {
                try {
                    // The reply only acknowledges enqueueing. An older backend can use single-slot requests.
                    submitted = channel.reattachBatch(slots, requests, taskIds, frames);
                } catch (RemoteException | RuntimeException failure) {
                    Log.d(TAG, "Workspace batch unavailable, restoring slots individually", failure);
                }
            }
        }
        for (Reattachment entry : entries) {
            if (submitted || send(channel -> channel.reattach(
                    entry.slot(), entry.request(), entry.taskId(), entry.frame()))) {
                tasks[entry.slot()].onReattachSubmitted(entry.request());
            }
        }
    }

    record ExistingTaskExchange(WorkspaceTaskHost outgoing, long outgoingRequest, Rect outgoingStart,
                                WorkspaceTaskHost incoming, long incomingRequest, Rect incomingStart) {}

    public void beginExistingTaskExchange(EmbeddedAppHost outgoingHost, EmbeddedAppHost incomingHost) {
        pendingExchange = null;
        if (!(outgoingHost instanceof WorkspaceTaskHost outgoing)
                || !(incomingHost instanceof WorkspaceTaskHost incoming)
                || !outgoing.hasTask() || !incoming.hasTask() || outgoing == incoming) return;
        Rect outgoingFrame = new Rect(), incomingFrame = new Rect();
        outgoing.readFrame(true, outgoingFrame);
        incoming.readFrame(true, incomingFrame);
        if (outgoingFrame.isEmpty() || incomingFrame.isEmpty()) return;
        pendingExchange = new ExistingTaskExchange(outgoing, outgoing.requestId(), outgoingFrame,
                incoming, incoming.requestId(), incomingFrame);
    }

    private void preserveExchangeCanvases(FrameSet frame) {
        ExistingTaskExchange swap = pendingExchange;
        if (swap == null || !frame.settled) return;
        if (swap.outgoing().requestId() != swap.outgoingRequest() || swap.incoming().requestId() != swap.incomingRequest()
                || swap.incoming().layoutSlot() != activeMainSlot.getAsInt()) {
            pendingExchange = null;
            return;
        }
        int outgoing = -1, incoming = -1;
        for (int i = 0; i < frame.count; i++) {
            if (tasks[frame.slots[i]] == swap.outgoing()) outgoing = i;
            if (tasks[frame.slots[i]] == swap.incoming()) incoming = i;
        }
        if (outgoing < 0 || incoming < 0 || frame.frames[outgoing].isEmpty() || frame.frames[incoming].isEmpty()) {
            pendingExchange = null;
            return;
        }
        if (frame.frames[outgoing].equals(swap.outgoingStart())
                && frame.frames[incoming].equals(swap.incomingStart())) return;
        pendingExchange = null;
        int first = outgoing, second = incoming;
        // Binder orders this before submitting the matching settled frame. Older backends
        // still accept the regular placement, even if they don't implement this hint.
        send(channel -> channel.preserveCanvasForExchange(frame.slots[first], swap.outgoingRequest(),
                frame.frames[first], frame.slots[second], swap.incomingRequest(), frame.frames[second]));
    }

    private void publish(boolean settled) {
        if (closed || control == null || returnRequest != 0) return;
        int target = mainSlot.getAsInt();
        FrameSet update = nextFrame;
        update.count = 0;
        update.interactive = -1;
        update.main = -1;
        update.pinned = -1;
        update.settled = settled;
        int currentMain = activeMainSlot.getAsInt();
        int currentPin = ownedPinnedSlot.getAsInt();
        for (int slot = 0; slot < tasks.length; slot++) {
            WorkspaceTaskHost host = tasks[slot];
            if (host == null || !host.hasTask()) continue;
            int index = update.count++;
            Rect frame = update.frames[index];
            host.readFrame(settled, frame);
            update.slots[index] = slot;
            update.requests[index] = host.requestId();
            // Ownership survives a page switch. Only a nonempty frame can show or focus it.
            if (host.layoutSlot() == currentPin) update.pinned = slot;
            if (!frame.isEmpty()) {
                if (host.layoutSlot() == target) update.interactive = slot;
                if (currentPin >= 0 && host.layoutSlot() == currentMain) update.main = slot;
            }
        }
        if (update.count == 0 || update.matches(lastFrame)) return;
        preserveExchangeCanvases(update);
        int[] slots = Arrays.copyOf(update.slots, update.count);
        long[] requests = Arrays.copyOf(update.requests, update.count);
        List<Rect> frames = Arrays.asList(update.frames).subList(0, update.count);
        // The remote Binder proxy serializes the frame list before this call returns.
        if (send(channel -> {
            if (pinnedWindowSupported && update.pinned >= 0) {
                channel.placeWithPinnedWindow(slots, requests, frames, update.interactive, settled, update.main, update.pinned);
            } else {
                channel.place(slots, requests, frames, update.interactive, settled);
            }
        })) {
            nextFrame = lastFrame;
            lastFrame = update;
        }
    }

    private static final class FrameSet {
        final int[] slots = new int[WorkspaceWindowProtocol.MAX_TASKS];
        final long[] requests = new long[slots.length];
        final Rect[] frames = new Rect[slots.length];
        int count;
        int interactive;
        int main;
        int pinned;
        boolean settled;

        FrameSet() {
            Arrays.setAll(frames, index -> new Rect());
        }

        boolean matches(FrameSet other) {
            if (count != other.count || interactive != other.interactive || main != other.main
                    || pinned != other.pinned || settled != other.settled) return false;
            for (int index = 0; index < count; index++) {
                if (slots[index] != other.slots[index] || requests[index] != other.requests[index]
                        || !frames[index].equals(other.frames[index])) return false;
            }
            return true;
        }
    }

    @FunctionalInterface
    interface Command {
        void run(IWorkspaceWindowControl channel) throws RemoteException;
    }
}
