package com.hyper.onestep.feature.logging;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ResultReceiver;
import android.os.SystemClock;
import android.os.UserManager;

import com.hyper.onestep.feature.tasks.WorkspaceLauncherProfile;

import java.time.Instant;
import java.util.Map;

/** Keeps confirmed local profiles bound to the ROM and default launcher's installed version. */
public final class HookTrialProfiles {
    private static final String PREFIX = "profile:";
    private static final String LOG = "trial_history";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static long lastRestore = -5_000L;

    private HookTrialProfiles() {}

    public static String environment(Context context) {
        String home = WorkspaceLauncherProfile.defaultPackage(context);
        if (home == null) return "";
        try {
            long version = context.getPackageManager().getPackageInfo(home, 0).getLongVersionCode();
            return Build.FINGERPRINT + "|" + home + "/" + version;
        } catch (PackageManager.NameNotFoundException | RuntimeException error) {
            return "";
        }
    }

    public static String savedId(Context context, String environment, String target, String role) {
        return read(context, environment, key(target, role), 1);
    }

    public static boolean save(Context context, String environment, String target, String symptom, String id) {
        int separator = id.indexOf(':');
        if (separator < 1 || environment.isEmpty() || !environment.equals(environment(context))) return false;
        return preferences(context).edit().putString(key(target, id.substring(0, separator)),
                environment + "\n" + id + "\n" + symptom).commit();
    }

    public static boolean forget(Context context, String target, String role) {
        return preferences(context).edit().remove(key(target, role)).commit();
    }

    public static void restore(Context context) {
        Context app = context.getApplicationContext();
        MAIN.post(() -> {
            UserManager user = app.getSystemService(UserManager.class);
            if (user != null && !user.isUserUnlocked()) return;
            long now = SystemClock.elapsedRealtime();
            if (now - lastRestore < 3_000L) return;
            lastRestore = now;
            Map<String, ?> values = preferences(app).getAll();
            if (values.keySet().stream().noneMatch(name -> name.startsWith(PREFIX))) return;
            String environment = environment(app);
            if (environment.isEmpty()) return;
            for (String name : values.keySet()) {
                if (!name.startsWith(PREFIX)) continue;
                String id = read(app, environment, name, 1);
                String symptom = read(app, environment, name, 2);
                if (id == null || symptom == null) continue;
                String target = name.split(":", 3)[1];
                restoreProfile(app, environment, name, target, symptom, id, 0);
            }
        });
    }

    private static void restoreProfile(Context app, String environment, String name, String target,
                                       String symptom, String id, int attempt) {
        if (!id.equals(read(app, environment, name, 1))) return;
        Bundle command = new Bundle();
        command.putString("operation", "restore");
        command.putString("symptom", symptom);
        command.putString("id", id);
        command.putLong("notAfter", SystemClock.elapsedRealtime() + 2_500L);
        Runnable noResponse = () -> {
            if (attempt < 2 && environment.equals(environment(app))) {
                restoreProfile(app, environment, name, target, symptom, id, attempt + 1);
            } else {
                log(app, "restore " + target + " · 进程未响应 · " + id);
            }
        };
        ResultReceiver receiver = new ResultReceiver(MAIN) {
            private boolean received;

            @Override protected void onReceiveResult(int resultCode, Bundle resultData) {
                if (received) return;
                received = true;
                MAIN.removeCallbacks(noResponse);
                String failure = resultCode == 1 && resultData != null
                        ? resultData.getString("error") : "进程未返回结果";
                if (failure != null) log(app, "restore " + target + " · " + failure + " · " + id);
            }
        };
        try {
            HookDiagnostics.requestTrial(app, target, command, receiver);
            MAIN.postDelayed(noResponse, 2_500L);
        } catch (RuntimeException error) {
            log(app, "restore " + target + " · " + error);
        }
    }

    public static synchronized void log(Context context, String message) {
        WorkspaceDiagnostics.info("hook_trial_client", message);
        SharedPreferences prefs = preferences(context);
        String entry = Instant.now() + " " + message + "\n";
        String history = prefs.getString(LOG, "") + entry;
        if (history.length() > 16_000) {
            int nextLine = history.indexOf('\n', history.length() - 16_000);
            history = history.substring(nextLine + 1);
        }
        prefs.edit().putString(LOG, history).apply();
    }

    static String report(Context context) {
        return preferences(context).getString(LOG, "");
    }

    private static String read(Context context, String environment, String key, int index) {
        String value = preferences(context).getString(key, null);
        if (value == null || environment.isEmpty()) return null;
        String[] fields = value.split("\n", 3);
        return fields.length == 3 && environment.equals(fields[0]) ? fields[index] : null;
    }

    private static String key(String target, String role) {
        return PREFIX + target + ":" + role;
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("workspace_hook_trials", Context.MODE_PRIVATE);
    }
}
