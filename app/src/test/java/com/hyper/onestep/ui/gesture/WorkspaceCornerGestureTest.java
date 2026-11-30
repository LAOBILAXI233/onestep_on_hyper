package com.hyper.onestep.ui.gesture;

import static org.junit.Assert.assertEquals;

import com.hyper.onestep.WorkspaceLaunch;

import org.junit.Test;

public class WorkspaceCornerGestureTest {
    private final WorkspaceCornerGesture gesture = new WorkspaceCornerGesture();

    @Test
    public void reportsEachSideAtMostOncePerTouchStream() {
        gesture.begin(10L, 5f, 40f, 1080, 3f);
        assertEquals(WorkspaceLaunch.LEFT, gesture.move(10L, 150f, 100f));
        assertEquals(WorkspaceLaunch.NO_SIDE, gesture.move(10L, 220f, 160f));
        gesture.begin(20L, 1070f, 40f, 1080, 3f);
        assertEquals(WorkspaceLaunch.RIGHT, gesture.move(20L, 900f, 100f));
    }

    @Test
    public void candidateMatchesTheSameBoundsUsedByHomeAndSystemUi() {
        assertEquals(WorkspaceLaunch.LEFT, WorkspaceCornerGesture.candidateSide(96f, 216f, 1080, 3f));
        assertEquals(WorkspaceLaunch.RIGHT, WorkspaceCornerGesture.candidateSide(984f, 216f, 1080, 3f));
        assertEquals(WorkspaceLaunch.NO_SIDE, WorkspaceCornerGesture.candidateSide(97f, 216f, 1080, 3f));
        assertEquals(WorkspaceLaunch.NO_SIDE, WorkspaceCornerGesture.candidateSide(5f, 217f, 1080, 3f));
        assertEquals(WorkspaceLaunch.NO_SIDE, WorkspaceCornerGesture.candidateSide(1080f, 5f, 1080, 3f));
        assertEquals(WorkspaceLaunch.NO_SIDE, WorkspaceCornerGesture.candidateSide(Float.NaN, 5f, 1080, 3f));
    }

    @Test
    public void verticalShadeGestureDoesNotClaimTheCornerStream() {
        gesture.begin(35L, 10f, 5f, 1080, 3f);
        assertEquals(WorkspaceLaunch.NO_SIDE, gesture.move(35L, 15f, 220f));
        gesture.cancel();
        assertEquals(WorkspaceLaunch.NO_SIDE, gesture.move(35L, 220f, 220f));
    }

    @Test
    public void ignoresStaleCancelledAndNonCornerTouches() {
        gesture.begin(10L, 500f, 40f, 1080, 3f);
        assertEquals(WorkspaceLaunch.NO_SIDE, gesture.move(10L, 660f, 100f));
        gesture.begin(20L, 10f, 40f, 1080, 3f);
        assertEquals(WorkspaceLaunch.NO_SIDE, gesture.move(10L, 150f, 100f));
        gesture.cancel();
        assertEquals(WorkspaceLaunch.NO_SIDE, gesture.move(20L, 150f, 100f));
    }
}
