package com.hyper.onestep.feature.logging;

import android.content.Context;
import android.util.Log;

/** Compatibility events shared by the app, Launcher, and system_server logcat streams. */
public final class WorkspaceDiagnostics {
    public static final String TAG = "VanStepCompat";

    private WorkspaceDiagnostics() {}

    public static void info(String event, String details) {
        Log.i(TAG, "event=" + event + " " + details);
    }

    public static boolean saveCompatibilityReport(Context context, String report) {
        return context.getSharedPreferences("workspace_diagnostics", Context.MODE_PRIVATE)
                .edit().putString("latest_compatibility_repair", report).commit();
    }

    static String compatibilityReport(Context context) {
        return context.getSharedPreferences("workspace_diagnostics", Context.MODE_PRIVATE)
                .getString("latest_compatibility_repair", "");
    }
}
