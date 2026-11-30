package com.hyper.onestep.hook;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.graphics.Rect;
import android.graphics.Region;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import android.view.HapticFeedbackConstants;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import com.hyper.onestep.feature.logging.HookDiagnostics;
import com.hyper.onestep.feature.logging.WorkspaceDiagnostics;
import com.hyper.onestep.feature.tasks.WorkspaceWindowProtocol;
import com.hyper.onestep.ui.gesture.WorkspaceEdgeBackGesture;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.XposedInterface.HookHandle;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.error.HookFailedError;

final class WorkspaceHomeEdgeBack {
    private static final String TAG = "VanStepWorkspaceInput";
    private static final String STUB_CLASS = "com.miui.home.recents.GestureStubView";
    private HookHandle touchHook;
    private volatile ArrowFeedback installedFeedback;
    private String touchDetail = "尚未扫描返回手势入口";
    private String feedbackDetail = "尚未扫描返回箭头";

    void installMissing(XposedModule module, ClassLoader loader, String id, List<HookHandle> handles) {
        if (touchHook == null) {
            installTouch(module, loader, id, handles);
        }
        if (touchHook == null) {
            feedbackDetail = "返回手势入口未就绪：" + touchDetail;
        } else if (installedFeedback == null) {
            installFeedback(module, touchHook.getExecutable().getDeclaringClass(), id, handles);
        }
    }

    void addDiagnostics(Bundle report) {
        HookDiagnostics.point(report, "edgeBack", touchHook != null, touchDetail);
        HookDiagnostics.point(report, "edgeBackFeedback", installedFeedback != null, feedbackDetail);
    }

