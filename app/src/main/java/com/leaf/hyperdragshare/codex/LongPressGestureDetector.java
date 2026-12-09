package com.leaf.hyperdragshare.codex;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;

import java.util.function.BooleanSupplier;

public final class LongPressGestureDetector {
    enum State {
        IDLE,
        WAITING_FOR_SECOND_POINTER,
        PENDING_LONG_PRESS,
        CAPTURING_CONTENT,
        DRAGGING,
        IGNORED_UNTIL_UP
    }

    public interface Callback {
        boolean isLongPressAllowed();

        long longPressTimeoutMillis(float downX, float downY);

        float gestureTouchSlopPx(float downX, float downY);

        void onLongPress(long gestureId, float stableX, float stableY);

        void onDrag(int action, float x, float y, long eventTime);

        void onGestureCancelled(long gestureId);

        default boolean prefersNativeVerticalScroll() { return false; }

        default void onCaptureYieldedToScroll(long gestureId) {}
    }

    interface Clock {
        long now();
    }

    interface Scheduler {
        void postDelayed(Runnable runnable, long delayMillis);

        void removeCallbacks(Runnable runnable);
    }

    private final Callback callback;
    private final Clock clock;
    private final Scheduler scheduler;
    private final long timeoutMillis;
    private final float touchSlop;
    private final Runnable timeoutRunnable = this::onTimeout;

    private State state = State.IDLE;
    private long gestureId;
    private float downX;
    private float downY;
    private float latestX;
    private float latestY;
    private float secondDownX;
    private float secondDownY;
    private float effectiveSlop;
    private boolean twoFingerGesture;

    public LongPressGestureDetector(
            long timeoutMillis,
            float touchSlop,
            Callback callback) {
        this(
                timeoutMillis,
                touchSlop,
                callback,
                SystemClock::uptimeMillis,
                new HandlerScheduler(new Handler(Looper.getMainLooper())));
    }

    LongPressGestureDetector(
            long timeoutMillis,
            float touchSlop,
            Callback callback,
            Clock clock,
            Scheduler scheduler) {
        this.timeoutMillis = Math.max(1L, timeoutMillis);
        this.touchSlop = Math.max(0f, touchSlop);
        this.callback = callback;
        this.clock = clock == null ? SystemClock::uptimeMillis : clock;
        this.scheduler = scheduler == null
                ? new HandlerScheduler(new Handler(Looper.getMainLooper()))
                : scheduler;
    }

