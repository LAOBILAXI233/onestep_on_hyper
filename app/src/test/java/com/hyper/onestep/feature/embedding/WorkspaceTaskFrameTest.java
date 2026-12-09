package com.hyper.onestep.feature.embedding;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.pm.ActivityInfo;

import org.junit.Test;

public class WorkspaceTaskFrameTest {
    private static final float EPSILON = 0.001f;

    @Test
    public void reportedFullWidthSlotsFitAnAdaptiveCanvasWithoutStretching() {
        var main = WorkspaceTaskFrame.adaptiveCanvas(1440, 3200, 1076, 2223,
                ActivityInfo.SCREEN_ORIENTATION_LOCKED);
        var side = WorkspaceTaskFrame.adaptiveCanvas(1440, 3200, 356, 735,
                ActivityInfo.SCREEN_ORIENTATION_LOCKED);
        assertEquals(new WorkspaceTaskFrame.Canvas(1440, 2975), main);
        assertTrue(WorkspaceTaskFrame.fillsWithinPixel(main.width(), main.height(), 1076, 2223));
        assertTrue(WorkspaceTaskFrame.fillsWithinPixel(side.width(), side.height(), 356, 735));
        assertTrue(WorkspaceTaskFrame.fillsWithinPixel(main.width(), main.height(), 356, 735));
    }

    @Test
    public void adaptiveCanvasFitsNarrowAndWideSlotsOnDifferentDisplays() {
        var narrow = WorkspaceTaskFrame.matchingCanvas(1080, 2400, 420, 1200);
        var wide = WorkspaceTaskFrame.matchingCanvas(2560, 1600, 1260, 1000);
        assertEquals(new WorkspaceTaskFrame.Canvas(840, 2400), narrow);
        assertEquals(new WorkspaceTaskFrame.Canvas(2016, 1600), wide);
        assertTrue(WorkspaceTaskFrame.fillsWithinPixel(narrow.width(), narrow.height(), 420, 1200));
        assertTrue(WorkspaceTaskFrame.fillsWithinPixel(wide.width(), wide.height(), 1260, 1000));
    }

    @Test
    public void pinnedPageFitsTheActualPortraitCanvasEvenWhenTheAppSupportsRotation() {
        assertTrue(WorkspaceTaskFrame.preservesNativeCanvas(false, true));
        // Previously an UNSPECIFIED app in this portrait geometry received 1440x287.
        assertEquals(new WorkspaceTaskFrame.Canvas(1440, 287),
                WorkspaceTaskFrame.adaptiveCanvas(1440, 3200, 1256, 250,
                        ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED));
        assertFit(1440, 3200, 92, 237, 1256, 250, 250f / 3200, 663.75f, 237);
    }

    @Test
    public void rotatingToPhysicalLandscapeFitsTheRealWiderCanvasWithoutStretchingOrCropping() {
        assertTrue(WorkspaceTaskFrame.preservesNativeCanvas(false, true));
        var landscape = WorkspaceTaskFrame.fit(3200, 1440, 92, 237, 1256, 250);
        var portrait = WorkspaceTaskFrame.fit(1440, 3200, 92, 237, 1256, 250);
        assertTrue(landscape.scale() > portrait.scale());
        assertFit(3200, 1440, 92, 237, 1256, 250, 250f / 1440, 442.2222f, 237);
        assertTrue(landscape.x() + 3200 * landscape.scale() < 92 + 1256);
    }

    @Test
    public void returningFromPinRestoresOrdinaryPanePolicyUnlessPreserveIsEnabled() {
        assertFalse(WorkspaceTaskFrame.preservesNativeCanvas(false, false));
        assertTrue(WorkspaceTaskFrame.preservesNativeCanvas(true, false));
    }

    @Test
    public void sameSizeStartsAtTheSlotOrigin() {
        assertEquals(new WorkspaceTaskFrame.Fit(1f, 18f, 92f),
                WorkspaceTaskFrame.fit(1000, 1600, 18, 92, 1000, 1600));
    }

    @Test
    public void smsInReportedLeftSlotKeepsTheSlotTop() {
        assertFit(750, 750, 0, 886, 356, 766, 356f / 750, 0, 1091);
    }

    @Test
    public void smsInReportedRightSlotKeepsBothOffsets() {
        assertFit(750, 750, 1084, 886, 356, 766, 356f / 750, 1084, 1091);
    }

    @Test
    public void mainToSideToMainUsesTheSameCanvas() {
        var main = WorkspaceTaskFrame.fit(1440, 3200, 0, 886, 1076, 2314);
        var side = WorkspaceTaskFrame.fit(1440, 3200, 1084, 886, 356, 766);
        var returned = WorkspaceTaskFrame.fit(1440, 3200, 0, 886, 1076, 2314);
        assertEquals(main, returned);
        assertTrue(main.scale() > side.scale());
        assertEquals(886, side.y(), EPSILON);
        assertTrue(side.x() > 1084);
    }

    @Test
    public void halfFrameUsesAnAbsoluteOriginDuringAnimation() {
        assertFit(600, 800, 310.5f, 523.5f, 400, 600, 2f / 3f, 310.5f, 556.8333f);
    }

    @Test
    public void wideCanvasFitsWithoutCropping() {
        assertFit(800, 400, 101, 503, 300, 700, 0.375f, 101, 778);
    }

    @Test
    public void narrowCanvasCentersHorizontally() {
        assertFit(400, 800, 31, 62, 600, 300, 0.375f, 256, 62);
    }

    @Test
    public void onePixelFrameStillFitsTheWholeCanvas() {
        assertFit(1000, 1, 51, 12, 1, 1, 0.001f, 51, 12.4995f);
    }

    @Test
    public void oddFramesContainTheTransformedCanvas() {
        for (int width : new int[]{1, 301, 552, 999}) {
            for (int height : new int[]{1, 799, 1041, 1601}) {
                var fit = WorkspaceTaskFrame.fit(1000, 1600, 18, 29, width, height);
                assertTrue(fit.x() >= 18);
                assertTrue(fit.y() >= 29);
                assertTrue(fit.x() + 1000 * fit.scale() <= 18 + width + EPSILON);
                assertTrue(fit.y() + 1600 * fit.scale() <= 29 + height + EPSILON);
            }
        }
    }

    private static void assertFit(int canvasWidth, int canvasHeight, float left, float top,
                                  int width, int height, float scale, float x, float y) {
        var fit = WorkspaceTaskFrame.fit(canvasWidth, canvasHeight, left, top, width, height);
        assertEquals(scale, fit.scale(), EPSILON);
        assertEquals(x, fit.x(), EPSILON);
        assertEquals(y, fit.y(), EPSILON);
    }
}
