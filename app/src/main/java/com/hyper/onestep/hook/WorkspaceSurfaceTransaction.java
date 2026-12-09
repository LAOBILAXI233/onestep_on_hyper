package com.hyper.onestep.hook;

import android.graphics.Rect;
import android.os.Build;
import android.view.SurfaceControl;

import java.lang.reflect.Method;

/** Adapts the default-display task transform to the transaction API available on the device. */
final class WorkspaceSurfaceTransaction {
    private WorkspaceSurfaceTransaction() {}

    static void crop(SurfaceControl.Transaction transaction, SurfaceControl target, Rect crop) {
        if (Build.VERSION.SDK_INT >= 33) transaction.setCrop(target, crop);
        else invoke(Legacy.CROP, transaction, target, crop);
    }

    static void scale(SurfaceControl.Transaction transaction, SurfaceControl target, float scale) {
        if (Build.VERSION.SDK_INT >= 33) transaction.setScale(target, scale, scale);
        else invoke(Legacy.MATRIX, transaction, target, scale, 0f, 0f, scale);
    }

    static void matrix(SurfaceControl.Transaction transaction, SurfaceControl target,
                       float xx, float xy, float yx, float yy) {
        // SurfaceControl.setMatrix takes column-major components.
        invoke(MatrixMethod.SET, transaction, target, xx, yx, xy, yy);
    }

    private static final class MatrixMethod {
        private static final Method SET = Legacy.surfaceMethod("setMatrix", SurfaceControl.class,
                float.class, float.class, float.class, float.class);
    }

    private static void invoke(Method method, SurfaceControl.Transaction transaction, Object... args) {
        try {
            method.invoke(transaction, args);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot update workspace task surface", failure);
        }
    }

    private static final class Legacy {
        private static final Method CROP = surfaceMethod("setWindowCrop", SurfaceControl.class, Rect.class);
        private static final Method MATRIX = surfaceMethod("setMatrix", SurfaceControl.class,
                float.class, float.class, float.class, float.class);

        private static Method surfaceMethod(String name, Class<?>... parameters) {
            try {
                return WorkspacePlatformMethods.method(SurfaceControl.Transaction.class, name, parameters);
            } catch (NoSuchMethodException failure) {
                throw new IllegalStateException("Missing workspace surface transaction method " + name, failure);
            }
        }
    }
}
