package com.hyper.onestep.feature.embedding;

import android.content.pm.ActivityInfo;

/** Fits a live task into a display-space slot using one scale for both axes. */
public final class WorkspaceTaskFrame {
    private WorkspaceTaskFrame() {}

    public record Fit(float scale, float x, float y) {}

    public record Canvas(int width, int height) {}

    public static Canvas adaptiveCanvas(int width, int height, int frameWidth, int frameHeight,
                                        int requestedOrientation) {
        if (!supportsOrientation(requestedOrientation, width > height, frameWidth > frameHeight)
                || fillsWithinPixel(width, height, frameWidth, frameHeight)) {
            return new Canvas(width, height);
        }
        return matchingCanvas(width, height, frameWidth, frameHeight);
    }

    private static boolean supportsOrientation(int orientation, boolean canvasLandscape, boolean frameLandscape) {
        return switch (orientation) {
            case ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT,
                 ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT, ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT ->
                    !frameLandscape;
            case ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE,
                 ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE ->
                    frameLandscape;
            case ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, ActivityInfo.SCREEN_ORIENTATION_USER,
                 ActivityInfo.SCREEN_ORIENTATION_SENSOR, ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR,
                 ActivityInfo.SCREEN_ORIENTATION_FULL_USER -> true;
            default -> canvasLandscape == frameLandscape;
        };
    }

    /** The top component is a viewport, not a request to reconfigure the app. */
    public static boolean preservesNativeCanvas(boolean preserveSetting, boolean pinned) {
        return preserveSetting || pinned;
    }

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
