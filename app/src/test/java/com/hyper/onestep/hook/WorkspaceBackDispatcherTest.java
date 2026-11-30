package com.hyper.onestep.hook;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.junit.Test;

import java.util.List;

public class WorkspaceBackDispatcherTest {
    private final Object host = new Object();
    private final Object sideVia = new Object();
    private final Object main = new Object();
    private final Object stale = new Object();

    @Test
    public void liveSideFocusWinsRegardlessOfLayoutOrFallbackVisibility() {
        assertSame(sideVia, WorkspaceBackDispatcher.selectTask(sideVia, false,
                List.of(main, sideVia), List.of(main), main));
    }

    @Test
    public void hostFocusUsesMostRecentVisibleTask() {
        assertSame(sideVia, WorkspaceBackDispatcher.selectTask(host, true,
                List.of(main, sideVia), List.of(main, sideVia), sideVia));
    }

    @Test
    public void hostJustTookFocusAndOnlyOneAppIsVisible() {
        assertSame(sideVia, WorkspaceBackDispatcher.selectTask(host, true,
                List.of(sideVia), List.of(sideVia), null));
    }

    @Test
    public void staleOrHiddenHistoryCannotBreakATie() {
        assertNull(WorkspaceBackDispatcher.selectTask(host, true,
                List.of(main, sideVia, stale), List.of(main, sideVia), stale));
    }

    @Test
    public void outsideFocusNeverFallsBackToWorkspace() {
        assertNull(WorkspaceBackDispatcher.selectTask(stale, false,
                List.of(sideVia), List.of(sideVia), sideVia));
    }

    @Test
    public void emptyWorkspaceHasNoBackTarget() {
        assertNull(WorkspaceBackDispatcher.selectTask(host, true, List.of(), List.of(), stale));
    }
}
