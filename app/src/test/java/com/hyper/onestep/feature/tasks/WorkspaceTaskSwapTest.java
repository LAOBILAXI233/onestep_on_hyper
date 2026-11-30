package com.hyper.onestep.feature.tasks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.hyper.onestep.feature.tasks.WorkspaceTaskSwap.Bounds;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class WorkspaceTaskSwapTest {
    private static final Bounds MAIN = new Bounds(0, 0, 900, 1440);
    private static final Bounds SIDE = new Bounds(900, 128, 1200, 608);
    private record Commit(String first, Bounds firstBounds, String second, Bounds secondBounds) {}
    private final List<Commit> commits = new ArrayList<>();
    private final WorkspaceTaskSwap<String> swap = new WorkspaceTaskSwap<>(2,
            (first, firstBounds, second, secondBounds) ->
                    commits.add(new Commit(first, firstBounds, second, secondBounds)));

    @Test
    public void swapsBothTaskBoundsInOneCommit() throws Exception {
        var first = swap.enroll(0, 20, 0, "first");
        var second = swap.enroll(1, 21, 0, "second");

        assertTrue(swap.commit(swap.prepare(first, SIDE, second, MAIN)));
        assertEquals(List.of(new Commit("first", SIDE, "second", MAIN)), commits);
    }

    @Test
    public void abortsBothPlacementsWhenATaskWasReplaced() throws Exception {
        var old = swap.enroll(0, 20, 0, "old");
        var second = swap.enroll(1, 21, 0, "second");
        var pending = swap.prepare(old, SIDE, second, MAIN);
        var replacement = swap.enroll(0, 20, 0, "new-token");

        assertFalse(swap.relinquish(old));
        assertFalse(swap.commit(pending));
        assertTrue(commits.isEmpty());
        assertTrue(swap.commit(swap.prepare(replacement, SIDE, second, MAIN)));
        assertEquals(List.of(new Commit("new-token", SIDE, "second", MAIN)), commits);
    }

    @Test
    public void rejectsReleasedTaskAndDuplicateToken() throws Exception {
        var first = swap.enroll(0, 20, 0, "token");
        var second = swap.enroll(1, 21, 0, "token");

        assertNull(swap.prepare(first, SIDE, second, MAIN));
        var actualSecond = swap.enroll(1, 21, 0, "different-token");
        var pending = swap.prepare(first, SIDE, actualSecond, MAIN);
        assertTrue(swap.relinquish(first));
        assertFalse(swap.commit(pending));
        assertTrue(commits.isEmpty());
    }

    @Test
    public void lateAndRepeatedCompletionsCannotCommit() throws Exception {
        var first = swap.enroll(0, 20, 0, "first");
        var second = swap.enroll(1, 21, 0, "second");
        var firstChange = swap.prepare(first, SIDE, second, MAIN);
        var reverse = swap.prepare(first, MAIN, second, SIDE);

        assertFalse(swap.commit(firstChange));
        swap.cancel(firstChange);
        assertTrue(swap.commit(reverse));
        assertFalse(swap.commit(reverse));
        assertEquals(List.of(new Commit("first", MAIN, "second", SIDE)), commits);
    }

    @Test
    public void cancellingPendingChangeDoesNotWriteBounds() throws Exception {
        var first = swap.enroll(0, 20, 0, "first");
        var second = swap.enroll(1, 21, 0, "second");
        var cancelled = swap.prepare(first, SIDE, second, MAIN);

        swap.cancel(cancelled);
        assertFalse(swap.commit(cancelled));
        assertTrue(commits.isEmpty());
    }
}
