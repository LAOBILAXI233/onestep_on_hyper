package com.hyper.onestep.hook;

import static com.hyper.onestep.hook.WorkspaceLaunchReveal.Readiness.DRAWN;
import static com.hyper.onestep.hook.WorkspaceLaunchReveal.Readiness.UNSUPPORTED;
import static com.hyper.onestep.hook.WorkspaceLaunchReveal.Readiness.WAITING;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class WorkspaceLaunchRevealTest {
    @Test public void revealsImmediatelyWhenRealWindowIsDrawnAndNeverHidesAgain() {
        WorkspaceLaunchReveal gate = new WorkspaceLaunchReveal(100);
        assertTrue(gate.hold(WAITING, 101));
        assertFalse(gate.hold(DRAWN, 120));
        assertFalse(gate.hold(WAITING, 121));
    }

    @Test public void reusedAlreadyDrawnTaskDoesNotWait() {
        assertFalse(new WorkspaceLaunchReveal(100).hold(DRAWN, 100));
    }

    @Test public void unknownFrameworkDoesNotHideTask() {
        assertFalse(new WorkspaceLaunchReveal(100).hold(UNSUPPORTED, 100));
    }

    @Test public void watchdogNeverLeavesTaskHiddenIndefinitely() {
        WorkspaceLaunchReveal gate = new WorkspaceLaunchReveal(100);
        assertTrue(gate.hold(WAITING, 1_599));
        assertFalse(gate.hold(WAITING, 1_600));
    }
}
