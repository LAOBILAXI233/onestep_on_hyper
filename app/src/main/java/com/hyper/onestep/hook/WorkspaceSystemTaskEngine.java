package com.hyper.onestep.hook;

import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.ProviderInfo;
import android.graphics.Rect;
import android.graphics.Region;
import android.net.Uri;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.Process;
import android.os.RemoteException;
import android.util.Log;
import android.view.Display;
import android.view.SurfaceControl;
import android.view.WindowManager;

import com.hyper.onestep.WorkspaceLaunch;
import com.hyper.onestep.data.settings.WorkspaceGestureBlacklist;
import com.hyper.onestep.data.settings.WorkspaceActivation;
import com.hyper.onestep.feature.logging.WorkspaceDiagnostics;
import com.hyper.onestep.feature.logging.HookDiagnostics;
import com.hyper.onestep.feature.tasks.IWorkspaceWindowClient;
import com.hyper.onestep.feature.tasks.WorkspaceWindowProtocol;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.XposedInterface.HookHandle;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.error.HookFailedError;

/** Owns the workspace on the default display. The UI sends geometry, never task surfaces. */
final class WorkspaceSystemTaskEngine extends BroadcastReceiver {
    static final String TAG = "VanStepNativeWindow";
    static final String SURFACE_HOOK = "vanstep.system.nativeWorkspace.prepareSurfaces";
    private static final String SURFACE_VISIBILITY_HOOK = "vanstep.system.nativeWorkspace.updateSurfaceVisibility";
    private static final String SYSTEM_HOME_HOOK = "vanstep.system.nativeWorkspace.home";
    private static final String ROOT_HOME_HOOK = "vanstep.system.nativeWorkspace.rootHome";
    private static final String HOME_RECENTS_HOOK = "vanstep.system.nativeWorkspace.homeRecents";
    private static final String LEGACY_HOME_RECENTS_START = HOME_RECENTS_HOOK + ".legacyStart";
    private static final String LEGACY_HOME_RECENTS_FINISH = HOME_RECENTS_HOOK + ".legacyFinish";
    private static final String MOVE_TO_BACK_HOOK = "vanstep.system.nativeWorkspace.moveToBack";
    private static final String HOST_RECENTS_TRIM_HOOK = "vanstep.system.nativeWorkspace.hostRecentsTrim";
    private static final String DESKTOP_LAUNCH_HOOK = "vanstep.system.nativeWorkspace.desktopLaunch";
    private static final String DESKTOP_ACTIVITY_HOOK = "vanstep.system.nativeWorkspace.desktopActivity";
    private static final String DESKTOP_TRANSITION_HOOK = DESKTOP_ACTIVITY_HOOK + ".";
    private static final String INPUT_CROP_HOOK = "vanstep.system.nativeWorkspace.inputCrop";
    private static final String WINDOW_IME_HOOK = "vanstep.system.nativeWorkspace.windowIme";
    private static final String WINDOW_IME_INSETS_HOOK = WINDOW_IME_HOOK + ".insets";
    private static final String INPUT_SINK_CROP_HOOK = "vanstep.system.nativeWorkspace.inputSinkCrop";
    private static final String SIDE_TAP_FOCUS_HOOK = "vanstep.system.nativeWorkspace.sideTapFocus";
    private static final String TASK_VISIBILITY_HOOK = "vanstep.system.nativeWorkspace.taskVisibility";
    private static final String LEGACY_TRANSLUCENCY_HOOK = "vanstep.system.nativeWorkspace.legacyTranslucency";
    private static final String STATUS_BAR_TARGET_HOOK = "vanstep.system.nativeWorkspace.statusBarTarget";
    private static final String TASK_VIEWPORT_HOOK = "vanstep.system.nativeWorkspace.taskViewport";
    private static final String TASK_ORIENTATION_HOOK = "vanstep.system.nativeWorkspace.taskOrientation";
    private static final String ORIENTATION_POLICY_HOOK = "vanstep.system.nativeWorkspace.orientationPolicy";
    private static final String LAUNCH_ROTATION_HOOK = "vanstep.system.nativeWorkspace.launchRotation";
    private static final String TASK_ORIENTATION_CHANGE_HOOK = "vanstep.system.nativeWorkspace.orientationChange";
    private static final String DISPLAY_LAUNCHING_ROTATION_HOOK = "vanstep.system.nativeWorkspace.launchingRotation";
    private static final String DISPLAY_ROTATION_COMMIT_HOOK = "vanstep.system.nativeWorkspace.commitLaunchingRotation";
    private static final int TRANSIT_CHANGE = 6;
    private static final String ROTATED_TOUCH_REGION_HOOK = "vanstep.system.nativeWorkspace.rotatedTouchRegion";
    private static final String FINISH_FIXED_ROTATION_HOOK = "vanstep.system.nativeWorkspace.finishFixedRotation";
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ClassLoader loader;
    private final WorkspaceHookTrials.Role statusBarTrial;
    private final WorkspaceHookTrials.Role systemHomeTrial;
    private final WorkspaceHookTrials.Role rootHomeTrial;
    private final WorkspaceHookTrials hookTrials;
    private final Bundle installedHooks = new Bundle();
    private final WorkspaceHomeInputArbitration homeInput;
    private final Runnable register = this::register;
    private final AtomicBoolean surfaceObserved = new AtomicBoolean();
    private final OneStepGlobalGestureHook gesture = OneStepGlobalGestureHook.resolve();
    private volatile WorkspaceNativeSession session;
    // Van can replace its Activity task or process on re-entry. Keep the native task identities.
    private final Map<Integer, WorkspaceNativeSession.ReturnedTask> returnedTasks = new HashMap<>();
    private WorkspacePlatformTasks platform;
    private final ThreadLocal<Object> workspaceStartingActivity = new ThreadLocal<>();
    private final ThreadLocal<Object> workspaceStartTransition = new ThreadLocal<>();
    // Accessed under the WM lock. Aborted operations must not keep transitions alive.
    private final Map<Object, WorkspaceNativeSession> stagedLaunches = new WeakHashMap<>();
    private final Map<Object, WorkspaceNativeSession> localTransitions = new WeakHashMap<>();
    private final Map<Object, WorkspaceNativeSession> framedTransitions = new WeakHashMap<>();
    private final boolean routesTaskOrientation;
    private WorkspacePlatformTasks.TaskViewport taskViewport;
    private WorkspaceCornerInput monitor;
    private final HyperDragOverlayHook hyperDragOverlay = new HyperDragOverlayHook();
    private volatile Context context;
    private String registrationDetail = "窗口服务尚未注册";
    private boolean unverifiedConnectionObserved;
    private int lastConnectionHost = WorkspaceWindowProtocol.NO_TASK;
    private String lastConnectionStage;
    private String connectionDetail = "尚未收到通过身份校验的连接请求";
    private HandlerThread legacyCommandsThread;
    private final HookHandle surfaceHook;
    private final HookHandle windowImeHook;
    private final HookHandle windowImeInsetsHook;
    private final WorkspaceImeInsets windowImeInsets;
    private WindowTouchGate windowTouchGate;
    private boolean closed;

