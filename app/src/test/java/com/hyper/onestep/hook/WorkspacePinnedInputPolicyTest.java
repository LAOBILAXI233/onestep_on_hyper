package com.hyper.onestep.hook;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class WorkspacePinnedInputPolicyTest {
    @Test
    public void pinAndMainReceiveDirectTouchWhileTheOtherTaskHasFocus() {
        assertTrue(WorkspacePinnedInputPolicy.acceptsDirectTouch(false, false, true, true));
        assertFalse(WorkspacePinnedInputPolicy.acceptsDirectTouch(false, false, true, false));
    }

    @Test
    public void clearingOrHidingThePinRestoresRegularTouchRules() {
        assertFalse(WorkspacePinnedInputPolicy.acceptsDirectTouch(false, false, false, true));
        assertTrue(WorkspacePinnedInputPolicy.acceptsDirectTouch(false, true, false, false));
        assertTrue(WorkspacePinnedInputPolicy.acceptsDirectTouch(true, false, false, false));
    }
}
