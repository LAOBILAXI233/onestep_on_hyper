package com.hyper.onestep.hook;

import android.app.KeyguardManager;
import android.content.Context;
import android.graphics.Region;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.RemoteException;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Choreographer;
import android.view.Display;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.SurfaceControl;

import com.hyper.onestep.WorkspaceLaunch;
import com.hyper.onestep.feature.logging.WorkspaceDiagnostics;
import com.hyper.onestep.feature.logging.HookDiagnostics;
import com.hyper.onestep.ui.gesture.WorkspaceCornerGesture;
import com.hyper.onestep.ui.gesture.WorkspaceEdgeBackGesture;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Owns workspace corner entry, edge Back and side-preview touch streams. */
final class WorkspaceCornerInput implements AutoCloseable {
    private static final String TAG = "VanStepWorkspaceInput";
    private final ClassLoader systemLoader;
    private final Context context;
    private final Handler handler;
    private final WorkspaceSystemTaskEngine engine;
    private final WorkspaceHyperDragInput hyperDrag;
    private final WorkspaceCornerGesture gesture = new WorkspaceCornerGesture();
    private final DisplayMetrics metrics = new DisplayMetrics();
    private Object monitor;
    private Object receiver;
    private Method pilfer;
    private MonitorTouchRegion touchRegion;
    private boolean firstPointerOnly;
    private boolean streamClaimed;
    private boolean observeHyperDrag;
    private long downTime;
    private WorkspaceNativeSession.SideTarget sideTarget;
    private WorkspaceNativeSession edgeBackTarget;
    private WorkspaceEdgeBackGesture edgeBack;

    WorkspaceCornerInput(ClassLoader systemLoader, Context context, Handler handler, WorkspaceSystemTaskEngine engine,
                         Object taskService) {
        this.systemLoader = systemLoader;
        this.context = context;
        this.handler = handler;
        this.engine = engine;
        hyperDrag = new WorkspaceHyperDragInput(context, handler, engine, taskService, this::claimForHyperDrag);
    }

    void start() {
        try {
            WorkspacePlatformMethods.InputCall monitorInput = WorkspacePlatformMethods.inputCall(
                    "monitorGestureInput", String.class, int.class);
            monitor = monitorInput.invoke("VanStep workspace corners", Display.DEFAULT_DISPLAY);
            if (monitor == null) throw new IllegalStateException("No input monitor for the default display");
            pilfer = monitor.getClass().getMethod("pilferPointers");
            Object channel = monitor.getClass().getMethod("getInputChannel").invoke(monitor);
            try {
                touchRegion = MonitorTouchRegion.resolve(systemLoader, channel);
                Log.i(TAG, "HyperDrag split touch available via " + touchRegion.syncMethodName());
            } catch (ReflectiveOperationException | RuntimeException e) {
                Log.w(TAG, "HyperDrag split touch unavailable", e);
            }
            receiver = Build.VERSION.SDK_INT < 33
                    ? new WorkspaceLegacyInputReceiver(channel, handler.getLooper(), this::onMotionEvent)
                    : createInputReceiver(channel);

            WorkspaceDiagnostics.info("input_monitor", "display=0 receiver=" + receiver.getClass().getName()
                    + " splitTouch=" + (touchRegion != null) + " entry=" + monitorInput.operation());
            hyperDrag.start();
            Log.i(TAG, "Default display workspace input monitor installed");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            close();
            Log.w(TAG, "Workspace input monitor unavailable", e);
        }
    }

    void addDiagnostics(Bundle result) {
        HookDiagnostics.point(result, "inputMonitor", receiver != null,
                receiver == null ? "输入监听器未启动" : receiver.getClass().getName());
        HookDiagnostics.point(result, "splitTouch", touchRegion != null,
                touchRegion == null ? "分指接口未匹配" : touchRegion.syncMethodName());
        boolean connected = hyperDrag.isConnected();
        HookDiagnostics.point(result, "hyperDrag", connected,
                connected ? "大爆炸服务已连接" : "大爆炸服务未连接");
    }

    boolean isListening() { return receiver != null; }

