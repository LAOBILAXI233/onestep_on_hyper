package com.hyper.onestep.ui.window;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;

public class SideWindowViewportTest {
    @Test
    public void scrollingKeepsLogicalTaskOrderAndLeavesDisabledSlotsOut() {
        List<Integer> order = new ArrayList<>(List.of(5, 1, 8, 2, 9, 7, 6));
        assertEquals(List.of(5, 1, 8), SideWindowViewport.visibleSlots(order, 0, 6, 3));
        assertEquals(List.of(1, 8, 2), SideWindowViewport.visibleSlots(order, 1, 6, 3));
        assertEquals(List.of(2, 9, 7), SideWindowViewport.visibleSlots(order, 40, 6, 3));
        assertEquals(List.of(5, 1, 8, 2, 9, 7, 6), order);
    }

    @Test
    public void revealingATaskMovesOnlyEnoughToBringItIntoView() {
        assertEquals(2, SideWindowViewport.reveal(2, 4, 9, 3));
        assertEquals(4, SideWindowViewport.reveal(2, 6, 9, 3));
        assertEquals(1, SideWindowViewport.reveal(4, 1, 9, 3));
        assertEquals(0, SideWindowViewport.clamp(4, 2, 3));
    }

    @Test
    public void onlyRailDirectionalSwipesMoveTheViewport() {
        assertEquals(1, SideWindowViewport.swipeStep(-60, 10, 24));
        assertEquals(-1, SideWindowViewport.swipeStep(60, -10, 24));
        assertEquals(0, SideWindowViewport.swipeStep(20, 0, 24));
        assertEquals(0, SideWindowViewport.swipeStep(-60, -55, 24));
    }
}
