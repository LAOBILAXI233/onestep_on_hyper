package com.hyper.onestep.hook;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.KeyguardManager;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import com.hyper.onestep.WorkspaceLaunch;
import com.hyper.onestep.feature.logging.WorkspaceDiagnostics;
import com.hyper.onestep.feature.tasks.IWorkspaceRecentsCallback;
import com.hyper.onestep.feature.tasks.WorkspaceWindowProtocol;
import com.hyper.onestep.ui.gesture.WorkspaceBottomGesture;
import com.hyper.onestep.ui.gesture.WorkspaceCornerGesture;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.XposedInterface.HookHandle;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.error.HookFailedError;

final class WorkspaceHomeGestureHook {
    private static final String HOME_COMMIT_ID = "vanstep.home.workspace-commit";
    static final String RECENTS_KEY_ID = HOME_COMMIT_ID + ".recentsKey";
    static final String ID = "vanstep.home.corner-gesture";
    private static final String TAG = "VanStepWorkspaceInput";

    static HookHandle install(XposedModule module, ClassLoader loader) {
        try {
            Class<?> stub = Class.forName("com.miui.home.recents.GestureStubView", false, loader);
            Method redirect;
            try {
                redirect = stub.getDeclaredMethod("shouldRedirectEvent", MotionEvent.class);
            } catch (NoSuchMethodException legacyLauncher) {
                return installLegacyCorner(module, stub);
            }
            final Field redirectFlag = redirectFlag(stub);
            DisplayMetrics metrics = new DisplayMetrics();
            return module.hook(redirect).setId(ID).setExceptionMode(ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object original = chain.proceed();
                        if (!Boolean.TRUE.equals(original) || !(chain.getThisObject() instanceof View view)
                                || !(chain.getArg(0) instanceof MotionEvent event)
                                || event.getActionMasked() != MotionEvent.ACTION_DOWN
                                || !event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)) return original;
                        int side = cornerSide(view, event, metrics);
                        if (side == WorkspaceLaunch.NO_SIDE) return original;
                        if (redirectFlag != null) redirectFlag.setBoolean(view, false);
                        WorkspaceDiagnostics.info("launcher_corner", "stream=" + event.getDownTime()
                                + " side=" + side + " stage=redirect_suppressed");
                        return false;
                    });
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError e) {
            Log.w(TAG, "HOME corner routing unavailable", e);
            return null;
        }
    }

    private static HookHandle installLegacyCorner(XposedModule module, Class<?> stub)
            throws ReflectiveOperationException {
        Class<?> controller = Class.forName("com.miui.home.recents.GesturesBackController", false,
                stub.getClassLoader());
        Method pointer = controller.getDeclaredMethod("onPointerEvent", MotionEvent.class, stub);
        Map<View, Long> streams = Collections.synchronizedMap(new WeakHashMap<>());
        DisplayMetrics metrics = new DisplayMetrics();
        return module.hook(pointer).setId(ID).setExceptionMode(ExceptionMode.PROTECTIVE)
                .intercept(chain -> {
                    if (!(chain.getArg(0) instanceof MotionEvent event)
                            || !(chain.getArg(1) instanceof View view)
                            || !event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)) return chain.proceed();
                    int action = event.getActionMasked();
                    long stream = event.getDownTime();
                    if (action == MotionEvent.ACTION_DOWN) {
                        streams.remove(view);
                        int side = cornerSide(view, event, metrics);
                        if (side == WorkspaceLaunch.NO_SIDE) return chain.proceed();
                        // The legacy stub still handles taps and its input region. Only its
                        // Back recognizer yields this corner stream to the system monitor.
                        streams.put(view, stream);
                        WorkspaceDiagnostics.info("launcher_corner", "stream=" + stream
                                + " side=" + side + " stage=legacy_back_suppressed");
                        return null;
                    }
                    Long held = streams.get(view);
                    if (held == null || held != stream) return chain.proceed();
                    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                        streams.remove(view);
                    }
                    return null;
                });
    }

    private static int cornerSide(View view, MotionEvent event, DisplayMetrics metrics) {
        Display display = view.getDisplay();
        if (display == null || display.getDisplayId() != Display.DEFAULT_DISPLAY) return WorkspaceLaunch.NO_SIDE;
        KeyguardManager keyguard = view.getContext().getSystemService(KeyguardManager.class);
        if (keyguard == null || keyguard.isKeyguardLocked()) return WorkspaceLaunch.NO_SIDE;
        display.getRealMetrics(metrics);
        int side = WorkspaceCornerGesture.candidateSide(event.getRawX(), event.getRawY(),
                metrics.widthPixels, metrics.density);
        return side == WorkspaceLaunch.NO_SIDE || OneStepGlobalGestureHook.allowsCornerGesture(view.getContext())
                ? side : WorkspaceLaunch.NO_SIDE;
    }

    static boolean isNavigationHook(String id) {
        return id != null && (id.equals(HOME_COMMIT_ID) || id.startsWith(HOME_COMMIT_ID + "."));
    }

    static List<HookHandle> installMissingNavigation(XposedModule module, ClassLoader loader,
                                                      List<HookHandle> existing, WorkspaceHookTrials.Role appHome,
                                                      WorkspaceHomeEdgeBack edgeBack) {
        List<HookHandle> handles = new ArrayList<>(existing);
        if (!hasHook(handles, HOME_COMMIT_ID)) {
            try {
                handles.add(appHome.installBaseline());
            } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
                Log.w(TAG, "Workspace Home gesture notification unavailable", failure);
            }
        }
        edgeBack.installMissing(module, loader, HOME_COMMIT_ID + ".edgeBack", handles);
        List<HookHandle> overview = new ArrayList<>();
        try {
            Class<?> nav = Class.forName("com.miui.home.recents.NavStubView", false, loader);
            if (!hasHook(handles, HOME_COMMIT_ID + ".fromHome")) {
                Method homeToHome = nav.getDeclaredMethod("performHomeToHome");
                handles.add(module.hook(homeToHome).setId(HOME_COMMIT_ID + ".fromHome")
                        .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                            forwardNavigation(chain.getThisObject(), WorkspaceWindowProtocol.COMMIT_HOME);
                            return chain.proceed();
                        }));
            }
            if (!hasHook(handles, HOME_COMMIT_ID + ".selectRecentsTask")) {
                installOverview(module, loader, nav, overview);
                handles.addAll(overview);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
            overview.forEach(HookHandle::unhook);
            Log.w(TAG, "Workspace Launcher and Recents routing partially unavailable", failure);
        }
        return handles;
    }

    private static boolean hasHook(List<HookHandle> hooks, String id) {
        return hooks.stream().anyMatch(hook -> id.equals(hook.getId()));
    }

    private static void installOverview(XposedModule module, ClassLoader loader, Class<?> nav,
                                        List<HookHandle> handles) throws ReflectiveOperationException {
        Class<?> controller = findRecentsWindowController(loader);
        boolean separateRecentsWindow = controller != null;
        Class<?> launcherState = Class.forName("com.miui.home.launcher.LauncherState", false, loader);
        Class<?> gestureMode = Class.forName(nav.getName() + "$ModeGesture", false, loader);
        Method standaloneWindow = separateRecentsWindow
                ? controller.getDeclaredMethod("shouldRecentsViewInWindow") : null;
        Method moveToLauncher = separateRecentsWindow
                ? WorkspacePlatformMethods.method(controller, "reparentToView") : null;
        Method blurTarget = separateRecentsWindow ? WorkspacePlatformMethods.method(Class.forName(
                "com.miui.home.recents.anim.RecentBlurViewElement", false, loader),
                "updateTargetParams", Float.class, Float.class) : null;
        Runnable clearRecentsBlur = resolveRecentsBlurReset(blurTarget);
        GestureTransitionStop stopTransition = separateRecentsWindow ? GestureTransitionStop.resolve(loader) : null;
        Method homeToRecents = nav.getDeclaredMethod("performHomeToRecents");
        Method appToRecents = nav.getDeclaredMethod("performAppToRecents", boolean.class);
        Method onTouch = nav.getDeclaredMethod("onTouchEvent", MotionEvent.class);
        Method finish = nav.getDeclaredMethod("finishDirectly", boolean.class);
        Method reset = nav.getDeclaredMethod("resetLauncherProperty");
        Method finishGesture = nav.getDeclaredMethod("finalization", String.class);
        Method setGestureMode = nav.getDeclaredMethod("setModeGesture", gestureMode);
        Field idle = gestureMode.getField("IDLE");
        Field normal = launcherState.getField("NORMAL");
        Field recents = launcherState.getField("OVERVIEW");
        Field launcher = nav.getDeclaredField("mLauncher");
        Method getWindowController = separateRecentsWindow
                ? launcher.getType().getMethod("getRecentsWindowController") : null;
        Method getStateManager = launcher.getType().getMethod("getStateManager");
        Class<?> manager = getStateManager.getReturnType();
        Method destinationReached = manager.getDeclaredMethod("onStateTransitionEnd", launcherState);
        Method goToState = manager.getMethod("goToState", launcherState, boolean.class);
        Method isInState = launcher.getType().getMethod("isInState", launcherState);
        Method lineProgress = optionalMethod(nav, "updateGestureLineProgress", float.class);
        Method recentsHaptic = findRecentsHaptic(loader);
        WorkspaceDiagnostics.info("launcher_recents", "navStub=" + nav.getName()
                + " stateManager=" + manager.getName()
                + " separateWindow=" + separateRecentsWindow
                + " lineProgress=" + (lineProgress != null) + " haptic=" + (recentsHaptic != null));
        Field recentsDisabled = nav.getDeclaredField(separateRecentsWindow ? "mIsRecentDisabled" : "mDisableTouch");
        Class<?> activities = Class.forName(
                "com.android.systemui.shared.recents.system.ActivityManagerWrapper", false, loader);
        Method openTask = activities.getDeclaredMethod("startActivityFromRecents", int.class, ActivityOptions.class);
        for (Method method : List.of(finish, reset, finishGesture, setGestureMode)) {
            method.setAccessible(true);
        }
        idle.setAccessible(true);
        launcher.setAccessible(true);
        recentsDisabled.setAccessible(true);
        Handler main = new Handler(Looper.getMainLooper());
        class RecentsHandoff {
            private volatile LocalOverview current;

            void settleGesture(View view) throws ReflectiveOperationException {
                try {
                    // Release both Shell's input consumer and Launcher's hold animation.
                    finish.invoke(view, false);
                    if (stopTransition != null) stopTransition.send();
                    reset.invoke(view);
                    setGestureMode.invoke(view, idle.get(null));
                } finally {
                    finishGesture.invoke(view, "VanStep Recents");
                }
            }

            void close(LocalOverview request, boolean resetState, boolean notifyBackend) {
                if (current != request || request.closing) return;
                request.closing = true;
                main.removeCallbacksAndMessages(request);
                try {
                    if (resetState && request.presenting) {
                        goToState.invoke(request.manager, normal.get(null), false);
                    }
                } catch (ReflectiveOperationException | RuntimeException failure) {
                    Log.w(TAG, "Cannot reset Launcher after in-slot Recents", failure);
                } finally {
                    if (request.presenting) clearRecentsBlur.run();
                    current = null;
                    if (notifyBackend) {
                        forwardNavigation(request.source, WorkspaceWindowProtocol.FINISH_RECENTS, request.extras());
                    }
                }
            }

            void entered(LocalOverview request) {
                if (current != request || request.entered) return;
                main.removeCallbacksAndMessages(request);
                request.entered = true;
                Log.i(TAG, "Opened Launcher Recents inside the workspace");
            }

            void ready(LocalOverview request) {
                if (current != request || request.presenting) return;
                try {
                    main.removeCallbacksAndMessages(request);
                    if (moveToLauncher != null) moveToLauncher.invoke(request.controller);
                    Object overviewState = recents.get(null);
                    boolean alreadyInOverview = Boolean.TRUE.equals(isInState.invoke(request.home, overviewState));
                    request.presenting = true;
                    clearRecentsBlur.run();
                    // Animate the Launcher view after its task has moved inside the slot.
                    goToState.invoke(request.manager, overviewState, true);
                    if (alreadyInOverview) entered(request);
                    if (current == request && !request.entered) {
                        main.postDelayed(() -> {
                            Log.w(TAG, "Timed out waiting for Launcher to finish the in-slot Recents animation");
                            close(request, true, true);
                        }, request, WorkspaceWindowProtocol.RECENTS_HANDOFF_TIMEOUT_MS);
                    }
                    if (current == request && request.view != null) vibrateForRecents(recentsHaptic, request.view);
                } catch (ReflectiveOperationException | RuntimeException failure) {
                    Log.w(TAG, "Cannot open Launcher Recents inside the workspace", failure);
                    close(request, true, true);
                }
            }

            LocalOverview open(View view, boolean finishNativeGesture) throws ReflectiveOperationException {
                if (recentsDisabled.getBoolean(view)) return null;
                return open(view, launcher.get(view), view, finishNativeGesture);
            }

            LocalOverview open(Object source, Object home, View view, boolean finishNativeGesture)
                    throws ReflectiveOperationException {
                if (current != null || home == null) return null;
                Object stateManager = getStateManager.invoke(home);
                Object windowController = getWindowController == null ? null : getWindowController.invoke(home);
                if (stateManager == null || (separateRecentsWindow && windowController == null)) return null;
                LocalOverview request = new LocalOverview(source, view, home, stateManager, windowController) {
                    @Override public void onReady() { main.post(() -> ready(this)); }
                    @Override public void onClosed() { main.post(() -> close(this, true, false)); }
                };
                if (!forwardNavigation(source, WorkspaceWindowProtocol.COMMIT_RECENTS, request.extras())) return null;
                current = request;
                try {
                    if (finishNativeGesture) settleGesture(view);
                    main.postDelayed(() -> {
                        Log.w(TAG, "Timed out waiting for the in-slot Recents window");
                        close(request, true, true);
                    }, request, WorkspaceWindowProtocol.RECENTS_HANDOFF_TIMEOUT_MS);
                    if (forwardNavigation(source, WorkspaceWindowProtocol.PRESENT_RECENTS, request.extras())) {
                        return request;
                    }
                } catch (ReflectiveOperationException | RuntimeException failure) {
                    Log.w(TAG, "Cannot open Launcher Recents inside the workspace", failure);
                }
                close(request, true, true);
                // A reserved request has already consumed this gesture, even if presentation failed.
                return request;
            }
        }
        RecentsHandoff handoff = new RecentsHandoff();
        try {
            Class<?> command = Class.forName(
                    "com.miui.home.recents.OverviewCommandHelper$RecentsActivityCommand", false, loader);
            Method toggle = WorkspacePlatformMethods.method(command, "handleCommand", long.class);
            Class<?> application = Class.forName("com.miui.home.launcher.Application", false, loader);
            Method getLauncher = application.getMethod("getLauncher");
            if (toggle.getReturnType() != boolean.class) throw new NoSuchMethodException(toggle.toString());
            handles.add(module.hook(toggle).setId(RECENTS_KEY_ID).setExceptionMode(ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        // Show/Hide commands inherit this type for separate system requests.
                        if (chain.getThisObject().getClass() != command
                                || Looper.myLooper() != main.getLooper()
                                || !(getLauncher.invoke(null) instanceof Activity home)
                                || !launcher.getType().isInstance(home)) return chain.proceed();
                        LocalOverview request = handoff.current;
                        if (request != null) {
                            handoff.close(request, true, true);
                            WorkspaceDiagnostics.info("launcher_recents_key", "action=close");
                            return true;
                        }
                        if (handoff.open(home, home, null, false) == null) return chain.proceed();
                        WorkspaceDiagnostics.info("launcher_recents_key", "action=open");
                        return true;
                    }));
            Log.i(TAG, "Installed workspace three-button Recents via " + toggle);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError unavailable) {
            Log.d(TAG, "Three-button Recents command unavailable", unavailable);
        }
        if (separateRecentsWindow) {
            handles.add(module.hook(standaloneWindow).setId(HOME_COMMIT_ID + ".recentsWindow")
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        LocalOverview request = handoff.current;
                        return request != null && request.controller == chain.getThisObject() ? false : chain.proceed();
                    }));
            handles.add(module.hook(blurTarget).setId(HOME_COMMIT_ID + ".recentsBlur")
                    .setExceptionMode(ExceptionMode.PROTECTIVE)
                    .intercept(chain -> handoff.current == null ? chain.proceed()
                            : chain.proceed(new Object[]{0f, 0f})));
        }
        handles.add(module.hook(destinationReached).setId(HOME_COMMIT_ID + ".recentsState")
                .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object result = chain.proceed();
                    LocalOverview request = handoff.current;
                    if (request != null && request.presenting && request.manager == chain.getThisObject()) {
                        if (chain.getArg(0) == recents.get(null)) handoff.entered(request);
                        else handoff.close(request, false, true);
                    }
                    return result;
                }));
        for (Method method : List.of(homeToRecents, appToRecents)) {
            handles.add(module.hook(method).setId(HOME_COMMIT_ID + "." + method.getName())
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        if (!(chain.getThisObject() instanceof View view) || Looper.myLooper() != main.getLooper()
                                || recentsDisabled.getBoolean(view)) {
                            return chain.proceed();
                        }
                        if (handoff.current != null) {
                            handoff.settleGesture(view);
                            return null;
                        }
                        return handoff.open(view, true) != null ? null : chain.proceed();
                    }));
        }
        class BottomSwipe {
            final View view;
            final long downTime;
            final float startY;
            final float lineTravel;
            final WorkspaceBottomGesture gesture;
            final LocalOverview existingOverview;
            LocalOverview preview;
            long holdAt = WorkspaceBottomGesture.NO_HOLD;
            boolean held;
            boolean cancelled;
            float line;

            BottomSwipe(View view, MotionEvent down) {
                this.view = view;
                downTime = down.getDownTime();
                startY = down.getRawY();
                lineTravel = Math.max(1f, view.getResources().getDisplayMetrics().heightPixels / 3f);
                gesture = new WorkspaceBottomGesture(down.getRawX(), startY,
                        view.getResources().getDisplayMetrics().density);
                existingOverview = handoff.current;
            }

            void hold() {
                if (cancelled || held || !view.isAttachedToWindow()) return;
                held = true;
                if (existingOverview != null) return;
                try {
                    preview = handoff.open(view, false);
                    WorkspaceDiagnostics.info("launcher_bottom", "stream=" + downTime
                            + " stage=hold route=recents reserved=" + (preview != null));
                } catch (ReflectiveOperationException | RuntimeException failure) {
                    Log.w(TAG, "Cannot open Recents during the workspace hold", failure);
                }
            }

            void cancel() {
                if (!cancelled) {
                    WorkspaceDiagnostics.info("launcher_bottom", "stream=" + downTime
                            + " stage=cancel preview=" + (preview != null));
                }
                cancelled = true;
                main.removeCallbacksAndMessages(this);
                updateLine(0f);
                if (preview != null) handoff.close(preview, true, true);
            }

            void updateLine(float progress) {
                if (lineProgress == null || progress == line) return;
                line = progress;
                try {
                    lineProgress.invoke(view, progress);
                } catch (ReflectiveOperationException | RuntimeException failure) {
                    Log.w(TAG, "Cannot update Launcher gesture line", failure);
                }
            }

            void move(MotionEvent event) {
                if (cancelled) return;
                float x = event.getRawX();
                float y = event.getRawY();
                updateLine(Math.min(1f, Math.max(0f, (startY - y) / lineTravel)));
                if (held) {
                    if (!gesture.isUpward(x, y)) cancel();
                    return;
                }
                long next = gesture.move(x, y, event.getEventTime());
                if (holdAt == next) return;
                holdAt = next;
                main.removeCallbacksAndMessages(this);
                if (next != WorkspaceBottomGesture.NO_HOLD) main.postAtTime(this::hold, this, next);
            }

            void release(MotionEvent event) {
                main.removeCallbacksAndMessages(this);
                updateLine(0f);
                if (cancelled || !gesture.isUpward(event.getRawX(), event.getRawY())) {
                    cancel();
                    return;
                }
                if (held) return;
                if (holdAt != WorkspaceBottomGesture.NO_HOLD && event.getEventTime() >= holdAt) {
                    hold();
                } else if (existingOverview != null) {
                    handoff.close(existingOverview, true, true);
                } else {
                    boolean forwarded = forwardNavigation(view, WorkspaceWindowProtocol.COMMIT_HOME);
                    WorkspaceDiagnostics.info("launcher_bottom", "stream=" + downTime
                            + " stage=release route=home forwarded=" + forwarded);
                }
            }
        }
        BottomSwipe[] swipe = new BottomSwipe[1];
        handles.add(module.hook(onTouch).setId(HOME_COMMIT_ID + ".bottomTouch")
                .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    if (Looper.myLooper() != main.getLooper() || !(chain.getThisObject() instanceof View view)
                            || !(chain.getArg(0) instanceof MotionEvent event)) return chain.proceed();
                    int action = event.getActionMasked();
                    BottomSwipe current = swipe[0];
                    if (action == MotionEvent.ACTION_DOWN) {
                        if (current != null) current.cancel();
                        swipe[0] = null;
                        // NavStubView can start a fullscreen Shell transition on DOWN or the first MOVE.
                        if (!event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)
                                || !forwardNavigation(view, WorkspaceWindowProtocol.OWNS_BOTTOM_GESTURE)) {
                            return chain.proceed();
                        }
                        swipe[0] = new BottomSwipe(view, event);
                        WorkspaceDiagnostics.info("launcher_bottom", "stream=" + event.getDownTime()
                                + " stage=claim recentsAlreadyOpen=" + (handoff.current != null));
                        Log.d(TAG, "Claimed bottom gesture for the workspace");
                        return true;
                    }
                    if (current == null || current.view != view || current.downTime != event.getDownTime()) {
                        return chain.proceed();
                    }
                    switch (action) {
                        case MotionEvent.ACTION_MOVE -> current.move(event);
                        case MotionEvent.ACTION_POINTER_DOWN -> current.cancel();
                        case MotionEvent.ACTION_CANCEL -> {
                            swipe[0] = null;
                            current.cancel();
                        }
                        case MotionEvent.ACTION_UP -> {
                            swipe[0] = null;
                            current.release(event);
                        }
                        default -> { }
                    }
                    return true;
                }));
        Log.i(TAG, "Installed workspace bottom gesture interception before Shell Recents");
        handles.add(module.hook(openTask).setId(HOME_COMMIT_ID + ".selectRecentsTask")
                .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    LocalOverview request = handoff.current;
                    if (request == null || !request.presenting) return chain.proceed();
                    if (WorkspacePlatformMethods.hasNativeLaunchPlacement((ActivityOptions) chain.getArg(1))) {
                        Object result = chain.proceed();
                        if (Boolean.TRUE.equals(result)) main.post(() -> handoff.close(request, true, true));
                        return result;
                    }
                    Bundle extras = request.extras();
                    extras.putInt(WorkspaceWindowProtocol.SELECTED_TASK_ID, (int) chain.getArg(0));
                    if (!forwardNavigation(request.source, WorkspaceWindowProtocol.SELECT_RECENTS_TASK, extras)) {
                        main.post(() -> handoff.close(request, true, true));
                    }
                    return true;
                }));
        Log.i(TAG, "Installed workspace Recents task selection");
    }

    private static Runnable resolveRecentsBlurReset(Method target) {
        if (target != null) {
            try {
                Field companion = WorkspacePlatformMethods.field(target.getDeclaringClass(), "Companion");
                Method instance = companion.getType().getMethod("getInstance");
                return () -> {
                    try {
                        Object element = instance.invoke(companion.get(null));
                        if (element != null) target.invoke(element, 0f, 0f);
                    } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                        Log.d(TAG, "Cannot reset Launcher Recents blur", failure);
                    }
                };
            } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
                Log.d(TAG, "Launcher Recents blur reset unavailable", unavailable);
            }
        }
        return () -> {};
    }

    private static Class<?> findRecentsWindowController(ClassLoader loader) {
        try {
            return Class.forName("com.miui.home.recents.RecentsWindowController", false, loader);
        } catch (ClassNotFoundException legacyLauncher) {
            return null;
        }
    }

    private record GestureTransitionStop(Field companion, Method state, Method sendEvent,
                                         Constructor<?> event) {
        static GestureTransitionStop resolve(ClassLoader loader) throws ReflectiveOperationException {
            Class<?> state = Class.forName("com.miui.home.recents.anim.StateManager", false, loader);
            Class<?> event = Class.forName("com.miui.home.common.recents.event.Event", false, loader);
            Class<?> stop = Class.forName("com.miui.home.recents.event.ForceStopTransitionEvent", false, loader);
            Field companion = state.getField("Companion");
            return new GestureTransitionStop(companion, companion.getType().getMethod("getInstance"),
                    state.getMethod("sendEvent", event), stop.getConstructor(String.class));
        }

        void send() throws ReflectiveOperationException {
            sendEvent.invoke(state.invoke(companion.get(null)), event.newInstance("VanStep Recents"));
        }
    }

    private abstract static class LocalOverview extends IWorkspaceRecentsCallback.Stub {
        final Object source;
        final View view;
        final Object home;
        final Object manager;
        final Object controller;
        private volatile boolean presenting;
        private volatile boolean entered;
        private boolean closing;

        LocalOverview(Object source, View view, Object home, Object manager, Object controller) {
            this.source = source;
            this.view = view;
            this.home = home;
            this.manager = manager;
            this.controller = controller;
        }

        Bundle extras() {
            Bundle extras = new Bundle();
            extras.putBinder(WorkspaceWindowProtocol.RECENTS_REQUEST, asBinder());
            return extras;
        }
    }

    static WorkspaceHookTrials.Role appHomeTrial(XposedModule module, ClassLoader loader) {
        return new WorkspaceHookTrials.Role(WorkspaceHookTrials.HOME, "appToHome", HOME_COMMIT_ID,
                () -> appToHomeCandidates(loader),
                (role, method, id) -> hookAppToHome(module, loader, role, method, id));
    }

    private static List<Method> appToHomeCandidates(ClassLoader loader) throws ClassNotFoundException {
        Class<?> nav = Class.forName("com.miui.home.recents.NavStubView", false, loader);
        List<Method> methods = new ArrayList<>(2);
        try {
            Class<?> target = Class.forName(
                    "com.miui.home.common.animate.LaunchAppAndBackHomeAnimTarget", false, loader);
            methods.addAll(WorkspaceHookTrials.resolve(nav, void.class, new String[]{"performAppToHome"},
                    new Class<?>[]{target}));
        } catch (ClassNotFoundException legacyLauncher) {
            // Older launcher builds use the parameterless commit.
        }
        methods.addAll(WorkspaceHookTrials.resolve(nav, void.class, new String[]{"performAppToHome"},
                new Class<?>[0]));
        return methods;
    }

    private static HookHandle hookAppToHome(XposedModule module, ClassLoader loader, WorkspaceHookTrials.Role role,
                                           Method commit, String id) throws ReflectiveOperationException {
        Class<?> nav = Class.forName("com.miui.home.recents.NavStubView", false, loader);
        boolean legacy = commit.getParameterCount() == 0;
        Method finish = WorkspacePlatformMethods.method(nav, "finishDirectly", boolean.class);
        Method resetLauncher = WorkspacePlatformMethods.method(nav, "resetLauncherProperty");
        Method finishGesture = WorkspacePlatformMethods.method(nav, "finalization", String.class);
        Field launcher = WorkspacePlatformMethods.field(nav, "mLauncher");
        Method resetTask = WorkspacePlatformMethods.method(nav, "resetCurrentTaskId", launcher.getType());
        Class<?> mode = legacy ? Class.forName(nav.getName() + "$ModeGesture", false, loader) : null;
        Method setMode = mode == null ? null : optionalMethod(nav, "setModeGesture", mode);
        Object idle = setMode == null ? null : WorkspacePlatformMethods.field(mode, "IDLE").get(null);
        HookHandle handle = module.hook(commit).setId(id).setExceptionMode(ExceptionMode.PROTECTIVE)
                .intercept(chain -> {
                    Object view = chain.getThisObject();
                    if (!role.accepts(commit) || !forwardNavigation(view, WorkspaceWindowProtocol.COMMIT_HOME)) {
                        return chain.proceed();
                    }
                    try {
                        // End the recents animation on the running app and clear the native gesture state.
                        finish.invoke(view, false);
                        resetLauncher.invoke(view);
                        if (setMode != null) setMode.invoke(view, idle);
                        finishGesture.invoke(view, "VanStep Home");
                        resetTask.invoke(view, launcher.get(view));
                        if (legacy) vibrateForLegacyHome(loader, view);
                        role.handled(commit);
                    } catch (ReflectiveOperationException | RuntimeException failure) {
                        Log.w(TAG, "Cannot finish the forwarded Home gesture", failure);
                    }
                    return null;
                });
        Log.i(TAG, "Installed workspace Home gesture forwarding via " + commit);
        return handle;
    }

    private static void vibrateForLegacyHome(ClassLoader loader, Object view) {
        try {
            Class<?> haptic = Class.forName("com.miui.home.launcher.common.HapticFeedbackCompat", false, loader);
            Object instance = haptic.getMethod("getInstance").invoke(null);
            haptic.getMethod("performHomeGestureAccessibilitySwitch", View.class).invoke(instance, view);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            Log.d(TAG, "Launcher Home haptics unavailable", unavailable);
        }
    }

    private static boolean forwardNavigation(Object receiver, String method) {
        return forwardNavigation(receiver, method, null);
    }

    static boolean forwardNavigation(Object receiver, String method, Bundle extras) {
        Context context;
        Display display;
        if (receiver instanceof View view) {
            context = view.getContext();
            display = view.getDisplay();
        } else if (receiver instanceof Activity activity) {
            context = activity;
            display = activity.getWindowManager().getDefaultDisplay();
        } else {
            return false;
        }
        if (display == null || display.getDisplayId() != Display.DEFAULT_DISPLAY) return false;
        KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
        if (keyguard == null || keyguard.isKeyguardLocked()) return false;
        try {
            Bundle response = context.getContentResolver().call(
                    WorkspaceWindowProtocol.TASK_STATE_AUTHORITY, method, null, extras);
            boolean handled = response != null && response.getBoolean(WorkspaceWindowProtocol.HOME_HANDLED);
            if (handled || response == null) {
                WorkspaceDiagnostics.info("launcher_navigation", "method=" + method
                        + " providerResponded=" + (response != null) + " handled=" + handled);
            }
            return handled;
        } catch (RuntimeException failure) {
            Log.w(TAG, "Cannot forward workspace gesture: " + method, failure);
            return false;
        }
    }

    private static Method optionalMethod(Class<?> type, String name, Class<?>... parameters) {
        try {
            Method method = type.getDeclaredMethod(name, parameters);
            method.setAccessible(true);
            return method;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            Log.d(TAG, "Launcher feedback method unavailable: " + name, failure);
            return null;
        }
    }

    private static Method findRecentsHaptic(ClassLoader loader) {
        for (String name : List.of("com.miui.home.common.hapticfeedback.HapticFeedbackCompat",
                "com.miui.home.launcher.common.HapticFeedbackCompat")) {
            try {
                Class<?> haptic = Class.forName(name, false, loader);
                Method method = optionalMethod(haptic, "performEnterRecent", View.class);
                if (method != null) return method;
            } catch (ClassNotFoundException | LinkageError failure) {
                Log.d(TAG, "Launcher Recents haptics unavailable: " + name, failure);
            }
        }
        return null;
    }

    private static void vibrateForRecents(Method effect, View view) {
        if (effect == null) return;
        try {
            Object feedback = effect.getDeclaringClass().getMethod("getInstance").invoke(null);
            effect.invoke(feedback, view);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            Log.w(TAG, "Cannot play Launcher Recents haptics", failure);
        }
    }

    private static Field redirectFlag(Class<?> stub) {
        try {
            Field field = stub.getDeclaredField("mShouldRedirectMotionEvent");
            field.setAccessible(true);
            return field;
        } catch (NoSuchFieldException e) {
            return null;
        }
    }
}