    private Object createInputReceiver(Object channel) throws ReflectiveOperationException {
        Class<?> receiverClass = Class.forName(
                "android.view.BatchedInputEventReceiver$SimpleBatchedInputEventReceiver");
        Class<?> listenerClass = Class.forName(receiverClass.getName() + "$InputEventListener");
        Object listener = Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{listenerClass}, (self, called, args) -> {
                    return switch (called.getName()) {
                        case "onInputEvent" -> args[0] instanceof MotionEvent event && onMotionEvent(event);
                        case "equals" -> self == args[0];
                        case "hashCode" -> System.identityHashCode(self);
                        case "toString" -> TAG;
                        default -> throw new UnsupportedOperationException(called.toString());
                    };
                });
        return receiverClass.getConstructor(Class.forName("android.view.InputChannel"),
                android.os.Looper.class, Choreographer.class, listenerClass)
                .newInstance(channel, handler.getLooper(), Choreographer.getInstance(), listener);
    }

    private boolean onMotionEvent(MotionEvent event) {
        if (monitor == null || !event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)) return false;
        int action = event.getActionMasked();
        try {
            if (firstPointerOnly && (action == MotionEvent.ACTION_UP
                    || action == MotionEvent.ACTION_CANCEL || hyperDrag.isDragPointerLift(event))) restoreTouchRegion();
            if (edgeBack != null && action != MotionEvent.ACTION_DOWN) return handleEdgeBack(event);
            if (action != MotionEvent.ACTION_DOWN && observeHyperDrag) hyperDrag.onMotion(event);
            if (sideTarget != null && action != MotionEvent.ACTION_DOWN) {
                sideTarget.send(event);
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) sideTarget = null;
                return true;
            }
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    streamClaimed = false;
                    observeHyperDrag = false;
                    downTime = event.getDownTime();
                    begin(event);
                    if (observeHyperDrag) hyperDrag.onMotion(event);
                    else hyperDrag.cancel();
                    if (sideTarget != null) {
                        pilfer.invoke(monitor);
                        gesture.cancel();
                        sideTarget.send(event);
                        return true;
                    }
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (streamClaimed) return true;
                    if (event.getPointerCount() != 1) {
                        gesture.cancel();
                        break;
                    }
                    int side = gesture.move(event.getDownTime(), event.getRawX(), event.getRawY());
                    if (side != WorkspaceLaunch.NO_SIDE) {
                        boolean opened = engine.openWorkspace(side, event.getDownTime());
                        if (opened) {
                            pilfer.invoke(monitor);
                            streamClaimed = true;
                        }
                        WorkspaceDiagnostics.info("corner", "stream=" + downTime + " side=" + side
                                + " outcome=" + (opened ? "claimed" : "launch_rejected"));
                    }
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                    gesture.cancel();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    gesture.cancel();
                    boolean finishedClaim = streamClaimed;
                    streamClaimed = false;
                    return finishedClaim;
                default:
                    break;
            }
        } catch (ReflectiveOperationException | RemoteException | RuntimeException e) {
            restoreTouchRegion();
            streamClaimed = false;
            sideTarget = null;
            clearEdgeBack();
            hyperDrag.cancel();
            gesture.cancel();
            Log.w(TAG, "Workspace could not handle the pointer stream", e);
        }
        return streamClaimed;
    }

    private void begin(MotionEvent event) {
        sideTarget = null;
        clearEdgeBack();
        KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
        DisplayManager displays = context.getSystemService(DisplayManager.class);
        Display display = displays == null ? null : displays.getDisplay(Display.DEFAULT_DISPLAY);
        if (display == null || keyguard == null || keyguard.isKeyguardLocked()) {
            gesture.cancel();
            return;
        }
        String systemOwner = engine.systemTouchOwnerAt(event.getRawX(), event.getRawY());
        if (systemOwner != null) {
            // The monitor also sees streams addressed to system windows.
            gesture.cancel();
            if ("miui_sidebar".equals(systemOwner)) {
                WorkspaceDiagnostics.info("edge_back", "stage=yield owner=miui_sidebar stream="
                        + downTime + " observer=monitor");
            }
            Log.d(TAG, "Pointer stream left with " + systemOwner + "; stream=" + downTime);
            return;
        }
        display.getRealMetrics(metrics);
        float x = event.getRawX();
        float y = event.getRawY();
        float edge = ViewConfiguration.get(context).getScaledEdgeSlop();
        boolean awayFromEdge = x >= edge && x < metrics.widthPixels - edge;
        boolean movingWindow = engine.moveWindowCovers(x, y);
        if (!movingWindow && engine.pinnedContentCovers(x, y)) {
            // Android keeps this stream on the same app even if a swipe crosses into the pager.
            gesture.cancel();
            observeHyperDrag = awayFromEdge;
            return;
        }
        if (WorkspaceEdgeBackGesture.canStart(x, y, metrics.widthPixels, metrics.heightPixels, metrics.density)) {
            edgeBackTarget = engine.edgeBackTarget();
            if (edgeBackTarget != null) {
                gesture.cancel();
                edgeBack = new WorkspaceEdgeBackGesture(x, y, metrics.widthPixels, metrics.density, event.getEventTime());
                return;
            }
        }
        if (movingWindow) {
            gesture.cancel();
            return;
        }
        int corner = WorkspaceCornerGesture.candidateSide(x, y, metrics.widthPixels, metrics.density);
        if (corner == WorkspaceLaunch.NO_SIDE && !engine.isTextPanelFocused()) {
            sideTarget = engine.sideAt(x, y);
        }
        observeHyperDrag = sideTarget == null && corner == WorkspaceLaunch.NO_SIDE && awayFromEdge;
        if (corner != WorkspaceLaunch.NO_SIDE && !OneStepGlobalGestureHook.allowsCornerGesture(context)) {
            gesture.cancel();
            WorkspaceDiagnostics.info("corner", "stream=" + downTime + " side=" + corner
                    + " outcome=foreground_blocked");
            return;
        }
        if (corner != WorkspaceLaunch.NO_SIDE) {
            WorkspaceDiagnostics.info("corner", "stream=" + downTime + " side=" + corner
                    + " outcome=candidate display=" + metrics.widthPixels + "x" + metrics.heightPixels
                    + " densityDpi=" + metrics.densityDpi + " rotation=" + display.getRotation());
        }
        gesture.begin(event.getDownTime(), x, y, metrics.widthPixels, metrics.density);
    }

    private boolean handleEdgeBack(MotionEvent event) throws ReflectiveOperationException, RemoteException {
        if (event.getDownTime() != downTime) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                if (edgeBack.move(event.getRawX(), event.getRawY(), event.getEventTime())) {
                    if (edgeBackTarget == engine.edgeBackTarget()) {
                        // Launcher can keep receiving motion for its arrow. The monitor
                        // still recognizes and delivers Back to the workspace exactly once.
                        boolean launcherHeld = edgeBackTarget.launcherHoldsEdgeBack(downTime);
                        if (!launcherHeld) pilfer.invoke(monitor);
                        streamClaimed = true;
                        WorkspaceDiagnostics.info("edge_back", "stream=" + downTime
                                + " stage=claim owner=" + (launcherHeld ? "launcher" : "monitor"));
                    } else {
                        edgeBack.cancel();
                        WorkspaceDiagnostics.info("edge_back", "stream=" + downTime
                                + " stage=claim outcome=focus_changed");
                    }
                }
                return streamClaimed;
            case MotionEvent.ACTION_POINTER_DOWN:
                edgeBack.cancel();
                return streamClaimed;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                boolean handled = streamClaimed;
                boolean commit = handled && event.getActionMasked() == MotionEvent.ACTION_UP
                        && edgeBack.commits(event.getRawX(), event.getRawY());
                WorkspaceNativeSession target = edgeBackTarget;
                clearEdgeBack();
                streamClaimed = false;
                boolean forwarded = commit && target == engine.edgeBackTarget();
                if (forwarded) target.requestEdgeBack();
                WorkspaceDiagnostics.info("edge_back", "stream=" + downTime + " stage=end action="
                        + event.getActionMasked() + " claimed=" + handled + " committed=" + commit
                        + " forwarded=" + forwarded);
                return handled;
            default:
                return streamClaimed;
        }
    }

    private void clearEdgeBack() {
        edgeBack = null;
        edgeBackTarget = null;
    }

    private void claimForHyperDrag(boolean blockBackground, BooleanSupplier stillCapturing, Runnable onClaimed) {
        if (blockBackground || touchRegion == null) {
            takeHyperDragStream();
            onClaimed.run();
            return;
        }
        long stream = downTime;
        firstPointerOnly = true;
        try {
            // Existing targets keep their pointers when their hit region changes. With an empty
            // region, later fingers hit the app without joining this monitor's pilfered stream.
            touchRegion.update(false, updated -> handler.post(() -> {
                if (!firstPointerOnly || downTime != stream) return;
                if (!updated) {
                    restoreTouchRegion();
                    return;
                }
                if (!stillCapturing.getAsBoolean()) {
                    restoreTouchRegion();
                    return;
                }
                try {
                    takeHyperDragStream();
                    Log.d(TAG, "HyperDrag claimed the first pointer only");
                    onClaimed.run();
                } catch (RuntimeException failure) {
                    restoreTouchRegion();
                    Log.w(TAG, "Cannot split the HyperDrag pointer stream", failure);
                }
            }));
        } catch (ReflectiveOperationException | RuntimeException failure) {
            restoreTouchRegion();
            throw new IllegalStateException("Cannot update the HyperDrag input region", failure);
        }
    }

    private void takeHyperDragStream() {
        try {
            pilfer.invoke(monitor);
            streamClaimed = true;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot claim the HyperDrag pointer stream", failure);
        }
    }

    private void restoreTouchRegion() {
        if (!firstPointerOnly) return;
        firstPointerOnly = false;
        try {
            touchRegion.update(true, null);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            Log.w(TAG, "Cannot restore the workspace gesture monitor region", failure);
        }
    }

    @Override public void close() {
        hyperDrag.close();
        sideTarget = null;
        clearEdgeBack();
        streamClaimed = false;
        firstPointerOnly = false;
        gesture.cancel();
        dispose(receiver);
        if (touchRegion != null) touchRegion.close();
        dispose(monitor);
        receiver = null;
        monitor = null;
        touchRegion = null;
    }

    private record MonitorTouchRegion(SurfaceControl surface, Object normal, Object empty,
                                      Method setWindowInfo, Method whenReported, Method syncInputWindows,
                                      ExecutorService legacyWorker) {
        static MonitorTouchRegion resolve(ClassLoader systemLoader, Object channel) throws ReflectiveOperationException {
            IBinder token = (IBinder) channel.getClass().getMethod("getToken").invoke(channel);
            Class<?> services = Class.forName("android.os.ServiceManager");
            Object inputService = services.getMethod("getService", String.class).invoke(null, "input");
            Class<?> inputManager = Class.forName("com.android.server.input.InputManagerService", false, systemLoader);
            Map<?, ?> monitors = (Map<?, ?>) field(inputManager, "mInputMonitors").get(inputService);
            Object spy;
            synchronized (monitors) { spy = monitors.get(token); }
            if (spy == null) throw new IllegalStateException("Gesture monitor was not registered");
            SurfaceControl surface = (SurfaceControl) field(spy.getClass(), "mInputSurface").get(spy);
            Object normal = field(spy.getClass(), "mWindowHandle").get(spy);
            Class<?> handle = normal.getClass();
            Object empty = handle.getConstructor(handle).newInstance(normal);
            field(handle, "replaceTouchableRegionWithCrop").setBoolean(empty, false);
            ((Region) field(handle, "touchableRegion").get(empty)).setEmpty();
            Class<?> transaction = SurfaceControl.Transaction.class;
            Method setWindowInfo = transaction.getMethod("setInputWindowInfo", SurfaceControl.class, handle);
            try {
                Method reported = transaction.getMethod("addWindowInfosReportedListener", Runnable.class);
                return new MonitorTouchRegion(surface, normal, empty, setWindowInfo, reported, null, null);
            } catch (NoSuchMethodException olderPlatform) {
                Method sync = WorkspacePlatformMethods.method(transaction, "syncInputWindows");
                ExecutorService worker = Executors.newSingleThreadExecutor(action ->
                        new Thread(action, "VanStep input windows"));
                return new MonitorTouchRegion(surface, normal, empty, setWindowInfo, null, sync, worker);
            }
        }

        String syncMethodName() {
            return (whenReported == null ? syncInputWindows : whenReported).getName();
        }

        void update(boolean acceptNewPointers, Consumer<Boolean> ready) throws ReflectiveOperationException {
            Object window = acceptNewPointers ? normal : empty;
            if (legacyWorker != null) {
                // This waits for InputDispatcher. Serialize updates off the system main looper.
                legacyWorker.execute(() -> {
                    boolean updated = false;
                    try (SurfaceControl.Transaction transaction = new SurfaceControl.Transaction()) {
                        if (surface.isValid()) {
                            setWindowInfo.invoke(transaction, surface, window);
                            if (ready != null) syncInputWindows.invoke(transaction);
                            transaction.apply();
                            updated = true;
                        }
                    } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                        Log.w(TAG, "Cannot update legacy HyperDrag input region", failure);
                    }
                    if (ready != null) ready.accept(updated);
                });
                return;
            }
            try (SurfaceControl.Transaction transaction = new SurfaceControl.Transaction()) {
                setWindowInfo.invoke(transaction, surface, window);
                if (ready != null) whenReported.invoke(transaction, (Runnable) () -> ready.accept(true));
                transaction.apply();
            }
        }

        void close() {
            if (legacyWorker != null) legacyWorker.shutdownNow();
        }

        private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
            Field result = owner.getDeclaredField(name);
            result.setAccessible(true);
            return result;
        }
    }

    private static void dispose(Object input) {
        if (input == null) return;
        try {
            input.getClass().getMethod("dispose").invoke(input);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "Cannot release workspace input monitor", e);
        }
    }
}
