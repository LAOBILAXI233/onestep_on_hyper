package com.hyper.onestep.hook;

import android.app.Activity;
import android.graphics.PointF;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.hyper.onestep.feature.logging.HookDiagnostics;
import com.hyper.onestep.feature.logging.WorkspaceDiagnostics;
import com.hyper.onestep.feature.tasks.IWorkspaceRecentsCallback;
import com.hyper.onestep.feature.tasks.WorkspaceWindowProtocol;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.XposedInterface.HookHandle;
import io.github.libxposed.api.XposedInterface.Hooker;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.error.HookFailedError;

/** Routes Quickstep navigation through the existing workspace session. */
final class WorkspaceColorOsNavigation {
    static final String ID_PREFIX = "vanstep.home.workspace-commit.coloros.";
    private static final String TAG = "VanStepColorOS";
    private static final String GESTURE_TARGET = "com.android.quickstep.GestureState$GestureEndTarget";
    private static final String LAUNCHER = "com.android.launcher3.Launcher";
    private static final String TOUCH_SERVICE = "com.android.quickstep.TouchInteractionService";
    private static final String LEGACY_HANDLER = "com.oplus.quickstep.gesture.OplusBaseSwipeUpHandler";
    private static final String LEGACY_WRAPPER = "com.oplus.systemui.shared.system.OplusBaseActivityManagerWrapper";
    private static final String LEGACY_TOGGLE = TOUCH_SERVICE + "$TISBinder";
    private static final int START_TASK_TO_FRONT = 2;
    private static final int START_CANCELED = -96;

    private final ClassLoader loader;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<HookHandle> handles = new CopyOnWriteArrayList<>();
    private final ThreadLocal<Boolean> readingEndTarget = new ThreadLocal<>();
    private ActivityBinding activity;
    private OverviewBinding state;
    private volatile Overview overview;
    private volatile boolean closed;
    private String gestureError;
    private String recentsError;
    private String selectionError;
    private String keyError;

    WorkspaceColorOsNavigation(ClassLoader loader) {
        this.loader = loader;
    }

    static boolean matches(ClassLoader loader) {
        try {
            Class<?> state = Class.forName("com.android.launcher3.LauncherState", false, loader);
            return "com.android.launcher3.states.OPlusBaseState".equals(state.getSuperclass().getName());
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    List<HookHandle> installMissing(XposedModule module) {
        try {
            if (activity == null) activity = resolveActivity();
            installGestures(module);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
            gestureError = describe("手势结束点位", failure);
        }
        if (activity == null) return List.copyOf(handles);
        try {
            if (state == null) state = resolveOverview();
            install(module, "state", state.stateEnd(), chain -> {
                Object result = chain.proceed();
                Overview request = overview;
                if (request != null && request.presenting && request.activity == chain.getThisObject()
                        && chain.getArg(0) == state.normal().get(null)) finish(request);
                return result;
            });
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
            recentsError = describe("桌面多任务状态", failure);
        }
        if (handle("selection") == null) {
            try {
                Method selection = resolveSelection();
                install(module, "selection", selection, chain -> {
                    Overview request = overview;
                    if (request == null || !request.presenting) return chain.proceed();
                    Object rejected = selection.getReturnType() == boolean.class ? Boolean.FALSE : START_CANCELED;
                    if (request.finishing) return rejected;
                    Bundle extras = request.extras();
                    extras.putInt(WorkspaceWindowProtocol.SELECTED_TASK_ID, (int) chain.getArg(0));
                    if (forward(request.activity, WorkspaceWindowProtocol.SELECT_RECENTS_TASK, extras)) {
                        // A native open would launch the same task outside the workspace.
                        if (selection.getReturnType() == boolean.class) return true;
                        return START_TASK_TO_FRONT;
                    }
                    finish(request);
                    return rejected;
                });
            } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
                selectionError = describe("多任务启动点位", failure);
            }
        }
        if (canOpenOverview() && handle("key") == null) {
            try {
                install(module, "key", resolveToggle(), chain -> {
                    Activity home = currentHome();
                    if (home == null || !toggleOverview(home)) return chain.proceed();
                    WorkspaceDiagnostics.info("coloros_navigation", "source=button route=RECENTS");
                    return null;
                });
            } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
                keyError = describe("三键导航多任务点位", failure);
            }
        }
        return List.copyOf(handles);
    }

