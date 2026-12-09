package com.hyper.onestep.hook;

import android.app.ActivityManager;
import android.app.ActivityManager.RunningTaskInfo;
import android.app.ActivityOptions;
import android.app.KeyguardManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Region;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Process;
import android.os.UserHandle;
import android.os.UserManager;
import android.util.Log;
import android.view.Display;
import android.view.Surface;
import android.view.SurfaceControl;
import android.view.WindowManager;

import com.hyper.onestep.feature.embedding.WorkspaceTaskFrame;
import com.hyper.onestep.feature.logging.WorkspaceDiagnostics;
import com.hyper.onestep.feature.tasks.WorkspaceTaskHistoryEntry;
import com.hyper.onestep.feature.tasks.WorkspaceRunningTask;
import com.hyper.onestep.feature.tasks.WorkspaceWindowProtocol;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.function.Predicate;

/**
 * Native WindowManager task operations. Call on system_server's main thread with {@link #lock} held.
 * The prepareSurfaces hook may call the frame and transaction methods from a locked WM traversal.
 */
final class WorkspacePlatformTasks {
    private static final ComponentName HOST =
            new ComponentName(WorkspaceWindowProtocol.APP, "com.hyper.onestep.MainActivity");
    private static final int ATTACHED_TASKS_ONLY = 0;
    private static final int RESTORE_RECENT_TASK = 2;
    private static final int FULLSCREEN = 1;
    private static final int PINNED = 2;
    private static final String SYSTEM_UI = "com.android.systemui";
    private static final String MIUI_SECURITY_CENTER = "com.miui.securitycenter";
    private static final int TYPE_STATUS_BAR = WindowManager.LayoutParams.FIRST_SYSTEM_WINDOW;
    private static final int TYPE_STATUS_BAR_ADDITIONAL = WindowManager.LayoutParams.FIRST_SYSTEM_WINDOW + 41;
    // Hidden in the public SDK; MIUI places the touchable sidebar handle in a display overlay.
    private static final int TYPE_DISPLAY_OVERLAY = WindowManager.LayoutParams.FIRST_SYSTEM_WINDOW + 26;
    private static final int HYPEROS_STATUS_BAR_TASK_LAYER = Integer.MAX_VALUE - 11;
    private static final int WORKSPACE_STATUS_BAR_LAYER = 100;
    private static final String REASON = "OneStep workspace";

    final Object service;
    final Object lock;
    private final Object root;
    private final Context context;
    private final Method taskById;
    private final Method displayById;
    private final Method findTask;
    private final Method focusedRoot;
    private final Field focusedApp;
    private final Field focusedWindow;
    private final Method activityTask;
    private final Field windowActivity;
    private final Method activityMainWindow;
    private final Method findWindow;
    private final Method windowVisible;
    private final Method windowVisibleBounds;
    private final Method windowSecure;
    private ToolsLayer promotedDockPreview;
    private final Method canCaptureSnapshot;
    private final Method shouldUseAppThemeSnapshot;
    private final Method windowFrame;
    private Method touchableWindowAt;
    private final Method displayPolicy;
    private final Method notificationShade;
    private final Field windowAttributes;
    private final Method imeContainer;
    private final Field imeWindow;
    private final Method windowTouchableRegion;
    private final Field imeLayeringTarget;
    private final Method imeInputTarget;
    private final Method imeTargetWindow;
    private final Field imeSurfaceParent;
    private final Method imeContainerOrganized;
    private final Method relativeDisplayRotation;
    private final Field magnificationSpec;
    private final Field imeContentInsets;
    private final WorkspaceImeInsets imeInsets;
    private WindowImePlacement windowImePlacement;
    private final Region windowHitRegion = new Region();
    private final Rect visibleWindowBounds = new Rect();
    private final Method activityUid;
    private final Field activityUser;
    private final Method topActivity;
    private final Method findMainWindowWithoutStarting;
    private final Method isWindowDrawn;
    private final Method activityOrientation;
    private final Method rootActivity;
    private final Field activityComponent;
    private final Method deliverHomeIntent;
    private final Method taskInfo;
    private final Field infoUser;
    private final Field infoDisplay;
    private final Method containsLaunchCookie;
    private final Method standard;
    private final Method home;
    private final Method rootTask;
    private final Method getRootTask;
    private final Method childCount;
    private final Method childAt;
    private final Method positionChildAt;
    private final Method leafTask;
    private final Field organizerCreated;
    private final Method attached;
    private final Method displayContent;
    private final Method parent;
    private final Method bounds;
    private final Method forceTranslucent;
    private final Method setForceTranslucent;
    private final Map<Object, Boolean> legacyTranslucent = new IdentityHashMap<>();
    private final Method mode;
    private final Method moveFocusableActivityToTop;
    private final Method removeTask;
    private final Method moveToBack;
    private final Method deferLayout;
    private final Method continueLayout;
    private final Method ensureActivitiesVisible;
    private final Method resumeFocusedTasks;
    private final Method launchMode;
    private final Method launchCookie;
    private final Method launchTaskId;
    private final Method surface;
    private final Method animationLeash;
    private final Field surfaceAnimator;
    private final Field animatorLeash;
    private final Field lastSurfaceShowing;
    private final Method taskSurfaceVisible;
    private final Method forceHidden;
    private final Method relativePosition;
    private final Method syncTransaction;
    private final Method scheduleAnimation;
    private final TaskLayers taskLayers;
    private final Method taskStatusBarParent;
    private final StatusBarAssociation statusBarAssociation;
    private final InputCropController inputCrops;
    private final TaskRotation taskRotation;
    private final TaskViewport taskViewport;
    private final TaskSurfaceSize taskSurfaceSize;
    private final Map<Object, RotatedActivity> rotatedActivities = new IdentityHashMap<>();
    private Object finishingRotationTask;
    private final Point position = new Point();
    private final Map<Object, FrameState> frames = new IdentityHashMap<>();
    private final Map<Object, SurfaceControl> sinkCrops = new WeakHashMap<>();
    private ToolsLayer promotedTools;
    private ToolsLayer promotedDock;
    private ToolsLayer promotedDropTarget;
    private ToolsLayer promotedMoveWindow;
    private ToolsLayer promotedTextPanel;
    private final Map<Object, StatusBarLayer> statusBarLayers = new IdentityHashMap<>();

    private static final class FrameState {
        final SurfaceControl surface;
        boolean withheld;
        boolean transformed;
        boolean holdingWorkspaceLeashFrame;
        float lastPresentedScale;
        final Rect lastPresentedSource = new Rect();
        int workspaceTokenTurn;
        String rotationDiagnostic;
        String renderRoute;
        float pinnedContentAspectRatio;
        boolean layered;
        boolean cropped;
        boolean dockViewportClipped;
        SurfaceControl inputCrop;
        final Rect inputFrame = new Rect();

        FrameState(SurfaceControl surface) {
            this.surface = surface;
        }
    }

    private record Presentation(Object root, Object layerAnchor, boolean wasForceTranslucent) {}

    private record ToolsLayer(Object window, SurfaceControl surface) {}

    private record WindowImePlacement(Object display, Object container, SurfaceControl surface,
                                      Rect logicalBounds, float x, float y, float scale,
                                      Rect crop, WorkspaceImeInsets.Placement insets) {
        boolean moved() { return insets != null; }
    }

    private record StatusBarAssociation(Method animation, Field controller, Field associatedTask) {
        static StatusBarAssociation resolve(ClassLoader loader) {
            try {
                Class<?> stub = Class.forName("com.android.server.wm.BarFollowAnimationStub", false, loader);
                Class<?> impl = Class.forName("com.android.server.wm.BarFollowAnimationImpl", false, loader);
                Field controller = field(impl, "mStatusBarController");
                return new StatusBarAssociation(method(stub, "getInstance"), controller,
                        field(controller.getType(), "mAssociatedTask"));
            } catch (ReflectiveOperationException | LinkageError unavailable) {
                return null;
            }
        }

        Object task() {
            Object instance = call(animation, null);
            Object barController = controller.getDeclaringClass().isInstance(instance)
                    ? read(controller, instance) : null;
            return barController == null ? null : read(associatedTask, barController);
        }
    }

    private record StatusBarLayer(SurfaceControl surface, SurfaceControl taskSurface,
                                  SurfaceControl anchor, SurfaceControl destination) {
        void restore(SurfaceControl.Transaction transaction) {
            if (!surface.isValid()) return;
            transaction.reparent(surface, taskSurface.isValid() ? taskSurface : null)
                    .setLayer(surface, HYPEROS_STATUS_BAR_TASK_LAYER);
        }
    }

    /** The leaf owns focus, and the root carries the surface transform. */
    record Task(Object container, int id, int userId, Rect canvas, Presentation presentation, boolean home) {
        Task {
            canvas = new Rect(canvas);
        }

        @Override public Rect canvas() { return new Rect(canvas); }

        Object surfaceContainer() { return presentation.root; }
    }

    static final class InitializationPending extends ReflectiveOperationException {
        InitializationPending(String detail) {
            super(detail);
        }
    }

    WorkspacePlatformTasks(ClassLoader loader, boolean routesTaskOrientation, TaskViewport taskViewport,
                           WorkspaceImeInsets imeInsets)
            throws ReflectiveOperationException {
        this.taskViewport = taskViewport;
        Log.i(WorkspaceSystemTaskEngine.TAG, "Workspace rotation renderer: role-orientation-v3");
        Class<?> atms = Class.forName("com.android.server.wm.ActivityTaskManagerService", false, loader);
        Class<?> roots = Class.forName("com.android.server.wm.RootWindowContainer", false, loader);
        Class<?> display = Class.forName("com.android.server.wm.DisplayContent", false, loader);
        Class<?> containers = Class.forName("com.android.server.wm.WindowContainer", false, loader);
        Class<?> configurations = Class.forName("com.android.server.wm.ConfigurationContainer", false, loader);
        Class<?> tasks = Class.forName("com.android.server.wm.Task", false, loader);
        Class<?> fragment = WorkspacePlatformMethods.taskFragmentOrTask(tasks);
        taskSurfaceSize = TaskSurfaceSize.resolve(tasks, fragment);
        Class<?> activities = Class.forName("com.android.server.wm.ActivityRecord", false, loader);
        Class<?> info = RunningTaskInfo.class.getSuperclass();
        service = Class.forName("android.app.ActivityTaskManager", false, loader)
                .getMethod("getService").invoke(null);
        if (!atms.isInstance(service)) {
            throw new ReflectiveOperationException("Local ActivityTaskManagerService is unavailable");
        }
        lock = field(atms, "mGlobalLock").get(service);
        root = field(atms, "mRootWindowContainer").get(service);
        context = (Context) field(atms, "mContext").get(service);
        if (lock == null || root == null || context == null) {
            throw new InitializationPending("ActivityTaskManagerService is not initialized");
        }

        taskById = method(roots, "anyTaskForId", int.class, int.class);
        displayById = method(roots, "getDisplayContent", int.class);
        findTask = method(containers, "getTask", Predicate.class, boolean.class);
        focusedRoot = method(display, "getFocusedRootTask");
        focusedApp = field(display, "mFocusedApp");
        focusedWindow = field(display, "mCurrentFocus");
        activityTask = method(activities, "getTask");
        Class<?> windows = Class.forName("com.android.server.wm.WindowState", false, loader);
        windowActivity = field(windows, "mActivityRecord");
        activityMainWindow = method(activities, "findMainWindow");
        findWindow = method(containers, "getWindow", Predicate.class);
        windowVisible = method(windows, "isVisible");
        windowVisibleBounds = optionalMethod(windows, "getVisibleBounds", Rect.class);
        windowSecure = optionalMethod(windows, "isSecureLocked");
        canCaptureSnapshot = optionalMethod(activities, "canCaptureSnapshot");
        shouldUseAppThemeSnapshot = canCaptureSnapshot == null
                ? optionalMethod(activities, "shouldUseAppThemeSnapshot") : null;
        windowFrame = method(windows, "getFrame");
        try {
            touchableWindowAt = method(display, "getTouchableWinAtPointLocked", float.class, float.class);
        } catch (NoSuchMethodException unavailable) {
            Log.w(WorkspaceSystemTaskEngine.TAG, "Window hit-testing unavailable for HyperDrag");
        }
        displayPolicy = optionalMethod(display, "getDisplayPolicy");
        notificationShade = displayPolicy == null ? null
                : optionalMethod(displayPolicy.getReturnType(), "getNotificationShade");
        windowAttributes = field(windows, "mAttrs");
        imeContainer = optionalMethod(display, "getImeContainer");
        imeWindow = optionalField(display, "mInputMethodWindow");
        windowTouchableRegion = optionalMethod(windows, "getTouchableRegion", Region.class);
        imeLayeringTarget = optionalField(display, "mImeLayeringTarget");
        imeInputTarget = optionalMethod(display, "getImeInputTarget");
        imeTargetWindow = imeInputTarget == null ? null : optionalMethod(imeInputTarget.getReturnType(), "getWindowState");
        imeSurfaceParent = optionalField(display, "mInputMethodSurfaceParent");
        imeContainerOrganized = imeContainer == null ? null
                : optionalMethod(imeContainer.getReturnType(), "isOrganized");
        relativeDisplayRotation = optionalMethod(containers, "getRelativeDisplayRotation");
        magnificationSpec = optionalField(display, "mMagnificationSpec");
        imeContentInsets = optionalField(windows, "mGivenContentInsets");
        this.imeInsets = imeInsets;
        WorkspaceDiagnostics.info("ime_touch", "region=" + windowTouchableRegion
                + " container=" + (imeContainer != null) + " window=" + (imeWindow != null)
                + " windowHitTest=" + (touchableWindowAt != null));
        activityUid = method(activities, "getUid");
        activityUser = optionalField(activities, "mUserId");
        topActivity = method(tasks, "topRunningActivityLocked");
        findMainWindowWithoutStarting = optionalMethod(activities, "findMainWindow", boolean.class);
        isWindowDrawn = optionalMethod(windows, "isDrawn");
        Method orientation = optionalMethod(activities, "getOverrideOrientation");
        activityOrientation = orientation != null ? orientation : optionalMethod(activities, "getRequestedOrientation");
        rootActivity = method(tasks, "getRootActivity");
        activityComponent = field(activities, "mActivityComponent");
        deliverHomeIntent = resolveHomeIntentDelivery(activities);
        taskInfo = method(tasks, "getTaskInfo");
        infoUser = field(info, "userId");
        infoDisplay = field(info, "displayId");
        containsLaunchCookie = method(info, "containsLaunchCookie", IBinder.class);
        standard = method(configurations, "isActivityTypeStandard");
        home = method(configurations, "isActivityTypeHome");
        rootTask = method(tasks, "isRootTask");
        getRootTask = method(fragment, "getRootTask");
        childCount = method(containers, "getChildCount");
        childAt = method(containers, "getChildAt", int.class);
        positionChildAt = method(containers, "positionChildAt", int.class, containers, boolean.class);
        leafTask = method(tasks, "isLeafTask");
        organizerCreated = field(fragment, "mCreatedByOrganizer");
        attached = method(containers, "isAttached");
        displayContent = method(containers, "getDisplayContent");
        parent = method(containers, "getParent");
        bounds = method(containers, "getBounds");
        Method getTranslucent;
        Method setTranslucent;
        try {
            getTranslucent = method(tasks, "isForceTranslucent");
            setTranslucent = method(tasks, "setForceTranslucent", boolean.class);
        } catch (NoSuchMethodException unavailable) {
            getTranslucent = null;
            setTranslucent = null;
        }
        forceTranslucent = getTranslucent;
        setForceTranslucent = setTranslucent;
        mode = method(configurations, "getWindowingMode");
        moveFocusableActivityToTop = method(activities, "moveFocusableActivityToTop", String.class);
        removeTask = method(atms, "removeTask", int.class);
        moveToBack = method(tasks, "moveToBack", String.class, tasks);
        deferLayout = method(atms, "deferWindowLayout");
        continueLayout = method(atms, "continueWindowLayout");
        ensureActivitiesVisible = WorkspacePlatformMethods.first(roots, new String[]{"ensureActivitiesVisible"},
                new Class<?>[]{}, new Class<?>[]{activities, int.class, boolean.class});
        resumeFocusedTasks = method(roots, "resumeFocusedTasksTopActivities");
        launchMode = method(ActivityOptions.class, "setLaunchWindowingMode", int.class);
        launchCookie = method(ActivityOptions.class, "setLaunchCookie", IBinder.class);
        launchTaskId = method(ActivityOptions.class, "setLaunchTaskId", int.class);
        surface = method(containers, "getSurfaceControl");
        Method getLeash;
        Field animator = null;
        Field leash = null;
        try {
            getLeash = method(containers, "getAnimationLeash");
        } catch (NoSuchMethodException unavailable) {
            getLeash = null;
            animator = field(containers, "mSurfaceAnimator");
            leash = field(animator.getType(), "mLeash");
        }
        animationLeash = getLeash;
        surfaceAnimator = animator;
        animatorLeash = leash;
        Field showing;
        try {
            showing = field(tasks, "mLastSurfaceShowing");
        } catch (NoSuchFieldException unavailable) {
            showing = null;
        }
        lastSurfaceShowing = showing;
        // Android 17 computes visibility when the animator requests it, without a cached surface flag.
        taskSurfaceVisible = showing == null
                && optionalMethod(tasks, "updateSurfaceVisibility", SurfaceControl.Transaction.class) != null
                ? method(tasks, "isVisible") : null;
        forceHidden = method(fragment, "isForceHidden");
        relativePosition = method(containers, "getRelativePosition", Point.class);
        syncTransaction = method(containers, "getSyncTransaction");
        scheduleAnimation = method(containers, "scheduleAnimation");
        taskLayers = TaskLayers.resolve(containers);
        Method statusBarParent;
        try {
            statusBarParent = method(tasks, "getStatusBarParent");
        } catch (NoSuchMethodException absentOnAosp) {
            statusBarParent = null;
        }
        taskStatusBarParent = statusBarParent;
        statusBarAssociation = statusBarParent == null ? null : StatusBarAssociation.resolve(loader);
        inputCrops = InputCropController.resolve(loader, display);
        taskRotation = routesTaskOrientation && activityOrientation != null
                ? TaskRotation.resolve(loader, display, containers, activities, activityOrientation) : null;
        WorkspaceDiagnostics.info("task_platform", "taskBase=" + fragment.getSimpleName()
                + " ensureVisibleArgs=" + ensureActivitiesVisible.getParameterCount()
                + " animationLeash=" + (animationLeash == null ? "field" : "method")
                + " surfaceSize=" + (taskSurfaceSize != null) + " taskLayers=" + (taskLayers != null)
                + " statusBarParent=" + (taskStatusBarParent != null)
                + " statusBarAssociation=" + (statusBarAssociation != null)
                + " inputCrop=" + (inputCrops != null) + " localRotation=" + (taskRotation != null));
        WorkspaceDiagnostics.info("framework_method", "ensureVisible=" + ensureActivitiesVisible
                + " backTask=" + moveToBack + " statusBarParent=" + taskStatusBarParent);
    }

