package com.leaf.hyperdragshare.codex;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.MotionEvent;

import org.junit.Test;

public class LongPressGestureDetectorTest {
    private final CaptureCallback callback = new CaptureCallback();
    private final ManualScheduler scheduler = new ManualScheduler();
    private final LongPressGestureDetector detector =
            new LongPressGestureDetector(500L, 8f, callback, () -> 0L, scheduler);

    @Test
    public void movementDuringCaptureKeepsOriginalHitAndLatestDragPoint() {
        detector.onPointerEvent(MotionEvent.ACTION_DOWN, 20f, 30f, 0L);
        detector.onPointerEvent(MotionEvent.ACTION_MOVE, 24f, 29f, 100L);
        scheduler.fire();
        detector.onPointerEvent(MotionEvent.ACTION_MOVE, 45f, 95f, 550L);

        assertEquals(24f, callback.hitX, 0f);
        assertEquals(29f, callback.hitY, 0f);
        assertEquals(45f, detector.latestX(), 0f);
        assertEquals(95f, detector.latestY(), 0f);
        assertTrue(detector.beginDragging(callback.captureId));
    }

    @Test
    public void liftingDuringCaptureRejectsItsResultEvenAfterAnotherTouch() {
        detector.onPointerEvent(MotionEvent.ACTION_DOWN, 20f, 30f, 0L);
        scheduler.fire();
        long firstCapture = callback.captureId;
        detector.onPointerEvent(MotionEvent.ACTION_UP, 50f, 90f, 550L);
        assertEquals(firstCapture, callback.cancelledId);
        assertFalse(detector.beginDragging(firstCapture));

        detector.onPointerEvent(MotionEvent.ACTION_DOWN, 40f, 50f, 600L);
        scheduler.fire();
        assertFalse(detector.beginDragging(firstCapture));
        assertTrue(detector.beginDragging(callback.captureId));
    }

    @Test
    public void movementBeforeLongPressCancelsTheTimer() {
        detector.onPointerEvent(MotionEvent.ACTION_DOWN, 20f, 30f, 0L);
        detector.onPointerEvent(MotionEvent.ACTION_MOVE, 40f, 30f, 100L);
        scheduler.fire();

        assertEquals(-1L, callback.captureId);
    }

    @Test
    public void twoFingerHoldStartsCountingWhenTheSecondFingerTouches() {
        detector.onDown(20f, 30f, true);
        scheduler.fire();
        assertEquals(-1L, callback.captureId);

        assertTrue(detector.onSecondPointerDown(20f, 30f, 60f, 70f, () -> true));
        scheduler.fire();
        assertEquals(20f, callback.hitX, 0f);
        assertEquals(30f, callback.hitY, 0f);
        assertTrue(detector.beginDragging(callback.captureId));

        detector.cancelBeforeDrag();
        detector.onPointerEvent(MotionEvent.ACTION_MOVE, 40f, 50f, 601L);
        assertEquals(-1L, callback.cancelledId);
        assertEquals(MotionEvent.ACTION_MOVE, callback.dragAction);
    }

    @Test
    public void twoFingerHoldCannotStartAfterFirstFingerHasScrolled() {
        detector.onDown(20f, 30f, true);
        detector.onPointerEvent(MotionEvent.ACTION_MOVE, 32f, 30f, 50L);

        assertFalse(detector.onSecondPointerDown(20f, 30f, 60f, 70f, () -> true));
        scheduler.fire();
        assertEquals(-1L, callback.captureId);
    }

    @Test
    public void touchOnSystemOverlayLeavesTheWholeStreamWithAndroid() {
        detector.onDown(20f, 30f, true);
        assertFalse(detector.onSecondPointerDown(20f, 30f, 60f, 70f, () -> false));

        // An eligible finger joining the same stream cannot reopen recognition.
        assertFalse(detector.onSecondPointerDown(20f, 30f, 60f, 70f, () -> true));
        scheduler.fire();
        assertEquals(-1L, callback.captureId);
    }

    @Test
    public void movingTheSecondFingerCancelsTheHoldEvenWhenTheFirstStaysStill() {
        detector.onDown(20f, 30f, true);
        detector.onSecondPointerDown(20f, 30f, 60f, 70f, () -> true);
        detector.onSecondPointerMove(74f, 70f);

        scheduler.fire();
        assertEquals(-1L, callback.captureId);
    }

    @Test
    public void releasingTheSecondFingerDuringCapturePreventsPreview() {
        detector.onDown(20f, 30f, true);
        detector.onSecondPointerDown(20f, 30f, 60f, 70f, () -> true);
        scheduler.fire();

        detector.cancelBeforeDrag();

        assertEquals(callback.captureId, callback.cancelledId);
        assertFalse(detector.beginDragging(callback.captureId));
    }

    @Test
    public void firstFingerMovementDuringTwoFingerCaptureLeavesTheTouchWithTheApp() {
        detector.onDown(20f, 30f, true);
        detector.onSecondPointerDown(20f, 30f, 60f, 70f, () -> true);
        scheduler.fire();

        detector.onPointerEvent(MotionEvent.ACTION_MOVE, 20f, 45f, 510L);

        assertFalse(detector.beginDragging(callback.captureId));
    }

    private static final class ManualScheduler implements LongPressGestureDetector.Scheduler {
        private Runnable timeout;

        @Override public void postDelayed(Runnable runnable, long delayMillis) {
            timeout = runnable;
        }

        @Override public void removeCallbacks(Runnable runnable) {
            if (timeout == runnable) timeout = null;
        }

        void fire() {
            Runnable scheduled = timeout;
            timeout = null;
            if (scheduled != null) scheduled.run();
        }
    }

    private static final class CaptureCallback implements LongPressGestureDetector.Callback {
        private long captureId = -1L;
        private long cancelledId = -1L;
        private int dragAction = -1;
        private float hitX;
        private float hitY;

        @Override public boolean isLongPressAllowed() { return true; }
        @Override public long longPressTimeoutMillis(float x, float y) { return 500L; }
        @Override public float gestureTouchSlopPx(float x, float y) { return 8f; }
        @Override public void onDrag(int action, float x, float y, long time) { dragAction = action; }

        @Override public void onLongPress(long id, float x, float y) {
            captureId = id;
            hitX = x;
            hitY = y;
        }

        @Override public void onGestureCancelled(long id) {
            cancelledId = id;
        }
    }
}
