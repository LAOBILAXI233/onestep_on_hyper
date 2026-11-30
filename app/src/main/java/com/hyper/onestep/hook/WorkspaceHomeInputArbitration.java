package com.hyper.onestep.hook;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.hardware.display.DisplayManager;
import android.os.Binder;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import android.view.InputDevice;
import android.view.MotionEvent;

import com.hyper.onestep.WorkspaceLaunch;
import com.hyper.onestep.feature.logging.HookDiagnostics;
import com.hyper.onestep.feature.logging.WorkspaceDiagnostics;
import com.hyper.onestep.feature.tasks.WorkspaceWindowProtocol;
import com.hyper.onestep.ui.gesture.WorkspaceCornerGesture;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.XposedInterface.HookHandle;
import io.github.libxposed.api.XposedInterface.Invoker;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.error.HookFailedError;

/** Lets Van evaluate a corner touch before the current HOME takes over the stream. */
final class WorkspaceHomeInputArbitration {
    private static final String TAG = "VanStepWorkspaceInput";
    static final String HOOK_PREFIX = "vanstep.system.corner.";
    private static final int MAX_DECISION_MS = 420;
    private static final Intent HOME_INTENT = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final DisplayMetrics metrics = new DisplayMetrics();
    private final Runnable expire = this::finish;
    private Runnable deferredPilfer;
    private long downTime = -1L;
    private long expiresAt;
    private long lastObservedDownTime;
    private Context permissionContext;
    private int side = WorkspaceLaunch.NO_SIDE;
    private int homeUid = -1;
    private boolean claimed;
    private boolean stopped;
    private List<String> installedHooks = List.of();

