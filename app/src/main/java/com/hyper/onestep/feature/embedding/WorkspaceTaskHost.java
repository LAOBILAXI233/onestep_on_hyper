package com.hyper.onestep.feature.embedding;

import android.app.ActivityOptions;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.SystemClock;
import android.os.UserHandle;
import android.util.Log;
import android.view.SurfaceControl;
import android.view.View;

import com.hyper.onestep.WorkspaceLaunch;
import com.hyper.onestep.feature.tasks.WorkspaceWindowProtocol;
import com.hyper.onestep.model.LauncherApp;

import java.util.function.Consumer;

/** A layout anchor. The real task and its input window stay in WindowManager. */
public final class WorkspaceTaskHost implements EmbeddedAppHost, WindowAnimationSurface {
    private static final String TAG = "VanStepNativeWindow";
    private final WorkspaceTaskClient client;
    private final int layoutSlot;
    private final View view;
    private final Rect animationStart = new Rect();
    private final Rect animationFrame = new Rect();
    private final int[] location = new int[2];
    private int windowToScreenX;
    private int windowToScreenY;
    private LauncherApp app;
    private UserHandle resolvedLaunchProfile;
    private Intent launchOverride;
    private PendingIntent pendingIntent;
    private WorkspaceLaunch.ForegroundTask foreground;
    private int reattachTaskId = WorkspaceWindowProtocol.NO_TASK;
    private Consumer<Boolean> onHandoff;
    private final Runnable handoffTimeout = () -> finishHandoff(false);
    private int slot = -1;
    private long request;
    private int taskId = WorkspaceWindowProtocol.NO_TASK;
    private String error;
    private boolean released;