    Context context() { return context; }

    boolean ownsHost(int id, int uid) {
        Object container = lookup(id);
        if (container == null) return false;
        RunningTaskInfo info = call(taskInfo, container);
        if (!info.isRunning || (int) read(infoDisplay, info) != Display.DEFAULT_DISPLAY) return false;
        Object activity = workspaceHostActivity(container);
        return activity != null && (int) call(activityUid, activity) == uid;
    }

    Task adopt(int taskId, ComponentName expected, int userId, boolean fromHome, int hostTaskId) {
        Object container = lookup(taskId);
        if (!canManage(container, fromHome) || (int) call(mode, container) != FULLSCREEN
                || !matches(call(taskInfo, container), expected, userId)) return null;
        Object windowRoot = fromHome ? call(getRootTask, container) : container;
        if (windowRoot != container && !isSingleLeafHomeRoot(windowRoot, container)) return null;
        Presentation presentation = presentationFor(hostTaskId, windowRoot);
        if (presentation == null) return null;
        Rect canvas = call(bounds, windowRoot);
        if (canvas.isEmpty() || !hasSurface(windowRoot)) return null;
        return new Task(container, taskId, userId, canvas, presentation, fromHome);
    }

    Task adoptLaunchedActivity(Object container, int hostTaskId) {
        return adoptLaunchedActivity(container, hostTaskId, null);
    }

    Task adoptLaunchedActivity(Object container, int hostTaskId, Integer expectedUser) {
        if (!canManage(container, false)) return null;
        RunningTaskInfo info = call(taskInfo, container);
        if (info.topActivity == null || WorkspaceWindowProtocol.APP.equals(info.topActivity.getPackageName())) {
            return null;
        }
        int userId = (int) read(infoUser, info);
        if (expectedUser != null && userId != expectedUser) return null;
        return adopt(info.taskId, info.topActivity, userId, false, hostTaskId);
    }

    Task adoptRecentTask(int taskId, int hostTaskId) {
        // Restore a detached task behind the visible roots. Its first foreground resume is in its slot.
        Object task = call(taskById, root, taskId, RESTORE_RECENT_TASK);
        return adoptLaunchedActivity(task, hostTaskId);
    }

    private Presentation presentationFor(int hostTaskId, Object windowRoot) {
        if (taskLayers == null) return null;
        Object hostTask = lookup(hostTaskId);
        Object hostRoot = hostTask == null ? null : call(getRootTask, hostTask);
        if (hostRoot == null || hostRoot == windowRoot || !onDefaultDisplay(hostRoot)
                || !hasSurface(hostRoot)) return null;
        return new Presentation(windowRoot, hostRoot,
                forceTranslucent != null && (boolean) call(forceTranslucent, windowRoot));
    }

    private boolean hasSurface(Object container) {
        SurfaceControl target = call(surface, container);
        return target != null && target.isValid();
    }

    void present(Task task) {
        if (stagePresentation(task)) refreshActivityVisibility();
    }

    boolean stagePresentation(Task task) {
        if (!task.presentation.wasForceTranslucent) {
            // WM evaluates the unscaled task bounds. Keep lower tasks eligible for drawing.
            setTaskTranslucent(task.surfaceContainer(), true);
            return true;
        }
        return false;
    }

    boolean isLegacyTranslucent(Object task) {
        return Thread.holdsLock(lock) && legacyTranslucent.containsKey(task);
    }

    private void setTaskTranslucent(Object task, boolean translucent) {
        if (setForceTranslucent != null) {
            call(setForceTranslucent, task, translucent);
        } else if (translucent) {
            legacyTranslucent.put(task, true);
        } else {
            legacyTranslucent.remove(task);
        }
    }

    void refreshActivityVisibility() {
        if (ensureActivitiesVisible.getParameterCount() == 0) call(ensureActivitiesVisible, root);
        else call(ensureActivitiesVisible, root, null, 0, false);
    }

    private boolean isSingleLeafHomeRoot(Object windowRoot, Object leaf) {
        return windowRoot != null && call(parent, leaf) == windowRoot
                && (int) call(childCount, windowRoot) == 1 && (boolean) call(home, windowRoot)
                && !(boolean) read(organizerCreated, windowRoot);
    }

    void launch(PendingIntent intent, IBinder cookie) {
        Objects.requireNonNull(intent, "intent");
        Objects.requireNonNull(cookie, "cookie");
        if (!intent.isActivity() || defaultDisplay() == null) {
            throw new IllegalArgumentException("An activity PendingIntent on the default display is required");
        }
        // Keep the task on the native display so WindowManager still owns its app configuration.
        ActivityOptions options = ActivityOptions.makeCustomAnimation(context, 0, 0)
                .setLaunchDisplayId(Display.DEFAULT_DISPLAY);
        call(launchMode, options, FULLSCREEN);
        call(launchCookie, options, cookie);
        sendActivity(intent, options);
    }

    void launchInTask(Task task, PendingIntent intent) {
        ActivityOptions options = ActivityOptions.makeCustomAnimation(context, 0, 0)
                .setLaunchDisplayId(Display.DEFAULT_DISPLAY);
        call(launchTaskId, options, task.id());
        sendActivity(intent, options);
    }

    private void sendActivity(PendingIntent intent, ActivityOptions options) {
        try {
            intent.send(context, 0, null, null, null, null, options.toBundle());
        } catch (PendingIntent.CanceledException e) {
            throw new IllegalStateException("Workspace launch was canceled", e);
        }
    }

    Task findHome(ComponentName expected, int userId, int hostTaskId) {
        Object display = defaultDisplay();
        if (display == null) return null;
        Predicate<Object> isHome = candidate -> {
            if (!canManage(candidate, true)) return false;
            RunningTaskInfo info = call(taskInfo, candidate);
            return info.topActivity != null && (int) read(infoUser, info) == userId
                    && (expected == null || expected.equals(info.baseActivity) || expected.equals(info.topActivity));
        };
        Object container = call(findTask, display, isHome, true);
        if (container == null) return null;
        RunningTaskInfo info = call(taskInfo, container);
        return adopt(info.taskId, info.topActivity, userId, true, hostTaskId);
    }

    Task findLaunched(IBinder cookie, ComponentName expected, int userId, int hostTaskId) {
        Object display = defaultDisplay();
        if (display == null || cookie == null) return null;
        Predicate<Object> launched = container -> hasLaunchCookie(container, cookie, expected, userId);
        Object container = call(findTask, display, launched, true);
        if (container == null) return null;
        RunningTaskInfo info = call(taskInfo, container);
        return info.taskId == hostTaskId ? null : adopt(info.taskId, info.topActivity, userId, false, hostTaskId);
    }

    boolean hasLaunchCookie(Object container, IBinder cookie, ComponentName expected, int userId) {
        RunningTaskInfo info = requestedLaunchInfo(container, expected, userId);
        return info != null && (boolean) call(containsLaunchCookie, info, cookie);
    }

    Task adoptRequestedLaunch(Object container, ComponentName expected, int userId, int hostTaskId) {
        RunningTaskInfo info = requestedLaunchInfo(container, expected, userId);
        return info == null ? null : adopt(info.taskId, info.topActivity, userId, false, hostTaskId);
    }

    private RunningTaskInfo requestedLaunchInfo(Object container, ComponentName expected, int userId) {
        if (expected == null || !canManage(container, false)) return null;
        RunningTaskInfo info = call(taskInfo, container);
        if (!info.isRunning || info.topActivity == null || (int) read(infoUser, info) != userId) return null;
        String packageName = expected.getPackageName();
        // Follow splash pages and redirects within the requested task, excluding system intermediaries.
        return packageName.equals(info.topActivity.getPackageName())
                || (info.baseActivity != null && packageName.equals(info.baseActivity.getPackageName())) ? info : null;
    }

    enum LaunchPrompt { SECURITY_CONFIRMATION, XSPACE_CHOOSER }

    LaunchPrompt launchPrompt(Object activity, Intent launch, ComponentName expected) {
        if (expected == null || launch == null || (int) call(activityUid, activity) != Process.SYSTEM_UID) return null;
        ComponentName component = (ComponentName) read(activityComponent, activity);
        if (component == null) return null;
        LaunchPrompt prompt;
        String originalIntentKey;
        if ("android.app.action.CHECK_ALLOW_START_ACTIVITY".equals(launch.getAction())
                && "com.miui.securitycenter".equals(component.getPackageName())
                && "com.miui.wakepath.ui.ConfirmStartActivity".equals(component.getClassName())) {
            prompt = LaunchPrompt.SECURITY_CONFIRMATION;
            originalIntentKey = Intent.EXTRA_INTENT;
        } else if ("miui.intent.action.ACTION_XSPACE_RESOLVER_ACTIVITY_FROM_CORE".equals(launch.getAction())
                && "com.miui.securitycore".equals(component.getPackageName())
                && "com.miui.xspace.ui.activity.XSpaceResolveActivity".equals(component.getClassName())) {
            prompt = LaunchPrompt.XSPACE_CHOOSER;
            originalIntentKey = "android.intent.extra.xspace_resolver_activity_original_intent";
        } else {
            return null;
        }
        Object original = launch.getParcelableExtra(originalIntentKey);
        return original instanceof Intent intent && expected.equals(intent.getComponent()) ? prompt : null;
    }

    int requestedActivityUser(Object activity, Intent launch, ComponentName expected) {
        if (activityUser == null || expected == null) return -1;
        ComponentName resolved = (ComponentName) read(activityComponent, activity);
        if (expected.equals(resolved) || (launch != null && expected.equals(launch.getComponent())
                && resolved != null && expected.getPackageName().equals(resolved.getPackageName()))) {
            return (int) read(activityUser, activity);
        }
        return -1;
    }

    Object activityTask(Object activity) {
        return activity == null ? null : call(activityTask, activity);
    }

    @SuppressWarnings("deprecation")
    List<WorkspaceRunningTask> runningTasks(int userId) throws ReflectiveOperationException {
        List<RunningTaskInfo> running = profileRunningTasks(userId);
        if (running == null) return null;
        List<WorkspaceRunningTask> result = new ArrayList<>(running.size());
        for (RunningTaskInfo task : running) {
            WorkspaceRunningTask item = new WorkspaceRunningTask();
            item.userId = (int) read(infoUser, task);
            item.taskId = task.taskId;
            item.launchComponent = task.baseIntent == null ? null : task.baseIntent.getComponent();
            item.baseComponent = task.baseActivity;
            item.topComponent = task.topActivity;
            result.add(item);
        }
        return result;
    }

    @SuppressWarnings("deprecation")
    private List<RunningTaskInfo> profileRunningTasks(int userId) throws ReflectiveOperationException {
        Context userContext = userId == Process.myUserHandle().hashCode() ? context
                : (Context) method(Context.class, "createContextAsUser", UserHandle.class, int.class)
                        .invoke(context, userHandle(userId), 0);
        UserManager users = userContext.getSystemService(UserManager.class);
        ActivityManager manager = userContext.getSystemService(ActivityManager.class);
        if (manager == null) return null;
        List<RunningTaskInfo> running = manager.getRunningTasks(WorkspaceWindowProtocol.MAX_RUNNING_TASKS);
        if (running == null) return null;

        List<UserHandle> profiles = users == null ? List.of() : users.getUserProfiles();
        List<RunningTaskInfo> result = new ArrayList<>(running.size());
        for (RunningTaskInfo task : running) {
            if (task == null || !task.isRunning || task.topActivity == null) continue;
            int taskUser = (int) read(infoUser, task);
            if (taskUser == userId || profiles.contains(userHandle(taskUser))) result.add(task);
        }
        return result;
    }

    List<WorkspaceRunningTask> dockRunningTasks(int ownerUser) throws ReflectiveOperationException {
        Context userContext = ownerUser == Process.myUserHandle().hashCode() ? context
                : (Context) method(Context.class, "createContextAsUser", UserHandle.class, int.class)
                        .invoke(context, userHandle(ownerUser), 0);
        UserManager users = userContext.getSystemService(UserManager.class);
        List<UserHandle> profiles = users == null ? List.of() : users.getUserProfiles();
        List<Integer> allowedUsers = new ArrayList<>(profiles.size() + 1);
        allowedUsers.add(ownerUser);
        for (UserHandle profile : profiles) allowedUsers.add(profile.hashCode());
        List<WorkspaceRunningTask> result = new ArrayList<>();
        synchronized (lock) {
            Object display = defaultDisplay();
            if (display == null) return result;
            call(findTask, display, (Predicate<Object>) task -> {
                if (!isRegularDockTask(task)) return false;
                RunningTaskInfo info = call(taskInfo, task);
                ComponentName launch = info.baseIntent == null ? null : info.baseIntent.getComponent();
                ComponentName owner = launch != null ? launch : info.baseActivity;
                if (owner == null || info.topActivity == null) return false;
                String pkg = owner.getPackageName();
                if (WorkspaceWindowProtocol.APP.equals(pkg) || "android".equals(pkg)
                        || "com.android.systemui".equals(pkg)) return false;
                int taskUser = (int) read(infoUser, info);
                if (!allowedUsers.contains(taskUser)) return false;
                WorkspaceRunningTask item = new WorkspaceRunningTask();
                item.taskId = info.taskId;
                item.userId = taskUser;
                item.launchComponent = launch;
                item.baseComponent = sameDockPackage(info.baseActivity, pkg);
                item.topComponent = sameDockPackage(info.topActivity, pkg);
                result.add(item);
                return false;
            }, true);
        }
        return result;
    }

