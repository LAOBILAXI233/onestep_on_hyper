package com.hyper.onestep.ui.widget;

import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import android.widget.ImageView;

/** Floating SukiSU-style selection lens. Drawn above the real, still-interactive icon row. */
public final class DockSelectionGlassDrawable extends Drawable {
    private final float dp;
    private final ViewGroup row;
    private final Paint optical = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint finish = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF capsule = new RectF();
    private final RectF inner = new RectF();
    private final Matrix gradientTransform = new Matrix();
    private final float[] gradientUnit = {0f, 0f, 1f, 0f};
    private final float[] gradientCorners = new float[4];
    private final LinearGradient refractedFinish = finishGradient(0x61ffffff, 0x24ffffff, 0x0815252d, 0x3313222b);
    private final LinearGradient fallbackFinish = finishGradient(0x91ffffff, 0x32ffffff, 0x0b102934, 0x3913222b);
    private final LinearGradient rim = new LinearGradient(0f, 0f, 1f, 0f,
            new int[]{0xe6ffffff, 0x698de7ff, 0x28ffffff, 0xb6ffffff},
            new float[]{0f, .31f, .62f, 1f}, Shader.TileMode.CLAMP);
    private View selected;
    private View contact;
    private float center = Float.NaN, destination = Float.NaN, pressure;
    private SpringAnimation move, press;
    private Bitmap wallpaper, iconCapture;
    private int viewportW, viewportH, offsetX, offsetY, windowStart, windowWidth, capLeft, capWidth, capHeight;
    private boolean iconsDirty = true, shaderUnavailable;
    private SukiSuDockLens lens;

    public DockSelectionGlassDrawable(ViewGroup row, float density) {
        this.row = row;
        dp = density;
        outline.setStyle(Paint.Style.STROKE);
        outline.setStrokeWidth(1.05f * dp);
        outline.setShader(rim);
        shadow.setStyle(Paint.Style.STROKE);
        shadow.setStrokeWidth(2.1f * dp);
    }

    private static LinearGradient finishGradient(int top, int upper, int lower, int bottom) {
        return new LinearGradient(0f, 0f, 0f, 1f, new int[]{top, upper, lower, bottom},
                new float[]{0f, .24f, .75f, 1f}, Shader.TileMode.CLAMP);
    }

    public void setWallpaper(Bitmap bitmap, int width, int height, int x, int y) {
        if (wallpaper == bitmap && viewportW == width && viewportH == height && offsetX == x && offsetY == y) return;
        wallpaper = bitmap;
        viewportW = width;
        viewportH = height;
        offsetX = x;
        offsetY = y;
        invalidateSelf();
    }

    public void setVisibleRange(int start, int width) {
        if (windowStart == start && windowWidth == width) return;
        windowStart = start;
        windowWidth = width;
        invalidateSelf();
    }

    public void iconsChanged() {
        iconsDirty = true;
        invalidateSelf();
    }

    public void select(View view) {
        selected = view;
        if (contact == null) moveTo(view);
        invalidateSelf();
    }

    public void beginContact(View view) {
        contact = view;
        if (view == null) return;
        moveTo(view);
        animatePressure(1f);
    }

    public boolean hasContact() { return contact != null; }

    public void follow(float localX) {
        if (contact == null || row.getChildCount() == 0) return;
        if (move != null) move.cancel();
        View first = row.getChildAt(0);
        View last = row.getChildAt(row.getChildCount() - 1);
        center = Math.max(mid(first) - 3f * dp, Math.min(mid(last) + 3f * dp, localX));
        destination = Float.NaN;
        invalidateSelf();
    }

    public void endContact() {
        if (contact == null) return;
        releaseTo(selected, 0f);
    }

    public void releaseTo(View target, float velocityPxPerSecond) {
        contact = null;
        selected = target;
        animatePressure(0f);
        moveTo(target, velocityPxPerSecond, true);
    }

    public void dispose() {
        if (move != null) move.cancel();
        if (press != null) press.cancel();
        contact = null;
        selected = null;
        iconCapture = null;
        wallpaper = null;
        optical.setShader(null);
    }

    private static float mid(View view) { return (view.getLeft() + view.getRight()) * .5f; }

    private void moveTo(View view) { moveTo(view, 0f, false); }

    private void moveTo(View view, float velocity, boolean release) {
        if (view == null || view.getParent() != row || view.getWidth() <= 0) return;
        float next = mid(view);
        if (!release && destination == next && !Float.isNaN(center)) return;
        destination = next;
        if (Float.isNaN(center) || !ValueAnimator.areAnimatorsEnabled()) {
            if (move != null) move.cancel();
            center = next;
            invalidateSelf();
            return;
        }
        if (!release && move != null && move.isRunning()) {
            move.animateToFinalPosition(next);
            return;
        }
        if (move != null) move.cancel();
        float maxVelocity = dp * 1450f;
        float speed = Math.max(-maxVelocity, Math.min(maxVelocity, velocity));
        move = new SpringAnimation(new FloatValueHolder(center))
                .setSpring(new SpringForce(next).setStiffness(550f).setDampingRatio(.76f))
                .setStartVelocity(speed).setMinimumVisibleChange(.4f);
        move.addUpdateListener((animation, position, currentVelocity) -> {
            center = position;
            invalidateSelf();
        });
        move.start();
    }

