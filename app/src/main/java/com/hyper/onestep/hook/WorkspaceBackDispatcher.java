package com.hyper.onestep.hook;

import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import android.view.Display;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Routes a Back received by Van to a window inside a current workspace task. */
final class WorkspaceBackDispatcher {
    private static final int FOCUS_RECHECK_MS = 16;
    private static final int FOCUS_TIMEOUT_MS = 250;
    private static final int INJECT_ASYNC = 0;

    private final Handler handler;
    private final Field rootWindowContainer;
    private final Field currentFocus;
    private final Field taskId;
    private final Method topFocusedDisplay;
    private final Method displayId;
    private final Method windowTask;
    private final Method windowUid;
    private final Method windowVisible;
    private final Method windowVisibleRequested;
    private final Method canReceiveKeys;
    private final Method getWindow;
    private final Method callbackInfo;
    private final Method getCallback;
    private final Method onBackInvoked;
    private final WorkspacePlatformMethods.InputCall legacyBackInput;

    WorkspaceBackDispatcher(ClassLoader loader, Handler handler) throws ReflectiveOperationException {
        this.handler = handler;
        Class<?> service = wm(loader, "ActivityTaskManagerService");
        Class<?> display = wm(loader, "DisplayContent");
        Class<?> window = wm(loader, "WindowState");
        rootWindowContainer = field(service, "mRootWindowContainer");
        currentFocus = field(display, "mCurrentFocus");
        taskId = field(wm(loader, "Task"), "mTaskId");
        topFocusedDisplay = method(wm(loader, "RootWindowContainer"), "getTopFocusedDisplayContent");
        displayId = method(display, "getDisplayId");
        windowTask = method(window, "getTask");
        windowUid = method(window, "getOwningUid");
        windowVisible = method(window, "isVisible");
        windowVisibleRequested = method(window, "isVisibleRequested");
        canReceiveKeys = method(window, "canReceiveKeys");
        getWindow = method(wm(loader, "WindowContainer"), "getWindow", Predicate.class);
        Method info = null;
        Method callback = null;
        Method invoke = null;
        try {
            info = WorkspacePlatformMethods.method(window, "getOnBackInvokedCallbackInfo");
            callback = info.getReturnType().getMethod("getCallback");
            invoke = callback.getReturnType().getMethod("onBackInvoked");
        } catch (NoSuchMethodException unavailable) {
            Log.d(WorkspaceSystemTaskEngine.TAG, "Workspace Back callback unavailable");
        }
        callbackInfo = info;
        getCallback = callback;
        onBackInvoked = invoke;
        WorkspacePlatformMethods.InputCall input = null;
        try {
            input = WorkspacePlatformMethods.inputCall("injectInputEvent", InputEvent.class, int.class, int.class);
        } catch (ClassNotFoundException | NoSuchMethodException unavailable) {
            Log.d(WorkspaceSystemTaskEngine.TAG, "UID-targeted workspace Back unavailable");
        }
        legacyBackInput = input;
    }

    // Called under the WindowManager global lock, in system_server.
    boolean dispatch(Object service, Object lock, int hostTaskId, int hostUid,
                     List<Object> eligible, Object lastFocused, Predicate<Object> ownsTarget,
                     Consumer<Object> focusTarget)
            throws ReflectiveOperationException {
        Focus focus = readFocus(service, hostTaskId, hostUid);
        Map<Object, Object> fallbackWindows = new IdentityHashMap<>();
        if (focus.host()) {
            for (Object candidate : eligible) {
                if (taskId.getInt(candidate) == hostTaskId) continue;
                Object window = getWindow.invoke(candidate,
                        (Predicate<Object>) child -> isEligibleWindow(child, candidate));
                if (window != null) fallbackWindows.put(candidate, window);
            }
        }
        Object task = selectTask(focus.task(), focus.host(), eligible, fallbackWindows.keySet(),
                lastFocused);
        if (task == null || taskId.getInt(task) == hostTaskId || !ownsTarget.test(task)) return false;
        Object window = focus.host() ? fallbackWindows.get(task) : focus.window();
        if (!isEligibleWindow(window, task)) return false;
        int targetTaskId = taskId.getInt(task);
        Object info = onBackInvoked == null ? null : callbackInfo.invoke(window);
        Object callback = info == null ? null : getCallback.invoke(info);
        if (callback != null) {
            // This Binder callback is oneway and belongs to the selected window.
            onBackInvoked.invoke(callback);
            logBack(hostTaskId, targetTaskId, "callback");
            return true;
        }

        if (legacyBackInput == null) return false;
        int targetUid = (int) windowUid.invoke(window);
        if (targetUid < 0 || targetUid == hostUid) return false;
        long deadline = SystemClock.uptimeMillis();
        if (focus.host()) {
            focusTarget.accept(task);
            deadline += FOCUS_TIMEOUT_MS;
        }
        long focusDeadline = deadline;
        return handler.post(() -> sendLegacyBack(service, lock, hostTaskId, hostUid, task,
                targetTaskId, targetUid, focusDeadline, ownsTarget));
    }