    private static ComponentName sameDockPackage(ComponentName component, String pkg) {
        return component != null && pkg.equals(component.getPackageName()) ? component : null;
    }

    private boolean isRegularDockTask(Object task) {
        return task != null && (boolean) call(attached, task) && onDefaultDisplay(task)
                && (boolean) call(standard, task) && (boolean) call(leafTask, task)
                && !(boolean) read(organizerCreated, task) && (int) call(mode, task) != PINNED;
    }

    boolean canDismissDockProfile(int ownerUser, int appUser) throws ReflectiveOperationException {
        if (ownerUser == appUser) return true;
        Context userContext = ownerUser == Process.myUserHandle().hashCode() ? context
                : (Context) method(Context.class, "createContextAsUser", UserHandle.class, int.class)
                        .invoke(context, userHandle(ownerUser), 0);
        UserManager users = userContext.getSystemService(UserManager.class);
        return users != null && users.getUserProfiles().contains(userHandle(appUser));
    }

    boolean dockSnapshotAllowed(int taskId, int userId, String packageName, int hostId) {
        if (taskId < 0 || windowSecure == null) return false;
        Object task = lookup(taskId);
        if (dockTaskInfo(task, userId, packageName, hostId) == null) return false;
        Object activity = call(topActivity, task);
        if (activity == null || !allowsContentSnapshot(activity)) return false;
        Predicate<Object> protectedWindow = window -> {
            WindowManager.LayoutParams attrs = (WindowManager.LayoutParams) read(windowAttributes, window);
            return attrs != null && (attrs.flags & WindowManager.LayoutParams.FLAG_SECURE) != 0
                    || (boolean) call(windowSecure, window);
        };
        return call(findWindow, task, protectedWindow) == null;
    }

    HardwareBuffer captureDockPreview(int taskId) throws ReflectiveOperationException {
        // Use the platform snapshot policy; never request capture of protected/secure layers.
        Method cache = optionalMethod(service.getClass(), "getTaskSnapshot",
                int.class, boolean.class, boolean.class);
        Object snapshot = cache == null ? null : cache.invoke(service, taskId, true, false);
        if (snapshot == null) {
            Method capture = WorkspacePlatformMethods.first(service.getClass(), new String[]{"takeTaskSnapshot"},
                    new Class<?>[]{int.class, boolean.class}, new Class<?>[]{int.class});
            snapshot = capture.getParameterCount() == 2
                    ? capture.invoke(service, taskId, false) : capture.invoke(service, taskId);
        }
        if (snapshot == null || !(boolean) snapshot.getClass().getMethod("isRealSnapshot").invoke(snapshot)) return null;
        return (HardwareBuffer) snapshot.getClass().getMethod("getHardwareBuffer").invoke(snapshot);
    }

    int resolveDockTask(int appUser, ComponentName app, int preferredId, int hostId) {
        if (preferredId >= 0) {
            return dockTaskInfo(lookup(preferredId), appUser, app.getPackageName(), hostId) != null
                    ? preferredId : -1;
        }
        Object display = defaultDisplay();
        if (display == null) return -1;
        int[] exact = {-1};
        List<Integer> packageMatches = new ArrayList<>();
        call(findTask, display, (Predicate<Object>) candidate -> {
            RunningTaskInfo info = dockTaskInfo(candidate, appUser, app.getPackageName(), hostId);
            if (info == null) return false;
            ComponentName launch = info.baseIntent == null ? null : info.baseIntent.getComponent();
            if (app.equals(launch) || app.equals(info.baseActivity) || app.equals(info.topActivity)) {
                exact[0] = info.taskId;
                return true; // Display order: the topmost exact match wins.
            }
            packageMatches.add(info.taskId);
            return false;
        }, true);
        return exact[0] >= 0 ? exact[0] : packageMatches.size() == 1 ? packageMatches.get(0) : -1;
    }

    private RunningTaskInfo dockTaskInfo(Object task, int appUser, String packageName, int hostId) {
        if (!isRegularDockTask(task)) return null;
        RunningTaskInfo info = call(taskInfo, task);
        ComponentName launch = info.baseIntent == null ? null : info.baseIntent.getComponent();
        ComponentName owner = launch != null ? launch : info.baseActivity;
        // Parked surfaces can be absent from getRunningTasks, but their live task still exists.
        if (info.taskId == hostId || info.topActivity == null || owner == null
                || !packageName.equals(owner.getPackageName()) || (int) read(infoUser, info) != appUser) return null;
        return info;
    }

    boolean removeDockTaskWithoutKilling(int taskId, int appUser, String packageName, int hostId,
                                        boolean forceStop) throws ReflectiveOperationException {
        if (dockTaskInfo(lookup(taskId), appUser, packageName, hostId) == null) return false;
        if (forceStop) {
            Task desktop = findHome(null, appUser, hostId);
            if (desktop != null) {
                RunningTaskInfo desktopInfo = call(taskInfo, desktop.container());
                if ((desktopInfo.baseActivity != null && packageName.equals(desktopInfo.baseActivity.getPackageName()))
                        || (desktopInfo.topActivity != null && packageName.equals(desktopInfo.topActivity.getPackageName()))) {
                    return false;
                }
            }
        }
        Object supervisor = field(service.getClass(), "mTaskSupervisor").get(service);
        Class<?> type = supervisor.getClass();
        Method remove = optionalMethod(type, "removeTaskById", int.class, boolean.class, boolean.class,
                String.class);
        if (remove != null) return (boolean) call(remove, supervisor, taskId, false, true, "vanstep-dock");
        remove = optionalMethod(type, "removeTaskById", int.class, boolean.class, boolean.class,
                String.class, int.class, int.class);
        if (remove == null) throw new NoSuchMethodException("ActivityTaskSupervisor.removeTaskById");
        return (boolean) call(remove, supervisor, taskId, false, true, "vanstep-dock",
                Process.SYSTEM_UID, Process.myPid());
    }

    void forceStopDockApp(String packageName, int appUser) throws ReflectiveOperationException {
        Object manager = method(ActivityManager.class, "getService").invoke(null);
        Class<?> iface = Class.forName("android.app.IActivityManager");
        method(iface, "forceStopPackage", String.class, int.class).invoke(manager, packageName, appUser);
    }

    private RunningTaskInfo returnedTaskInfo(Task previous) {
        if (!isAttached(previous) || lookup(previous.id()) != previous.container()) return null;
        RunningTaskInfo info = call(taskInfo, previous.container());
        return info.isRunning && info.topActivity != null && info.taskId == previous.id()
                && previous.userId() == (int) read(infoUser, info)
                && (int) read(infoDisplay, info) == Display.DEFAULT_DISPLAY ? info : null;
    }

    WorkspaceTaskHistoryEntry describeReturnedTask(Task previous, int position)
            throws ReflectiveOperationException {
        RunningTaskInfo info = returnedTaskInfo(previous);
        if (info == null) return null;
        WorkspaceTaskHistoryEntry entry = new WorkspaceTaskHistoryEntry();
        entry.position = position;
        entry.taskId = info.taskId;
        entry.component = info.topActivity;
        entry.user = userHandle((int) read(infoUser, info));
        return entry;
    }

    Task reattach(Task previous, int hostTaskId) {
        Object focused = focusedTask();
        if (focused == previous.container() || focused == previous.surfaceContainer()) return null;
        RunningTaskInfo info = returnedTaskInfo(previous);
        return info == null ? null : adopt(info.taskId, info.topActivity,
                (int) read(infoUser, info), false, hostTaskId);
    }

    static UserHandle userHandle(int userId) throws ReflectiveOperationException {
        return (UserHandle) UserHandle.class.getMethod("of", int.class).invoke(null, userId);
    }

    PendingIntent desktopLaunchIntent(ComponentName component, UserHandle user, int requestCode)
            throws ReflectiveOperationException {
        Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(component)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Method forUser = PendingIntent.class.getDeclaredMethod("getActivityAsUser", Context.class,
                int.class, Intent.class, int.class, Bundle.class, UserHandle.class);
        forUser.setAccessible(true);
        return call(forUser, null, context, requestCode, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_ONE_SHOT, null, user);
    }

    boolean isAttached(Task task) {
        if (task == null || !(boolean) call(attached, task.container) || !onDefaultDisplay(task.container)) {
            return false;
        }
        Object windowRoot = task.surfaceContainer();
        if (call(getRootTask, task.container) != windowRoot) return false;
        if ((int) call(mode, task.container) != FULLSCREEN) return false;
        return windowRoot == task.container || isSingleLeafHomeRoot(windowRoot, task.container);
    }

    boolean isLaunchFrom(Task desktop, Object source, int launchedFromUid) {
        if (source != null) {
            return call(activityTask, source) == desktop.container()
                    && (int) call(activityUid, source) == launchedFromUid;
        }
        return isFocusedLauncherCaller(desktop, launchedFromUid);
    }

    boolean isFocusedLauncherCaller(Task desktop, int callerUid) {
        // LauncherApps and widget PendingIntents can start on behalf of Home.
        Object activity = call(topActivity, desktop.container());
        return activity != null && (int) call(activityUid, activity) == callerUid
                && isWorkspaceFocused(-1, List.of(desktop));
    }

    SurfaceControl inputCrop(Task task) {
        FrameState state = frames.get(task.surfaceContainer());
        return state == null ? null : state.inputCrop;
    }

    boolean supportsWorkspaceInputCrop() { return inputCrops != null; }

    void refreshWorkspaceInput() {
        if (inputCrops != null) inputCrops.refresh(defaultDisplay());
    }

    void updateSinkCrop(Object handle, SurfaceControl crop) {
        if (inputCrops == null || sinkCrops.get(handle) == crop) return;
        inputCrops.setHandleCrop(handle, crop);
        if (crop == null) sinkCrops.remove(handle);
        else sinkCrops.put(handle, crop);
    }

    boolean isWorkspaceFocused(int hostTaskId, Collection<Task> tasks) {
        return isWorkspaceTask(focusedTask(), hostTaskId, tasks);
    }

    Object focusedTask() {
        Object display = defaultDisplay();
        if (display == null) return null;
        Object current = focusedActivityTask(display);
        return current == null ? call(focusedRoot, display) : current;
    }

    boolean isWorkspaceTask(Object container, int hostTaskId, Collection<Task> tasks) {
        if (container == null) return false;
        if (isWorkspaceHost(container, hostTaskId)) return true;
        for (Task task : tasks) {
            if (task != null && (container == task.container || container == task.surfaceContainer())
                    && isAttached(task)) return true;
        }
        return false;
    }

    boolean isDefaultDisplayHomeTask(Object task) {
        return task != null && onDefaultDisplay(task) && (boolean) call(home, task);
    }

    boolean isNativeFreeformTask(Object task) {
        return task != null && onDefaultDisplay(task)
                && (int) call(mode, task) == WorkspacePlatformMethods.WINDOWING_MODE_FREEFORM;
    }

    boolean isSameHomeTask(Object focused, Object desktop) {
        return focused == desktop || (isDefaultDisplayHomeTask(focused)
                && call(getRootTask, focused) == call(getRootTask, desktop));
    }

    boolean isWorkspaceHost(Object container, int hostTaskId) {
        if (container == null || container != lookup(hostTaskId)) return false;
        // Task.getTaskInfo() computes visibility and re-enters the workspace visibility hook.
        return workspaceHostActivity(container) != null;
    }

    boolean isWorkspaceHostRoot(Object container) {
        if (container == null || !onDefaultDisplay(container)) return false;
        Object activity = call(rootActivity, container);
        return activity != null && HOST.equals(read(activityComponent, activity));
    }

    private Object workspaceHostActivity(Object container) {
        Object activity = call(topActivity, container);
        if (activity == null) return null;
        ComponentName component = (ComponentName) read(activityComponent, activity);
        if (HOST.equals(component)) return activity;
        if (!WorkspaceContentCapture.isTextPanel(component) && !isSystemSharePanel(component)) return null;
        // Both panels can be launched in the existing workspace task.
        Object root = call(rootActivity, container);
        return root != null && HOST.equals(read(activityComponent, root)) ? root : null;
    }

    Object focusedActivityTask() {
        Object display = defaultDisplay();
        return display == null ? null : focusedActivityTask(display);
    }

    private Object focusedActivityTask(Object display) {
        Object activity = read(focusedApp, display);
        return activity == null ? null : call(activityTask, activity);
    }

    Object windowActivityTask(Object window) {
        return window == null ? null : activityTask(read(windowActivity, window));
    }

    Object focusedWindowTask() {
        Object display = defaultDisplay();
        return display == null ? null : windowActivityTask(read(focusedWindow, display));
    }

    Object workspaceMainWindow(int hostTaskId) {
        Object host = lookup(hostTaskId);
        if (host == null) return null;
        Object activity = call(topActivity, host);
        return activity == null ? null : call(activityMainWindow, activity);
    }

    boolean isWorkspaceHostVisible(int hostTaskId) {
        Object window = workspaceMainWindow(hostTaskId);
        return window != null && (boolean) call(windowVisible, window);
    }

    Object touchableWindowAt(float x, float y) {
        Object display = defaultDisplay();
        return display == null || touchableWindowAt == null ? null : call(touchableWindowAt, display, x, y);
    }

    String systemTouchOwnerAt(float x, float y) {
        if (!(x >= 0f && x < Integer.MAX_VALUE && y >= 0f && y < Integer.MAX_VALUE)) return null;
        Object display = defaultDisplay();
        if (display == null) return null;
        Object hit = touchableWindowAt == null ? null : call(touchableWindowAt, display, x, y);
        if (miuiSidebarContains(hit, (int) x, (int) y)
                || call(findWindow, display, (Predicate<Object>) window -> miuiSidebarContains(window, (int) x, (int) y))
                != null) return "miui_sidebar";
        if (isSystemUiOverlayTouch(display, hit, (int) x, (int) y)) return "system_ui";
        if (isNativeFreeformTask(windowActivityTask(hit))) return "native_freeform";
        if (isInputMethodTouch(x, y)) return "ime";
        return isSharePanelFocused() ? "share_sheet" : null;
    }

    private boolean miuiSidebarContains(Object window, int x, int y) {
        if (window == null) return false;
        WindowManager.LayoutParams attrs = (WindowManager.LayoutParams) read(windowAttributes, window);
        if (attrs == null || attrs.type != TYPE_DISPLAY_OVERLAY
                || !MIUI_SECURITY_CENTER.equals(attrs.packageName)
                || !("FloatAssistantView".contentEquals(attrs.getTitle())
                        || "DockAssistantView".contentEquals(attrs.getTitle()))
                || (attrs.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) != 0
                || !(boolean) call(windowVisible, window)) return false;
        // On HyperOS the handle has PENETRATE_WINDOW, so the generic touch hit may
        // report the pane underneath it. The decorative FloatingWindow is not touchable.
        if (windowVisibleBounds != null) call(windowVisibleBounds, window, visibleWindowBounds);
        else visibleWindowBounds.set((Rect) call(windowFrame, window));
        return visibleWindowBounds.contains(x, y)
                && (windowTouchableRegion == null || windowRegionContains(window, x, y));
    }

