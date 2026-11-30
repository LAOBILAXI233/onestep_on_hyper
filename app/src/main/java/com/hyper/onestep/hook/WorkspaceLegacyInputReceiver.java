package com.hyper.onestep.hook;

import android.os.Looper;
import android.view.BatchedInputEventReceiver;
import android.view.Choreographer;
import android.view.InputChannel;
import android.view.InputEvent;
import android.view.MotionEvent;

import java.util.function.Predicate;

/** Receives the gesture monitor's batched events on Android 12. */
public final class WorkspaceLegacyInputReceiver extends BatchedInputEventReceiver {
    private final Predicate<MotionEvent> listener;

    WorkspaceLegacyInputReceiver(Object channel, Looper looper, Predicate<MotionEvent> listener) {
        super((InputChannel) channel, looper, Choreographer.getInstance());
        this.listener = listener;
    }

    @Override public void onInputEvent(InputEvent event) {
        boolean handled = false;
        try {
            handled = event instanceof MotionEvent motion && listener.test(motion);
        } finally {
            finishInputEvent(event, handled);
        }
    }
}
