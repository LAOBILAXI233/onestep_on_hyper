package com.hyper.onestep.hook;

import android.graphics.Rect;
import android.util.Log;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Maps the IME inset for its workspace input target, leaving display-wide insets intact. */
final class WorkspaceImeInsets {
    final Method windowInsetsState;
    private final Method notifyInsetsChanged;
    private final Constructor<?> copyState;
    private final Constructor<?> copySource;
    private final Method peekSource;
    private final Method addSource;
    private final Method getFrame;
    private final Method setFrame;
    private final Method getVisibleFrame;
    private final Method setVisibleFrame;
    private final int imeId;

    record Placement(Object target, Rect app, Rect ime, float scale) {
        Rect map(Rect frame) {
            if (frame.isEmpty()) return new Rect(frame);
            float left = app.left + (app.width() - ime.width() * scale) / 2f;
            Rect mapped = new Rect(
                    Math.round(left + (frame.left - ime.left) * scale),
                    app.bottom + Math.round((frame.top - ime.bottom) * scale),
                    Math.round(left + (frame.right - ime.left) * scale),
                    app.bottom + Math.round((frame.bottom - ime.bottom) * scale));
            if (!mapped.intersect(app)) mapped.setEmpty();
            return mapped;
        }
    }

    static WorkspaceImeInsets resolve(ClassLoader loader) {
        try {
            return new WorkspaceImeInsets(loader);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            Log.w(WorkspaceSystemTaskEngine.TAG, "Workspace IME inset mapping unavailable", failure);
            return null;
        }
    }

    private WorkspaceImeInsets(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> windows = Class.forName("com.android.server.wm.WindowState", false, loader);
        windowInsetsState = WorkspacePlatformMethods.first(windows, new String[]{"getInsetsState"},
                new Class<?>[]{boolean.class}, new Class<?>[0]);
        notifyInsetsChanged = WorkspacePlatformMethods.method(windows, "notifyInsetsChanged");
        Class<?> state = windowInsetsState.getReturnType();
        peekSource = WorkspacePlatformMethods.method(state, "peekSource", int.class);
        Class<?> source = peekSource.getReturnType();
        copyState = state.getConstructor(state);
        copySource = source.getConstructor(source);
        addSource = WorkspacePlatformMethods.method(state, "addSource", source);
        getFrame = WorkspacePlatformMethods.method(source, "getFrame");
        setFrame = WorkspacePlatformMethods.method(source, "setFrame", Rect.class);
        getVisibleFrame = WorkspacePlatformMethods.method(source, "getVisibleFrame");
        setVisibleFrame = WorkspacePlatformMethods.method(source, "setVisibleFrame", Rect.class);
        Field id;
        try {
            id = WorkspacePlatformMethods.field(source, "ID_IME");
        } catch (NoSuchFieldException legacy) {
            id = WorkspacePlatformMethods.field(state, "ITYPE_IME");
        }
        imeId = id.getInt(null);
    }

    Object map(Object original, Placement placement) throws ReflectiveOperationException {
        Object source = peekSource.invoke(original, imeId);
        if (source == null) return original;
        Rect frame = (Rect) getFrame.invoke(source);
        Rect visible = (Rect) getVisibleFrame.invoke(source);
        Rect mappedFrame = placement.map(frame);
        Rect mappedVisible = visible == null ? null : placement.map(visible);
        if (mappedFrame.equals(frame) && java.util.Objects.equals(mappedVisible, visible)) return original;
        Object changed = copySource.newInstance(source);
        setFrame.invoke(changed, mappedFrame);
        if (mappedVisible != null) setVisibleFrame.invoke(changed, mappedVisible);
        Object state = copyState.newInstance(original);
        addSource.invoke(state, changed);
        return state;
    }

    void notifyChanged(Object target) {
        try {
            notifyInsetsChanged.invoke(target);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            Log.w(WorkspaceSystemTaskEngine.TAG, "Cannot refresh the workspace IME insets", failure);
        }
    }
}
