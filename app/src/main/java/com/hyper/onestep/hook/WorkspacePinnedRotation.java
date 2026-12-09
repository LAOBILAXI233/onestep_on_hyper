package com.hyper.onestep.hook;

import com.hyper.onestep.feature.embedding.WorkspaceTaskFrame;

/** Inverse of WindowManager's token quarter-turn, applied by the pinned task parent only. */
record WorkspacePinnedRotation(float xx, float xy, float yx, float yy, float tx, float ty,
                               WorkspaceTaskFrame.Fit fit, int width, int height) {
    static WorkspacePinnedRotation fit(int nativeTurn, int left, int top, int right, int bottom,
                                       int frameLeft, int frameTop, int frameWidth, int frameHeight) {
        int width = bottom - top, height = right - left;
        var fit = WorkspaceTaskFrame.fit(width, height, frameLeft, frameTop, frameWidth, frameHeight);
        float scale = fit.scale();
        // Native 90 produces (y, -x); native 270 produces (-y, x), before translation.
        return switch (nativeTurn) {
            case 1 -> new WorkspacePinnedRotation(0, -scale, scale, 0, fit.x() + bottom * scale,
                    fit.y() - left * scale, fit, width, height);
            case 3 -> new WorkspacePinnedRotation(0, scale, -scale, 0, fit.x() - top * scale,
                    fit.y() + right * scale, fit, width, height);
            default -> throw new IllegalArgumentException("Expected native quarter-turn");
        };
    }

    float x(float x, float y) { return xx * x + xy * y + tx; }
    float y(float x, float y) { return yx * x + yy * y + ty; }

    boolean contains(float x, float y) {
        return x >= fit.x() && x < fit.x() + width * fit.scale()
                && y >= fit.y() && y < fit.y() + height * fit.scale();
    }
}
