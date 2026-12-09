package com.hyper.onestep;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.os.Process;
import android.os.SystemClock;
import android.view.Display;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class WorkspaceTileLaunchInstrumentedTest {
    @Test public void captureBuildsExplicitRightSideEntryWithoutChangingLauncher() {
        Bundle task = capture(Display.DEFAULT_DISPLAY, SystemClock.uptimeMillis());
        Intent launch = WorkspaceLaunch.createTileIntent(task);
        assertNotNull(launch);
        Intent launcher = WorkspaceLaunch.createIntent(WorkspaceLaunch.RIGHT);
        assertEquals(launcher.getComponent(), launch.getComponent());
        assertEquals(WorkspaceLaunch.RIGHT, WorkspaceLaunch.triggerSide(launch));
        assertTrue(WorkspaceLaunch.requiresForegroundTask(launch));
        assertFalse(WorkspaceLaunch.requiresForegroundTask(launcher));
    }

    @Test public void tileRejectsMissingForeignDisplayAndFutureCaptures() {
        assertNull(WorkspaceLaunch.createTileIntent(null));
        long now = SystemClock.uptimeMillis();
        assertNull(WorkspaceLaunch.createTileIntent(capture(Display.INVALID_DISPLAY, now)));
        assertNull(WorkspaceLaunch.createTileIntent(capture(Display.DEFAULT_DISPLAY, now + 60_000)));
    }

    private static Bundle capture(int display, long time) {
        return WorkspaceLaunch.encodeForegroundTask(new WorkspaceLaunch.ForegroundTask(
                42, Process.myUserHandle(), display,
                new ComponentName("example.test.app", "example.test.app.Screen"),
                time, false));
    }
}