    void install(XposedModule module, ClassLoader loader, List<HookHandle> previous) {
        java.util.ArrayList<String> replaced = new java.util.ArrayList<>();
        try {
            Class<?> listener = Class.forName(
                    "com.android.server.wm.SystemGesturesPointerEventListener", false, loader);
            Field context = listener.getDeclaredField("mContext");
            context.setAccessible(true);
            Method displayId = MotionEvent.class.getMethod("getDisplayId");
            Method eventCallback = listener.getDeclaredMethod("onPointerEvent", MotionEvent.class);
            module.hook(eventCallback).setId(HOOK_PREFIX + "observe")
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        if (chain.getArg(0) instanceof MotionEvent event
                                && event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)
                                && (int) displayId.invoke(event) == Display.DEFAULT_DISPLAY) {
                            observe((Context) context.get(chain.getThisObject()), event);
                        }
                        return chain.proceed();
                    });
            replaced.add(HOOK_PREFIX + "observe");
            installPilfer(module, loader, replaced, "InputManagerService$InputMonitorHost");
            installPilfer(module, loader, replaced, "InputManagerService", android.os.IBinder.class);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError e) {
            Log.w(TAG, "HOME input arbitration unavailable", e);
        } finally {
            installedHooks = List.copyOf(replaced);
            WorkspaceDiagnostics.info("corner_arbitration", "hooks=" + replaced);
            for (HookHandle hook : previous) {
                String id = hook.getId();
                if (id != null && id.startsWith(HOOK_PREFIX) && !replaced.contains(id)) hook.unhook();
            }
        }
    }

    void addDiagnostics(Bundle report) {
        boolean observing = installedHooks.contains(HOOK_PREFIX + "observe");
        boolean installed = observing && installedHooks.size() > 1;
        HookDiagnostics.point(report, "cornerArbitration", installed,
                !observing ? "SystemGesturesPointerEventListener.onPointerEvent 未安装"
                        : installed ? String.join(", ", installedHooks) : "pilferPointers 签名未匹配");
    }

    private void installPilfer(XposedModule module, ClassLoader loader, List<String> replaced,
                               String owner, Class<?>... signature) {
        try {
            Class<?> service = Class.forName("com.android.server.input." + owner, false, loader);
            Method pilfer = service.getDeclaredMethod("pilferPointers", signature);
            if (pilfer.getReturnType() != void.class) return;
            String id = HOOK_PREFIX + owner;
            module.hook(pilfer).setId(id).setExceptionMode(ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        if (isCandidateCaller(Binder.getCallingUid())) {
                            Object receiver = chain.getThisObject();
                            Object[] args = chain.getArgs().toArray();
                            if (defer(() -> {
                                try {
                                    module.getInvoker(pilfer).setType(Invoker.Type.ORIGIN)
                                            .invoke(receiver, args);
                                } catch (ReflectiveOperationException | RuntimeException e) {
                                    Log.w(TAG, "Cannot hand the deferred input back to HOME", e);
                                }
                            })) return null;
                        }
                        return chain.proceed();
                    });
            replaced.add(id);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError e) {
            Log.i(TAG, "HOME pilfer variant unavailable: " + owner, e);
        }
    }

    private synchronized void observe(Context context, MotionEvent event) {
        if (stopped || context == null) return;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                finish();
                lastObservedDownTime = event.getDownTime();
                DisplayManager displays = context.getSystemService(DisplayManager.class);
                Display display = displays == null ? null : displays.getDisplay(Display.DEFAULT_DISPLAY);
                if (display == null) return;
                display.getRealMetrics(metrics);
                int candidate = WorkspaceCornerGesture.candidateSide(event.getRawX(), event.getRawY(),
                        metrics.widthPixels, metrics.density);
                if (candidate == WorkspaceLaunch.NO_SIDE || !OneStepGlobalGestureHook.allowsCornerGesture(context)) {
                    return;
                }
                // Resolve again for each corner stream so a HOME change takes effect immediately.
                homeUid = resolveHomeUid(context);
                side = candidate;
                permissionContext = context;
                downTime = event.getDownTime();
                expiresAt = downTime + MAX_DECISION_MS;
                main.postAtTime(expire, expiresAt);
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (event.getDownTime() == downTime) finish();
                break;
            default:
                break;
        }
    }

    private synchronized boolean isCandidateCaller(int callerUid) {
        return !stopped && homeUid >= 0 && callerUid == homeUid && side != WorkspaceLaunch.NO_SIDE
                && (claimed || SystemClock.uptimeMillis() <= expiresAt)
                && permissionContext.checkPermission("android.permission.MONITOR_INPUT",
                        Binder.getCallingPid(), callerUid) == PackageManager.PERMISSION_GRANTED;
    }

    private static int resolveHomeUid(Context context) {
        ResolveInfo home = context.getPackageManager().resolveActivity(HOME_INTENT,
                PackageManager.MATCH_DEFAULT_ONLY);
        if (home == null || home.activityInfo == null || home.activityInfo.applicationInfo == null
                || "android".equals(home.activityInfo.packageName)
                || WorkspaceWindowProtocol.APP.equals(home.activityInfo.packageName)) return -1;
        return home.activityInfo.applicationInfo.uid;
    }

    private synchronized boolean defer(Runnable original) {
        if (stopped || side == WorkspaceLaunch.NO_SIDE
                || (!claimed && SystemClock.uptimeMillis() > expiresAt)) return false;
        if (!claimed) deferredPilfer = original;
        return true;
    }

    synchronized void claim(int requestedSide, long gestureDownTime) {
        if (stopped || side != requestedSide || downTime != gestureDownTime) return;
        claimed = true;
        deferredPilfer = null;
        main.removeCallbacks(expire);
    }

    synchronized void stop() {
        stopped = true;
        finish();
    }

    private synchronized void finish() {
        main.removeCallbacks(expire);
        Runnable original = deferredPilfer;
        deferredPilfer = null;
        side = WorkspaceLaunch.NO_SIDE;
        homeUid = -1;
        permissionContext = null;
        downTime = -1L;
        claimed = false;
        if (original != null) {
            long stream = lastObservedDownTime;
            main.post(() -> replayIfCurrent(stream, original));
        }
    }

    private void replayIfCurrent(long stream, Runnable original) {
        synchronized (this) {
            if (lastObservedDownTime != stream) return;
        }
        original.run();
    }
}
