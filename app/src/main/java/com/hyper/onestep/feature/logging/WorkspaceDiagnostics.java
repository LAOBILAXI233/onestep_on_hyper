package com.hyper.onestep.feature.logging;

import android.app.Application;
import android.content.Context;
import android.os.Build;
import java.util.concurrent.atomic.AtomicLong;
import android.os.SystemClock;
import android.util.Log;

/** Compatibility events shared by the app, Launcher, and system_server logcat streams. */
public final class WorkspaceDiagnostics {
    public static final String TAG = "VanStepCompat";
    public static final int SCHEMA = 2;
    private static final AtomicLong SEQUENCE = new AtomicLong();

    private WorkspaceDiagnostics() {}

    public static void info(String event, String details) {
        Log.i(TAG, "event=" + event + " schema=" + SCHEMA + " origin=" + origin()
                + " t=" + SystemClock.elapsedRealtime() + " seq=" + SEQUENCE.incrementAndGet()
                + " " + details.replace('\n', ' ').replace('\r', ' '));
    }

    private static String origin() {
        if (android.os.Process.myUid() == 1000 && Build.VERSION.SDK_INT >= 28
                && "system_server".equals(Application.getProcessName())) return "system_server";
        String process = Build.VERSION.SDK_INT >= 28 ? Application.getProcessName() : null;
        if (process == null || process.isEmpty()) return "pid_" + android.os.Process.myPid();
        return process.replace(' ', '_').replace(':', '_');
    }

    public static void startup(String process, String stage, String details) {
        info("workspace_startup", "process=" + process + " stage=" + stage
                + " elapsedMs=" + SystemClock.elapsedRealtime() + " " + details);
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
