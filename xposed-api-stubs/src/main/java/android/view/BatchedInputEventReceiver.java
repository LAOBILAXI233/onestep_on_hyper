package android.view;

import android.os.Looper;

/** Compile-only declarations for the Android 12 input monitor. */
public class BatchedInputEventReceiver {
    public BatchedInputEventReceiver(InputChannel channel, Looper looper, Choreographer choreographer) {}
    public void onInputEvent(InputEvent event) {}
    public final void finishInputEvent(InputEvent event, boolean handled) {}
}
