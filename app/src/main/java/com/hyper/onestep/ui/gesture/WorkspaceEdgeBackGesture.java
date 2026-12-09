package com.hyper.onestep.ui.gesture;

/** Recognizes an inward swipe from either edge of the default display. */
public final class WorkspaceEdgeBackGesture {
    private static final int EDGE_DP = 24;
    private static final int TOP_CLEARANCE_DP = 72;
    private static final int BOTTOM_CLEARANCE_DP = 36;
    private static final int CLAIM_DP = 12;
    private static final int COMMIT_DP = 36;
    private static final long START_TIMEOUT_MS = 1_000L;

    private final float startX;
    private final float startY;
    private final boolean fromLeft;
    private final long startTime;
    private final float claimDistance;
    private final float commitDistance;
    private boolean cancelled;
    private boolean claimed;

    public static boolean canStart(float x, float y, int width, int height, float density) {
        if (width <= 0 || density <= 0f || !(x >= 0f && x < width)
                || !(y > TOP_CLEARANCE_DP * density && y < height - BOTTOM_CLEARANCE_DP * density)) {
            return false;
        }
        float edge = horizontalStartInset(width, density);
        return x < edge || x >= width - edge;
    }

    public static float horizontalStartInset(int width, float density) {
        return Math.min(EDGE_DP * density, width / 8f);
    }

    public WorkspaceEdgeBackGesture(float x, float y, int width, float density, long time) {
        startX = x;
        startY = y;
        fromLeft = x < width / 2f;
        startTime = time;
        claimDistance = CLAIM_DP * density;
        commitDistance = COMMIT_DP * density;
    }

    /** Returns true once, when the inward motion crosses the recognition threshold. */
    public boolean move(float x, float y, long time) {
        if (cancelled || claimed) return false;
        float inward = inwardDistance(x);
        float vertical = Math.abs(y - startY);
        if (time - startTime > START_TIMEOUT_MS || inward < -claimDistance
                || (vertical >= claimDistance && vertical > inward)) {
            cancel();
            return false;
        }
        claimed = inward >= claimDistance && inward > vertical;
        return claimed;
    }

    public boolean commits(float x, float y) {
        float inward = inwardDistance(x);
        return claimed && !cancelled && inward >= commitDistance && inward >= Math.abs(y - startY);
    }

    public void cancel() {
        cancelled = true;
    }

    public float inwardDistance(float x) {
        return fromLeft ? x - startX : startX - x;
    }
}