    private boolean isSystemUiOverlayTouch(Object display, Object hit, int x, int y) {
        // Focus can move to a shade while mFocusedApp still names the workspace's app.
        if (systemUiOverlayContains(read(focusedWindow, display), x, y)
                || systemUiOverlayAttributes(hit) != null) return true;
        // A heads-up window can own touch without being focused, even when the window
        // hit-test sees a workspace task whose layer or transform was changed.
        if (notificationShade != null) {
            Object policy = call(displayPolicy, display);
            Object shade = policy == null ? null : call(notificationShade, policy);
            if (notificationShadeContains(shade, x, y)) return true;
        }
        if (touchableWindowAt == null) {
            return call(findWindow, display, (Predicate<Object>) window -> systemUiOverlayContains(window, x, y))
                    != null;
        }
        return notificationShade == null && call(findWindow, display, (Predicate<Object>) window -> {
            WindowManager.LayoutParams attrs = systemUiOverlayAttributes(window);
            return attrs != null && "NotificationShade".contentEquals(attrs.getTitle())
                    && notificationShadeContains(window, x, y);
        }) != null;
    }

    private boolean notificationShadeContains(Object window, int x, int y) {
        return systemUiOverlayAttributes(window) != null && (boolean) call(windowVisible, window)
                && windowRegionContains(window, x, y);
    }

    private WindowManager.LayoutParams systemUiOverlayAttributes(Object window) {
        if (window == null) return null;
        WindowManager.LayoutParams attrs = (WindowManager.LayoutParams) read(windowAttributes, window);
        // The collapsed status bar is also the starting area for the entry corner gesture.
        if (attrs == null || attrs.type == TYPE_STATUS_BAR || attrs.type == TYPE_STATUS_BAR_ADDITIONAL
                || (attrs.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) != 0) return null;
        if (SYSTEM_UI.equals(attrs.packageName)) return attrs;
        return MIUI_SECURITY_CENTER.equals(attrs.packageName)
                && ("DockAssistantView".contentEquals(attrs.getTitle())
                    || "com.miui.securitycenter/.FloatingWindow".contentEquals(attrs.getTitle())) ? attrs : null;
    }

    private boolean systemUiOverlayContains(Object window, int x, int y) {
        WindowManager.LayoutParams attrs = systemUiOverlayAttributes(window);
        if (attrs == null || !(boolean) call(windowVisible, window)) return false;
        if (windowVisibleBounds != null) {
            call(windowVisibleBounds, window, visibleWindowBounds);
        } else {
            visibleWindowBounds.set((Rect) call(windowFrame, window));
        }
        if (!visibleWindowBounds.contains(x, y)) return false;
        int nonModalFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
        return (attrs.flags & nonModalFlags) == 0 || windowRegionContains(window, x, y);
    }

    boolean supportsWindowIme() {
        return imeInsets != null && imeContainer != null && imeWindow != null && windowTouchableRegion != null
                && imeLayeringTarget != null && imeSurfaceParent != null
                && SurfaceControl.class.isAssignableFrom(imeSurfaceParent.getType())
                && imeContainerOrganized != null
                && (relativeDisplayRotation != null || Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2);
    }

    void scheduleWindowImePlacement() {
        Object display = defaultDisplay();
        if (display != null) call(scheduleAnimation, display);
    }

    void stageWindowIme(Object display, Task task, Rect frame, SurfaceControl.Transaction transaction) {
        if (display == null || display != defaultDisplay()) return;
        WindowImePlacement next = task == null ? null : resolveWindowImePlacement(display, task, frame);
        WindowImePlacement previous = windowImePlacement;
        windowImePlacement = next;
        if (previous != null && previous.moved()
                && (next == null || !next.moved() || previous.surface() != next.surface())) {
            restoreWindowImeSurface(transaction, previous);
        }
        if (next != null && next.moved()) {
            Rect bounds = next.logicalBounds();
            call(relativePosition, next.container(), position);
            transaction.setPosition(next.surface(), position.x + next.x() - bounds.left,
                    position.y + next.y() - bounds.top);
            WorkspaceSurfaceTransaction.scale(transaction, next.surface(), next.scale());
            WorkspaceSurfaceTransaction.crop(transaction, next.surface(), next.crop());
        }
        updateWindowImeInsets(previous, next);
    }

    private WindowImePlacement resolveWindowImePlacement(Object display, Task task, Rect frame) {
        if (magnificationSpec != null && read(magnificationSpec, display) != null) return null;
        Object layeringTarget = read(imeLayeringTarget, display);
        if (windowActivityTask(layeringTarget) != task.container()) return null;
        Object inputWindow = layeringTarget;
        if (imeTargetWindow != null) {
            Object inputTarget = call(imeInputTarget, display);
            inputWindow = inputTarget == null ? null : call(imeTargetWindow, inputTarget);
            if (windowActivityTask(inputWindow) != task.container()) return null;
        }
        Object keyboard = read(imeWindow, display);
        if (keyboard == null || !(boolean) call(windowVisible, keyboard)) return null;
        Object container = call(imeContainer, display);
        if (container == null || (boolean) call(imeContainerOrganized, container)
                || (relativeDisplayRotation != null
                    && (int) call(relativeDisplayRotation, container) != Surface.ROTATION_0)
                || isValid(animationLeash(container)) || rotatedActivities.containsKey(task.container())) {
            return null;
        }
        FrameState state = frames.get(task.surfaceContainer());
        if (state == null || !state.transformed || state.withheld) return null;
        SurfaceControl targetSurface = call(surface, container);
        SurfaceControl nativeParent = (SurfaceControl) read(imeSurfaceParent, display);
        if (!isValid(targetSurface) || !isValid(nativeParent)) return null;
        Rect logical = new Rect(call(bounds, container));
        Rect source = sourceBounds(task);
        if (logical.isEmpty() || source.isEmpty()) return null;
        WorkspaceTaskFrame.Fit taskFit = fitFrame(source, frame);
        Object activity = read(windowActivity, layeringTarget);
        if (activity != null && nativeParent == call(surface, activity)) {
            // WM already attached the IME to an activity in the scaled task.
            Rect activityBounds = call(bounds, activity);
            return new WindowImePlacement(display, container, targetSurface, logical,
                    taskFit.x() + (logical.left - activityBounds.left) * taskFit.scale(),
                    taskFit.y() + (logical.top - activityBounds.top) * taskFit.scale(),
                    taskFit.scale(), new Rect(0, 0, logical.width(), logical.height()), null);
        }
        Object displayArea = call(parent, container);
        if (displayArea == null || nativeParent != call(surface, displayArea)) return null;
        Rect keyboardFrame = call(windowFrame, keyboard);
        Rect contentInsets = imeContentInsets == null ? null : (Rect) read(imeContentInsets, keyboard);
        int keyboardHeight = contentInsets == null
                ? keyboardFrame.height() : keyboardFrame.height() - contentInsets.top - contentInsets.bottom;
        if (keyboardHeight <= 0) return null;
        // Only the occupied part of the IME participates in height fitting.
        float insetScale = Math.min((float) source.width() / logical.width(),
                (float) source.height() / keyboardHeight);
        float scale = taskFit.scale() * insetScale;
        Rect app = new Rect(call(bounds, task.container()));
        app.right = app.left + source.width();
        app.bottom = app.top + source.height();
        int cropTop = Math.max(0, (int) Math.ceil(logical.height() - source.height() / insetScale));
        return new WindowImePlacement(display, container, targetSurface, logical,
                taskFit.x() + (source.width() * taskFit.scale() - logical.width() * scale) / 2f,
                taskFit.y() + source.height() * taskFit.scale() - logical.height() * scale, scale,
                new Rect(0, cropTop, logical.width(), logical.height()),
                new WorkspaceImeInsets.Placement(inputWindow, app, logical, insetScale));
    }

    Object windowImeInsets(Object window, Object original) throws ReflectiveOperationException {
        WindowImePlacement current = windowImePlacement;
        if (current == null || !current.moved() || current.insets().target() != window || original == null) {
            return original;
        }
        return imeInsets.map(original, current.insets());
    }

    private void updateWindowImeInsets(WindowImePlacement previous, WindowImePlacement next) {
        WorkspaceImeInsets.Placement before = previous == null ? null : previous.insets();
        WorkspaceImeInsets.Placement after = next == null ? null : next.insets();
        if (Objects.equals(before, after)) return;
        if (before != null && (after == null || before.target() != after.target())) {
            imeInsets.notifyChanged(before.target());
        }
        if (after != null) {
            imeInsets.notifyChanged(after.target());
            Log.d(WorkspaceSystemTaskEngine.TAG, "Workspace IME inset mapped to " + after.app()
                    + ", scale=" + after.scale());
        }
    }

    void clearWindowImePlacement() {
        WindowImePlacement previous = windowImePlacement;
        windowImePlacement = null;
        if (previous == null || !previous.moved()) return;
        restoreWindowImeSurface(syncTransaction(previous.display()), previous);
        call(scheduleAnimation, previous.display());
        updateWindowImeInsets(previous, null);
    }

    private void restoreWindowImeSurface(SurfaceControl.Transaction transaction, WindowImePlacement placement) {
        if (!isValid(placement.surface())) return;
        call(relativePosition, placement.container(), position);
        transaction.setPosition(placement.surface(), position.x, position.y);
        WorkspaceSurfaceTransaction.scale(transaction, placement.surface(), 1f);
        WorkspaceSurfaceTransaction.crop(transaction, placement.surface(), null);
    }

    boolean isInputMethodTouch(float x, float y) {
        if (!(x >= 0f && x < Integer.MAX_VALUE && y >= 0f && y < Integer.MAX_VALUE)) return false;
        Object display = defaultDisplay();
        if (display == null) return false;
        WindowImePlacement placement = windowImePlacement;
        if (placement != null && placement.display() == display) {
            float localX = (x - placement.x()) / placement.scale();
            float localY = (y - placement.y()) / placement.scale();
            Rect bounds = placement.logicalBounds();
            Rect crop = placement.crop();
            if (localX < crop.left || localY < crop.top || localX >= crop.right || localY >= crop.bottom) return false;
            int logicalX = bounds.left + (int) localX;
            int logicalY = bounds.top + (int) localY;
            return call(findWindow, placement.container(),
                    (Predicate<Object>) window -> imeContains(window, logicalX, logicalY)) != null;
        }
        if (windowTouchableRegion != null && imeContainer != null) {
            Object container = call(imeContainer, display);
            return container != null && call(findWindow, container,
                    (Predicate<Object>) window -> imeContains(window, (int) x, (int) y)) != null;
        }
        if (windowTouchableRegion != null && imeWindow != null
                && imeContains(read(imeWindow, display), (int) x, (int) y)) return true;
        Object hit = touchableWindowAt == null ? null : call(touchableWindowAt, display, x, y);
        if (hit == null) return false;
        WindowManager.LayoutParams attrs = (WindowManager.LayoutParams) read(windowAttributes, hit);
        return attrs.type == WindowManager.LayoutParams.TYPE_INPUT_METHOD
                || attrs.type == WindowManager.LayoutParams.TYPE_INPUT_METHOD_DIALOG;
    }

    private boolean imeContains(Object window, int x, int y) {
        if (window == null || !(boolean) call(windowVisible, window)) return false;
        WindowManager.LayoutParams attrs = (WindowManager.LayoutParams) read(windowAttributes, window);
        if ((attrs.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) != 0) return false;
        return windowRegionContains(window, x, y);
    }

    private boolean windowRegionContains(Object window, int x, int y) {
        if (windowTouchableRegion == null) return false;
        windowHitRegion.setEmpty();
        call(windowTouchableRegion, window, windowHitRegion);
        return windowHitRegion.contains(x, y);
    }

    boolean isTextPanelFocused() {
        Object display = defaultDisplay();
        Object activity = display == null ? null : read(focusedApp, display);
        ComponentName component = activity == null ? null : (ComponentName) read(activityComponent, activity);
        return WorkspaceContentCapture.isTextPanel(component);
    }

    WorkspaceContentCapture.Target foregroundContent(float x, float y, int user)
            throws ReflectiveOperationException {
        Object window = touchableWindowAt(x, y);
        Object task = windowActivityTask(window);
        if (task == null || !onDefaultDisplay(task) || task != focusedActivityTask()) return null;
        Object activity = read(windowActivity, window);
        Rect logical = new Rect(call(bounds, task));
        Rect windowBounds = call(windowFrame, window);
        Rect clip = new Rect(logical);
        if (!clip.intersect(windowBounds) || !clip.contains((int) x, (int) y)) return null;
        return contentTarget(task, activity, logical, new RectF(logical), clip, 0, user, false);
    }

    WorkspaceContentCapture.Target slotContent(Task task, Rect frame, float x, float y, int user)
            throws ReflectiveOperationException {
        if (!isAttached(task) || task.home() || !onDefaultDisplay(task.container())) return null;
        Rect canvas = sourceBounds(task);
        Rect source = contentBounds(task, canvas);
        if (source.isEmpty() || frame.isEmpty()) return null;
        WorkspacePinnedRotation corrected = appliedPinnedRotation(task, source, frame);
        WorkspaceTaskFrame.Fit fit = corrected == null ? fitFrame(source, frame) : corrected.fit();
        int projectedWidth = corrected == null ? source.width() : corrected.width();
        int projectedHeight = corrected == null ? source.height() : corrected.height();
        RectF visible = new RectF(fit.x(), fit.y(), fit.x() + projectedWidth * fit.scale(),
                fit.y() + projectedHeight * fit.scale());
        if (!visible.contains(x, y)) return null;
        RectF screen = new RectF(0, 0, canvas.width() * fit.scale(), canvas.height() * fit.scale());
        if (corrected == null) {
            screen.offset(fit.x() - source.left * fit.scale(), fit.y() - source.top * fit.scale());
        } else {
            float x0 = corrected.x(0, 0), y0 = corrected.y(0, 0);
            float x1 = corrected.x(canvas.width(), canvas.height());
            float y1 = corrected.y(canvas.width(), canvas.height());
            screen.set(Math.min(x0, x1), Math.min(y0, y1), Math.max(x0, x1), Math.max(y0, y1));
        }
        Rect clip = new Rect();
        visible.roundOut(clip);
        Object container = task.container();
        Object activity = call(topActivity, container);
        Rect logical = new Rect(call(bounds, taskViewport != null && taskViewport.owns(container)
                ? container : task.surfaceContainer()));
        int rotation = 0;
        RotatedActivity rotated = rotatedActivities.get(container);
        if (rotated != null && rotated.activity == activity) {
            logical.set((Rect) call(bounds, activity));
            if (corrected == null) rotation = ((rotated.rotation - rotated.baseRotation) & 3) * 90;
        }
        return contentTarget(container, activity, logical, screen, clip, rotation, user, true);
    }

    private WorkspaceContentCapture.Target contentTarget(Object task, Object activity, Rect logical,
            RectF screen, Rect clip, int rotation, int user, boolean inWorkspace)
            throws ReflectiveOperationException {
        if (activityUser == null || activity == null || logical.isEmpty() || task == null || (boolean) call(home, task)
                || activity != call(topActivity, task)
                || (int) read(activityUser, activity) != user) return null;
        ComponentName component = (ComponentName) read(activityComponent, activity);
        if (component == null) return null;
        boolean panel = WorkspaceContentCapture.isTextPanel(component);
        if (!panel) {
            if (WorkspaceWindowProtocol.APP.equals(component.getPackageName())
                    || windowSecure == null || !allowsContentSnapshot(activity)) return null;
            Predicate<Object> protectedWindow = window -> {
                WindowManager.LayoutParams attrs = (WindowManager.LayoutParams) read(windowAttributes, window);
                return (boolean) call(windowVisible, window)
                        && ((attrs.flags & WindowManager.LayoutParams.FLAG_SECURE) != 0
                            || (boolean) call(windowSecure, window));
            };
            if (call(findWindow, task, protectedWindow) != null) return null;
        }
        int taskId = (int) read(field(taskById.getReturnType(), "mTaskId"), task);
        return new WorkspaceContentCapture.Target(
                activity, taskId, component, logical, screen, clip, rotation, inWorkspace);
    }

