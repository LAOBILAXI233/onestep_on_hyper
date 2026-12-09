package com.hyper.onestep.ui.widget;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.graphics.drawable.Drawable;

/** SukiSU floating-bar glass, with a translucent capsule fallback when AGSL is unavailable. */
public final class DockGlassDrawable extends Drawable {
    private final float edge;
    private final float density;
    private final Paint lensPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lensTint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Bitmap wallpaper;
    private int sourceWidth, sourceHeight, offsetX, offsetY;
    private boolean pressed;
    private boolean lensDirty = true;
    private boolean shaderUnavailable;
    private SukiSuDockLens lens;
    private final RectF body = new RectF();
    private final RectF rim = new RectF();
    private final Paint tint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint reflection = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bevel = new Paint(Paint.ANTI_ALIAS_FLAG);

    public DockGlassDrawable(float density, boolean dark) {
        this.density = density;
        lensTint.setColor(dark ? 0x50324044 : 0x46f2f7f9);
        edge = Math.max(1f, .75f * density);
        bevel.setStyle(Paint.Style.STROKE);
        bevel.setStrokeWidth(edge);
    }

    @Override protected void onBoundsChange(Rect bounds) {
        lensDirty = true;
        body.set(bounds);
        rim.set(body);
        rim.inset(edge * .5f, edge * .5f);
        if (bounds.isEmpty()) return;
        tint.setShader(new LinearGradient(0, body.top, 0, body.bottom,
                new int[] {0x99dcebf0, 0x5f99b4bd, 0x96435663, 0xc0324850},
                new float[] {0f, .17f, .72f, 1f}, Shader.TileMode.CLAMP));
        reflection.setShader(new LinearGradient(body.left, body.top, body.right, body.bottom,
                new int[] {0x29ffffff, 0x00ffffff, 0x00ffffff, 0x155bd1ee},
                new float[] {0f, .42f, .67f, 1f}, Shader.TileMode.CLAMP));
        bevel.setShader(new LinearGradient(0, body.top, 0, body.bottom,
                new int[] {0x83ffffff, 0x30dff9ff, 0x1699aaba, 0x4cd9f7ff},
                new float[] {0f, .24f, .70f, 1f}, Shader.TileMode.CLAMP));
    }

    public void setWallpaper(Bitmap bitmap, int viewportWidth, int viewportHeight, int dx, int dy) {
        if (wallpaper == bitmap && sourceWidth == viewportWidth && sourceHeight == viewportHeight
                && offsetX == dx && offsetY == dy) return;
        wallpaper = bitmap;
        sourceWidth = viewportWidth;
        sourceHeight = viewportHeight;
        offsetX = dx;
        offsetY = dy;
        lensDirty = true;
        invalidateSelf();
    }

    @Override public boolean isStateful() { return true; }

    @Override protected boolean onStateChange(int[] state) {
        boolean next = false;
        for (int value : state) if (value == android.R.attr.state_pressed) next = true;
        return setContact(next);
    }

    public boolean setContact(boolean next) {
        if (pressed == next) return false;
        pressed = next;
        lensDirty = true;
        invalidateSelf();
        return true;
    }

    @Override public void draw(Canvas canvas) {
        if (body.isEmpty()) return;
        float radius = body.height() * .5f;
        if (Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated() && updateLens()) {
            canvas.drawRoundRect(body, radius, radius, lensPaint);
            canvas.drawRoundRect(body, radius, radius, lensTint);
        } else {
            canvas.drawRoundRect(body, radius, radius, tint);
        }
        canvas.drawRoundRect(body, radius, radius, reflection);
        float bevelRadius = Math.max(0f, radius - edge * .5f);
        canvas.drawRoundRect(rim, bevelRadius, bevelRadius, bevel);
    }

    @androidx.annotation.RequiresApi(33)
    private boolean updateLens() {
        if (shaderUnavailable || wallpaper == null || wallpaper.isRecycled()
                || sourceWidth <= 0 || sourceHeight <= 0) return false;
        if (!lensDirty) return lensPaint.getShader() != null;
        try {
            if (lens == null) lens = new SukiSuDockLens();
            lensPaint.setShader(lens.update(wallpaper, sourceWidth, sourceHeight, offsetX, offsetY,
                    body, density, pressed));
            lensDirty = false;
            return true;
        } catch (RuntimeException | LinkageError unavailable) {
            shaderUnavailable = true;
            lensPaint.setShader(null);
            return false;
        }
    }

    @Override public void getOutline(Outline outline) {
        if (!getBounds().isEmpty()) outline.setRoundRect(getBounds(), body.height() * .5f);
    }

    @Override public void setAlpha(int alpha) {
        tint.setAlpha(alpha);
        lensPaint.setAlpha(alpha);
        lensTint.setAlpha((alpha * 102 + 127) / 255);
        reflection.setAlpha(alpha);
        bevel.setAlpha(alpha);
        invalidateSelf();
    }

    @Override public void setColorFilter(ColorFilter filter) {
        tint.setColorFilter(filter);
        lensPaint.setColorFilter(filter);
        lensTint.setColorFilter(filter);
        reflection.setColorFilter(filter);
        bevel.setColorFilter(filter);
        invalidateSelf();
    }

    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
