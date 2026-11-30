package com.hyper.onestep.feature.embedding;

import android.graphics.Bitmap;
import android.os.Handler;

import com.hyper.onestep.model.LauncherApp;

import java.util.function.Consumer;

/** Task operations needed by the shelf gesture, independent of the animation itself. */
public interface ShelfTaskHost {
    /** Delivers an owned bitmap or null on the supplied handler's thread. */
    void captureShelfPreview(Handler handler, Consumer<Bitmap> completion);
    void setShelfAnimationHidden(boolean hidden);
    boolean isShelvingTask(int taskId);
    void shelveApp(LauncherApp app, Consumer<Integer> completion);
    void restoreShelvedTask(LauncherApp app, int taskId, Consumer<Boolean> completion);
}