    private boolean allowsContentSnapshot(Object activity) {
        if (canCaptureSnapshot != null) return (boolean) call(canCaptureSnapshot, activity);
        // Older WM exposes the inverse decision: a themed placeholder instead of real content.
        return shouldUseAppThemeSnapshot != null && !(boolean) call(shouldUseAppThemeSnapshot, activity);
    }

    private Object workspaceWindow(Object hostRoot, String title) {
        Predicate<Object> visibleWindow = window -> {
            WindowManager.LayoutParams attrs = (WindowManager.LayoutParams) read(windowAttributes, window);
            return title.contentEquals(attrs.getTitle()) && (boolean) call(windowVisible, window);
        };
        return call(findWindow, hostRoot, visibleWindow);
    }

    private Object workspaceTextPanelWindow(Object task) {
        Object activity = call(topActivity, task);
        if (activity == null || !WorkspaceContentCapture.isTextPanel(
                (ComponentName) read(activityComponent, activity))) return null;
        Object window = call(activityMainWindow, activity);
        return window != null && (boolean) call(windowVisible, window) ? window : null;
    }

    private static boolean isSystemSharePanel(ComponentName component) {
        if (component == null) return false;
        String packageName = component.getPackageName();
        String className = component.getClassName();
        return switch (packageName) {
            case "com.android.intentresolver", "com.google.android.intentresolver" ->
                    className.endsWith(".ChooserActivity") || className.endsWith(".ResolverActivity");
            case "android" -> className.equals("com.android.internal.app.ChooserActivity")
                    || className.equals("com.android.internal.app.ResolverActivity");
            case "com.miui.securitycenter" -> className.equals("com.miui.zman.ui.ShareActivity");
            default -> false;
        };
    }

    boolean isSharePanelFocused() {
        Object display = defaultDisplay();
        return display != null && isSharePanelActivity(read(focusedApp, display));
    }

    boolean isSharePanelActivity(Object activity) {
        return activity != null && isSystemSharePanel((ComponentName) read(activityComponent, activity));
    }

    private SurfaceControl workspaceStackAnchor(Object hostRoot) {
        if (hostRoot == null || !onDefaultDisplay(hostRoot)) return null;
        Object top = call(topActivity, hostRoot);
        if (isSharePanelActivity(top)) {
            Object host = call(rootActivity, hostRoot);
            if (host != null && HOST.equals(read(activityComponent, host))) {
                // Put the slots with the underlying workspace activity. The share sheet and
                // its transition leash keep their original parent and layer.
                SurfaceControl backdrop = call(surface, host);
                if (isValid(backdrop)) return backdrop;
            }
        }
        return call(surface, hostRoot);
    }

    void stageWorkspaceWindows(Object task, int hostTaskId, int layer) {
        if (taskLayers == null || task != lookup(hostTaskId) || !onDefaultDisplay(task)) return;
        SurfaceControl anchor = workspaceStackAnchor(call(getRootTask, task));
        if (!isValid(anchor)) return;
        promotedTools = stageWorkspaceWindow(workspaceWindow(task, WorkspaceWindowProtocol.TOOLS_WINDOW_TITLE),
                anchor, layer, promotedTools);
        Object preview = workspaceWindow(task, WorkspaceWindowProtocol.DOCK_PREVIEW_WINDOW_TITLE);
        if (preview != null) {
            WindowManager.LayoutParams attrs = (WindowManager.LayoutParams) read(windowAttributes, preview);
            if (attrs.type != WindowManager.LayoutParams.TYPE_APPLICATION_PANEL
                    || (attrs.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) == 0) preview = null;
        }
        promotedDockPreview = stageWorkspaceWindow(preview, anchor, layer, promotedDockPreview);
        Object dock = workspaceWindow(task, WorkspaceWindowProtocol.DOCK_WINDOW_TITLE);
        if (dock != null) {
            WindowManager.LayoutParams attrs = (WindowManager.LayoutParams) read(windowAttributes, dock);
            if (attrs.type != WindowManager.LayoutParams.TYPE_APPLICATION_PANEL) dock = null;
        }
        ToolsLayer previousDock = promotedDock;
        promotedDock = stageWorkspaceWindow(dock, anchor, layer, promotedDock);
        if (previousDock == null && promotedDock != null) {
            Rect frame = call(windowFrame, dock);
            WorkspaceDiagnostics.info("dock_input", "stage=promoted host=" + hostTaskId
                    + " frame=" + frame.toShortString());
        }
        promotedDropTarget = stageWorkspaceWindow(workspaceWindow(task, WorkspaceWindowProtocol.DROP_WINDOW_TITLE),
                anchor, layer + 1, promotedDropTarget);
        promotedTextPanel = stageWorkspaceWindow(workspaceTextPanelWindow(task),
                anchor, layer + 2, promotedTextPanel);
        promotedMoveWindow = stageWorkspaceWindow(workspaceWindow(task, WorkspaceWindowProtocol.MOVE_WINDOW_TITLE),
                anchor, layer + 3, promotedMoveWindow);
    }

    private ToolsLayer stageWorkspaceWindow(Object window, SurfaceControl anchor, int layer, ToolsLayer previous) {
        SurfaceControl target = window == null ? null : call(surface, window);
        if (previous != null && (window != previous.window() || target != previous.surface())) {
            restoreWorkspaceWindow(previous);
            previous = null;
        }
        if (!isValid(target)) return null;
        // Keep the window's native geometry and input channel while placing it above the slots.
        taskLayers.placeRelative(syncTransaction(window), target, anchor, layer);
        if (previous != null) return previous;
        Log.d(WorkspaceSystemTaskEngine.TAG, "Staged workspace window at layer " + layer + ": " + window);
        return new ToolsLayer(window, target);
    }

    void clearWorkspaceWindowLayers() {
        restoreWorkspaceWindow(promotedTools);
        restoreWorkspaceWindow(promotedDock);
        restoreWorkspaceWindow(promotedDockPreview);
        restoreWorkspaceWindow(promotedDropTarget);
        restoreWorkspaceWindow(promotedTextPanel);
        restoreWorkspaceWindow(promotedMoveWindow);
        promotedTools = null;
        promotedDock = null;
        promotedDockPreview = null;
        promotedDropTarget = null;
        promotedTextPanel = null;
        promotedMoveWindow = null;
    }

    private void restoreWorkspaceWindow(ToolsLayer previous) {
        if (previous == null) return;
        Object window = previous.window();
        if (previous.surface().isValid() && (boolean) call(attached, window)
                && call(surface, window) == previous.surface()) {
            taskLayers.restore(syncTransaction(window), window, previous.surface());
            call(scheduleAnimation, window);
        }
    }

    boolean workspaceOverlayCovers(int hostTaskId, float x, float y) {
        Object host = lookup(hostTaskId);
        if (host == null) return false;
        if (workspaceTextPanelWindow(host) != null || moveWindowCovers(hostTaskId, x, y)) return true;
        Object dock = workspaceWindow(host, WorkspaceWindowProtocol.DOCK_WINDOW_TITLE);
        if (dock != null && ((Rect) call(windowFrame, dock)).contains((int) x, (int) y)) return true;
        Object window = workspaceWindow(host, WorkspaceWindowProtocol.TOOLS_WINDOW_TITLE);
        if (window == null) return false;
        Rect frame = call(windowFrame, window);
        return frame.contains((int) x, (int) y);
    }

    boolean moveWindowCovers(int hostTaskId, float x, float y) {
        Object window = workspaceMoveWindow(hostTaskId);
        return window != null && ((Rect) call(windowFrame, window)).contains((int) x, (int) y);
    }

    boolean isWorkspaceMoveWindowOpen(int hostTaskId) { return workspaceMoveWindow(hostTaskId) != null; }

    private Object workspaceMoveWindow(int hostTaskId) {
        Object host = lookup(hostTaskId);
        return host == null ? null : workspaceWindow(host, WorkspaceWindowProtocol.MOVE_WINDOW_TITLE);
    }

    boolean placeBehindFocus(Task task, int hostTaskId) {
        Object focused = focusedActivityTask();
        if (focused == task.container()) return true;
        if (focused == null) focused = lookup(hostTaskId);
        if (focused == null) return false;
        Object foreground = call(getRootTask, focused);
        Object restored = task.surfaceContainer();
        Object taskArea = call(parent, restored);
        if (taskArea == null || foreground == null || call(parent, foreground) != taskArea) return false;
        int count = call(childCount, taskArea);
        int restoredIndex = -1;
        int foregroundIndex = -1;
        for (int index = 0; index < count; index++) {
            Object child = call(childAt, taskArea, index);
            if (child == restored) restoredIndex = index;
            if (child == foreground) foregroundIndex = index;
        }
        if (restoredIndex < 0 || foregroundIndex < 0) return false;
        int destination = foregroundIndex - (restoredIndex < foregroundIndex ? 1 : 0);
        if (destination != restoredIndex) call(positionChildAt, taskArea, destination, restored, false);
        return true;
    }

    void updateVisibleActivities() {
        refreshActivityVisibility();
        resumeVisibleActivities();
    }

    void resumeVisibleActivities() {
        call(resumeFocusedTasks, root);
    }

    void focus(Task task) {
        if (isAttached(task)) focusContainer(task.container);
    }

    void dispatchDesktopHome(Task task, int userId) throws ReflectiveOperationException {
        if (deliverHomeIntent == null || !isAttached(task)) return;
        Object activity = call(rootActivity, task.container());
        if (activity == null) return;
        ComponentName component = (ComponentName) read(activityComponent, activity);
        if (component == null) return;
        // Deliver the launcher action in place. Starting HOME through ATMS would change task order.
        Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .setComponent(component);
        if (WorkspaceWindowProtocol.HOME.equals(component.getPackageName())) {
            intent.putExtra("ignore_bring_to_front", true).putExtra("filter_flag", true);
        }
        int callingUid = Process.SYSTEM_UID;
        switch (deliverHomeIntent.getParameterCount()) {
            case 7 -> {
                int launcherUid = call(activityUid, activity);
                int launcherAppId = (int) UserHandle.class.getMethod("getAppId", int.class)
                        .invoke(null, launcherUid);
                call(deliverHomeIntent, activity, callingUid, intent, null, "android", false,
                        userId, launcherAppId);
            }
            case 5 -> call(deliverHomeIntent, activity, callingUid, intent, null, "android", false);
            default -> call(deliverHomeIntent, activity, callingUid, intent, null, "android");
        }
        Log.i(WorkspaceSystemTaskEngine.TAG, "Forwarded Home to in-slot desktop #" + task.id());
    }

    private static Method resolveHomeIntentDelivery(Class<?> activities) {
        try {
            Class<?> grants = Class.forName("com.android.server.uri.NeededUriGrants",
                    false, activities.getClassLoader());
            return WorkspacePlatformMethods.first(activities, new String[]{"deliverNewIntentLocked"},
                    new Class<?>[]{int.class, Intent.class, grants, String.class, boolean.class, int.class, int.class},
                    new Class<?>[]{int.class, Intent.class, grants, String.class, boolean.class},
                    new Class<?>[]{int.class, Intent.class, grants, String.class});
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            Log.w(WorkspaceSystemTaskEngine.TAG, "In-slot desktop Home delivery unavailable", unavailable);
            return null;
        }
    }

    void focusContainer(Object container) {
        Object activity = call(topActivity, container);
        // Van already animates the slot. Move focus without asking Shell to animate TO_FRONT.
        if (activity != null && (boolean) call(moveFocusableActivityToTop, activity, REASON)) {
            call(resumeFocusedTasks, root);
        }
    }

    void focusWorkspaceHost(int hostTaskId) {
        Object container = lookup(hostTaskId);
        if (container != null && isWorkspaceHost(container, hostTaskId) && focusedTask() != container) {
            focusContainer(container);
            refreshWorkspaceInput();
        }
    }

    void dismiss(Task task) {
        if (!isAttached(task) || task.home() || !onDefaultDisplay(task.container)) return;
        if (!(boolean) call(removeTask, service, task.id)) {
            throw new IllegalStateException("WindowManager did not remove workspace task " + task.id);
        }
        forgetFrame(task);
    }

    void restore(List<Task> tasks, Task focused) {
        restore(tasks, focused, false);
    }

    void restore(List<Task> tasks, Task focused, boolean keepHomePosition) {
        RuntimeException failure = null;
        Task restoredFocus = null;
        boolean restoreOrientation = focused != null && rotatedActivities.containsKey(focused.container());
        call(deferLayout, service);
        try {
            for (Task task : tasks) {
                try {
                    restorePresentation(task);
                    if (!isAttached(task)) continue;
                    if (focused != null && task.container == focused.container) {
                        restoredFocus = task;
                    } else if ((!keepHomePosition || !task.home()) && onDefaultDisplay(task.surfaceContainer())) {
                        call(moveToBack, task.surfaceContainer(), REASON, null);
                    }
                } catch (RuntimeException e) {
                    failure = combine(failure, e);
                }
            }
            try {
                focus(restoredFocus);
                if (restoredFocus != null && restoreOrientation) {
                    Object activity = call(topActivity, restoredFocus.container());
                    if (activity != null) taskRotation.reportActivityOrientation(activity);
                }
                refreshActivityVisibility();
                call(resumeFocusedTasks, root);
            } catch (RuntimeException e) {
                failure = combine(failure, e);
            }
        } finally {
            try {
                call(continueLayout, service);
            } catch (RuntimeException e) {
                failure = combine(failure, e);
            }
        }
        if (failure != null) throw failure;
    }

    void deferWindowLayout() {
        call(deferLayout, service);
    }

    void continueWindowLayout() {
        call(continueLayout, service);
    }

    void adaptCanvas(Task task, Rect frame) {
        if (taskViewport == null || frame.isEmpty() || rotatedActivities.containsKey(task.container())) return;
        Object taskParent = call(parent, task.container());
        if (taskParent == null || (int) call(mode, task.container()) != FULLSCREEN) return;
        Rect current = new Rect(call(bounds, task.container()));
        if (current.isEmpty()) return;
        Rect original = taskViewport.originalBounds(task.container());
        Rect available = original.isEmpty() ? call(bounds, taskParent) : task.canvas();
        if (available.isEmpty()) return;
        try {
            WorkspaceTaskFrame.Canvas fitted = WorkspaceTaskFrame.adaptiveCanvas(available.width(),
                    available.height(), frame.width(), frame.height(), ActivityInfo.SCREEN_ORIENTATION_LOCKED);
            if (fitted.width() == available.width() && fitted.height() == available.height()) {
                restoreCanvas(task);
                return;
            }
            if (WorkspaceTaskFrame.fillsWithinPixel(current.width(), current.height(),
                    frame.width(), frame.height())) return;
            Rect requested = new Rect(available.left, available.top,
                    available.left + fitted.width(), available.top + fitted.height());
            if (taskViewport.apply(task.container(), original, requested)) {
                Rect actual = call(bounds, task.container());
                Log.i(WorkspaceSystemTaskEngine.TAG, "Adapted native task #" + task.id()
                        + " to canvas=" + actual + ", slot=" + frame);
            }
        } catch (RuntimeException failure) {
            Log.w(WorkspaceSystemTaskEngine.TAG, "Cannot adapt canvas for task #" + task.id(), failure);
            restoreCanvas(task);
        }
    }

    private Rect sourceBounds(Task task) {
        Object source = taskViewport != null && taskViewport.owns(task.container())
                ? task.container() : task.surfaceContainer();
        Rect canvas = new Rect(call(bounds, source));
        canvas.offsetTo(0, 0);
        return canvas;
    }