    void addDiagnostics(Bundle report) {
        report.putBoolean(HookDiagnostics.COLOR_OS_NAVIGATION, true);
        List<String> targets = handles.stream().filter(hook -> hook.getId().startsWith(ID_PREFIX + "gesture."))
                .map(hook -> hook.getExecutable().toString()).collect(Collectors.toList());
        String gestureDetail = targets.isEmpty() ? gestureError : String.join("\n", targets);
        HookDiagnostics.point(report, "colorOsHomeGesture", !targets.isEmpty(), gestureDetail);
        boolean recents = !targets.isEmpty() && canOpenOverview();
        HookDiagnostics.point(report, "colorOsRecentsGesture", recents, recents
                ? gestureDetail + "\n" + handle("state").getExecutable()
                : targets.isEmpty() ? gestureDetail : recentsError != null ? recentsError : selectionError != null ? selectionError
                : "多任务手势需要桌面状态和卡片启动点位");
        diagnostic(report, "selectRecents", "selection", selectionError);
        diagnostic(report, "recentsKey", "key", keyError != null ? keyError : "依赖多任务状态与卡片启动点位");
        HookDiagnostics.point(report, "edgeBackFeedback", false,
                "返回由系统手势监听处理，ColorOS 原生箭头与震动点位待验证");
    }

    private void diagnostic(Bundle report, String key, String id, String error) {
        HookHandle hook = handle(id);
        HookDiagnostics.point(report, key, hook != null,
                hook == null ? error == null ? "未匹配点位" : error : hook.getExecutable().toString());
    }

    void close() {
        closed = true;
        Overview request = overview;
        if (request != null) finish(request);
    }

    private void installGestures(XposedModule module) throws ReflectiveOperationException {
        Class<?> target = type(GESTURE_TARGET);
        Object lastTask = null;
        for (Object value : target.getEnumConstants()) {
            if ("LAST_TASK".equals(((Enum<?>) value).name())) lastTask = value;
        }
        if (lastTask == null) throw new NoSuchFieldException(GESTURE_TARGET + ".LAST_TASK");
        final Object keepTask = lastTask;
        Hooker hooker = chain -> {
            if (closed || readingEndTarget.get() != null) return chain.proceed();
            Object result;
            readingEndTarget.set(Boolean.TRUE);
            try {
                result = chain.proceed();
            } finally {
                readingEndTarget.remove();
            }
            if (!(result instanceof Enum<?> destination)) return result;
            String route = destination.name();
            if (!"HOME".equals(route) && !"RECENTS".equals(route)) return result;
            Activity home = currentHome();
            if (home == null) return result;
            boolean handled = "HOME".equals(route)
                    ? forward(home, WorkspaceWindowProtocol.COMMIT_HOME, null) : toggleOverview(home);
            if (!handled) return result;
            WorkspaceDiagnostics.info("coloros_navigation", "source=gesture route=" + route);
            // Quickstep finishes the native animation on the running task.
            return keepTask;
        };
        List<String> missing = new ArrayList<>();
        for (String owner : List.of(LEGACY_HANDLER, "com.android.quickstep.AbsSwipeUpHandler",
                "com.oplus.quickstep.gesture.c")) {
            try {
                Class<?> handler = type(owner);
                boolean modern = owner.endsWith(".c");
                Method end = checked(handler, modern ? "j" : "calculateEndTarget", target, false,
                        PointF.class, float.class, boolean.class, boolean.class);
                if (modern) {
                    Class<?> parent = handler.getSuperclass();
                    Method inherited = parent.getDeclaredMethod("j", end.getParameterTypes());
                    if (!Modifier.isAbstract(inherited.getModifiers()) || inherited.getReturnType() != target) {
                        throw new NoSuchMethodException("Quickstep end-target override");
                    }
                    checked(parent, "Y", void.class, false, float.class, PointF.class, PointF.class,
                            boolean.class, boolean.class, boolean.class, boolean.class);
                }
                install(module, "gesture." + owner, end, hooker);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
                missing.add(owner + " · " + failure);
            }
        }
        gestureError = handles.stream().anyMatch(hook -> hook.getId().startsWith(ID_PREFIX + "gesture."))
                ? null : "未匹配 Quickstep 手势结束点位\n" + String.join("\n", missing);
        if (gestureError != null) WorkspaceDiagnostics.info("coloros_hook", gestureError);
    }

