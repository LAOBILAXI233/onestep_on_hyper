package com.hyper.onestep.hook;

import android.app.ActivityManager;
import android.app.ActivityManager.RunningTaskInfo;
import android.app.ActivityOptions;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Binder;
import android.os.Build;
import android.os.SystemClock;
import android.os.UserHandle;
import android.util.Log;
import android.view.Display;

import com.hyper.onestep.WorkspaceLaunch;
import com.hyper.onestep.data.settings.WorkspaceActivation;
import com.hyper.onestep.data.settings.WorkspaceGestureBlacklist;
import com.hyper.onestep.feature.tasks.WorkspaceWindowProtocol;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;

/** Captures the focused task and starts Van from system_server. */
final class OneStepGlobalGestureHook {
    private static final String TAG = "OneStepGlobalGesture";
    private final Method startAsUser;
    private final Method disableStartingWindow;
    private final UserHandle currentUser;
    private static final ForegroundTaskLookup TASK_LOOKUP = ForegroundTaskLookup.resolve();
    private final WorkspaceForegroundCapture<EntryTarget> pending = new WorkspaceForegroundCapture<>();

    private OneStepGlobalGestureHook() throws ReflectiveOperationException {
        startAsUser = Context.class.getMethod("startActivityAsUser",
                Intent.class, android.os.Bundle.class, UserHandle.class);
        currentUser = (UserHandle) UserHandle.class.getField("CURRENT").get(null);
        Method skipPreview;
        try {
            skipPreview = ActivityOptions.class.getMethod("setDisableStartingWindow", boolean.class);
        } catch (NoSuchMethodException unavailable) {
            skipPreview = null;
        }
        disableStartingWindow = skipPreview;
    }

    static OneStepGlobalGestureHook resolve() {
        try {
            return new OneStepGlobalGestureHook();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Log.w(TAG, "System workspace launch unavailable", e);
            return null;
        }
    }

    static boolean allowsCornerGesture(Context context) {
        if (!WorkspaceActivation.isEnabled(context)
                || !WorkspaceActivation.isGestureLaunchEnabled(context)) return false;
        Set<String> blocked = WorkspaceGestureBlacklist.load(context);
        if (blocked.isEmpty()) return true;
        EntryTarget target = TASK_LOOKUP == null ? null : TASK_LOOKUP.capture();
        // Leave the native gesture in charge if the foreground app cannot be identified.
        return target != null && !blocked.contains(target.task().topActivity().getPackageName());
    }

    synchronized boolean launch(Context context, int side) {
        long identity = Binder.clearCallingIdentity();
        try {
            KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
            if (keyguard == null || keyguard.isKeyguardLocked()) return false;
            ActivityOptions options = ActivityOptions.makeCustomAnimation(context, 0, 0);
            options.setLaunchDisplayId(Display.DEFAULT_DISPLAY);
            suppressStartingWindow(options);
            EntryTarget target = TASK_LOOKUP == null ? null : TASK_LOOKUP.capture();
            if (target == null) {
                Log.i(TAG, "Ignoring workspace gesture without a focused fullscreen task");
                return false;
            }
            if (WorkspaceGestureBlacklist.load(context).contains(target.task().topActivity().getPackageName())) {
                return false;
            }
            if (Build.VERSION.SDK_INT >= 35) options.setShareIdentityEnabled(true);
            remember(target);
            Intent intent = WorkspaceLaunch.createGestureIntent(side, target.task());
            startAsUser.invoke(context, intent,
                    options.toBundle(), currentUser);
            Log.i(TAG, "Workspace gesture dispatched, side=" + side
                    + ", task=" + target.task().taskId() + ", home=" + target.home());
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            pending.clear();
            Log.w(TAG, "Workspace gesture launch failed", e);
            return false;
        } finally {
            Binder.restoreCallingIdentity(identity);
        }
    }

    synchronized WorkspaceLaunch.ForegroundTask captureForTile(Context context) {
        KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
        if (keyguard == null || keyguard.isKeyguardLocked() || !WorkspaceActivation.isEnabled(context)) {
            return null;
        }
        EntryTarget target = TASK_LOOKUP == null ? null : TASK_LOOKUP.capture();
        if (target == null) return null;
        remember(target);
        Log.i(TAG, "Captured tile foreground task #" + target.task().taskId() + ", home=" + target.home());
        return target.task();
    }