    private Rect contentBounds(Task task, Rect canvas) {
        RotatedActivity rotated = rotatedActivities.get(task.container());
        if (rotated == null || taskRotation.viewport == null
                || call(topActivity, task.container()) != rotated.activity
                || read(taskRotation.transformState, rotated.activity) != rotated.transform) return canvas;
        Rect rotatedCanvas = call(bounds, rotated.activity);
        if (rotatedCanvas.width() != canvas.height() || rotatedCanvas.height() != canvas.width()) return canvas;
        Object window = call(activityMainWindow, rotated.activity);
        if (window == null) return canvas;
        WindowManager.LayoutParams attrs = (WindowManager.LayoutParams) read(windowAttributes, window);
        if (attrs.width != WindowManager.LayoutParams.MATCH_PARENT
                || attrs.height != WindowManager.LayoutParams.MATCH_PARENT) return canvas;
        Rect windowBounds = call(windowFrame, window);
        // A fullscreen window that avoids a side cutout may be narrower than the rotated
        // canvas. Keep its full short axis so transient insets such as the IME do not zoom it.
        if (windowBounds.isEmpty() || windowBounds.height() != rotatedCanvas.height()
                || !rotatedCanvas.contains(windowBounds)) return canvas;
        Rect content = new Rect(windowBounds);
        content.offset(-rotatedCanvas.left, -rotatedCanvas.top);
        call(taskRotation.viewport.rotateBounds, null, content,
                new Rect(0, 0, rotatedCanvas.width(), rotatedCanvas.height()),
                rotated.rotation, rotated.baseRotation);
        return canvas.contains(content) ? content : canvas;
    }

    void restoreCanvas(Task task) {
        if (taskViewport != null && taskViewport.owns(task.container())) {
            taskViewport.restore(task.container(), isAttached(task));
        }
    }

    void prepareFullscreenExit(Task task) {
        if (taskViewport == null || !taskViewport.owns(task.container())) return;
        Object container = task.surfaceContainer();
        deferWindowLayout();
        try {
            restoreCanvas(task);
            if (taskSurfaceSize != null && hasSurface(container)) {
                taskSurfaceSize.refresh(container, syncTransaction(container));
            }
            scheduleAnimation(task);
            Log.d(WorkspaceSystemTaskEngine.TAG, "Prepared fullscreen canvas for task #" + task.id());
        } finally {
            continueWindowLayout();
        }
    }

    boolean frameContains(Task task, Rect frame, float x, float y) {
        Rect source = contentBounds(task, sourceBounds(task));
        if (source.isEmpty()) return false;
        WorkspacePinnedRotation rotation = appliedPinnedRotation(task, source, frame);
        if (rotation != null) return rotation.contains(x, y);
        WorkspaceTaskFrame.Fit fit = fitFrame(source, frame);
        return x >= fit.x() && y >= fit.y() && x < fit.x() + source.width() * fit.scale()
                && y < fit.y() + source.height() * fit.scale();
    }

    private static WorkspaceTaskFrame.Fit fitFrame(Rect source, Rect frame) {
        return WorkspaceTaskFrame.fit(source.width(), source.height(), frame.left, frame.top,
                frame.width(), frame.height());
    }

    void keepWithheldTaskSurfaceHidden(Object container, SurfaceControl.Transaction transaction) {
        FrameState state = frames.get(container);
        if (state != null && state.withheld && state.surface.isValid() && state.surface == call(surface, container)) {
            transaction.setVisibility(state.surface, false);
        }
    }

    private boolean nativeTaskSurfaceVisible(Object container) {
        if (lastSurfaceShowing != null) {
            return (boolean) read(lastSurfaceShowing, container) && !(boolean) call(forceHidden, container);
        }
        // Older WM versions keep the task surface shown and hide its child windows.
        return taskSurfaceVisible == null || (boolean) call(taskSurfaceVisible, container);
    }

    WorkspaceLaunchReveal.Readiness launchWindowReadiness(Task task) {
        if (findMainWindowWithoutStarting == null || isWindowDrawn == null) {
            return WorkspaceLaunchReveal.Readiness.UNSUPPORTED;
        }
        try {
            Object activity = call(topActivity, task.container());
            Object window = activity == null ? null : call(findMainWindowWithoutStarting, activity, false);
            return window != null && Boolean.TRUE.equals(call(isWindowDrawn, window))
                    ? WorkspaceLaunchReveal.Readiness.DRAWN : WorkspaceLaunchReveal.Readiness.WAITING;
        } catch (RuntimeException | LinkageError failure) {
            return WorkspaceLaunchReveal.Readiness.UNSUPPORTED;
        }
    }

    /** An empty Rect withholds the slot. Null releases the workspace transform and visibility. */
    void applyFrame(SurfaceControl.Transaction transaction, Task task, Rect screenFrame, int layer) {
        applyFrame(transaction, task, screenFrame, layer, false, false);
    }

    void applyFrame(SurfaceControl.Transaction transaction, Task task, Rect screenFrame, int layer,
                    boolean fullscreenExit, boolean pinned) {
        applyFrame(transaction, task, screenFrame, layer, fullscreenExit, pinned, false, false, false);
    }

    void applyFrame(SurfaceControl.Transaction transaction, Task task, Rect screenFrame, int layer,
                    boolean fullscreenExit, boolean pinned, boolean waitingForLaunchFrame,
                    boolean dockPresentation) {
        applyFrame(transaction, task, screenFrame, layer, fullscreenExit, pinned, waitingForLaunchFrame,
                true, dockPresentation);
    }

    private void applyFrame(SurfaceControl.Transaction transaction, Task task, Rect screenFrame, int layer,
                            boolean fullscreenExit, boolean pinned, boolean waitingForLaunchFrame,
                            boolean workspaceSlot, boolean dockPresentation) {
        Object container = task.surfaceContainer();
        if (screenFrame != null && !onDefaultDisplay(container)) screenFrame = null;
        SurfaceControl target = call(surface, container);
        Object nativeParent = call(parent, container);
        FrameState state = frames.get(container);
        if (state != null && (state.surface != target || !target.isValid() || nativeParent == null)) {
            clearInputCrop(transaction, container, state);
            frames.remove(container);
            state = null;
        }
        if (target == null || !target.isValid() || nativeParent == null) return;
        if (screenFrame != null && state == null) {
            state = new FrameState(target);
            frames.put(container, state);
        }
        boolean emptyFrame = screenFrame != null && screenFrame.isEmpty();
        boolean withhold = screenFrame != null && (emptyFrame || waitingForLaunchFrame);
        if (withhold) {
            // Keep WM's logical visibility intact so the app can draw. Still set the slot
            // geometry below for a real frame, with composition/input held until reveal.
            if (state.inputCrop != null && !state.inputFrame.isEmpty()) {
                state.inputFrame.setEmpty();
                WorkspaceSurfaceTransaction.crop(transaction, state.inputCrop, state.inputFrame);
            }
            transaction.setVisibility(target, false);
            state.withheld = true;
            if (emptyFrame) return;
        } else if (state != null && state.withheld) {
            if (nativeTaskSurfaceVisible(container)) transaction.setVisibility(target, true);
            state.withheld = false;
        }

        boolean leashed = isValid(animationLeash(container));
        if (workspaceSlot && leashed && screenFrame != null && !fullscreenExit && !withhold
                && state.transformed && state.lastPresentedScale > 0f && !state.lastPresentedSource.isEmpty()) {
            // Shell owns the leash and its movement. The child still contains a fullscreen buffer;
            // resetting that child's matrix to identity would expose the whole buffer for a frame.
            logRenderRoute(task, state, "hold_leash", pinned, screenFrame,
                    state.lastPresentedSource, state.lastPresentedScale);
            preserveWorkspaceLeashFrame(transaction, task, state);
            return;
        }
        if (state != null) state.holdingWorkspaceLeashFrame = false;
        Rect canvas = screenFrame == null ? null : sourceBounds(task);
        if (canvas != null && canvas.isEmpty()) return;
        Rect source = canvas == null ? null : contentBounds(task, canvas);
        if (fullscreenExit && source == canvas && canvas != null && taskSurfaceSize != null
                && canvas.height() > canvas.width() && !rotatedActivities.containsKey(task.container())) {
            // Reveal the bottom of the fullscreen buffer as the slot grows, keeping the same
            // uniform scale on both axes and filling the slot's width throughout the handoff.
            int visibleHeight = Math.round((float) screenFrame.height() * canvas.width() / screenFrame.width());
            if (visibleHeight > 0 && visibleHeight < canvas.height()) {
                source = new Rect(0, 0, canvas.right, visibleHeight);
            }
        }
        // The top strip is a preview inside the host's orientation. The main/side
        // panes keep the app token's native rotation so the landscape page can use
        // the long axis of its pane instead of shrinking into an upright thumbnail.
        int tokenTurn = workspaceSlot && !fullscreenExit && !leashed && source != null
                ? workspaceTokenTurn(task, canvas, source, state, pinned) : 0;
        WorkspacePinnedRotation corrected = tokenTurn == 0 ? null : fitPinned(tokenTurn, source, screenFrame);
        WorkspaceTaskFrame.Fit fit = source == null ? null
                : corrected == null ? fitFrame(source, screenFrame) : corrected.fit();
        if (fit != null) {
            if (pinned && !leashed && !withhold) {
                Object activity = call(topActivity, task.container());
                // Do not resize the top page for transient geometry on an activity animation leash.
                if (activity != null && !isValid(animationLeash(activity))) {
                    int width = corrected == null ? source.width() : corrected.width();
                    int height = corrected == null ? source.height() : corrected.height();
                    state.pinnedContentAspectRatio = width > 0 && height > 0 ? (float) width / height : 0f;
                }
            }
            if (!withhold) applyInputCrop(transaction, task, state, fit,
                    corrected == null ? source.width() : corrected.width(),
                    corrected == null ? source.height() : corrected.height());
            if (workspaceSlot) logRenderRoute(task, state, withhold ? "await_draw" : fullscreenExit
                    ? "exit" : leashed ? "native_leash" : corrected != null ? "counter_rotate" : "native_fit",
                    pinned, screenFrame, source, fit.scale());
            // A native app may have children outside its buffer, including the vendor's
            // task navigation/caption layer. A canvas-sized crop is not redundant in Dock
            // mode: it keeps those children out of the host-owned footer below the slot.
            boolean dockClip = dockPresentation && !fullscreenExit && !leashed;
            if (dockClip != state.dockViewportClipped) {
                state.dockViewportClipped = dockClip;
                WorkspaceDiagnostics.info("dock_composition", "task=" + task.id()
                        + " clip=" + dockClip + " source=" + source.toShortString()
                        + " frame=" + screenFrame.toShortString());
            }
            if (dockClip || pinned || tokenTurn != 0 || (!leashed && !source.equals(canvas))) {
                // Clip all task descendants to the same viewport used for composition and input.
                // A native animation can own the parent leash while this local crop stays in place.
                WorkspaceSurfaceTransaction.crop(transaction, target, source);
                if (!state.cropped && !source.equals(canvas)) {
                    Log.d(WorkspaceSystemTaskEngine.TAG, "Fitted task #" + task.id()
                            + " from content=" + source + " in canvas=" + canvas + ", slot=" + screenFrame);
                }
                state.cropped = true;
            } else {
                restoreContentCrop(transaction, container, state);
            }
        }
        if (screenFrame == null) {
            if (state != null && state.transformed) {
                applyTaskScale(transaction, target, state, 1f);
                if (!leashed) {
                    call(relativePosition, container, position);
                    transaction.setPosition(target, position.x, position.y);
                }
            }
            if (state != null) {
                if (state.layered) taskLayers.restore(transaction, container, target);
                restoreContentCrop(transaction, container, state);
                clearInputCrop(transaction, container, state);
            }
            frames.remove(container);
        } else if (leashed) {
            // WM set the leash-local position and schedules traversal when the leash is removed.
            if (state.layered) {
                taskLayers.restore(transaction, container, target);
                state.layered = false;
            }
            if (state.transformed) {
                applyTaskScale(transaction, target, state, 1f);
                state.transformed = false;
            }
        } else {
            Rect parentBounds = call(bounds, nativeParent);
            // The task is the parent of its app windows. SurfaceFlinger uses the parent
            // transform for both composition and conversion of display input to window input.
            if (corrected != null) {
                WorkspaceSurfaceTransaction.matrix(transaction, target, corrected.xx(), corrected.xy(),
                        corrected.yx(), corrected.yy());
                transaction.setPosition(target, corrected.tx() - parentBounds.left,
                        corrected.ty() - parentBounds.top);
                if (state.workspaceTokenTurn != tokenTurn) {
                    Log.i(WorkspaceSystemTaskEngine.TAG, "Corrected workspace rotation: task=" + task.id()
                            + " pinned=" + pinned + " tokenTurn=" + tokenTurn
                            + " source=" + source.toShortString() + " slot=" + screenFrame.toShortString());
                }
                state.workspaceTokenTurn = tokenTurn;
            } else {
                applyTaskScale(transaction, target, state, fit.scale());
                transaction.setPosition(target, fit.x() - parentBounds.left - source.left * fit.scale(),
                        fit.y() - parentBounds.top - source.top * fit.scale());
            }
            state.transformed = true;
            if (!withhold) {
                state.lastPresentedScale = fit.scale();
                state.lastPresentedSource.set(source);
            } else {
                state.lastPresentedScale = 0f;
                state.lastPresentedSource.setEmpty();
            }
            Object layerAnchor = task.presentation.layerAnchor;
            SurfaceControl anchor = workspaceStackAnchor(layerAnchor);
            if (anchor != null && anchor.isValid()) {
                taskLayers.placeRelative(transaction, target, anchor, layer);
                state.layered = true;
            } else if (state.layered) {
                taskLayers.restore(transaction, container, target);
                state.layered = false;
            }
        }
        if (fit != null) stageTaskRotation(transaction, task);
    }

    private void preserveWorkspaceLeashFrame(SurfaceControl.Transaction transaction, Task task, FrameState state) {
        float scale = state.lastPresentedScale;
        if (state.workspaceTokenTurn == Surface.ROTATION_90) {
            WorkspaceSurfaceTransaction.matrix(transaction, state.surface, 0f, -scale, scale, 0f);
        } else if (state.workspaceTokenTurn == Surface.ROTATION_270) {
            WorkspaceSurfaceTransaction.matrix(transaction, state.surface, 0f, scale, -scale, 0f);
        } else {
            WorkspaceSurfaceTransaction.scale(transaction, state.surface, scale);
        }
        WorkspaceSurfaceTransaction.crop(transaction, state.surface, state.lastPresentedSource);
        state.cropped = true;
        if (state.layered) {
            taskLayers.restore(transaction, task.surfaceContainer(), state.surface);
            state.layered = false;
        }
        if (!state.holdingWorkspaceLeashFrame) {
            state.holdingWorkspaceLeashFrame = true;
            Log.i(WorkspaceSystemTaskEngine.TAG, "Retaining framed task during workspace leash #" + task.id());
        }
    }

    boolean isHoldingWorkspaceLeashFrame(Task task) {
        FrameState state = frames.get(task.surfaceContainer());
        return state != null && state.holdingWorkspaceLeashFrame
                && isValid(animationLeash(task.surfaceContainer()));
    }

    private static void applyTaskScale(SurfaceControl.Transaction transaction, SurfaceControl target,
                                       FrameState state, float scale) {
        if (state.workspaceTokenTurn != 0) {
            WorkspaceSurfaceTransaction.matrix(transaction, target, scale, 0f, 0f, scale);
            state.workspaceTokenTurn = 0;
        } else {
            WorkspaceSurfaceTransaction.scale(transaction, target, scale);
        }
    }

    private static WorkspacePinnedRotation fitPinned(int tokenTurn, Rect source, Rect frame) {
        return WorkspacePinnedRotation.fit(tokenTurn, source.left, source.top, source.right, source.bottom,
                frame.left, frame.top, frame.width(), frame.height());
    }

    float pinnedContentAspectRatio(Task task) {
        FrameState state = frames.get(task.surfaceContainer());
        return state == null ? 0f : state.pinnedContentAspectRatio;
    }

    private WorkspacePinnedRotation appliedPinnedRotation(Task task, Rect source, Rect frame) {
        FrameState state = frames.get(task.surfaceContainer());
        return state == null || state.workspaceTokenTurn == 0 || frame.isEmpty() ? null
                : fitPinned(state.workspaceTokenTurn, source, frame);
    }

