package com.hyper.onestep.ui.window;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class PinnedWindowLayoutTest {
    @Test
    public void taskFillsTheComponentPageWithRoomForEdgeGestures() {
        assertEquals(new PinnedWindowLayout.Frame(72, 168, 1344, 456),
                PinnedWindowLayout.inComponentPage(1440, 168, 288, 108, 72, 96));
    }

    @Test
    public void overlappingStatusBarClipsOnlyTheTopOfThePage() {
        assertEquals(new PinnedWindowLayout.Frame(60, 108, 1020, 336),
                PinnedWindowLayout.inComponentPage(1080, 72, 264, 108, 60, 60));
    }

    @Test
    public void windowHasNoTargetWhenComponentAreaIsCompletelyObscured() {
        assertEquals(new PinnedWindowLayout.Frame(0, 0, 0, 0),
                PinnedWindowLayout.inComponentPage(1080, 0, 54, 108, 60, 60));
    }
}
