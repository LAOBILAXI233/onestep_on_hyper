package com.hyper.onestep.ui.gesture;

/** Tracks the upward swipe and stationary hold inside the workspace. */
public final class WorkspaceBottomGesture {
    public static final long NO_HOLD = -1L;
    private static final long HOLD_MS = 140L;
    private final float startX;
    private final float startY;
    private final float minRise;
    private final float holdSlop;
    private float holdX;
    private float holdY;
    private long holdAt = NO_HOLD;

    public WorkspaceBottomGesture(float x, float y, float density) {
        startX = x;
        startY = y;
        minRise = 44f * density;
        holdSlop = 12f * density;
    }

    public boolean isUpward(float x, float y) {
        float rise = startY - y;
        return rise >= minRise && rise >= Math.abs(x - startX);
    }

    public long move(float x, float y, long time) {
        if (!isUpward(x, y)) {
            holdAt = NO_HOLD;
        } else if (holdAt == NO_HOLD || Math.abs(x - holdX) > holdSlop || Math.abs(y - holdY) > holdSlop) {
            holdX = x;
            holdY = y;
            holdAt = time + HOLD_MS;
        }
        return holdAt;
    }
}