    private ActivityBinding resolveActivity() throws ReflectiveOperationException {
        Field tracker = type(LAUNCHER).getField("ACTIVITY_TRACKER");
        Method current = tracker.getType().getMethod("getCreatedActivity");
        if (!Modifier.isStatic(tracker.getModifiers()) || !Activity.class.isAssignableFrom(current.getReturnType())) {
            throw new NoSuchMethodException("Launcher.ACTIVITY_TRACKER.getCreatedActivity");
        }
        return new ActivityBinding(tracker, current);
    }

    private Activity currentHome() {
        try {
            Object home = activity.current().invoke(activity.tracker().get(null));
            if (home instanceof Activity launcher && !launcher.isFinishing() && !launcher.isDestroyed()) {
                return launcher;
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            Log.w(TAG, "Cannot read current Launcher activity", failure);
        }
        return null;
    }

    private OverviewBinding resolveOverview() throws ReflectiveOperationException {
        Class<?> launcher = type(LAUNCHER);
        Class<?> launcherState = type("com.android.launcher3.LauncherState");
        Class<?> base = type("com.android.launcher3.statemanager.BaseState");
        Class<?> manager = type("com.android.launcher3.statemanager.StateManager");
        Field normal = launcherState.getField("NORMAL");
        Field recents = launcherState.getField("OVERVIEW");
        if (!Modifier.isStatic(normal.getModifiers()) || !Modifier.isStatic(recents.getModifiers())
                || !launcherState.isAssignableFrom(normal.getType())
                || !launcherState.isAssignableFrom(recents.getType()) || !base.isAssignableFrom(launcherState)) {
            throw new NoSuchFieldException("LauncherState.NORMAL / OVERVIEW");
        }
        return new OverviewBinding(normal, recents, launcher.getMethod("getStateManager"),
                checked(manager, "goToState", void.class, false, base, boolean.class),
                checked(launcher, "onStateSetEnd", void.class, false, launcherState));
    }

    private Method resolveSelection() throws ReflectiveOperationException {
        try {
            return checked(type(LEGACY_WRAPPER), "startActivityFromRecentsCore",
                    boolean.class, false, int.class, Bundle.class, boolean.class);
        } catch (ReflectiveOperationException legacy) {
            Class<?> wrapper = type("k27");
            checked(wrapper, "h", boolean.class, true, int.class, Bundle.class, boolean.class);
            return checked(wrapper, "j", int.class, true, int.class, Bundle.class, boolean.class);
        }
    }

    private Method resolveToggle() throws ReflectiveOperationException {
        Class<?> proxy = type("com.oplus.quickstep.proxy.OplusAbsOverviewProxyImpl");
        Class<?> service = type(TOUCH_SERVICE);
        for (String name : List.of(LEGACY_TOGGLE, "adb")) {
            try {
                Class<?> stub = type(name);
                if (!proxy.isAssignableFrom(stub)
                        || Arrays.stream(stub.getDeclaredFields()).noneMatch(f -> f.getType() == service)) {
                    continue;
                }
                return checked(stub, "onOverviewToggle", void.class, false);
            } catch (ReflectiveOperationException unavailable) {
                Log.d(TAG, "Overview toggle did not match " + name, unavailable);
            }
        }
        throw new NoSuchMethodException(LEGACY_TOGGLE + " / adb.onOverviewToggle()");
    }

    private boolean canOpenOverview() {
        return state != null && handle("state") != null && handle("selection") != null;
    }

    private synchronized boolean toggleOverview(Activity home) {
        if (closed || !canOpenOverview()) return false;
        if (overview != null) {
            finish(overview);
            return true;
        }
        Overview request = new Overview(home);
        if (!forward(home, WorkspaceWindowProtocol.COMMIT_RECENTS, request.extras())) return false;
        overview = request;
        main.postDelayed(() -> {
            if (overview == request && !request.presenting) {
                WorkspaceDiagnostics.info("coloros_navigation", "source=recents outcome=handoff_timeout");
                finish(request);
            }
        }, request, WorkspaceWindowProtocol.RECENTS_HANDOFF_TIMEOUT_MS);
        if (!forward(home, WorkspaceWindowProtocol.PRESENT_RECENTS, request.extras())) finish(request);
        return true;
    }

    private synchronized void finish(Overview request) {
        if (overview != request || request.finishing) return;
        request.finishing = true;
        boolean dispatched = forward(request.activity, WorkspaceWindowProtocol.FINISH_RECENTS, request.extras());
        main.postDelayed(() -> reset(request), request,
                dispatched ? WorkspaceWindowProtocol.RECENTS_HANDOFF_TIMEOUT_MS : 0L);
    }

    private synchronized void reset(Overview request) {
        if (overview != request) return;
        overview = null;
        main.removeCallbacksAndMessages(request);
        if (!request.presenting || request.activity.isDestroyed()) return;
        try {
            state.goTo().invoke(state.manager().invoke(request.activity), state.normal().get(null), false);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            Log.w(TAG, "Cannot restore Launcher after in-slot Recents", failure);
        }
    }

    private static boolean forward(Activity home, String method, Bundle extras) {
        return WorkspaceHomeGestureHook.forwardNavigation(home, method, extras);
    }

    private HookHandle handle(String suffix) {
        return handles.stream().filter(hook -> (ID_PREFIX + suffix).equals(hook.getId())).findFirst().orElse(null);
    }

    private void install(XposedModule module, String suffix, Method method, Hooker hooker) {
        if (handle(suffix) != null) return;
        handles.add(module.hook(method).setId(ID_PREFIX + suffix)
                .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(hooker));
        WorkspaceDiagnostics.info("coloros_hook", "hook=" + suffix + " target=" + method);
    }

    private Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName(name, false, loader);
    }

