package com.hyper.onestep.hook;

import android.app.ActivityOptions;
import android.graphics.Rect;
import android.view.Display;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Resolves known framework signatures against the running build. */
final class WorkspacePlatformMethods {
    static final int WINDOWING_MODE_UNDEFINED = 0;
    static final int WINDOWING_MODE_FULLSCREEN = 1;
    static final int WINDOWING_MODE_FREEFORM = 5;

    private static final String[] INPUT_MANAGERS = {
            "android.hardware.input.InputManagerGlobal", "android.hardware.input.InputManager"
    };

    private WorkspacePlatformMethods() {}

    /** Leave explicitly placed launches with Android and the OEM window manager. */
    static boolean hasNativeLaunchPlacement(ActivityOptions options) throws ReflectiveOperationException {
        if (options == null) return false;
        Rect bounds = options.getLaunchBounds();
        int mode = LaunchPlacement.mode == null ? WINDOWING_MODE_UNDEFINED
                : (int) LaunchPlacement.mode.invoke(options);
        int display = LaunchPlacement.display == null ? Display.INVALID_DISPLAY
                : (int) LaunchPlacement.display.invoke(options);
        Object injector = LaunchPlacement.injector == null ? null : LaunchPlacement.injector.invoke(options);
        float scale = injector == null || LaunchPlacement.scale == null ? -1f
                : (float) LaunchPlacement.scale.invoke(injector);
        return hasNativeLaunchPlacement(mode, display, bounds != null && !bounds.isEmpty(), scale);
    }

    static boolean hasNativeLaunchPlacement(int mode, int display, boolean hasBounds, float freeformScale) {
        return (mode != WINDOWING_MODE_UNDEFINED && mode != WINDOWING_MODE_FULLSCREEN)
                || display > Display.DEFAULT_DISPLAY || hasBounds
                || (Float.isFinite(freeformScale) && freeformScale > 0f);
    }

    static boolean isWorkspaceLaunchPreview(Object activity, Object launchingActivity) {
        return activity != null && activity == launchingActivity;
    }

    private static final class LaunchPlacement {
        static final Method mode = optionalMethod(ActivityOptions.class, "getLaunchWindowingMode");
        static final Method display = optionalMethod(ActivityOptions.class, "getLaunchDisplayId");
        static final Method injector = optionalMethod(ActivityOptions.class, "getActivityOptionsInjector");
        static final Method scale = injector == null ? null : optionalMethod(injector.getReturnType(), "getFreeformScale");

        private static Method optionalMethod(Class<?> owner, String name) {
            try {
                return method(owner, name);
            } catch (NoSuchMethodException absent) {
                return null;
            }
        }
    }

    static Class<?> taskFragmentOrTask(Class<?> task) {
        try {
            String name = task.getName();
            Class<?> fragment = Class.forName(name.substring(0, name.lastIndexOf('.') + 1)
                    + "TaskFragment", false, task.getClassLoader());
            return fragment.isAssignableFrom(task) ? fragment : task;
        } catch (ClassNotFoundException absent) {
            return task;
        }
    }

    static Method taskSurfacePreparation(Class<?> task) throws NoSuchMethodException {
        Method prepare = method(task, "prepareSurfaces");
        if (prepare.getReturnType() != void.class
                || Modifier.isStatic(prepare.getModifiers()) || Modifier.isAbstract(prepare.getModifiers())) {
            throw new NoSuchMethodException("Expected a concrete instance method: " + prepare);
        }
        return prepare;
    }

    static Method first(Class<?> owner, String[] names, Class<?>[]... signatures)
            throws NoSuchMethodException {
        for (String name : names) {
            for (Class<?>[] signature : signatures) {
                try {
                    return method(owner, name, signature);
                } catch (NoSuchMethodException absent) {
                    // Try the next known declaration.
                }
            }
        }
        throw new NoSuchMethodException(owner.getName() + "#" + String.join("/", names)
                + " parameters=" + Arrays.deepToString(signatures));
    }

    static Method method(Class<?> owner, String name, Class<?>... signature)
            throws NoSuchMethodException {
        for (Class<?> type = owner; type != null; type = type.getSuperclass()) {
            try {
                Method method = type.getDeclaredMethod(name, signature);
                method.setAccessible(true);
                return method;
            } catch (NoSuchMethodException absent) {
                // WindowManager members can move to a base class.
            }
        }
        throw new NoSuchMethodException(owner.getName() + "#" + name);
    }

    static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        for (Class<?> type = owner; type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException absent) {
                // Preserve the closest declaration if the ROM shadows a field.
            }
        }
        throw new NoSuchFieldException(owner.getName() + "#" + name);
    }

    static String describeCandidates(ClassLoader loader, String owner, String... names) {
        try {
            Class<?> type = Class.forName(owner, false, loader);
            List<String> requested = Arrays.asList(names);
            List<String> candidates = new ArrayList<>();
            for (; type != null; type = type.getSuperclass()) {
                for (Method method : type.getDeclaredMethods()) {
                    if (!requested.contains(method.getName())) continue;
                    candidates.add(method.toString());
                    if (candidates.size() == 6) return String.join("；", candidates);
                }
            }
            return candidates.isEmpty() ? owner + " 无 " + String.join("/", names) : String.join("；", candidates);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            return owner + "：" + failure.getClass().getSimpleName();
        }
    }

    static InputCall inputCall(String name, Class<?>... signature) throws ReflectiveOperationException {
        for (String candidate : INPUT_MANAGERS) {
            try {
                Class<?> type = Class.forName(candidate);
                return new InputCall(type.getMethod("getInstance"), type.getMethod(name, signature));
            } catch (ClassNotFoundException | NoSuchMethodException absent) {
                // Some builds only expose the operation on InputManager.
            }
        }
        throw new NoSuchMethodException(Arrays.toString(INPUT_MANAGERS) + "#" + name
                + " parameters=" + Arrays.toString(signature));
    }

    record InputCall(Method getInstance, Method operation) {
        Object invoke(Object... args) throws ReflectiveOperationException {
            return operation.invoke(getInstance.invoke(null), args);
        }
    }
}
