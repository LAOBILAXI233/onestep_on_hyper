package com.hyper.onestep.ui.gesture;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class WorkspaceBottomGestureTest {
    @Test
    public void upwardSwipeCanCommitHomeBeforeHold() {
        WorkspaceBottomGesture gesture = new WorkspaceBottomGesture(100f, 300f, 2f);

        assertEquals(WorkspaceBottomGesture.NO_HOLD, gesture.move(100f, 221f, 1_000L));
        assertTrue(gesture.isUpward(115f, 195f));
        assertEquals(1_160L, gesture.move(115f, 195f, 1_020L));
    }

    @Test
    public void holdStartsWhileStillDownAndAllowsSmallDrift() {
        WorkspaceBottomGesture gesture = new WorkspaceBottomGesture(100f, 300f, 1f);

        assertEquals(1_140L, gesture.move(100f, 240f, 1_000L));
        assertEquals(1_140L, gesture.move(105f, 236f, 1_060L));
        assertEquals(1_230L, gesture.move(105f, 225f, 1_090L));
    }

    @Test
    public void retreatOrHorizontalSwipeDoesNotTriggerNavigation() {
        WorkspaceBottomGesture gesture = new WorkspaceBottomGesture(100f, 300f, 1f);

        gesture.move(105f, 230f, 1_000L);
        assertEquals(WorkspaceBottomGesture.NO_HOLD, gesture.move(105f, 276f, 1_020L));
        assertFalse(gesture.isUpward(200f, 240f));
        assertEquals(WorkspaceBottomGesture.NO_HOLD, gesture.move(200f, 240f, 1_040L));
    }
}