    private int workspaceTokenTurn(Task task, Rect canvas, Rect source, FrameState state, boolean pinned) {
        RotatedActivity owned = rotatedActivities.get(task.container());
        if (owned == null || call(topActivity, task.container()) != owned.activity
                || read(taskRotation.transformState, owned.activity) != owned.transform) {
            return 0;
        }
        Rect activityBounds = call(bounds, owned.activity);
        int direction = (owned.baseRotation - owned.rotation) & 3;
        int relative = taskRotation.relativeRotation == null ? -1
                : (int) call(taskRotation.relativeRotation, owned.activity);
        String skipped = null;
        if (!pinned) skipped = "native-pane-orientation";
        else if (isValid(animationLeash(owned.activity))) skipped = "activity-animation";
        else if (direction != Surface.ROTATION_90 && direction != Surface.ROTATION_270) skipped = "not-quarter-turn";
        else if (canvas.width() >= canvas.height() || activityBounds.width() <= activityBounds.height()) {
            skipped = "canvas-or-activity-not-sideways";
        } else if ((relative == Surface.ROTATION_90 || relative == Surface.ROTATION_270)
                && relative != direction) {
            skipped = "framework-rotation-conflict";
        }
        // Rotation belongs to the already-validated fixed-rotation token. Relative position can
        // report zero when an OEM puts the rotation on a token leash instead of the activity's
        // direct parent. Shell's choice of where to stage that transform does not invalidate it.
        String diagnostic = (skipped == null ? "correct" : skipped) + " pinned=" + pinned
                + " base=" + owned.baseRotation + " target=" + owned.rotation + " relative=" + relative
                + " canvas=" + canvas.toShortString() + " activity=" + activityBounds.toShortString()
                + " source=" + source.toShortString();
        if (!diagnostic.equals(state.rotationDiagnostic)) {
            state.rotationDiagnostic = diagnostic;
            WorkspaceDiagnostics.info("window_rotation", "task=" + task.id()
                    + " decision=" + diagnostic);
        }
        return skipped == null ? direction : 0;
    }

    private void logRenderRoute(Task task, FrameState state, String route, boolean pinned,
                                Rect frame, Rect source, float scale) {
        String key = route + "/" + pinned + "/" + (state.inputCrop != null);
        if (key.equals(state.renderRoute)) return;
        state.renderRoute = key;
        WorkspaceDiagnostics.info("window_render", "task=" + task.id() + " route=" + route
                + " role=" + (pinned ? "pin" : "pane") + " frame=" + frame.toShortString()
                + " source=" + source.toShortString() + " scale=" + scale
                + " inputCrop=" + (state.inputCrop != null));
    }

    private SurfaceControl animationLeash(Object container) {
        return animationLeash == null ? (SurfaceControl) read(animatorLeash, read(surfaceAnimator, container))
                : call(animationLeash, container);
    }

    private void restoreContentCrop(SurfaceControl.Transaction transaction, Object container, FrameState state) {
        if (!state.cropped) return;
        if (isValid(state.surface)) {
            Point nativeCrop = taskSurfaceSize != null ? taskSurfaceSize.lastSize(container)
                    : taskRotation == null || taskRotation.viewport == null ? null
                    : (Point) read(taskRotation.viewport.lastSurfaceSize, container);
            Rect crop = nativeCrop != null && nativeCrop.x > 0 && nativeCrop.y > 0
                    ? new Rect(0, 0, nativeCrop.x, nativeCrop.y) : null;
            WorkspaceSurfaceTransaction.crop(transaction, state.surface, crop);
        }
        state.cropped = false;
    }

    void stageWorkspaceStatusBars(Object host, Collection<Task> tasks) {
        if (taskStatusBarParent == null || taskLayers == null || !onDefaultDisplay(host)) return;
        Object hostRoot = call(getRootTask, host);
        SurfaceControl anchor = call(surface, hostRoot);
        SurfaceControl destination = call(surface, call(parent, hostRoot));
        if (!isValid(anchor) || !isValid(destination)) return;
        SurfaceControl.Transaction transaction = syncTransaction(host);
        Map<Object, StatusBarLayer> next = new IdentityHashMap<>();
        stageStatusBarOwner(transaction, host, anchor, destination, next);
        stageStatusBarOwner(transaction, hostRoot, anchor, destination, next);
        for (Task task : tasks) {
            stageStatusBarOwner(transaction, task.container(), anchor, destination, next);
            stageStatusBarOwner(transaction, task.surfaceContainer(), anchor, destination, next);
        }
        // HyperOS can keep the visible app bar attached to the previous fullscreen task.
        Object associated = statusBarAssociation == null ? null : statusBarAssociation.task();
        stageStatusBarOwner(transaction, associated, anchor, destination, next);
        for (Map.Entry<Object, StatusBarLayer> entry : statusBarLayers.entrySet()) {
            if (!next.containsKey(entry.getKey())) entry.getValue().restore(transaction);
        }
        statusBarLayers.clear();
        statusBarLayers.putAll(next);
    }

    private void stageStatusBarOwner(SurfaceControl.Transaction transaction, Object owner,
                                     SurfaceControl anchor, SurfaceControl destination,
                                     Map<Object, StatusBarLayer> next) {
        if (owner == null || next.containsKey(owner) || !onDefaultDisplay(owner)) return;
        StatusBarLayer previous = statusBarLayers.remove(owner);
        StatusBarLayer staged = stageStatusBarContainer(transaction, owner, anchor, destination, previous);
        if (staged != null) next.put(owner, staged);
    }

    void clearWorkspaceStatusBarLayers() {
        if (statusBarLayers.isEmpty()) return;
        try (SurfaceControl.Transaction transaction = new SurfaceControl.Transaction()) {
            for (StatusBarLayer bar : statusBarLayers.values()) bar.restore(transaction);
            transaction.apply();
        }
        statusBarLayers.clear();
    }

    private StatusBarLayer stageStatusBarContainer(SurfaceControl.Transaction transaction, Object owner,
                                                   SurfaceControl anchor, SurfaceControl destination,
                                                   StatusBarLayer previous) {
        SurfaceControl bar = call(taskStatusBarParent, owner);
        SurfaceControl taskSurface = call(surface, owner);
        if (!isValid(bar) || !isValid(taskSurface) || !isValid(anchor) || !isValid(destination)) {
            if (previous != null) previous.restore(transaction);
            return null;
        }
        if (previous != null && previous.surface() == bar && previous.taskSurface() == taskSurface
                && previous.anchor() == anchor && previous.destination() == destination) return previous;
        if (previous != null) previous.restore(transaction);
        // HyperOS moves the status bar into this container as focus changes. Keep the
        // container in display coordinates while WindowManager still controls visibility.
        transaction.reparent(bar, destination);
        taskLayers.placeRelative(transaction, bar, anchor, WORKSPACE_STATUS_BAR_LAYER);
        Log.i(WorkspaceSystemTaskEngine.TAG, "Placed status bar container above workspace: " + owner);
        return new StatusBarLayer(bar, taskSurface, anchor, destination);
    }

    private static boolean isValid(SurfaceControl surface) {
        return surface != null && surface.isValid();
    }

    private void applyInputCrop(SurfaceControl.Transaction transaction, Task task, FrameState state,
                                WorkspaceTaskFrame.Fit fit, int width, int height) {
        if (inputCrops == null) return;
        Object anchor = task.presentation.layerAnchor;
        SurfaceControl parentSurface = call(surface, anchor);
        if (parentSurface == null || !parentSurface.isValid()) return;
        Rect anchorBounds = call(bounds, anchor);
        int left = Math.round(fit.x()) - anchorBounds.left;
        int top = Math.round(fit.y()) - anchorBounds.top;
        Rect frame = new Rect(left, top, Math.round(fit.x() + width * fit.scale()) - anchorBounds.left,
                Math.round(fit.y() + height * fit.scale()) - anchorBounds.top);
        if (state.inputCrop != null && state.inputFrame.equals(frame)) return;
        if (state.inputCrop == null) {
            // A bufferless child of Van's unscaled task supplies screen-space input bounds.
            // The hosted task's own crop and its input coordinate transform remain native.
            state.inputCrop = inputCrops.create(task.id(), parentSurface);
            transaction.setVisibility(state.inputCrop, true);
            inputCrops.refresh(call(displayContent, task.surfaceContainer()));
        }
        transaction.setPosition(state.inputCrop, frame.left, frame.top);
        WorkspaceSurfaceTransaction.crop(transaction, state.inputCrop,
                new Rect(0, 0, frame.width(), frame.height()));
        state.inputFrame.set(frame);
    }

    private void clearInputCrop(SurfaceControl.Transaction transaction, Object container, FrameState state) {
        if (state.inputCrop == null) return;
        sinkCrops.entrySet().removeIf(entry -> {
            if (entry.getValue() != state.inputCrop) return false;
            inputCrops.setHandleCrop(entry.getKey(), null);
            return true;
        });
        transaction.reparent(state.inputCrop, null);
        state.inputCrop.release();
        state.inputCrop = null;
        inputCrops.refresh(call(displayContent, container));
    }

    void forgetFrame(Task task) {
        if (task == null) return;
        clearTaskRotation(task);
        restoreCanvas(task);
        Object container = task.surfaceContainer();
        FrameState state = frames.remove(container);
        if (state == null || (!state.cropped && state.inputCrop == null && state.workspaceTokenTurn == 0)) return;
        try (SurfaceControl.Transaction transaction = new SurfaceControl.Transaction()) {
            if (state.workspaceTokenTurn != 0 && isValid(state.surface) && state.surface == call(surface, container)) {
                applyTaskScale(transaction, state.surface, state, 1f);
                if (call(parent, container) != null && !isValid(animationLeash(container))) {
                    call(relativePosition, container, position);
                    transaction.setPosition(state.surface, position.x, position.y);
                }
            }
            restoreContentCrop(transaction, container, state);
            clearInputCrop(transaction, container, state);
            transaction.apply();
        }
    }

    /** Keeps a fullscreen task's requested local bounds through WM configuration resolution. */
    static final class TaskViewport {
        final Method resolveLeafConfiguration;
        private final Method requestedBounds;
        private final Method resolvedConfiguration;
        private final Method setBounds;
        private final Method requestedConfiguration;
        private final Method changeRequestedConfiguration;
        private final Field windowConfiguration;
        private final Method windowBounds;
        private final Map<Object, ViewportOverride> overrides = new IdentityHashMap<>();

        private record ViewportOverride(Rect original, Rect target) {}

        TaskViewport(Class<?> task, Class<?> configurations) throws ReflectiveOperationException {
            resolveLeafConfiguration = WorkspacePlatformMethods.first(task,
                    new String[]{"resolveLeafTaskOnlyOverrideConfigs", "resolveLeafOnlyOverrideConfigs"},
                    new Class<?>[]{Configuration.class, Rect.class});
            requestedBounds = method(configurations, "getRequestedOverrideBounds");
            resolvedConfiguration = method(configurations, "getResolvedOverrideConfiguration");
            Method setUnchecked;
            Method getRequested = null;
            Method changeRequested = null;
            try {
                setUnchecked = method(task, "setBoundsUnchecked", Rect.class);
            } catch (NoSuchMethodException unavailable) {
                setUnchecked = null;
                getRequested = method(configurations, "getRequestedOverrideConfiguration");
                changeRequested = method(configurations, "onRequestedOverrideConfigurationChanged",
                        Configuration.class);
            }
            setBounds = setUnchecked;
            requestedConfiguration = getRequested;
            changeRequestedConfiguration = changeRequested;
            windowConfiguration = field(Configuration.class, "windowConfiguration");
            windowBounds = method(windowConfiguration.getType(), "getBounds");
        }

        void resolveBounds(Object task) {
            ViewportOverride viewport = overrides.get(task);
            if (viewport == null || !viewport.target().equals(call(requestedBounds, task))) return;
            // WM has resolved fullscreen policy. Resource/inset resolution runs after this hook.
            Object configuration = call(resolvedConfiguration, task);
            Rect bounds = call(windowBounds, read(windowConfiguration, configuration));
            bounds.set(viewport.target());
        }

        boolean owns(Object task) {
            return overrides.containsKey(task);
        }

        Rect originalBounds(Object task) {
            ViewportOverride previous = overrides.get(task);
            return previous == null ? new Rect((Rect) call(requestedBounds, task)) : previous.original();
        }

        boolean apply(Object task, Rect original, Rect target) {
            ViewportOverride previous = overrides.get(task);
            if (previous != null && previous.target().equals(target)
                    && target.equals(call(requestedBounds, task))) return false;
            if (target.equals(original) || (previous == null && target.equals(call(requestedBounds, task)))) {
                restore(task, true);
                return false;
            }
            overrides.put(task, new ViewportOverride(original, target));
            updateBounds(task, target);
            return true;
        }

        void restore(Object task, boolean attached) {
            ViewportOverride previous = overrides.remove(task);
            if (previous == null || !attached || !previous.target().equals(call(requestedBounds, task))) return;
            try {
                updateBounds(task, previous.original());
            } catch (RuntimeException failure) {
                overrides.put(task, previous);
                throw failure;
            }
        }

        private void updateBounds(Object task, Rect bounds) {
            if (setBounds != null) {
                call(setBounds, task, bounds);
                return;
            }
            // On Android 12, Task.setBounds clears bounds for fullscreen root tasks.
            Configuration override = new Configuration((Configuration) call(requestedConfiguration, task));
            Rect overrideBounds = call(windowBounds, read(windowConfiguration, override));
            overrideBounds.set(bounds);
            call(changeRequestedConfiguration, task, override);
        }
    }

    private record InputCropController(Method containerLayer, Method inputMonitor, Method updateInputWindows,
                                       Method setTouchableRegionCrop) {
        static InputCropController resolve(ClassLoader loader, Class<?> display) {
            try {
                Class<?> monitor = Class.forName("com.android.server.wm.InputMonitor", false, loader);
                Class<?> wrapper = Class.forName("com.android.server.wm.InputWindowHandleWrapper", false, loader);
                return new InputCropController(method(SurfaceControl.Builder.class, "setContainerLayer"),
                        method(display, "getInputMonitor"), method(monitor, "updateInputWindowsLw", boolean.class),
                        method(wrapper, "setTouchableRegionCrop", SurfaceControl.class));
            } catch (ReflectiveOperationException failure) {
                Log.w(WorkspaceSystemTaskEngine.TAG, "Workspace input crops unavailable", failure);
                return null;
            }
        }

        SurfaceControl create(int taskId, SurfaceControl parent) {
            SurfaceControl.Builder builder = new SurfaceControl.Builder().setParent(parent)
                    .setName("VanStep input crop #" + taskId);
            call(containerLayer, builder);
            return builder.build();
        }

        void setHandleCrop(Object handle, SurfaceControl crop) {
            call(setTouchableRegionCrop, handle, crop);
        }

        void refresh(Object display) {
            if (display != null) call(updateInputWindows, call(inputMonitor, display), true);
        }
    }

    void scheduleAnimation(Task task) {
        if (task != null) call(scheduleAnimation, task.surfaceContainer());
    }

    SurfaceControl.Transaction syncTransaction(Object container) {
        return call(syncTransaction, container);
    }

    private void restorePresentation(Task task) {
        Object container = task.surfaceContainer();
        if (isNativeFreeformTask(task.container())) {
            releaseNativeFreeform(task, syncTransaction(container));
            return;
        }
        boolean hadWorkspaceFrame = frames.containsKey(container);
        try {
            try {
                clearTaskRotation(task);
            } finally {
                try {
                    restoreCanvas(task);
                } finally {
                    setTaskTranslucent(container, task.presentation.wasForceTranslucent);
                }
            }
        } finally {
            if ((boolean) call(attached, container)) {
                SurfaceControl.Transaction transaction = syncTransaction(container);
                applyFrame(transaction, task, null, 0);
                if (hadWorkspaceFrame && taskSurfaceSize != null && hasSurface(container)) {
                    taskSurfaceSize.refresh(container, transaction);
                }
                scheduleAnimation(task);
            }
        }
    }

