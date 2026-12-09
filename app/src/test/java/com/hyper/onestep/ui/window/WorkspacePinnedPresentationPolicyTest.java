package com.hyper.onestep.ui.window;

import static org.junit.Assert.*;
import org.junit.Test;

public class WorkspacePinnedPresentationPolicyTest {
    @Test public void activeSettingsOwnsFocusWhileTopPinStaysVisible() {
        assertTrue(WorkspacePinnedPresentationPolicy.keepsSettingsFocus(0, -1, true));
        assertEquals(3, WorkspacePinnedPresentationPolicy.visibleSlot(3, true, true, false, true, false));
    }

    @Test public void pendingMainSettingsDoesNotDropPinOrRestoreNativeFocusEarly() {
        assertTrue(WorkspacePinnedPresentationPolicy.keepsSettingsFocus(0, 0, false));
        assertEquals(3, WorkspacePinnedPresentationPolicy.visibleSlot(3, true, true, false, true, false));
        assertFalse(WorkspacePinnedPresentationPolicy.keepsSettingsFocus(0, -1, false));
        assertFalse(WorkspacePinnedPresentationPolicy.keepsSettingsFocus(0, 1, false));
    }

    @Test public void leavingPinnedPageClosingTaskOrLeavingWorkspaceStillHidesPin() {
        assertEquals(-1, WorkspacePinnedPresentationPolicy.visibleSlot(3, true, true, false, false, false));
        assertEquals(-1, WorkspacePinnedPresentationPolicy.visibleSlot(3, true, true, true, true, false));
        assertEquals(-1, WorkspacePinnedPresentationPolicy.visibleSlot(3, false, true, false, true, false));
        assertEquals(-1, WorkspacePinnedPresentationPolicy.visibleSlot(3, true, true, false, true, true));
        assertEquals(-1, WorkspacePinnedPresentationPolicy.visibleSlot(3, true, false, false, true, false));
        assertEquals(-1, WorkspacePinnedPresentationPolicy.visibleSlot(-1, true, false, false, true, false));
    }
}