    public WorkspaceTaskHost(Context context, int layoutSlot, WorkspaceTaskClient client) {
        this.client = client;
        this.layoutSlot = layoutSlot;
        view = new View(context);
        view.setFocusable(false);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    @Override public boolean isAvailable() { return !released; }
    @Override public View getView() { return view; }
    @Override public boolean canStartBeforeLayout() { return true; }

    @Override
    public boolean start(LauncherApp target) {
        return start(target, null);
    }

    public boolean start(LauncherApp target, Intent launch) {
        if (released || target == null) return false;
        if (target.isSameInstance(app)) return error == null;
        if (!target.isCurrentUser() && !client.hasDesktopLaunch(target)) {
            error = "请从系统桌面启动此用户的应用";
            return false;
        }
        if (!reserve(target)) return false;
        launchOverride = launch;
        tryLaunch();
        return true;
    }

    public boolean launchShare(Intent share) {
        if (released || !hasTask() || app == null || app.isHomeEntry() || !app.isCurrentUser()
                || share.getComponent() == null || !app.packageName.equals(share.getComponent().getPackageName())) {
            return false;
        }
        Intent launch = new Intent(share);
        launch.removeFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
        PendingIntent intent = createActivityIntent(client.newRequest(), launch);
        if (client.send(channel -> channel.launchInTask(slot, request, intent))) return true;
        intent.cancel();
        return false;
    }

    public void adopt(LauncherApp target, WorkspaceLaunch.ForegroundTask task,
                      Consumer<Boolean> result) {
        if (released || !reserve(target)) {
            result.accept(false);
            return;
        }
        foreground = task;
        onHandoff = result;
        view.postDelayed(handoffTimeout, Math.min(5_000L,
                Math.max(0L, task.capturedAtUptimeMillis() + 10_000L - SystemClock.uptimeMillis())));
        tryLaunch();
    }

    public boolean reattach(LauncherApp target, int id) {
        if (released || !reserve(target)) return false;
        reattachTaskId = id;
        return true;
    }

    WorkspaceTaskClient.Reattachment pendingReattachment() {
        if (!isRestoringHistory() || request != 0 || !client.isConnected()) return null;
        if (visible()) {
            return new WorkspaceTaskClient.Reattachment(slot, client.newRequest(), reattachTaskId, getScreenBounds());
        }
        if (view.isAttachedToWindow() && client.canParkReattachment()) {
            return new WorkspaceTaskClient.Reattachment(slot, client.newRequest(), reattachTaskId, new Rect());
        }
        return null;
    }

    public boolean isRestoringHistory() {
        return reattachTaskId != WorkspaceWindowProtocol.NO_TASK;
    }

    public void cancelPendingReattachment() {
        if (isRestoringHistory() && request == 0) clear(false);
    }

    void onReattachSubmitted(long id) {
        request = id;
    }

    private boolean reserve(LauncherApp target) {
        clear(false);
        slot = client.reserve(this);
        if (slot < 0) {
            error = "工作台实时窗口已满";
            return false;
        }
        app = target;
        error = null;
        return true;
    }

    public void reuseSlotForDesktopLaunch(LauncherApp target) {
        clear(false);
        start(target);
    }

    void detachAfterNavigationMove() {
        clear(false);
    }

    public void bindNavigationTask(LauncherApp target, int id) {
        app = target;
        taskId = id;
        error = null;
    }

    void setResolvedLaunchProfile(UserHandle user) { resolvedLaunchProfile = user; }

    public UserHandle takeResolvedLaunchProfile() {
        UserHandle user = resolvedLaunchProfile;
        resolvedLaunchProfile = null;
        return user;
    }

    public void updateBoundApp(LauncherApp target) { app = target; }

    public void replaceWithHome() {
        if (slot >= 0 && hasTask()) client.send(channel -> channel.replaceWithHome(slot, request));
    }

    private boolean canSubmitLaunch() {
        return app != null && slot >= 0 && request == 0 && client.isConnected() && visible();
    }

    void tryLaunch() {
        if (isRestoringHistory() || !canSubmitLaunch()) return;
        long id = client.newRequest();
        WorkspaceLaunch.ForegroundTask source = foreground;
        if (source != null) {
            if (client.send(channel -> channel.adopt(slot, id, source.taskId(),
                    source.topActivity(), source.capturedAtUptimeMillis()))) request = id;
            else finishHandoff(false);
            return;
        }
        IBinder desktopLaunch = client.takeDesktopLaunch(app);
        if (desktopLaunch != null) {
            if (client.send(channel -> channel.launchDesktop(slot, id, desktopLaunch, getScreenBounds()))) {
                request = id;
            } else {
                error = "无法提交桌面启动请求";
                clear(false);
            }
            return;
        }
        if (app.isHomeEntry()) {
            if (client.send(channel -> channel.attachHome(slot, id, app.componentName, getScreenBounds()))) {
                request = id;
            }
            return;
        }
        Intent launch = launchOverride == null ? app.createLaunchIntent() : new Intent(launchOverride);
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        launch.removeFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        Rect canvas = client.launchCanvas(getScreenBounds());
        try {
            pendingIntent = createActivityIntent(id, launch);
            if (client.send(channel -> channel.launch(slot, id, app.componentName, pendingIntent, canvas, getScreenBounds()))) {
                launchOverride = null;
                request = id;
                return;
            }
        } catch (RuntimeException failure) {
            Log.w(TAG, "Cannot prepare workspace launch", failure);
        }
        error = "无法提交工作台启动请求";
        clear(false);
    }

    private PendingIntent createActivityIntent(long id, Intent launch) {
        Bundle launchOptions = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            int creatorStartMode = Build.VERSION.SDK_INT >= 36
                    ? ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
                    : ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED;
            launchOptions = ActivityOptions.makeBasic()
                    .setPendingIntentCreatorBackgroundActivityStartMode(creatorStartMode).toBundle();
        }
        return PendingIntent.getActivity(view.getContext(), (int) id, launch,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_ONE_SHOT, launchOptions);
    }

    void onTaskState(int id, String failure) {
        taskId = id;
        error = failure;
        if (id != WorkspaceWindowProtocol.NO_TASK) reattachTaskId = WorkspaceWindowProtocol.NO_TASK;
        if (onHandoff != null) {
            finishHandoff(foreground != null && foreground.taskId() == id);
        } else if (id == WorkspaceWindowProtocol.NO_TASK) {
            if (failure != null) Log.w(TAG, "Workspace task unavailable: " + failure);
            clear(false, failure == null ? 0L : request);
        }
    }

    private void finishHandoff(boolean success) {
        Consumer<Boolean> result = onHandoff;
        view.removeCallbacks(handoffTimeout);
        onHandoff = null;
        foreground = null;
        if (!success) clear(false);
        if (result != null) result.accept(success);
    }

