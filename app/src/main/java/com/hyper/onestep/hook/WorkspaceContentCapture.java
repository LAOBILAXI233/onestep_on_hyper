package com.hyper.onestep.hook;

import android.app.AppOpsManager;
import android.app.assist.AssistStructure;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Rect;
import android.graphics.RectF;
import android.hardware.HardwareBuffer;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.IInterface;
import android.os.RemoteException;

import com.hyper.onestep.feature.tasks.WorkspaceWindowProtocol;
import com.leaf.hyperdragshare.codex.HyperDragCapture;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.function.Consumer;

final class WorkspaceContentCapture {
    record Target(Object activity, int taskId, ComponentName component, Rect logical, RectF screen,
                  Rect clip, int rotation, boolean inWorkspace) {
        boolean isTextPanel() {
            return WorkspaceContentCapture.isTextPanel(component);
        }

        Bundle sample(AssistStructure structure, float x, float y) {
            Bundle data = new Bundle();
            data.putParcelable(HyperDragCapture.STRUCTURE, structure);
            data.putParcelable(HyperDragCapture.COMPONENT, component);
            data.putParcelable(HyperDragCapture.LOGICAL_BOUNDS, logical);
            data.putParcelable(HyperDragCapture.SCREEN_BOUNDS, screen);
            data.putParcelable(HyperDragCapture.CLIP, clip);
            data.putInt(HyperDragCapture.ROTATION, rotation);
            data.putBoolean(HyperDragCapture.WORKSPACE_SOURCE, inWorkspace);
            data.putFloat(HyperDragCapture.X, x);
            data.putFloat(HyperDragCapture.Y, y);
            return data;
        }
    }

    private WorkspaceContentCapture() {}

    static boolean isTextPanel(ComponentName component) {
        return component != null && WorkspaceWindowProtocol.APP.equals(component.getPackageName())
                && "com.leaf.hyperdragshare.codex.TextSegmentationActivity".equals(component.getClassName());
    }