    void releaseNativeFreeform(Task task, SurfaceControl.Transaction transaction) {
        Object container = task.surfaceContainer();
        if (!frames.containsKey(container)) return;
        // Restore Van's own overrides in WM's transaction. Keep the OEM's task bounds,
        // ordering and animation leash in its control as soon as the mode changes.
        clearTaskRotation(task);
        restoreCanvas(task);
        setTaskTranslucent(container, task.presentation.wasForceTranslucent);
        applyFrame(transaction, task, null, 0);
        Log.i(WorkspaceSystemTaskEngine.TAG, "Released workspace task #" + task.id() + " to native freeform");
    }

    private record TaskSurfaceSize(Method update, Field lastSize) {
        static TaskSurfaceSize resolve(Class<?> tasks, Class<?> fragment) {
            try {
                Method update = taskMethod(tasks, fragment, "updateSurfaceSize", SurfaceControl.Transaction.class);
                Field lastSize;
                try {
                    lastSize = field(fragment, "mLastSurfaceSize");
                } catch (NoSuchFieldException movedToTask) {
                    lastSize = field(tasks, "mLastSurfaceSize");
                }
                Log.i(WorkspaceSystemTaskEngine.TAG, "Enabled native task surface size refresh");
                return new TaskSurfaceSize(update, lastSize);
            } catch (NoSuchMethodException | NoSuchFieldException unavailable) {
                Log.w(WorkspaceSystemTaskEngine.TAG, "Native task surface size refresh unavailable");
                return null;
            }
        }

        void refresh(Object task, SurfaceControl.Transaction transaction) {
            // Reapply the native crop in the same transaction as the workspace transform release.
            lastSize(task).set(-1, -1);
            call(update, task, transaction);
        }

        Point lastSize(Object task) { return (Point) read(lastSize, task); }
    }

    void refreshTaskRotation(Task task, int sensorRotation) {
        if (taskRotation == null || task.home()) return;
        Object container = task.container();
        Object activity = call(topActivity, container);
        Object display = call(displayContent, container);
        if (activity == null || display == null) {
            clearTaskRotation(task);
            return;
        }
        Object rotationPolicy = call(taskRotation.displayRotation, display);
        int displayRotation = call(taskRotation.rotation, rotationPolicy);
        int landscape = call(taskRotation.landscape, rotationPolicy);
        int seascape = call(taskRotation.seascape, rotationPolicy);
        int orientation = call(taskRotation.overrideOrientation, activity);
        RotatedActivity previous = rotatedActivities.get(container);
        int targetRotation = switch (orientation) {
            case ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE -> seascape;
            case ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
                 ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
                 ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE -> {
                if (sensorRotation == landscape || sensorRotation == seascape) yield sensorRotation;
                if (previous != null && previous.activity == activity) yield previous.rotation;
                yield displayRotation == seascape ? seascape : landscape;
            }
            default -> displayRotation;
        };
        Object nativeTransform = read(taskRotation.transformState, activity);
        if (previous != null && previous.activity == activity && previous.transform == nativeTransform
                && previous.rotation == targetRotation && previous.baseRotation == displayRotation) return;
        clearTaskRotation(task);
        if (targetRotation == displayRotation || read(taskRotation.transformState, activity) != null) return;
        // A fixed-rotation token uses display-sized frames. Release the portrait viewport first.
        restoreCanvas(task);

        try {
            // The fixed-rotation frames belong to this token. The display keeps its current rotation.
            call(taskRotation.startTransform, display, activity, targetRotation);
        } finally {
            Object transform = read(taskRotation.transformState, activity);
            if (transform != null) {
                rotatedActivities.put(container, new RotatedActivity(activity, transform,
                        targetRotation, displayRotation));
            }
            call(taskRotation.layoutNeeded, display);
            scheduleAnimation(task);
        }
        Log.i(WorkspaceSystemTaskEngine.TAG, "Workspace task #" + task.id() + " local rotation="
                + targetRotation + ", display rotation=" + displayRotation + ", app bounds="
                + call(bounds, activity));
    }

    private void stageTaskRotation(SurfaceControl.Transaction transaction, Task task) {
        RotatedActivity rotated = rotatedActivities.get(task.container());
        if (rotated == null || !taskRotation.needsSurfaceRotation(rotated.activity)
                || read(taskRotation.transformState, rotated.activity) != rotated.transform
                || animationLeash(rotated.activity) != null) return;
        if (taskRotation.updateLegacySurfacePosition != null) {
            // Android 12 applies the token's SeamlessRotator and owns its cleanup.
            call(taskRotation.updateLegacySurfacePosition, rotated.activity, transaction);
            return;
        }
        if (call(taskRotation.fixedRotationLeash, rotated.activity) != null) return;
        SurfaceControl target = call(surface, rotated.activity);
        if (target == null || !target.isValid()) return;
        int delta = call(taskRotation.relativeRotation, rotated.activity);
        if (delta == Surface.ROTATION_0) return;
        // Shell supplies this matrix during display transitions. For a single window, apply it
        // to its token so the rotated buffer and input share the native transform.
        call(taskRotation.rotateSurface, rotated.activity, transaction, delta, null);
        rotated.surface = target;
    }

    boolean ownsLocalRotation(Object activity) {
        if (rotatedActivities.isEmpty()) return false;
        RotatedActivity rotated = rotatedActivities.get(call(activityTask, activity));
        return rotated != null && rotated.activity == activity
                && read(taskRotation.transformState, activity) == rotated.transform;
    }

    Object finishingRotationTask() {
        return Thread.holdsLock(lock) ? finishingRotationTask : null;
    }

    private void clearTaskRotation(Task task) {
        // Release ownership before invoking WM's cleanup so the display hook lets this call through.
        RotatedActivity rotated = rotatedActivities.remove(task.container());
        if (rotated == null) return;
        Object activity = rotated.activity;
        if (read(taskRotation.transformState, activity) == rotated.transform) {
            Object previous = finishingRotationTask;
            finishingRotationTask = task.container();
            try {
                call(taskRotation.finishTransform, activity);
            } finally {
                finishingRotationTask = previous;
                if (read(taskRotation.transformState, activity) == rotated.transform) {
                    rotatedActivities.put(task.container(), rotated);
                }
            }
            if (call(parent, activity) != null) taskRotation.ensureConfiguration(activity);
        }
        SurfaceControl target = rotated.surface;
        if (target != null && target.isValid() && target.equals(call(surface, activity))
                && read(taskRotation.transformState, activity) == null) {
            SurfaceControl.Transaction transaction = syncTransaction(activity);
            call(taskRotation.setMatrix, transaction, target, 1f, 0f, 0f, 1f);
            if (call(parent, activity) != null && animationLeash(activity) == null) {
                call(relativePosition, activity, position);
                transaction.setPosition(target, position.x, position.y);
            }
        }
        Object display = call(displayContent, activity);
        if (display != null) {
            call(taskRotation.layoutNeeded, display);
            scheduleAnimation(task);
        }
        Log.i(WorkspaceSystemTaskEngine.TAG, "Cleared local rotation for workspace task #" + task.id());
    }

    private static final class RotatedActivity {
        final Object activity;
        final Object transform;
        final int rotation;
        final int baseRotation;
        SurfaceControl surface;

        RotatedActivity(Object activity, Object transform, int rotation, int baseRotation) {
            this.activity = activity;
            this.transform = transform;
            this.rotation = rotation;
            this.baseRotation = baseRotation;
        }
    }

    private record RotatedViewport(Method rotateBounds, Field lastSurfaceSize) {
        static RotatedViewport resolve(ClassLoader loader) {
            try {
                Class<?> rotationUtils = Class.forName("android.util.RotationUtils", false, loader);
                Class<?> task = Class.forName("com.android.server.wm.Task", false, loader);
                return new RotatedViewport(method(rotationUtils, "rotateBounds", Rect.class, Rect.class,
                        int.class, int.class), field(task, "mLastSurfaceSize"));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                Log.w(WorkspaceSystemTaskEngine.TAG, "Workspace rotated viewport unavailable", failure);
                return null;
            }
        }
    }

    private record TaskRotation(Method displayRotation, Method rotation, Method landscape, Method seascape,
                                Method overrideOrientation, Field transformState, Method startTransform,
                                Method finishTransform, Method ensureConfiguration, Method reportOrientation,
                                Method layoutNeeded, Field controller, Method shellEnabled, Method shellRotation,
                                Method relativeRotation, Method rotateSurface, Method fixedRotationLeash,
                                Method setMatrix, RotatedViewport viewport, Method updateLegacySurfacePosition) {
        void reportActivityOrientation(Object activity) {
            if (reportOrientation.getParameterCount() == 0) call(reportOrientation, activity);
            else call(reportOrientation, activity, activity);
        }

        static TaskRotation resolve(ClassLoader loader, Class<?> display, Class<?> containers, Class<?> activities,
                                    Method orientation) {
            try {
                Class<?> token = activities.getSuperclass();
                Class<?> rotation = Class.forName("com.android.server.wm.DisplayRotation", false, loader);
                Field controller = null;
                Method shellEnabled = null;
                Method shellRotation = null;
                Method relativeRotation = null;
                Method rotateSurface = null;
                Method fixedRotationLeash = null;
                Method updateLegacySurfacePosition = null;
                try {
                    relativeRotation = method(containers, "getRelativeDisplayRotation");
                    rotateSurface = method(containers, "updateSurfaceRotation",
                            SurfaceControl.Transaction.class, int.class, SurfaceControl.class);
                    fixedRotationLeash = method(token, "getFixedRotationLeash");
                    controller = field(containers, "mTransitionController");
                    shellEnabled = method(controller.getType(), "isShellTransitionsEnabled");
                    try {
                        shellRotation = method(controller.getType(), "useShellTransitionsRotation");
                    } catch (NoSuchMethodException ignored) {
                        // The platform can expose Shell transitions without separate rotation.
                    }
                } catch (NoSuchMethodException | NoSuchFieldException unavailable) {
                    updateLegacySurfacePosition = token.getDeclaredMethod("updateSurfacePosition",
                            SurfaceControl.Transaction.class);
                    updateLegacySurfacePosition.setAccessible(true);
                }
                Method ensure = WorkspacePlatformMethods.first(activities, new String[]{"ensureActivityConfiguration"},
                        new Class<?>[]{}, new Class<?>[]{int.class, boolean.class});
                Method reportOrientation = optionalMethod(activities, "reportDescendantOrientationChangeIfNeeded");
                if (reportOrientation == null) {
                    reportOrientation = method(activities, "onDescendantOrientationChanged", containers);
                }
                TaskRotation support = new TaskRotation(method(display, "getDisplayRotation"), method(rotation, "getRotation"),
                        method(rotation, "getLandscapeRotation"), method(rotation, "getSeascapeRotation"),
                        orientation, field(token, "mFixedRotationTransformState"),
                        method(display, "startFixedRotationTransform", token, int.class),
                        method(token, "finishFixedRotationTransform"), ensure,
                        reportOrientation, method(display, "setLayoutNeeded"),
                        controller, shellEnabled, shellRotation, relativeRotation, rotateSurface, fixedRotationLeash,
                        method(SurfaceControl.Transaction.class, "setMatrix", SurfaceControl.class,
                                float.class, float.class, float.class, float.class), RotatedViewport.resolve(loader),
                        updateLegacySurfacePosition);
                Log.i(WorkspaceSystemTaskEngine.TAG, "Resolved workspace local display frames");
                return support;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                Log.w(WorkspaceSystemTaskEngine.TAG, "Workspace local display frames unavailable", failure);
                return null;
            }
        }

        boolean needsSurfaceRotation(Object activity) {
            if (updateLegacySurfacePosition != null) return true;
            Object transitions = read(controller, activity);
            return !(boolean) call(shellEnabled, transitions)
                    || (shellRotation != null && (boolean) call(shellRotation, transitions));
        }

        void ensureConfiguration(Object activity) {
            if (ensureConfiguration.getParameterCount() == 0) call(ensureConfiguration, activity);
            else call(ensureConfiguration, activity, 0, false);
        }
    }

    /** Use the native layer caches as the restoration source without changing their values. */
    private record TaskLayers(Method setRelativeLayer, Field lastLayer, Field lastRelativeLayer) {
        static TaskLayers resolve(Class<?> containers) {
            try {
                return new TaskLayers(method(SurfaceControl.Transaction.class, "setRelativeLayer",
                        SurfaceControl.class, SurfaceControl.class, int.class),
                        field(containers, "mLastLayer"), field(containers, "mLastRelativeToLayer"));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                Log.w(WorkspaceSystemTaskEngine.TAG, "Cannot resolve native workspace task layering", failure);
                return null;
            }
        }

        void placeRelative(SurfaceControl.Transaction transaction, SurfaceControl target,
                           SurfaceControl host, int layer) {
            call(setRelativeLayer, transaction, target, host, layer);
        }

        void restore(SurfaceControl.Transaction transaction, Object container, SurfaceControl target) {
            int layer = (int) read(lastLayer, container);
            SurfaceControl relativeTo = (SurfaceControl) read(lastRelativeLayer, container);
            if (relativeTo != null && relativeTo.isValid()) {
                call(setRelativeLayer, transaction, target, relativeTo, layer);
            } else {
                transaction.setLayer(target, layer);
            }
        }
    }

    private Object lookup(int id) {
        return id < 0 ? null : call(taskById, root, id, ATTACHED_TASKS_ONLY);
    }

    Object defaultDisplay() {
        return call(displayById, root, Display.DEFAULT_DISPLAY);
    }

    private boolean onDefaultDisplay(Object container) {
        Object display = call(displayContent, container);
        return display != null && display == defaultDisplay();
    }

    private boolean canManage(Object container, boolean fromHome) {
        return container != null && (boolean) call(attached, container) && onDefaultDisplay(container)
                && (boolean) call(leafTask, container) && !(boolean) read(organizerCreated, container)
                && (int) call(mode, container) != PINNED
                && (fromHome ? (boolean) call(home, container)
                : (boolean) call(standard, container) && (boolean) call(rootTask, container));
    }

    private boolean matches(RunningTaskInfo info, ComponentName expected, int userId) {
        return info.isRunning && expected != null && !HOST.equals(expected) && expected.equals(info.topActivity)
                && (int) read(infoUser, info) == userId && (int) read(infoDisplay, info) == Display.DEFAULT_DISPLAY;
    }

    private static RuntimeException combine(RuntimeException failure, RuntimeException next) {
        if (failure == null) return next;
        if (failure != next) failure.addSuppressed(next);
        return failure;
    }

    private static Method taskMethod(Class<?> task, Class<?> fragment, String name, Class<?>... args)
            throws NoSuchMethodException {
        try {
            return method(task, name, args);
        } catch (NoSuchMethodException movedToFragment) {
            return method(fragment, name, args);
        }
    }

    private static Method method(Class<?> owner, String name, Class<?>... args) throws NoSuchMethodException {
        return WorkspacePlatformMethods.method(owner, name, args);
    }

    private static Method optionalMethod(Class<?> owner, String name, Class<?>... args) {
        try {
            return method(owner, name, args);
        } catch (NoSuchMethodException unavailable) {
            return null;
        }
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        return WorkspacePlatformMethods.field(owner, name);
    }

    private static Field optionalField(Class<?> owner, String name) {
        try {
            return field(owner, name);
        } catch (NoSuchFieldException unavailable) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T call(Method method, Object target, Object... args) {
        try {
            return (T) method.invoke(target, args);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(method.toString(), e);
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof RuntimeException runtime) throw runtime;
            if (e.getCause() instanceof Error error) throw error;
            throw new IllegalStateException(method.toString(), e.getCause());
        }
    }

    private static Object read(Field field, Object target) {
        try {
            return field.get(target);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(field.toString(), e);
        }
    }
}
