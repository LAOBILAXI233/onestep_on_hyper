package com.hyper.onestep.hook;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.RemoteException;
import android.os.ResultReceiver;
import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

import com.hyper.onestep.feature.logging.WorkspaceDiagnostics;
import com.hyper.onestep.feature.tasks.WorkspaceWindowProtocol;
import com.leaf.hyperdragshare.codex.DragShareSettings;
import com.leaf.hyperdragshare.codex.HyperDragCapture;
import com.leaf.hyperdragshare.codex.ISystemHyperDrag;
import com.leaf.hyperdragshare.codex.LongPressGestureDetector;
import com.hyper.onestep.data.settings.WorkspaceActivation;

import java.util.function.BooleanSupplier;

/** Recognizes HyperDrag on the existing default display monitor. */
final class WorkspaceHyperDragInput implements ServiceConnection, AutoCloseable {
    interface Claim {
        void take(boolean blockBackground, BooleanSupplier stillCapturing, Runnable onClaimed);
    }

    static final String TAG = "VanStepHyperDrag";
    private static final long CAPTURE_TIMEOUT_MS = 1_500;
    private final Context context;
    private final Handler main;
    private final WorkspaceSystemTaskEngine engine;
    private final Object taskService;
    private final Claim claim;
    private final Runnable reconnect = this::start;
    private final LongPressGestureDetector gesture;
    private ISystemHyperDrag client;
    private DragShareSettings settings;
    private boolean bound;
    private boolean prioritizeNativeScroll;
    private boolean closed;
    private long panelDown = -1L;
    private long sent = -1L;
    private int dragPointerId = -1;
    private int secondPointerId = -1;
    private float secondX;
    private float secondY;
    private final Runnable captureTimeout = () -> failCapture(sent, "timed out");

    WorkspaceHyperDragInput(Context context, Handler main, WorkspaceSystemTaskEngine engine,
                            Object taskService, Claim claim) {
        this.context = context;
        this.main = main;
        this.engine = engine;
        this.taskService = taskService;
        this.claim = claim;
        gesture = new LongPressGestureDetector(ViewConfiguration.getLongPressTimeout(),
                ViewConfiguration.get(context).getScaledTouchSlop(), new LongPressGestureDetector.Callback() {
            @Override public boolean isLongPressAllowed() { return allowsLongPress(); }

            @Override public long longPressTimeoutMillis(float x, float y) {
                return settings.resolveAccessibilityLongPressTimeoutMillis(ViewConfiguration.getLongPressTimeout());
            }

            @Override public float gestureTouchSlopPx(float x, float y) {
                return gestureSlop();
            }

            @Override public boolean prefersNativeVerticalScroll() { return prioritizeNativeScroll; }

            @Override public void onCaptureYieldedToScroll(long id) {
                WorkspaceDiagnostics.info("hyperdrag_touch", "gesture=" + id + " stage=yield_to_scroll");
            }

            @Override public void onLongPress(long id, float x, float y) { capture(id, x, y); }

            @Override public void onDrag(int action, float x, float y, long time) {
                sendPointer(sent, action, x, y, time, false);
                if (action == MotionEvent.ACTION_UP) sent = -1L;
            }

            @Override public void onGestureCancelled(long id) {
                if (sent == id && gesture.isCapturing(id)) {
                    Log.d(TAG, "Capture #" + id + " cancelled by pointer stream");
                }
                cancelCapture(id);
            }
        });
    }

    boolean isConnected() { return client != null; }

    void start() {
        if (closed || bound) return;
        Intent intent = new Intent().setClassName(WorkspaceWindowProtocol.APP,
                "com.leaf.hyperdragshare.codex.SystemHyperDragService");
        int flags = Context.BIND_AUTO_CREATE | Context.BIND_NOT_FOREGROUND;
        if (Build.VERSION.SDK_INT >= 34) flags |= Context.BIND_ALLOW_ACTIVITY_STARTS;
        try {
            bound = context.bindService(intent, this, flags);
        } catch (RuntimeException failure) {
            Log.w(TAG, "Cannot bind the HyperDrag UI", failure);
        }
        if (!bound) main.postDelayed(reconnect, 5_000L);
    }

