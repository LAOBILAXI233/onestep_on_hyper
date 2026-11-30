package com.hyper.onestep.feature.embedding;

/** Fits a live task into a display-space slot using one scale for both axes. */
public final class WorkspaceTaskFrame {
    private WorkspaceTaskFrame() {}

    public record Fit(float scale, float x, float y) {}

    public record Canvas(int width, int height) {}

    /** Keeps the largest logical task area of the requested aspect inside the display. */
    public static Canvas matchingCanvas(int displayWidth, int displayHeight,
                                        int frameWidth, int frameHeight) {
        int width = Math.max(1, Math.min(displayWidth,
                (int) Math.round(displayHeight * (double) frameWidth / frameHeight)));
        int height = Math.max(1, Math.min(displayHeight,
                (int) Math.round(displayWidth * (double) frameHeight / frameWidth)));
        return new Canvas(width, height);
    }

    public static boolean fillsWithinPixel(int canvasWidth, int canvasHeight,
                                           int frameWidth, int frameHeight) {
        Fit fit = fit(canvasWidth, canvasHeight, 0, 0, frameWidth, frameHeight);
        return frameWidth - canvasWidth * fit.scale() <= 1f
                && frameHeight - canvasHeight * fit.scale() <= 1f;
    }

    public static Fit fit(int canvasWidth, int canvasHeight, float left, float top,
                          int frameWidth, int frameHeight) {
        float scale = Math.min((float) frameWidth / canvasWidth, (float) frameHeight / canvasHeight);
        float x = left + Math.max(0f, (frameWidth - canvasWidth * scale) / 2f);
        float y = top + Math.max(0f, (frameHeight - canvasHeight * scale) / 2f);
        return new Fit(scale, x, y);
    }
}
