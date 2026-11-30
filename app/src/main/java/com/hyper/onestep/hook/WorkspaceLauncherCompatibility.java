package com.hyper.onestep.hook;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.Display;
import android.view.View;

import com.hyper.onestep.feature.tasks.WorkspaceWindowProtocol;
import com.hyper.onestep.feature.tasks.WorkspaceLauncherProfile;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.XposedInterface.HookHandle;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.error.HookFailedError;

/** Resolves launcher entry points whose arguments have the workspace launch contract. */
final class WorkspaceLauncherCompatibility {
    static final String ID = "vanstep.home.launcherIcon";

    record Installation(HookHandle handle, String detail) {}

    static Installation install(XposedModule module, ClassLoader loader, Context context, String pkg,
                                boolean colorOs) {
        List<String> missing = new ArrayList<>();
        List<String> classes = new ArrayList<>();
        ActivityInfo home = context == null ? null : WorkspaceLauncherProfile.defaultActivity(context);
        if (home != null && pkg.equals(home.packageName)) {
            String actual = home.targetActivity == null ? home.name : home.targetActivity;
            if (actual != null) classes.add(actual);
        }
        if (colorOs) {
            classes.add("com.android.launcher.Launcher");
            classes.add("com.oplus.launcher.Launcher");
        }
        classes.addAll(List.of("com.android.launcher3.BaseDraggingActivity",
                "com.android.launcher3.Launcher", "com.android.launcher3.BaseActivity"));
        Method folderAnchor = colorOs ? resolveFolderAnchor(loader) : null;
        for (String activity : classes) {
            try {
                Method method = findLaunchMethod(Class.forName(activity, false, loader));
                if (method == null) {
                    missing.add(WorkspacePlatformMethods.describeCandidates(loader, activity, "startActivitySafely"));
                    continue;
                }
                boolean staticSource = method.getReturnType() == boolean.class
                        && method.getDeclaringClass().getName().equals("com.android.launcher3.BaseDraggingActivity");
                HookHandle handle = module.hook(method).setId(ID)
                        .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                            if (!(chain.getThisObject() instanceof Activity host)
                                    || !(chain.getArg(0) instanceof View icon)
                                    || !(chain.getArg(1) instanceof Intent intent)) return chain.proceed();
                            View source = resolveSource(icon, folderAnchor);
                            if (!isWorkspaceIcon(host, source, intent)) return chain.proceed();
                            Intent launch = new Intent(intent);
                            if (launch.getSourceBounds() == null) {
                                int[] origin = new int[2];
                                source.getLocationOnScreen(origin);
                                Rect bounds = new Rect(origin[0], origin[1],
                                        origin[0] + source.getWidth(), origin[1] + source.getHeight());
                                if (!bounds.isEmpty()) launch.setSourceBounds(bounds);
                            }
                            return chain.proceed(new Object[]{staticSource ? null : icon, launch, chain.getArg(2)});
                        });
                return new Installation(handle, folderAnchor == null ? method.toString() : method + "\n" + folderAnchor);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
                missing.add(activity + "：" + failure);
            }
        }
        return new Installation(null, "未匹配 startActivitySafely。已检查 " + String.join("；", missing));
    }

    private static Method findLaunchMethod(Class<?> owner) throws NoSuchMethodException {
        for (Class<?> type = owner; type != null && Activity.class.isAssignableFrom(type); type = type.getSuperclass()) {
            Method match = null;
            for (Method candidate : type.getDeclaredMethods()) {
                if (!"startActivitySafely".equals(candidate.getName()) || candidate.isBridge()
                        || Modifier.isStatic(candidate.getModifiers()) || Modifier.isAbstract(candidate.getModifiers())) continue;
                Class<?>[] args = candidate.getParameterTypes();
                if (args.length != 3 || args[0] != View.class || args[1] != Intent.class
                        || !"ItemInfo".equals(args[2].getSimpleName())) continue;
                Class<?> result = candidate.getReturnType();
                if (result != boolean.class && !"com.android.launcher3.util.RunnableList".equals(result.getName())) continue;
                if (match != null) throw new NoSuchMethodException("startActivitySafely 包含多个可选重载：" + type.getName());
                match = candidate;
            }
            if (match != null) return match;
        }
        return null;
    }

    private static Method resolveFolderAnchor(ClassLoader loader) {
        try {
            Class<?> type = Class.forName("com.android.launcher3.folder.big.BigFolderItemIcon", false, loader);
            Method method = type.getMethod("getParentFolderIcon");
            return View.class.isAssignableFrom(method.getReturnType()) ? method : null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return null;
        }
    }

    private static View resolveSource(View icon, Method folderAnchor) {
        // Some expanded folders launch apps from a preview view that has no window of its own.
        if (icon.isAttachedToWindow() || folderAnchor == null || !folderAnchor.getDeclaringClass().isInstance(icon)) {
            return icon;
        }
        try {
            Object parent = folderAnchor.invoke(icon);
            if (parent instanceof View view) return view;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return icon;
        }
        return icon;
    }

    private static boolean isWorkspaceIcon(Activity home, View icon, Intent intent) {
        if (!icon.isAttachedToWindow() || icon.getDisplay() == null
                || icon.getDisplay().getDisplayId() != Display.DEFAULT_DISPLAY
                || !Intent.ACTION_MAIN.equals(intent.getAction())
                || !intent.hasCategory(Intent.CATEGORY_LAUNCHER) || intent.getComponent() == null) return false;
        Bundle request = new Bundle();
        request.putInt(WorkspaceWindowProtocol.HOST_TASK, home.getTaskId());
        return WorkspaceHomeGestureHook.forwardNavigation(icon, WorkspaceWindowProtocol.OWNS_DESKTOP_LAUNCH, request);
    }
}