    private void installTouch(XposedModule module, ClassLoader loader, String id, List<HookHandle> handles) {
        try {
            Class<?> stub = Class.forName(STUB_CLASS, false, loader);
            Method onTouch = stub.getDeclaredMethod("onTouchEvent", MotionEvent.class);
            Map<View, Swipe> streams = Collections.synchronizedMap(new WeakHashMap<>());
            touchHook = module.hook(onTouch).setId(id).setExceptionMode(ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        // HyperOS can attach these overlays to Launcher's gesture looper.
                        if (!(chain.getThisObject() instanceof View view)
                                || !(chain.getArg(0) instanceof MotionEvent event)) return chain.proceed();
                        int action = event.getActionMasked();
                        if (action == MotionEvent.ACTION_DOWN) {
                            Swipe previous = streams.remove(view);
                            if (previous != null) previous.finish(view, false);
                            DisplayMetrics metrics = new DisplayMetrics();
                            ArrowFeedback feedback = installedFeedback;
                            if (!isEdgeDown(view, event, metrics, feedback)) return chain.proceed();
                            Bundle stream = new Bundle();
                            stream.putFloat(WorkspaceWindowProtocol.EDGE_BACK_X, event.getRawX());
                            stream.putFloat(WorkspaceWindowProtocol.EDGE_BACK_Y, event.getRawY());
                            if (feedback != null) {
                                stream.putLong(WorkspaceWindowProtocol.EDGE_BACK_DOWN_TIME, event.getDownTime());
                            }
                            if (!WorkspaceHomeGestureHook.forwardNavigation(
                                    view, WorkspaceWindowProtocol.OWNS_EDGE_BACK_GESTURE, stream)) {
                                return chain.proceed();
                            }
                            // Keep the real DOWN in this stub. The native redirect would cancel
                            // the input monitor that forwards Back to the workspace focus.
                            streams.put(view, new Swipe(event, metrics, feedback));
                            WorkspaceDiagnostics.info("launcher_edge_back", "stream=" + event.getDownTime()
                                    + " side=" + (event.getRawX() < metrics.widthPixels / 2f ? "left" : "right")
                                    + " stage=held nativeFeedback=" + (feedback != null));
                            return true;
                        }
                        Swipe swipe = streams.get(view);
                        if (swipe == null || swipe.downTime != event.getDownTime()) return chain.proceed();
                        switch (action) {
                            case MotionEvent.ACTION_MOVE -> swipe.move(view, event);
                            case MotionEvent.ACTION_POINTER_DOWN -> {
                                swipe.gesture.cancel();
                                swipe.finish(view, false);
                                WorkspaceDiagnostics.info("launcher_edge_back", "stream=" + swipe.downTime
                                        + " stage=cancel reason=multi_touch");
                            }
                            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                streams.remove(view);
                                boolean committed = action == MotionEvent.ACTION_UP
                                        && swipe.gesture.commits(event.getRawX(), event.getRawY());
                                boolean arrowStarted = swipe.arrow != null;
                                swipe.finish(view, committed);
                                WorkspaceDiagnostics.info("launcher_edge_back", "stream=" + swipe.downTime
                                        + " stage=end action=" + action + " committed=" + committed
                                        + " arrowStarted=" + arrowStarted);
                            }
                            default -> { }
                        }
                        return true;
                    });
            handles.add(touchHook);
            touchDetail = onTouch.toString();
            WorkspaceDiagnostics.info("launcher_edge_back_hook", "touch=" + touchDetail);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
            touchDetail = "无法安装 " + STUB_CLASS + ".onTouchEvent(MotionEvent)："
                    + reason(failure);
            WorkspaceDiagnostics.info("launcher_edge_back_hook", "result=unavailable error=" + touchDetail);
        }
    }

    private static boolean isEdgeDown(View view, MotionEvent event, DisplayMetrics metrics, ArrowFeedback feedback) {
        if (!(view.getLayoutParams() instanceof WindowManager.LayoutParams attrs)
                || !event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)) return false;
        String title = attrs.getTitle().toString();
        if (!"GestureStubLeft".equals(title) && !"GestureStubRight".equals(title)
                && (feedback == null || !feedback.inputRegions.containsKey(view))) return false;
        Display display = view.getDisplay();
        if (display == null || display.getDisplayId() != Display.DEFAULT_DISPLAY) return false;
        display.getRealMetrics(metrics);
        return WorkspaceEdgeBackGesture.canStart(event.getRawX(), event.getRawY(),
                metrics.widthPixels, metrics.heightPixels, metrics.density);
    }

    private void installFeedback(XposedModule module, Class<?> stub, String id, List<HookHandle> handles) {
        try {
            Class<?> insets = Class.forName(
                    "com.android.systemui.shared.recents.touchableRegion.InternalInsetsInfoCompat",
                    false, stub.getClassLoader());
            InsetsCallback callback = InsetsCallback.resolve(stub, insets);
            ArrowFeedback feedback = new ArrowFeedback(stub);
            Method setInsets = insets.getMethod("setTouchableInsets", int.class);
            Method setRegion = insets.getMethod("setTouchableRegion", Region.class);
            handles.add(module.hook(callback.method()).setId(id + ".insets").setExceptionMode(ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        if (!(callback.owner(chain.getThisObject()) instanceof View view)) return chain.proceed();
                        Rect original = feedback.inputRegions.get(view);
                        if (original == null) return chain.proceed();
                        if (!feedback.expanded.getBoolean(view)
                                && view.getLayoutParams() instanceof WindowManager.LayoutParams attrs
                                && attrs.width > 0 && view.getWidth() == attrs.width) {
                            feedback.inputRegions.remove(view);
                            return chain.proceed();
                        }
                        // The arrow may draw past the edge strip. Use the original input
                        // bounds until the window has finished shrinking back to that strip.
                        Rect local = new Rect(original);
                        int[] location = new int[2];
                        view.getLocationOnScreen(location);
                        local.offset(-location[0], -location[1]);
                        setInsets.invoke(chain.getArg(0), 3); // TOUCHABLE_INSETS_REGION
                        setRegion.invoke(chain.getArg(0), new Region(local));
                        return null;
                    }));
            installedFeedback = feedback;
            feedbackDetail = callback.method().getName() + " · " + feedback.expanded.getName()
                    + " · " + feedback.start.getDeclaringClass().getSimpleName() + "." + feedback.start.getName();
            WorkspaceDiagnostics.info("launcher_edge_back_feedback", "insets=" + callback.method()
                    + " renderState=" + feedback.expanded + " arrowStart=" + feedback.start);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
            feedbackDetail = "返回箭头点位匹配或安装失败：" + reason(failure);
            WorkspaceDiagnostics.info("launcher_edge_back_feedback", "result=unavailable error=" + feedbackDetail);
        }
    }

    private static String reason(Throwable failure) {
        String message = failure.getMessage();
        return failure.getClass().getSimpleName() + (message == null ? "" : " · " + message);
    }

    private record InsetsCallback(Method method, Field ownerField) {
        static InsetsCallback resolve(Class<?> stub, Class<?> insets) throws ReflectiveOperationException {
            try {
                return new InsetsCallback(stub.getDeclaredMethod("updateTouchRegion", insets), null);
            } catch (NoSuchMethodException legacyLauncher) {
                try {
                    Class<?> listener = Class.forName(stub.getName() + "$1", false, stub.getClassLoader());
                    Field stubOwner = WorkspacePlatformMethods.field(listener, "this$0");
                    if (stubOwner.getType() != stub) throw new NoSuchFieldException(stubOwner.toString());
                    return new InsetsCallback(listener.getDeclaredMethod("onComputeInternalInsets", insets), stubOwner);
                } catch (ReflectiveOperationException failure) {
                    throw new NoSuchMethodException(legacyLauncher.getMessage() + " / " + failure.getMessage());
                }
            }
        }

        Object owner(Object callback) throws IllegalAccessException {
            return ownerField == null ? callback : ownerField.get(callback);
        }
    }

    private static final class Swipe {
        final long downTime;
        final float startY;
        final WorkspaceEdgeBackGesture gesture;
        final ArrowFeedback feedback;
        View arrow;
        float distance;

        Swipe(MotionEvent down, DisplayMetrics metrics, ArrowFeedback feedback) {
            downTime = down.getDownTime();
            startY = down.getRawY();
            gesture = new WorkspaceEdgeBackGesture(down.getRawX(), startY,
                    metrics.widthPixels, metrics.density, down.getEventTime());
            this.feedback = feedback;
        }

        void move(View view, MotionEvent event) {
            if (feedback == null) return;
            try {
                if (gesture.move(event.getRawX(), event.getRawY(), event.getEventTime())) {
                    arrow = feedback.start(view, startY);
                    WorkspaceDiagnostics.info("launcher_edge_back", "stream=" + downTime
                            + " stage=arrow started=" + (arrow != null));
                }
                if (arrow != null) {
                    distance = Math.max(0f, gesture.inwardDistance(event.getRawX()));
                    feedback.move(arrow, distance, gesture.commits(event.getRawX(), event.getRawY()));
                }
            } catch (ReflectiveOperationException | RuntimeException failure) {
                arrow = null;
                feedback.restore(view);
                Log.w(TAG, "Cannot draw Launcher edge Back feedback", failure);
            }
        }

        void finish(View view, boolean committed) {
            if (arrow == null) return;
            View finishing = arrow;
            arrow = null;
            try {
                if (committed) {
                    boolean hapticDone = Boolean.TRUE.equals(feedback.hapticDone.invoke(finishing));
                    if (!hapticDone) feedback.vibrate(view);
                    WorkspaceDiagnostics.info("launcher_edge_back", "stream=" + downTime
                            + " stage=release haptic=" + (hapticDone ? "already_played" : "requested"));
                }
                feedback.stop.invoke(finishing, distance, new AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(Animator animation) {
                        feedback.restore(view);
                    }
                });
            } catch (ReflectiveOperationException | RuntimeException failure) {
                feedback.restore(view);
                Log.w(TAG, "Cannot finish Launcher edge Back feedback", failure);
            }
        }
    }

    private static final class ArrowFeedback {
        final Map<View, Rect> inputRegions = Collections.synchronizedMap(new WeakHashMap<>());
        final Field viewField;
        final Field touchable;
        final Field expanded;
        final Field lastRegion;
        final Field adjustForNotch;
        final Method notchPosition;
        final Method render;
        final Method reset;
        final Method cancelFinish;
        final Method clearHaptic;
        final Method hapticDone;
        final Method vibrate;
        final Field legacyVibrator;
        final Method start;
        final Method progress;
        final Method stop;
        final ReadyState readyState;

        ArrowFeedback(Class<?> stub) throws ReflectiveOperationException {
            viewField = field(stub, "mGestureBackArrowView");
            Class<?> arrowType = viewField.getType();
            touchable = optionalField(stub, "mTouchable", boolean.class);
            Field fullscreen = optionalField(stub, "mRenderFullScreen", boolean.class);
            Field needsRender = optionalField(stub, "mNeedRender", boolean.class);
            expanded = fullscreen != null ? fullscreen : needsRender;
            if (expanded == null) {
                throw new NoSuchFieldException(stub.getName() + ".mRenderFullScreen / mNeedRender (boolean)");
            }
            lastRegion = optionalField(stub, "mLastTouchableRegion", Region.class);
            adjustForNotch = field(stub, "mNeedAdjustArrowPosition");
            notchPosition = method(stub, "calcBackArrowParamsAtNotchSide", float.class);
            render = method(stub, "renderView");
            reset = method(stub, "resetRenderProperty", String.class);
            vibrate = optionalMethod(stub, "shockByBackGesture");
            legacyVibrator = optionalField(stub, "mVibrator", Vibrator.class);
            cancelFinish = method(arrowType, "cancelFinishAnim");
            clearHaptic = method(arrowType, "setArrowFeedBackDone", boolean.class);
            hapticDone = method(arrowType, "isArrowFeedBackDone");
            start = WorkspacePlatformMethods.first(arrowType, new String[]{"onSwipeStart", "onActionDown"},
                    new Class<?>[]{float.class, float.class, float.class});
            progress = WorkspacePlatformMethods.first(arrowType, new String[]{"onSwipeProgress", "onActionMove"},
                    new Class<?>[]{float.class});
            stop = WorkspacePlatformMethods.first(arrowType, new String[]{"onSwipeStop", "onActionUp"},
                    new Class<?>[]{float.class, Animator.AnimatorListener.class});
            readyState = ReadyState.resolve(arrowType, "onActionDown".equals(start.getName()));
        }

        void move(View arrow, float distance, boolean ready) throws ReflectiveOperationException {
            if (readyState != null) readyState.apply(arrow, ready);
            progress.invoke(arrow, distance);
        }

        void vibrate(View stub) throws ReflectiveOperationException {
            if (vibrate != null) vibrate.invoke(stub);
            else if (legacyVibrator != null && legacyVibrator.get(stub) instanceof Vibrator actuator) {
                actuator.vibrate(VibrationEffect.createOneShot(100L, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                stub.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            }
        }

        View start(View view, float y) throws ReflectiveOperationException {
            if (!(viewField.get(view) instanceof View arrow) || !view.isAttachedToWindow()) return null;
            cancelFinish.invoke(arrow);
            if (!inputRegions.containsKey(view)) {
                Region original = lastRegion == null ? null : (Region) lastRegion.get(view);
                Rect bounds = original == null || original.isEmpty()
                        ? new Rect(0, 0, view.getWidth(), view.getHeight()) : original.getBounds();
                int[] location = new int[2];
                view.getLocationOnScreen(location);
                bounds.offset(location[0], location[1]);
                inputRegions.put(view, bounds);
            }
            if (touchable == null) {
                render.invoke(view);
            } else {
                boolean wasTouchable = touchable.getBoolean(view);
                try {
                    touchable.setBoolean(view, true);
                    render.invoke(view);
                } finally {
                    touchable.setBoolean(view, wasTouchable);
                }
            }
            clearHaptic.invoke(arrow, false);
            arrow.setVisibility(View.VISIBLE);
            if (adjustForNotch.getBoolean(view)) {
                int[] position = (int[]) notchPosition.invoke(view, y);
                start.invoke(arrow, (float) position[0], (float) position[1], (float) position[2]);
            } else {
                start.invoke(arrow, y, 0f, -1f);
            }
            return arrow;
        }

        void restore(View view) {
            try {
                if (viewField.get(view) instanceof View arrow) arrow.setVisibility(View.GONE);
                reset.invoke(view, "VanStep Back");
            } catch (ReflectiveOperationException | RuntimeException failure) {
                Log.w(TAG, "Cannot restore Launcher edge Back window", failure);
            }
        }

        private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
            return WorkspacePlatformMethods.field(owner, name);
        }

        private static Field optionalField(Class<?> owner, String name, Class<?> type) {
            try {
                Field field = field(owner, name);
                return field.getType() == type ? field : null;
            } catch (NoSuchFieldException absent) {
                return null;
            }
        }

        private static Method optionalMethod(Class<?> owner, String name, Class<?>... parameters) {
            try {
                return method(owner, name, parameters);
            } catch (NoSuchMethodException absent) {
                return null;
            }
        }

        private static Method method(Class<?> owner, String name, Class<?>... parameters)
                throws NoSuchMethodException {
            return WorkspacePlatformMethods.method(owner, name, parameters);
        }

        private record ReadyState(Method setReady, Object back, Object none) {
            static ReadyState resolve(Class<?> arrowType, boolean required) throws ReflectiveOperationException {
                try {
                    Class<?> type = Class.forName(arrowType.getName() + "$ReadyState", false,
                            arrowType.getClassLoader());
                    Method setter = method(arrowType, "setReadyFinish", type);
                    return new ReadyState(setter, field(type, "READY_STATE_BACK").get(null),
                            field(type, "READY_STATE_NONE").get(null));
                } catch (ClassNotFoundException | NoSuchMethodException | NoSuchFieldException absent) {
                    if (required) throw absent;
                    return null;
                }
            }

            void apply(View arrow, boolean ready) throws ReflectiveOperationException {
                setReady.invoke(arrow, ready ? back : none);
            }
        }
    }
}
