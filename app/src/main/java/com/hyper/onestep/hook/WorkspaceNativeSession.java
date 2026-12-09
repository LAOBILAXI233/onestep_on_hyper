package com.hyper.onestep.hook;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Process;
import android.os.RemoteException;
import android.os.SystemClock;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;
import android.view.MotionEvent;
import android.view.OrientationEventListener;
import android.view.SurfaceControl;

import com.hyper.onestep.feature.embedding.WorkspaceTaskFrame;
import com.hyper.onestep.feature.embedding.DeviceOrientationMapper;
import com.hyper.onestep.feature.logging.WorkspaceDiagnostics;
import com.hyper.onestep.feature.tasks.IWorkspaceRecentsCallback;
import com.hyper.onestep.feature.tasks.IWorkspaceWindowClient;
import com.hyper.onestep.feature.tasks.IWorkspaceWindowControl;
import com.hyper.onestep.feature.tasks.WorkspaceRunningTask;
import com.hyper.onestep.feature.tasks.WorkspaceTaskHistoryEntry;
import com.hyper.onestep.feature.tasks.WorkspaceWindowProtocol;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.StringJoiner;
import java.util.function.Consumer;

import static com.hyper.onestep.hook.WorkspaceSystemTaskEngine.TAG;

/** Serializes task ownership and state changes on system_server's main handler. */
final class WorkspaceNativeSession {
    private static final long LAUNCH_TIMEOUT_MS = 6_000;
    private static final long LAUNCH_CONFIRMATION_TIMEOUT_MS = 60_000;
    private static final long[] FOCUS_RETRY_DELAYS_MS = {120L, 200L, 360L, 600L};
    private static final int MAX_PENDING_LAUNCHES = WorkspaceWindowProtocol.MAX_TASKS * 2;
    private final ClassLoader loader;
    private final Handler main;
    private final WorkspacePlatformTasks platform;
    private final OneStepGlobalGestureHook gesture;
    private final int host;
    private final int uid;
    private final int user;
    private final IWorkspaceWindowClient client;
    private final Consumer<WorkspaceNativeSession> onClosed;
    private final boolean supportsWindowIme;
    private final boolean supportsPinnedWindow;
    private final Slot[] slots = new Slot[WorkspaceWindowProtocol.MAX_TASKS];
    private final long[] latest = new long[slots.length];
    private final List<Slot> pending = new ArrayList<>(slots.length);
    private final Map<IBinder, DesktopLaunch> desktopLaunches = new LinkedHashMap<>();
    private final Map<Integer, ReturnedTask> returnedTasks;
    private int desktopRequestCode;
    private final Runnable poll = this::poll;
    private final OrientationEventListener orientationSensor;
    private int sensorLandscapeRotation = -1;
    private final IBinder.DeathRecipient death = () -> post(this::onClientDied);
    private final IWorkspaceWindowControl control = new Control();
    private final Rect[] placement = new Rect[slots.length];
    private final BitSet movedSlots = new BitSet(slots.length);
    private WorkspaceBackDispatcher back;
    private Slot interactive;
    private Slot pinnedWindow;
    private Slot pinnedMain;
    private Slot pendingPinAdmission;
    private boolean pinnedAspectCallbackUnavailable;
    private boolean deferringCanvasForPinnedResize;
    private final Runnable finishPinnedResize = this::finishPinnedResize;
    private long focusGeneration;
    private long lastGeometryDiagnosticAt;
    private Slot animationForeground;
    private WorkspacePlatformTasks.Task fullscreenExitTask;
    private ReturnRequest returning;
    private HomeRecents homeRecents;
    private Overview overview;
    private boolean linked;
    private boolean closed;
    private boolean closing;
    private boolean animating;
    private boolean placementVisibilityChanged;
    private boolean preserveTaskCanvas;
    private boolean dockPresentation;
    private boolean canvasPolicyChanged;
    private boolean navigationActive;
    private boolean allWindowsTouch;
    private volatile boolean windowImeEnabled;
    private volatile long launcherEdgeDownTime = -1L;
    private boolean reportedSurfaceError;
    private boolean reportedToolsLayerError;
    private boolean reportedStatusBarLayerError;
    private boolean restoringTasks;

    WorkspaceNativeSession(ClassLoader loader, Handler main, WorkspacePlatformTasks platform,
                           OneStepGlobalGestureHook gesture, int host, int uid,
                           IWorkspaceWindowClient client, Map<Integer, ReturnedTask> returnedTasks,
                           Consumer<WorkspaceNativeSession> onClosed, boolean observesImeSurfaces,
                           boolean hasTaskInputHooks)
            throws ReflectiveOperationException {
        this.loader = loader;
        this.main = main;
        this.platform = platform;
        supportsPinnedWindow = hasTaskInputHooks && platform.supportsWorkspaceInputCrop();
        this.gesture = gesture;
        this.host = host;
        this.uid = uid;
        user = (int) UserHandle.class.getMethod("getUserId", int.class).invoke(null, uid);
        this.client = client;
        this.returnedTasks = returnedTasks;
        this.onClosed = onClosed;
        supportsWindowIme = observesImeSurfaces && platform.supportsWindowIme();
        orientationSensor = new OrientationEventListener(platform.context()) {
            @Override public void onOrientationChanged(int orientation) {
                synchronized (platform.lock) {
                    if (!navigationActive || closing || closed || returning != null) return;
                    int rotation = DeviceOrientationMapper.mapLandscapeRotation(orientation);
                    if (rotation < 0 && !DeviceOrientationMapper.isStablePortrait(orientation)) return;
                    if (sensorLandscapeRotation == rotation) return;
                    sensorLandscapeRotation = rotation;
                    if (!nativeTasks().isEmpty()) schedulePoll(0L);
                }
            }
        };
    }

    boolean matches(int hostTask, IWorkspaceWindowClient callback) {
        return !closed && host == hostTask && client.asBinder().equals(callback.asBinder());
    }

    void connect() throws RemoteException {
        try {
            if (!linked) {
                client.asBinder().linkToDeath(death, 0);
                linked = true;
            }
            synchronized (platform.lock) {
                client.onConnected(control, taskHistory());
            }
        } catch (RemoteException failure) {
            onClientDied();
            throw failure;
        }
    }

    boolean isForeground() {
        synchronized (platform.lock) {
            try {
                List<WorkspacePlatformTasks.Task> tasks = nativeTasks();
                return !tasks.isEmpty() && platform.isWorkspaceFocused(host, tasks);
            } catch (RuntimeException failure) {
                Log.w(TAG, "Cannot check workspace focus", failure);
                return false;
            }
        }
    }

    boolean ownsSystemNavigation() {
        synchronized (platform.lock) {
            if (!navigationActive || closed || closing || platform.isSharePanelFocused()) return false;
            return platform.isWorkspaceFocused(host, nativeTasks());
        }
    }

    boolean ownsEdgeBackGesture() {
        synchronized (platform.lock) {
            if (!navigationActive || closed || closing || returning != null) {
                return rejectNavigation("edge_back", "workspace_inactive");
            }
            if (platform.isTextPanelFocused()) return rejectNavigation("edge_back", "text_panel_focused");
            if (platform.isSharePanelFocused()) return rejectNavigation("edge_back", "share_sheet_focused");
            if (!platform.isWorkspaceTask(platform.focusedWindowTask(), host, nativeTasks())) {
                return rejectNavigation("edge_back", "outside_workspace_focus");
            }
        }
        var resolver = platform.context().getContentResolver();
        if (Settings.Global.getInt(resolver, "force_fsg_nav_bar", 0) == 1
                || Settings.Secure.getInt(resolver, "navigation_mode", 0) == 2) return true;
        return rejectNavigation("edge_back", "gesture_navigation_disabled");
    }

    private boolean rejectNavigation(String gesture, String reason) {
        WorkspaceDiagnostics.info("navigation_rejected", "gesture=" + gesture
                + " hostTask=" + host + " reason=" + reason);
        return false;
    }

    boolean launcherHoldsEdgeBack(long downTime) {
        return launcherEdgeDownTime == downTime;
    }

    void requestEdgeBack() throws RemoteException {
        Log.d(TAG, "Forwarding workspace edge Back for host #" + host);
        client.onEdgeBack(control);
    }

    Object statusBarWindow(Object focusedWindow) {
        if (!Thread.holdsLock(platform.lock) || !navigationActive || closed || closing
                || returning != null || restoringTasks) return null;
        Object focused = platform.windowActivityTask(focusedWindow);
        if (focused == null) return null;
        if (overview != null && overview.matches(focused)) return platform.workspaceMainWindow(host);
        for (Slot slot : slots) {
            if (isVisibleTask(slot) && (slot.task.container() == focused
                    || slot.task.surfaceContainer() == focused)) {
                return platform.workspaceMainWindow(host);
            }
        }
        return stagedDesktopLaunch(focused) != null || platform.isWorkspaceHost(focused, host)
                ? platform.workspaceMainWindow(host) : null;
    }

    void trackHomeRecents(Object transition, Object activity, Method addEndedListener)
            throws ReflectiveOperationException {
        if (!Thread.holdsLock(platform.lock) || !navigationActive || closed || closing || returning != null) return;
        Object desktop = platform.activityTask(activity);
        if (!platform.isDefaultDisplayHomeTask(desktop)) return;
        Object source = platform.focusedTask();
        if (!platform.isWorkspaceTask(source, host, nativeTasks())) return;
        if (homeRecents != null && homeRecents.transition == transition) return;
        HomeRecents recents = new HomeRecents(transition, desktop, source);
        Runnable ended = () -> post(() -> onHomeRecentsEnded(recents));
        addEndedListener.invoke(transition, ended);
        homeRecents = recents;
    }

    Object captureLegacyHomeSource() {
        synchronized (platform.lock) {
            if (!navigationActive || closed || closing || returning != null) return null;
            Object source = platform.focusedTask();
            return platform.isWorkspaceTask(source, host, nativeTasks()) ? source : null;
        }
    }

    void trackLegacyHomeRecents(Object animation, Object activity, Object source) {
        synchronized (platform.lock) {
            if (!navigationActive || closed || closing || returning != null) return;
            Object desktop = platform.activityTask(activity);
            if (!platform.isDefaultDisplayHomeTask(desktop)
                    || !platform.isWorkspaceTask(source, host, nativeTasks())) return;
            homeRecents = new HomeRecents(animation, desktop, source);
            Log.d(TAG, "Tracking legacy Home animation for workspace #" + host);
        }
    }

    void finishLegacyHomeRecents(Object animation) {
        synchronized (platform.lock) {
            HomeRecents recents = homeRecents;
            if (recents != null && recents.transition == animation) {
                post(() -> onHomeRecentsEnded(recents));
            }
        }
    }

    boolean dispatchHome() {
        synchronized (platform.lock) {
            if (!navigationActive || closed || closing || returning != null) {
                return rejectNavigation("home", "workspace_inactive");
            }
            if (overview != null) {
                Overview current = overview;
                post(() -> {
                    synchronized (platform.lock) {
                        if (overview == current) finishOverview();
                    }
                });
                return true;
            }
            Object focused = platform.focusedTask();
            syncDirectFocus(focused);
            boolean workspaceFocused = platform.isWorkspaceTask(focused, host, nativeTasks());
            HomeRecents recents = homeRecents;
            if (recents != null && (workspaceFocused || platform.isSameHomeTask(focused, recents.desktop))) {
                // A recents transition can raise the real desktop before the launcher commits Home.
                // Let the launcher cancel it before the app replaces the focused slot.
                recents.committed = true;
                recents.homeTarget = interactive;
                Log.d(TAG, "Intercepted Home during recents for workspace #" + host);
                return true;
            }
            if (!workspaceFocused) return rejectNavigation("home", "outside_workspace_focus");
            queueWorkspaceHome(interactive);
            return true;
        }
    }

    private void onHomeRecentsEnded(HomeRecents recents) {
        synchronized (platform.lock) {
            if (homeRecents != recents) return;
            homeRecents = null;
            if (!navigationActive || closed || closing || returning != null) return;
            if (overview != null) {
                if (overview.presentationRequested) showOverview();
                return;
            }
            if (!recents.committed && !recents.restoreFocus) return;
            try {
                List<WorkspacePlatformTasks.Task> tasks = nativeTasks();
                Object focused = platform.focusedTask();
                if (!platform.isWorkspaceTask(focused, host, tasks)) {
                    if (!platform.isSameHomeTask(focused, recents.desktop)
                            || !platform.isWorkspaceTask(recents.source, host, tasks)) return;
                    platform.focusContainer(recents.source);
                }
            } catch (RuntimeException failure) {
                Log.w(TAG, "Cannot restore workspace focus after the Home gesture", failure);
                return;
            }
            if (recents.committed) queueWorkspaceHome(recents.homeTarget);
        }
    }

    private void queueWorkspaceHome(Slot target) {
        post(() -> {
            synchronized (platform.lock) {
                if (!navigationActive || closed || closing || returning != null || overview != null
                        || interactive != target || !platform.isWorkspaceFocused(host, nativeTasks())) return;
                try {
                    if (target == null) client.onSystemHome(control, -1, 0L);
                    else if (isVisibleTask(target)) {
                        if (target.task.home()) {
                            platform.dispatchDesktopHome(target.task, user);
                        } else {
                            client.onSystemHome(control, target.index, target.request);
                        }
                    }
                } catch (RemoteException failure) {
                    post(this::onClientDied);
                } catch (ReflectiveOperationException | RuntimeException failure) {
                    Log.w(TAG, "Cannot deliver Home to the desktop in workspace #" + host, failure);
                }
            }
        });
    }

