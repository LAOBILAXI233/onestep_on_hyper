package com.hyper.onestep.feature.logging;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ResultReceiver;
import android.util.Log;

import com.hyper.onestep.feature.tasks.WorkspaceWindowProtocol;

import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

/** On-demand hook snapshot. Only the module APK can send a probe. */
public final class HookDiagnostics {
    private static final String ACTION = WorkspaceWindowProtocol.APP + ".action.PROBE_HOOKS";
    private static final String REPLY = "reply";
    private static final String REPAIR = "repair";
    private static final String TRIAL = "trialCommand";
    private static final String ACTIVATION = "activation";
    private static final String GESTURE_ACTIVATION = "gestureActivation";
    private static final String TAG = "VanStepCompat";
    public static final String FRAMEWORK = "framework";
    public static final String PROCESS_IDENTITY = "processIdentity";
    public static final String SURFACE_CALLBACK = "surfaceCallback";
    public static final String CONNECTION_RESULT = "connectionResult";
    public static final String REPAIR_DETAIL = "repairDetail";
    public static final String REPAIR_READY = "repairNewlyReady";
    public static final String COLOR_OS_NAVIGATION = "colorOsNavigationProfile";

    private HookDiagnostics() {}

    public static void request(Context context, String processPackage, boolean repair, ResultReceiver receiver) {
        context.sendBroadcast(requestIntent(processPackage, receiver).putExtra(REPAIR, repair));
    }

    public static void requestTrial(Context context, String processPackage, Bundle command, ResultReceiver receiver) {
        context.sendBroadcast(requestIntent(processPackage, receiver).putExtra(TRIAL, command));
    }

    public static void requestActivation(Context context, boolean enabled, boolean gestureOnly,
                                         ResultReceiver receiver) {
        context.sendBroadcast(requestIntent("android", receiver)
                .putExtra(gestureOnly ? GESTURE_ACTIVATION : ACTIVATION, enabled));
    }

    private static Intent requestIntent(String processPackage, ResultReceiver receiver) {
        return new Intent(ACTION).setPackage(processPackage)
                .addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY | Intent.FLAG_RECEIVER_FOREGROUND)
                .putExtra(REPLY, receiver);
    }

    public static void point(Bundle report, String key, boolean ok, String detail) {
        Bundle row = new Bundle();
        row.putBoolean("ok", ok);
        row.putString("detail", detail);
        report.putBundle(key, row);
    }

    public static final class Responder extends BroadcastReceiver implements AutoCloseable {
        private final Handler main = new Handler(Looper.getMainLooper());
        private final Supplier<Context> findContext;
        private final Supplier<Bundle> snapshot;
        private final Supplier<Bundle> repair;
        private final Function<Bundle, Bundle> trial;
        private final BiFunction<Boolean, Boolean, Bundle> activation;
        private final Runnable register = this::register;
        private Context registered;
        private volatile boolean closed;
        private int attempts;

        public Responder(Supplier<Context> findContext, Supplier<Bundle> snapshot, Supplier<Bundle> repair,
                         Function<Bundle, Bundle> trial, BiFunction<Boolean, Boolean, Bundle> activation) {
            this.findContext = findContext;
            this.snapshot = snapshot;
            this.repair = repair;
            this.trial = trial;
            this.activation = activation;
            main.post(register);
        }

        private void register() {
            if (closed || registered != null) return;
            try {
                Context context = findContext.get();
                if (context == null) {
                    if (++attempts < 60) main.postDelayed(register, 1_000L);
                    return;
                }
                IntentFilter filter = new IntentFilter(ACTION);
                String permission = WorkspaceWindowProtocol.LEGACY_COMMAND_PERMISSION;
                if (Build.VERSION.SDK_INT >= 33) {
                    context.registerReceiver(this, filter, permission, main, Context.RECEIVER_EXPORTED);
                } else {
                    context.registerReceiver(this, filter, permission, main);
                }
                registered = context;
                Log.i(TAG, "Hook diagnostics responder ready in " + context.getPackageName());
            } catch (RuntimeException | LinkageError error) {
                Log.w(TAG, "Cannot register hook diagnostics responder", error);
                if (++attempts < 60) main.postDelayed(register, 1_000L);
            }
        }

        @Override public void onReceive(Context context, Intent intent) {
            if (closed || !ACTION.equals(intent.getAction())) return;
            try {
                Object reply = intent.getParcelableExtra(REPLY);
                if (reply instanceof ResultReceiver receiver) {
                    Bundle command = intent.getBundleExtra(TRIAL);
                    boolean gestureOnly = intent.hasExtra(GESTURE_ACTIVATION);
                    String activationKey = gestureOnly ? GESTURE_ACTIVATION : ACTIVATION;
                    if (intent.hasExtra(activationKey) && activation != null) {
                        receiver.send(1, activation.apply(
                                intent.getBooleanExtra(activationKey, true), gestureOnly));
                    } else if (command != null) receiver.send(1, trial.apply(command));
                    else if (!intent.getBooleanExtra(REPAIR, false)) receiver.send(1, snapshot.get());
                    else try {
                        Bundle before = snapshot.get();
                        Bundle after = repair.get();
                        int newlyReady = 0;
                        for (String key : after.keySet()) {
                            Object value = after.get(key);
                            if (!(value instanceof Bundle point) || !point.getBoolean("ok")) continue;
                            Bundle previous = before.getBundle(key);
                            if (previous == null || !previous.getBoolean("ok")) newlyReady++;
                        }
                        after.putInt(REPAIR_READY, newlyReady);
                        receiver.send(1, after);
                    } catch (RuntimeException | LinkageError error) {
                        Log.w(TAG, "Compatibility repair failed", error);
                        Bundle report = snapshot.get();
                        report.putString(REPAIR_DETAIL, error.toString());
                        receiver.send(1, report);
                    }
                }
            } catch (RuntimeException | LinkageError error) {
                Log.w(TAG, "Cannot report hook diagnostics", error);
            }
        }

        @Override public void close() {
            closed = true;
            main.removeCallbacks(register);
            main.post(() -> {
                if (registered != null) {
                    try {
                        registered.unregisterReceiver(this);
                    } catch (RuntimeException error) {
                        Log.w(TAG, "Cannot release hook diagnostics responder", error);
                    }
                    registered = null;
                }
            });
        }
    }
}