    WorkspaceSystemTaskEngine(XposedModule module, ClassLoader loader,
                              WorkspaceHomeInputArbitration homeInput, List<HookHandle> previous) {
        this.loader = loader;
        this.homeInput = homeInput;
        statusBarTrial = new WorkspaceHookTrials.Role(WorkspaceHookTrials.STATUS_BAR, "statusBar",
                STATUS_BAR_TARGET_HOOK, this::statusBarCandidates,
                (role, method, id) -> hookStatusBar(module, role, method, id));
        systemHomeTrial = new WorkspaceHookTrials.Role(WorkspaceHookTrials.HOME, "homeKey",
                SYSTEM_HOME_HOOK, this::systemHomeCandidates,
                (role, method, id) -> hookSystemHome(module, role, method, id));
        rootHomeTrial = new WorkspaceHookTrials.Role(WorkspaceHookTrials.HOME, "rootHome",
                ROOT_HOME_HOOK, this::rootHomeCandidates,
                (role, method, id) -> hookRootHome(module, role, method, id));
        hookTrials = new WorkspaceHookTrials(statusBarTrial, systemHomeTrial, rootHomeTrial);
        hyperDragOverlay.install(module, loader, previous);
        windowImeHook = installWindowImePlacement(module);
        windowImeInsets = windowImeHook == null ? null : WorkspaceImeInsets.resolve(loader);
        windowImeInsetsHook = windowImeInsets == null ? null : installWindowImeInsets(module);
        surfaceHook = installTaskSurfacePreparation(module);
        HookHandle surfaceVisibilityHook = surfaceHook == null ? null : installTaskSurfaceVisibility(module);
        for (HookHandle hook : previous) {
            HookHandle replacement;
            if (SURFACE_HOOK.equals(hook.getId())) replacement = surfaceHook;
            else if (SURFACE_VISIBILITY_HOOK.equals(hook.getId())) replacement = surfaceVisibilityHook;
            else continue;
            if (replacement == null || !hook.getExecutable().equals(replacement.getExecutable())) hook.unhook();
        }
        HookHandle systemHomeHook = surfaceHook == null ? null : installTrialBaseline(systemHomeTrial);
        HookHandle rootHomeHook = surfaceHook == null ? null : installTrialBaseline(rootHomeTrial);
        HookHandle homeRecentsHook = surfaceHook == null ? null : installHomeRecents(module);
        List<HookHandle> legacyHomeRecentsHooks = surfaceHook != null && homeRecentsHook == null
                ? installLegacyHomeRecents(module) : List.of();
        for (HookHandle hook : previous) {
            HookHandle replacement;
            if (SYSTEM_HOME_HOOK.equals(hook.getId())) replacement = systemHomeHook;
            else if (ROOT_HOME_HOOK.equals(hook.getId())) replacement = rootHomeHook;
            else if (HOME_RECENTS_HOOK.equals(hook.getId())) replacement = homeRecentsHook;
            else if (LEGACY_HOME_RECENTS_START.equals(hook.getId()) || LEGACY_HOME_RECENTS_FINISH.equals(hook.getId())) {
                replacement = legacyHomeRecentsHooks.stream().filter(next -> hook.getId().equals(next.getId()))
                        .findFirst().orElse(null);
            }
            else continue;
            if (replacement == null || !hook.getExecutable().equals(replacement.getExecutable())) hook.unhook();
        }
        HookHandle moveToBackHook = surfaceHook == null ? null : installMoveToBack(module);
        HookHandle hostRecentsTrimHook = surfaceHook == null ? null : installHostRecentsTrim(module);
        for (HookHandle hook : previous) {
            HookHandle replacement;
            if (MOVE_TO_BACK_HOOK.equals(hook.getId())) replacement = moveToBackHook;
            else if (HOST_RECENTS_TRIM_HOOK.equals(hook.getId())) replacement = hostRecentsTrimHook;
            else continue;
            if (replacement == null || !hook.getExecutable().equals(replacement.getExecutable())) hook.unhook();
        }
        HookHandle desktopLaunchHook = surfaceHook == null ? null : installDesktopLaunch(module);
        List<HookHandle> frameTransitionHooks = surfaceHook == null ? List.of() : installWorkspaceTransitionFrames(module);
        List<HookHandle> localTransitionHooks = frameTransitionHooks.isEmpty() ? List.of() : installLocalTransitions(module);
        List<HookHandle> transitionHooks = new ArrayList<>(frameTransitionHooks);
        transitionHooks.addAll(localTransitionHooks);
        transitionHooks.addAll(installWorkspaceHostPreviewGuard(module, localTransitionHooks.isEmpty()));
        HookHandle desktopActivityHook = surfaceHook == null ? null
                : installDesktopActivity(module, !localTransitionHooks.isEmpty());
        HookHandle inputCropHook = surfaceHook == null ? null : installInputCrop(module);
        HookHandle inputSinkCropHook = inputCropHook == null ? null : installInputSinkCrop(module);
        HookHandle sideTapFocusHook = inputCropHook == null ? null : installSideTapFocus(module);
        HookHandle taskVisibilityHook = surfaceHook == null ? null : installTaskVisibility(module);
        HookHandle legacyTranslucencyHook = surfaceHook == null ? null : installLegacyTranslucency(module);
        HookHandle statusBarTargetHook = surfaceHook == null ? null : installTrialBaseline(statusBarTrial);
        HookHandle viewportHook = surfaceHook == null ? null : installTaskViewport(module);
        List<HookHandle> orientationHooks = surfaceHook == null ? List.of() : installTaskOrientation(module);
        routesTaskOrientation = !orientationHooks.isEmpty();
        HookHandle rotatedTouchRegionHook = routesTaskOrientation ? installRotatedTouchRegion(module) : null;
        if (surfaceHook != null) OneStepXposedModule.diagnosticHook(installedHooks, "surface", surfaceHook);
        OneStepXposedModule.diagnosticHook(installedHooks, "homeKey", systemHomeHook);
        OneStepXposedModule.diagnosticHook(installedHooks, "rootHome", rootHomeHook);
        OneStepXposedModule.diagnosticHook(installedHooks, "desktopLaunch", desktopLaunchHook);
        OneStepXposedModule.diagnosticHook(installedHooks, "desktopActivity", desktopActivityHook);
        HookDiagnostics.point(installedHooks, "desktopTransition", !localTransitionHooks.isEmpty(),
                localTransitionHooks.isEmpty() ? "本地启动与旋转点位未匹配" : "本地启动和旋转已接入过渡事务");
        OneStepXposedModule.diagnosticHook(installedHooks, "workspaceTransitionFrames",
                frameTransitionHooks.isEmpty() ? null : frameTransitionHooks.get(0));
        OneStepXposedModule.diagnosticHook(installedHooks, "moveToBack", moveToBackHook);
        OneStepXposedModule.diagnosticHook(installedHooks, "hostRecentsTrim", hostRecentsTrimHook);
        OneStepXposedModule.diagnosticHook(installedHooks, "inputCrop", inputCropHook);
        OneStepXposedModule.diagnosticHook(installedHooks, "inputSink", inputSinkCropHook);
        OneStepXposedModule.diagnosticHook(installedHooks, "sideFocus", sideTapFocusHook);
        OneStepXposedModule.diagnosticHook(installedHooks, "visibility", taskVisibilityHook);
        OneStepXposedModule.diagnosticHook(installedHooks, "statusBar", statusBarTargetHook);
        OneStepXposedModule.diagnosticHook(installedHooks, "viewport", viewportHook);
        OneStepXposedModule.diagnosticHook(installedHooks, "rotatedTouch", rotatedTouchRegionHook);
        HookDiagnostics.point(installedHooks, "homeTransition", homeRecentsHook != null || !legacyHomeRecentsHooks.isEmpty(),
                homeRecentsHook != null ? homeRecentsHook.getExecutable().toString()
                        : !legacyHomeRecentsHooks.isEmpty() ? "RecentsAnimation.startRecentsActivity / finishAnimation"
                        : "Shell 与旧版 Recents 路径均未安装");
        HookDiagnostics.point(installedHooks, "rotation", routesTaskOrientation,
                routesTaskOrientation ? "已安装 " + orientationHooks.size() + " 个方向点位" : "方向点位未匹配");
        WorkspaceDiagnostics.info("system_hooks", "surfaces=" + (surfaceHook != null)
                + " surfaceVisibility=" + (surfaceVisibilityHook != null)
                + " home=" + (systemHomeHook != null) + " frameworkHome=" + (rootHomeHook != null)
                + " recents=" + (homeRecentsHook != null) + " moveToBack=" + (moveToBackHook != null)
                + " legacyHomeRecents=" + !legacyHomeRecentsHooks.isEmpty()
                + " desktopLaunch=" + (desktopLaunchHook != null)
                + " desktopActivity=" + (desktopActivityHook != null)
                + " localTransitionHooks=" + localTransitionHooks.size()
                + " transitionFrameHooks=" + frameTransitionHooks.size()
                + " inputCrop=" + (inputCropHook != null) + " inputSinkCrop=" + (inputSinkCropHook != null)
                + " sideFocus=" + (sideTapFocusHook != null) + " multiResume=" + (taskVisibilityHook != null)
                + " legacyTranslucency=" + (legacyTranslucencyHook != null)
                + " statusBar=" + (statusBarTargetHook != null) + " viewport=" + (viewportHook != null)
                + " orientationHooks=" + orientationHooks.size()
                + " rotatedTouch=" + (rotatedTouchRegionHook != null));
        for (HookHandle hook : previous) {
            HookHandle next;
            if (DESKTOP_LAUNCH_HOOK.equals(hook.getId())) next = desktopLaunchHook;
            else if (DESKTOP_ACTIVITY_HOOK.equals(hook.getId())) next = desktopActivityHook;
            else if (hook.getId() != null && hook.getId().startsWith(DESKTOP_TRANSITION_HOOK)) {
                next = transitionHooks.stream().filter(handle -> hook.getId().equals(handle.getId())
                                && hook.getExecutable().equals(handle.getExecutable()))
                        .findFirst().orElse(null);
            }
            else if (INPUT_CROP_HOOK.equals(hook.getId())) next = inputCropHook;
            else if (WINDOW_IME_HOOK.equals(hook.getId())) next = windowImeHook;
            else if (WINDOW_IME_INSETS_HOOK.equals(hook.getId())) next = windowImeInsetsHook;
            else if (INPUT_SINK_CROP_HOOK.equals(hook.getId())) next = inputSinkCropHook;
            else if (SIDE_TAP_FOCUS_HOOK.equals(hook.getId())) next = sideTapFocusHook;
            else if (TASK_VISIBILITY_HOOK.equals(hook.getId())) next = taskVisibilityHook;
            else if (LEGACY_TRANSLUCENCY_HOOK.equals(hook.getId())) next = legacyTranslucencyHook;
            else if (STATUS_BAR_TARGET_HOOK.equals(hook.getId())) next = statusBarTargetHook;
            else if (TASK_VIEWPORT_HOOK.equals(hook.getId())) next = viewportHook;
            else if (ROTATED_TOUCH_REGION_HOOK.equals(hook.getId())) next = rotatedTouchRegionHook;
            else if (TASK_ORIENTATION_HOOK.equals(hook.getId()) || ORIENTATION_POLICY_HOOK.equals(hook.getId())
                    || LAUNCH_ROTATION_HOOK.equals(hook.getId())
                    || TASK_ORIENTATION_CHANGE_HOOK.equals(hook.getId())
                    || DISPLAY_LAUNCHING_ROTATION_HOOK.equals(hook.getId())
                    || DISPLAY_ROTATION_COMMIT_HOOK.equals(hook.getId())
                    || FINISH_FIXED_ROTATION_HOOK.equals(hook.getId())) {
                next = orientationHooks.stream().filter(handle -> hook.getId().equals(handle.getId()))
                        .findFirst().orElse(null);
            } else continue;
            if (next == null || !hook.getExecutable().equals(next.getExecutable())) hook.unhook();
        }
        if (surfaceHook != null) main.post(register);
    }

