package com.hyper.onestep.ui.window;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import java.util.List;

public final class WorkspaceWindowMoveOverlay extends View {
    public record Target(int slot, int taskId, Rect frame, boolean source, boolean main) {}

    public interface Callbacks {
        void onDrop(Target source, int mainDestination);
        void onCancel();
    }

    private final List<Target> targets;
    private final Rect dock;
    private final int pinnedSlot;
    private final Callbacks callbacks;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final int[] origin = new int[2];
    private final float density;
    private final int touchSlop;
    private Target source;
    private float downX;
    private float downY;
    private float x;
    private float y;
    private boolean moving;
    private Runnable unregisterBack;

    public WorkspaceWindowMoveOverlay(Context context, List<Target> targets, Rect dock, int pinnedSlot,
                                      Callbacks callbacks) {
        super(context);
        this.targets = List.copyOf(targets);
        this.dock = new Rect(dock);
        this.pinnedSlot = pinnedSlot;
        this.callbacks = callbacks;
        density = getResources().getDisplayMetrics().density;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        setFocusableInTouchMode(true);
        setContentDescription("移动窗口，拖到顶部置顶，按返回取消");
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        requestFocus();
        if (Build.VERSION.SDK_INT >= 33) {
            OnBackInvokedDispatcher dispatcher = findOnBackInvokedDispatcher();
            if (dispatcher != null) {
                OnBackInvokedCallback listener = callbacks::onCancel;
                dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, listener);
                unregisterBack = () -> dispatcher.unregisterOnBackInvokedCallback(listener);
            }
        }
    }

    @Override protected void onDetachedFromWindow() {
        if (unregisterBack != null) unregisterBack.run();
        unregisterBack = null;
        super.onDetachedFromWindow();
    }

    @Override public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode != KeyEvent.KEYCODE_BACK) return super.onKeyUp(keyCode, event);
        callbacks.onCancel();
        return true;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        getLocationOnScreen(origin);
        canvas.drawColor(0x28000000);
        if (source != null && source.slot() == pinnedSlot) {
            for (Target target : targets) {
                if (target.main()) drawZone(canvas, target.frame(), "拖回主窗", moving && hit(target.frame()));
            }
        } else {
            drawZone(canvas, dock, pinnedSlot < 0 ? "拖到这里置顶" : "拖到这里交换置顶", moving && hit(dock));
        }
        if (source != null && moving) {
            localBox(source.frame());
            box.offset(x - downX, y - downY);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2 * density);
            paint.setColor(0xDFFFFFFF);
            canvas.drawRoundRect(box, 12 * density, 12 * density, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    private void drawZone(Canvas canvas, Rect frame, String label, boolean highlighted) {
        localBox(frame);
        paint.setColor(highlighted ? 0xEC315883 : 0xD92B343F);
        canvas.drawRoundRect(box, 12 * density, 12 * density, paint);
        paint.setColor(0xFFFFFFFF);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(15 * getResources().getDisplayMetrics().scaledDensity);
        canvas.drawText(label, box.centerX(), box.centerY() - (paint.ascent() + paint.descent()) / 2, paint);
    }

    private void localBox(Rect screen) {
        box.set(screen);
        box.offset(-origin[0], -origin[1]);
    }

    private boolean hit(Rect frame) { return frame.contains((int) x, (int) y); }

    @Override public boolean onTouchEvent(MotionEvent event) {
        x = event.getRawX();
        y = event.getRawY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                downX = x;
                downY = y;
                moving = false;
                source = null;
                for (Target target : targets) {
                    if (target.source() && hit(target.frame())) {
                        source = target;
                        break;
                    }
                }
            }
            case MotionEvent.ACTION_MOVE -> {
                if (source != null && Math.hypot(x - downX, y - downY) >= touchSlop) moving = true;
            }
            case MotionEvent.ACTION_UP -> finish();
            case MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> callbacks.onCancel();
            default -> { }
        }
        invalidate();
        return true;
    }

    private void finish() {
        if (source != null && moving) {
            if (source.slot() == pinnedSlot) {
                for (Target target : targets) {
                    if (target.main() && hit(target.frame())) {
                        callbacks.onDrop(source, target.slot());
                        return;
                    }
                }
            } else if (hit(dock)) {
                callbacks.onDrop(source, -1);
                return;
            }
        }
        callbacks.onCancel();
    }
}
