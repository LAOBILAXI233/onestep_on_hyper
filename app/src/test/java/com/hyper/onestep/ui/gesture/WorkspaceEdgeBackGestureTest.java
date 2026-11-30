package com.hyper.onestep.ui.gesture;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class WorkspaceEdgeBackGestureTest {
    @Test
    public void acceptsDeviceEdgesOutsideTopAndBottomGestures() {
        assertTrue(WorkspaceEdgeBackGesture.canStart(5f, 1877f, 1440, 3200, 3.75f));
        assertTrue(WorkspaceEdgeBackGesture.canStart(1439f, 1877f, 1440, 3200, 3.75f));
        assertFalse(WorkspaceEdgeBackGesture.canStart(720f, 1877f, 1440, 3200, 3.75f));
        assertFalse(WorkspaceEdgeBackGesture.canStart(5f, 40f, 1440, 3200, 3.75f));
        assertFalse(WorkspaceEdgeBackGesture.canStart(1439f, 3150f, 1440, 3200, 3.75f));
    }

    @Test
    public void claimsOnceAndCommitsAnInwardSwipeFromEitherEdge() {
        WorkspaceEdgeBackGesture right = new WorkspaceEdgeBackGesture(1439f, 1877f, 1440, 3.75f, 10L);
        WorkspaceEdgeBackGesture left = new WorkspaceEdgeBackGesture(1f, 1877f, 1440, 3.75f, 10L);
        assertTrue(right.move(1385f, 1875f, 40L));
        assertTrue(left.move(55f, 1875f, 40L));
        assertFalse(right.move(1260f, 1880f, 60L));
        assertTrue(right.commits(1200f, 1880f));
        assertTrue(left.commits(240f, 1880f));
    }

    @Test
    public void rejectsVerticalStartsAndUnclaimedSwipes() {
        WorkspaceEdgeBackGesture swipe = new WorkspaceEdgeBackGesture(10f, 600f, 1080, 3f, 0L);
        assertFalse(swipe.commits(200f, 602f));
        assertFalse(swipe.move(15f, 650f, 40L));
        assertFalse(swipe.move(200f, 650f, 70L));
        assertFalse(swipe.commits(200f, 650f));
    }

    @Test
    public void rejectsShortRetractedAndCancelledSwipes() {
        WorkspaceEdgeBackGesture swipe = new WorkspaceEdgeBackGesture(10f, 600f, 1080, 3f, 0L);
        assertTrue(swipe.move(50f, 600f, 30L));
        assertFalse(swipe.commits(70f, 600f));
        assertFalse(swipe.move(170f, 600f, 60L));
        assertFalse(swipe.commits(16f, 600f));
        swipe.cancel();
        assertFalse(swipe.commits(170f, 600f));
    }
}