    private HookHandle installTaskSurfacePreparation(XposedModule module) {
        try {
            Class<?> task = windowClass("Task");
            // Android 17 inherits this step from TaskFragment, which also runs for embedded fragments.
            Method prepare = WorkspacePlatformMethods.taskSurfacePreparation(task);
            HookHandle handle = module.hook(prepare).setId(SURFACE_HOOK).setExceptionMode(ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        WorkspaceNativeSession current = session;
                        Object container = chain.getThisObject();
                        if ((current != null || !surfaceObserved.get()) && task.isInstance(container)) {
                            if (!surfaceObserved.get() && surfaceObserved.compareAndSet(false, true)) {
                                WorkspaceDiagnostics.startup("system_server", "surface_first_callback", "method=" + prepare);
                            }
                            if (current != null) current.stageNativeSurface(container);
                        }
                        return result;
                    });
            WorkspaceDiagnostics.startup("system_server", "surface_hook_installed", "method=" + prepare);
            return handle;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
            registrationDetail = "无法注册窗口服务，任务画面点位安装失败：" + failure;
            WorkspaceDiagnostics.startup("system_server", "surface_hook_failed", "error=" + failure);
            HookDiagnostics.point(installedHooks, "surface", false, failure.toString());
            Log.e(TAG, "Native workspace cannot observe WindowManager surface placement", failure);
            return null;
        }
    }

    private HookHandle installTaskSurfaceVisibility(XposedModule module) {
        Method update;
        try {
            update = windowClass("Task").getDeclaredMethod("updateSurfaceVisibility", SurfaceControl.Transaction.class);
        } catch (NoSuchMethodException legacy) {
            return null;
        } catch (ClassNotFoundException | RuntimeException | LinkageError failure) {
            Log.w(TAG, "Cannot resolve native task surface visibility updates", failure);
            return null;
        }
        try {
            // Android 17 can update visibility after prepareSurfaces, using the animator's transaction.
            return module.hook(update).setId(SURFACE_VISIBILITY_HOOK).setExceptionMode(ExceptionMode.PROTECTIVE)
                    .intercept(chain -> {
                        Object result = chain.proceed();
                        WorkspacePlatformTasks current = platform;
                        if (session != null && current != null && Thread.holdsLock(current.lock)) {
                            current.keepWithheldTaskSurfaceHidden(chain.getThisObject(),
                                    (SurfaceControl.Transaction) chain.getArg(0));
                        }
                        return result;
                    });
        } catch (RuntimeException | LinkageError | HookFailedError failure) {
            Log.w(TAG, "Cannot observe native task surface visibility updates", failure);
            return null;
        }
    }

    Bundle diagnostics() {
        Bundle result = new Bundle(installedHooks);
        for (WorkspaceHookTrials.Role role : List.of(statusBarTrial, systemHomeTrial, rootHomeTrial)) {
            HookHandle active = role.effectiveHook();
            if (active != null) OneStepXposedModule.diagnosticHook(result, role.key, active);
        }
        HookDiagnostics.point(result, "service", context != null && platform != null, registrationDetail);
        result.putString(HookDiagnostics.SURFACE_CALLBACK, surfaceHook == null ? "画面 Hook 尚未安装"
                : surfaceObserved.get() ? "已观察到实际任务画面回调" : "已安装画面 Hook，等待首次任务回调");
        result.putString(HookDiagnostics.CONNECTION_RESULT, lastConnectionStage == null && unverifiedConnectionObserved
                ? "收到过连接广播，发送方身份未通过校验" : connectionDetail);
        WindowTouchGate touchGate = windowTouchGate;
        HookDiagnostics.point(result, "sideTouch", touchGate != null,
                touchGate == null ? "侧窗输入隔离接口未匹配" : touchGate.setter().toString());
        boolean windowImeAvailable = windowImeInsetsHook != null && platform != null && platform.supportsWindowIme();
        HookDiagnostics.point(result, "windowIme", windowImeAvailable,
                windowImeAvailable ? windowImeHook.getExecutable() + "\n" + windowImeInsetsHook.getExecutable()
                        : "窗口内输入法布局或避让接口未匹配");
        homeInput.addDiagnostics(result);
        hyperDragOverlay.addDiagnostics(result);
        WorkspaceCornerInput input = monitor;
        if (input != null) input.addDiagnostics(result);
        return result;
    }

    Bundle trialCommand(Bundle request) {
        if (closed || context == null || platform == null) {
            Bundle result = new Bundle();
            result.putString("error", "工作台窗口服务未就绪");
            return result;
        }
        return hookTrials.command(request);
    }

    Bundle setEnabled(boolean enabled, boolean gestureOnly) {
        Bundle result = new Bundle();
        Context system = context;
        if (system == null || closed) {
            result.putString("error", "工作台窗口服务未就绪");
            return result;
        }
        try {
            boolean current = gestureOnly ? WorkspaceActivation.isGestureLaunchEnabled(system)
                    : WorkspaceActivation.isEnabled(system);
            boolean saved = current == enabled || (gestureOnly
                    ? WorkspaceActivation.setGestureLaunchEnabled(system, enabled)
                    : WorkspaceActivation.setEnabled(system, enabled));
            if (!saved) {
                result.putString("error", "无法保存开关状态");
            } else {
                WorkspaceDiagnostics.info(gestureOnly ? "workspace_gesture_launch" : "workspace_activation",
                        "enabled=" + enabled);
            }
        } catch (RuntimeException failure) {
            Log.w(TAG, "Cannot update workspace activation", failure);
            result.putString("error", "无法保存开关状态");
        }
        return result;
    }

    Bundle repairCompatibility(XposedModule module) {
        if (closed || surfaceHook == null) {
            Bundle snapshot = diagnostics();
            if (surfaceHook == null) addRepairCandidates(snapshot, "surface",
                    "com.android.server.wm.Task", "prepareSurfaces");
            snapshot.putString(HookDiagnostics.REPAIR_DETAIL,
                    closed ? "窗口服务正在重新加载" : registrationDetail);
            return snapshot;
        }
        retryHook("homeKey", () -> installTrialBaseline(systemHomeTrial));
        retryHook("rootHome", () -> installTrialBaseline(rootHomeTrial));
        retryHook("desktopLaunch", () -> installDesktopLaunch(module));
        retryHook("desktopActivity", () -> installDesktopActivity(module, isHookInstalled("desktopTransition")));
        retryHook("moveToBack", () -> installMoveToBack(module));
        retryHook("hostRecentsTrim", () -> installHostRecentsTrim(module));
        retryHook("visibility", () -> installTaskVisibility(module));
        retryHook("statusBar", () -> installTrialBaseline(statusBarTrial));
        retryHook("inputCrop", () -> installInputCrop(module));
        if (isHookInstalled("inputCrop")) {
            retryHook("inputSink", () -> installInputSinkCrop(module));
            retryHook("sideFocus", () -> installSideTapFocus(module));
        }
        if (routesTaskOrientation) retryHook("rotatedTouch", () -> installRotatedTouchRegion(module));
        if (context == null) {
            main.removeCallbacks(register);
            register();
        } else if (monitor == null || !monitor.isListening()) {
            if (monitor != null) monitor.close();
            startInputMonitor(context);
        }
        Bundle snapshot = diagnostics();
        addRepairCandidates(snapshot, "homeKey", "com.android.server.policy.PhoneWindowManager", "launchHomeFromHotKey");
        addRepairCandidates(snapshot, "rootHome", "com.android.server.wm.RootWindowContainer", "startHomeOnDisplay");
        addRepairCandidates(snapshot, "desktopActivity", "com.android.server.wm.ActivityStarter", "startActivityInner");
        addRepairCandidates(snapshot, "statusBar", "com.android.server.wm.InsetsPolicy", "getStatusControlTarget");
        addRepairCandidates(snapshot, "inputCrop", "com.android.server.wm.InputMonitor", "populateInputWindowHandle");
        addRepairCandidates(snapshot, "moveToBack", "com.android.server.wm.Task", "moveTaskToBackInner", "moveTaskToBack");
        addRepairCandidates(snapshot, "hostRecentsTrim", "com.android.server.wm.RecentTasks", "isTrimmable");
        return snapshot;
    }

    private void addRepairCandidates(Bundle snapshot, String key, String owner, String... names) {
        if (!isHookInstalled(key)) {
            String candidates = WorkspacePlatformMethods.describeCandidates(loader, owner, names);
            HookDiagnostics.point(snapshot, key, false, "签名未匹配或安装失败。扫描结果：" + candidates);
        }
    }

    private boolean isHookInstalled(String key) {
        Bundle item = installedHooks.getBundle(key);
        return item != null && item.getBoolean("ok");
    }

    private void retryHook(String key, java.util.function.Supplier<HookHandle> install) {
        if (!isHookInstalled(key)) OneStepXposedModule.diagnosticHook(installedHooks, key, install.get());
    }

    private HookHandle installTaskViewport(XposedModule module) {
        try {
            WorkspacePlatformTasks.TaskViewport viewport = new WorkspacePlatformTasks.TaskViewport(
                    windowClass("Task"), windowClass("ConfigurationContainer"));
            HookHandle hook = module.hook(viewport.resolveLeafConfiguration).setId(TASK_VIEWPORT_HOOK)
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Object result = chain.proceed();
                        viewport.resolveBounds(chain.getThisObject());
                        return result;
                    });
            taskViewport = viewport;
            Log.i(TAG, "Installed adaptive workspace task viewports");
            return hook;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
            Log.w(TAG, "Adaptive workspace task viewports unavailable", failure);
            return null;
        }
    }

    private HookHandle installTrialBaseline(WorkspaceHookTrials.Role role) {
        try {
            HookHandle handle = role.installBaseline();
            Log.i(TAG, "Installed workspace routing for " + role.key + " via " + handle.getExecutable());
            return handle;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
            Log.w(TAG, "Workspace routing unavailable for " + role.key, failure);
            return null;
        }
    }

    private List<Method> statusBarCandidates() throws ReflectiveOperationException {
        Class<?> window = windowClass("WindowState");
        return WorkspaceHookTrials.resolve(windowClass("InsetsPolicy"), window,
                new String[]{"getStatusControlTargetInner", "getStatusControlTarget"},
                new Class<?>[]{window, boolean.class},
                new Class<?>[]{window, boolean.class, int[].class});
    }

    private HookHandle hookStatusBar(XposedModule module, WorkspaceHookTrials.Role role,
                                     Method method, String id) {
        Class<?> window = method.getParameterTypes()[0];
        return module.hook(method).setId(id).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object target = chain.proceed();
            WorkspaceNativeSession current = session;
            if (current == null || !role.accepts(method) || (boolean) chain.getArg(1)
                    || (target != null && !window.isInstance(target))) return target;
            Object hostWindow = current.statusBarWindow(chain.getArg(0));
            if (hostWindow == null) return target;
            role.handled(method);
            return hostWindow;
        });
    }

    private HookHandle installTaskVisibility(XposedModule module) {
        try {
            Class<?> task = windowClass("Task");
            Class<?> fragment = WorkspacePlatformMethods.taskFragmentOrTask(task);
            Method getVisibility = WorkspacePlatformMethods.method(fragment, "getVisibility", windowClass("ActivityRecord"));
            String prefix = fragment == task ? "TASK_VISIBILITY_" : "TASK_FRAGMENT_VISIBILITY_";
            int visible = field(fragment, prefix + "VISIBLE").getInt(null);
            int behind = field(fragment, prefix + "VISIBLE_BEHIND_TRANSLUCENT").getInt(null);
            HookHandle handle = module.hook(getVisibility).setId(TASK_VISIBILITY_HOOK)
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Object result = chain.proceed();
                        WorkspaceNativeSession current = session;
                        // Both the native resume and pause paths consult this visibility. A scaled
                        // workspace root occupies its own slot even though its bounds are fullscreen.
                        if ((int) result == behind && current != null
                                && current.isLiveWorkspaceRoot(chain.getThisObject())) return visible;
                        return result;
                    });
            Log.i(TAG, "Installed workspace task multi-resume routing");
            return handle;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
            Log.w(TAG, "Workspace task multi-resume routing unavailable", failure);
            return null;
        }
    }

    private HookHandle installLegacyTranslucency(XposedModule module) {
        try {
            Class<?> task = windowClass("Task");
            try {
                WorkspacePlatformMethods.method(task, "isForceTranslucent");
                WorkspacePlatformMethods.method(task, "setForceTranslucent", boolean.class);
                return null;
            } catch (NoSuchMethodException unavailable) {
                Class<?> fragment = WorkspacePlatformMethods.taskFragmentOrTask(task);
                Method isTranslucent = WorkspacePlatformMethods.method(fragment, "isTranslucent",
                        windowClass("ActivityRecord"));
                return module.hook(isTranslucent).setId(LEGACY_TRANSLUCENCY_HOOK)
                        .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                            WorkspacePlatformTasks current = platform;
                            if (current != null && current.isLegacyTranslucent(chain.getThisObject())) return true;
                            return chain.proceed();
                        });
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
            Log.w(TAG, "Workspace task translucency routing unavailable", failure);
            return null;
        }
    }

    private List<HookHandle> installTaskOrientation(XposedModule module) {
        List<HookHandle> handles = new java.util.ArrayList<>(7);
        try {
            Class<?> task = windowClass("Task");
            Class<?> record = windowClass("ActivityRecord");
            Class<?> display = windowClass("DisplayContent");
            Method orientation = WorkspacePlatformMethods.method(task, "getOrientation", int.class);
            Method handlesOrientation = WorkspacePlatformMethods.first(task,
                    new String[]{"handlesOrientationChangeFromDescendant"},
                    new Class<?>[]{int.class}, new Class<?>[]{});
            Method launchRotation = display.getDeclaredMethod("rotationForActivityInDifferentOrientation", record);
            Method orientationChanged = WorkspacePlatformMethods.method(task, "onDescendantOrientationChanged",
                    windowClass("WindowContainer"));
            Method launchingRotation = display.getDeclaredMethod("setFixedRotationLaunchingApp", record, int.class);
            Method commitLaunchingRotation = WorkspacePlatformMethods.first(display,
                    new String[]{"setFixedRotationLaunchingAppUnchecked"},
                    new Class<?>[]{record, int.class}, new Class<?>[]{record});
            Method finishRotation = windowClass("WindowToken").getDeclaredMethod("finishFixedRotationTransform",
                    Runnable.class);
            int unset = field(ActivityInfo.class, "SCREEN_ORIENTATION_UNSET").getInt(null);
            int undefinedRotation = field(Class.forName("android.app.WindowConfiguration", false, loader),
                    "ROTATION_UNDEFINED").getInt(null);

            // Keep the current display rotation when a hosted root supplies the orientation.
            handles.add(module.hook(orientation).setId(TASK_ORIENTATION_HOOK)
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Object result = chain.proceed();
                        WorkspaceNativeSession current = session;
                        Object container = chain.getThisObject();
                        if ((int) result != unset && current != null && task.isInstance(container)
                                && current.ownsTaskOrientation(container)) return ActivityInfo.SCREEN_ORIENTATION_LOCKED;
                        return result;
                    }));
            // Keep the app request available for the workspace to resolve on its own token.
            handles.add(module.hook(handlesOrientation).setId(ORIENTATION_POLICY_HOOK)
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        WorkspaceNativeSession current = session;
                        Object container = chain.getThisObject();
                        if (current != null && task.isInstance(container)
                                && current.ownsTaskOrientation(container)) return false;
                        return chain.proceed();
                    }));
            // Activity startup can select a fixed rotation before normal orientation traversal.
            handles.add(module.hook(launchRotation).setId(LAUNCH_ROTATION_HOOK)
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        WorkspaceNativeSession current = session;
                        if (current != null && current.ownsActivityOrientation(chain.getArg(0))) return undefinedRotation;
                        return chain.proceed();
                    }));
            handles.add(module.hook(orientationChanged).setId(TASK_ORIENTATION_CHANGE_HOOK)
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Object result = chain.proceed();
                        WorkspaceNativeSession current = session;
                        Object container = chain.getThisObject();
                        if (current != null && task.isInstance(container)) current.taskOrientationChanged(container);
                        return result;
                    }));
            // HyperOS also tries to promote the already-rotated token during relayout and focus changes.
            // Keep the display rotation lifecycle separate from the slot's token.
            handles.add(blockDisplayLaunchingRotation(module, launchingRotation, DISPLAY_LAUNCHING_ROTATION_HOOK));
            handles.add(blockDisplayLaunchingRotation(module, commitLaunchingRotation, DISPLAY_ROTATION_COMMIT_HOOK));
            handles.add(module.hook(finishRotation).setId(FINISH_FIXED_ROTATION_HOOK)
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        WorkspaceNativeSession current = session;
                        Object token = chain.getThisObject();
                        if (current == null || !record.isInstance(token)
                                || !current.ownsLocalRotation(token)) return chain.proceed();
                        // Keep any requested display update while preserving the slot's token.
                        Runnable applyDisplayRotation = (Runnable) chain.getArg(0);
                        if (applyDisplayRotation != null) applyDisplayRotation.run();
                        return null;
                    }));
            Log.i(TAG, "Installed workspace task-local orientation routing");
            return handles;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
            for (HookHandle handle : handles) handle.unhook();
            Log.w(TAG, "Workspace task-local orientation routing unavailable", failure);
            return List.of();
        }
    }

    private HookHandle blockDisplayLaunchingRotation(XposedModule module, Method method, String id) {
        return module.hook(method).setId(id).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            WorkspaceNativeSession current = session;
            Object activity = chain.getArg(0);
            if (current != null && activity != null
                    && (current.ownsActivityOrientation(activity) || current.ownsLocalRotation(activity))) return null;
            return chain.proceed();
        });
    }

    private HookHandle installDesktopLaunch(XposedModule module) {
        try {
            Class<?> starter = windowClass("ActivityStarter");
            Class<?> record = windowClass("ActivityRecord");
            Method allowed = starter.getDeclaredMethod("isAllowedToStart", record, boolean.class, windowClass("Task"));
            Field source = field(starter, "mSourceRecord");
            Field requestField = field(starter, "mRequest");
            Field pendingIntent = field(windowClass("ActivityStarter$Request"), "originatingPendingIntent");
            Field options = field(starter, "mOptions");
            Field intent = field(record, "intent");
            Field callerUid = field(record, "launchedFromUid");
            Field userId = field(record, "mUserId");
            Field info = field(record, "info");
            Field resultTo = field(record, "resultTo");
            int success = field(ActivityManager.class, "START_SUCCESS").getInt(null);
            int aborted = field(ActivityManager.class, "START_ABORTED").getInt(null);
            Method abort = ActivityOptions.class.getDeclaredMethod("abort", ActivityOptions.class);
            abort.setAccessible(true);
            HookHandle handle = module.hook(allowed).setId(DESKTOP_LAUNCH_HOOK)
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Object result = chain.proceed();
                        WorkspaceNativeSession current = session;
                        if (current == null || !Integer.valueOf(success).equals(result)) return result;
                        Object start = chain.getArg(0);
                        Intent request = (Intent) intent.get(start);
                        ComponentName component = desktopIconComponent(request);
                        if (component == null || resultTo.get(start) != null
                                || !((ActivityInfo) info.get(start)).exported) return result;
                        Object activityStarter = chain.getThisObject();
                        if (pendingIntent.get(requestField.get(activityStarter)) != null) return result;
                        ActivityOptions launchOptions = (ActivityOptions) options.get(activityStarter);
                        if (WorkspacePlatformMethods.hasNativeLaunchPlacement(launchOptions)) return result;
                        if (!current.routeDesktopLaunch(source.get(activityStarter), callerUid.getInt(start),
                                userId.getInt(start), component)) return result;
                        try {
                            // Keep ActivityStarter's normal cancellation and transition cleanup.
                            abort.invoke(null, launchOptions);
                        } catch (ReflectiveOperationException | RuntimeException failure) {
                            Log.w(TAG, "Cannot cancel the original desktop launch animation", failure);
                        }
                        return aborted;
                    });
            Log.i(TAG, "Installed workspace desktop launch routing");
            return handle;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
            Log.w(TAG, "Workspace desktop launch routing unavailable", failure);
            return null;
        }
    }

    private List<HookHandle> installWorkspaceHostPreviewGuard(XposedModule module, boolean hookHyperOsPreview) {
        List<HookHandle> handles = new ArrayList<>();
        try {
            Class<?> activity = windowClass("ActivityRecord");
            Field component = field(activity, "mActivityComponent");
            ComponentName host = new ComponentName(WorkspaceWindowProtocol.APP, "com.hyper.onestep.MainActivity");
            // HyperOS can add a warm-launch splash even when windowDisablePreview and
            // ActivityOptions both request no preview. Never show one over our translucent host.
            for (Method method : activity.getDeclaredMethods()) {
                if (!"showStartingWindow".equals(method.getName()) || method.getReturnType() != void.class) continue;
                handles.add(module.hook(method).setId(DESKTOP_TRANSITION_HOOK + "hostStartingWindow")
                        .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                            if (host.equals(component.get(chain.getThisObject()))) {
                                WorkspaceDiagnostics.info("workspace_entry", "stage=skip_host_preview");
                                return null;
                            }
                            return chain.proceed();
                        }));
            }
            if (hookHyperOsPreview) {
                try {
                    Method method = WorkspacePlatformMethods.method(windowClass("PreStartingManager"),
                            "setReadyForPreStarting", activity);
                    handles.add(module.hook(method).setId(DESKTOP_TRANSITION_HOOK + "hostHyperOsPreview")
                            .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                                Object target = chain.getArg(0);
                                return target != null && host.equals(component.get(target)) ? null : chain.proceed();
                            }));
                } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError unavailable) {
                    Log.d(TAG, "HyperOS host pre-start hook unavailable", unavailable);
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
            Log.w(TAG, "Workspace host splash guard unavailable", failure);
        }
        return handles;
    }

    private List<HookHandle> installLocalTransitions(XposedModule module) {
        List<HookHandle> handles = new ArrayList<>();
        try {
            Class<?> starter = windowClass("ActivityStarter");
            Class<?> activity = windowClass("ActivityRecord");
            Class<?> task = windowClass("Task");
            Class<?> transition = windowClass("Transition");
            Class<?> controller = windowClass("TransitionController");
            Class<?> remoteTransition = Class.forName("android.window.RemoteTransition", false, loader);
            Class<?> displayChange = Class.forName("android.window.TransitionRequestInfo$DisplayChange", false, loader);
            Method showStartingWindow = activity.getDeclaredMethod("showStartingWindow", activity,
                    boolean.class, boolean.class, boolean.class, boolean.class, activity, ActivityOptions.class);
            Method handleStartResult = WorkspacePlatformMethods.first(starter,
                    new String[]{"handleStartResult"},
                    new Class<?>[]{activity, ActivityOptions.class, int.class, boolean.class,
                            remoteTransition, transition, int.class},
                    new Class<?>[]{activity, ActivityOptions.class, int.class, boolean.class,
                            remoteTransition, transition},
                    new Class<?>[]{activity, ActivityOptions.class, int.class, transition, remoteTransition});
            boolean reportsIndependentLaunch = handleStartResult.getParameterTypes()[3] == boolean.class;
            int transitionArgument = reportsIndependentLaunch ? 5 : 3;
            Method requestStart = WorkspacePlatformMethods.first(controller, new String[]{"requestStartTransition"},
                    new Class<?>[]{transition, task, remoteTransition, displayChange},
                    new Class<?>[]{transition, task, remoteTransition, List.class});
            Method start = transition.getDeclaredMethod("start");
            start.setAccessible(true);
            Method buildFinish = transitionFinishTransaction(transition);
            WorkspaceDiagnostics.info("framework_method", "startResult=" + handleStartResult
                    + " requestStart=" + requestStart + " transitionFinish=" + buildFinish);
            Field type = field(transition, "mType");
            Field playerEnabled = optionalField(transition, "mIsPlayerEnabled");
            if (playerEnabled == null) {
                if (buildFinish.getParameterTypes()[1] != SurfaceControl.class) {
                    throw new NoSuchFieldException("Transition.mIsPlayerEnabled");
                }
                installLegacyLocalTransitionPlayer(module, transition, controller, handles);
            }

            handles.add(module.hook(showStartingWindow).setId(DESKTOP_TRANSITION_HOOK + "startingWindow")
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        if (WorkspacePlatformMethods.isWorkspaceLaunchPreview(
                                chain.getThisObject(), workspaceStartingActivity.get())) return null;
                        return chain.proceed();
                    }));
            handles.add(module.hook(handleStartResult).setId(DESKTOP_TRANSITION_HOOK + "startResult")
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        WorkspaceNativeSession launchedSession = stagedLaunches.remove(chain.getArg(0));
                        Object launchTransition = chain.getArg(transitionArgument);
                        if (launchedSession == null || launchedSession != session || launchTransition == null
                                || chain.getArg(4) != null
                                || (reportsIndependentLaunch && !(boolean) chain.getArg(3))) {
                            return chain.proceed();
                        }
                        Object previous = workspaceStartTransition.get();
                        localTransitions.put(launchTransition, launchedSession);
                        workspaceStartTransition.set(launchTransition);
                        try {
                            return chain.proceed();
                        } finally {
                            if (previous == null) workspaceStartTransition.remove();
                            else workspaceStartTransition.set(previous);
                        }
                    }));
            handles.add(module.hook(requestStart).setId(DESKTOP_TRANSITION_HOOK + "requestStart")
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Object pending = chain.getArg(0);
                        WorkspaceNativeSession current = session;
                        if (current == null || pending == null) return chain.proceed();
                        boolean workspaceLaunch = pending == workspaceStartTransition.get();
                        if (chain.getArg(2) != null || chain.getArg(3) != null) {
                            if (workspaceLaunch) localTransitions.remove(pending);
                            return chain.proceed();
                        }
                        // WM creates a CHANGE with no trigger task when it cancels fixed rotation.
                        // Retain its draw synchronization while keeping Shell off the task surface.
                        boolean rotation = chain.getArg(1) == null && chain.getArg(2) == null
                                && current.isFinishingHostedRotation() && type.getInt(pending) == TRANSIT_CHANGE;
                        if (!workspaceLaunch && !rotation) return chain.proceed();
                        boolean enabled = playerEnabled != null && playerEnabled.getBoolean(pending);
                        localTransitions.put(pending, current);
                        try {
                            if (playerEnabled != null) playerEnabled.setBoolean(pending, false);
                            start.invoke(pending);
                        } catch (ReflectiveOperationException | RuntimeException failure) {
                            if (playerEnabled != null) playerEnabled.setBoolean(pending, enabled);
                            localTransitions.remove(pending);
                            Log.w(TAG, "Cannot start local workspace transition", failure);
                            return chain.proceed();
                        }
                        Log.i(TAG, "Started workspace " + (rotation ? "rotation" : "launch")
                                + " transition locally: " + pending);
                        return pending;
                    }));
            installHyperOsLaunchPreview(module, activity, handles);
            Log.i(TAG, "Installed local workspace transitions, launchArgs="
                    + handleStartResult.getParameterCount() + ", finishArgs=" + buildFinish.getParameterCount());
            return handles;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
            for (HookHandle handle : handles) handle.unhook();
            Log.w(TAG, "Local workspace transitions unavailable", failure);
            return List.of();
        }
    }

    private void installHyperOsLaunchPreview(XposedModule module, Class<?> activity, List<HookHandle> handles) {
        try {
            Method ready = WorkspacePlatformMethods.method(windowClass("PreStartingManager"),
                    "setReadyForPreStarting", activity);
            Field component = field(activity, "mActivityComponent");
            ComponentName host = new ComponentName(WorkspaceWindowProtocol.APP, "com.hyper.onestep.MainActivity");
            handles.add(module.hook(ready).setId(DESKTOP_TRANSITION_HOOK + "hyperOsLaunchPreview")
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Object target = chain.getArg(0);
                        return (target != null && host.equals(component.get(target)))
                                || WorkspacePlatformMethods.isWorkspaceLaunchPreview(target, workspaceStartingActivity.get())
                                ? null : chain.proceed();
                    }));
            Log.i(TAG, "Scoped HyperOS launch preview to native launches");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError unavailable) {
            Log.d(TAG, "HyperOS launch preview hook unavailable", unavailable);
        }
    }

    private Method transitionFinishTransaction(Class<?> transition) throws ReflectiveOperationException {
        Class<?> info = Class.forName("android.window.TransitionInfo", false, loader);
        Class<?> displayArray = Array.newInstance(windowClass("DisplayContent"), 0).getClass();
        return WorkspacePlatformMethods.first(transition, new String[]{"buildFinishTransaction"},
                new Class<?>[]{SurfaceControl.Transaction.class, info, displayArray},
                new Class<?>[]{SurfaceControl.Transaction.class, info},
                new Class<?>[]{SurfaceControl.Transaction.class, SurfaceControl.class});
    }

    private List<HookHandle> installWorkspaceTransitionFrames(XposedModule module) {
        List<HookHandle> handles = new ArrayList<>();
        try {
            Class<?> transition = windowClass("Transition");
            Method buildFinish = transitionFinishTransaction(transition);
            Field start = optionalField(transition, "mStartTransaction");
            Field targets = optionalField(transition, "mTargets");
            Class<?> activity = windowClass("ActivityRecord");
            Field container = transitionTargetContainer();
            handles.add(module.hook(buildFinish).setId(DESKTOP_TRANSITION_HOOK + "finishSurfaces")
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Object result = chain.proceed();
                        WorkspaceNativeSession current = session;
                        WorkspacePlatformTasks tasks = platform;
                        if (tasks == null || !Thread.holdsLock(tasks.lock)) return result;
                        Object finished = chain.getThisObject();
                        WorkspaceNativeSession owner = localTransitions.remove(finished);
                        if (current == null || !current.canPreserveWorkspaceFrames()) return result;
                        if (owner != null && owner != current) return result;
                        try {
                            Set<Object> participants = transitionParticipants(finished, targets, container, activity);
                            SurfaceControl.Transaction startTransaction = start == null ? null
                                    : (SurfaceControl.Transaction) start.get(finished);
                            if (startTransaction != null && !participants.isEmpty()) {
                                current.releaseNativeFreeformFrames(participants, startTransaction);
                            }
                            if (owner == current) {
                                if (startTransaction != null) {
                                    current.preserveWorkspaceFrames(startTransaction);
                                }
                                current.preserveWorkspaceFrames((SurfaceControl.Transaction) chain.getArg(0));
                                framedTransitions.put(finished, current);
                            } else if (current.ownsTransitionParticipant(participants)) {
                                // Shell can apply its transaction after the workspace has changed slots or exited.
                                framedTransitions.put(finished, current);
                            }
                        } catch (ReflectiveOperationException | RuntimeException failure) {
                            Log.w(TAG, "Cannot retain owned workspace frames across transition", failure);
                        }
                        return result;
                    }));
            for (Method method : transition.getDeclaredMethods()) {
                if (method.getReturnType() != void.class) continue;
                int count = method.getParameterCount();
                boolean completes = "finishTransition".equals(method.getName())
                        && (count == 0 || (count == 1 && method.getParameterTypes()[0].getName()
                                .equals("com.android.server.wm.ActionChain")));
                if (completes || ("abort".equals(method.getName()) && count == 0)) {
                    addTransitionCompletionHook(module, handles, method);
                }
            }
            return handles;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
            for (HookHandle handle : handles) handle.unhook();
            Log.w(TAG, "Workspace transition frames unavailable", failure);
            return List.of();
        }
    }

    private Field transitionTargetContainer() {
        try {
            return optionalField(windowClass("Transition$ChangeInfo"), "mContainer");
        } catch (ClassNotFoundException unavailable) {
            return null;
        }
    }

    private Set<Object> transitionParticipants(Object transition, Field targets, Field container, Class<?> activity)
            throws ReflectiveOperationException {
        if (targets == null || container == null || !(targets.get(transition) instanceof Collection<?> changes)) {
            return Set.of();
        }
        Set<Object> tasks = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Object change : changes) {
            Object participant = container.get(change);
            if (activity.isInstance(participant)) participant = platform.activityTask(participant);
            if (participant != null) tasks.add(participant);
        }
        return tasks;
    }

    private void addTransitionCompletionHook(XposedModule module, List<HookHandle> handles, Method method) {
        try {
            handles.add(module.hook(method).setId(DESKTOP_TRANSITION_HOOK + method.getName() + method.getParameterCount())
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        try {
                            return chain.proceed();
                        } finally {
                            WorkspacePlatformTasks tasks = platform;
                            if (tasks != null && Thread.holdsLock(tasks.lock)) {
                                Object transition = chain.getThisObject();
                                WorkspaceNativeSession owner = framedTransitions.remove(transition);
                                WorkspaceNativeSession local = localTransitions.remove(transition);
                                WorkspaceNativeSession current = session;
                                if (current != null && (owner == current || local == current)) {
                                    current.reconcileTransition();
                                }
                            }
                        }
                    }));
        } catch (RuntimeException | LinkageError | HookFailedError failure) {
            Log.w(TAG, "Workspace transition completion unavailable for " + method, failure);
        }
    }

    private void installLegacyLocalTransitionPlayer(XposedModule module, Class<?> transition, Class<?> controller,
                                                    List<HookHandle> handles) throws ReflectiveOperationException {
        Method transactionReady = transition.getDeclaredMethod("onTransactionReady",
                int.class, SurfaceControl.Transaction.class);
        Method getPlayer = controller.getDeclaredMethod("getTransitionPlayer");
        Field ownerController = field(transition, "mController");
        ThreadLocal<Object> localController = new ThreadLocal<>();
        // Legacy transitions apply and finish their own transactions when no player is
        // returned. Restrict that choice to the selected transition's ready callback.
        handles.add(module.hook(transactionReady).setId(DESKTOP_TRANSITION_HOOK + "legacyReady")
                .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object pending = chain.getThisObject();
                    if (!localTransitions.containsKey(pending)) return chain.proceed();
                    Object previous = localController.get();
                    localController.set(ownerController.get(pending));
                    try {
                        return chain.proceed();
                    } finally {
                        if (previous == null) localController.remove();
                        else localController.set(previous);
                    }
                }));
        handles.add(module.hook(getPlayer).setId(DESKTOP_TRANSITION_HOOK + "legacyPlayer")
                .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain ->
                        localController.get() == chain.getThisObject() ? null : chain.proceed()));
    }

    private HookHandle installDesktopActivity(XposedModule module, boolean localTransitions) {
        try {
            Class<?> starter = windowClass("ActivityStarter");
            Class<?> record = windowClass("ActivityRecord");
            Class<?> requestType = windowClass("ActivityStarter$Request");
            Method startInner = Arrays.stream(starter.getDeclaredMethods())
                    .filter(method -> method.getName().equals("startActivityInner")
                            && method.getReturnType() == int.class && method.getParameterCount() >= 2
                            && method.getParameterTypes()[0] == record && method.getParameterTypes()[1] == record)
                    .reduce((first, second) -> { throw new IllegalStateException("Ambiguous startActivityInner"); })
                    .orElseThrow(() -> new NoSuchMethodException("startActivityInner"));
            int optionsIndex = Arrays.asList(startInner.getParameterTypes()).indexOf(ActivityOptions.class);
            Field requestField = field(starter, "mRequest");
            Field pendingIntent = field(requestType, "originatingPendingIntent");
            Field realCaller = field(requestType, "realCallingUid");
            Field launchedFromUid = field(record, "launchedFromUid");
            Field intent = field(record, "intent");
            Field resultTo = field(record, "resultTo");
            Field targetTask = field(starter, "mTargetTask");
            Field launchCookie = optionalField(record, "mLaunchCookie");
            Field lastStarted = optionalField(starter, "mLastStartActivityRecord");
            int success = field(ActivityManager.class, "START_SUCCESS").getInt(null);
            int taskToFront = field(ActivityManager.class, "START_TASK_TO_FRONT").getInt(null);
            int deliveredToTop = field(ActivityManager.class, "START_DELIVERED_TO_TOP").getInt(null);
            HookHandle handle = module.hook(startInner).setId(DESKTOP_ACTIVITY_HOOK)
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        WorkspaceNativeSession current = session;
                        if (current == null) return chain.proceed();
                        Object starterInstance = chain.getThisObject();
                        Object activity = chain.getArg(0);
                        if (optionsIndex >= 0 && WorkspacePlatformMethods.hasNativeLaunchPlacement(
                                (ActivityOptions) chain.getArg(optionsIndex))) return chain.proceed();
                        Object request = requestField.get(starterInstance);
                        boolean fromSender = pendingIntent.get(request) != null;
                        Intent launch = (Intent) intent.get(activity);
                        IBinder confirmation = current.confirmedLaunchCookie(
                                chain.getArg(1), realCaller.getInt(request), activity, launch);
                        if (confirmation != null) {
                            // Let the system complete its checked start, then frame the actual task
                            // before ActivityStarter finishes the transition.
                            Object previous = workspaceStartingActivity.get();
                            platform.deferWindowLayout();
                            if (localTransitions) workspaceStartingActivity.set(activity);
                            try {
                                int result = (int) chain.proceed();
                                if (result == success || result == taskToFront || result == deliveredToTop) {
                                    try {
                                        if (result == success && current.recordLaunchConfirmation(
                                                confirmation, activity, launch)) return result;
                                        Object launched = result == success || lastStarted == null
                                                ? activity : lastStarted.get(starterInstance);
                                        boolean staged = current.stageConfirmedLaunch(confirmation, launched,
                                                targetTask.get(starterInstance), activity, launch);
                                        if (staged && localTransitions) stagedLaunches.put(activity, current);
                                    } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                                        Log.w(TAG, "Cannot stage confirmed workspace launch", failure);
                                    }
                                }
                                return result;
                            } finally {
                                if (previous == null) workspaceStartingActivity.remove();
                                else workspaceStartingActivity.set(previous);
                                platform.continueWindowLayout();
                            }
                        }
                        Object cookieValue = fromSender && launchCookie != null ? launchCookie.get(activity) : null;
                        IBinder cookie = cookieValue instanceof IBinder candidate && current.isPendingLaunch(candidate)
                                ? candidate : current.issuingPromptCookie(activity, launch);
                        if (cookie != null) {
                            Object previous = workspaceStartingActivity.get();
                            boolean local = localTransitions && current.isRequestedLaunchTarget(cookie, activity, launch);
                            if (local) workspaceStartingActivity.set(activity);
                            try {
                                int result = (int) chain.proceed();
                                if (result == success && current.recordLaunchConfirmation(cookie, activity, launch)) {
                                    return result;
                                }
                                if (result == success || result == taskToFront || result == deliveredToTop) {
                                    try {
                                        Object launched = result == success || lastStarted == null
                                                ? activity : lastStarted.get(starterInstance);
                                        boolean staged = current.stageRequestedLaunch(cookie, launched,
                                                targetTask.get(starterInstance), activity, launch);
                                        if (staged && local) stagedLaunches.put(activity, current);
                                    } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                                        Log.w(TAG, "Cannot stage the requested workspace launch", failure);
                                    }
                                }
                                return result;
                            } finally {
                                if (local) {
                                    if (previous == null) workspaceStartingActivity.remove();
                                    else workspaceStartingActivity.set(previous);
                                }
                            }
                        }
                        if (launch == null || resultTo.get(activity) != null
                                || platform.isSharePanelActivity(activity)
                                || (!fromSender && desktopIconComponent(launch) != null)) {
                            return chain.proceed();
                        }
                        int caller = fromSender ? realCaller.getInt(request) : launchedFromUid.getInt(activity);
                        Rect frame = current.desktopActivityFrame(chain.getArg(1), caller, fromSender);
                        if (frame == null) return chain.proceed();

                        // Run the original checked request with its actual sender, URI grants and extras.
                        Object previous = workspaceStartingActivity.get();
                        if (localTransitions) workspaceStartingActivity.set(activity);
                        int result;
                        try {
                            result = (int) chain.proceed();
                        } finally {
                            if (previous == null) workspaceStartingActivity.remove();
                            else workspaceStartingActivity.set(previous);
                        }
                        if (result == success || result == taskToFront || result == deliveredToTop) {
                            try {
                                boolean staged = current.stageDesktopActivity(activity,
                                        targetTask.get(starterInstance), frame);
                                if (staged && localTransitions) stagedLaunches.put(activity, current);
                            } catch (ReflectiveOperationException | RemoteException | RuntimeException failure) {
                                Log.w(TAG, "Cannot stage workspace desktop activity", failure);
                            }
                        }
                        return result;
                    });
            Log.i(TAG, "Installed workspace desktop activity routing");
            return handle;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
            Log.w(TAG, "Workspace desktop activity routing unavailable", failure);
            return null;
        }
    }

    private static ComponentName desktopIconComponent(Intent request) {
        if (request == null || !Intent.ACTION_MAIN.equals(request.getAction())
                || !request.hasCategory(Intent.CATEGORY_LAUNCHER)
                || (request.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) == 0
                || request.getSelector() != null || request.getData() != null || request.getClipData() != null) {
            return null;
        }
        ComponentName component = request.getComponent();
        return component == null || WorkspaceWindowProtocol.APP.equals(component.getPackageName()) ? null : component;
    }

    private HookHandle installSideTapFocus(XposedModule module) {
        try {
            Method tap = windowClass("WindowState").getDeclaredMethod("handleTapOutsideFocusInsideSelf");
            HookHandle handle = module.hook(tap).setId(SIDE_TAP_FOCUS_HOOK)
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        WorkspaceNativeSession current = session;
                        // InputMonitor can ask WM to focus the side task before the gesture monitor
                        // pilfers the tap. Let Van's slot animation hand off focus once it settles.
                        if (current != null && current.retainsFocusOnSideTap(chain.getThisObject())) return null;
                        return chain.proceed();
                    });
            Log.i(TAG, "Installed workspace side-tap focus routing");
            return handle;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
            Log.w(TAG, "Workspace side-tap focus routing unavailable", failure);
            return null;
        }
    }

    private HookHandle installRotatedTouchRegion(XposedModule module) {
        try {
            Class<?> window = windowClass("WindowState");
            Method crop = window.getDeclaredMethod("cropRegionToRootTaskBoundsIfNeeded", Region.class);
            Field activity = field(window, "mActivityRecord");
            Method rotatedBounds = windowClass("WindowToken")
                    .getDeclaredMethod("getFixedRotationTransformDisplayBounds");
            rotatedBounds.setAccessible(true);
            HookHandle handle = module.hook(crop).setId(ROTATED_TOUCH_REGION_HOOK)
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        WorkspaceNativeSession current = session;
                        if (current == null) return chain.proceed();
                        Object owner = activity.get(chain.getThisObject());
                        if (owner == null || !current.ownsLocalRotation(owner)) return chain.proceed();
                        Rect bounds = (Rect) rotatedBounds.invoke(owner);
                        if (bounds == null || bounds.isEmpty()) return chain.proceed();
                        // The region is still in fixed-rotation coordinates at this point.
                        // SurfaceFlinger applies the separate screen-space slot crop afterwards.
                        ((Region) chain.getArg(0)).op(bounds, Region.Op.INTERSECT);
                        return null;
                    });
            Log.i(TAG, "Installed workspace rotated touch region routing");
            return handle;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
            Log.w(TAG, "Workspace rotated touch region routing unavailable", failure);
            return null;
        }
    }

    private HookHandle installWindowImePlacement(XposedModule module) {
        try {
            Method prepare = windowClass("DisplayContent").getDeclaredMethod("prepareSurfaces");
            return module.hook(prepare).setId(WINDOW_IME_HOOK)
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Object result = chain.proceed();
                        WorkspaceNativeSession current = session;
                        if (current != null) current.stageWindowIme(chain.getThisObject());
                        return result;
                    });
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
            Log.w(TAG, "Workspace IME surface placement unavailable", failure);
            return null;
        }
    }

    private HookHandle installWindowImeInsets(XposedModule module) {
        try {
            return module.hook(windowImeInsets.windowInsetsState).setId(WINDOW_IME_INSETS_HOOK)
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Object result = chain.proceed();
                        WorkspacePlatformTasks current = platform;
                        return current != null && Thread.holdsLock(current.lock)
                                ? current.windowImeInsets(chain.getThisObject(), result) : result;
                    });
        } catch (RuntimeException | LinkageError | HookFailedError failure) {
            Log.w(TAG, "Workspace IME inset hook unavailable", failure);
            return null;
        }
    }

    private HookHandle installInputCrop(XposedModule module) {
        try {
            Class<?> window = windowClass("WindowState");
            Class<?> wrapper = windowClass("InputWindowHandleWrapper");
            Method populate = windowClass("InputMonitor")
                    .getDeclaredMethod("populateInputWindowHandle", wrapper, window);
            Method getTask = window.getDeclaredMethod("getTask");
            Method setCrop = wrapper.getDeclaredMethod("setTouchableRegionCrop", SurfaceControl.class);
            WindowTouchGate touchGate = WindowTouchGate.resolve(loader, wrapper);
            getTask.setAccessible(true);
            setCrop.setAccessible(true);
            HookHandle handle = module.hook(populate).setId(INPUT_CROP_HOOK)
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Object result = chain.proceed();
                        WorkspaceNativeSession current = session;
                        if (current == null) return result;
                        Object task = getTask.invoke(chain.getArg(1));
                        Object input = chain.getArg(0);
                        if (touchGate != null && current.blocksTaskTouch(task)) touchGate.block(input);
                        SurfaceControl crop = current.inputCrop(task);
                        if (crop != null) setCrop.invoke(input, crop);
                        return result;
                    });
            windowTouchGate = touchGate;
            if (touchGate != null) Log.i(TAG, "Installed side window touch isolation via " + touchGate.setter());
            Log.i(TAG, "Installed workspace input crop routing");
            return handle;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
            Log.w(TAG, "Workspace input crop routing unavailable", failure);
            return null;
        }
    }

    private record WindowTouchGate(Method setter, Field nativeHandle, Field layoutFlags,
                                   int blockedConfig, int touchMask) {
        static WindowTouchGate resolve(ClassLoader loader, Class<?> wrapper) {
            try {
                Class<?> adapter = Class.forName("com.android.server.wm.InputConfigAdapter", false, loader);
                Method config = WorkspacePlatformMethods.method(adapter, "getInputConfigFromWindowParams",
                        int.class, int.class, int.class);
                int type = WindowManager.LayoutParams.TYPE_APPLICATION;
                int base = (int) config.invoke(null, type, 0, 0);
                int blocked = (int) config.invoke(null, type, WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, 0) & ~base;
                int outside = (int) config.invoke(null, type,
                        WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH, 0) & ~base;
                int nativeMask = (int) WorkspacePlatformMethods.method(adapter, "getMask").invoke(null);
                int mask = blocked | outside;
                if (blocked == 0 || (nativeMask & mask) != mask) {
                    throw new NoSuchFieldException("Touchable input configuration mask");
                }
                Method setter = WorkspacePlatformMethods.method(wrapper, "setInputConfigMasked", int.class, int.class);
                return new WindowTouchGate(setter, null, null, blocked, mask);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
                if (Build.VERSION.SDK_INT <= 32) {
                    try {
                        Field handle = field(wrapper, "mHandle");
                        Field flags = field(handle.getType(), "layoutParamsFlags");
                        Method setter = WorkspacePlatformMethods.method(wrapper, "setLayoutParamsFlags", int.class);
                        return new WindowTouchGate(setter, handle, flags, 0, 0);
                    } catch (ReflectiveOperationException | RuntimeException | LinkageError legacyUnavailable) {
                        Log.w(TAG, "Legacy workspace input isolation unavailable", legacyUnavailable);
                    }
                }
                Log.w(TAG, "Workspace input isolation unavailable", unavailable);
                return null;
            }
        }

        void block(Object input) throws ReflectiveOperationException {
            // The original InputMonitor call repopulates these flags after the task
            // changes focus or leaves the workspace.
            if (layoutFlags == null) {
                setter.invoke(input, blockedConfig, touchMask);
            } else {
                int flags = layoutFlags.getInt(nativeHandle.get(input));
                flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
                flags &= ~WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
                setter.invoke(input, flags);
            }
        }
    }

    private HookHandle installInputSinkCrop(XposedModule module) {
        try {
            Class<?> sink = windowClass("ActivityRecordInputSink");
            Method handleForSink = sink.getDeclaredMethod("getInputWindowHandleWrapper");
            Field owner = field(sink, "mActivityRecord");
            Method getTask = windowClass("ActivityRecord").getDeclaredMethod("getTask");
            getTask.setAccessible(true);
            HookHandle handle = module.hook(handleForSink).setId(INPUT_SINK_CROP_HOOK)
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Object result = chain.proceed();
                        WorkspaceNativeSession current = session;
                        if (current != null) {
                            current.updateInputSinkCrop(getTask.invoke(owner.get(chain.getThisObject())), result);
                        }
                        return result;
                    });
            Log.i(TAG, "Installed workspace input sink crop routing");
            return handle;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
            Log.w(TAG, "Workspace input sink crop routing unavailable", failure);
            return null;
        }
    }

    private Class<?> windowClass(String name) throws ClassNotFoundException {
        return Class.forName("com.android.server.wm." + name, false, loader);
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        return WorkspacePlatformMethods.field(owner, name);
    }

    private static Field optionalField(Class<?> owner, String name) {
        try {
            return field(owner, name);
        } catch (NoSuchFieldException ignored) {
            return null;
        }
    }

    private HookHandle installHostRecentsTrim(XposedModule module) {
        try {
            Method method = WorkspacePlatformMethods.method(windowClass("RecentTasks"),
                    "isTrimmable", windowClass("Task"));
            if (method.getReturnType() != boolean.class) {
                throw new NoSuchMethodException(method.toString());
            }
            return module.hook(method).setId(HOST_RECENTS_TRIM_HOOK)
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Object result = chain.proceed();
                        if (!Boolean.TRUE.equals(result) || context == null) return result;
                        WorkspacePlatformTasks tasks = platform;
                        Object task = chain.getArg(0);
                        if (!Thread.holdsLock(tasks.lock) || !tasks.isWorkspaceHostRoot(task)) return result;
                        // The focused app or Home can be above the translucent workspace host.
                        Log.d(TAG, "Retained workspace host during recents trim: " + task);
                        return false;
                    });
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
            Log.w(TAG, "Cannot protect the workspace host during recent task trimming", failure);
            return null;
        }
    }

    private HookHandle installMoveToBack(XposedModule module) {
        try {
            Class<?> task = windowClass("Task");
            Method resolved;
            try {
                resolved = WorkspacePlatformMethods.method(task, "moveTaskToBackInner", task, windowClass("Transition"));
            } catch (ClassNotFoundException | NoSuchMethodException unavailable) {
                resolved = WorkspacePlatformMethods.method(task, "moveTaskToBack", task);
            }
            Method move = resolved;
            boolean returnsBoolean = move.getReturnType() == boolean.class;
            return module.hook(move).setId(MOVE_TO_BACK_HOOK)
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Object result = chain.proceed();
                        WorkspaceNativeSession current = session;
                        if (current != null && (!returnsBoolean || Boolean.TRUE.equals(result))) {
                            current.taskMovedToBack(chain.getArg(0));
                        }
                        return result;
                    });
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
            Log.w(TAG, "Native workspace cannot observe tasks moved to back", failure);
            return null;
        }
    }

    private HookHandle installHomeRecents(XposedModule module) {
        try {
            Class<?> transition = windowClass("Transition");
            Method launch = transition.getDeclaredMethod("setTransientLaunch", windowClass("ActivityRecord"),
                    windowClass("Task"));
            Method addEndedListener = transition.getDeclaredMethod("addTransitionEndedListener", Runnable.class);
            addEndedListener.setAccessible(true);
            HookHandle handle = module.hook(launch).setId(HOME_RECENTS_HOOK)
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Object result = chain.proceed();
                        WorkspaceNativeSession owner = session;
                        if (owner != null) {
                            try {
                                owner.trackHomeRecents(chain.getThisObject(), chain.getArg(0), addEndedListener);
                            } catch (ReflectiveOperationException | RuntimeException failure) {
                                Log.w(TAG, "Cannot track workspace Home during recents", failure);
                            }
                        }
                        return result;
                    });
            Log.i(TAG, "Installed workspace Home tracking across recents transitions");
            return handle;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
            Log.w(TAG, "Workspace Home recents tracking unavailable", failure);
            return null;
        }
    }

    private List<HookHandle> installLegacyHomeRecents(XposedModule module) {
        List<HookHandle> handles = new ArrayList<>(2);
        try {
            Class<?> animation = windowClass("RecentsAnimation");
            Class<?> runner = Class.forName("android.view.IRecentsAnimationRunner", false, loader);
            Method start = WorkspacePlatformMethods.first(animation, new String[]{"startRecentsActivity"},
                    new Class<?>[]{runner, long.class, float[].class, int[].class, float.class},
                    new Class<?>[]{runner, long.class});
            Method finish = WorkspacePlatformMethods.method(animation, "finishAnimation", int.class, boolean.class);
            Field target = field(animation, "mLaunchedTargetActivity");
            Field wm = field(animation, "mWindowManager");
            Method getController = WorkspacePlatformMethods.method(wm.getType(), "getRecentsAnimationController");
            handles.add(module.hook(start).setId(LEGACY_HOME_RECENTS_START)
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        WorkspaceNativeSession owner = session;
                        Object source = owner == null ? null : owner.captureLegacyHomeSource();
                        Object result = chain.proceed();
                        if (source != null && owner == session) {
                            Object instance = chain.getThisObject();
                            if (getController.invoke(wm.get(instance)) != null) {
                                owner.trackLegacyHomeRecents(instance, target.get(instance), source);
                            }
                        }
                        return result;
                    }));
            handles.add(module.hook(finish).setId(LEGACY_HOME_RECENTS_FINISH)
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Object result = chain.proceed();
                        WorkspaceNativeSession owner = session;
                        if (owner != null) owner.finishLegacyHomeRecents(chain.getThisObject());
                        return result;
                    }));
            Log.i(TAG, "Installed workspace Home tracking for legacy RecentsAnimation");
            return handles;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | HookFailedError failure) {
            for (HookHandle handle : handles) handle.unhook();
            Log.w(TAG, "Legacy workspace Home tracking unavailable", failure);
            return List.of();
        }
    }

    private List<Method> systemHomeCandidates() throws ReflectiveOperationException {
        Class<?> policy = Class.forName("com.android.server.policy.PhoneWindowManager", false, loader);
        return WorkspaceHookTrials.resolve(policy, void.class, new String[]{"launchHomeFromHotKey"},
                new Class<?>[]{int.class, boolean.class, boolean.class}, new Class<?>[]{int.class});
    }

    private HookHandle hookSystemHome(XposedModule module, WorkspaceHookTrials.Role role,
                                      Method method, String id) {
        return module.hook(method).setId(id).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            if (role.accepts(method) && routeExplicitHome((int) chain.getArg(0))) {
                role.handled(method);
                return null;
            }
            return chain.proceed();
        });
    }

    private List<Method> rootHomeCandidates() throws ReflectiveOperationException {
        return WorkspaceHookTrials.resolve(windowClass("RootWindowContainer"), boolean.class,
                new String[]{"startHomeOnDisplay"},
                new Class<?>[]{int.class, String.class, int.class, boolean.class, boolean.class});
    }

    private HookHandle hookRootHome(XposedModule module, WorkspaceHookTrials.Role role,
                                    Method method, String id) {
        return module.hook(method).setId(id).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            // WM also starts HOME for boot, display setup and task recovery.
            if (role.accepts(method) && (boolean) chain.getArg(4) && routeExplicitHome((int) chain.getArg(2))) {
                role.handled(method);
                return true;
            }
            return chain.proceed();
        });
    }

    private boolean routeExplicitHome(int displayId) {
        Context systemContext = context;
        WorkspaceNativeSession current = session;
        if (displayId != Display.DEFAULT_DISPLAY || systemContext == null || current == null
                || !WorkspaceActivation.isEnabled(systemContext)) return false;
        KeyguardManager keyguard = systemContext.getSystemService(KeyguardManager.class);
        return keyguard != null && !keyguard.isKeyguardLocked() && current.dispatchHome();
    }

    private void register() {
        if (closed || context != null) return;
        try {
            Class<?> thread = Class.forName("android.app.ActivityThread", false, loader);
            Object activityThread = thread.getMethod("currentActivityThread").invoke(null);
            Context system = activityThread == null ? null
                    : (Context) thread.getMethod("getSystemContext").invoke(activityThread);
            if (system == null) {
                waitForRegistration("waiting_system_context", "正在等待系统进程 Context");
                return;
            }
            if (platform == null) {
                if (androidService() == null) {
                    waitForRegistration("waiting_task_manager", "正在等待 ActivityTaskManager");
                    return;
                }
                platform = new WorkspacePlatformTasks(loader, routesTaskOrientation, taskViewport, windowImeInsets);
            }
            boolean displayReady;
            synchronized (platform.lock) {
                displayReady = platform.defaultDisplay() != null;
            }
            if (!displayReady) {
                waitForRegistration("waiting_default_display", "正在等待默认显示器");
                return;
            }
            if (Build.VERSION.SDK_INT >= 34) {
                IntentFilter commands = new IntentFilter(WorkspaceWindowProtocol.CONNECT);
                commands.addAction(WorkspaceGestureBlacklist.UPDATE);
                commands.addAction(WorkspaceWindowProtocol.CAPTURE_TILE_TASK);
                system.registerReceiver(this, commands, Context.RECEIVER_EXPORTED);
            } else {
                registerLegacyCommands(system);
            }
            context = system;
            registrationDetail = "窗口服务已注册";
            WorkspaceDiagnostics.startup("system_server", "service_registered",
                    Build.VERSION.SDK_INT >= 34 ? "transport=broadcast" : "transport=provider");
            Log.i(TAG, "Native workspace registered in system_server");
            hyperDragOverlay.setContext(system);
            startInputMonitor(system);
        } catch (WorkspacePlatformTasks.InitializationPending pending) {
            waitForRegistration("waiting_window_manager", "正在等待系统任务与窗口数据初始化");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            if (context == null) registrationDetail = "窗口服务启动失败：" + failure;
            WorkspaceDiagnostics.startup("system_server", context == null ? "service_failed" : "input_start_failed",
                    "error=" + failure);
            Log.e(TAG, "Native workspace initialization failed", failure);
        }
    }

    private void waitForRegistration(String stage, String detail) {
        if (!detail.equals(registrationDetail)) {
            registrationDetail = detail;
            WorkspaceDiagnostics.startup("system_server", stage, "waiting=" + detail);
        }
        main.postDelayed(register, 1_000L);
    }

    private void startInputMonitor(Context system) {
        monitor = new WorkspaceCornerInput(loader, system, main, this, platform.service);
        monitor.start();
    }

    private Object androidService() throws ReflectiveOperationException {
        return Class.forName("android.app.ActivityTaskManager", false, loader)
                .getMethod("getService").invoke(null);
    }

    private void registerLegacyCommands(Context system) {
        // Reading the app's provider can wait on its process. Keep it off the system main looper.
        HandlerThread worker = new HandlerThread("VanStep workspace commands");
        worker.start();
        try {
            Handler commandsHandler = new Handler(worker.getLooper());
            IntentFilter commands = new IntentFilter(WorkspaceWindowProtocol.LEGACY_COMMANDS);
            if (Build.VERSION.SDK_INT >= 33) {
                system.registerReceiver(this, commands, WorkspaceWindowProtocol.LEGACY_COMMAND_PERMISSION,
                        commandsHandler, Context.RECEIVER_EXPORTED);
            } else {
                system.registerReceiver(this, commands, WorkspaceWindowProtocol.LEGACY_COMMAND_PERMISSION,
                        commandsHandler);
            }
            legacyCommandsThread = worker;
        } catch (RuntimeException | LinkageError failure) {
            worker.quit();
            throw failure;
        }
    }

    @Override public void onReceive(Context receiverContext, Intent intent) {
        Context system = context;
        if (system == null || intent == null) return;
        String action = intent.getAction();
        try {
            int uid = system.getPackageManager().getPackageUid(WorkspaceWindowProtocol.APP, 0);
            if (uid == Process.SYSTEM_UID) return;
            if (Build.VERSION.SDK_INT < 34) {
                if (WorkspaceWindowProtocol.LEGACY_COMMANDS.equals(action)) receiveLegacyCommands(system, uid);
                return;
            }
            if (uid != getSentFromUid() || !WorkspaceWindowProtocol.APP.equals(getSentFromPackage())) {
                if (WorkspaceWindowProtocol.CONNECT.equals(action) && !unverifiedConnectionObserved) {
                    unverifiedConnectionObserved = true;
                    WorkspaceDiagnostics.startup("system_server", "connect_identity_unverified", "transport=broadcast");
                }
                return;
            }
            if (WorkspaceGestureBlacklist.UPDATE.equals(action)) {
                WorkspaceGestureBlacklist.applyUpdate(system, intent);
                return;
            }
            if (WorkspaceWindowProtocol.CAPTURE_TILE_TASK.equals(action)) {
                if (isOrderedBroadcast() && gesture != null && platform != null) {
                    WorkspaceLaunch.ForegroundTask task = gesture.captureForTile(system);
                    if (task != null) setResult(android.app.Activity.RESULT_OK, null, WorkspaceLaunch.encodeForegroundTask(task));
                }
                return;
            }
            if (!WorkspaceWindowProtocol.CONNECT.equals(action)) return;
            connect(intent.getExtras(), uid);
        } catch (RuntimeException | android.content.pm.PackageManager.NameNotFoundException failure) {
            Log.w(TAG, "Cannot read workspace command", failure);
        }
    }

    private void receiveLegacyCommands(Context system, int uid) {
        String authority = WorkspaceWindowProtocol.TASK_STATE_AUTHORITY;
        ProviderInfo provider = system.getPackageManager().resolveContentProvider(authority, 0);
        if (provider == null || !WorkspaceWindowProtocol.APP.equals(provider.packageName)
                || provider.applicationInfo.uid != uid) return;
        Bundle commands = system.getContentResolver().call(Uri.parse("content://" + authority),
                WorkspaceWindowProtocol.TAKE_LEGACY_COMMANDS, null, null);
        if (commands == null) return;
        main.post(() -> {
            if (context != system || closed) return;
            try {
                Bundle edits = commands.getBundle(WorkspaceWindowProtocol.LEGACY_BLACKLIST_EDITS);
                if (edits != null) {
                    for (String name : edits.keySet()) {
                        WorkspaceGestureBlacklist.applyUpdate(system, name, edits.getBoolean(name));
                    }
                }
                if (commands.containsKey(WorkspaceWindowProtocol.HOST_TASK)) connect(commands, uid);
            } catch (RuntimeException failure) {
                Log.w(TAG, "Cannot apply legacy workspace commands", failure);
            }
        });
    }

    private void connect(Bundle extras, int uid) {
        int host = WorkspaceWindowProtocol.NO_TASK;
        try {
            if (extras != null) host = extras.getInt(WorkspaceWindowProtocol.HOST_TASK, WorkspaceWindowProtocol.NO_TASK);
            IWorkspaceWindowClient callback = extras == null ? null
                    : IWorkspaceWindowClient.Stub.asInterface(extras.getBinder(WorkspaceWindowProtocol.CLIENT));
            if (host < 0 || callback == null) {
                reportConnection(host, "invalid_request", "连接参数不完整");
                return;
            }
            boolean ownsHost;
            synchronized (platform.lock) {
                ownsHost = platform.ownsHost(host, uid);
            }
            if (!ownsHost) {
                reportConnection(host, "host_unverified", "系统未确认此任务是当前工作台宿主");
                return;
            }
            WorkspaceNativeSession current = session;
            if (current == null || !current.matches(host, callback)) {
                if (!WorkspaceActivation.isEnabled(context)) {
                    reportConnection(host, "workspace_disabled", "工作台已关闭");
                    return;
                }
                if (current != null && !current.retire(false)) {
                    reportConnection(host, "previous_session_busy", "正在等待上一个工作台会话归还任务");
                    return;
                }
                current = new WorkspaceNativeSession(loader, main, platform, gesture, host, uid, callback,
                        returnedTasks, this::onClosed, windowImeInsetsHook != null,
                        isHookInstalled("inputCrop") && isHookInstalled("inputSink") && windowTouchGate != null);
                session = current;
            }
            current.connect();
            reportConnection(host, "callback_sent", "系统已发送 Binder 握手回调");
        } catch (ReflectiveOperationException | RemoteException | RuntimeException failure) {
            reportConnection(host, "connection_failed", "处理连接失败（" + failure.getClass().getSimpleName() + "）");
            Log.w(TAG, "Cannot create native workspace session", failure);
        }
    }

    private void reportConnection(int host, String stage, String detail) {
        String summary = host < 0 ? detail : "宿主任务 #" + host + " · " + detail;
        if (host == lastConnectionHost && stage.equals(lastConnectionStage) && summary.equals(connectionDetail)) return;
        lastConnectionHost = host;
        lastConnectionStage = stage;
        connectionDetail = summary;
        WorkspaceDiagnostics.startup("system_server", stage, "host=" + host);
    }

    private void onClosed(WorkspaceNativeSession closedSession) {
        if (session == closedSession) session = null;
    }

    boolean openWorkspace(int side, long downTime) {
        Context system = context;
        if (system == null || !WorkspaceActivation.isEnabled(system)
                || !WorkspaceActivation.isGestureLaunchEnabled(system)
                || (side != WorkspaceLaunch.LEFT && side != WorkspaceLaunch.RIGHT)) return false;
        WorkspaceNativeSession current = session;
        if (current == null || !current.ownsSystemNavigation()) {
            if (gesture == null || !gesture.launch(system, side)) return false;
        }
        // Retain the bottom-corner stream even when the workspace is already open.
        homeInput.claim(side, downTime);
        return true;
    }

    boolean isTextPanelFocused() {
        synchronized (platform.lock) { return platform.isTextPanelFocused(); }
    }

    String systemTouchOwnerAt(float x, float y) {
        synchronized (platform.lock) { return platform.systemTouchOwnerAt(x, y); }
    }

    boolean moveWindowCovers(float x, float y) {
        synchronized (platform.lock) {
            WorkspaceNativeSession current = session;
            return current != null && current.moveWindowCovers(x, y);
        }
    }

    boolean pinnedContentCovers(float x, float y) {
        synchronized (platform.lock) {
            WorkspaceNativeSession current = session;
            return current != null && current.pinnedContentCovers(x, y);
        }
    }

    boolean isWorkspaceActiveForHyperDrag() {
        synchronized (platform.lock) {
            WorkspaceNativeSession current = session;
            return current != null && current.isActiveForHyperDrag();
        }
    }

    WorkspaceContentCapture.Target contentAt(float x, float y) throws ReflectiveOperationException {
        if (context == null) return null;
        KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
        if (keyguard == null || keyguard.isKeyguardLocked()) return null;
        int currentUser = (int) ActivityManager.class.getMethod("getCurrentUser").invoke(null);
        if (currentUser != 0) return null;
        synchronized (platform.lock) {
            if (platform.systemTouchOwnerAt(x, y) != null) return null;
            WorkspaceContentCapture.Target foreground = platform.foregroundContent(x, y, currentUser);
            if (foreground != null && foreground.isTextPanel()) return foreground;
            WorkspaceNativeSession current = session;
            if (current != null && current.ownsContentSurface()) return current.contentAt(x, y, currentUser);
            return foreground;
        }
    }

    WorkspaceNativeSession.SideTarget sideAt(float x, float y) {
        WorkspaceNativeSession current = session;
        return current == null ? null : current.sideAt(x, y);
    }

    WorkspaceNativeSession edgeBackTarget() {
        WorkspaceNativeSession current = session;
        return current != null && current.ownsEdgeBackGesture() ? current : null;
    }

    /** Called by the hot-reload entry point, which may run off the main looper. */
    boolean close() {
        if (Looper.myLooper() == main.getLooper()) return closeOnMain();
        java.util.concurrent.FutureTask<Boolean> close = new java.util.concurrent.FutureTask<>(this::closeOnMain);
        if (!main.post(close)) return false;
        try {
            return close.get(2, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException caught) {
            Thread.currentThread().interrupt();
            close.cancel(false);
            return false;
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException caught) {
            close.cancel(false);
            Log.w(TAG, "Cannot retire native workspace for hot reload", caught);
            return false;
        }
    }

    private boolean closeOnMain() {
        if (session != null && !session.retire(true)) return false;
        hookTrials.close();
        if (context != null) context.unregisterReceiver(this);
        if (legacyCommandsThread != null) legacyCommandsThread.quit();
        if (monitor != null) monitor.close();
        context = null;
        closed = true;
        main.removeCallbacks(register);
        return true;
    }
}