    boolean isPlaceable() { return taskId != WorkspaceWindowProtocol.NO_TASK && visible(); }
    private boolean visible() {
        return view.isAttachedToWindow() && view.isShown() && view.getWidth() > 0 && view.getHeight() > 0;
    }

    private Rect getScreenBounds() {
        view.getLocationOnScreen(location);
        return boundsAtLocation();
    }

    public Rect getWindowBounds() {
        view.getLocationInWindow(location);
        return boundsAtLocation();
    }

    public boolean containsScreenPoint(float x, float y) {
        if (!hasTask() || !visible()) return false;
        Rect frame = getScreenBounds();
        return x >= frame.left && x < frame.right && y >= frame.top && y < frame.bottom;
    }

    private Rect boundsAtLocation() {
        return new Rect(location[0], location[1], location[0] + view.getWidth(), location[1] + view.getHeight());
    }

    void readFrame(boolean settled, Rect out) {
        if (!settled && !animationFrame.isEmpty()) {
            out.set(animationFrame);
        } else if (visible()) {
            view.getLocationOnScreen(location);
            out.set(location[0], location[1], location[0] + view.getWidth(), location[1] + view.getHeight());
        } else {
            out.setEmpty();
        }
    }

    @Override public boolean ensureWindowAnimationLeash() { return isPlaceable(); }

    @Override
    public void prepareWindowSurfaceAnimation(SurfaceControl.Transaction ignored, int layer) {
        animationStart.set(getWindowBounds());
        view.getLocationOnScreen(location);
        windowToScreenX = location[0] - animationStart.left;
        windowToScreenY = location[1] - animationStart.top;
    }

    @Override
    public void applyWindowSurfaceAnimation(SurfaceControl.Transaction ignored,
                                            float x, float y, float sx, float sy) {
        if (animationStart.isEmpty()) return;
        int left = Math.round(x + sx * animationStart.left) + windowToScreenX;
        int top = Math.round(y + sy * animationStart.top) + windowToScreenY;
        animationFrame.set(left, top, left + Math.max(1, Math.round(sx * animationStart.width())),
                top + Math.max(1, Math.round(sy * animationStart.height())));
        client.scheduleAnimationFrame();
    }

    @Override
    public void resetWindowSurfaceAnimation(SurfaceControl.Transaction ignored) {
        client.flushAnimationFrame();
        animationStart.setEmpty();
        animationFrame.setEmpty();
        client.invalidateLayout();
    }

    public int layoutSlot() { return layoutSlot; }
    long requestId() { return request; }
    public int taskId() { return taskId; }
    public boolean hasTask() { return taskId != WorkspaceWindowProtocol.NO_TASK; }
    boolean isAdopting() { return onHandoff != null; }
    public boolean hasError() { return error != null; }

    @Override public void refreshContainerSize() { tryLaunch(); }
    @Override public void sendBack() { client.dispatchBack(); }
    @Override public void sendHome() {}
    @Override public void invalidateTaskResolution() {}
    @Override public String getUnavailableReason() {
        return error != null ? error : client.isConnected() ? "等待任务窗口" : "Xposed 窗口服务未连接";
    }

    @Override
    public void closeApp(LauncherApp target, Runnable onClosed) {
        if (target != null && target.isSameInstance(app)) clear(true);
        if (onClosed != null) onClosed.run();
    }

    public void moveAppToBackground(LauncherApp target) {
        if (target != null && target.isSameInstance(app)) clear(false);
    }

    @Override
    public void release() {
        released = true;
        clear(false);
    }

    private void clear(boolean dismiss) {
        clear(dismiss, request);
    }

    private void clear(boolean dismiss, long releaseRequest) {
        view.removeCallbacks(handoffTimeout);
        onHandoff = null;
        foreground = null;
        reattachTaskId = WorkspaceWindowProtocol.NO_TASK;
        client.forget(slot, this, releaseRequest, dismiss);
        if (pendingIntent != null) pendingIntent.cancel();
        pendingIntent = null;
        launchOverride = null;
        slot = -1;
        request = 0;
        taskId = WorkspaceWindowProtocol.NO_TASK;
        app = null;
        resolvedLaunchProfile = null;
        animationStart.setEmpty();
        animationFrame.setEmpty();
    }
}
