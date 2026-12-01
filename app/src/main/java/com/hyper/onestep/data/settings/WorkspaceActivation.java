package com.hyper.onestep.data.settings;

import android.content.Context;
import android.provider.Settings;

/** Shared activation state read by the app, launcher and system_server. */
public final class WorkspaceActivation {
    private static final String KEY = "vanstep_enabled";
    private static final String GESTURE_LAUNCH_KEY = "vanstep_gesture_launch_enabled";

    private WorkspaceActivation() {}

    public static boolean isEnabled(Context context) {
        return Settings.Secure.getInt(context.getContentResolver(), KEY, 1) != 0;
    }

    public static boolean setEnabled(Context system, boolean enabled) {
        return Settings.Secure.putInt(system.getContentResolver(), KEY, enabled ? 1 : 0);
    }

    public static boolean isGestureLaunchEnabled(Context context) {
        return Settings.Secure.getInt(context.getContentResolver(), GESTURE_LAUNCH_KEY, 1) != 0;
    }

    public static boolean setGestureLaunchEnabled(Context system, boolean enabled) {
        return Settings.Secure.putInt(system.getContentResolver(), GESTURE_LAUNCH_KEY, enabled ? 1 : 0);
    }
}
