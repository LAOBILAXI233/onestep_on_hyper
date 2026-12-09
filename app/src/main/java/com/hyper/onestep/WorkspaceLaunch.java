package com.hyper.onestep;

import android.annotation.TargetApi;
import android.app.ComponentCaller;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.os.SystemClock;
import android.os.UserHandle;
import android.view.Display;

/** Explicit entry used by the launcher icon and the system gesture. */
public final class WorkspaceLaunch {
    public static final int NO_SIDE = -1;
    public static final int LEFT = 0;
    public static final int RIGHT = 1;
    private static final String DESKTOP_ACTION = BuildConfig.APPLICATION_ID + ".action.OPEN_FROM_HOME";
    private static final String ICON_ACTION = BuildConfig.APPLICATION_ID + ".action.OPEN_EMPTY_WORKSPACE";
    private static final String TILE_ACTION = BuildConfig.APPLICATION_ID + ".action.OPEN_WORKSPACE_FROM_TILE";
    private static final String GESTURE_ACTION = BuildConfig.APPLICATION_ID + ".action.OPEN_WORKSPACE";
    private static final String SIDE = "com.hyper.onestep.extra.WORKSPACE_SIDE";
    private static final String FOREGROUND_TASK = "com.hyper.onestep.extra.FOREGROUND_TASK";
    private static final long MAX_CAPTURE_AGE_MS = 10_000L;
    private static final ComponentName COMPONENT = new ComponentName(
            BuildConfig.APPLICATION_ID, "com.hyper.onestep.MainActivity");

    private WorkspaceLaunch() {}

    public static Intent createIntent(int side) {
        return new Intent(ICON_ACTION).setComponent(COMPONENT)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(SIDE, side);
    }

    public record ForegroundTask(int taskId, UserHandle user, int displayId,
                                 ComponentName topActivity, long capturedAtUptimeMillis, boolean home) {}

    public static Intent createGestureIntent(int side, ForegroundTask task) {
        Intent intent = createIntent(side).setAction(GESTURE_ACTION)
                .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
        return intent.putExtra(FOREGROUND_TASK, encodeForegroundTask(task));
    }

    public static Bundle encodeForegroundTask(ForegroundTask task) {
        Bundle identity = new Bundle();
        identity.putInt("taskId", task.taskId());
        identity.putParcelable("user", task.user());
        identity.putInt("displayId", task.displayId());
        identity.putParcelable("topActivity", task.topActivity());
        identity.putLong("capturedAt", task.capturedAtUptimeMillis());
        identity.putBoolean("home", task.home());
        return identity;
    }

    static Intent createTileIntent(Bundle identity) {
        Intent intent = createIntent(RIGHT).setAction(TILE_ACTION)
                .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
                .putExtra(FOREGROUND_TASK, identity);
        return readForegroundTask(intent) != null ? intent : null;
    }

    /** Pass the framework caller for this exact delivery. Revalidate the captured task in system_server before use. */
    @TargetApi(35)
    public static ForegroundTask foregroundTask(Intent intent, ComponentCaller caller) {
        // A tile enters the non-exported activity through our own PendingIntent.
        // The system session still requires a matching, fresh one-time capture.
        if (!isTileLaunch(intent) && (caller == null || caller.getUid() != Process.SYSTEM_UID)) return null;
        return readForegroundTask(intent);
    }

    static ForegroundTask legacyForegroundTask(Intent intent) {
        // MainActivity is non-exported. The system still checks the one-time foreground capture.
        return Build.VERSION.SDK_INT < 35 ? readForegroundTask(intent) : null;
    }

    private static ForegroundTask readForegroundTask(Intent intent) {
        if (intent == null || (!GESTURE_ACTION.equals(intent.getAction()) && !isTileLaunch(intent))
                || !COMPONENT.equals(intent.getComponent())) return null;
        try {
            if (triggerSide(intent) == NO_SIDE) return null;
            Bundle identity = intent.getBundleExtra(FOREGROUND_TASK);
            if (identity == null) return null;
            int taskId = identity.getInt("taskId", -1);
            Object user = identity.getParcelable("user");
            int displayId = identity.getInt("displayId", Display.INVALID_DISPLAY);
            Object top = identity.getParcelable("topActivity");
            long capturedAt = identity.getLong("capturedAt", -1L);
            long now = SystemClock.uptimeMillis();
            if (taskId < 0 || !(user instanceof UserHandle taskUser)
                    || displayId != Display.DEFAULT_DISPLAY || !(top instanceof ComponentName activity)
                    || COMPONENT.getPackageName().equals(activity.getPackageName())
                    || capturedAt < 0 || capturedAt > now || now - capturedAt > MAX_CAPTURE_AGE_MS) {
                return null;
            }
            return new ForegroundTask(taskId, taskUser, displayId, activity, capturedAt, identity.getBoolean("home"));
        } catch (RuntimeException e) {
            return null;
        }
    }

    // Reject a legacy HOME gesture if the previous hook is still loaded and sends no task.
    static boolean requiresForegroundTask(Intent intent) {
        return intent != null && (GESTURE_ACTION.equals(intent.getAction())
                || DESKTOP_ACTION.equals(intent.getAction()) || isTileLaunch(intent));
    }

    private static boolean isTileLaunch(Intent intent) {
        return intent != null && TILE_ACTION.equals(intent.getAction());
    }

    static int triggerSide(Intent intent) {
        if (intent == null || (!requiresForegroundTask(intent) && !ICON_ACTION.equals(intent.getAction()))) {
            return NO_SIDE;
        }
        int side = intent.getIntExtra(SIDE, NO_SIDE);
        return side == LEFT || side == RIGHT ? side : NO_SIDE;
    }
}