    private void placeHome(Slot target) throws ReflectiveOperationException {
        Slot source = desktopSlot();
        WorkspacePlatformTasks.Task desktop = source == null
                ? platform.findHome(null, user, host) : source.task;
        if (desktop != null) placeNavigationTask(target, source, desktop);
        else Log.w(TAG, "System Home is unavailable for workspace #" + host + ", slot=" + target.index);
    }

    private boolean placeNavigationTask(Slot target, Slot source, WorkspacePlatformTasks.Task task)
            throws ReflectiveOperationException {
        WorkspaceTaskHistoryEntry identity = platform.describeReturnedTask(task, target.index);
        if (identity == null) {
            Log.w(TAG, "Cannot resolve workspace navigation task #" + task.id());
            return false;
        }

        WorkspacePlatformTasks.Task previous = target.task;
        Overview current = overview;
        platform.deferWindowLayout();
        try {
            if (source != null) slots[source.index] = null;
            target.task = task;
            try {
                if (current != null) {
                    clearOverview();
                    if (current.desktopSlot == null) platform.restore(List.of(current.task), null, true);
                }
                if (source == null) platform.present(task);
                applySurfaces();
                platform.focus(task);
                // The old task is out of the binding before its move-to-back callback runs.
                platform.restore(List.of(previous), null);
            } catch (RuntimeException failure) {
                target.task = previous;
                if (source != null) slots[source.index] = source;
                try {
                    if (source == null) platform.restore(List.of(task), null, true);
                    platform.present(previous);
                    applySurfaces();
                    platform.focus(previous);
                } catch (RuntimeException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
                throw failure;
            }
        } finally {
            platform.continueWindowLayout();
        }
        try {
            client.onNavigationTaskPlaced(control, target.index, target.request, source == null ? -1 : source.index,
                    source == null ? 0L : source.request, identity, task.home());
        } catch (RemoteException failure) {
            post(this::onClientDied);
        }
        Log.i(TAG, "Placed " + (task.home() ? "Home" : "Recents task") + " #" + task.id()
                + " in slot " + target.index + ", backgrounded task #" + previous.id());
        return true;
    }

    private Slot desktopSlot() {
        for (Slot slot : slots) {
            if (slot != null && slot.task != null && !slot.releasing
                    && slot.task.home() && platform.isAttached(slot.task)) return slot;
        }
        return null;
    }

    private boolean dispatchRecents(IWorkspaceRecentsCallback callback) {
        if (callback == null) return false;
        synchronized (platform.lock) {
            if (!navigationActive || closed || closing || returning != null) {
                return rejectNavigation("recents", "workspace_inactive");
            }
            if (overview != null) return rejectNavigation("recents", "overview_already_reserved");
            Object focused = platform.focusedTask();
            syncDirectFocus(focused);
            HomeRecents recents = homeRecents;
            if (!platform.isWorkspaceTask(focused, host, nativeTasks())
                    && (recents == null || recents.committed
                    || !platform.isSameHomeTask(focused, recents.desktop))) {
                return rejectNavigation("recents", "outside_workspace_focus");
            }
            Slot desktopSlot = desktopSlot();
            Slot origin = isVisibleTask(interactive) ? interactive : desktopSlot;
            if (!isVisibleTask(origin)) return rejectNavigation("recents", "no_visible_origin_slot");
            WorkspacePlatformTasks.Task desktop = desktopSlot == null
                    ? platform.findHome(null, user, host) : desktopSlot.task;
            if (desktop == null) return rejectNavigation("recents", "no_default_home_task");
            Overview pendingOverview = new Overview(callback, desktop, desktopSlot, origin);
            overview = pendingOverview;
            main.postDelayed(() -> {
                synchronized (platform.lock) {
                    if (overview != pendingOverview || pendingOverview.showing) return;
                    expireOverview();
                }
            }, pendingOverview, pendingOverview.deadline - SystemClock.uptimeMillis());
            Log.d(TAG, "Reserved in-slot Recents for workspace #" + host
                    + ", waiting for Shell=" + (recents != null));
            return true;
        }
    }

    private void presentRecents(IBinder request) {
        if (overview == null || !overview.callback.asBinder().equals(request)) return;
        overview.presentationRequested = true;
        if (homeRecents == null) showOverview();
    }

    private boolean selectRecentTask(IBinder request, int taskId) {
        synchronized (platform.lock) {
            Overview current = overview;
            if (current == null || !current.showing || !current.callback.asBinder().equals(request)) return false;
            if (taskId < 0 || current.selectionPending) return true;
            current.selectionPending = true;
            post(() -> {
                synchronized (platform.lock) {
                    if (overview != current) return;
                    try {
                        if (!navigationActive || closed || closing || returning != null
                                || !isVisibleTask(current.origin) || interactive != current.origin) return;
                        openRecentTask(current, taskId);
                    } catch (RemoteException failure) {
                        post(this::onClientDied);
                    } catch (ReflectiveOperationException | RuntimeException failure) {
                        Log.w(TAG, "Cannot open Recents task #" + taskId + " inside workspace #" + host, failure);
                    } finally {
                        current.selectionPending = false;
                    }
                }
            });
            return true;
        }
    }

    private void openRecentTask(Overview current, int taskId) throws ReflectiveOperationException, RemoteException {
        if (taskId == host || taskId == current.task.id()) {
            finishOverview();
            return;
        }
        Slot existing = null;
        for (Slot slot : slots) {
            if (slot != null && !slot.releasing && slot.task != null && slot.task.id() == taskId
                    && platform.isAttached(slot.task)) {
                existing = slot;
                break;
            }
        }
        if (isVisibleTask(existing)) {
            finishOverview();
            if (existing != current.origin) client.onDesktopTaskLaunched(control, null, null, null, taskId);
            Log.i(TAG, "Selected existing workspace task #" + taskId + " from Recents");
            return;
        }
        platform.deferWindowLayout();
        try {
            WorkspacePlatformTasks.Task task = existing == null
                    ? platform.adoptRecentTask(taskId, host) : existing.task;
            if (task == null) {
                Log.w(TAG, "Recents task #" + taskId + " is unavailable for workspace #" + host);
                return;
            }
            if (placeNavigationTask(current.origin, existing, task)) returnedTasks.remove(taskId);
        } finally {
            platform.continueWindowLayout();
        }
    }

    private void showOverview() {
        Overview current = overview;
        if (current == null || current.showing) return;
        if (SystemClock.uptimeMillis() >= current.deadline) {
            expireOverview();
            return;
        }
        if (!navigationActive || closed || closing || returning != null
                || !platform.isAttached(current.task) || !isVisibleTask(current.origin)) {
            finishOverview();
            return;
        }
        Object focused = platform.focusedTask();
        if (!platform.isSameHomeTask(focused, current.task.container())
                && !platform.isWorkspaceTask(focused, host, nativeTasks())) {
            finishOverview();
            return;
        }
        try {
            platform.deferWindowLayout();
            try {
                current.showing = true;
                if (current.desktopSlot == null) platform.present(current.task);
                applySurfaces();
                if (!current.matches(platform.focusedTask())) {
                    platform.focus(current.task);
                    platform.updateVisibleActivities();
                }
                platform.refreshWorkspaceInput();
            } finally {
                platform.continueWindowLayout();
            }
            main.removeCallbacksAndMessages(current);
            current.callback.onReady();
            Log.i(TAG, "Showing system Recents in workspace #" + host + " at " + current.origin.frame
                    + " with Home #" + current.task.id());
        } catch (RemoteException | RuntimeException failure) {
            Log.w(TAG, "Cannot place system Recents inside the workspace", failure);
            finishOverview();
        }
    }

    private void expireOverview() {
        Log.w(TAG, "Timed out preparing Recents for workspace #" + host);
        finishOverview();
    }

    private void finishOverview() {
        Overview current = overview;
        if (current == null) return;
        clearOverview();
        if (!current.showing) {
            if (homeRecents != null) homeRecents.restoreFocus = true;
            return;
        }
        try {
            platform.deferWindowLayout();
            try {
                Object focused = platform.focusedTask();
                if (current.desktopSlot == null) platform.restore(List.of(current.task), null, true);
                applySurfaces();
                Slot target = isVisibleTask(current.origin) ? current.origin : interactive;
                if (isVisibleTask(target) && (current.matches(focused)
                        || platform.isWorkspaceHost(focused, host))) platform.focus(target.task);
                platform.updateVisibleActivities();
                platform.refreshWorkspaceInput();
            } finally {
                platform.continueWindowLayout();
            }
            Log.i(TAG, "Closed in-slot Recents for workspace #" + host);
        } catch (RuntimeException failure) {
            Log.w(TAG, "Cannot restore workspace after Recents #" + host, failure);
        }
    }

    private void clearOverview() {
        Overview current = overview;
        if (current == null) return;
        overview = null;
        main.removeCallbacksAndMessages(current);
        try {
            current.callback.onClosed();
        } catch (RemoteException failure) {
            Log.d(TAG, "Launcher disconnected during in-slot Recents");
        }
    }

    private boolean keepsWorkspaceOnStop() {
        synchronized (platform.lock) {
            if (!navigationActive || closed || closing || returning != null) return false;
            Object desktop = overview != null ? overview.task.container()
                    : homeRecents == null ? null : homeRecents.desktop;
            Object focused = platform.focusedTask();
            if (focused != null) {
                if (platform.isNativeFreeformTask(focused) && platform.isWorkspaceHostVisible(host)) return true;
                if (platform.isSharePanelFocused() && platform.isWorkspaceTask(focused, host, nativeTasks())) {
                    return true;
                }
                for (Slot slot : slots) {
                    if (slot == null || slot.cancelled || slot.confirmationActivity == null) continue;
                    if (focused == platform.activityTask(slot.confirmationActivity)
                            || focused == slot.launchedContainer
                            || (slot.task != null && focused == slot.task.container())) return true;
                }
            }
            return desktop != null && (platform.isSameHomeTask(focused, desktop)
                    || platform.isWorkspaceTask(focused, host, nativeTasks()));
        }
    }

    boolean routeDesktopLaunch(Object source, int launchedFromUid, int targetUser, ComponentName component) {
        synchronized (platform.lock) {
            if (closed || closing || !navigationActive || returning != null || targetUser < 0
                    || !platform.isWorkspaceFocused(host, nativeTasks())) return false;
            boolean fromDesktop = false;
            for (Slot slot : slots) {
                if (isVisibleTask(slot) && slot.task.home()
                        && platform.isLaunchFrom(slot.task, source, launchedFromUid)) {
                    fromDesktop = true;
                    break;
                }
            }
            if (!fromDesktop) return false;
            long now = SystemClock.uptimeMillis();
            expireDesktopLaunches(now);
            if (desktopLaunches.size() >= MAX_PENDING_LAUNCHES) return false;
            IBinder ticket = new Binder();
            try {
                UserHandle target = WorkspacePlatformTasks.userHandle(targetUser);
                desktopLaunches.put(ticket, new DesktopLaunch(component, target, now + LAUNCH_TIMEOUT_MS, null, null));
                client.onDesktopLaunch(control, component, target, ticket);
                Log.i(TAG, "Routed workspace desktop launch u" + targetUser + " "
                        + component.flattenToShortString());
                return true;
            } catch (ReflectiveOperationException failure) {
                Log.w(TAG, "Cannot resolve desktop launch user u" + targetUser, failure);
                return false;
            } catch (RemoteException failure) {
                desktopLaunches.remove(ticket);
                post(this::onClientDied);
                return false;
            }
        }
    }

    Rect desktopActivityFrame(Object source, int caller, boolean fromSender) {
        // ActivityStarter holds the WM lock through the launch and its surface staging.
        if (!Thread.holdsLock(platform.lock) || closed || closing || !navigationActive
                || returning != null || restoringTasks || !isVisibleTask(interactive) || !interactive.task.home()
                || !platform.isWorkspaceFocused(host, nativeTasks())) return null;
        if (!platform.isLaunchFrom(interactive.task, source, caller)
                && !(fromSender && platform.isFocusedLauncherCaller(interactive.task, caller))) return null;
        expireDesktopLaunches(SystemClock.uptimeMillis());
        return desktopLaunches.size() >= MAX_PENDING_LAUNCHES ? null : new Rect(interactive.frame);
    }

    boolean stageDesktopActivity(Object activity, Object target, Rect frame)
            throws ReflectiveOperationException, RemoteException {
        Object container = platform.activityTask(activity);
        if (container == null) container = target;
        for (Slot slot : slots) {
            if (slot == null || slot.task == null || slot.task.container() != container || slot.releasing) continue;
            if (!slot.task.home()) {
                client.onDesktopTaskLaunched(control, null, null, null, slot.task.id());
                Log.i(TAG, "Workspace desktop activity reused task #" + slot.task.id());
                return true;
            }
            return false;
        }
        if (stagedDesktopLaunch(container) != null) return true;
        WorkspacePlatformTasks.Task task = platform.adoptLaunchedActivity(container, host);
        if (task == null) return false;
        WorkspaceTaskHistoryEntry identity = platform.describeReturnedTask(task, 0);
        if (identity == null) return false;

        IBinder ticket = new Binder();
        DesktopLaunch launch = new DesktopLaunch(identity.component, identity.user,
                SystemClock.uptimeMillis() + LAUNCH_TIMEOUT_MS, task, frame);
        desktopLaunches.put(ticket, launch);
        try {
            applyDesktopActivityFrame(launch);
            platform.present(task);
            client.onDesktopTaskLaunched(control, launch.component(), launch.user(), ticket, task.id());
            returnedTasks.remove(task.id());
            Log.i(TAG, "Staged workspace desktop activity task #" + task.id() + " "
                    + launch.component().flattenToShortString() + ", frame=" + frame);
            schedulePoll(350L);
            return true;
        } catch (RemoteException | RuntimeException failure) {
            desktopLaunches.remove(ticket);
            platform.restore(List.of(task), null);
            Log.w(TAG, "Cannot hand off workspace desktop activity #" + task.id(), failure);
            return false;
        }
    }

    boolean canPreserveWorkspaceFrames() {
        return Thread.holdsLock(platform.lock) && navigationActive && !closed && !closing
                && returning == null && !restoringTasks;
    }

    void preserveWorkspaceFrames(SurfaceControl.Transaction transaction) {
        if (!canPreserveWorkspaceFrames()) return;
        for (Slot slot : slots) {
            if (slot == null || slot.task == null || slot.releasing || !platform.isAttached(slot.task)) continue;
            applySlotFrame(transaction, slot);
        }
        if (overview != null && overview.showing && overview.desktopSlot == null) {
            applyTemporaryOverviewFrame(transaction);
        }
        for (DesktopLaunch launch : desktopLaunches.values()) {
            if (launch.task() == null || !platform.isAttached(launch.task())) continue;
            platform.applyFrame(transaction, launch.task(), launch.frame(), slots.length + 2);
        }
    }

    void releaseNativeFreeformFrames(Set<Object> participants, SurfaceControl.Transaction transaction) {
        for (Slot slot : slots) {
            if (slot != null && slot.task != null && containsTask(participants, slot.task)
                    && platform.isNativeFreeformTask(slot.task.container())) {
                platform.releaseNativeFreeform(slot.task, transaction);
            }
        }
    }

    boolean ownsTransitionParticipant(Set<Object> participants) {
        if (participants.isEmpty()) return false;
        for (Slot slot : slots) {
            if (slot != null && slot.task != null && !slot.releasing
                    && containsTask(participants, slot.task)) return true;
        }
        if (overview != null && overview.showing && containsTask(participants, overview.task)) return true;
        for (DesktopLaunch launch : desktopLaunches.values()) {
            if (launch.task() != null && containsTask(participants, launch.task())) return true;
        }
        return false;
    }

    private static boolean containsTask(Set<Object> selection, WorkspacePlatformTasks.Task task) {
        return selection.contains(task.container()) || selection.contains(task.surfaceContainer());
    }

    void reconcileTransition() {
        if (!canPreserveWorkspaceFrames()) return;
        // The next WM pass uses the current slots even if the transition was built before a swap.
        platform.scheduleWindowImePlacement();
        schedulePoll(0L);
    }

    private DesktopLaunch stagedDesktopLaunch(Object container) {
        if (container == null) return null;
        for (DesktopLaunch launch : desktopLaunches.values()) {
            if (launch.task() != null && (launch.task().container() == container
                    || launch.task().surfaceContainer() == container)) return launch;
        }
        return null;
    }

    private void applyDesktopActivityFrame(DesktopLaunch launch) {
        WorkspacePlatformTasks.Task task = launch.task();
        platform.applyFrame(platform.syncTransaction(task.surfaceContainer()), task, launch.frame(), slots.length + 2);
        platform.scheduleAnimation(task);
    }

    private void expireDesktopLaunches(long now) {
        var iterator = desktopLaunches.values().iterator();
        while (iterator.hasNext()) {
            DesktopLaunch launch = iterator.next();
            if (launch.expiresAt() > now) continue;
            iterator.remove();
            if (launch.task() != null) {
                try {
                    platform.restore(List.of(launch.task()), null);
                } catch (RuntimeException failure) {
                    Log.w(TAG, "Cannot release unbound desktop activity #" + launch.task().id(), failure);
                }
            }
        }
    }

    SurfaceControl inputCrop(Object task) {
        synchronized (platform.lock) {
            if (closed || task == null) return null;
            if (overview != null && overview.showing && overview.matches(task)) {
                return platform.inputCrop(overview.task);
            }
            for (Slot slot : slots) {
                if (slot != null && slot.task != null && !slot.releasing && slot.task.container() == task) {
                    return platform.isNativeFreeformTask(task) ? null : platform.inputCrop(slot.task);
                }
            }
            DesktopLaunch launch = stagedDesktopLaunch(task);
            return launch == null ? null : platform.inputCrop(launch.task());
        }
    }

    boolean blocksTaskTouch(Object task) {
        synchronized (platform.lock) {
            if (closed || restoringTasks || task == null) return false;
            boolean blocked = !navigationActive || closing || returning != null || animating;
            boolean showingOverview = overview != null && overview.showing;
            if (showingOverview && overview.matches(task)) return blocked;
            for (Slot slot : slots) {
                if (slot != null && slot.task != null && !slot.releasing
                        && slot.task.container() == task) {
                    return !platform.isNativeFreeformTask(task)
                            && (blocked || showingOverview || !acceptsDirectTouch(slot) || slot.frame.isEmpty()
                                || platform.isHoldingWorkspaceLeashFrame(slot.task));
                }
            }
            return stagedDesktopLaunch(task) != null;
        }
    }

    private boolean acceptsDirectTouch(Slot slot) {
        return WorkspacePinnedInputPolicy.acceptsDirectTouch(allWindowsTouch, slot == interactive,
                isVisibleTask(pinnedWindow), slot == pinnedWindow || slot == pinnedMain);
    }

    void updateInputSinkCrop(Object task, Object handle) {
        synchronized (platform.lock) {
            if (!closed && handle != null) platform.updateSinkCrop(handle, inputCrop(task));
        }
    }

    boolean isLiveWorkspaceRoot(Object root) {
        // The visibility hook runs inside the native lifecycle pass. Never resolve focus via
        // getFocusedRootTask here, since it can query TaskFragment visibility again.
        if (!Thread.holdsLock(platform.lock) || !navigationActive || closed || closing || returning != null
                || restoringTasks) {
            return false;
        }
        if (overview != null && overview.showing && platform.isWorkspaceHost(root, host)) return true;
        for (Slot slot : slots) {
            if (slot == null || slot.task == null
                    || (slot.task.surfaceContainer() != root && slot.task.container() != root)
                    || !isVisibleTask(slot)) continue;
            Object focused = platform.focusedActivityTask();
            if (focused == null) return false;
            if (overview != null && overview.showing && overview.matches(focused)) return true;
            for (Slot candidate : slots) {
                if (candidate != null && candidate.task != null && (candidate.task.container() == focused
                        || candidate.task.surfaceContainer() == focused)) {
                    // The previously focused slot may have just been hidden by a layout change.
                    return platform.isAttached(candidate.task);
                }
            }
            return platform.isWorkspaceHost(focused, host) || stagedDesktopLaunch(focused) != null;
        }
        return stagedDesktopLaunch(root) != null;
    }

    boolean ownsActivityOrientation(Object activity) {
        if (!Thread.holdsLock(platform.lock) || !navigationActive || closed || closing || returning != null) {
            return false;
        }
        return ownsTaskOrientation(platform.activityTask(activity));
    }

    boolean ownsTaskOrientation(Object task) {
        if (task == null || !Thread.holdsLock(platform.lock) || !navigationActive
                || closed || closing || returning != null) return false;
        for (Slot slot : slots) {
            if (slot == null || slot.releasing || slot.cancelled) continue;
            if (slot.task == null) {
                if (platform.hasLaunchCookie(task, slot.cookie, slot.launchComponent, slot.launchUser)) return true;
            } else if ((slot.task.container() == task || slot.task.surfaceContainer() == task)
                    && platform.isAttached(slot.task)) {
                return true;
            }
        }
        return stagedDesktopLaunch(task) != null;
    }

    boolean ownsLocalRotation(Object activity) {
        return Thread.holdsLock(platform.lock) && platform.ownsLocalRotation(activity);
    }

    boolean isFinishingHostedRotation() {
        return ownsTaskOrientation(platform.finishingRotationTask());
    }

    void taskOrientationChanged(Object task) {
        if (ownsTaskOrientation(task)) schedulePoll(0L);
    }

    void stageNativeSurface(Object task) {
        synchronized (platform.lock) {
            if (closed || restoringTasks) return;
            if (overview != null && overview.showing && overview.desktopSlot == null
                    && overview.task.surfaceContainer() == task) {
                applyTemporaryOverviewFrame(platform.syncTransaction(task));
                return;
            }
            for (Slot slot : slots) {
                if (slot == null || slot.task == null || slot.releasing
                        || slot.task.surfaceContainer() != task) continue;
                try {
                    applySlotFrame(platform.syncTransaction(task), slot);
                } catch (RuntimeException failure) {
                    if (!reportedSurfaceError) {
                        reportedSurfaceError = true;
                        Log.e(TAG, "Cannot stage native workspace surface for task #" + slot.task.id(), failure);
                        post(this::onClientDied);
                    }
                }
                return;
            }
            if (closing || returning != null) return;
            DesktopLaunch launch = stagedDesktopLaunch(task);
            if (launch != null) {
                applyDesktopActivityFrame(launch);
                return;
            }
            if (!navigationActive || !platform.isWorkspaceHost(task, host)) return;
            if (!reportedStatusBarLayerError) {
                try {
                    platform.stageWorkspaceStatusBars(task, nativeTasks());
                } catch (RuntimeException failure) {
                    reportedStatusBarLayerError = true;
                    Log.e(TAG, "Cannot stage workspace status bars for host #" + host, failure);
                }
            }
            if (reportedToolsLayerError) return;
            try {
                platform.stageWorkspaceWindows(task, host, slots.length + 3);
            } catch (RuntimeException failure) {
                reportedToolsLayerError = true;
                Log.e(TAG, "Cannot stage workspace overlays for host #" + host, failure);
            }
        }
    }

    void stageWindowIme(Object display) {
        if (!windowImeEnabled) return;
        synchronized (platform.lock) {
            if (windowImeEnabled && display == platform.defaultDisplay()) {
                stageWindowIme(display, platform.syncTransaction(display));
            }
        }
    }

    private void stageWindowIme(Object display, SurfaceControl.Transaction transaction) {
        if (!windowImeEnabled) return;
        try {
            Slot focus = navigationActive && !closed && !closing && returning == null && !animating
                    && !restoringTasks && overview == null && homeRecents == null && fullscreenExitTask == null
                    ? confirmedInputFocus() : null;
            if (!allWindowsTouch && focus != interactive) focus = null;
            platform.stageWindowIme(display, focus == null ? null : focus.task,
                    focus == null ? null : focus.frame, transaction);
        } catch (RuntimeException | LinkageError failure) {
            windowImeEnabled = false;
            Log.w(TAG, "Cannot place IME inside workspace window", failure);
            clearWindowImePlacement();
        }
    }

    private Slot confirmedInputFocus() {
        Object windowTask = platform.focusedWindowTask();
        return windowTask != null && windowTask == platform.focusedActivityTask() ? visibleSlotForTask(windowTask) : null;
    }

    private void clearWindowImePlacement() {
        try {
            platform.clearWindowImePlacement();
        } catch (RuntimeException | LinkageError failure) {
            Log.w(TAG, "Cannot restore system IME placement", failure);
        }
    }

    boolean retainsFocusOnSideTap(Object window) {
        synchronized (platform.lock) {
            if (!navigationActive || closed || closing || returning != null || restoringTasks) return false;
            Object task = platform.windowActivityTask(window);
            if (task == null) return false;
            if (overview != null && overview.showing && overview.matches(task)) return false;
            for (Slot slot : slots) {
                if (slot != interactive && isVisibleTask(slot) && slot.task.container() == task) {
                    if (!isForeground()) return false;
                    if (acceptsDirectTouch(slot)) {
                        schedulePoll(0L);
                        return false;
                    }
                    Log.d(TAG, "Deferred system tap focus for workspace side task #" + slot.task.id());
                    return true;
                }
            }
            return false;
        }
    }

    SideTarget sideAt(float x, float y) {
        synchronized (platform.lock) {
            if (allWindowsTouch || closed || closing || returning != null || animating) return null;
            for (Slot slot : slots) {
                if (!isVisibleTask(slot) || acceptsDirectTouch(slot)) continue;
                if (overview != null && overview.showing && overview.desktopSlot == slot) continue;
                if (x >= slot.frame.left && x < slot.frame.right && y >= slot.frame.top && y < slot.frame.bottom
                        && isForeground()
                        && !platform.workspaceOverlayCovers(host, x, y)
                        && desktopLaunches.values().stream().noneMatch(launch -> launch.task() != null
                                && platform.frameContains(launch.task(), launch.frame(), x, y))) {
                    return new SideTarget(this, slot.index, slot.request);
                }
            }
            return null;
        }
    }

    boolean ownsContentSurface() {
        return !closed && !closing && isForeground();
    }

    boolean isActiveForHyperDrag() {
        return navigationActive && returning == null && ownsContentSurface();
    }

    boolean moveWindowCovers(float x, float y) {
        return navigationActive && !closed && !closing && platform.moveWindowCovers(host, x, y);
    }

    boolean pinnedContentCovers(float x, float y) {
        return navigationActive && !animating && returning == null && overview == null && homeRecents == null
                && isVisibleTask(pinnedWindow) && platform.frameContains(pinnedWindow.task, pinnedWindow.frame, x, y)
                && ownsContentSurface();
    }

    WorkspaceContentCapture.Target contentAt(float x, float y, int currentUser)
            throws ReflectiveOperationException {
        if (!navigationActive || closed || closing || returning != null || animating || overview != null
                || platform.workspaceOverlayCovers(host, x, y)) return null;
        Object hit = platform.touchableWindowAt(x, y);
        Object task = hit == null ? null : platform.windowActivityTask(hit);
        if (hit != null && task == null) return null;
        Slot focus = task != null && (allWindowsTouch || isVisibleTask(pinnedWindow))
                ? visibleSlotForTask(task) : interactive;
        if (focus != null && !acceptsDirectTouch(focus)) return null;
        if (isVisibleTask(focus) && platform.frameContains(focus.task, focus.frame, x, y)) {
            return platform.slotContent(focus.task, focus.frame, x, y, currentUser);
        }
        return null;
    }

    record SideTarget(WorkspaceNativeSession session, int slot, long request) {
        void send(MotionEvent event) {
            if (session.closed || session.closing) return;
            try {
                session.client.onSideMotion(slot, request, event);
            } catch (RemoteException failure) {
                session.onClientDied();
            }
        }
    }

    private void adopt(int index, long request, int taskId, ComponentName top, long capturedAt)
            throws ReflectiveOperationException {
        if (top == null || taskId == host || gesture == null || !canStart(index, request)) return;
        OneStepGlobalGestureHook.EntryTarget source = gesture.claimForeground(taskId, top, capturedAt);
        if (source == null) {
            report(index, request, null, "手势捕获的前台任务已失效");
            return;
        }
        WorkspacePlatformTasks.Task task = platform.adopt(taskId, top,
                source.task().user().hashCode(), source.home(), host);
        if (task == null) {
            Log.w(TAG, "Cannot adopt original task #" + taskId + ", home=" + source.home());
            report(index, request, null, "无法接管原前台任务");
            return;
        }
        Slot slot = new Slot(index, request, task.canvas());
        slot.task = task;
        // Keep the existing foreground buffer/canvas through the entry animation.
        // A deferred configuration dispatch must not compete with the first settled frame.
        slot.entryCanvasUntil = SystemClock.uptimeMillis() + 380L;
        slots[index] = slot;
        try {
            platform.present(task);
            applySurfaces();
            platform.focus(task);
        } catch (RuntimeException failure) {
            report(index, request, null, "无法呈现原前台任务");
            beginReturn(0L, slot);
            Log.e(TAG, "Cannot present original task #" + taskId, failure);
            return;
        }
        returnedTasks.remove(taskId);
        report(index, request, task, null);
        main.postAtTime(() -> finishEntryCanvas(slot), slot.entryCanvasUntil);
        schedulePoll(350L);
        Log.i(TAG, "Adopted original task #" + taskId + ", home=" + task.home() + ", canvas=" + task.canvas());
    }

    private void launch(int index, long request, ComponentName component, PendingIntent intent,
                        Rect canvas, Rect frame) throws ReflectiveOperationException {
        if (component == null || WorkspaceWindowProtocol.APP.equals(component.getPackageName())
                || intent == null || intent.getCreatorUid() != uid || !intent.isActivity() || !intent.isImmutable()
                || !validFrame(canvas) || !validFrame(frame) || !canStart(index, request)) return;
        launchTask(index, request, component, intent, user, frame);
    }

    private void launchDesktop(int index, long request, IBinder ticket, Rect frame)
            throws ReflectiveOperationException {
        if (!validFrame(frame) || !canStart(index, request)) return;
        expireDesktopLaunches(SystemClock.uptimeMillis());
        DesktopLaunch launch = desktopLaunches.get(ticket);
        if (!navigationActive || launch == null) {
            report(index, request, null, "桌面启动请求已失效");
            return;
        }
        if (launch.task() != null) {
            WorkspacePlatformTasks.Task task = launch.task();
            if (!platform.isAttached(task)) {
                desktopLaunches.remove(ticket);
                platform.forgetFrame(task);
                report(index, request, null, "桌面启动的任务已结束");
                return;
            }
            Slot slot = new Slot(index, request, frame);
            slot.task = task;
            slots[index] = slot;
            desktopLaunches.remove(ticket);
            applySurfaces();
            report(index, request, task, null);
            Log.i(TAG, "Bound workspace desktop activity task #" + task.id() + " to slot " + index);
            return;
        }
        desktopLaunches.remove(ticket);
        PendingIntent intent = platform.desktopLaunchIntent(launch.component(), launch.user(), ++desktopRequestCode);
        if (intent == null) {
            report(index, request, null, "无法启动系统桌面所选应用");
            return;
        }
        launchTask(index, request, launch.component(), intent, launch.user().hashCode(), frame);
    }

    private void reattach(int[] indexes, long[] requests, int[] taskIds, List<Rect> frames) {
        if (indexes == null || requests == null || taskIds == null || frames == null
                || indexes.length == 0 || indexes.length > slots.length
                || requests.length != indexes.length || taskIds.length != indexes.length
                || frames.size() != indexes.length) return;
        long started = SystemClock.uptimeMillis();
        Slot[] restored = new Slot[indexes.length];
        String[] errors = new String[indexes.length];
        String batchError = null;
        BitSet placed = new BitSet(slots.length);
        try {
            platform.deferWindowLayout();
            try {
                for (int i = 0; i < indexes.length; i++) {
                    int index = indexes[i];
                    Rect frame = frames.get(i);
                    if (frame == null || (!frame.isEmpty() && !validFrame(frame)) || !canStart(index, requests[i])) {
                        errors[i] = "无法绑定到当前工作台槽位";
                        continue;
                    }
                    try {
                        ReturnedTask previous = returnedTasks.get(taskIds[i]);
                        WorkspacePlatformTasks.Task task = previous == null ? null
                                : platform.reattach(previous.task(), host);
                        if (task == null || boundSlot(task) != null) {
                            errors[i] = "原任务已离开最近任务或暂不可用";
                            continue;
                        }
                        if (!platform.placeBehindFocus(task, host)) {
                            errors[i] = "原任务当前无法放回工作台";
                            continue;
                        }
                        Slot slot = new Slot(index, requests[i], frame);
                        slot.task = task;
                        slots[index] = slot;
                        restored[i] = slot;
                        platform.stagePresentation(task);
                        placed.set(index);
                    } catch (RuntimeException failure) {
                        Log.w(TAG, "Cannot restore workspace task #" + taskIds[i], failure);
                        errors[i] = "系统窗口恢复失败";
                    }
                }
                if (!placed.isEmpty()) {
                    platform.refreshActivityVisibility();
                    applySurfaces(placed);
                    platform.resumeVisibleActivities();
                }
            } finally {
                platform.continueWindowLayout();
            }
        } catch (RuntimeException failure) {
            Log.w(TAG, "Cannot apply workspace history layout", failure);
            batchError = "无法应用工作台历史布局";
        }
        int restoredCount = 0;
        for (int i = 0; i < indexes.length; i++) {
            Slot slot = restored[i];
            String error = errors[i] != null ? errors[i] : batchError;
            if (error != null && slot != null) {
                try {
                    release(slot.index, slot.request, false);
                    slot = null;
                } catch (ReflectiveOperationException | RuntimeException failure) {
                    Log.w(TAG, "Cannot release partially restored task #" + taskIds[i], failure);
                }
            }
            if (slot != null) {
                returnedTasks.remove(taskIds[i]);
                restoredCount++;
            }
            report(indexes[i], requests[i], slot == null ? null : slot.task, error);
        }
        if (restoredCount > 0) schedulePoll(350L);
        if (indexes.length > 1 || restoredCount != 0) {
            WorkspaceDiagnostics.info("history_restore", "host=" + host + " requested=" + indexes.length
                    + " restored=" + restoredCount + " elapsedMs=" + (SystemClock.uptimeMillis() - started));
        }
    }

    private void launchTask(int index, long request, ComponentName component, PendingIntent intent,
                            int targetUser, Rect frame) throws ReflectiveOperationException {
        if (pending.size() >= MAX_PENDING_LAUNCHES) {
            report(index, request, null, "工作台待启动窗口已满");
            return;
        }
        Slot slot = new Slot(index, request, frame);
        slot.launchComponent = component;
        slot.launchUser = targetUser;
        platform.deferWindowLayout();
        try {
            // Match the launch cookie during initial configuration, before WM exposes the task.
            slots[index] = slot;
            pending.add(slot);
            Slot previous = issuingLaunch;
            issuingLaunch = slot;
            try {
                platform.launch(intent, slot.cookie);
            } catch (RuntimeException failure) {
                slots[index] = null;
                pending.remove(slot);
                throw failure;
            } finally {
                issuingLaunch = previous;
            }
            Log.i(TAG, "Requested native launch u" + targetUser + " "
                    + component.flattenToShortString() + ", slot=" + index);
            // Most starts have a task by the time the PendingIntent returns. Stage it before
            // WindowManager publishes the first layout and retry for asynchronous starts.
            schedulePoll(0L);
            if (resolvePending(null)) applySurfaces();
        } finally {
            platform.continueWindowLayout();
        }
    }

    boolean isPendingLaunch(IBinder cookie) {
        return pendingLaunch(cookie) != null;
    }

    private Slot issuingLaunch;

    IBinder issuingPromptCookie(Object activity, Intent launch) {
        if (!Thread.holdsLock(platform.lock) || issuingLaunch == null) return null;
        return platform.launchPrompt(activity, launch, issuingLaunch.launchComponent) == null
                ? null : issuingLaunch.cookie;
    }

    private Slot pendingLaunch(IBinder cookie) {
        if (!Thread.holdsLock(platform.lock) || closed || closing || returning != null) return null;
        for (Slot slot : pending) {
            if (slot.cookie == cookie && !slot.cancelled && slots[slot.index] == slot) return slot;
        }
        return null;
    }

    boolean recordLaunchConfirmation(IBinder cookie, Object activity, Intent launch) {
        Slot slot = pendingLaunch(cookie);
        if (slot == null) return false;
        WorkspacePlatformTasks.LaunchPrompt prompt = platform.launchPrompt(activity, launch, slot.launchComponent);
        if (prompt == null) return false;
        slot.confirmationActivity = activity;
        slot.choosesProfile |= prompt == WorkspacePlatformTasks.LaunchPrompt.XSPACE_CHOOSER;
        slot.expiresAt = SystemClock.uptimeMillis() + LAUNCH_CONFIRMATION_TIMEOUT_MS;
        WorkspaceDiagnostics.info("launch_prompt", "host=" + host + " slot=" + slot.index + " kind=" + prompt);
        return true;
    }

    IBinder confirmedLaunchCookie(Object source, int callerUid, Object activity, Intent launch) {
        if (!Thread.holdsLock(platform.lock) || closed || closing || returning != null || !navigationActive
                || source == null || callerUid != Process.SYSTEM_UID) return null;
        long now = SystemClock.uptimeMillis();
        for (Slot slot : pending) {
            if (slot.confirmationActivity != source || slot.cancelled || slots[slot.index] != slot
                    || now >= slot.expiresAt) continue;
            int targetUser = platform.requestedActivityUser(activity, launch, slot.launchComponent);
            if ((targetUser >= 0 && (targetUser == slot.launchUser || slot.choosesProfile))
                    || platform.launchPrompt(activity, launch, slot.launchComponent) != null) return slot.cookie;
        }
        return null;
    }

    boolean stageConfirmedLaunch(IBinder cookie, Object activity, Object target,
                                 Object requestedActivity, Intent launch) throws ReflectiveOperationException {
        Slot slot = pendingLaunch(cookie);
        if (slot == null) return false;
        int chosenUser = platform.requestedActivityUser(requestedActivity, launch, slot.launchComponent);
        if (chosenUser < 0 || (chosenUser != slot.launchUser && !slot.choosesProfile)) return false;
        slot.launchUser = chosenUser;
        slot.expiresAt = SystemClock.uptimeMillis() + LAUNCH_TIMEOUT_MS;
        boolean placed = stageOwnedLaunch(slot, activity, target);
        if (slot.task != null) {
            WorkspaceDiagnostics.info("confirmed_launch", "host=" + host + " slot=" + slot.index
                    + " task=" + slot.task.id() + " user=" + chosenUser);
        }
        return placed;
    }

    boolean stageRequestedLaunch(IBinder cookie, Object activity, Object target,
                                 Object requestedActivity, Intent launch) throws ReflectiveOperationException {
        Slot slot = pendingLaunch(cookie);
        if (!isRequestedLaunchTarget(slot, requestedActivity, launch)) return false;
        return stageOwnedLaunch(slot, activity, target);
    }

    boolean isRequestedLaunchTarget(IBinder cookie, Object activity, Intent launch) {
        return isRequestedLaunchTarget(pendingLaunch(cookie), activity, launch);
    }

    private boolean isRequestedLaunchTarget(Slot slot, Object activity, Intent launch) {
        return slot != null && platform.requestedActivityUser(activity, launch, slot.launchComponent) == slot.launchUser;
    }

    private boolean stageOwnedLaunch(Slot slot, Object activity, Object target) throws ReflectiveOperationException {
        // A reused activity can return before WindowManager copies the launch cookie.
        Object container = platform.activityTask(activity);
        slot.launchedContainer = container == null ? target : container;
        if (resolvePending(slot)) {
            if (!animating) adaptSlotCanvas(slot);
            applySlotFrame(platform.syncTransaction(slot.task.surfaceContainer()), slot);
            platform.scheduleAnimation(slot.task);
            return true;
        }
        if (slot.launchedContainer != null && (visibleSlotForTask(slot.launchedContainer) != null
                || stagedDesktopLaunch(slot.launchedContainer) != null)) return true;
        schedulePoll(0L);
        return false;
    }

    private void attachHome(int index, long request, ComponentName component, Rect frame)
            throws ReflectiveOperationException {
        if (!navigationActive || component == null || !validFrame(frame) || !canStart(index, request)) return;
        WorkspacePlatformTasks.Task task = platform.findHome(component, user, host);
        if (task == null || nativeTasks().stream().anyMatch(WorkspacePlatformTasks.Task::home)) {
            report(index, request, null, "系统桌面任务不可用");
            return;
        }
        Slot slot = new Slot(index, request, frame);
        slot.task = task;
        slots[index] = slot;
        try {
            platform.present(task);
            applySurfaces();
        } catch (RuntimeException failure) {
            release(index, request, false);
            throw failure;
        }
        report(index, request, task, null);
        Log.i(TAG, "Attached system Home #" + task.id() + " to slot " + index);
        schedulePoll(350L);
    }

    private boolean canStart(int index, long request) {
        if (closing || returning != null || index < 0 || index >= slots.length
                || request <= latest[index] || slots[index] != null) return false;
        latest[index] = request;
        return true;
    }

    private static boolean validFrame(Rect frame) {
        return frame != null && !frame.isEmpty() && frame.left >= -16_384 && frame.top >= -16_384
                && frame.right <= 16_384 && frame.bottom <= 16_384;
    }

    private void place(int[] indexes, long[] requests, List<Rect> frames, int focus, boolean settled,
                       int mainIndex, int pinnedIndex)
            throws ReflectiveOperationException {
        if (closing || returning != null || indexes == null || requests == null || frames == null
                || indexes.length == 0 || indexes.length > slots.length || requests.length != indexes.length
                || frames.size() != indexes.length || focus < -1 || focus >= slots.length
                || mainIndex < -1 || mainIndex >= slots.length || pinnedIndex < -1 || pinnedIndex >= slots.length
                || (pinnedIndex >= 0 && (!supportsPinnedWindow || mainIndex == pinnedIndex))) return;
        for (int i = 0; i < indexes.length; i++) {
            int index = indexes[i];
            Rect frame = frames.get(i);
            if (index < 0 || index >= slots.length || frame == null
                    || (!frame.isEmpty() && !validFrame(frame)) || placement[index] != null) {
                java.util.Arrays.fill(placement, null);
                return;
            }
            placement[index] = frame;
        }
        movedSlots.clear();
        boolean acceptedPlacement = false;
        Slot requestedFocus = null;
        Slot requestedMain = null;
        Slot requestedPin = null;
        for (int i = 0; i < indexes.length; i++) {
            Slot slot = match(indexes[i], requests[i]);
            if (indexes[i] == focus) requestedFocus = slot;
            if (indexes[i] == mainIndex) requestedMain = slot;
            if (indexes[i] == pinnedIndex) requestedPin = slot;
            Rect next = placement[indexes[i]];
            placement[indexes[i]] = null;
            acceptedPlacement |= slot != null;
            if (slot != null && !slot.frame.equals(next)) {
                placementVisibilityChanged |= slot.frame.isEmpty() != next.isEmpty();
                slot.frame.set(next);
                movedSlots.set(slot.index);
            }
        }
        if (!acceptedPlacement) return;
        Slot previousPin = pinnedWindow;
        Slot previousMain = pinnedMain;
        if (pinnedIndex < 0) {
            pinnedWindow = null;
            pinnedMain = null;
        } else if (requestedPin != null) {
            // A parked frame keeps the original task. It only loses presentation and input.
            pinnedWindow = requestedPin.task != null && !requestedPin.task.home() && !requestedPin.releasing
                    && platform.isAttached(requestedPin.task)
                    && !platform.isNativeFreeformTask(requestedPin.task.container()) ? requestedPin : null;
            pinnedMain = pinnedWindow != null && isVisibleTask(requestedMain) ? requestedMain : null;
        }
        boolean pinnedRolesChanged = previousPin != pinnedWindow || previousMain != pinnedMain;
        if (previousPin != pinnedWindow) {
            pendingPinAdmission = pinnedWindow;
            if (pinnedWindow != null) pinnedWindow.lastPublishedPinnedAspect = 0f;
        }
        Slot next = focus < 0 ? null : requestedFocus != null ? requestedFocus : interactive;
        if (!isVisibleTask(next)) next = null;
        if (pinnedWindow != null && pendingPinAdmission == pinnedWindow && isVisibleTask(pinnedWindow)) {
            // Moving the prior main task up is not a tap on the upper task. Prefer the new
            // main only on admission; thereafter a deliberate tap can focus either task.
            if (next == pinnedWindow && isVisibleTask(pinnedMain)
                    && platform.isWorkspaceFocused(host, nativeTasks())) next = pinnedMain;
            if (settled) pendingPinAdmission = null;
        }
        boolean wasAnimating = animating;
        animating = !settled;
        if (!settled) {
            Slot previous = animationForeground;
            animationForeground = next;
            if (!wasAnimating || pinnedRolesChanged) {
                applySurfaces();
                platform.refreshWorkspaceInput();
            } else {
                if (previous != next) {
                    if (previous != null) movedSlots.set(previous.index);
                    if (next != null) movedSlots.set(next.index);
                }
                if (!movedSlots.isEmpty()) {
                    // Overview may render one task in another slot's frame.
                    applySurfaces(overview == null ? movedSlots : null);
                }
            }
            return;
        }
        animationForeground = null;
        boolean visibilityChanged = placementVisibilityChanged;
        placementVisibilityChanged = false;
        if (movedSlots.isEmpty() && next == interactive && !wasAnimating && !visibilityChanged
                && !canvasPolicyChanged && !pinnedRolesChanged) return;
        long settledGeneration = ++focusGeneration;
        boolean changedFocus = next != interactive;
        canvasPolicyChanged = false;
        platform.deferWindowLayout();
        try {
            interactive = next;
            for (Slot slot : slots) {
                if (slot == null || slot.task == null || slot.releasing || !platform.isAttached(slot.task)) continue;
                adaptSlotCanvas(slot);
                applySlotFrame(platform.syncTransaction(slot.task.surfaceContainer()), slot);
                platform.scheduleAnimation(slot.task);
            }
            if (visibilityChanged) platform.refreshActivityVisibility();
            if (overview == null && (changedFocus || wasAnimating || visibilityChanged)
                    && !platform.isSharePanelFocused()) {
                if (next != null) platform.focus(next.task);
                else if (navigationActive && platform.isWorkspaceFocused(host, nativeTasks())) {
                    platform.focusWorkspaceHost(host);
                }
            }
            // A restored frame may become touchable with the same logical focus.
            platform.refreshWorkspaceInput();
            if (overview != null && overview.showing && overview.desktopSlot == null) {
                applyTemporaryOverviewFrame(platform.syncTransaction(overview.task.surfaceContainer()));
                platform.scheduleAnimation(overview.task);
            }
            platform.resumeVisibleActivities();
        } finally {
            platform.continueWindowLayout();
        }
        if (!allWindowsTouch && next != null) {
            boolean confirmed = confirmedInputFocus() == next;
            if (changedFocus) {
                WorkspaceDiagnostics.info("workspace_focus", "host=" + host + " task=" + next.task.id()
                        + " confirmed=" + confirmed);
            }
            if (!confirmed) repairSettledFocus(next, settledGeneration, 0);
        }
        StringBuilder message = new StringBuilder("Settled native slots, host #").append(host);
        for (Slot slot : slots) {
            if (slot != null && slot.task != null) {
                message.append(" task #").append(slot.task.id()).append(' ').append(slot.frame);
            }
        }
        if (interactive != null) message.append(" focus #").append(interactive.task.id());
        Log.d(TAG, message.toString());
        if (!deferringCanvasForPinnedResize) {
            logPlacement(changedFocus || wasAnimating || visibilityChanged || pinnedRolesChanged, "settled");
        }
    }

    private void logPlacement(boolean force, String phase) {
        long now = SystemClock.uptimeMillis();
        if (!force && now - lastGeometryDiagnosticAt < 250L) return;
        lastGeometryDiagnosticAt = now;
        StringBuilder frameMap = new StringBuilder();
        for (Slot slot : slots) {
            if (slot == null || slot.task == null || slot.releasing) continue;
            if (frameMap.length() > 0) frameMap.append(';');
            frameMap.append(slot.index).append('/').append(slot.request).append('/').append(slot.task.id())
                    .append('@').append(slot.frame.toShortString());
        }
        WorkspaceDiagnostics.info("workspace_layout", "stage=" + phase + " host=" + host
                + " generation=" + focusGeneration + " focus=" + (interactive == null ? -1 : interactive.index)
                + " pin=" + (pinnedWindow == null ? -1 : pinnedWindow.index)
                + " policy=" + (preserveTaskCanvas ? "native_canvas" : "fit_canvas") + " slots=" + frameMap);
    }

    private void repairSettledFocus(Slot expected, long generation, int attempt) {
        // An app can temporarily lack a focusable window while WM applies its resized canvas.
        main.postDelayed(() -> {
            synchronized (platform.lock) {
                try {
                    if (generation != focusGeneration || closed || closing || !navigationActive
                            || returning != null || allWindowsTouch
                            || animating || overview != null || homeRecents != null || interactive != expected
                            || !isVisibleTask(expected) || platform.isTextPanelFocused()
                            || platform.isSharePanelFocused()
                            || platform.isWorkspaceMoveWindowOpen(host)
                            || !platform.isWorkspaceFocused(host, nativeTasks())) return;
                    if (confirmedInputFocus() != expected) {
                        platform.focus(expected.task);
                        platform.resumeVisibleActivities();
                    }
                    platform.refreshWorkspaceInput();
                    platform.scheduleWindowImePlacement();
                    boolean confirmed = confirmedInputFocus() == expected;
                    WorkspaceDiagnostics.info("workspace_focus", "host=" + host + " task=" + expected.task.id()
                            + " confirmed=" + confirmed + " attempt=" + (attempt + 1));
                    if (!confirmed && attempt + 1 < FOCUS_RETRY_DELAYS_MS.length) {
                        repairSettledFocus(expected, generation, attempt + 1);
                    }
                } catch (RuntimeException failure) {
                    Log.w(TAG, "Cannot reconcile settled workspace focus", failure);
                }
            }
        }, FOCUS_RETRY_DELAYS_MS[attempt]);
    }

    private int surfaceLayer(Slot slot) {
        if (overview != null && overview.showing && overview.desktopSlot == slot) return slots.length + 2;
        if (slot == pinnedWindow) return slots.length + 1;
        if (allWindowsTouch && !animating) return slot.index + 1;
        Slot foreground = animating ? animationForeground : interactive;
        return slot == foreground ? slots.length + 1 : slot.index + 1;
    }

    private Rect presentationFrame(Slot slot) {
        if (overview == null || !overview.showing) return slot.frame;
        if (overview.desktopSlot == slot) return overview.origin.frame;
        if (overview.origin == slot) return overview.coveredFrame;
        return slot.frame;
    }

    private void applySlotFrame(SurfaceControl.Transaction transaction, Slot slot) {
        if (platform.isNativeFreeformTask(slot.task.container())) {
            platform.releaseNativeFreeform(slot.task, transaction);
            return;
        }
        Rect frame = platform.isAttached(slot.task) ? presentationFrame(slot) : null;
        platform.applyFrame(transaction, slot.task, frame, surfaceLayer(slot), slot.task == fullscreenExitTask,
                slot == pinnedWindow, slot.task != fullscreenExitTask && holdLaunchFrame(slot), dockPresentation);
        if (slot == pinnedWindow && frame != null && !frame.isEmpty()) publishPinnedContentAspect(slot);
    }

    private void publishPinnedContentAspect(Slot slot) {
        if (pinnedAspectCallbackUnavailable || closed || closing || !navigationActive) return;
        float ratio = platform.pinnedContentAspectRatio(slot.task);
        float previous = slot.lastPublishedPinnedAspect;
        if (!(ratio > 0f) || !Float.isFinite(ratio) || (previous > 0f && (ratio > 1f) == (previous > 1f)
                && Math.abs(ratio - previous) <= previous * .01f)) return;
        try {
            client.onPinnedContentAspectRatio(control, slot.index, slot.request, ratio);
            slot.lastPublishedPinnedAspect = ratio;
        } catch (RemoteException | RuntimeException unavailable) {
            // Optional callback; an older client can still use the existing pin command.
            pinnedAspectCallbackUnavailable = true;
        }
    }

    private boolean holdLaunchFrame(Slot slot) {
        if (slot.launchReveal == null) return false;
        WorkspaceLaunchReveal.Readiness readiness = platform.launchWindowReadiness(slot.task);
        boolean waiting = slot.launchReveal.hold(readiness, SystemClock.uptimeMillis());
        String stage = waiting ? "await_draw" : readiness == WorkspaceLaunchReveal.Readiness.WAITING
                ? "watchdog" : readiness == WorkspaceLaunchReveal.Readiness.DRAWN ? "first_draw" : "unobservable";
        if (!stage.equals(slot.lastLaunchDiagnostic)) {
            slot.lastLaunchDiagnostic = stage;
            WorkspaceDiagnostics.info("task_reveal", "stage=" + stage + " host=" + host
                    + " slot=" + slot.index + " request=" + slot.request + " task=" + slot.task.id());
        }
        return waiting;
    }

    private void finishEntryCanvas(Slot slot) {
        synchronized (platform.lock) {
            if (slots[slot.index] != slot || !navigationActive || closed || closing
                    || returning != null || animating || !isVisibleTask(slot)) return;
            try {
                BitSet onlyEntryTask = new BitSet(slots.length);
                onlyEntryTask.set(slot.index);
                applySurfaces(onlyEntryTask);
                WorkspaceDiagnostics.info("workspace_entry", "stage=entry_canvas_settled task=" + slot.task.id());
            } catch (RuntimeException failure) {
                Log.w(TAG, "Could not settle entry canvas", failure);
                schedulePoll(0L);
            }
        }
    }

    private void adaptSlotCanvas(Slot slot) {
        if (slot != pinnedWindow && slot.entryCanvasUntil > SystemClock.uptimeMillis()) return;
        if (slot.task != fullscreenExitTask) {
            Rect frame = presentationFrame(slot);
            if (slot != pinnedWindow && slot.exchangeTarget != null) {
                if (slot.exchangeTarget.equals(frame)) {
                    slot.exchangeStart = null;
                    return;
                }
                if (slot.exchangeStart != null && slot.exchangeStart.equals(frame)) return;
                slot.exchangeStart = null;
                slot.exchangeTarget = null;
            }
            adaptPresentationCanvas(slot.task, frame, slot == pinnedWindow);
        }
    }

    private void finishPinnedResize() {
        synchronized (platform.lock) {
            deferringCanvasForPinnedResize = false;
            if (closed || closing || !navigationActive || returning != null || animating) return;
            try {
                platform.deferWindowLayout();
                try {
                    applySurfaces();
                    platform.refreshWorkspaceInput();
                    Log.i(TAG, "Settled app canvases after pinned resize for host #" + host);
                    logPlacement(true, "pin_resize_finished");
                } finally {
                    platform.continueWindowLayout();
                }
            } catch (RuntimeException failure) {
                Log.w(TAG, "Cannot settle app canvases after pinned resize", failure);
                schedulePoll(0L);
            }
        }
    }

    private void adaptPresentationCanvas(WorkspacePlatformTasks.Task task, Rect frame, boolean pinned) {
        // Keep dragging live, but reflow application content only after the strip settles.
        if (!pinned && deferringCanvasForPinnedResize) return;
        if (WorkspaceTaskFrame.preservesNativeCanvas(preserveTaskCanvas, pinned)) {
            platform.restoreCanvas(task);
        } else {
            platform.adaptCanvas(task, frame);
        }
    }

    private void setFullscreenExitTarget(Slot slot) {
        WorkspacePlatformTasks.Task previous = fullscreenExitTask;
        fullscreenExitTask = isVisibleTask(slot) && overview == null ? slot.task : null;
        if (fullscreenExitTask == previous) return;
        if (fullscreenExitTask != null) {
            clearWindowImePlacement();
            platform.prepareFullscreenExit(fullscreenExitTask);
        } else if (previous != null) {
            applySurfaces();
        }
    }

    private void applyTemporaryOverviewFrame(SurfaceControl.Transaction transaction) {
        if (overview == null || !overview.showing || overview.desktopSlot != null) return;
        Rect frame = platform.isAttached(overview.task) ? overview.origin.frame : null;
        platform.applyFrame(transaction, overview.task, frame, slots.length + 2);
    }

    private void applySurfaces() {
        applySurfaces(null);
    }

    private void applySurfaces(BitSet selection) {
        try (SurfaceControl.Transaction transaction = new SurfaceControl.Transaction()) {
            for (Slot slot : slots) {
                if (slot == null || (selection != null && !selection.get(slot.index)) || slot.task == null
                        || slot.releasing || !platform.isAttached(slot.task)) continue;
                if (!animating) adaptSlotCanvas(slot);
                applySlotFrame(transaction, slot);
                // The transaction already moves the live layers. Only settled placements
                // need an extra WindowManager pass for configuration or visibility changes.
                if (!animating) platform.scheduleAnimation(slot.task);
            }
            if (overview != null && overview.showing && overview.desktopSlot == null) {
                if (platform.isAttached(overview.task)) {
                    adaptPresentationCanvas(overview.task, overview.origin.frame, false);
                }
                applyTemporaryOverviewFrame(transaction);
                platform.scheduleAnimation(overview.task);
            }
            if (windowImeEnabled) stageWindowIme(platform.defaultDisplay(), transaction);
            transaction.apply();
        }
    }

    private void release(int index, long request, boolean dismiss) throws ReflectiveOperationException {
        Slot slot = match(index, request);
        if (slot == null) return;
        slot.releasing = true;
        try {
            if (slot.task != null) {
                if (platform.isNativeFreeformTask(slot.task.container())) {
                    platform.releaseNativeFreeform(slot.task, platform.syncTransaction(slot.task.surfaceContainer()));
                } else if (dismiss && !slot.task.home()) platform.dismiss(slot.task);
                else {
                    platform.restore(List.of(slot.task), null);
                    Log.i(TAG, "Returned workspace task #" + slot.task.id() + " to background");
                }
            }
        } finally {
            slot.releasing = false;
        }
        platform.forgetFrame(slot.task);
        if (interactive == slot) interactive = null;
        if (pinnedWindow == slot) {
            pinnedWindow = null;
            pinnedMain = null;
            pendingPinAdmission = null;
        } else if (pinnedMain == slot) {
            pinnedMain = null;
        }
        slots[index] = null;
        slot.cancelled = true;
        platform.refreshWorkspaceInput();
    }

    private void beginReturn(long operation, Slot focus) {
        beginReturn(operation, focus, null);
    }

    private void beginReturn(long operation, Slot focus, List<ReturnedTask> history) {
        if (returning != null) {
            notifyReturned(operation, false);
            return;
        }
        returning = new ReturnRequest(operation, focus, history);
        clearWindowImePlacement();
        pending.removeIf(WorkspaceNativeSession::isWaitingForLaunchConfirmation);
        for (Slot pendingSlot : pending) pendingSlot.cancelled = true;
        if (pending.isEmpty()) finishReturn();
        else schedulePoll(0L);
    }

    private static boolean isWaitingForLaunchConfirmation(Slot slot) {
        // The system owns the prompt. No app surface has been adopted in this slot yet.
        return slot.confirmationActivity != null && slot.launchedContainer == null && slot.task == null;
    }

    private void finishReturn() {
        ReturnRequest request = returning;
        if (request == null) return;
        long started = SystemClock.uptimeMillis();
        returning = null;
        WorkspacePlatformTasks.Task focused = request.focus() == null ? null : request.focus().task;
        boolean returned = restore(focused, !closing);
        if (returned && request.history() != null) {
            saveReturnedHistory(request.history());
            StringJoiner savedPositions = new StringJoiner(", ", "[", "]");
            for (ReturnedTask entry : returnedTasks.values()) {
                savedPositions.add(entry.position() + "=#" + entry.task().id());
            }
            Log.i(TAG, "Saved workspace history for host #" + host + ": " + savedPositions);
            WorkspaceDiagnostics.info("history_return", "host=" + host + " tasks=" + returnedTasks.size()
                    + " elapsedMs=" + (SystemClock.uptimeMillis() - started));
        }
        notifyReturned(request.operation(), returned);
        if (closing && returned) disconnect(false);
        else if (closing || !nativeTasks().isEmpty()) schedulePoll(350L);
    }

    private void saveReturnedHistory(List<ReturnedTask> current) {
        // A quick exit can happen before the host submits all of its previous history.
        List<ReturnedTask> unclaimed = new ArrayList<>(returnedTasks.values());
        unclaimed.sort(java.util.Comparator.comparingInt(ReturnedTask::position));
        returnedTasks.clear();
        BitSet used = new BitSet(slots.length + 1);
        for (ReturnedTask entry : current) {
            used.set(entry.position());
            returnedTasks.put(entry.task().id(), entry);
        }
        for (ReturnedTask entry : unclaimed) {
            if (returnedTasks.containsKey(entry.task().id())) continue;
            int position = used.get(entry.position()) ? used.nextClearBit(2) : entry.position();
            if (position > slots.length) continue;
            used.set(position);
            returnedTasks.put(entry.task().id(), new ReturnedTask(entry.task(), position));
        }
    }

    private boolean restore(WorkspacePlatformTasks.Task focus, boolean notify) {
        List<WorkspacePlatformTasks.Task> tasks = nativeTasks();
        restoringTasks = true;
        setReleasing(true);
        try {
            clearWindowImePlacement();
            platform.clearWorkspaceStatusBarLayers();
            platform.clearWorkspaceWindowLayers();
            if (!tasks.isEmpty()) platform.restore(tasks, tasks.contains(focus) ? focus : null, focus == null);
        } catch (RuntimeException failure) {
            Log.e(TAG, "Native workspace could not restore tasks", failure);
            return false;
        } finally {
            setReleasing(false);
            restoringTasks = false;
        }
        for (int index = 0; index < slots.length; index++) {
            Slot slot = slots[index];
            slots[index] = null;
            if (slot == null) continue;
            platform.forgetFrame(slot.task);
            if (notify) report(index, slot.request, null, null);
        }
        desktopLaunches.clear();
        clearOverview();
        if (!tasks.isEmpty()) Log.i(TAG, "Returned workspace tasks, count=" + tasks.size()
                + ", foreground=" + (focus == null ? "unchanged" : "#" + focus.id()));
        interactive = null;
        pinnedWindow = null;
        pinnedMain = null;
        pendingPinAdmission = null;
        animationForeground = null;
        fullscreenExitTask = null;
        animating = false;
        if (!tasks.isEmpty()) platform.refreshWorkspaceInput();
        return true;
    }

    private void setReleasing(boolean releasing) {
        for (Slot slot : slots) {
            if (slot != null) slot.releasing = releasing;
        }
    }

    boolean retire(boolean reload) {
        synchronized (platform.lock) {
            if (closed) return true;
            if (pending.stream().anyMatch(slot -> !isWaitingForLaunchConfirmation(slot))) return false;
            WorkspacePlatformTasks.Task target = interactive != null && isForeground() ? interactive.task : null;
            if (!restore(target, !reload)) return false;
            pending.clear();
            disconnect(reload);
            return true;
        }
    }

    private void onClientDied() {
        synchronized (platform.lock) {
            if (closed) return;
            closing = true;
            if (returning == null) beginReturn(0L, isForeground() ? interactive : null);
        }
    }

    private void disconnect(boolean reload) {
        if (reload) {
            try {
                client.onBackendReloading(control);
            } catch (RemoteException failure) {
                Log.d(TAG, "Workspace UI already left during reload", failure);
            }
        }
        closed = true;
        try {
            platform.clearWorkspaceWindowLayers();
        } catch (RuntimeException failure) {
            Log.w(TAG, "Cannot restore workspace overlay layers for host #" + host, failure);
        }
        orientationSensor.disable();
        main.removeCallbacks(poll);
        if (linked) client.asBinder().unlinkToDeath(death, 0);
        onClosed.accept(this);
    }

    private List<WorkspacePlatformTasks.Task> nativeTasks() {
        List<WorkspacePlatformTasks.Task> tasks = new ArrayList<>(slots.length);
        for (Slot slot : slots) {
            if (slot != null && slot.task != null) tasks.add(slot.task);
        }
        for (DesktopLaunch launch : desktopLaunches.values()) {
            if (launch.task() != null) tasks.add(launch.task());
        }
        if (overview != null && overview.showing && overview.desktopSlot == null) tasks.add(overview.task);
        return tasks;
    }

    private void schedulePoll(long delay) {
        if (delay == 0L) main.removeCallbacks(poll);
        if (!closed && !main.hasCallbacks(poll)) main.postDelayed(poll, delay);
    }

    private void poll() {
        synchronized (platform.lock) {
            if (closed) return;
            try {
                if (overview != null && overview.showing
                        && (!platform.isAttached(overview.task) || !isVisibleTask(overview.origin))) {
                    finishOverview();
                }
                if (returning == null) expireDesktopLaunches(SystemClock.uptimeMillis());
                boolean appeared = resolvePending(null);
                for (Slot slot : slots) {
                    if (slot == null || slot.task == null || slot.launchReveal == null) continue;
                    if (!holdLaunchFrame(slot)) {
                        slot.launchReveal = null;
                        appeared = true;
                    }
                }
                if (appeared) applySurfaces();
                if (allWindowsTouch || isVisibleTask(pinnedWindow)) syncDirectFocus(platform.focusedTask());
                for (Slot slot : slots.clone()) {
                    if (slot == null || slot.task == null) continue;
                    if (!platform.isAttached(slot.task)) {
                        endSlot(slot);
                    } else if (navigationActive && !closing && returning == null && !slot.releasing) {
                        platform.refreshTaskRotation(slot.task, sensorLandscapeRotation);
                        if (!animating) adaptSlotCanvas(slot);
                    }
                }
                if (pending.isEmpty()) {
                    if (returning != null) finishReturn();
                    else if (closing) beginReturn(0L, null);
                }
            } catch (ReflectiveOperationException | RuntimeException failure) {
                Log.w(TAG, "Cannot reconcile workspace task lifecycle", failure);
            }
            if (java.util.Arrays.stream(slots).anyMatch(slot -> slot != null && slot.launchReveal != null)) {
                schedulePoll(32L);
            } else if (!pending.isEmpty()) schedulePoll(80L);
            else if (!nativeTasks().isEmpty() || closing || returning != null) schedulePoll(350L);
        }
    }

    private Slot visibleSlotForTask(Object task) {
        if (task == null) return null;
        for (Slot slot : slots) {
            if (isVisibleTask(slot) && slot.task.container() == task) return slot;
        }
        return null;
    }

    private void syncDirectFocus(Object task) {
        if ((!allWindowsTouch && !isVisibleTask(pinnedWindow)) || !navigationActive || closed || closing || returning != null
                || animating || overview != null || homeRecents != null) return;
        Slot next = visibleSlotForTask(task);
        if (next == null || next == interactive || !acceptsDirectTouch(next)) return;
        if (!allWindowsTouch && confirmedInputFocus() != next) return;
        interactive = next;
        focusGeneration++;
        if (pinnedWindow != null) platform.scheduleWindowImePlacement();
        try {
            client.onDirectFocusChanged(control, next.index, next.request);
        } catch (RemoteException failure) {
            post(this::onClientDied);
        }
    }

    void taskMovedToBack(Object task) {
        synchronized (platform.lock) {
            Slot slot = interactive;
            if (closed || closing || !navigationActive || returning != null || slot == null
                    || slot.releasing || slot.task.home() || slot.task.container() != task) return;
            post(() -> {
                synchronized (platform.lock) {
                    if (closed || closing || returning != null || slots[slot.index] != slot || slot.releasing) return;
                    try {
                        endSlot(slot);
                        Log.i(TAG, "Released workspace task #" + slot.task.id() + " after move to back");
                    } catch (ReflectiveOperationException | RuntimeException failure) {
                        Log.w(TAG, "Cannot release workspace task moved to back", failure);
                    }
                }
            });
        }
    }

    private void endSlot(Slot slot) throws ReflectiveOperationException {
        // A HOME root can outlive its leaf and still require surface restoration.
        release(slot.index, slot.request, false);
        report(slot.index, slot.request, null, null);
    }

    private boolean resolvePending(Slot requested) throws ReflectiveOperationException {
        boolean appeared = false;
        for (int i = pending.size() - 1; i >= 0; i--) {
            Slot slot = pending.get(i);
            if (requested != null && slot != requested) continue;
            WorkspacePlatformTasks.Task task = platform.findLaunched(slot.cookie, slot.launchComponent, slot.launchUser, host);
            if (task == null && slot.launchedContainer != null) {
                task = platform.adoptRequestedLaunch(slot.launchedContainer, slot.launchComponent, slot.launchUser, host);
            }
            if (task == null && SystemClock.uptimeMillis() < slot.expiresAt) continue;
            Slot owner = task == null ? null : boundSlot(task);
            boolean staged = task != null && stagedDesktopLaunch(task.container()) != null;
            if (slot.cancelled || slots[slot.index] != slot) {
                if (task != null && owner == null && !staged) platform.restore(List.of(task), null);
                if (slots[slot.index] == slot) slots[slot.index] = null;
            } else if (task == null) {
                slots[slot.index] = null;
                report(slot.index, slot.request, null, "未找到与启动请求对应的任务");
            } else if (owner != null || staged) {
                slots[slot.index] = null;
                report(slot.index, slot.request, null, "该任务已在工作台中");
                if (owner != null) {
                    try {
                        client.onDesktopTaskLaunched(control, null, null, null, task.id());
                    } catch (RemoteException failure) {
                        post(this::onClientDied);
                    }
                }
            } else {
                slot.task = task;
                slot.launchReveal = new WorkspaceLaunchReveal(SystemClock.uptimeMillis());
                try {
                    // Write the slot presentation into WM's transaction before refreshing visibility.
                    boolean visibilityChanged = platform.stagePresentation(task);
                    applySlotFrame(platform.syncTransaction(task.surfaceContainer()), slot);
                    if (visibilityChanged) platform.refreshActivityVisibility();
                } catch (RuntimeException failure) {
                    release(slot.index, slot.request, false);
                    pending.remove(i);
                    report(slot.index, slot.request, null, "无法显示已启动的任务");
                    Log.w(TAG, "Cannot present launched task #" + task.id(), failure);
                    continue;
                }
                appeared = true;
                returnedTasks.remove(task.id());
                Log.i(TAG, "Bound native task #" + task.id() + " in slot " + slot.index
                        + ", canvas=" + task.canvas() + ", frame=" + slot.frame);
                if (slot.choosesProfile) {
                    try {
                        client.onLaunchProfileResolved(slot.index, slot.request,
                                WorkspacePlatformTasks.userHandle(slot.launchUser));
                    } catch (RemoteException failure) {
                        post(this::onClientDied);
                    }
                }
                report(slot.index, slot.request, task, null);
                if (interactive != null && !platform.isSharePanelFocused()) platform.focus(interactive.task);
            }
            pending.remove(i);
        }
        return appeared;
    }

    private Slot boundSlot(WorkspacePlatformTasks.Task task) {
        for (Slot slot : slots) {
            if (slot != null && slot.task != null && slot.task.container() == task.container()) return slot;
        }
        return null;
    }

    private void dispatchBack() throws ReflectiveOperationException {
        if (!navigationActive || closing || returning != null) return;
        if (platform.isWorkspaceMoveWindowOpen(host)) {
            try {
                client.onEdgeBack(control);
            } catch (RemoteException failure) {
                post(this::onClientDied);
            }
            return;
        }
        if (overview != null) {
            finishOverview();
            return;
        }
        List<Object> visible = new ArrayList<>(slots.length);
        for (Slot slot : slots) {
            if (isVisibleTask(slot)) visible.add(slot.task.container());
        }
        if (visible.isEmpty()) return;
        if (back == null) back = new WorkspaceBackDispatcher(loader, main);
        Object lastInteractive = interactive == null ? null : interactive.task.container();
        back.dispatch(platform.service, platform.lock, host, uid, visible, lastInteractive,
                this::ownsBackTarget, platform::focusContainer);
    }

    private boolean ownsBackTarget(Object task) {
        if (!navigationActive || closing || closed || returning != null) return false;
        for (Slot slot : slots) {
            if (slot != null && slot.task != null && slot.task.container() == task) {
                return isVisibleTask(slot);
            }
        }
        return false;
    }

    private boolean isVisibleTask(Slot slot) {
        return slot != null && slot.task != null && !slot.releasing && !slot.frame.isEmpty()
                && platform.isAttached(slot.task);
    }

    private Slot match(int slot, long request) {
        if (slot < 0 || slot >= slots.length) return null;
        Slot match = slots[slot];
        return match != null && match.request == request ? match : null;
    }

    private void report(int slot, long request, WorkspacePlatformTasks.Task task, String error) {
        WorkspaceDiagnostics.info("task_binding", "host=" + host + " slot=" + slot + " request=" + request
                + " task=" + (task == null ? WorkspaceWindowProtocol.NO_TASK : task.id())
                + " result=" + (error != null ? "rejected" : task == null ? "cleared" : "bound"));
        try {
            client.onTaskState(slot, request, task == null ? WorkspaceWindowProtocol.NO_TASK : task.id(), error);
        } catch (RemoteException failure) {
            post(this::onClientDied);
        }
    }

    private List<WorkspaceTaskHistoryEntry> taskHistory() {
        List<WorkspaceTaskHistoryEntry> history = new ArrayList<>(returnedTasks.size());
        var iterator = returnedTasks.values().iterator();
        while (iterator.hasNext()) {
            ReturnedTask returned = iterator.next();
            try {
                WorkspaceTaskHistoryEntry entry = platform.describeReturnedTask(returned.task(), returned.position());
                if (entry == null) iterator.remove();
                else history.add(entry);
            } catch (ReflectiveOperationException | RuntimeException failure) {
                Log.w(TAG, "Cannot describe returned task #" + returned.task().id(), failure);
            }
        }
        history.sort(java.util.Comparator.comparingInt(entry -> entry.position));
        return history;
    }

    private void notifyReturned(long operation, boolean success) {
        if (operation == 0L) return;
        try {
            client.onTasksReturned(operation, success, success ? taskHistory() : List.of());
        } catch (RemoteException failure) {
            post(this::onClientDied);
        }
    }

    private void post(Runnable action) { main.post(action); }

    private static final class HomeRecents {
        final Object transition;
        final Object desktop;
        final Object source;
        boolean committed;
        boolean restoreFocus;
        Slot homeTarget;

        HomeRecents(Object transition, Object desktop, Object source) {
            this.transition = transition;
            this.desktop = desktop;
            this.source = source;
        }
    }

    private static final class Overview {
        final IWorkspaceRecentsCallback callback;
        final WorkspacePlatformTasks.Task task;
        final Slot desktopSlot;
        final Slot origin;
        final long deadline = SystemClock.uptimeMillis() + WorkspaceWindowProtocol.RECENTS_HANDOFF_TIMEOUT_MS;
        final Rect coveredFrame = new Rect();
        boolean presentationRequested;
        boolean showing;
        boolean selectionPending;

        Overview(IWorkspaceRecentsCallback callback, WorkspacePlatformTasks.Task task, Slot desktopSlot, Slot origin) {
            this.callback = callback;
            this.task = task;
            this.desktopSlot = desktopSlot;
            this.origin = origin;
        }

        boolean matches(Object container) {
            return container == task.container() || container == task.surfaceContainer();
        }
    }

    private interface Operation { void run() throws ReflectiveOperationException; }

    private final class Control extends IWorkspaceWindowControl.Stub {
        private AnimationPlacement pendingAnimationPlacement;

        private synchronized void submit(int slot, long request, Operation action) {
            if (Binder.getCallingUid() != uid) return;
            // Commands and settled frames divide animation batches so they retain binder order.
            pendingAnimationPlacement = null;
            enqueue(slot, request, action);
        }

        private void enqueue(int slot, long request, Operation action) {
            post(() -> {
                synchronized (platform.lock) {
                    if (closed) return;
                    try {
                        action.run();
                    } catch (ReflectiveOperationException | RuntimeException failure) {
                        if (slot >= 0 && match(slot, request) == null) {
                            report(slot, request, null, "系统窗口操作失败");
                        }
                        Throwable cause = failure.getCause();
                        WorkspaceDiagnostics.info("native_command", "result=exception host=" + host
                                + " slot=" + slot + " request=" + request
                                + " type=" + failure.getClass().getSimpleName()
                                + " cause=" + (cause == null ? "none" : cause.getClass().getSimpleName()));
                        Log.e(TAG, "Native workspace command failed, slot=" + slot, failure);
                    }
                }
            });
        }

        @Override public void adopt(int slot, long request, int taskId, ComponentName top, long capturedAt) {
            submit(slot, request, () -> WorkspaceNativeSession.this.adopt(slot, request, taskId, top, capturedAt));
        }

        @Override public void launch(int slot, long request, ComponentName component, PendingIntent intent,
                                     Rect canvas, Rect frame) {
            submit(slot, request, () -> WorkspaceNativeSession.this.launch(slot, request, component, intent, canvas, frame));
        }

        @Override public void launchInTask(int slot, long request, PendingIntent intent) {
            submit(slot, request, () -> {
                Slot target = match(slot, request);
                if (!isVisibleTask(target) || target.task.home() || !navigationActive
                        || closing || returning != null || overview != null || intent == null
                        || intent.getCreatorUid() != uid || !intent.isActivity() || !intent.isImmutable()
                        || !platform.isWorkspaceFocused(host, nativeTasks())) return;
                platform.launchInTask(target.task, intent);
                Log.i(TAG, "Routed share into workspace task #" + target.task.id());
            });
        }

        @Override public void preserveCanvasForExchange(int firstSlot, long firstRequest, Rect firstFrame,
                                                        int secondSlot, long secondRequest, Rect secondFrame) {
            submit(-1, 0L, () -> {
                Slot first = match(firstSlot, firstRequest);
                Slot second = match(secondSlot, secondRequest);
                if (first == second || first == pinnedWindow || second == pinnedWindow || !navigationActive
                        || closing || returning != null || overview != null || !validFrame(firstFrame)
                        || !validFrame(secondFrame) || first == null || first.task == null || first.releasing
                        || second == null || second.task == null || second.releasing
                        || platform.isNativeFreeformTask(first.task.container())
                        || platform.isNativeFreeformTask(second.task.container())
                        || !platform.isAttached(first.task) || !platform.isAttached(second.task)) return;
                first.exchangeStart = new Rect(first.frame);
                first.exchangeTarget = new Rect(firstFrame);
                second.exchangeStart = new Rect(second.frame);
                second.exchangeTarget = new Rect(secondFrame);
                WorkspaceDiagnostics.info("workspace_exchange", "stage=hold_canvas host=" + host
                        + " outgoing=" + first.index + "/" + first.request + "/" + first.task.id()
                        + " incoming=" + second.index + "/" + second.request + "/" + second.task.id());
                Log.i(TAG, "Retaining canvases for workspace exchange #" + first.task.id()
                        + " and #" + second.task.id());
            });
        }

        @Override public synchronized void place(int[] indexes, long[] requests, List<Rect> frames,
                                                  int focus, boolean settled) {
            placeWithPinnedWindow(indexes, requests, frames, focus, settled, -1, -1);
        }

        @Override public synchronized void placeWithPinnedWindow(int[] indexes, long[] requests, List<Rect> frames,
                                                                   int focus, boolean settled, int main, int pinned) {
            Operation action = () -> WorkspaceNativeSession.this.place(indexes, requests, frames, focus, settled, main, pinned);
            if (settled) {
                submit(-1, 0L, action);
                return;
            }
            if (Binder.getCallingUid() != uid) return;
            if (pendingAnimationPlacement != null) {
                pendingAnimationPlacement.latest = action;
                return;
            }
            AnimationPlacement batch = new AnimationPlacement();
            batch.latest = action;
            pendingAnimationPlacement = batch;
            enqueue(-1, 0L, () -> takeAnimationPlacement(batch).run());
        }

        private synchronized Operation takeAnimationPlacement(AnimationPlacement batch) {
            if (pendingAnimationPlacement == batch) pendingAnimationPlacement = null;
            return batch.latest;
        }

        @Override public void setFullscreenExitTarget(int slot, long request) {
            submit(slot, request, () -> {
                if (!closing && returning == null) {
                    WorkspaceNativeSession.this.setFullscreenExitTarget(match(slot, request));
                }
            });
        }

        @Override public void release(int slot, long request, boolean dismiss) {
            submit(slot, request, () -> WorkspaceNativeSession.this.release(slot, request, dismiss));
        }

        @Override public void returnTasks(long operation, int focus, long request,
                                          int[] positions, long[] requests) {
            submit(-1, 0L, () -> {
                if (positions == null || requests == null || positions.length == 0
                        || positions.length > slots.length || requests.length != positions.length) {
                    notifyReturned(operation, false);
                    return;
                }
                List<ReturnedTask> history = new ArrayList<>();
                for (int index = 0; index < positions.length; index++) {
                    Slot slot = match(index, requests[index]);
                    if (slot != null && slot.task != null && !slot.task.home() && positions[index] >= 0
                            && positions[index] <= slots.length) {
                        history.add(new ReturnedTask(slot.task, positions[index]));
                    }
                }
                beginReturn(operation, match(focus, request), history);
            });
        }

        @Override public void attachHome(int slot, long request, ComponentName component, Rect frame) {
            submit(slot, request, () -> WorkspaceNativeSession.this.attachHome(slot, request, component, frame));
        }

        @Override public void launchDesktop(int slot, long request, IBinder ticket, Rect frame) {
            submit(slot, request, () -> WorkspaceNativeSession.this.launchDesktop(slot, request, ticket, frame));
        }

        @Override public void reattach(int slot, long request, int taskId, Rect frame) {
            submit(slot, request, () -> WorkspaceNativeSession.this.reattach(
                    new int[]{slot}, new long[]{request}, new int[]{taskId}, java.util.Collections.singletonList(frame)));
        }

        @Override public boolean reattachBatch(int[] slots, long[] requests, int[] taskIds, List<Rect> frames) {
            if (Binder.getCallingUid() != uid) return false;
            submit(-1, 0L, () -> WorkspaceNativeSession.this.reattach(slots, requests, taskIds, frames));
            return true;
        }

        @Override public boolean supportsParkedReattachment() { return Binder.getCallingUid() == uid; }

        @Override public boolean supportsPinnedWindow() { return Binder.getCallingUid() == uid && supportsPinnedWindow; }

        @Override public void dispatchBack() { submit(-1, 0L, WorkspaceNativeSession.this::dispatchBack); }

        @Override public void focusWorkspaceSettings() {
            submit(-1, 0L, () -> {
                if (navigationActive && !closing && returning == null && overview == null
                        && platform.isWorkspaceFocused(host, nativeTasks())) {
                    focusGeneration++;
                    platform.focusWorkspaceHost(host);
                }
            });
        }

        @Override public void setAllWindowsTouch(boolean enabled) {
            submit(-1, 0L, () -> {
                if (allWindowsTouch == enabled) return;
                allWindowsTouch = enabled;
                if (!nativeTasks().isEmpty()) applySurfaces();
                platform.refreshWorkspaceInput();
                Log.i(TAG, "Workspace all-window touch " + (enabled ? "enabled" : "disabled") + " for host #" + host);
            });
        }

        @Override public void setDockPresentation(boolean enabled) {
            submit(-1, 0L, () -> {
                if (dockPresentation == enabled) return;
                dockPresentation = enabled;
                canvasPolicyChanged = true;
                WorkspaceDiagnostics.info("dock_composition", "host=" + host + " enforceViewportCrop=" + enabled);
            });
        }

        @Override public void deferCanvasForPinnedResize() {
            submit(-1, 0L, () -> {
                if (!navigationActive || closing || returning != null || !isVisibleTask(pinnedWindow)) return;
                if (!deferringCanvasForPinnedResize) {
                    deferringCanvasForPinnedResize = true;
                    Log.i(TAG, "Keeping app canvases stable during pinned resize for host #" + host);
                }
                main.removeCallbacks(finishPinnedResize);
                main.postDelayed(finishPinnedResize, 200L);
            });
        }

        @Override public void setPreserveTaskCanvas(boolean enabled) {
            submit(-1, 0L, () -> {
                if (preserveTaskCanvas == enabled) return;
                preserveTaskCanvas = enabled;
                canvasPolicyChanged = true;
                Log.i(TAG, "Workspace task canvas " + (enabled ? "preserved" : "fitted") + " for host #" + host);
            });
        }

        @Override public void setWindowImeEnabled(boolean enabled) {
            submit(-1, 0L, () -> {
                if (enabled && !supportsWindowIme) {
                    WorkspaceDiagnostics.info("window_ime", "result=unsupported");
                    return;
                }
                if (windowImeEnabled == enabled) return;
                windowImeEnabled = enabled;
                if (enabled) platform.scheduleWindowImePlacement();
                else clearWindowImePlacement();
                WorkspaceDiagnostics.info("window_ime", "enabled=" + enabled);
            });
        }

        @Override public boolean dispatchHome() {
            if (Binder.getCallingUid() != uid) return false;
            return WorkspaceNativeSession.this.dispatchHome();
        }

        @Override public boolean ownsBottomGesture() {
            if (Binder.getCallingUid() != uid) return false;
            synchronized (platform.lock) {
                return returning == null && ownsSystemNavigation();
            }
        }

        @Override public boolean ownsEdgeBackGesture() {
            return Binder.getCallingUid() == uid && WorkspaceNativeSession.this.ownsEdgeBackGesture();
        }

        @Override public boolean holdEdgeBackGesture(long downTime) {
            if (downTime < 0 || !ownsEdgeBackGesture()) return false;
            launcherEdgeDownTime = downTime;
            return true;
        }

        @Override public boolean ownsEdgeBackGestureAt(float x, float y, long downTime) {
            if (Binder.getCallingUid() != uid || !Float.isFinite(x) || !Float.isFinite(y)
                    || x < 0f || y < 0f || !WorkspaceNativeSession.this.ownsEdgeBackGesture()) return false;
            synchronized (platform.lock) {
                String owner = platform.systemTouchOwnerAt(x, y);
                if (owner != null) {
                    WorkspaceDiagnostics.info("edge_back", "stage=yield owner=" + owner
                            + " stream=" + downTime + " observer=launcher");
                    return false;
                }
                if (downTime >= 0L) launcherEdgeDownTime = downTime;
                return true;
            }
        }

        @Override public boolean isInputMethodTouch(float x, float y) {
            if (Binder.getCallingUid() != uid) return false;
            synchronized (platform.lock) {
                return !closed && !closing && platform.isInputMethodTouch(x, y);
            }
        }

        @Override public List<WorkspaceRunningTask> getRunningTasks() {
            if (Binder.getCallingUid() != uid) return null;
            boolean forDock;
            synchronized (platform.lock) {
                if (closed || closing) return null;
                forDock = dockPresentation;
            }
            long identity = Binder.clearCallingIdentity();
            try {
                return forDock ? platform.dockRunningTasks(user) : platform.runningTasks(user);
            } catch (ReflectiveOperationException | RuntimeException failure) {
                Log.w(TAG, "Cannot read running tasks for workspace", failure);
                return null;
            } finally {
                Binder.restoreCallingIdentity(identity);
            }
        }

        @Override public android.hardware.HardwareBuffer captureDockPreview(
                ComponentName component, int appUser, int preferredTaskId) {
            if (Binder.getCallingUid() != uid || component == null || appUser < 0) return null;
            String pkg = component.getPackageName();
            if (WorkspaceWindowProtocol.APP.equals(pkg) || "android".equals(pkg)
                    || "com.android.systemui".equals(pkg)) return null;
            long identity = Binder.clearCallingIdentity();
            try {
                if (!platform.canDismissDockProfile(user, appUser)) return null;
                final int taskId;
                synchronized (platform.lock) {
                    if (closed || closing || !navigationActive || !dockPresentation || returning != null
                            || overview != null || !platform.isWorkspaceFocused(host, nativeTasks())) return null;
                    taskId = platform.resolveDockTask(appUser, component, preferredTaskId, host);
                    if (!platform.dockSnapshotAllowed(taskId, appUser, pkg, host)) return null;
                }
                android.hardware.HardwareBuffer buffer = platform.captureDockPreview(taskId);
                synchronized (platform.lock) {
                    if (closed || closing || !dockPresentation || returning != null
                            || !platform.dockSnapshotAllowed(taskId, appUser, pkg, host)) return null;
                }
                return buffer;
            } catch (ReflectiveOperationException | RuntimeException failure) {
                WorkspaceDiagnostics.info("dock_preview", "stage=unavailable type=" + failure.getClass().getSimpleName());
                return null;
            } finally {
                Binder.restoreCallingIdentity(identity);
            }
        }

        @Override public int dismissDockTask(ComponentName component, int appUser, int preferredTaskId,
                                            boolean forceStop) {
            // Temporary hiding belongs to the Dock UI; never remove a task for that mode.
            if (Binder.getCallingUid() != uid || component == null || appUser < 0 || !forceStop) return -1;
            String packageName = component.getPackageName();
            if (WorkspaceWindowProtocol.APP.equals(packageName) || "android".equals(packageName)
                    || "com.android.systemui".equals(packageName)) return -1;
            long identity = Binder.clearCallingIdentity();
            int taskId = -1;
            try {
                if (!platform.canDismissDockProfile(user, appUser)) {
                    WorkspaceDiagnostics.info("dock_dismiss", "stage=rejected reason=profile");
                    return -1;
                }
                synchronized (platform.lock) {
                    if (closed || closing || !navigationActive || !dockPresentation || returning != null
                            || overview != null || !platform.isWorkspaceFocused(host, nativeTasks())) {
                        WorkspaceDiagnostics.info("dock_dismiss", "stage=rejected reason=workspace_not_ready"
                                + " preferred=" + preferredTaskId + " forceStop=" + forceStop);
                        return -1;
                    }
                    taskId = platform.resolveDockTask(appUser, component, preferredTaskId, host);
                    if (taskId < 0) {
                        WorkspaceDiagnostics.info("dock_dismiss", "stage=rejected reason=no_unique_task"
                                + " preferred=" + preferredTaskId + " forceStop=" + forceStop);
                        return -1;
                    }
                    if (!platform.removeDockTaskWithoutKilling(taskId, appUser, packageName, host, forceStop)) {
                        WorkspaceDiagnostics.info("dock_dismiss", "stage=rejected reason=remove_denied"
                                + " task=" + taskId + " forceStop=" + forceStop);
                        return -1;
                    }
                }
                // AMS may acquire its own lock and call back into WM. Never force-stop under the WM lock.
                if (forceStop) platform.forceStopDockApp(packageName, appUser);
                WorkspaceDiagnostics.info("dock_dismiss", "stage=complete task=" + taskId
                        + " forceStop=" + forceStop);
                return taskId;
            } catch (ReflectiveOperationException | RuntimeException failure) {
                WorkspaceDiagnostics.info("dock_dismiss", "stage=failed task=" + taskId + " forceStop="
                        + forceStop + " type=" + failure.getClass().getSimpleName());
                return -1;
            } finally {
                Binder.restoreCallingIdentity(identity);
            }
        }

        @Override public void replaceWithHome(int slot, long request) {
            submit(slot, request, () -> {
                Slot target = match(slot, request);
                if (target == interactive && isVisibleTask(target) && !target.task.home()
                        && navigationActive && !closing && returning == null && overview == null
                        && platform.isWorkspaceFocused(host, nativeTasks())) placeHome(target);
            });
        }

        @Override public boolean selectRecentTask(IBinder request, int taskId) {
            return Binder.getCallingUid() == uid && WorkspaceNativeSession.this.selectRecentTask(request, taskId);
        }

        @Override public boolean dispatchRecents(IWorkspaceRecentsCallback callback) {
            if (Binder.getCallingUid() != uid) return false;
            return WorkspaceNativeSession.this.dispatchRecents(callback);
        }

        @Override public void presentRecents(IBinder request) {
            submit(-1, 0L, () -> WorkspaceNativeSession.this.presentRecents(request));
        }

        @Override public void finishRecents(IBinder request) {
            submit(-1, 0L, () -> {
                if (overview != null && overview.callback.asBinder().equals(request)) finishOverview();
            });
        }

        @Override public boolean keepsWorkspaceOnStop() {
            return Binder.getCallingUid() == uid && WorkspaceNativeSession.this.keepsWorkspaceOnStop();
        }

        @Override public void setNavigationActive(boolean active) {
            submit(-1, 0L, () -> {
                if (navigationActive == active) return;
                navigationActive = active;
                if (active) {
                    if (orientationSensor.canDetectOrientation()) orientationSensor.enable();
                    if (!nativeTasks().isEmpty()) {
                        platform.resumeVisibleActivities();
                        schedulePoll(0L);
                    }
                } else {
                    clearWindowImePlacement();
                    platform.clearWorkspaceStatusBarLayers();
                    platform.clearWorkspaceWindowLayers();
                    orientationSensor.disable();
                    sensorLandscapeRotation = -1;
                }
                if (!nativeTasks().isEmpty()) platform.refreshWorkspaceInput();
            });
        }

        @Override public boolean ownsDesktopLaunch(int launcherUid, int launcherTaskId) {
            if (Binder.getCallingUid() != uid || launcherTaskId < 0) return false;
            synchronized (platform.lock) {
                Slot desktop = desktopSlot();
                return navigationActive && !closed && !closing && returning == null
                        && isVisibleTask(desktop) && desktop.task.id() == launcherTaskId
                        && platform.isFocusedLauncherCaller(desktop.task, launcherUid);
            }
        }

        @Override public void close() { submit(-1, 0L, WorkspaceNativeSession.this::onClientDied); }
    }

    private static final class AnimationPlacement {
        Operation latest;
    }

    private static final class Slot {
        Rect exchangeStart;
        Rect exchangeTarget;
        float lastPublishedPinnedAspect;
        WorkspaceLaunchReveal launchReveal;
        long entryCanvasUntil;
        String lastLaunchDiagnostic;
        final int index;
        final long request;
        final Rect frame;
        final Binder cookie = new Binder();
        long expiresAt = SystemClock.uptimeMillis() + LAUNCH_TIMEOUT_MS;
        WorkspacePlatformTasks.Task task;
        ComponentName launchComponent;
        Object confirmationActivity;
        boolean choosesProfile;
        Object launchedContainer;
        int launchUser;
        boolean cancelled;
        boolean releasing;

        Slot(int index, long request, Rect frame) {
            this.index = index;
            this.request = request;
            this.frame = new Rect(frame);
        }
    }

    private record DesktopLaunch(ComponentName component, UserHandle user, long expiresAt,
                                 WorkspacePlatformTasks.Task task, Rect frame) {}

    record ReturnedTask(WorkspacePlatformTasks.Task task, int position) {}

    private record ReturnRequest(long operation, Slot focus, List<ReturnedTask> history) {}
}