    private void animatePressure(float next) {
        if (!ValueAnimator.areAnimatorsEnabled()) {
            if (press != null) press.cancel();
            pressure = next;
            invalidateSelf();
            return;
        }
        if (press != null && press.isRunning()) {
            press.animateToFinalPosition(next);
            return;
        }
        press = new SpringAnimation(new FloatValueHolder(pressure))
                .setSpring(new SpringForce(next).setStiffness(680f).setDampingRatio(.72f))
                .setMinimumVisibleChange(.004f);
        press.addUpdateListener((animation, value, velocity) -> {
            pressure = value;
            invalidateSelf();
        });
        press.start();
    }

    @Override public void draw(Canvas canvas) {
        View anchor = contact != null ? contact : selected;
        if (anchor == null || anchor.getParent() != row || anchor.getWidth() <= 0 || row.getHeight() < 2) return;
        if (Float.isNaN(center)) center = mid(anchor);
        float baseHeight = Math.max(1f, row.getHeight() - 13f * dp);
        float tall = Math.min(row.getHeight() - 2f * dp, baseHeight * (1f + .39f * pressure));
        if (tall <= 0f) return;
        float wide = (anchor.getWidth() - 9f * dp) * (1f + .39f * pressure);
        if (wide <= 0f) return;
        float y = row.getHeight() * .5f;
        capsule.set(center - wide * .5f, y - tall * .5f, center + wide * .5f, y + tall * .5f);
        inner.set(capsule);
        inner.inset(.55f * dp, .55f * dp);
        float radius = Math.min(wide, tall) * .5f;
        shadow.setColor(pressure > .1f ? 0x350e1b22 : 0x260e1b22);
        canvas.drawRoundRect(capsule, radius, radius, shadow);
        boolean refracts = Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated() && applyLens();
        if (refracts) canvas.drawRoundRect(capsule, radius, radius, optical);
        LinearGradient surface = refracts ? refractedFinish : fallbackFinish;
        gradientTransform.setScale(1f, tall);
        gradientTransform.postTranslate(0f, capsule.top);
        surface.setLocalMatrix(gradientTransform);
        finish.setShader(surface);
        canvas.drawRoundRect(capsule, radius, radius, finish);
        gradientCorners[0] = capsule.left;
        gradientCorners[1] = capsule.top;
        gradientCorners[2] = capsule.right;
        gradientCorners[3] = capsule.bottom;
        gradientTransform.setPolyToPoly(gradientUnit, 0, gradientCorners, 0, 2);
        rim.setLocalMatrix(gradientTransform);
        canvas.drawRoundRect(inner, Math.max(0f, radius - .55f * dp), Math.max(0f, radius - .55f * dp), outline);
    }

    @androidx.annotation.RequiresApi(33)
    private boolean applyLens() {
        if (shaderUnavailable || wallpaper == null || wallpaper.isRecycled()
                || viewportW <= 0 || viewportH <= 0 || !ensureIconCapture()) return false;
        try {
            if (lens == null) lens = new SukiSuDockLens();
            optical.setShader(lens.updateSelection(wallpaper, viewportW, viewportH, offsetX, offsetY,
                    iconCapture, capLeft, capWidth, capHeight, capsule, dp,
                    Math.max(0f, Math.min(1f, pressure))));
            return true;
        } catch (RuntimeException | LinkageError unavailable) {
            shaderUnavailable = true;
            optical.setShader(null);
            return false;
        }
    }

    private boolean ensureIconCapture() {
        int extra = Math.round(28f * dp);
        int left = Math.max(0, windowStart - extra);
        int right = Math.min(row.getWidth(), windowStart + windowWidth + extra);
        int height = row.getHeight();
        if (right <= left || height <= 0) return false;
        if (!iconsDirty && iconCapture != null && height == capHeight
                && left >= capLeft && right <= capLeft + capWidth && capLeft + capWidth <= row.getWidth()) return true;
        // A small overscan lets a fling reuse its icon texture instead of allocating it each frame.
        int overscan = Math.round(72f * dp);
        left = Math.max(0, left - overscan);
        right = Math.min(row.getWidth(), right + overscan);
        int width = right - left;
        float scale = Math.min(.66f, 900f / width);
        try {
            Bitmap next = Bitmap.createBitmap(Math.max(1, Math.round(width * scale)),
                    Math.max(1, Math.round(height * scale)), Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(next);
            c.scale(next.getWidth() / (float) width, next.getHeight() / (float) height);
            c.translate(-left, 0f);
            for (int i = 0; i < row.getChildCount(); i++) {
                if (!(row.getChildAt(i) instanceof ImageView item)
                        || item.getRight() <= left || item.getLeft() >= right
                        || item.getVisibility() != View.VISIBLE || item.getDrawable() == null) continue;
                c.save();
                c.translate(item.getLeft() + item.getPaddingLeft(), item.getTop() + item.getPaddingTop());
                c.concat(item.getImageMatrix());
                // Only render the icon, not the RippleDrawable or the selection foreground.
                item.getDrawable().draw(c);
                c.restore();
            }
            iconCapture = next;
            capLeft = left;
            capWidth = width;
            capHeight = height;
            iconsDirty = false;
            return true;
        } catch (RuntimeException | OutOfMemoryError unavailable) {
            iconsDirty = false;
            shaderUnavailable = true;
            return false;
        }
    }

    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter filter) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
