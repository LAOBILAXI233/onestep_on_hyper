package com.hyper.onestep.ui.window;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;

/** Snapshot-only, non-interactive transition on an already elevated workspace panel. Main thread only. */
public final class DockSwitchAnimation implements View.OnAttachStateChangeListener {
    private final ViewGroup panel;
    private final Frame frame = new Frame();
    private Runnable switchAction, done;
    private ValueAnimator animator;
    private boolean ended;

    private DockSwitchAnimation(ViewGroup panel, Runnable onSwitch, Runnable onDone) {
        this.panel = panel;
        this.switchAction = onSwitch;
        this.done = onDone;
    }

    /** All rectangles are physical screen coordinates. Snapshots stay owned by the caller. */
    public static DockSwitchAnimation play(ViewGroup panel, Rect fromWindow, Rect fromIcon,
            Bitmap outgoing, Rect toIcon, Rect toWindow, Bitmap incoming,
            Runnable onSwitch, Runnable onDone) {
        DockSwitchAnimation a = new DockSwitchAnimation(panel, onSwitch, onDone);
        if (panel == null || !panel.isAttachedToWindow() || panel.getWidth() <= 0 || panel.getHeight() <= 0
                || !ValueAnimator.areAnimatorsEnabled() || !valid(outgoing) || !valid(incoming)
                || !valid(fromWindow) || !valid(fromIcon) || !valid(toIcon) || !valid(toWindow)) {
            a.finish();
            return a;
        }
        int[] xy = new int[2];
        panel.getLocationOnScreen(xy);
        final RectF from = local(fromWindow, xy), to = local(toWindow, xy);
        final int direction = toIcon.centerX() >= fromIcon.centerX() ? 1 : -1;
        Rect dirty = new Rect();
        from.roundOut(dirty);
        Rect next = new Rect();
        to.roundOut(next);
        dirty.union(next);
        a.frame.setBounds(dirty);
        a.frame.prepare(outgoing, from, incoming, to, direction);
        panel.getOverlay().add(a.frame);
        panel.addOnAttachStateChangeListener(a);
        ValueAnimator timeline = a.animator = ValueAnimator.ofFloat(0f, 1f);
        timeline.setDuration(180);
        timeline.setInterpolator(new LinearInterpolator());
        timeline.addUpdateListener(anim -> {
            if (a.ended) return;
            float p = (float) anim.getAnimatedValue();
            // Let the secure overlay draw first, then start the real task handoff
            // under it instead of waiting around for half of the animation.
            if (p >= .14f) a.switchOnce();
            if (!a.ended) a.frame.show(p * p * (3f - 2f * p));
        });
        timeline.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) { a.finish(); }
        });
        timeline.start();
        return a;
    }

    private static boolean valid(Bitmap b) { return b != null && !b.isRecycled(); }
    private static boolean valid(Rect r) { return r != null && !r.isEmpty(); }
    private static RectF local(Rect r, int[] xy) {
        RectF out = new RectF(r); out.offset(-xy[0], -xy[1]); return out;
    }
    private void switchOnce() {
        Runnable r = switchAction; switchAction = null; if (r != null) r.run();
    }
    /** Settle the requested switch immediately, including both callbacks if not already invoked. */
    public void cancel() { finish(); }
    private void finish() {
        if (ended) return;
        ended = true;
        if (animator != null) {
            animator.removeAllUpdateListeners(); animator.removeAllListeners(); animator.cancel(); animator = null;
        }
        if (panel != null) {
            panel.removeOnAttachStateChangeListener(this); panel.getOverlay().remove(frame);
        }
        frame.outgoing = null; frame.incoming = null;
        Runnable notify = done; done = null;
        try { switchOnce(); } finally { if (notify != null) notify.run(); }
    }
    @Override public void onViewDetachedFromWindow(View v) { cancel(); }
    @Override public void onViewAttachedToWindow(View v) { }

    private static final class Frame extends Drawable {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        final RectF viewport = new RectF(), outgoingRect = new RectF(), incomingRect = new RectF();
        final RectF destination = new RectF();
        Bitmap outgoing, incoming;
        float progress;
        int direction;

        void prepare(Bitmap previous, RectF from, Bitmap next, RectF to, int dir) {
            outgoing = previous;
            incoming = next;
            direction = dir;
            viewport.set(from); viewport.union(to);
            fit(outgoingRect, from, previous);
            fit(incomingRect, to, next);
        }
        private static void fit(RectF out, RectF pane, Bitmap bitmap) {
            float scale = Math.min(pane.width() / bitmap.getWidth(), pane.height() / bitmap.getHeight());
            float hw = bitmap.getWidth() * scale * .5f, hh = bitmap.getHeight() * scale * .5f;
            out.set(pane.centerX() - hw, pane.centerY() - hh, pane.centerX() + hw, pane.centerY() + hh);
        }
        void show(float p) { progress = p; invalidateSelf(); }
        @Override public void draw(Canvas c) {
            int save = c.save();
            c.clipRect(viewport);
            float travel = direction * viewport.width();
            draw(c, outgoing, outgoingRect, -travel * progress);
            draw(c, incoming, incomingRect, travel * (1f - progress));
            c.restoreToCount(save);
        }
        private void draw(Canvas c, Bitmap b, RectF bounds, float dx) {
            if (!valid(b) || (!c.isHardwareAccelerated() && b.getConfig() == Bitmap.Config.HARDWARE)) return;
            destination.set(bounds); destination.offset(dx, 0f);
            c.drawBitmap(b, null, destination, paint);
        }
        @Override public void setAlpha(int a) { paint.setAlpha(a); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter f) { paint.setColorFilter(f); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
