package com.hyper.onestep.feature.embedding;

import android.os.Build;
import android.view.SurfaceControl;

import androidx.annotation.RequiresApi;

/** A slot surface controlled by VanStep's switch animator. The caller commits each frame. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
public interface WindowAnimationSurface {
    boolean ensureWindowAnimationLeash();
    void prepareWindowSurfaceAnimation(SurfaceControl.Transaction transaction, int layer);
    void applyWindowSurfaceAnimation(SurfaceControl.Transaction transaction,
                                     float translationX, float translationY,
                                     float scaleX, float scaleY);
    void resetWindowSurfaceAnimation(SurfaceControl.Transaction transaction);
}