    @Override public void onServiceConnected(ComponentName name, IBinder binder) {
        if (closed) return;
        ISystemHyperDrag connected = ISystemHyperDrag.Stub.asInterface(binder);
        client = connected;
        try {
            connected.configure(new ResultReceiver(main) {
                @Override protected void onReceiveResult(int code, Bundle bundle) {
                    if (client != connected || closed || bundle == null) return;
                    boolean first = settings == null;
                    DragShareSettings updated = DragShareSettings.fromBundle(bundle);
                    boolean triggerChanged = !first && settings.twoFingerLongPress != updated.twoFingerLongPress;
                    settings = updated;
                    if (triggerChanged || !allowsLongPress()) cancel();
                    if (first) Log.i(TAG, "HyperDrag system input connected");
                }
            });
        } catch (RemoteException failure) {
            onBindingDied(name);
        }
    }

    @Override public void onServiceDisconnected(ComponentName name) {
        client = null;
        settings = null;
        cancel();
    }

    @Override public void onBindingDied(ComponentName name) {
        onServiceDisconnected(name);
        unbind();
        if (!closed) main.postDelayed(reconnect, 1_000L);
    }

    @Override public void onNullBinding(ComponentName name) { onBindingDied(name); }

    void onMotion(MotionEvent event) {
        if (closed || client == null) return;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            cancel();
            prioritizeNativeScroll = engine.isWorkspaceActiveForHyperDrag();
            dragPointerId = event.getPointerId(0);
        }
        if (dragPointerId == -1) return;
        int pointer = event.findPointerIndex(dragPointerId);
        if (pointer < 0) {
            cancel();
            return;
        }
        if (action == MotionEvent.ACTION_POINTER_DOWN) {
            if (panelDown != -1L) return;
            if (event.getPointerCount() != 2) {
                gesture.cancelBeforeDrag();
                return;
            }
            int second = event.getActionIndex();
            float x = event.getRawX(second);
            float y = event.getRawY(second);
            // A second finger can land on a notification, keyboard or OEM window while the first
            // is still down in an app. Leave that stream with its original targets.
            if (gesture.onSecondPointerDown(event.getRawX(pointer), event.getRawY(pointer), x, y,
                    () -> engine.systemTouchOwnerAt(x, y) == null)) {
                secondPointerId = event.getPointerId(second);
                secondX = x;
                secondY = y;
            }
            return;
        }
        if (action == MotionEvent.ACTION_POINTER_UP) {
            if (event.getActionIndex() != pointer) {
                if (event.getPointerId(event.getActionIndex()) == secondPointerId) {
                    gesture.cancelBeforeDrag();
                    secondPointerId = -1;
                }
                return;
            }
            action = (event.getFlags() & MotionEvent.FLAG_CANCELED) != 0
                    ? MotionEvent.ACTION_CANCEL : MotionEvent.ACTION_UP;
        }
        if (action == MotionEvent.ACTION_UP && (event.getFlags() & MotionEvent.FLAG_CANCELED) != 0) {
            action = MotionEvent.ACTION_CANCEL;
        }
        float x = event.getRawX(pointer);
        float y = event.getRawY(pointer);
        long time = event.getEventTime();
        if (action == MotionEvent.ACTION_DOWN) {
            if (engine.isTextPanelFocused()) {
                panelDown = event.getDownTime();
                sendPointer(panelDown, action, x, y, time, true);
            } else {
                gesture.onDown(x, y, settings != null && settings.twoFingerLongPress);
            }
            return;
        }
        boolean finished = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL;
        if (panelDown != -1L) {
            sendPointer(panelDown, action, x, y, time, true);
            if (finished) panelDown = -1L;
        } else {
            if (action == MotionEvent.ACTION_MOVE && secondPointerId != -1) {
                int second = event.findPointerIndex(secondPointerId);
                if (second >= 0) gesture.onSecondPointerMove(event.getRawX(second), event.getRawY(second));
                else gesture.cancelBeforeDrag();
            }
            gesture.onPointerEvent(action, x, y, time);
        }
        if (finished) {
            dragPointerId = -1;
            secondPointerId = -1;
        }
    }

    boolean isDragPointerLift(MotionEvent event) {
        return event.getActionMasked() == MotionEvent.ACTION_POINTER_UP
                && event.getPointerId(event.getActionIndex()) == dragPointerId;
    }

    private float gestureSlop() {
        float slop = ViewConfiguration.get(context).getScaledTouchSlop();
        return Math.max(slop * 2f, context.getResources().getDisplayMetrics().density * 16f)
                * settings.accessibilityTouchSlopMultiplier();
    }

    private boolean allowsLongPress() {
        return client != null && settings != null && settings.masterEnabled
                && WorkspaceActivation.isEnabled(context)
                && (settings.textSharingEnabled || settings.imageSharingEnabled)
                && (settings.residentEnabled || engine.isWorkspaceActiveForHyperDrag())
                && settings.isAccessibilityRecognitionEnabledForOrientation(
                        context.getResources().getConfiguration().orientation);
    }

    private void capture(long id, float x, float y) {
        if (!allowsLongPress()) {
            cancel();
            return;
        }
        sent = id;
        try {
            WorkspaceContentCapture.Target target = engine.contentAt(x, y);
            if (target == null || target.isTextPanel() || (!settings.residentEnabled && !target.inWorkspace())) {
                failCapture(id, "no eligible source at the long-press point");
                return;
            }
            if (!sameSourceUnderSecondPointer(target)) {
                failCapture(id, "two fingers must touch the same source window");
                return;
            }
            if (settings.isAccessibilityPackageBlacklisted(target.component().getPackageName())
                    || (target.logical().width() > target.logical().height()
                        && !settings.isAccessibilityRecognitionEnabledForOrientation(Configuration.ORIENTATION_LANDSCAPE))) {
                failCapture(id, "source disabled by settings");
                return;
            }
            boolean accepted = WorkspaceContentCapture.requestStructure(taskService, context, target,
                    main, structure -> {
                        if (!current(id, target, x, y)) {
                            failCapture(id, "source changed before Assist reply");
                            return;
                        }
                        if (structure == null) {
                            failCapture(id, "Assist returned no structure");
                            return;
                        }
                        try {
                            client.find(id, target.sample(structure, x, y), new ResultReceiver(main) {
                                @Override protected void onReceiveResult(int kind, Bundle result) {
                                    onFound(id, target, x, y, kind);
                                }
                            });
                        } catch (RemoteException failure) {
                            failCapture(id, "cannot forward Assist structure");
                        }
                    });
            if (!accepted) {
                failCapture(id, "Assist request rejected");
                return;
            }
            main.postDelayed(captureTimeout, CAPTURE_TIMEOUT_MS);
            Log.d(TAG, "Capture #" + id + " requested Assist structure for task #" + target.taskId());
        } catch (ReflectiveOperationException | RuntimeException failure) {
            Log.w(TAG, "Cannot request the Assist structure", failure);
            failCapture(id, "Assist request failed");
        }
    }

    private void onFound(long id, WorkspaceContentCapture.Target target, float x, float y, int kind) {
        if (!current(id, target, x, y)) {
            failCapture(id, "source changed while finding content");
            return;
        }
        if (kind == HyperDragCapture.TEXT) {
            show(id, target, x, y, false);
        } else if (kind == HyperDragCapture.IMAGE) {
            try {
                if (WorkspaceContentCapture.requestImage(taskService, target,
                        buffer -> client.prepareImage(id, buffer, new ResultReceiver(main) {
                            @Override protected void onReceiveResult(int status, Bundle result) {
                                if (status == HyperDragCapture.IMAGE) show(id, target, x, y, true);
                                else failCapture(id, "snapshot crop unavailable");
                            }
                        }))) return;
            } catch (ReflectiveOperationException | RemoteException | RuntimeException failure) {
                Log.w(TAG, "Cannot request task image", failure);
            }
            failCapture(id, "task snapshot unavailable");
        } else {
            failCapture(id, "no recognized text or image");
        }
    }

    private boolean current(long id, WorkspaceContentCapture.Target target, float x, float y) {
        if (sent != id || !allowsLongPress() || !gesture.isCapturing(id)) return false;
        try {
            return target.equals(engine.contentAt(x, y)) && sameSourceUnderSecondPointer(target);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            Log.w(TAG, "Cannot revalidate the HyperDrag source", failure);
            return false;
        }
    }

    private boolean sameSourceUnderSecondPointer(WorkspaceContentCapture.Target target)
            throws ReflectiveOperationException {
        return !settings.twoFingerLongPress || (secondPointerId != -1 && target.equals(engine.contentAt(secondX, secondY)));
    }

    private void show(long id, WorkspaceContentCapture.Target target, float x, float y, boolean image) {
        if (!current(id, target, x, y)) {
            failCapture(id, "source changed before preview");
            return;
        }
        if (!settings.isSharingEnabled(image)) {
            failCapture(id, "content type disabled before preview");
            return;
        }
        try {
            claim.take(settings.blockBackgroundScroll, () -> current(id, target, x, y),
                    () -> startPreview(id));
        } catch (RuntimeException failure) {
            Log.w(TAG, "Cannot claim the HyperDrag pointer", failure);
            failCapture(id, "touch handoff failed");
        }
    }

    private void startPreview(long id) {
        main.removeCallbacks(captureTimeout);
        if (!gesture.beginDragging(id)) return;
        if (prioritizeNativeScroll) {
            WorkspaceDiagnostics.info("hyperdrag_touch", "gesture=" + id + " stage=claimed_for_drag");
        }
        try {
            client.show(id, gesture.latestX(), gesture.latestY());
        } catch (RemoteException | RuntimeException failure) {
            Log.w(TAG, "Cannot start the HyperDrag preview", failure);
            cancel();
        }
    }

    private void sendPointer(long id, int action, float x, float y, long time, boolean panel) {
        if (client == null || id == -1L) return;
        try {
            client.pointer(id, action, x, y, time, panel);
        } catch (RemoteException ignored) {
            // ServiceConnection will clear the disconnected client.
        }
    }

    private void failCapture(long id, String reason) {
        if (id < 0 || sent != id) return;
        Log.d(TAG, "Capture #" + id + " failed: " + reason);
        gesture.captureFailed(id);
        cancelCapture(id);
    }

    private void cancelCapture(long id) {
        if (id < 0 || sent != id) return;
        main.removeCallbacks(captureTimeout);
        sendPointer(id, MotionEvent.ACTION_CANCEL, gesture.latestX(), gesture.latestY(),
                SystemClock.uptimeMillis(), false);
        sent = -1L;
    }

    void cancel() {
        sendPointer(panelDown, MotionEvent.ACTION_CANCEL, 0, 0, SystemClock.uptimeMillis(), true);
        panelDown = -1L;
        dragPointerId = -1;
        secondPointerId = -1;
        gesture.cancel();
    }

    private void unbind() {
        if (!bound) return;
        bound = false;
        context.unbindService(this);
    }

    @Override public void close() {
        closed = true;
        main.removeCallbacks(reconnect);
        cancel();
        client = null;
        settings = null;
        unbind();
    }
}
