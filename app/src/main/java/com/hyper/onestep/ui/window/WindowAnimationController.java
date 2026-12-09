package com.hyper.onestep.ui.window;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.animation.TimeInterpolator;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import android.view.AttachedSurfaceControl;
import android.view.SurfaceControl;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.LinearInterpolator;

import androidx.annotation.RequiresApi;

import com.hyper.onestep.feature.embedding.WindowAnimationSurface;
import com.hyper.onestep.feature.embedding.WorkspaceTaskHost;
import com.hyper.onestep.feature.embedding.EmbeddedAppHost;
import com.hyper.onestep.model.LauncherApp;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.DoubleConsumer;

public final class WindowAnimationController {
    public interface Callbacks {
        OneStepWindowView[] windowViews();
        EmbeddedAppHost[] embeddedHosts();
        LauncherApp[] windowApps();
        ViewGroup workspace();
        Handler mainHandler();
        int activeMainSlot();
        void beginCriticalSection();
        void applyWindowZOrder();
        void refreshAllEmbeddedSlotLayouts();
        void scheduleDeferredWorkFlush();
    }

    private static final String TAG = "VanStep";
    private static final int WINDOW_FRAME_SWITCH_ANIMATION_MS = 200;
    private volatile int animationDurationMs = WINDOW_FRAME_SWITCH_ANIMATION_MS;

    public void setAnimationDurationMs(int durationMs) {
        animationDurationMs = durationMs > 0
                ? durationMs : WINDOW_FRAME_SWITCH_ANIMATION_MS;
    }
    private static final int WINDOW_SURFACE_ANIMATION_LAYER_BASE = 10_000;
    private static final long POST_ANIMATION_ROLE_REFRESH_DELAY_MS = 48L;

    private final Callbacks callbacks;
    private ValueAnimator windowAnimator;
    private List<WindowSurfaceAnimationTarget> windowSurfaceAnimationTargets =
            Collections.emptyList();
    private boolean running;
    private int generation;
    private long lastAnimationEndUptime;
    
    private Rect[] lastTargetRects;
    private Runnable lastOnAnimationFinished;
    private Runnable pendingLayoutCompletion;
    private final Runnable completeLayout = this::completePendingLayout;

    public WindowAnimationController(Callbacks callbacks) {
        this.callbacks = callbacks;
    }

    public void animate(Rect[] targetRects, Runnable onAnimationFinished) {
        animate(targetRects, onAnimationFinished, true);
    }

    public void animate(Rect[] targetRects, Runnable onAnimationFinished,
                        boolean allowSurfaceLayerAnimation) {
        animate(targetRects, onAnimationFinished, allowSurfaceLayerAnimation, false);
    }

    public void animate(Rect[] targetRects, Runnable onAnimationFinished,
                        boolean allowSurfaceLayerAnimation, boolean linear) {
        animate(targetRects, onAnimationFinished, allowSurfaceLayerAnimation, linear, null, null);
    }