    static boolean requestStructure(Object service, Context context, Target target, Handler main,
                                    Consumer<AssistStructure> callback)
            throws ReflectiveOperationException {
        String descriptor = "android.app.IAssistDataReceiver";
        Class<?> receiverClass = Class.forName(descriptor);
        Binder binder = new Binder();
        IInterface receiver = (IInterface) Proxy.newProxyInstance(receiverClass.getClassLoader(),
                new Class<?>[]{receiverClass}, (proxy, method, args) -> switch (method.getName()) {
                    case "asBinder" -> binder;
                    case "onHandleAssistData" -> {
                        Bundle data = (Bundle) args[0];
                        main.post(() -> {
                            AssistStructure structure = null;
                            try {
                                if (data != null) structure = data.getParcelable(HyperDragCapture.STRUCTURE,
                                        AssistStructure.class);
                            } catch (RuntimeException failure) {
                                android.util.Log.w(WorkspaceHyperDragInput.TAG, "Invalid Assist reply", failure);
                            }
                            callback.accept(structure);
                        });
                        yield null;
                    }
                    case "onHandleAssistScreenshot" -> null;
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    case "toString" -> descriptor;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        binder.attachInterface(receiver, descriptor);
        Method request;
        try {
            request = WorkspacePlatformMethods.method(service.getClass(), "requestAssistDataForTask",
                    receiverClass, int.class, String.class, String.class, boolean.class);
        } catch (NoSuchMethodException noStructureParameter) {
            return requestLegacyStructure(service, context, target, receiverClass, receiver);
        }
        return (boolean) request.invoke(service, receiver, target.taskId(), context.getOpPackageName(),
                context.getAttributionTag(), true);
    }

    private static boolean requestLegacyStructure(Object service, Context context, Target target,
                                                  Class<?> receiverClass, IInterface receiver)
            throws ReflectiveOperationException {
        // Older requestAssistDataForTask calls request only AssistContent. Use the same framework
        // requester with fetchStructure enabled so its Assist policy and AppOps checks still run.
        IBinder token = (IBinder) WorkspacePlatformMethods.field(target.activity().getClass(), "token")
                .get(target.activity());
        if (token == null) return false;
        ClassLoader loader = service.getClass().getClassLoader();
        Class<?> requesterType = Class.forName("com.android.server.am.AssistDataRequester", false, loader);
        Class<?> callbacksType = Class.forName(requesterType.getName() + "$AssistDataRequesterCallbacks", false, loader);
        Class<?> proxyType = Class.forName("com.android.server.wm.AssistDataReceiverProxy", false, loader);
        Class<?> windowManagerType = Class.forName("android.view.IWindowManager");
        Object windowManager = WorkspacePlatformMethods.field(service.getClass(), "mWindowManager").get(service);
        AppOpsManager appOps = context.getSystemService(AppOpsManager.class);
        if (windowManager == null || appOps == null) return false;

        String callingPackage = context.getOpPackageName();
        Constructor<?> receiverProxy = proxyType.getDeclaredConstructor(receiverClass, String.class);
        receiverProxy.setAccessible(true);
        Object callbacks = receiverProxy.newInstance(receiver, callingPackage);
        Constructor<?> constructor = requesterType.getDeclaredConstructor(Context.class, windowManagerType,
                AppOpsManager.class, callbacksType, Object.class, int.class, int.class);
        constructor.setAccessible(true);
        int structureOp = WorkspacePlatformMethods.field(AppOpsManager.class, "OP_ASSIST_STRUCTURE").getInt(null);
        int noOp = WorkspacePlatformMethods.field(AppOpsManager.class, "OP_NONE").getInt(null);
        Object requester = constructor.newInstance(context, windowManager, appOps, callbacks, new Object(),
                structureOp, noOp);
        Method request = WorkspacePlatformMethods.first(requesterType, new String[]{"requestAssistData"},
                new Class<?>[]{List.class, boolean.class, boolean.class, boolean.class, boolean.class,
                        boolean.class, boolean.class, int.class, String.class},
                new Class<?>[]{List.class, boolean.class, boolean.class, boolean.class, boolean.class,
                        int.class, String.class});
        List<IBinder> activities = List.of(token);
        int caller = Binder.getCallingUid();
        if (request.getParameterCount() == 9) {
            request.invoke(requester, activities, true /* fetchData */, false /* fetchScreenshot */,
                    true /* fetchStructure */, true /* allowFetchData */, false /* allowFetchScreenshot */,
                    true /* same explicit activity targeting as requestAssistDataForTask */, caller, callingPackage);
        } else {
            request.invoke(requester, activities, true /* fetchData */, false /* fetchScreenshot */,
                    true /* allowFetchData */, false /* allowFetchScreenshot */, caller, callingPackage);
        }
        return true;
    }

    interface ImageReceiver { void accept(HardwareBuffer buffer) throws RemoteException; }

    static boolean requestImage(Object service, Target target, ImageReceiver callback)
            throws ReflectiveOperationException, RemoteException {
        Method capture = WorkspacePlatformMethods.first(service.getClass(), new String[]{"takeTaskSnapshot"},
                new Class<?>[]{int.class, boolean.class}, new Class<?>[]{int.class});
        Object snapshot = capture.getParameterCount() == 2
                ? capture.invoke(service, target.taskId(), false) : capture.invoke(service, target.taskId());
        if (snapshot == null) return false;
        Class<?> type = snapshot.getClass();
        try (HardwareBuffer buffer = (HardwareBuffer) type.getMethod("getHardwareBuffer").invoke(snapshot)) {
            if (buffer == null || !(boolean) type.getMethod("isRealSnapshot").invoke(snapshot)) return false;
            // TaskSnapshot is rendered in task-surface coordinates. Ignore a stale or differently
            // oriented buffer instead of cropping a different part of the task.
            float scaleX = buffer.getWidth() / target.screen().width();
            float scaleY = buffer.getHeight() / target.screen().height();
            if (Math.abs(scaleX / scaleY - 1f) > 0.02f) return false;
            callback.accept(buffer);
            return true;
        }
    }
}
