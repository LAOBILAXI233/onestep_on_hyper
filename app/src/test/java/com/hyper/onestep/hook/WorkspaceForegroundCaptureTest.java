package com.hyper.onestep.hook;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class WorkspaceForegroundCaptureTest {
    @Test public void matchingCurrentCaptureCanOnlyBeClaimedOnce() {
        WorkspaceForegroundCapture<String> capture = new WorkspaceForegroundCapture<>();
        capture.remember(17, "top", 1_000L, "original");
        assertEquals("original", capture.claim(17, "top", 1_000L, 1_040L));
        assertNull(capture.claim(17, "top", 1_000L, 1_041L));
    }

    @Test public void rejectsWrongTaskActivityOrCaptureTime() {
        WorkspaceForegroundCapture<String> capture = new WorkspaceForegroundCapture<>();
        capture.remember(17, "top", 1_000L, "original");
        assertNull(capture.claim(18, "top", 1_000L, 1_030L));
        assertNull(capture.claim(17, "different", 1_000L, 1_030L));
        assertNull(capture.claim(17, "top", 999L, 1_030L));
        assertEquals("original", capture.claim(17, "top", 1_000L, 1_040L));
    }

    @Test public void rejectsExpiredFutureAndSupersededCaptures() {
        WorkspaceForegroundCapture<String> capture = new WorkspaceForegroundCapture<>();
        capture.remember(17, "top", 1_000L, "original");
        assertNull(capture.claim(17, "top", 1_000L, 999L));
        assertNull(capture.claim(17, "top", 1_000L, 11_001L));
        capture.remember(18, "new", 12_000L, "latest");
        assertNull(capture.claim(17, "top", 1_000L, 12_001L));
        assertEquals("latest", capture.claim(18, "new", 12_000L, 12_001L));
    }
}
