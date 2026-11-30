package com.hyper.onestep.hook;

import android.content.Context;
import android.os.Binder;
import android.os.Bundle;
import android.util.Log;
import android.view.Display;
import android.view.WindowManager;

import com.hyper.onestep.feature.logging.HookDiagnostics;
import com.hyper.onestep.feature.tasks.WorkspaceWindowProtocol;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.XposedInterface.HookHandle;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.error.HookFailedError;

/** Authorizes only Van's non-interactive HyperDrag windows, scoped to their addWindow call. */
final class HyperDragOverlayHook {
    private static final String PREFIX = "vanstep.system.hyperDrag.overlay.";
    private final ThreadLocal<Boolean> adding = new ThreadLocal<>();
    private volatile int vanUid = -1;
    private boolean installed;

    void setContext(Context system) {
        try {
            vanUid = system.getPackageManager().getPackageUid(WorkspaceWindowProtocol.APP, 0);
        } catch (android.content.pm.PackageManager.NameNotFoundException failure) {
            Log.w(WorkspaceHyperDragInput.TAG, "Cannot resolve Van's UID for HyperDrag", failure);
        }
    }

    void install(XposedModule module, ClassLoader loader, List<HookHandle> previous) {
        List<HookHandle> handles = new ArrayList<>();
        try {
            Class<?> policy = Class.forName("com.android.server.policy.PhoneWindowManager", false, loader);
            Method check = Arrays.stream(policy.getDeclaredMethods())
                    .filter(method -> method.getName().equals("checkAddPermission")
                            && method.getReturnType() == int.class && method.getParameterTypes()[0] == int.class)
                    .findFirst().orElseThrow(NoSuchMethodException::new);
            Class<?> wm = Class.forName("com.android.server.wm.WindowManagerService", false, loader);
            Method add = Arrays.stream(wm.getDeclaredMethods())
                    .filter(method -> method.getName().equals("addWindow") && method.getParameterCount() > 5
                            && method.getParameterTypes()[2] == WindowManager.LayoutParams.class
                            && method.getParameterTypes()[4] == int.class)
                    .findFirst().orElseThrow(NoSuchMethodException::new);
            handles.add(module.hook(check).setId(PREFIX + "permission").setExceptionMode(ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        if (!Boolean.TRUE.equals(adding.get())
                                || (int) chain.getArg(0) != WindowManager.LayoutParams.TYPE_SYSTEM_DIALOG) {
                            return chain.proceed();
                        }
                        for (Object arg : chain.getArgs()) {
                            if (arg instanceof int[] appOp && appOp.length > 0) appOp[0] = -1;
                        }
                        return 0; // WindowManagerGlobal.ADD_OKAY
                    }));
            handles.add(module.hook(add).setId(PREFIX + "window").setExceptionMode(ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        if (vanUid < 0 || Binder.getCallingUid() != vanUid
                                || (int) chain.getArg(4) != Display.DEFAULT_DISPLAY
                                || !(chain.getArg(2) instanceof WindowManager.LayoutParams attrs)
                                || !isHyperDragWindow(attrs)) return chain.proceed();
                        adding.set(true);
                        try {
                            return chain.proceed();
                        } finally {
                            adding.remove();
                        }
                    }));
            Log.i(WorkspaceHyperDragInput.TAG, "Installed scoped HyperDrag overlay windows");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
            handles.forEach(HookHandle::unhook);
            handles.clear();
            Log.w(WorkspaceHyperDragInput.TAG, "HyperDrag overlays unavailable", failure);
        }
        for (HookHandle old : previous) {
            if (old.getId() != null && old.getId().startsWith(PREFIX)
                    && handles.stream().noneMatch(handle -> handle.getId().equals(old.getId())
                        && handle.getExecutable().equals(old.getExecutable()))) old.unhook();
        }
        installed = !handles.isEmpty();
    }

    void addDiagnostics(Bundle report) {
        HookDiagnostics.point(report, "hyperDragOverlay", installed && vanUid >= 0,
                !installed ? "checkAddPermission / addWindow 未安装"
                        : vanUid < 0 ? "VanStep UID 尚未解析" : "checkAddPermission / addWindow");
    }

    private static boolean isHyperDragWindow(WindowManager.LayoutParams attrs) {
        int required = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        if (attrs.type != WindowManager.LayoutParams.TYPE_SYSTEM_DIALOG || (attrs.flags & required) != required
                || !WorkspaceWindowProtocol.APP.equals(attrs.packageName)) return false;
        return switch (attrs.getTitle().toString()) {
            case "DragShare preview", "DragShare portal glow", "DragShare modern preview",
                    "DragShare targets", "DragShare modern targets", "DragShare circle menu",
                    "DragShare message" -> true;
            default -> false;
        };
    }
}