    private void suppressStartingWindow(ActivityOptions options) {
        if (disableStartingWindow == null) return;
        try {
            disableStartingWindow.invoke(options, true);
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            Log.d(TAG, "Workspace starting-window option unavailable", unavailable);
        }
    }

    synchronized EntryTarget claimForeground(int taskId, ComponentName topActivity, long capturedAt) {
        return pending.claim(taskId, topActivity, capturedAt, SystemClock.uptimeMillis());
    }

    private void remember(EntryTarget target) {
        WorkspaceLaunch.ForegroundTask task = target.task();
        pending.remember(task.taskId(), task.topActivity(), task.capturedAtUptimeMillis(), target);
    }

    record EntryTarget(WorkspaceLaunch.ForegroundTask task, boolean home) {}

    private static final class ForegroundTaskLookup {
        private static final String WORKSPACE_PACKAGE = WorkspaceWindowProtocol.APP;
        private static final int MAX_TASKS = 16;

        private final Method getService;
        private final Method getTasks;
        private final Object[] taskQueryArgs;
        private final Method userHandleOf;
        private final Method activityType;
        private final Method windowingMode;
        private final Field focused;
        private final Field visible;
        private final Field userId;
        private final Field taskDisplayId;
        private final int standardActivityType;
        private final int homeActivityType;
        private final int fullscreenMode;

        private ForegroundTaskLookup() throws ReflectiveOperationException {
            getService = Class.forName("android.app.ActivityTaskManager").getMethod("getService");
            getTasks = WorkspacePlatformMethods.first(getService.getReturnType(), new String[]{"getTasks"},
                    new Class<?>[]{int.class, boolean.class, boolean.class, int.class},
                    new Class<?>[]{int.class, boolean.class, boolean.class});
            taskQueryArgs = getTasks.getParameterCount() == 4
                    ? new Object[]{MAX_TASKS, false, false, Display.DEFAULT_DISPLAY}
                    : new Object[]{MAX_TASKS, false, false};
            userHandleOf = UserHandle.class.getMethod("of", int.class);
            activityType = RunningTaskInfo.class.getMethod("getActivityType");
            windowingMode = RunningTaskInfo.class.getMethod("getWindowingMode");
            focused = RunningTaskInfo.class.getField("isFocused");
            visible = RunningTaskInfo.class.getField("isVisible");
            userId = RunningTaskInfo.class.getField("userId");
            taskDisplayId = RunningTaskInfo.class.getField("displayId");
            Class<?> windowConfiguration = Class.forName("android.app.WindowConfiguration");
            homeActivityType = windowConfiguration.getField("ACTIVITY_TYPE_HOME").getInt(null);
            standardActivityType = windowConfiguration.getField("ACTIVITY_TYPE_STANDARD").getInt(null);
            fullscreenMode = windowConfiguration.getField("WINDOWING_MODE_FULLSCREEN").getInt(null);
        }

        static ForegroundTaskLookup resolve() {
            if (Build.VERSION.SDK_INT < 31) return null;
            try {
                return new ForegroundTaskLookup();
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                Log.w(TAG, "Focused workspace task lookup unavailable", e);
                return null;
            }
        }

        EntryTarget capture() {
            try {
                Object manager = getService.invoke(null);
                if (manager == null || !(getTasks.invoke(manager, taskQueryArgs) instanceof List<?> tasks)) {
                    return null;
                }

                RunningTaskInfo current = null;
                for (Object item : tasks) {
                    if (!(item instanceof RunningTaskInfo task) || !focused.getBoolean(task)
                            || taskDisplayId.getInt(task) != Display.DEFAULT_DISPLAY) continue;
                    if (current != null) return null;
                    current = task;
                }
                if (current == null || current.taskId < 0 || !current.isRunning
                        || !visible.getBoolean(current)
                        || current.topActivity == null
                        || WORKSPACE_PACKAGE.equals(current.topActivity.getPackageName())) return null;
                int type = (int) activityType.invoke(current);
                boolean home = type == homeActivityType;
                if ((!home && type != standardActivityType)
                        || (int) windowingMode.invoke(current) != fullscreenMode) return null;

                return new EntryTarget(new WorkspaceLaunch.ForegroundTask(current.taskId,
                        (UserHandle) userHandleOf.invoke(null, userId.getInt(current)), Display.DEFAULT_DISPLAY,
                        current.topActivity, SystemClock.uptimeMillis(), home), home);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                Log.w(TAG, "Cannot capture focused workspace task", e);
                return null;
            }
        }
    }
}