    static Object selectTask(Object focused, boolean hostFocused, List<?> eligible,
                             Collection<?> visible, Object recent) {
        if (!hostFocused) return focused != null && eligible.contains(focused) ? focused : null;
        if (recent != null && visible.contains(recent)) return recent;
        return visible.size() == 1 ? visible.iterator().next() : null;
    }

    private void sendLegacyBack(Object service, Object lock, int hostTaskId, int hostUid,
                                Object task, int targetTaskId, int targetUid, long deadline,
                                Predicate<Object> ownsTarget) {
        try {
            synchronized (lock) {
                if (!ownsTarget.test(task)) {
                    logBack(hostTaskId, targetTaskId, "no-candidate");
                    return;
                }
                Focus focus = readFocus(service, hostTaskId, hostUid);
                if (focus.host() && SystemClock.uptimeMillis() < deadline) {
                    handler.postDelayed(() -> sendLegacyBack(service, lock, hostTaskId, hostUid,
                            task, targetTaskId, targetUid, deadline, ownsTarget), FOCUS_RECHECK_MS);
                    return;
                }
                if (!isEligibleWindow(focus.window(), task)
                        || (int) windowUid.invoke(focus.window()) != targetUid) {
                    logBack(hostTaskId, targetTaskId, "no-candidate");
                    return;
                }
            }
            logBack(hostTaskId, targetTaskId, injectLegacyBack(targetUid) ? "legacy" : "no-candidate");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            logBack(hostTaskId, targetTaskId, "no-candidate");
            Log.w(WorkspaceSystemTaskEngine.TAG, "Cannot send legacy workspace Back", e);
        }
    }

    private static void logBack(int hostTaskId, int targetTaskId, String route) {
        Log.i(WorkspaceSystemTaskEngine.TAG, "Back hostTask=" + hostTaskId + " targetTask="
                + targetTaskId + " route=" + route);
    }

    private Focus readFocus(Object service, int hostTaskId, int hostUid)
            throws ReflectiveOperationException {
        Object display = topFocusedDisplay.invoke(rootWindowContainer.get(service));
        Object window = display != null && (int) displayId.invoke(display) == Display.DEFAULT_DISPLAY
                ? currentFocus.get(display) : null;
        Object task = window == null ? null : windowTask.invoke(window);
        boolean host = task != null && taskId.getInt(task) == hostTaskId
                && (int) windowUid.invoke(window) == hostUid;
        return new Focus(window, task, host);
    }

    private boolean isEligibleWindow(Object window, Object task) {
        try {
            return window != null && windowTask.invoke(window) == task
                    && (boolean) windowVisible.invoke(window)
                    && (boolean) windowVisibleRequested.invoke(window)
                    && (boolean) canReceiveKeys.invoke(window);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot inspect workspace window", e);
        }
    }

    private boolean injectLegacyBack(int targetUid) throws ReflectiveOperationException {
        Method setDisplayId = KeyEvent.class.getMethod("setDisplayId", int.class);
        long when = SystemClock.uptimeMillis();
        KeyEvent down = backKey(when, KeyEvent.ACTION_DOWN);
        KeyEvent up = backKey(when, KeyEvent.ACTION_UP);
        setDisplayId.invoke(down, Display.DEFAULT_DISPLAY);
        setDisplayId.invoke(up, Display.DEFAULT_DISPLAY);
        return (boolean) legacyBackInput.invoke(down, INJECT_ASYNC, targetUid)
                && (boolean) legacyBackInput.invoke(up, INJECT_ASYNC, targetUid);
    }

    private static KeyEvent backKey(long when, int action) {
        return new KeyEvent(when, when, action, KeyEvent.KEYCODE_BACK, 0, 0,
                KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                KeyEvent.FLAG_FROM_SYSTEM | KeyEvent.FLAG_VIRTUAL_HARD_KEY, InputDevice.SOURCE_KEYBOARD);
    }

    private record Focus(Object window, Object task, boolean host) {}

    private static Class<?> wm(ClassLoader loader, String name) throws ClassNotFoundException {
        return Class.forName("com.android.server.wm." + name, false, loader);
    }

    private static Field field(Class<?> owner, String name) throws ReflectiveOperationException {
        return WorkspacePlatformMethods.field(owner, name);
    }

    private static Method method(Class<?> owner, String name, Class<?>... parameters)
            throws ReflectiveOperationException {
        return WorkspacePlatformMethods.method(owner, name, parameters);
    }
}
