package com.leaf.hyperdragshare.codex;

import android.app.Service;
import android.content.ComponentName;
import android.content.Intent;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.hardware.HardwareBuffer;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Process;
import android.os.ResultReceiver;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;
import android.view.MotionEvent;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Keeps the existing HyperDrag windows and sharing actions in Van's UI process. */
public final class SystemHyperDragService extends Service {
    private static final String TAG = "VanStepHyperDrag";
    private static final long NO_GESTURE = -1L;
    private static SystemHyperDragService instance;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ContentObserver observer = new ContentObserver(main) {
        @Override public void onChange(boolean selfChange) { publishSettings(); }
    };
    private DragShareController controller;
    private ResultReceiver settingsReceiver;
    private AssistContentHit.Candidate candidate;
    private CapturedContent prepared;
    private long pending = NO_GESTURE;
    private float sourceX;
    private float sourceY;
    private Boolean workspaceSource;
    private long active = NO_GESTURE;
    private long panelDown = NO_GESTURE;
    private boolean closed;

    private final ISystemHyperDrag.Stub bridge = new ISystemHyperDrag.Stub() {
        @Override public void configure(ResultReceiver settings) {
            enforceSystem();
            main.post(() -> {
                settingsReceiver = settings;
                publishSettings();
            });
        }

        @Override public void find(long gesture, Bundle sample, ResultReceiver result) {
            enforceSystem();
            main.post(() -> findContent(gesture, sample, result));
        }

        @Override public void prepareImage(long gesture, HardwareBuffer buffer, ResultReceiver result) {
            enforceSystem();
            main.post(() -> decodeImage(gesture, buffer, result));
        }

        @Override public void show(long gesture, float x, float y) {
            enforceSystem();
            main.post(() -> showPrepared(gesture, x, y));
        }

        @Override public void pointer(long gesture, int action, float x, float y, long time, boolean panel) {
            enforceSystem();
            main.post(() -> onPointer(gesture, action, x, y, time, panel));
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        controller = new DragShareController(this, OverlayWindowPolicy.system());
        getContentResolver().registerContentObserver(DragShareSettings.settingsUri(), false, observer);
    }

    @Override public IBinder onBind(Intent intent) { return bridge; }

    @Override public boolean onUnbind(Intent intent) {
        settingsReceiver = null;
        resetInput();
        return false;
    }

    @Override public void onDestroy() {
        closed = true;
        if (instance == this) instance = null;
        getContentResolver().unregisterContentObserver(observer);
        resetInput();
        controller.destroy();
        worker.shutdown();
        super.onDestroy();
    }

    private static void enforceSystem() {
        if (Binder.getCallingUid() != Process.SYSTEM_UID) throw new SecurityException("System input only");
    }

    private void publishSettings() {
        if (!closed && settingsReceiver != null) {
            settingsReceiver.send(0, DragShareSettings.readLocal(this).toBundle());
        }
    }

    private void findContent(long gesture, Bundle sample, ResultReceiver result) {
        clearPrepared();
        DragShareSettings settings = DragShareSettings.readLocal(this);
        ComponentName source = sample.getParcelable(HyperDragCapture.COMPONENT, ComponentName.class);
        boolean inWorkspace = sample.getBoolean(HyperDragCapture.WORKSPACE_SOURCE);
        if (closed || source == null || controller.isActive() || DragShareSuppression.isActive()
                || (!settings.residentEnabled && !inWorkspace)
                || !settings.masterEnabled || AccessibilityBlacklist.isBlocked(this, settings, source.getPackageName())) {
            Log.d(TAG, "Capture #" + gesture + " rejected by HyperDrag UI state or settings");
            result.send(HyperDragCapture.NONE, null);
            return;
        }
        pending = gesture;
        sourceX = sample.getFloat(HyperDragCapture.X);
        sourceY = sample.getFloat(HyperDragCapture.Y);
        workspaceSource = sample.containsKey(HyperDragCapture.WORKSPACE_SOURCE)
                ? sample.getBoolean(HyperDragCapture.WORKSPACE_SOURCE) : null;
        worker.execute(() -> {
            AssistContentHit.Candidate hit = null;
            try {
                hit = AssistContentHit.find(sample, settings);
            } catch (RuntimeException | LinkageError failure) {
                Log.w(TAG, "Cannot read the Assist view tree", failure);
            }
            AssistContentHit.Candidate found = hit;
            main.post(() -> {
                if (pending != gesture || found == null) {
                    result.send(HyperDragCapture.NONE, null);
                    return;
                }
                candidate = found;
                if (found.text() != null) {
                    prepared = CapturedContent.text(found.text(), found.packageName(), found.screen());
                    result.send(HyperDragCapture.TEXT, null);
                } else {
                    result.send(HyperDragCapture.IMAGE, null);
                }
            });
        });
    }

    private void decodeImage(long gesture, HardwareBuffer buffer, ResultReceiver result) {
        AssistContentHit.Candidate hit = candidate;
        if (closed || buffer == null || pending != gesture || hit == null || hit.imageCrop() == null) {
            if (buffer != null) buffer.close();
            result.send(HyperDragCapture.NONE, null);
            return;
        }
        worker.execute(() -> {
            Bitmap image = null;
            try (buffer) {
                image = cropImage(buffer, hit.imageCrop(), hit.rotation());
            } catch (RuntimeException failure) {
                Log.w(TAG, "Cannot crop the task snapshot", failure);
            }
            Bitmap cropped = image;
            main.post(() -> {
                if (cropped == null || pending != gesture) {
                    if (cropped != null) cropped.recycle();
                    result.send(HyperDragCapture.NONE, null);
                    return;
                }
                prepared = CapturedContent.image(cropped, hit.packageName(), hit.screen(), true);
                result.send(HyperDragCapture.IMAGE, null);
            });
        });
    }

    private static Bitmap cropImage(HardwareBuffer buffer, RectF crop, int rotation) {
        Bitmap hardware = Bitmap.wrapHardwareBuffer(buffer, null);
        if (hardware == null) return null;
        try {
            int width = hardware.getWidth();
            int height = hardware.getHeight();
            int left = Math.max(0, (int) Math.floor(crop.left * width));
            int top = Math.max(0, (int) Math.floor(crop.top * height));
            int right = Math.min(width, (int) Math.ceil(crop.right * width));
            int bottom = Math.min(height, (int) Math.ceil(crop.bottom * height));
            if (right <= left || bottom <= top) return null;
            Matrix orientation = new Matrix();
            orientation.setRotate(-rotation);
            Bitmap area = Bitmap.createBitmap(hardware, left, top, right - left, bottom - top, orientation, true);
            try {
                return area.copy(Bitmap.Config.ARGB_8888, false);
            } finally {
                if (area != hardware) area.recycle();
            }
        } finally {
            hardware.recycle();
        }
    }

    private void showPrepared(long gesture, float x, float y) {
        if (pending != gesture || prepared == null) {
            Log.d(TAG, "Capture #" + gesture + " has no prepared preview");
            return;
        }
        CapturedContent content = prepared;
        prepared = null;
        clearPrepared();
        DragShareSettings settings = DragShareSettings.readLocal(this);
        if (!settings.isSharingEnabled(content.isImage()) || controller.isActive()
                || (!settings.residentEnabled && !Boolean.TRUE.equals(workspaceSource))) {
            Log.d(TAG, "Capture #" + gesture + " preview blocked by HyperDrag UI state or settings");
            recycle(content);
            return;
        }
        controller.show(content, sourceX, sourceY, x, y, settings, workspaceSource);
        if (controller.isActive()) {
            active = gesture;
            Log.i(TAG, "HyperDrag preview started from system input, kind=" + content.kind);
        } else {
            Log.w(TAG, "Capture #" + gesture + " could not attach its preview");
        }
    }

    static boolean startPanelTextDrag(String text, float x, float y, Runnable onFinished) {
        SystemHyperDragService service = instance;
        if (service == null || service.panelDown == NO_GESTURE || service.controller.isActive()
                || TextUtils.isEmpty(text)) return false;
        return service.startPanelDrag(text, x, y, onFinished);
    }

    private boolean startPanelDrag(String text, float x, float y, Runnable onFinished) {
        controller.showPanelTextDrag(text, x, y, onFinished);
        if (!controller.isActive()) return false;
        active = panelDown;
        return true;
    }

    private void onPointer(long gesture, int action, float x, float y, long time, boolean panel) {
        if (closed) return;
        if (panel && action == MotionEvent.ACTION_DOWN) panelDown = gesture;
        if (gesture == active) controller.acceptPointerEvent(action, x, y, time, "system");
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (gesture == active) active = NO_GESTURE;
            if (gesture == panelDown) panelDown = NO_GESTURE;
            if (gesture == pending) clearPrepared();
        }
    }

    private void resetInput() {
        if (active != NO_GESTURE) {
            controller.acceptPointerEvent(MotionEvent.ACTION_CANCEL, 0, 0, SystemClock.uptimeMillis(), "system");
        }
        active = NO_GESTURE;
        panelDown = NO_GESTURE;
        clearPrepared();
    }

    private void clearPrepared() {
        pending = NO_GESTURE;
        candidate = null;
        recycle(prepared);
        prepared = null;
    }

    private static void recycle(CapturedContent content) {
        if (content != null && content.bitmapOwnedByDragShare && content.bitmap != null) content.bitmap.recycle();
    }
}
