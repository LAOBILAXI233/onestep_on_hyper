package com.hyper.onestep.ui.gesture;

import com.hyper.onestep.WorkspaceLaunch;

/** Tracks a single default-display corner gesture until it triggers or is cancelled. */
public final class WorkspaceCornerGesture {
    private static final int EDGE_START_DP = 72;
    private static final int EDGE_WIDTH_DP = 32;
    private static final int TRIGGER_DISTANCE_DP = 36;

    private int side = WorkspaceLaunch.NO_SIDE;
    private long downTime;
    private float downX;
    private float downY;
    private int distance;

    public void begin(long time, float x, float y, int width, float density) {
        cancel();
        side = candidateSide(x, y, width, density);
        if (side == WorkspaceLaunch.NO_SIDE) return;
        downTime = time;
        downX = x;
        downY = y;
        distance = Math.max(1, Math.round(TRIGGER_DISTANCE_DP * density));
    }

    public static int candidateSide(float x, float y, int width, float density) {
        if (width <= 0 || density <= 0 || !Float.isFinite(x) || !Float.isFinite(y)
                || y < 0 || y > EDGE_START_DP * density || x < 0 || x >= width) {
            return WorkspaceLaunch.NO_SIDE;
        }
        float edgeWidth = EDGE_WIDTH_DP * density;
        if (x <= edgeWidth) return WorkspaceLaunch.LEFT;
        if (x >= width - edgeWidth) return WorkspaceLaunch.RIGHT;
        return WorkspaceLaunch.NO_SIDE;
    }

    public int move(long time, float x, float y) {
        if (side == WorkspaceLaunch.NO_SIDE || time != downTime
                || !CornerTriggerGesturePolicy.matches(side == WorkspaceLaunch.LEFT,
                        x - downX, y - downY, distance)) return WorkspaceLaunch.NO_SIDE;
        int triggeredSide = side;
        cancel();
        return triggeredSide;
    }

    public void cancel() {
        side = WorkspaceLaunch.NO_SIDE;
    }
}