    public synchronized void onPointerEvent(int action, float x, float y, long eventTime) {
        if (!Float.isFinite(x) || !Float.isFinite(y)) {
            return;
        }
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                onDown(x, y, false);
                return;
            case MotionEvent.ACTION_MOVE:
                latestX = x;
                latestY = y;
                // A vertical swipe may begin while Assist or snapshot capture is still pending.
                // Keep that input stream on the app instead of cancelling it when preview is ready.
                if ((state == State.PENDING_LONG_PRESS || state == State.CAPTURING_CONTENT)
                        && !twoFingerGesture && callback != null && callback.prefersNativeVerticalScroll()) {
                    float dx = Math.abs(x - downX);
                    float dy = Math.abs(y - downY);
                    if (dy > touchSlop && dy > dx * 1.3f) {
                        if (state == State.CAPTURING_CONTENT) callback.onCaptureYieldedToScroll(gestureId);
                        cancelBeforeDrag();
                        return;
                    }
                }
                if ((state == State.WAITING_FOR_SECOND_POINTER || state == State.PENDING_LONG_PRESS
                        || (state == State.CAPTURING_CONTENT && twoFingerGesture))
                        && movedBeyondSlop(x, y, downX, downY)) {
                    cancelBeforeDrag();
                } else if (state == State.DRAGGING && callback != null) {
                    callback.onDrag(action, x, y, eventTime);
                }
                return;
            case MotionEvent.ACTION_UP:
                latestX = x;
                latestY = y;
                if (state == State.DRAGGING && callback != null) {
                    callback.onDrag(action, x, y, eventTime);
                } else if (state == State.PENDING_LONG_PRESS || state == State.CAPTURING_CONTENT) {
                    notifyCancelledLocked();
                }
                scheduler.removeCallbacks(timeoutRunnable);
                state = State.IDLE;
                return;
            case MotionEvent.ACTION_CANCEL:
                latestX = x;
                latestY = y;
                if (state != State.IDLE) {
                    notifyCancelledLocked();
                }
                scheduler.removeCallbacks(timeoutRunnable);
                state = State.IDLE;
                return;
            default:
                return;
        }
    }

    public synchronized void onDown(float x, float y, boolean twoFinger) {
        cancelCurrentLocked();
        gestureId++;
        downX = latestX = x;
        downY = latestY = y;
        twoFingerGesture = twoFinger;
        if (!Float.isFinite(x) || !Float.isFinite(y) || callback == null || !callback.isLongPressAllowed()) {
            state = State.IGNORED_UNTIL_UP;
            return;
        }
        effectiveSlop = callback.gestureTouchSlopPx(x, y);
        if (effectiveSlop <= 0f) effectiveSlop = touchSlop;
        if (twoFinger) {
            // Let the app recognize a scroll or pinch at its normal movement threshold.
            effectiveSlop = Math.min(effectiveSlop, touchSlop);
            state = State.WAITING_FOR_SECOND_POINTER;
        } else {
            startTimer();
        }
    }

    public synchronized boolean onSecondPointerDown(float firstX, float firstY, float x, float y,
                                                    BooleanSupplier canStart) {
        if (state != State.WAITING_FOR_SECOND_POINTER || movedBeyondSlop(firstX, firstY, downX, downY)
                || !Float.isFinite(x) || !Float.isFinite(y) || !canStart.getAsBoolean()) {
            cancelBeforeDrag();
            return false;
        }
        latestX = firstX;
        latestY = firstY;
        secondDownX = x;
        secondDownY = y;
        startTimer();
        return true;
    }

    public synchronized void onSecondPointerMove(float x, float y) {
        if (movedBeyondSlop(x, y, secondDownX, secondDownY)) cancelBeforeDrag();
    }

    public synchronized void cancelBeforeDrag() {
        if (state == State.WAITING_FOR_SECOND_POINTER || state == State.PENDING_LONG_PRESS
                || state == State.CAPTURING_CONTENT) {
            cancelCurrentLocked();
            state = State.IGNORED_UNTIL_UP;
        }
    }

    private void startTimer() {
        long configuredTimeout = callback.longPressTimeoutMillis(downX, downY);
        state = State.PENDING_LONG_PRESS;
        scheduler.postDelayed(timeoutRunnable, configuredTimeout > 0 ? configuredTimeout : timeoutMillis);
    }

    public synchronized boolean beginDragging(long completedGestureId) {
        if (state != State.CAPTURING_CONTENT || completedGestureId != gestureId) {
            return false;
        }
        state = State.DRAGGING;
        return true;
    }

    public synchronized void captureFailed(long completedGestureId) {
        if (state == State.CAPTURING_CONTENT && completedGestureId == gestureId) {
            state = State.IGNORED_UNTIL_UP;
        }
    }

    public synchronized void cancel() {
        if (state != State.IDLE) {
            notifyCancelledLocked();
        }
        scheduler.removeCallbacks(timeoutRunnable);
        state = State.IDLE;
    }

    synchronized State state() {
        return state;
    }

    public synchronized boolean isCapturing(long expectedGestureId) {
        return state == State.CAPTURING_CONTENT && gestureId == expectedGestureId;
    }

    public synchronized float latestX() {
        return latestX;
    }

    public synchronized float latestY() {
        return latestY;
    }

    private synchronized void onTimeout() {
        if (state != State.PENDING_LONG_PRESS) {
            return;
        }
        if (callback == null || !callback.isLongPressAllowed()) {
            state = State.IGNORED_UNTIL_UP;
            return;
        }
        state = State.CAPTURING_CONTENT;
        callback.onLongPress(gestureId, latestX, latestY);
    }

    private void cancelCurrentLocked() {
        if (state != State.IDLE) {
            notifyCancelledLocked();
        }
        scheduler.removeCallbacks(timeoutRunnable);
        state = State.IDLE;
    }

    private void notifyCancelledLocked() {
        if (callback != null) {
            callback.onGestureCancelled(gestureId);
        }
    }

    private static float distanceSquared(float x1, float y1, float x2, float y2) {
        float dx = x1 - x2;
        float dy = y1 - y2;
        return dx * dx + dy * dy;
    }

    private boolean movedBeyondSlop(float x, float y, float originX, float originY) {
        return !Float.isFinite(x) || !Float.isFinite(y)
                || distanceSquared(x, y, originX, originY) > effectiveSlop * effectiveSlop;
    }

    private static final class HandlerScheduler implements Scheduler {
        private final Handler handler;

        HandlerScheduler(Handler handler) {
            this.handler = handler;
        }

        @Override
        public void postDelayed(Runnable runnable, long delayMillis) {
            handler.postDelayed(runnable, delayMillis);
        }

        @Override
        public void removeCallbacks(Runnable runnable) {
            handler.removeCallbacks(runnable);
        }
    }
}