    private static Method checked(Class<?> owner, String name, Class<?> result, boolean isStatic,
                                  Class<?>... args) throws ReflectiveOperationException {
        Method method = owner.getDeclaredMethod(name, args);
        int flags = method.getModifiers();
        if (method.getReturnType() != result || Modifier.isStatic(flags) != isStatic
                || Modifier.isAbstract(flags)) throw new NoSuchMethodException(method.toString());
        method.setAccessible(true);
        return method;
    }

    private static String describe(String stage, Throwable failure) {
        String detail = stage + " · " + failure;
        WorkspaceDiagnostics.info("coloros_hook", detail);
        return detail;
    }

    private record ActivityBinding(Field tracker, Method current) {}

    private record OverviewBinding(Field normal, Field recents, Method manager, Method goTo, Method stateEnd) {}

    private final class Overview extends IWorkspaceRecentsCallback.Stub {
        final Activity activity;
        volatile boolean presenting;
        volatile boolean finishing;

        Overview(Activity activity) { this.activity = activity; }

        Bundle extras() {
            Bundle extras = new Bundle();
            extras.putBinder(WorkspaceWindowProtocol.RECENTS_REQUEST, asBinder());
            return extras;
        }

        @Override public void onReady() {
            main.post(() -> {
                if (closed || overview != this || presenting || finishing) return;
                try {
                    main.removeCallbacksAndMessages(this);
                    Object manager = state.manager().invoke(activity);
                    presenting = true;
                    state.goTo().invoke(manager, state.recents().get(null), true);
                    WorkspaceDiagnostics.info("coloros_navigation", "source=recents outcome=presented");
                } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                    describe("工作台内多任务显示失败", failure);
                    finish(this);
                }
            });
        }

        @Override public void onClosed() { main.post(() -> reset(this)); }
    }
}