    public void animate(Rect[] targetRects, Runnable onAnimationFinished,
                        boolean allowSurfaceLayerAnimation, boolean linear,
                        TimeInterpolator interpolator, DoubleConsumer onProgress) {
        int animationGeneration = ++generation;
        clearPendingLayout();
        cancelActiveAnimation();
        running = true;
        lastTargetRects = targetRects;
        lastOnAnimationFinished = onAnimationFinished;
        int changingWindowCount = 0;
        for (int slot = 0; slot < targetRects.length; slot++) {
            OneStepWindowView windowView = windowViews()[slot];
            if (windowView.getVisibility() == View.VISIBLE
                    && !getWindowFrame(windowView).equals(targetRects[slot])) {
                changingWindowCount++;
            }
        }
        if (changingWindowCount == 0 && onProgress == null) {
            finishWindowFrameAnimation(targetRects, onAnimationFinished);
            return;
        }
        callbacks.beginCriticalSection();
        List<WindowSurfaceAnimationTarget> surfaces = Collections.emptyList();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            surfaces = collectWindowSurfaceAnimationTargets(targetRects, changingWindowCount,
                    allowSurfaceLayerAnimation);
        }
        List<FrameTarget> frames = collectFrameTargets(targetRects, surfaces);
        callbacks.applyWindowZOrder();
        if (!surfaces.isEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            animateWindowSurfaceLayers(animationGeneration, targetRects, surfaces, frames,
                    onAnimationFinished, linear, interpolator, onProgress);
            return;
        }
        // Shelf touch feedback also uses View.animate(). A slot touch must never cancel the
        // completion of the workspace transition or leave input gated on the old layout.
        ValueAnimator animator = createWindowAnimator(linear, interpolator);
        animator.addUpdateListener(value -> {
            float progress = (float) value.getAnimatedValue();
            applyFrames(frames, progress);
            if (onProgress != null) onProgress.accept(progress);
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                if (animationGeneration != generation || animation != windowAnimator) return;
                windowAnimator = null;
                finishWindowFrameAnimation(targetRects, onAnimationFinished);
                Log.d(TAG, "Window frames settled: slots=" + frames.size());
            }
        });
        animator.start();
    }

    private record FrameTarget(View view, float dx, float dy, float sx, float sy) {}

    private List<FrameTarget> collectFrameTargets(Rect[] targetRects,
                                                  List<WindowSurfaceAnimationTarget> surfaces) {
        List<FrameTarget> frames = new ArrayList<>();
        for (int slot = 0; slot < targetRects.length; slot++) {
            OneStepWindowView view = windowViews()[slot];
            resetWindowTransform(view);
            if (view.getVisibility() != View.VISIBLE) continue;
            Rect start = getWindowFrame(view);
            Rect end = targetRects[slot];
            if (start.equals(end) || start.isEmpty()) continue;
            boolean detached = false;
            for (WindowSurfaceAnimationTarget surface : surfaces) {
                if (surface.slot == slot) {
                    detached = true;
                    break;
                }
            }
            float sx = end.width() / (float) start.width();
            float sy = end.height() / (float) start.height();
            float dx = end.left - start.left;
            float dy = end.top - start.top;
            if (!detached && (view.requiresUniformFrameScale()
                    || (windowApps()[slot] != null && embeddedHosts()[slot] instanceof WorkspaceTaskHost))) {
                sx = sy = Math.min(sx, sy);
                dx += (end.width() - start.width() * sx) / 2f;
                dy += (end.height() - start.height() * sy) / 2f;
            }
            view.setPivotX(0f);
            view.setPivotY(0f);
            frames.add(new FrameTarget(view, dx, dy, sx, sy));
        }
        return frames;
    }

    private static void applyFrames(List<FrameTarget> frames, float progress) {
        for (FrameTarget target : frames) {
            View view = target.view();
            view.setTranslationX(progress * target.dx());
            view.setTranslationY(progress * target.dy());
            view.setScaleX(1f + progress * (target.sx() - 1f));
            view.setScaleY(1f + progress * (target.sy() - 1f));
        }
    }

    private ValueAnimator createWindowAnimator(boolean linear, TimeInterpolator interpolator) {
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(animationDurationMs);
        animator.setInterpolator(interpolator != null ? interpolator
                : linear ? new LinearInterpolator() : new AccelerateDecelerateInterpolator());
        windowAnimator = animator;
        return animator;
    }

    private List<WindowSurfaceAnimationTarget> collectWindowSurfaceAnimationTargets(
            Rect[] targetRects, int changingWindowCount, boolean allowSurfaceLayerAnimation) {
        int[] workspaceLocation = new int[2];
        workspace().getLocationInWindow(workspaceLocation);
        List<WindowSurfaceAnimationTarget> targets = new ArrayList<>(changingWindowCount);
        for (int slot = 0; slot < targetRects.length; slot++) {
            OneStepWindowView windowView = windowViews()[slot];
            if (windowView.getVisibility() != View.VISIBLE) {
                continue;
            }
            Rect currentRect = getWindowFrame(windowView);
            Rect targetRect = targetRects[slot];
            if (currentRect.equals(targetRect)) {
                continue;
            }
            EmbeddedAppHost embeddedHost = embeddedHosts()[slot];
            if (windowApps()[slot] == null || !(embeddedHost instanceof WindowAnimationSurface)) {
                continue;
            }
            WindowAnimationSurface host = (WindowAnimationSurface) embeddedHost;
            // Native tasks are outside the View tree and need frame updates even in View-only layouts.
            if (!(host instanceof WorkspaceTaskHost)
                    && (!allowSurfaceLayerAnimation || changingWindowCount < 2)) continue;
            if (!host.ensureWindowAnimationLeash()) {
                continue;
            }
            targets.add(new WindowSurfaceAnimationTarget(slot, host, currentRect, targetRect,
                    workspaceLocation[0], workspaceLocation[1]));
        }
        return targets.size() >= 2 || (targets.size() == 1 && targets.get(0).host instanceof WorkspaceTaskHost)
                ? targets : Collections.emptyList();
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private void animateWindowSurfaceLayers(int animationGeneration, Rect[] targetRects,
                                            List<WindowSurfaceAnimationTarget> targets,
                                            List<FrameTarget> frames,
                                            Runnable onAnimationFinished, boolean linear,
                                            TimeInterpolator interpolator, DoubleConsumer onProgress) {
        boolean nativeFrames = targets.stream().allMatch(target -> target.host instanceof WorkspaceTaskHost);
        SurfaceControl.Transaction transaction = nativeFrames ? null : new SurfaceControl.Transaction();
        for (WindowSurfaceAnimationTarget target : targets) {
            int layer = WINDOW_SURFACE_ANIMATION_LAYER_BASE + target.slot;
            if (target.slot == activeMainSlot()) {
                layer += targetRects.length;
            }
            target.host.prepareWindowSurfaceAnimation(transaction, layer);
        }
        if (transaction != null) transaction.apply();

        ValueAnimator animator = createWindowAnimator(linear, interpolator);
        windowSurfaceAnimationTargets = targets;
        final long animationStartNanos = SystemClock.elapsedRealtimeNanos();
        final long[] lastFrameStartNanos = {0L};
        final long[] frameIntervalTotalNanos = {0L};
        final long[] maxFrameIntervalNanos = {0L};
        final long[] transactionTotalNanos = {0L};
        final long[] maxTransactionNanos = {0L};
        final int[] frameCount = {0};
        animator.addUpdateListener(valueAnimator -> {
            if (animationGeneration != generation
                    || windowAnimator != valueAnimator) {
                return;
            }
            long frameStartNanos = SystemClock.elapsedRealtimeNanos();
            if (lastFrameStartNanos[0] != 0L) {
                long intervalNanos = frameStartNanos - lastFrameStartNanos[0];
                frameIntervalTotalNanos[0] += intervalNanos;
                maxFrameIntervalNanos[0] = Math.max(maxFrameIntervalNanos[0], intervalNanos);
            }
            lastFrameStartNanos[0] = frameStartNanos;
            frameCount[0]++;
            float progress = (float) valueAnimator.getAnimatedValue();
            applyFrames(frames, progress);
            if (onProgress != null) onProgress.accept(progress);
            for (WindowSurfaceAnimationTarget target : targets) {
                target.apply(transaction, progress);
            }
            if (transaction != null) transaction.apply();
            long transactionNanos = SystemClock.elapsedRealtimeNanos() - frameStartNanos;
            transactionTotalNanos[0] += transactionNanos;
            maxTransactionNanos[0] = Math.max(maxTransactionNanos[0], transactionNanos);
        });
        animator.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                long animatorEndNanos = SystemClock.elapsedRealtimeNanos();
                if (cancelled || animationGeneration != generation
                        || windowAnimator != animation) {
                    if (transaction != null) transaction.close();
                    return;
                }
                if (nativeFrames) {
                    finishCommittedWindowSurfaceAnimation(animationGeneration, animation, targetRects,
                            targets, onAnimationFinished, animationStartNanos, animatorEndNanos,
                            frameCount[0], frameIntervalTotalNanos[0], maxFrameIntervalNanos[0],
                            transactionTotalNanos[0], maxTransactionNanos[0]);
                    return;
                }
                transaction.addTransactionCommittedListener(
                        command -> mainHandler().post(command),
                        () -> finishCommittedWindowSurfaceAnimation(animationGeneration,
                                animation, targetRects, targets, onAnimationFinished,
                                animationStartNanos, animatorEndNanos, frameCount[0],
                                frameIntervalTotalNanos[0], maxFrameIntervalNanos[0],
                                transactionTotalNanos[0], maxTransactionNanos[0]));
                
                
                transaction.apply();
                transaction.close();
            }
        });
        animator.start();
    }

    private void finishCommittedWindowSurfaceAnimation(
            int animationGeneration, Animator animation, Rect[] targetRects,
            List<WindowSurfaceAnimationTarget> targets, Runnable onAnimationFinished,
            long animationStartNanos, long animatorEndNanos, int frameCount,
            long frameIntervalTotalNanos, long maxFrameIntervalNanos,
            long transactionTotalNanos, long maxTransactionNanos) {
        if (animationGeneration != generation
                || windowAnimator != animation) {
            return;
        }
        windowAnimator = null;
        windowSurfaceAnimationTargets = Collections.emptyList();
        long finishStartNanos = SystemClock.elapsedRealtimeNanos();
        finishWindowFrameAnimation(targetRects, onAnimationFinished, targets);
        long finishEndNanos = SystemClock.elapsedRealtimeNanos();
        int intervalCount = Math.max(0, frameCount - 1);
        double averageIntervalMs = intervalCount == 0 ? 0d
                : frameIntervalTotalNanos / (double) intervalCount / 1_000_000d;
        double averageTransactionMs = frameCount == 0 ? 0d
                : transactionTotalNanos / (double) frameCount / 1_000_000d;
        Log.i(TAG, String.format(Locale.US,
                "Surface switch animation metrics: total=%.3fms, animator=%.3fms, "
                        + "finish=%.3fms, frames=%d, intervalAvg=%.3fms, "
                        + "intervalMax=%.3fms, transactionAvg=%.3fms, "
                        + "transactionMax=%.3fms, surfaces=%d",
                (finishEndNanos - animationStartNanos) / 1_000_000d,
                (animatorEndNanos - animationStartNanos) / 1_000_000d,
                (finishEndNanos - finishStartNanos) / 1_000_000d,
                frameCount, averageIntervalMs, maxFrameIntervalNanos / 1_000_000d,
                averageTransactionMs, maxTransactionNanos / 1_000_000d, targets.size()));
    }

    private void cancelActiveAnimation() {
        ValueAnimator animator = windowAnimator;
        List<WindowSurfaceAnimationTarget> targets = windowSurfaceAnimationTargets;
        windowAnimator = null;
        windowSurfaceAnimationTargets = Collections.emptyList();
        if (animator != null) {
            animator.cancel();
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !targets.isEmpty()) {
            restoreWindowSurfaceLayersImmediately(targets);
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private void restoreWindowSurfaceLayersImmediately(
            List<WindowSurfaceAnimationTarget> targets) {
        SurfaceControl.Transaction transaction = new SurfaceControl.Transaction();
        for (WindowSurfaceAnimationTarget target : targets) {
            target.host.resetWindowSurfaceAnimation(transaction);
        }
        transaction.apply();
        transaction.close();
    }

    private void finishWindowFrameAnimation(Rect[] targetRects, Runnable onAnimationFinished) {
        finishWindowFrameAnimation(targetRects, onAnimationFinished, Collections.emptyList());
    }

    private void finishWindowFrameAnimation(Rect[] targetRects, Runnable onAnimationFinished,
                                            List<WindowSurfaceAnimationTarget> surfaceTargets) {
        running = false;
        lastAnimationEndUptime = SystemClock.uptimeMillis();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            workspace().suppressLayout(true);
        }
        for (int slot = 0; slot < targetRects.length; slot++) {
            OneStepWindowView windowView = windowViews()[slot];
            setWindowFrame(windowView, targetRects[slot]);
            resetWindowTransform(windowView);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            workspace().suppressLayout(false);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && !surfaceTargets.isEmpty()) {
            callbacks.applyWindowZOrder();
            finishWindowSurfaceAnimations(surfaceTargets);
        }
        lastTargetRects = null;
        lastOnAnimationFinished = null;
        pendingLayoutCompletion = onAnimationFinished != null
                ? onAnimationFinished : callbacks::refreshAllEmbeddedSlotLayouts;
        mainHandler().postDelayed(completeLayout, POST_ANIMATION_ROLE_REFRESH_DELAY_MS);
        callbacks.scheduleDeferredWorkFlush();
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private void finishWindowSurfaceAnimations(List<WindowSurfaceAnimationTarget> targets) {
        SurfaceControl.Transaction transaction = new SurfaceControl.Transaction();
        for (WindowSurfaceAnimationTarget target : targets) {
            target.host.resetWindowSurfaceAnimation(transaction);
        }
        AttachedSurfaceControl rootSurfaceControl = workspace().getRootSurfaceControl();
        boolean scheduledOnDraw = rootSurfaceControl != null
                && rootSurfaceControl.applyTransactionOnDraw(transaction);
        if (!scheduledOnDraw) {
            transaction.apply();
            transaction.close();
        }
        workspace().invalidate();
    }

    private final class WindowSurfaceAnimationTarget {
        final int slot;
        final WindowAnimationSurface host;
        final Rect startRect;
        final Rect endRect;

        WindowSurfaceAnimationTarget(int slot, WindowAnimationSurface host, Rect startRect,
                                     Rect endRect, int windowOffsetX, int windowOffsetY) {
            this.slot = slot;
            this.host = host;
            this.startRect = new Rect(startRect);
            this.endRect = new Rect(endRect);
            if (host instanceof WorkspaceTaskHost task) {
                // Native tasks follow this view frame. Use the layout anchor's
                // actual frame and carry its current insets through to the destination.
                this.startRect.set(task.getWindowBounds());
                this.endRect.set(this.startRect.left + endRect.left - startRect.left,
                        this.startRect.top + endRect.top - startRect.top,
                        this.startRect.right + endRect.right - startRect.right,
                        this.startRect.bottom + endRect.bottom - startRect.bottom);
            } else {
                this.startRect.offset(windowOffsetX, windowOffsetY);
                this.endRect.offset(windowOffsetX, windowOffsetY);
            }
        }

        @RequiresApi(Build.VERSION_CODES.TIRAMISU)
        void apply(SurfaceControl.Transaction transaction, float progress) {
            float left = startRect.left + (endRect.left - startRect.left) * progress;
            float top = startRect.top + (endRect.top - startRect.top) * progress;
            float scaleX = 1f + (endRect.width() / Math.max(1f, startRect.width()) - 1f)
                    * progress;
            float scaleY = 1f + (endRect.height() / Math.max(1f, startRect.height()) - 1f)
                    * progress;
            host.applyWindowSurfaceAnimation(transaction,
                    left - scaleX * startRect.left,
                    top - scaleY * startRect.top,
                    scaleX, scaleY);
        }
    }

    public boolean isRunning() {
        return running;
    }

    public boolean hasUnsettledLayout() {
        return running || pendingLayoutCompletion != null;
    }

    public long getLastAnimationEndUptime() {
        return lastAnimationEndUptime;
    }

    private void clearPendingLayout() {
        mainHandler().removeCallbacks(completeLayout);
        pendingLayoutCompletion = null;
    }

    public void completePendingLayout() {
        Runnable completion = pendingLayoutCompletion;
        clearPendingLayout();
        if (completion != null) {
            completion.run();
        }
    }

    public void cancelAndReset() {
        generation++;
        clearPendingLayout();
        cancelActiveAnimation();
        if (running) {
            for (OneStepWindowView view : windowViews()) {
                if (view != null) resetWindowTransform(view);
            }
        }
        lastTargetRects = null;
        lastOnAnimationFinished = null;
        running = false;
    }

    public void finishNow() {
        if (!running) {
            completePendingLayout();
            return;
        }
        generation++;
        ValueAnimator animator = windowAnimator;
        windowAnimator = null;
        List<WindowSurfaceAnimationTarget> surfaceTargets = windowSurfaceAnimationTargets;
        windowSurfaceAnimationTargets = Collections.emptyList();
        if (animator != null) {
            animator.cancel();
        }
        Rect[] targetRects = lastTargetRects;
        Runnable finished = lastOnAnimationFinished;
        lastTargetRects = null;
        lastOnAnimationFinished = null;
        running = false;
        lastAnimationEndUptime = SystemClock.uptimeMillis();
        if (targetRects != null) {
            finishWindowFrameAnimation(targetRects, finished, surfaceTargets);
            completePendingLayout();
        }
    }

    private OneStepWindowView[] windowViews() { return callbacks.windowViews(); }
    private EmbeddedAppHost[] embeddedHosts() { return callbacks.embeddedHosts(); }
    private LauncherApp[] windowApps() { return callbacks.windowApps(); }
    private ViewGroup workspace() { return callbacks.workspace(); }
    private Handler mainHandler() { return callbacks.mainHandler(); }
    private int activeMainSlot() { return callbacks.activeMainSlot(); }

    private static android.graphics.Rect getWindowFrame(View view) {
        ViewGroup.LayoutParams rawParams = view.getLayoutParams();
        if (!(rawParams instanceof android.widget.FrameLayout.LayoutParams)) {
            return new android.graphics.Rect();
        }
        android.widget.FrameLayout.LayoutParams params =
                (android.widget.FrameLayout.LayoutParams) rawParams;
        return new android.graphics.Rect(params.leftMargin, params.topMargin,
                params.leftMargin + params.width, params.topMargin + params.height);
    }

    private static void setWindowFrame(View view, android.graphics.Rect rect) {
        android.widget.FrameLayout.LayoutParams params =
                (android.widget.FrameLayout.LayoutParams) view.getLayoutParams();
        if (params == null) {
            params = new android.widget.FrameLayout.LayoutParams(rect.width(), rect.height());
        }
        params.width = rect.width();
        params.height = rect.height();
        params.leftMargin = rect.left;
        params.topMargin = rect.top;
        params.gravity = android.view.Gravity.TOP | android.view.Gravity.START;
        view.setLayoutParams(params);
    }

    private static void resetWindowTransform(View view) {
        view.animate().cancel();
        view.setTranslationX(0f);
        view.setTranslationY(0f);
        view.setScaleX(1f);
        view.setScaleY(1f);
        view.setPivotX(view.getWidth() / 2f);
        view.setPivotY(view.getHeight() / 2f);
    }
}
