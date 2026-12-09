package com.hyper.onestep;

import android.animation.ObjectAnimator;
import android.annotation.SuppressLint;
import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.Dialog;
import android.app.WallpaperManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ClipDescription;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.os.UserHandle;
import android.os.UserManager;
import android.provider.Settings;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Display;
import android.view.DragEvent;
import android.view.DragAndDropPermissions;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.ViewGroup;
import android.view.ViewPropertyAnimator;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.webkit.MimeTypeMap;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.view.OneShotPreDrawListener;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.hyper.onestep.data.settings.OneStepSettings;
import com.hyper.onestep.data.settings.OneStepSettingsStore;
import com.hyper.onestep.data.settings.WorkspaceActivation;
import com.hyper.onestep.data.settings.WorkspaceExperimentalSettings;
import com.hyper.onestep.data.settings.TopAppListPolicy;
import com.hyper.onestep.data.apps.LauncherAppRepository;
import com.hyper.onestep.feature.embedding.EmbeddedAppHost;
import com.hyper.onestep.feature.embedding.WorkspaceTaskClient;
import com.hyper.onestep.feature.embedding.WorkspaceTaskHost;
import com.hyper.onestep.feature.embedding.WorkspaceHostedTaskProvider;
import com.hyper.onestep.feature.embedding.WindowAnimationSurface;
import com.hyper.onestep.feature.tasks.WorkspaceTaskHistoryEntry;
import com.hyper.onestep.feature.tasks.WorkspaceWindowProtocol;
import com.hyper.onestep.feature.embedding.ShelfTaskHost;
import com.hyper.onestep.feature.embedding.DefaultHomeRoutingPolicy;
import com.hyper.onestep.feature.embedding.EmbeddedStartEpochStore;
import com.hyper.onestep.feature.embedding.HostedDisplayRotationController;
import com.hyper.onestep.feature.drag.ImageDragSessionController;
import com.hyper.onestep.feature.drag.ImageDragBridgeRegistry;
import com.hyper.onestep.feature.drag.ImageDragFeatureGate;
import com.hyper.onestep.feature.drag.ImageDragShareTarget;
import com.hyper.onestep.feature.drag.ImageDragSourcePolicy;
import com.hyper.onestep.feature.drag.ImageFileNamePolicy;
import com.hyper.onestep.feature.drag.ImageShareTargetPolicy;
import com.hyper.onestep.feature.logging.SessionLogRecorder;
import com.hyper.onestep.feature.logging.WorkspaceDiagnostics;
import com.hyper.onestep.feature.tasks.RunningTaskAppResolver;
import com.hyper.onestep.feature.tasks.WorkspaceRunningTask;
import com.hyper.onestep.feature.tasks.WorkspaceTaskChanges;
import com.hyper.onestep.model.LauncherApp;
import com.hyper.onestep.dragshare.HyperDragDropBridge;
import com.hyper.onestep.model.PinnedTaskState;
import com.hyper.onestep.system.root.PersistentRootShell;
import com.hyper.onestep.system.root.ShellCommandResult;
import com.leaf.hyperdragshare.codex.TextSegmentationActivity;
import com.hyper.onestep.system.ui.SystemUiController;
import com.hyper.onestep.ui.background.BlurredBackgroundView;
import com.hyper.onestep.ui.gesture.CornerTriggerGesturePolicy;
import com.hyper.onestep.ui.gesture.WorkspaceEdgeBackGesture;
import com.hyper.onestep.ui.settings.OneStepSettingsPage;
import com.hyper.onestep.ui.settings.SettingsPanelController;
import com.hyper.onestep.ui.topbar.TopPanelController;
import com.hyper.onestep.SidebarController;
import com.hyper.onestep.SidebarMode;
import com.hyper.onestep.lsp.MultiTaskController;
import com.hyper.onestep.util.MimeUtils;
import com.hyper.onestep.util.RecentClipManager;
import com.hyper.onestep.view.ContentView;
import com.hyper.onestep.ui.widget.AppShortcutView;
import com.hyper.onestep.ui.widget.TopAppStripAdapter;
import com.hyper.onestep.ui.window.AppLaunchPlacement;
import com.hyper.onestep.ui.window.MainPaneFullscreenPolicy;
import com.hyper.onestep.ui.window.OneStepWindowView;
import com.hyper.onestep.ui.window.SlotShelfAnimationController;
import com.hyper.onestep.ui.window.StagedSlotResumeController;
import com.hyper.onestep.ui.window.WindowAnimationController;
import com.hyper.onestep.ui.window.WorkspaceExperimentalLayout;
import com.hyper.onestep.ui.window.SideWindowViewport;
import com.hyper.onestep.ui.window.PinnedWindowLayout;
import com.hyper.onestep.ui.window.WorkspacePinnedPresentationPolicy;
import com.hyper.onestep.ui.window.WorkspaceWindowMoveOverlay;
import com.hyper.onestep.ui.window.WindowLayoutCalculator;
import com.hyper.onestep.ui.window.WindowLayoutModePolicy;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.function.Consumer;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

import static com.hyper.onestep.data.settings.OneStepSettings.CORNER_TRIGGER_SENSITIVITY_DEFAULT;
import static com.hyper.onestep.data.settings.OneStepSettings.ONE_STEP_TRIGGER_AREA_SCALE_DEFAULT;
import static com.hyper.onestep.data.settings.OneStepSettings.DEFAULT_SIDE_WINDOWS;
import static com.hyper.onestep.data.settings.OneStepSettings.MAX_SIDE_WINDOWS;
import static com.hyper.onestep.data.settings.OneStepSettings.TOP_APP_ICON_SCALE_DEFAULT;
import static com.hyper.onestep.data.settings.OneStepSettings.TOP_APP_ICON_SIZE_DEFAULT_DP;
import static com.hyper.onestep.data.settings.OneStepSettings.TOP_APP_STRIP_SPACING_SCALE_DEFAULT;
import static com.hyper.onestep.data.settings.OneStepSettings.TOP_APP_STRIP_VERTICAL_PADDING_SCALE_DEFAULT;
import static com.hyper.onestep.data.settings.OneStepSettings.TOP_NAV_CONTENT_HEIGHT_DP;
import static com.hyper.onestep.data.settings.OneStepSettings.TOP_NAV_VERTICAL_MARGIN_SCALE_DEFAULT;
import static com.hyper.onestep.data.settings.OneStepSettings.sanitizeCornerTriggerSensitivity;
import static com.hyper.onestep.data.settings.OneStepSettings.oneStepTriggerAreaSizeDp;
import static com.hyper.onestep.data.settings.OneStepSettings.sanitizeSideWindowCount;
import static com.hyper.onestep.data.settings.OneStepSettings.sanitizeTopAppIconScale;
import static com.hyper.onestep.data.settings.OneStepSettings.sanitizeTopAppStripSpacingScale;
import static com.hyper.onestep.data.settings.OneStepSettings.sanitizeTopAppStripVerticalPaddingScale;
import static com.hyper.onestep.data.settings.OneStepSettings.sanitizeOneStepTriggerAreaScale;
import static com.hyper.onestep.data.settings.OneStepSettings.sanitizeTopNavVerticalMarginScale;

public class MainActivity extends Activity {
    private static final String TAG = "VanStep";
    private static final String ACTION_OPLUS_SKIN_CHANGED =
            "oplus.intent.action.SKIN_CHANGED";
    private static final String ACTION_MIUI_THEME_CHANGED =
            "miui.intent.action.THEME_CHANGED";
    private static final String ACTION_SMARTISAN_ICONS_CHANGED =
            "com.smartisanos.launcher.update_icon";
    private static final String ACTION_OVERLAY_CHANGED =
            "android.intent.action.OVERLAY_CHANGED";
    private static final int LAUNCHER_APP_LOAD_CACHED = 0;
    private static final int LAUNCHER_APP_LOAD_RELOAD = 1;
    private static final int LAUNCHER_APP_LOAD_THEME_REFRESH = 2;
    static final String EXTRA_DEFAULT_DISPLAY_RELAY_ATTEMPTED =
            "com.hyper.onestep.extra.DEFAULT_DISPLAY_RELAY_ATTEMPTED";
    private static WeakReference<MainActivity> defaultDisplayInstance =
            new WeakReference<>(null);

    public static boolean acceptHyperDragText(String text) {
        MainActivity activity = defaultDisplayInstance.get();
        if (activity == null || activity.activityDestroyed || TextUtils.isEmpty(text)) {
            return false;
        }
        activity.runOnUiThread(() ->
                activity.deliverDraggedTextToSlot(activity.activeMainSlot, text));
        return true;
    }

    public static boolean launchTextSegmentationFromHost(String text, int touchX, int touchY) {
        MainActivity activity = defaultDisplayInstance.get();
        if (activity == null || activity.activityDestroyed || TextUtils.isEmpty(text)) {
            return false;
        }
        activity.runOnUiThread(() -> activity.startTextSegmentationInTask(text, touchX, touchY));
        return true;
    }

    /** Handles commands from app components on the main thread. */
    static boolean handleExternalWorkspaceCommand(Boolean targetMode) {
        MainActivity activity = defaultDisplayInstance.get();
        return activity != null && !activity.activityDestroyed && !activity.isFinishing()
                && activity.applyExternalWorkspaceCommand(targetMode);
    }

    private boolean applyExternalWorkspaceCommand(Boolean targetMode) {
        boolean queued = pendingWorkspaceSide != WorkspaceLaunch.NO_SIDE;
        boolean opening = !exitAfterWorkspaceHandoff && workspaceTaskHandoffPending;
        boolean open = multiWindowMode && !exitOneStepPending && !workspaceBackgroundReturnPending;
        boolean shouldOpen = targetMode != null ? targetMode : !(queued || opening || open);
        if (shouldOpen) {
            exitAfterWorkspaceHandoff = false;
            return activityResumed && (queued || opening || open);
        }
        pendingWorkspaceSide = WorkspaceLaunch.NO_SIDE;
        pendingWorkspaceForeground = null;
        if (workspaceTaskHandoffPending) {
            exitAfterWorkspaceHandoff = true;
        } else if (open) {
            exitOneStepMode();
        } else if (queued && !exitOneStepPending && !workspaceBackgroundReturnPending) {
            cancelGestureEntry();
        }
        return true;
    }

    private static final String STATE_WORKSPACE_SIDE = "workspace.pendingSide";
    private int pendingWorkspaceSide = WorkspaceLaunch.NO_SIDE;
    private OneShotPreDrawListener workspaceEntryPreDraw;
    private boolean workspaceTaskHandoffPending;
    private boolean exitAfterWorkspaceHandoff;
    private WorkspaceLaunch.ForegroundTask pendingWorkspaceForeground;
    private Runnable pendingGestureHistoryRestore;
    private boolean workspaceBackgroundReturnPending;

    private boolean canDispatchWorkspaceEntry() {
        return pendingWorkspaceSide != WorkspaceLaunch.NO_SIDE && activityResumed && !activityDestroyed
                && workspace != null && !workspaceTaskHandoffPending
                && !workspaceBackgroundReturnPending && !exitOneStepPending
                && (workspaceTaskClient == null || !workspaceTaskClient.isConnecting());
    }

    private void scheduleWorkspaceEntry() {
        if (workspaceEntryPreDraw != null || !canDispatchWorkspaceEntry()) return;
        workspaceEntryPreDraw = OneShotPreDrawListener.add(workspace, () -> {
            workspaceEntryPreDraw = null;
            if (!canDispatchWorkspaceEntry() || workspace.getWidth() == 0
                    || workspace.getHeight() == 0) return;
            int side = pendingWorkspaceSide;
            pendingWorkspaceSide = WorkspaceLaunch.NO_SIDE;
            WorkspaceLaunch.ForegroundTask foreground = pendingWorkspaceForeground;
            pendingWorkspaceForeground = null;
            if (side != WorkspaceLaunch.NO_SIDE && !multiWindowMode) {
                enterOneStepMode(side == WorkspaceLaunch.LEFT, foreground);
                Log.i(TAG, "Opened standalone workspace, side=" + side);
            }
        });
        workspace.invalidate();
    }

    private void startTextSegmentationInTask(String text, int touchX, int touchY) {
        if (activityDestroyed) {
            return;
        }
        Intent intent = TextSegmentationActivity.createIntent(text, touchX, touchY);
        intent.setFlags(intent.getFlags() & ~Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(intent);
        } catch (RuntimeException e) {
            Log.w(TAG, "In-task segmentation launch failed; retry as new task", e);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        }
    }
    private static final int MAX_WINDOWS = WorkspaceWindowProtocol.MAX_TASKS;
    private static final int REQUEST_PICK_BACKGROUND = 42;
    private static final int TOP_MEDIA_AREA_MIN_HEIGHT_DP = 116;
    private static final long PIP_MONITOR_INTERVAL_MS = 900L;
    private static final long PIP_MONITOR_RETRY_INTERVAL_MS = 2400L;
    private static final long PIP_MONITOR_IDLE_INTERVAL_MS = 4000L;
    private static final long RUNNING_TASK_MONITOR_INTERVAL_MS = 1500L;
    private static final long RUNNING_TASK_MONITOR_RETRY_INTERVAL_MS = 4000L;
    private static final long RUNNING_TASK_EVENT_REFRESH_DELAY_MS = 64L;
    private static final long SUPERSEDED_DISPLAY_RELEASE_GRACE_MS = 5000L;
    private static final int TOP_NAV_VERTICAL_SPACING_DEFAULT_DP = 20;
    private static final int TOP_BAR_HEIGHT_DEFAULT_DP = 74;
    private static final int TOP_NAV_BUTTON_SIZE_DP = 26;
    private static final int TOP_NAV_BUTTON_SPACING_DP = 8;
    private static final int TOP_NAV_ICON_SIZE_DP = 20;
    private static final int MAIN_PANE_SWAP_BUTTON_WIDTH_DP = 40;
    private static final int MAIN_PANE_SWAP_BUTTON_HEIGHT_DP = 64;
    private static final int MAIN_PANE_SWAP_ICON_HORIZONTAL_PADDING_DP = 10;
    private static final int MAIN_PANE_SWAP_ICON_VERTICAL_PADDING_DP = 12;
    private static final int MEDIA_ROOT_COMMAND_TIMEOUT_SECONDS = 8;
    private static final String[] KERNEL_SU_MANAGER_PACKAGES = {
            "me.weishu.kernelsu",
            "com.rifsxd.ksunext"
    };
    private static final int EMBEDDED_START_RETRY_MS = 25;
    private static final int EMBEDDED_START_MAX_RETRIES = 120;
    private static final int WINDOW_FRAME_SWITCH_ANIMATION_MS = 200;
    private static final long RAPID_MAIN_SLOT_SWITCH_WINDOW_MS = 800L;
    private long lastWindowFrameSwitchAtUptimeMs;
    private static final int TOP_APP_REORDER_ANIMATION_MS = 220;
    private static final long WINDOW_SWITCH_IDLE_WARMUP_THRESHOLD_MS = 3000L;
    private static final int SIDE_DISMISS_DISTANCE_DP = 48;
    private static final int SIDE_DISMISS_SETTLE_MS = 180;
    private static final int WINDOW_SCALE_APPEAR_MS = 240;
    private static final float WINDOW_SCALE_APPEAR_START = 0.82f;
    private static final int MAIN_APP_REPLACE_FADE_OUT_MS = 160;
    private static final int CORNER_TRIGGER_DISTANCE_DEFAULT_DP = 36;
    private static final int CORNER_TRIGGER_PREVIEW_HIDE_DELAY_MS = 2000;
    private static final int EXIT_FULLSCREEN_LAYOUT_DELAY_MS = 180;
    private static final int EMBEDDED_LAYOUT_REFRESH_DELAY_MS = 320;
    private static final int VIRTUAL_DISPLAY_MIN_SHORT_EDGE_PX = 1080;
    private static final long POST_ANIMATION_NON_CRITICAL_WORK_DELAY_MS = 64L;
    private static final long CROSS_APP_ROUTE_RETRY_MS = 60L;
    private static final long HOSTED_DISPLAY_FOCUS_DELAY_MS = 80L;
    private static final int MAX_PENDING_CROSS_APP_ROUTES = 8;
    private static final long IMAGE_DRAG_CACHE_TTL_MS = 10L * 60L * 1000L;
    private static final long IMAGE_DRAG_CALLBACK_TIMEOUT_MS = 5000L;
    private static final int IMAGE_DRAG_SHARE_ANIMATION_MS = 180;
    static final String EXTRA_IMAGE_SHARE_ROUTE =
            "com.hyper.onestep.extra.IMAGE_SHARE_ROUTE";
    static final String EXTRA_IMAGE_SHARE_WAIT_FOR_APP_READY =
            "com.hyper.onestep.extra.IMAGE_SHARE_WAIT_FOR_APP_READY";
    private static final long MAX_SHARED_IMAGE_BYTES = 512L * 1024L * 1024L;
    private static final int DEFERRED_MEDIA_SESSION_REFRESH = 1;
    private static final int DEFERRED_MEDIA_UI_REFRESH = 1 << 1;
    private static final int DEFERRED_PLAYLIST_REFRESH = 1 << 2;
    private static final int DEFERRED_TOP_COMPONENT_REFRESH = 1 << 3;
    
    
    private static final String[] REQUIRED_EMBEDDING_PERMISSIONS = {
            "android.permission.ACTIVITY_EMBEDDING",
            "android.permission.MANAGE_ACTIVITY_TASKS",
            "android.permission.MANAGE_ACTIVITY_STACKS",
            "android.permission.INTERNAL_SYSTEM_WINDOW",
            "android.permission.REAL_GET_TASKS",
            "android.permission.START_ACTIVITIES_FROM_BACKGROUND",
            "android.permission.ADD_TRUSTED_DISPLAY",
            "android.permission.MEDIA_CONTENT_CONTROL",
            "android.permission.STATUS_BAR"
    };

    private final LauncherApp[] windowApps = new LauncherApp[MAX_WINDOWS];
    private final OneStepWindowView[] windowViews = new OneStepWindowView[MAX_WINDOWS];
    private final EmbeddedAppHost[] embeddedHosts = new EmbeddedAppHost[MAX_WINDOWS];
    private final int[] embeddedSyncGenerations = new int[MAX_WINDOWS];
    private final boolean[] embeddedSlotClosing = new boolean[MAX_WINDOWS];

    private final LauncherApp[] releasedToForegroundApps = new LauncherApp[MAX_WINDOWS];
    private final int[] releasedToForegroundTaskIds = new int[MAX_WINDOWS];
    private final List<AppShortcutView> shortcutViews = new ArrayList<>();
    private final Set<String> taskBackedAppInstances = new HashSet<>();
    private final Map<Integer, LauncherApp> pendingShelvedSlots = new LinkedHashMap<>();
    private final List<Integer> sideSlotOrder = new ArrayList<>();
    private int pinnedWindowSlot = -1;
    private int laidOutPinnedWindowSlot = -1;
    private final Rect laidOutPinnedWindowFrame = new Rect();
    private int portraitPinHeight;
    private int landscapePinHeight;
    private int portraitPinSlot = -1;
    private boolean pinnedStripUpdatePosted;
    private int firstVisibleSideSlot;
    private boolean supportsParkedSideWindows;
    private int windowCapacity = WorkspaceWindowProtocol.NORMAL_TASK_CAPACITY;
    private WorkspaceExperimentalSettings.Config experimental = WorkspaceExperimentalSettings.defaults();
    private final ArrayDeque<RoutedAppLaunch> pendingCrossAppRoutes = new ArrayDeque<>();
    private final Map<String, Intent> routedLaunchIntents = new HashMap<>();
    private PendingImageSharePromotion pendingImageSharePromotion;
    private LauncherApp pendingBusyAddOrFocusApp;
    private boolean pendingBusyAddOrFocusAnimate;

    private List<LauncherApp> launcherApps = Collections.emptyList();
    private List<LauncherApp> orderedTopAppCandidates = Collections.emptyList();
    private List<LauncherApp> topAppStripApps = Collections.emptyList();
    private Set<String> selectedTopAppInstanceKeys = Collections.emptySet();
    private Set<String> topAppPinnedInstanceKeys = Collections.emptySet();
    private volatile long windowSwitchInputGateUntilUptime;
    private Map<String, Long> topAppLastUsedCache = Collections.emptyMap();
    private Map<String, Integer> topAppLaunchCountCache = Collections.emptyMap();
    private boolean topAppUsageQueryPending;
    private boolean usageStatsAccessEnsured;

    private LauncherAppRepository launcherAppRepository;
    private final PersistentRootShell persistentRootShell = new PersistentRootShell();
    private boolean embeddingHintShown;
    private boolean rootAuthorizationHintShown;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService mediaRootExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService hookSettingsExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService displayImePolicyExecutor =
            Executors.newSingleThreadExecutor();
    private final ExecutorService sensorPolicyExecutor =
            Executors.newSingleThreadExecutor();
    private final ExecutorService visualEffectExecutor =
            Executors.newSingleThreadExecutor();
    private final ExecutorService wallpaperExecutor =
            Executors.newSingleThreadExecutor();
    private final ExecutorService pipDockExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService runningTaskExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService launcherIconExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService imageDragIoExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService dragShareTargetExecutor = Executors.newSingleThreadExecutor();
    private final Object rootInputBridgeStartLock = new Object();
    private boolean launcherIconReceiverRegistered;
    private LauncherApps launcherAppsManager;
    private boolean launcherAppsCallbackRegistered;
    private boolean launcherIconRefreshInFlight;
    private int pendingLauncherAppLoadMode = -1;
    private int launcherIconDensityDpi;
    private int launcherIconUiModeNight;
    private String launcherIconLocales = "";
    private final BroadcastReceiver launcherIconChangeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent == null ? "theme broadcast" : intent.getAction();
            if (Intent.ACTION_CONFIGURATION_CHANGED.equals(action)) {
                if (recordLauncherIconConfiguration()) {
                    requestLauncherAppLoad(action, LAUNCHER_APP_LOAD_RELOAD);
                }
                return;
            }
            requestLauncherAppLoad(action, LAUNCHER_APP_LOAD_THEME_REFRESH);
        }
    };
    private final LauncherApps.Callback launcherAppsCallback = new LauncherApps.Callback() {
        @Override
        public void onPackageAdded(String packageName, UserHandle user) {
            requestLauncherAppLoad("package added: " + packageName,
                    LAUNCHER_APP_LOAD_RELOAD);
        }

        @Override
        public void onPackageChanged(String packageName, UserHandle user) {
            requestLauncherAppLoad("package changed: " + packageName,
                    LAUNCHER_APP_LOAD_RELOAD);
        }

        @Override
        public void onPackageRemoved(String packageName, UserHandle user) {
            requestLauncherAppLoad("package removed: " + packageName,
                    LAUNCHER_APP_LOAD_RELOAD);
        }

        @Override
        public void onPackagesAvailable(
                String[] packageNames, UserHandle user, boolean replacing) {
            requestLauncherAppLoad("packages available", LAUNCHER_APP_LOAD_RELOAD);
        }

        @Override
        public void onPackagesUnavailable(
                String[] packageNames, UserHandle user, boolean replacing) {
            requestLauncherAppLoad("packages unavailable", LAUNCHER_APP_LOAD_RELOAD);
        }
    };
    private final Runnable refreshAllEmbeddedSlotLayoutsRunnable =
            this::runScheduledEmbeddedSlotRefresh;
    private boolean forceEmbeddedLayoutRefresh;
    private boolean embeddedLayoutRefreshPending;
    private ViewTreeObserver embeddedLayoutRefreshObserver;
    private ViewTreeObserver.OnPreDrawListener embeddedLayoutRefreshPreDrawListener;

    private final Runnable cornerTriggerPreviewHideRunnable = this::hideCornerTriggerPreview;
    private final Runnable drainCrossAppRoutesRunnable = this::drainCrossAppRoutes;
    private final Runnable retryPendingBusyAddOrFocusRunnable = this::retryPendingBusyAddOrFocus;
    private ContentView legacyContentView;
    private FrameLayout legacyPanel;
    private FrameLayout legacyRegionCard;
    private Dialog legacyRegionDialog;
    private boolean dispatchingLegacyPanelTouch;
    private int hoveredNativeDropSlot = -1;
    private View nativeDropSlotHighlight;
    private boolean legacyPanelShown;
    private ContentView.ContentType activeRegionContentType = ContentView.ContentType.NONE;

    private float legacyPanelDownRawX;
    private float legacyPanelDownRawY;
    private int hoveredShareTargetIndex = -1;
    private TextView imageDragShareCapsuleView;
    private View hoveredContentDropIcon;
    private static final int NATIVE_SHARE_TARGET_POOL = 100;
    private final List<AppShortcutView> imageDragNativeTargetViews = new ArrayList<>();
    private final List<NativeShareTarget> imageDragNativeTargets = new ArrayList<>();
    private int hoveredNativeShareTargetIndex = -1;

    private static final class NativeShareTarget {
        final CharSequence label;
        final Drawable icon;
        final String packageName;
        final ComponentName component;

        NativeShareTarget(CharSequence label, Drawable icon,
                String packageName, ComponentName component) {
            this.label = label;
            this.icon = icon;
            this.packageName = packageName;
            this.component = component;
        }
    }
    private int legacySidebarMode = SidebarMode.MODE_LEFT;
    private final OneStepWindowView.Callbacks windowViewCallbacks =
            new OneStepWindowView.Callbacks() {
                @Override
                public boolean isSlotTransitionRunning() {
                    return windowAnimationController != null
                            && windowAnimationController.hasUnsettledLayout();
                }

                @Override
                public boolean isDismissSwipeVertical() {
                    return MainActivity.this.isDismissSwipeVertical();
                }

                @Override
                public int getSideDismissDirection() {
                    return MainActivity.this.getSideDismissDirection();
                }

                @Override
                public int getSideDismissDistancePx() {
                    return dp(SIDE_DISMISS_DISTANCE_DP);
                }

                @Override
                public boolean canDismissSlot(int slot) {
                    return canDismissSideWindow(slot);
                }

                @Override
                public boolean movedPastSideDismissThreshold(float dx, float dy) {
                    return MainActivity.this.movedPastSideDismissThreshold(dx, dy);
                }

                @Override
                public void dismissSideWindow(int slot) {
                    MainActivity.this.dismissSideWindow(slot);
                }

                @Override
                public void settleSideWindowBack(OneStepWindowView windowView) {
                    MainActivity.this.settleSideWindowBack(windowView);
                }

                @Override
                public boolean shouldRetainEmbeddedSurface(int slot) {
                    return slot >= 0 && slot < windowCapacity
                            && windowApps[slot] != null
                            && (embeddedHosts[slot] instanceof RootVirtualDisplayHost
                                || embeddedHosts[slot] instanceof WorkspaceTaskHost);
                }

                @Override
                public boolean isEmbeddedContentReady(int slot) {
                    return slot < 0 || slot >= windowCapacity
                            || !(embeddedHosts[slot] instanceof WorkspaceTaskHost host)
                            || host.hasTask();
                }

                @Override
                public boolean beginSideShelve(int slot) {
                    return slot >= 0 && slot < windowCapacity && !isMainPaneSlot(slot)
                            && !embeddedSlotClosing[slot] && !isWindowSwitchInputGated()
                            && embeddedHosts[slot] instanceof ShelfTaskHost
                            && windowApps[slot] != null && !windowApps[slot].isHomeEntry()
                            && slotShelfAnimationController != null
                            && slotShelfAnimationController.begin(slot);
                }

                @Override
                public boolean resumeSideShelve(int slot) {
                    return slot >= 0 && slot < windowCapacity && !embeddedSlotClosing[slot]
                            && embeddedHosts[slot] instanceof ShelfTaskHost
                            && slotShelfAnimationController != null
                            && slotShelfAnimationController.resumeOrPrepare(slot);
                }

                @Override
                public void dragSideShelve(int slot, float dx, float dy) {
                    if (slotShelfAnimationController != null) {
                        slotShelfAnimationController.drag(slot, dx, dy);
                    }
                }

                @Override
                public void finishSideShelve(int slot, boolean commit,
                                              float velocityX, float velocityY) {
                    if (slotShelfAnimationController != null) {
                        slotShelfAnimationController.finish(slot, commit, velocityX, velocityY);
                    }
                }

                @Override
                public void onAppDroppedInSlot(int slot, String componentFlat) {
                    handleLegacyAppDrop(slot, componentFlat);
                }
                @Override public void onSideWindowMotion(OneStepWindowView view,
                        MotionEvent event) {
                    
                    if (imageDragSessionController != null) {
                        imageDragSessionController.onTouch(view.getSlot(), event);
                    }
                    if (event.getActionMasked() == MotionEvent.ACTION_UP
                            || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                        int slot = view.getSlot();
                        mainHandler.post(() -> {
                            if (slotShelfAnimationController != null) {
                                slotShelfAnimationController.discardIdleCapture(slot);
                            }
                        });
                    }
                }
                @Override public boolean onNativeContentDragInWindow(OneStepWindowView view,
                        DragEvent event) {
                    
                    
                    return handleNativeContentDrag(view, event);
                }
            };
    private OneStepSettingsStore settingsStore;
    private EmbeddedStartEpochStore embeddedStartEpochStore;
    private FrameLayout workspace;
    private View screenContainerBackground;
    private FrameLayout rootContainer;
    private FrameLayout topChromeContainer;
    private LinearLayout topChromeContent;
    private FrameLayout topAppStripRoot;
    private LinearLayout topNavLeftControls;
    private LinearLayout topNavRightControls;
    private ImageView topNavPageLeftControl;
    private ImageView topNavPageRightControl;
    private ImageView topNavDockControl;
    private ImageView topNavComponentsControl;
    // A quick override for the current workspace mode; do not rewrite saved settings.
    private Boolean topComponentsQuickVisible;
    private TopComponentMotion topComponentMotion;
    private static final int TOP_COMPONENT_EXPAND_MS = 240;
    private static final int TOP_COMPONENT_COLLAPSE_MS = 200;
    private boolean workspaceDockMode;
    private final Set<String> hiddenDockAppsThisSession = new HashSet<>();
    private final ExecutorService dockPreviewExecutor = Executors.newSingleThreadExecutor();
    private FrameLayout dockPreviewPanel;
    private com.hyper.onestep.ui.window.DockSwitchAnimation dockSwitchAnimation;
    private volatile int dockSwitchEpoch;
    private boolean dockPreviewInFlight;
    private static final long DOCK_PREVIEW_BUDGET_MS = 50L;
    private int dockTapEpoch;
    private String dockPendingSelectionKey;
    private LauncherApp dockDragHoverApp;
    private LauncherApp dockDragOriginApp;
    private int dockDragOriginSlot = -1;
    private final Rect dockDragMainPane = new Rect();
    private boolean dockDragOverTargetPane;
    private boolean dockDragVisited;
    private int dockHoverEpoch;
    private int dockShareEpoch;
    private OneStepSettingsStore.DockOptions workspaceDockOptions;
    private View workspaceTopAppStripRow;
    private final Set<String> dockDismissalsInFlight = new HashSet<>();
    private final Map<Integer, Long> recentlyRemovedDockTasks = new java.util.concurrent.ConcurrentHashMap<>();
    private HorizontalScrollView workspaceDock;
    private WindowManager.LayoutParams workspaceDockWindowParams;
    private final Rect workspaceDockWindowBounds = new Rect();
    private boolean workspaceDockWindowAttached;
    private boolean reportedWorkspaceDockWindowFailure;
    private LinearLayout workspaceDockItems;
    private List<LauncherApp> workspaceDockApps = List.of();
    private List<LauncherApp> displayedDockApps = List.of();
    private com.hyper.onestep.ui.widget.DockSelectionGlassDrawable dockSelectionGlass;
    private String displayedDockSelectedKey;
    private int displayedDockItemWidth;
    private WorkspaceWindowMoveOverlay windowMoveOverlay;
    private long mainAppReloadAvailableAtUptime;
    private ImageView topNavSettingsControl;
    private ImageView topNavExpandLeftControl;
    private ImageView topNavExpandRightControl;
    private ImageView mainPaneSwapControl;
    private WindowManager mainPaneSwapWindowManager;
    private WindowManager.LayoutParams mainPaneSwapWindowLayoutParams;
    private boolean mainPaneSwapWindowAttached;
    private BlurredBackgroundView oneStepBackgroundView;
    private RecyclerView topAppStripScrollView;
    private TopAppStripAdapter topAppStripAdapter;
    private final StagedSlotResumeController sideSlotResumeController =
            new StagedSlotResumeController(new StagedSlotResumeController.Scheduler() {
                @Override
                public void post(Runnable action) {
                    if (workspace != null) {
                        workspace.postOnAnimationDelayed(action, 32L);
                    }
                }

                @Override
                public void remove(Runnable action) {
                    if (workspace != null) {
                        workspace.removeCallbacks(action);
                    }
                }
            }, new StagedSlotResumeController.Callbacks() {
                @Override
                public boolean canResume() {
                    return !activityDestroyed && (activityResumed || (workspace != null && workspace.isShown())) && multiWindowMode
                            && !exitOneStepPending && !isWindowAnimationRunning();
                }

                @Override
                public boolean shouldResume(int slot) {
                    return shouldShowWindowSlot(slot) && !isMainPaneSlot(slot);
                }

                @Override
                public void resumeSlot(int slot) {
                    EmbeddedAppHost host = embeddedHosts[slot];
                    if (host != null) {
                        host.setRenderingEnabled(true);
                        Log.i(TAG, "Staged slot resume: slot=" + slot);
                    }
                }
            });
    private HorizontalScrollView imageDragShareTargetScrollView;
    private LinearLayout imageDragShareTargetRow;
    private View[] imageDragShareTargetViews = new View[0];
    private boolean[] imageDragShareTargetEnabled = new boolean[0];
    private List<ImageDragShareEntry> imageDragShareEntries = Collections.emptyList();
    private final Rect imageDragShareHitRect = new Rect();
    private final int[] imageDragShareLocation = new int[2];
    private boolean imageDragShareTargetsVisible;
    private int imageDragShareAnimationGeneration;
    private Future<?> dragShareTargetQuery;
    private boolean nativeContentDragActive;
    private Dialog nativeDropWindow;
    private FrameLayout nativeDropSurface;
    private int toolsTouchPointerId = -1;
    private RecentMediaDrag recentMediaDrag;
    
    private static final int HYPERDRAG_BUILTIN_COUNT = 2;
    private final List<AppShortcutView> hyperDragBuiltInViews = new ArrayList<>();
    private final String[] hyperDragBuiltInLabels = new String[HYPERDRAG_BUILTIN_COUNT];
    private final Rect hyperDragBuiltInHitRect = new Rect();
    private final Rect transferStationHitRect = new Rect();
    private TextView transferStationShareTarget;
    private View hoveredTransferStation;
    private View transferStationCue;
    private Drawable transferStationOriginalForeground;
    private final Rect transferStationCueBounds = new Rect();
    private final ViewTreeObserver.OnPreDrawListener transferStationCueObserver = () -> {
        if (!this.transferStationDropAnimating) updateTransferStationCue();
        return true;
    };
    private boolean transferStationDropAnimating;
    private int hoveredHyperDragBuiltInIndex = -1;
    private int hoveredHyperDragDropSlot = -1;
    private boolean hyperDragDropSessionActive;
    private boolean hyperDragDropImage;
    private boolean hyperDragTextDirectToSlot;
    private String hyperDragDropMime;
    private HyperDragDropBridge.Host hyperDragDropHost;
    private View statusGestureShield;
    private View leftCornerTrigger;
    private View rightCornerTrigger;
    private boolean cornerTriggerTracking;
    private boolean cornerTriggerFromLeft;
    private boolean cornerTriggerConsumed;
    private boolean imeTouchBlocked;
    private float cornerTriggerDownX;
    private float cornerTriggerDownY;
    private final int[] cornerTriggerLocationOnScreen = new int[2];
    private FrameLayout cornerTriggerPreviewLayer;
    private View leftCornerTriggerPreview;
    private View rightCornerTriggerPreview;
    private volatile int activeMainSlot;
    private int firstMainSlot;
    private int secondMainSlot = -1;
    private boolean dualMainLayout;
    private boolean mainPanesSwapped;
    private HostedDisplayRotationController hostedDisplayRotationController;
    private boolean mainOnLeft = true;
    private boolean multiWindowMode;
    private boolean exitOneStepPending;
    private Runnable workspaceExitLayoutCompletion;
    private boolean activityDestroyed;
    private volatile boolean activityResumed;
    private boolean activityLifecycleResumed;
    private boolean nonDefaultDisplayHomeRelay;
    private boolean directBootHome;
    private boolean directBootUnlockReceiverRegistered;
    private boolean directBootInitializationRequested;
    private boolean fullHomeInitialized;
    private int lastHostDisplayWidth;
    private int lastHostDisplayHeight;
    private boolean embeddedResourcesReleased;
    private WindowAnimationController windowAnimationController;
    private WorkspaceTaskClient workspaceTaskClient;
    private boolean workspaceTaskPlacementQueued;
    private SlotShelfAnimationController slotShelfAnimationController;
    private boolean windowSwitchAnimationCritical;
    private int deferredWindowSwitchUiWork;
    private boolean staleSensorUidOverridesRecoveryAttempted;
    private boolean kernelSuAuthorizationReturnPending;
    private boolean kernelSuAuthorizationRecoveryInFlight;
    private int mainSlotSwitchGeneration;
    private int mainSlotSwitchPendingSlot = -1;
    private int mainSlotSwitchPendingOldSlot = -1;
    private int mainContentReplacementGeneration;
    private int mainContentReplacementPendingSlot = -1;
    private int pendingMainAppStartSlot = -1;
    private LauncherApp pendingMainAppStart;
    private int pendingInternalSettingsSlot = -1;
    private long rootInputBridgeLastStartUptime;
    private boolean trustedDisplayRoleSetupAttempted;
    private volatile boolean suppressEmbeddedStarts;
    private volatile int embeddedStartEpoch;
    private int topAppIconScalePct = TOP_APP_ICON_SCALE_DEFAULT;
    private int topAppStripSpacingScalePct = TOP_APP_STRIP_SPACING_SCALE_DEFAULT;
    private int topAppStripVerticalPaddingScalePct =
            TOP_APP_STRIP_VERTICAL_PADDING_SCALE_DEFAULT;
    private boolean topComponentsVisible = true;
    private int topComponentScalePct = OneStepSettings.TOP_COMPONENT_SCALE_DEFAULT;
    private boolean statusBarSpacingEnabled;
    private boolean bottomGestureSpacingEnabled;
    private int bottomGestureSafeInsetHeight;
    private int appliedBottomGestureSpacingHeight;
    private boolean bottomGestureLayoutUpdatePending;
    private boolean verticalWindowLayout;
    private int sideWindowCount = DEFAULT_SIDE_WINDOWS;
    private int topNavVerticalMarginScalePct = TOP_NAV_VERTICAL_MARGIN_SCALE_DEFAULT;
    private int oneStepTriggerAreaScalePct = ONE_STEP_TRIGGER_AREA_SCALE_DEFAULT;
    private int cornerTriggerSensitivityPct = CORNER_TRIGGER_SENSITIVITY_DEFAULT;
    private boolean logRecordingEnabled;
    private SystemUiController systemUiController;
    private SessionLogRecorder sessionLogRecorder;
    private OneStepSettingsPage settingsPanelController;
    private boolean workspaceSettingsEditing;
    private int settingsReturnSlot = -1;
    private int directlyFocusedSlot = -1;
    private TopPanelController topPanelController;
    private ImageDragSessionController imageDragSessionController;
    private android.window.OnBackInvokedCallback systemBackCallback;
    private boolean pipMonitoringActive;
    private boolean pipQueryInFlight;
    private boolean pipDockInFlight;
    private boolean pipActive;
    private boolean pipDockApplied;
    private int pipTaskId = -1;
    private int pipMonitorGeneration;
    private final WorkspaceTaskChanges workspaceTaskChanges =
            new WorkspaceTaskChanges(this::requestRunningTaskStatusRefresh);
    private boolean runningTaskMonitoringActive;
    private boolean runningTaskQueryInFlight;
    private boolean runningTaskRefreshPending;
    private boolean runningTaskQueryFailureLogged;
    private int runningTaskMonitorGeneration;
    private int hostedDisplayFocusGeneration;
    private boolean systemRecentsComponentResolved;
    private ComponentName systemRecentsComponent;
    private final Rect pipRestoreBounds = new Rect();
    private final Runnable flushDeferredWindowSwitchWorkRunnable =
            this::flushDeferredWindowSwitchWork;
    private final Runnable pipMonitorRunnable = this::queryPipStateAsync;
    private final Runnable pipDockBoundsUpdateRunnable = this::requestPipDockFromSlot;
    private final Runnable runningTaskMonitorRunnable = this::queryRunningTaskStatusesAsync;
    private final BroadcastReceiver directBootUnlockReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_USER_UNLOCKED.equals(intent == null ? null : intent.getAction())) {
                initializeFullHomeAfterDirectBootUnlock();
            }
        }
    };
    private final ImageDragBridgeRegistry.Listener imageDragBridgeListener =
            new ImageDragBridgeRegistry.Listener() {
                @Override public boolean canAccept(
                        int callingUid, int sourceDisplayId, String sourcePackage) {
                    return canAcceptImageDragSource(
                            callingUid, sourceDisplayId, sourcePackage);
                }

                @Override public boolean onImageReady(
                        int sourceDisplayId, String sourcePackage,
                        String mimeType, Uri sourceUri, File imageFile) {
                    return beginImageDragFileBlocking(
                            sourceDisplayId, sourcePackage, imageFile, mimeType, sourceUri);
                }
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        if (isSystemAppInstall()) {
            setTheme(R.style.Theme_VanStep_TransparentNavigation);
        }
        super.onCreate(savedInstanceState);
        pendingWorkspaceSide = savedInstanceState == null
                ? WorkspaceLaunch.triggerSide(getIntent())
                : savedInstanceState.getInt(STATE_WORKSPACE_SIDE, WorkspaceLaunch.NO_SIDE);
        if (pendingWorkspaceSide != WorkspaceLaunch.NO_SIDE) {
            pendingWorkspaceForeground = Build.VERSION.SDK_INT >= 35
                    ? WorkspaceLaunch.foregroundTask(getIntent(), getInitialCaller())
                    : WorkspaceLaunch.legacyForegroundTask(getIntent());
        }
        if (pendingWorkspaceSide != WorkspaceLaunch.NO_SIDE && WorkspaceLaunch.requiresForegroundTask(getIntent())
                && pendingWorkspaceForeground == null) {
            Log.i(TAG, "Ignoring gesture entry without a valid foreground task");
            finish();
            return;
        }
        int activityDisplayId = getActivityDisplayId();
        if (activityDisplayId != Display.DEFAULT_DISPLAY) {
            nonDefaultDisplayHomeRelay = true;
            Log.w(TAG, "Redirect HOME activity from virtual display " + activityDisplayId
                    + " to default display");
            redirectHomeToDefaultDisplay();
            return;
        }
        if (!isCurrentUserUnlocked()) {
            directBootHome = true;
            showDirectBootHome();
            registerDirectBootUnlockReceiver();
            Log.i(TAG, "Showing Direct Boot HOME until user unlock");
            return;
        }
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        initializeFullHome();
    }

    private void initializeFullHome() {
        directBootHome = false;
        unregisterDirectBootUnlockReceiver();
        applyOneStepRotationPolicy(getResources().getConfiguration());
        defaultDisplayInstance = new WeakReference<>(this);
        Window hostWindow = getWindow();
        hostWindow.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        hostWindow.setFormat(PixelFormat.TRANSLUCENT);
        hostWindow.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            hostWindow.setStatusBarColor(Color.TRANSPARENT);
            hostWindow.setNavigationBarColor(
                    isSystemAppInstall() ? Color.TRANSPARENT : Color.BLACK);
        }

        loadOneStepSettings();
        if (logRecordingEnabled) {
            startSessionLogRecording();
        }
        settingsPanelController = createSettingsPanelController();
        
        
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (settingsPanelController != null && !activityDestroyed) {
                try {
                    settingsPanelController.prewarm();
                } catch (Throwable t) {
                    Log.w(TAG, "Settings page prewarm failed", t);
                }
            }
        }, 2500);
        topPanelController = createTopPanelController();
        try {
            wireLegacyUiBridge();
        } catch (Throwable t) {
            Log.w(TAG, "Legacy sidebar bridge unavailable", t);
        }
        windowAnimationController = createWindowAnimationController();
        initializeEmbeddedBridgeState();
        launcherAppRepository = new LauncherAppRepository(this);
        
        
        launcherApps = LauncherAppRepository.getCachedLauncherApps();
        recordLauncherIconConfiguration();
        reconcileTopAppListConfiguration();
        setContentView(createWorkspace());
        slotShelfAnimationController = createSlotShelfAnimationController();
        finishFullHomeInitialization();
    }

    private void finishFullHomeInitialization() {
        if (activityDestroyed || fullHomeInitialized) {
            return;
        }
        Window hostWindow = getWindow();
        if (ImageDragFeatureGate.isEnabled()) {
            imageDragSessionController = createImageDragSessionController();
            ImageDragBridgeRegistry.register(imageDragBridgeListener);
            cleanupStaleImageDragFiles();
        }
        registerLauncherIconChangeReceiver();
        hostWindow.setFormat(PixelFormat.TRANSLUCENT);
        setWorkspaceHandoffCover(pendingWorkspaceForeground != null);
        systemUiController = new SystemUiController(
                this, this::shouldHideStatusBarForOneStep,
                () -> fullHomeInitialized && !directBootHome,
                () -> activityDestroyed, this::isSystemAppInstall, this::handleSystemBack);
        getWindow().getDecorView().post(() -> Log.i(TAG, "Hardware acceleration: decor="
                + getWindow().getDecorView().isHardwareAccelerated()));
        applyStatusBarForCurrentMode();
        registerSystemBackCallback();
        logSystemPermissionState();
        initializeWorkspaceTasks();
        createEmbeddedHosts();
        initializeHostedLandscapeOrientationForwarding();
        renderWindows();
        initMediaMonitoring();
        initAmapNavigationMonitoring();
        recordHostDisplaySize();
        fullHomeInitialized = true;
        requestLauncherAppLoad("initial workspace load", LAUNCHER_APP_LOAD_CACHED);
        if (activityLifecycleResumed) {
            resumeFullHome();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        activityLifecycleResumed = true;
        restoreReleasedEmbeddedApps();
        if (nonDefaultDisplayHomeRelay || directBootHome) {
            return;
        }
        if (!fullHomeInitialized) {
            return;
        }
        if (!WorkspaceActivation.isEnabled(this)) {
            leaveDisabledWorkspace();
            return;
        }
        if (kernelSuAuthorizationReturnPending && !kernelSuAuthorizationRecoveryInFlight) {
            recoverAfterKernelSuAuthorizationReturn();
        }
        resumeFullHome();
        updateWorkspaceDock();
    }

    private void recoverAfterKernelSuAuthorizationReturn() {
        kernelSuAuthorizationReturnPending = false;
        kernelSuAuthorizationRecoveryInFlight = true;
        hookSettingsExecutor.execute(() -> {
            persistentRootShell.close();
            ShellCommandResult result = runMainPrivilegedCommand(
                    "id -u", "verify ROOT authorization after KernelSU return", false);
            boolean granted = result.isSuccess() && outputContainsLine(result.output, "0");
            mainHandler.post(() -> {
                kernelSuAuthorizationRecoveryInFlight = false;
                if (activityDestroyed) {
                    return;
                }
                if (!activityLifecycleResumed) {
                    kernelSuAuthorizationReturnPending = granted;
                    return;
                }
                if (granted) {
                    Log.i(TAG, "KernelSU authorization returned; refreshing existing HOME task");
                    applyRootAuthorizationToEmbeddedHosts();
                } else {
                    Log.i(TAG, "KernelSU authorization not available after return; keep HOME task");
                }
            });
        });
    }

    private void applyRootAuthorizationToEmbeddedHosts() {
        for (EmbeddedAppHost host : embeddedHosts) {
            if (host instanceof RootVirtualDisplayHost) {
                ((RootVirtualDisplayHost) host).onRootAuthorizationGranted();
            }
        }
        if (settingsPanelController != null) {
            settingsPanelController.onRootAuthorizationGranted();
        }
        scheduleHostedDisplayFocus("ROOT authorization granted");
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event == null) {
            return false;
        }
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            cornerTriggerTracking = false;
            cornerTriggerConsumed = false;
            imeTouchBlocked = multiWindowMode && workspaceTaskClient != null
                    && workspaceTaskClient.isInputMethodTouch(event.getRawX(), event.getRawY());
            if (imeTouchBlocked) {
                WorkspaceDiagnostics.info("ime_touch", "stream=" + event.getDownTime()
                        + " stage=blocked_on_workspace");
                return true;
            }
            if (!multiWindowMode) {
                View trigger = findCornerTrigger(event.getRawX(), event.getRawY());
                if (trigger != null && WorkspaceActivation.isGestureLaunchEnabled(this)) {
                    cornerTriggerTracking = true;
                    cornerTriggerFromLeft = trigger == leftCornerTrigger;
                    cornerTriggerDownX = event.getRawX();
                    cornerTriggerDownY = event.getRawY();
                }
            }
        } else if (imeTouchBlocked || cornerTriggerConsumed) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                imeTouchBlocked = false;
                cornerTriggerConsumed = false;
            }
            return true;
        } else if (cornerTriggerTracking) {
            if (action == MotionEvent.ACTION_POINTER_DOWN
                    || !WorkspaceActivation.isGestureLaunchEnabled(this)) {
                cornerTriggerTracking = false;
            } else if (action == MotionEvent.ACTION_MOVE
                    && CornerTriggerGesturePolicy.matches(
                    cornerTriggerFromLeft,
                    event.getRawX() - cornerTriggerDownX,
                    event.getRawY() - cornerTriggerDownY,
                    getCornerTriggerDistancePx())) {
                cornerTriggerTracking = false;
                cornerTriggerConsumed = true;
                MotionEvent cancelEvent = MotionEvent.obtain(event);
                try {
                    cancelEvent.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancelEvent);
                } finally {
                    cancelEvent.recycle();
                }
                enterOneStepMode(cornerTriggerFromLeft);
                return true;
            } else if (action == MotionEvent.ACTION_UP
                    || action == MotionEvent.ACTION_CANCEL) {
                cornerTriggerTracking = false;
            }
        }
        return super.dispatchTouchEvent(event);
    }

    private View findCornerTrigger(float rawX, float rawY) {
        if (isPointInsideCornerTrigger(leftCornerTrigger, rawX, rawY)) {
            return leftCornerTrigger;
        }
        return isPointInsideCornerTrigger(rightCornerTrigger, rawX, rawY)
                ? rightCornerTrigger : null;
    }

    private boolean isPointInsideCornerTrigger(View trigger, float rawX, float rawY) {
        if (trigger == null || !trigger.isShown()
                || trigger.getWidth() <= 0 || trigger.getHeight() <= 0) {
            return false;
        }
        trigger.getLocationOnScreen(cornerTriggerLocationOnScreen);
        int left = cornerTriggerLocationOnScreen[0];
        int top = cornerTriggerLocationOnScreen[1];
        return rawX >= left && rawX < left + trigger.getWidth()
                && rawY >= top && rawY < top + trigger.getHeight();
    }

    private void resumeFullHome() {
        boolean returningToForeground = !activityResumed;
        activityResumed = true;
        sideSlotResumeController.resume();
        startRunningTaskMonitoring();
        suppressEmbeddedStarts = false;

        if (settingsStore.loadTopAppSortMode() == 1) {
            refreshTopAppUsageAsync();
        }
        if (returningToForeground && systemUiController != null) {
            systemUiController.invalidateAppliedState();
        }
        applyStatusBarForCurrentMode();
        hostedDisplayRotationController.enable();
        resumeMediaMonitoring();
        scheduleHostedDisplayFocus("OneStep resumed");
        if (workspaceTaskClient != null) workspaceTaskClient.retryIfDisconnected();
        scheduleWorkspaceEntry();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        closeWindowMoveMode();
        if (directBootHome || !fullHomeInitialized) {
            return;
        }
        if (!nonDefaultDisplayHomeRelay) {
            boolean hostDisplaySizeChanged = recordHostDisplaySize();
            applyOneStepRotationPolicy(newConfig);
            boolean mainPaneCountChanged = reconcileMainPaneCount(newConfig);
            if (workspace != null) {
                workspace.post(() -> {
                    applyWindowLayout(false);
                    if (mainPaneCountChanged) {
                        configureMainPaneImePolicies();
                    }
                    if (hostDisplaySizeChanged) {
                        scheduleEmbeddedSlotRefresh(true);
                    }
                });
            }
        }
    }

    private boolean recordHostDisplaySize() {
        int width = getResources().getDisplayMetrics().widthPixels;
        int height = getResources().getDisplayMetrics().heightPixels;
        boolean changed = lastHostDisplayWidth > 0 && lastHostDisplayHeight > 0
                && (lastHostDisplayWidth != width || lastHostDisplayHeight != height);
        if (changed) {
            Log.i(TAG, "Host display size changed: old="
                    + lastHostDisplayWidth + "x" + lastHostDisplayHeight
                    + ", new=" + width + "x" + height);
        }
        lastHostDisplayWidth = width;
        lastHostDisplayHeight = height;
        return changed;
    }

    private void registerLauncherIconChangeReceiver() {
        if (launcherIconReceiverRegistered) {
            return;
        }
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_CONFIGURATION_CHANGED);
        filter.addAction(ACTION_OVERLAY_CHANGED);
        filter.addAction(ACTION_MIUI_THEME_CHANGED);
        filter.addAction(ACTION_OPLUS_SKIN_CHANGED);
        filter.addAction(ACTION_SMARTISAN_ICONS_CHANGED);
        try {
            ContextCompat.registerReceiver(this, launcherIconChangeReceiver, filter,
                    ContextCompat.RECEIVER_EXPORTED);
            launcherIconReceiverRegistered = true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to register theme icon receiver", e);
        }
        launcherAppsManager = getSystemService(LauncherApps.class);
        if (launcherAppsManager != null) {
            try {
                launcherAppsManager.registerCallback(launcherAppsCallback, mainHandler);
                launcherAppsCallbackRegistered = true;
            } catch (RuntimeException e) {
                Log.w(TAG, "Unable to register launcher app callback", e);
            }
        }
    }

    private void unregisterLauncherIconChangeReceiver() {
        if (launcherIconReceiverRegistered) {
            try {
                unregisterReceiver(launcherIconChangeReceiver);
            } catch (RuntimeException e) {
                Log.w(TAG, "Unable to unregister theme icon receiver", e);
            }
        }
        launcherIconReceiverRegistered = false;
        if (launcherAppsCallbackRegistered && launcherAppsManager != null) {
            try {
                launcherAppsManager.unregisterCallback(launcherAppsCallback);
            } catch (RuntimeException e) {
                Log.w(TAG, "Unable to unregister launcher app callback", e);
            }
        }
        launcherAppsCallbackRegistered = false;
        launcherAppsManager = null;
    }

    private boolean recordLauncherIconConfiguration() {
        Configuration configuration = getResources().getConfiguration();
        int densityDpi = configuration.densityDpi;
        int uiModeNight = configuration.uiMode & Configuration.UI_MODE_NIGHT_MASK;
        String locales = configuration.getLocales().toLanguageTags();
        boolean changed = launcherIconDensityDpi != 0
                && (launcherIconDensityDpi != densityDpi
                || launcherIconUiModeNight != uiModeNight
                || !TextUtils.equals(launcherIconLocales, locales));
        launcherIconDensityDpi = densityDpi;
        launcherIconUiModeNight = uiModeNight;
        launcherIconLocales = locales;
        return changed;
    }

    private void requestLauncherAppLoad(String reason, int loadMode) {
        if (activityDestroyed || nonDefaultDisplayHomeRelay || launcherAppRepository == null) {
            return;
        }
        if (launcherIconRefreshInFlight) {
            pendingLauncherAppLoadMode = Math.max(pendingLauncherAppLoadMode, loadMode);
            return;
        }
        launcherIconRefreshInFlight = true;
        long startedAt = SystemClock.elapsedRealtime();
        try {
            launcherIconExecutor.execute(() -> {
                List<LauncherApp> refreshedApps = null;
                RuntimeException loadError = null;
                try {
                    if (loadMode == LAUNCHER_APP_LOAD_THEME_REFRESH) {
                        refreshedApps = launcherAppRepository.refreshLauncherApps();
                    } else if (loadMode == LAUNCHER_APP_LOAD_RELOAD) {
                        refreshedApps = launcherAppRepository.reloadLauncherApps();
                    } else {
                        refreshedApps = launcherAppRepository.loadLauncherApps();
                    }
                } catch (RuntimeException e) {
                    loadError = e;
                }
                List<LauncherApp> result = refreshedApps;
                RuntimeException error = loadError;
                mainHandler.post(() -> finishLauncherIconRefresh(
                        reason, loadMode, startedAt, result, error));
            });
        } catch (RuntimeException e) {
            launcherIconRefreshInFlight = false;
            Log.w(TAG, "Unable to schedule themed icon refresh", e);
        }
    }

    private void finishLauncherIconRefresh(
            String reason, int loadMode, long startedAt, List<LauncherApp> refreshedApps,
            RuntimeException error) {
        launcherIconRefreshInFlight = false;
        if (!activityDestroyed && error == null && refreshedApps != null) {
            applyRefreshedLauncherApps(refreshedApps);
            Log.i(TAG, "Loaded launcher apps: reason=" + reason
                    + ", mode=" + loadMode + ", count=" + refreshedApps.size()
                    + ", elapsedMs=" + (SystemClock.elapsedRealtime() - startedAt));
        } else if (error != null) {
            Log.w(TAG, "Loading launcher apps failed: reason=" + reason, error);
        }
        if (pendingLauncherAppLoadMode >= 0 && !activityDestroyed) {
            int pendingMode = pendingLauncherAppLoadMode;
            pendingLauncherAppLoadMode = -1;
            requestLauncherAppLoad("coalesced launcher change", pendingMode);
        }
    }

    private void applyRefreshedLauncherApps(List<LauncherApp> refreshedApps) {
        boolean structureChanged = launcherApps.size() != refreshedApps.size();
        if (!structureChanged) {
            for (int i = 0; i < launcherApps.size(); i++) {
                LauncherApp oldApp = launcherApps.get(i);
                LauncherApp newApp = refreshedApps.get(i);
                if (!oldApp.isSameInstance(newApp)
                        || !TextUtils.equals(oldApp.label, newApp.label)) {
                    structureChanged = true;
                    break;
                }
            }
        }

        launcherApps = refreshedApps;
        reconcileTopAppListConfiguration();
        Map<String, LauncherApp> refreshedByInstance = new HashMap<>();
        Map<String, LauncherApp> refreshedByPackage = new HashMap<>();
        for (LauncherApp app : refreshedApps) {
            refreshedByInstance.put(app.instanceKey(), app);
            if (app.isCurrentUser()) {
                refreshedByPackage.putIfAbsent(app.packageName, app);
            }
        }
        for (int slot = 0; slot < windowApps.length; slot++) {
            LauncherApp current = windowApps[slot];
            if (current == null) {
                continue;
            }
            LauncherApp refreshed = refreshedByInstance.get(current.instanceKey());
            if (refreshed == null && current.isCurrentUser()) {
                refreshed = refreshedByPackage.get(current.packageName);
            }
            if (refreshed != null) {
                windowApps[slot] = refreshed;
            }
        }

        if (structureChanged) {
            rebuildTopChromeContent();
        } else {
            for (AppShortcutView shortcut : shortcutViews) {
                LauncherApp app = refreshedByInstance.get(shortcut.getInstanceKeyValue());
                if (app != null) {
                    shortcut.bind(app);
                }
            }
        }
        if (topPanelController != null) {
            topPanelController.refreshAppIcons();
        }
        
        
        if (settingsStore.loadTopAppSortMode() == 1) {
            refreshTopAppUsageAsync();
        } else {
            updateShortcutAppStatuses();
        }
    }

    @Override
    @android.annotation.TargetApi(35)
    public void onNewIntent(Intent intent, android.app.ComponentCaller caller) {
        pendingWorkspaceForeground = WorkspaceLaunch.foregroundTask(intent, caller);
        if (pendingWorkspaceForeground != null && (!multiWindowMode || workspaceBackgroundReturnPending)) {
            setWorkspaceHandoffCover(true);
        }
        super.onNewIntent(intent, caller);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (Build.VERSION.SDK_INT < 35) {
            pendingWorkspaceForeground = WorkspaceLaunch.legacyForegroundTask(intent);
            if (pendingWorkspaceForeground != null && (!multiWindowMode || workspaceBackgroundReturnPending)) {
                setWorkspaceHandoffCover(true);
            }
        }
        if ((multiWindowMode || workspaceTaskHandoffPending || exitOneStepPending)
                && isSystemHomeIntent(intent)) return;
        setIntent(intent);
        pendingWorkspaceSide = WorkspaceLaunch.triggerSide(intent);
        if (pendingWorkspaceSide != WorkspaceLaunch.NO_SIDE) {
            if (WorkspaceLaunch.requiresForegroundTask(intent) && pendingWorkspaceForeground == null) {
                pendingWorkspaceSide = WorkspaceLaunch.NO_SIDE;
                if (!multiWindowMode && !workspaceTaskHandoffPending) cancelGestureEntry();
                return;
            }
            scheduleWorkspaceEntry();
            return;
        }
        if (directBootHome) {
            if (isCurrentUserUnlocked()) {
                initializeFullHomeAfterDirectBootUnlock();
            }
            return;
        }
        if (!fullHomeInitialized) {
            return;
        }
        if (nonDefaultDisplayHomeRelay) {
            redirectHomeToDefaultDisplay();
            return;
        }
        suppressEmbeddedStarts = false;
        applyStatusBarForCurrentMode();
        hostedDisplayRotationController.enable();
        resumeMediaMonitoring();
    }

    private boolean isSystemHomeIntent(Intent intent) {
        return intent != null && TextUtils.equals(Intent.ACTION_MAIN, intent.getAction())
                && intent.hasCategory(Intent.CATEGORY_HOME);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_WORKSPACE_SIDE, pendingWorkspaceSide);
    }

    @Override
    protected void onPause() {
        activityLifecycleResumed = false;
        if (workspaceEntryPreDraw != null) {
            workspaceEntryPreDraw.removeListener();
            workspaceEntryPreDraw = null;
        }
        if (nonDefaultDisplayHomeRelay || directBootHome || !fullHomeInitialized) {
            super.onPause();
            return;
        }
        cancelScheduledHostedDisplayFocus();
        activityResumed = false;
        for (EmbeddedAppHost host : embeddedHosts) {
            if (host instanceof RootVirtualDisplayHost) {
                ((RootVirtualDisplayHost) host).suspendHostedInputFocus();
            }
        }
        stopRunningTaskMonitoring();
        pauseMediaMonitoring();
        super.onPause();
    }

    @Override
    protected void onStop() {
        cancelDockInteraction();
        detachWorkspaceDockWindow();
        closeWindowMoveMode();
        finishNativeContentDrag();
        if (nonDefaultDisplayHomeRelay || directBootHome || !fullHomeInitialized) {
            super.onStop();
            return;
        }
        hostedDisplayRotationController.disable();
        stopAllHostedSensorLandscapeRotations("OneStep stopped");
        hostedDisplayRotationController.clearLatestRotation();
        pauseMediaMonitoring();
        stopPipMonitoring(true);
        if (workspaceExitLayoutCompletion != null && windowAnimationController != null) {
            windowAnimationController.finishNow();
        }
        releaseWorkspaceForBackground();
        super.onStop();
    }

    private void releaseWorkspaceForBackground() {
        if (workspaceTaskClient == null || activityDestroyed || !multiWindowMode || exitOneStepPending
                || workspaceBackgroundReturnPending || workspaceTaskClient.keepsWorkspaceOnStop()) return;
        workspaceBackgroundReturnPending = true;
        suspendEmbeddedStartsForFullscreen();
        returnWorkspaceTasks(null, success -> {
            workspaceBackgroundReturnPending = false;
            if (success && !activityDestroyed) resetReturnedWorkspace();
            else scheduleWorkspaceEntry();
        });
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && (!fullHomeInitialized || activeMainSlot < 0
                || activeMainSlot >= windowApps.length || windowApps[activeMainSlot] == null)) {
            for (EmbeddedAppHost host : embeddedHosts) {
                if (host instanceof RootVirtualDisplayHost) {
                    ((RootVirtualDisplayHost) host).restoreDefaultDisplayImeFocus();
                    break;
                }
            }
        }
        if (directBootHome || !fullHomeInitialized) {
            return;
        }
        if (hasFocus) {
            applyStatusBarForCurrentMode();
        }
    }

    private void initializeHostedLandscapeOrientationForwarding() {
        hostedDisplayRotationController = new HostedDisplayRotationController(
                this, mainHandler, new HostedDisplayRotationController.Listener() {
            @Override
            public void onHostedDisplayChanged(int displayId) {
                RootVirtualDisplayHost host = findRootVirtualDisplayHost(displayId);
                if (host != null) {
                    host.onHostedDisplayRotationChanged();
                }
            }

            @Override
            public void onPhysicalLandscapeRotationChanged(int rotation) {
                dispatchPhysicalLandscapeRotationToHostedDisplays(rotation);
            }
        });
        hostedDisplayRotationController.register();
    }

    private void dispatchPhysicalLandscapeRotationToHostedDisplays(int targetRotation) {
        for (EmbeddedAppHost host : embeddedHosts) {
            if (host instanceof RootVirtualDisplayHost) {
                ((RootVirtualDisplayHost) host).onPhysicalLandscapeRotationChanged(
                        targetRotation);
            }
        }
    }

    private void refreshAllHostedSensorLandscapeRotations() {
        if (getLatestPhysicalLandscapeRotation() < 0) {
            return;
        }
        for (EmbeddedAppHost host : embeddedHosts) {
            if (host instanceof RootVirtualDisplayHost) {
                ((RootVirtualDisplayHost) host).onWindowSwitchSettledForSensorRotation();
            }
        }
    }

    private int getLatestPhysicalLandscapeRotation() {
        return hostedDisplayRotationController == null
                ? -1 : hostedDisplayRotationController.getLatestLandscapeRotation();
    }

    private void stopAllHostedSensorLandscapeRotations(String reason) {
        for (EmbeddedAppHost host : embeddedHosts) {
            if (host instanceof RootVirtualDisplayHost) {
                ((RootVirtualDisplayHost) host).stopSensorLandscapeRotationAsync(reason);
            }
        }
    }

    private RootVirtualDisplayHost findRootVirtualDisplayHost(int targetDisplayId) {
        if (targetDisplayId <= Display.DEFAULT_DISPLAY) {
            return null;
        }
        for (EmbeddedAppHost host : embeddedHosts) {
            if (host instanceof RootVirtualDisplayHost
                    && ((RootVirtualDisplayHost) host).getDisplayId() == targetDisplayId) {
                return (RootVirtualDisplayHost) host;
            }
        }
        return null;
    }

    private void applyStatusBarForCurrentMode() {
        if (systemUiController != null) {
            updateSettingsInputWindow();
            systemUiController.apply();
        }
    }

    private void updateSettingsInputWindow() {
        if (systemUiController != null && !activityDestroyed) {
            systemUiController.setHostTextInputActive(workspaceSettingsEditing
                    && !exitOneStepPending && isInternalSettingsSlot(activeMainSlot));
        }
    }

    private void focusActiveHostedDisplay(String reason) {
        RootVirtualDisplayHost activeHost = activeMainSlot >= 0
                && activeMainSlot < embeddedHosts.length
                && embeddedHosts[activeMainSlot] instanceof RootVirtualDisplayHost
                ? (RootVirtualDisplayHost) embeddedHosts[activeMainSlot] : null;
        if (activeHost != null) {
            activeHost.focusHostedDisplayAsync(reason, null);
        }
    }

    private int getActivityDisplayId() {
        Display display = getWindowManager().getDefaultDisplay();
        return display == null ? Display.DEFAULT_DISPLAY : display.getDisplayId();
    }

    private void redirectHomeToDefaultDisplay() {
        MainActivity defaultActivity = defaultDisplayInstance.get();
        if (defaultActivity != null && !defaultActivity.activityDestroyed
                && defaultActivity != this) {
            defaultActivity.scheduleHostedDisplayFocus("virtual HOME redirected");
            defaultActivity.suppressEmbeddedStarts = false;
            finish();
            overridePendingTransition(0, 0);
            return;
        }
        if (getIntent().getBooleanExtra(EXTRA_DEFAULT_DISPLAY_RELAY_ATTEMPTED, false)) {
            Log.e(TAG, "Stop repeated HOME redirect because no default-display instance exists");
            finish();
            overridePendingTransition(0, 0);
            return;
        }
        Intent redirectIntent = new Intent(this, HomeRedirectActivity.class)
                .putExtra(EXTRA_DEFAULT_DISPLAY_RELAY_ATTEMPTED, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ActivityOptions options = ActivityOptions.makeBasic();
                options.setLaunchDisplayId(Display.DEFAULT_DISPLAY);
                startActivity(redirectIntent, options.toBundle());
            } else {
                startActivity(redirectIntent);
            }
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.e(TAG, "Unable to redirect HOME to default display", e);
        } finally {
            finish();
            overridePendingTransition(0, 0);
        }
    }

    private boolean isTaskBeingShelved(int taskId) {
        if (taskId <= 0) {
            return false;
        }
        Map<String, Integer> shelvedTasks = settingsStore == null
                ? Collections.emptyMap() : settingsStore.loadShelvedTasks();
        for (Integer shelvedTaskId : shelvedTasks.values()) {
            if (shelvedTaskId != null && shelvedTaskId == taskId) {
                return true;
            }
        }
        for (EmbeddedAppHost host : embeddedHosts) {
            if (host instanceof ShelfTaskHost
                    && ((ShelfTaskHost) host).isShelvingTask(taskId)) {
                return true;
            }
        }
        return false;
    }

    private void onSystemTaskEvent(
            int event, int displayId, int taskId, String packageName, String componentName) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            handleSystemTaskEvent(event, displayId, taskId, packageName, componentName);
            return;
        }
        CountDownLatch handled = new CountDownLatch(1);
        mainHandler.post(() -> {
            try {
                handleSystemTaskEvent(event, displayId, taskId, packageName, componentName);
            } finally {
                handled.countDown();
            }
        });
        try {
            handled.await(120L, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void handleSystemTaskEvent(
            int event, int displayId, int taskId, String packageName, String componentName) {
        requestRunningTaskStatusRefresh();
        promotePendingImageShareIfReady(
                event, displayId, packageName, componentName);
        if (activityDestroyed || activeMainSlot < 0 || activeMainSlot >= windowCapacity) {
            return;
        }
        LauncherApp currentMainApp = windowApps[activeMainSlot];
        EmbeddedAppHost activeHost = embeddedHosts[activeMainSlot];
        RootVirtualDisplayHost rootHost = activeHost instanceof RootVirtualDisplayHost
                ? (RootVirtualDisplayHost) activeHost : null;
        boolean systemRecentsMovedToFront = event
                == RootVirtualDisplayBridge.TASK_EVENT_MOVED_TO_FRONT
                && isSystemRecentsTask(packageName, componentName);
        if (systemRecentsMovedToFront) {
            if (displayId == Display.DEFAULT_DISPLAY && !isOneStepDefaultHome()) {
                Log.i(TAG, "Leave default-display recents to the configured system HOME");
                return;
            }
            if (displayId == Display.DEFAULT_DISPLAY) {
                
                
                
                Log.i(TAG, "Allow default-display recents; embedded apps release on open"
                        + " and restore on return");
                return;
            }
            RootVirtualDisplayHost recentsHost = findRootVirtualDisplayHost(displayId);
            boolean mainShowsHostedDesktop = rootHost != null
                    && currentMainApp != null && currentMainApp.isHomeEntry();
            if (mainShowsHostedDesktop && displayId == rootHost.getDisplayId()) {
                return;
            }
            if (mainShowsHostedDesktop
                    && rootHost.moveSystemTaskToHostedDisplay(taskId, componentName)) {
                Log.i(TAG, "Moved system recents from display " + displayId
                        + " into main desktop display " + rootHost.getDisplayId());
                return;
            }
            Log.i(TAG, "Dismiss system recents outside main desktop: display=" + displayId
                    + ", mainDesktop=" + mainShowsHostedDesktop);
            if (recentsHost != null) {
                recentsHost.dismissHostedSystemRecents();
            }
            scheduleHostedDisplayFocus("hosted recents dismissed");
            return;
        }
        boolean embeddedAppOpenedToDefaultDisplay = event
                == RootVirtualDisplayBridge.TASK_EVENT_MOVED_TO_FRONT
                && displayId == Display.DEFAULT_DISPLAY
                && !TextUtils.equals(packageName, getPackageName());
        if (embeddedAppOpenedToDefaultDisplay) {
            if (isTaskBeingShelved(taskId)) {
                Log.i(TAG, "[SHELFDBG] ignore default-display task event while shelving: task="
                        + taskId + ", package=" + packageName);
                return;
            }
            int hostedSlot = findSlotHostingPackage(packageName);
            if (hostedSlot >= 0) {
                handleEmbeddedAppReleasedToForeground(
                        hostedSlot, taskId, packageName, componentName);
                return;
            }
            LauncherApp mainApp = activeMainSlot >= 0 && activeMainSlot < windowCapacity
                    ? windowApps[activeMainSlot] : null;
            boolean homeShownInMain = mainApp != null && mainApp.isHomeEntry();
            if (homeShownInMain) {
                Log.i(TAG, "Claim app opened over hosted desktop into slot: "
                        + packageName + ", task=" + taskId);
                addOrFocusLatestApp(packageName);
                return;
            }
        }
        if (event == RootVirtualDisplayBridge.TASK_EVENT_REMOVAL_STARTED) {
            dropReleasedMemoryIfTaskRemoved(taskId, packageName);
        }
        if (event == RootVirtualDisplayBridge.TASK_EVENT_MOVED_TO_FRONT
                && displayId > Display.DEFAULT_DISPLAY
                && findRootVirtualDisplayHost(displayId) != null) {
            
            
            
            RootVirtualDisplayHost frontHost = findRootVirtualDisplayHost(displayId);
            int frontSlot = frontHost.getSlot();
            LauncherApp frontApp = frontSlot >= 0 && frontSlot < windowCapacity
                    ? windowApps[frontSlot] : null;
            if (!activityLifecycleResumed && frontApp != null && !frontApp.isHomeEntry()
                    && TextUtils.equals(frontApp.packageName, packageName)) {
                Log.i(TAG, "Release parked task opened from background: slot=" + frontSlot
                        + ", task=" + taskId + ", app=" + packageName);
                handleEmbeddedAppReleasedToForeground(
                        frontSlot, taskId, packageName, componentName);
                return;
            }
            scheduleHostedDisplayFocus("hosted task moved to front");
        }
        boolean oneStepHomeMovedToFront = event
                == RootVirtualDisplayBridge.TASK_EVENT_MOVED_TO_FRONT
                && displayId == Display.DEFAULT_DISPLAY
                && TextUtils.equals(packageName, getPackageName());
        if (oneStepHomeMovedToFront) {
            
            
            restoreReleasedEmbeddedApps();
            Log.i(TAG, "Route default-display HOME through OneStep containers");
            return;
        }
        RootVirtualDisplayHost eventHost = findRootVirtualDisplayHost(displayId);
        int eventSlot = eventHost == null ? activeMainSlot : eventHost.getSlot();
        if (eventHost != null && isMainPaneSlot(eventSlot)) {
            rootHost = eventHost;
            currentMainApp = windowApps[eventSlot];
        } else {
            eventSlot = activeMainSlot;
        }
        if (rootHost == null) {
            return;
        }
        if (displayId > Display.DEFAULT_DISPLAY
                && rootHost.getDisplayId() != displayId) {
            return;
        }
        LauncherApp currentApp = currentMainApp;
        if (event == RootVirtualDisplayBridge.TASK_EVENT_MOVED_TO_FRONT
                && eventHost != null
                && eventSlot == eventHost.getSlot()
                && displayId == eventHost.getDisplayId()
                && currentApp != null
                && currentApp.isHomeEntry()
                && taskId > 0
                && !TextUtils.isEmpty(packageName)
                && !TextUtils.equals(packageName, getPackageName())) {
            if (adoptHostedAppFromTaskEvent(
                    eventSlot, eventHost, taskId, packageName, componentName)) {
                return;
            }
        }
        if (currentApp == null || currentApp.isHomeEntry()) {
            return;
        }
        if (event == RootVirtualDisplayBridge.TASK_EVENT_STACK_CHANGED) {
            rootHost.checkHostedTaskAfterSystemTaskChange();
            return;
        }
        boolean hostedTaskRemovalStarted = event
                == RootVirtualDisplayBridge.TASK_EVENT_REMOVAL_STARTED
                && (TextUtils.equals(currentApp.packageName, packageName)
                || (TextUtils.isEmpty(packageName)
                && rootHost.matchesHostedTask(currentApp, taskId)));
        boolean hostedTaskMovedToFront = event
                == RootVirtualDisplayBridge.TASK_EVENT_MOVED_TO_FRONT
                && displayId == rootHost.getDisplayId()
                && !TextUtils.equals(packageName, getPackageName());
        if (hostedTaskMovedToFront
                && rootHost.onHostedTaskMovedToFront(
                currentApp, taskId, packageName)) {
            return;
        }
        if (hostedTaskRemovalStarted) {
            if (eventSlot != activeMainSlot) {
                clearInactiveMainAfterTaskRemoval(eventSlot, currentApp);
                return;
            }
            Log.i(TAG, "Take over desktop when hosted task removal starts: slot="
                    + activeMainSlot + ", task=" + taskId
                    + ", app=" + currentApp.packageName);
            onHostedAppExitedAfterBack(activeMainSlot, currentApp);
            return;
        }
        if (displayId <= Display.DEFAULT_DISPLAY) {
            rootHost.checkHostedTaskAfterSystemTaskChange();
        }
    }

    private boolean adoptHostedAppFromTaskEvent(
            int slot, RootVirtualDisplayHost host, int taskId,
            String packageName, String componentName) {
        if (slot < 0 || slot >= windowCapacity || host == null
                || !isMainPaneSlot(slot) || windowApps[slot] == null
                || !windowApps[slot].isHomeEntry()
                || TextUtils.equals(packageName, getPackageName())) {
            return false;
        }
        LauncherApp app = findLauncherAppByFlatComponent(componentName);
        if (app == null || !TextUtils.equals(app.packageName, packageName)) {
            app = createLauncherAppForPackage(packageName);
        }
        if (app == null || app.isHomeEntry()
                || !host.adoptHostedTask(app, taskId)) {
            return false;
        }
        embeddedSyncGenerations[slot]++;
        windowApps[slot] = app;
        setHostedSurfaceAlpha(slot, 1f);
        windowViews[slot].setLiveAppVisible(true);
        renderWindows();
        Log.i(TAG, "Adopt foreground hosted task: slot=" + slot
                + ", display=" + host.getDisplayId()
                + ", task=" + taskId + ", app=" + packageName
                + ", component=" + componentName);
        return true;
    }

    private void clearInactiveMainAfterTaskRemoval(int slot, LauncherApp removedApp) {
        if (!isMainPaneSlot(slot) || slot == activeMainSlot || removedApp == null
                || windowApps[slot] == null
                || !removedApp.isSameInstance(windowApps[slot])) {
            return;
        }
        embeddedSyncGenerations[slot]++;
        windowApps[slot] = null;
        clearHostedAppRevealState(slot);
        windowViews[slot].setLiveAppVisible(false);
        renderWindows();
        Log.i(TAG, "Cleared inactive main pane after hosted task removal: slot=" + slot
                + ", app=" + removedApp.packageName);
    }

    private void scheduleHostedDisplayFocus(String reason) {
        final int generation = ++hostedDisplayFocusGeneration;
        mainHandler.postDelayed(() -> {
            if (!activityDestroyed && activityResumed
                    && generation == hostedDisplayFocusGeneration) {
                focusActiveHostedDisplay(reason);
            }
        }, HOSTED_DISPLAY_FOCUS_DELAY_MS);
    }

    private void cancelScheduledHostedDisplayFocus() {
        hostedDisplayFocusGeneration++;
    }

    private boolean isOneStepDefaultHome() {
        try {
            ComponentName defaultHome = new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME)
                    .resolveActivity(getPackageManager());
            String defaultHomePackage = defaultHome == null
                    ? null : defaultHome.getPackageName();
            return DefaultHomeRoutingPolicy.shouldInterceptSystemHome(
                    getPackageName(), defaultHomePackage);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private boolean isSystemRecentsTask(String packageName, String componentName) {
        if (TextUtils.isEmpty(componentName)) {
            return false;
        }
        ComponentName taskComponent = ComponentName.unflattenFromString(componentName);
        if (taskComponent == null) {
            return false;
        }
        ComponentName configuredRecents = resolveSystemRecentsComponent();
        if (configuredRecents != null) {
            return configuredRecents.equals(taskComponent);
        }
        return false;
    }

    private ComponentName resolveSystemRecentsComponent() {
        if (systemRecentsComponentResolved) {
            return systemRecentsComponent;
        }
        systemRecentsComponentResolved = true;
        try {
            Resources systemResources = Resources.getSystem();
            int resourceId = systemResources.getIdentifier(
                    "config_recentsComponentName", "string", "android");
            if (resourceId != 0) {
                systemRecentsComponent = ComponentName.unflattenFromString(
                        systemResources.getString(resourceId));
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to resolve system recents component: "
                    + e.getClass().getSimpleName());
        }
        return systemRecentsComponent;
    }

    private boolean shouldHideStatusBarForOneStep() {
        return !multiWindowMode || exitOneStepPending || !statusBarSpacingEnabled;
    }

    private synchronized Set<String> getRecordedSensorUidOverrides() {
        return settingsStore.getSensorUidOverrides();
    }

    private synchronized void recordSensorUidOverride(String packageName) {
        settingsStore.recordSensorUidOverride(packageName);
    }

    private synchronized void clearSensorUidOverrideRecord(String packageName) {
        settingsStore.clearSensorUidOverride(packageName);
    }

    @Override
    protected void onDestroy() {
        cancelDockInteraction();
        cancelGestureHistoryRestore();
        dockPreviewExecutor.shutdownNow();
        closeWindowMoveMode();
        clearTransferStationCue();
        hideLegacyPanel();
        if (settingsPanelController != null) settingsPanelController.dispose();
        setWorkspaceNavigationActive(false);
        activityDestroyed = true;
        cancelDragShareTargetQuery();
        dragShareTargetExecutor.shutdownNow();
        if (workspaceTaskClient != null) {
            workspaceTaskClient.close();
            workspaceTaskClient = null;
        }
        sideSlotResumeController.cancel();
        if (topAppStripScrollView != null) {
            topAppStripScrollView.setAdapter(null);
        }
        if (directBootHome) {
            unregisterDirectBootUnlockReceiver();
            releaseDirectBootResources();
            super.onDestroy();
            return;
        }
        if (hyperDragDropHost != null) {
            endHyperDragDropSession();
            HyperDragDropBridge.unregister(hyperDragDropHost);
            hyperDragDropHost = null;
        }
        if (imageDragSessionController != null) {
            imageDragSessionController.cancel();
            imageDragSessionController = null;
        }
        if (slotShelfAnimationController != null) {
            slotShelfAnimationController.release();
            slotShelfAnimationController = null;
        }
        ImageDragBridgeRegistry.unregister(imageDragBridgeListener);
        detachWorkspaceDockWindow();
        removeMainPaneSwapWindow(true);
        if (sessionLogRecorder != null) {
            sessionLogRecorder.close();
            sessionLogRecorder = null;
        }
        MainActivity replacementActivity = defaultDisplayInstance.get();
        boolean supersededOnDefaultDisplay = replacementActivity != null
                && replacementActivity != this
                && !replacementActivity.activityDestroyed;
        if (replacementActivity == this) {
            defaultDisplayInstance.clear();
        }
        if (nonDefaultDisplayHomeRelay) {
            launcherIconExecutor.shutdownNow();
            imageDragIoExecutor.shutdownNow();
            mediaRootExecutor.shutdownNow();
            hookSettingsExecutor.shutdownNow();
            visualEffectExecutor.shutdownNow();
            wallpaperExecutor.shutdownNow();
            pipDockExecutor.shutdownNow();
            runningTaskExecutor.shutdownNow();
            releaseEmbeddedResources();
            super.onDestroy();
            return;
        }
        cancelScheduledHostedDisplayFocus();
        unregisterLauncherIconChangeReceiver();
        cancelWindowSurfaceAnimation();
        if (hostedDisplayRotationController != null) {
            hostedDisplayRotationController.close();
        }
        if (systemUiController != null) {
            systemUiController.close();
            systemUiController = null;
        }
        mainHandler.removeCallbacks(cornerTriggerPreviewHideRunnable);
        mainHandler.removeCallbacks(drainCrossAppRoutesRunnable);
        mainHandler.removeCallbacks(retryPendingBusyAddOrFocusRunnable);
        pendingBusyAddOrFocusApp = null;
        mainHandler.removeCallbacks(flushDeferredWindowSwitchWorkRunnable);
        mainHandler.removeCallbacks(pipMonitorRunnable);
        mainHandler.removeCallbacks(pipDockBoundsUpdateRunnable);
        mainHandler.removeCallbacks(runningTaskMonitorRunnable);
        cancelScheduledEmbeddedSlotRefresh();
        windowSwitchAnimationCritical = false;
        deferredWindowSwitchUiWork = 0;
        pendingCrossAppRoutes.clear();
        routedLaunchIntents.clear();
        pauseMediaMonitoring();
        if (!supersededOnDefaultDisplay && (isFinishing() || exitOneStepPending)) {
            cancelPendingEmbeddedStarts();
        }
        if (topPanelController != null) {
            topPanelController.close();
            topPanelController = null;
        }
        mediaRootExecutor.shutdownNow();
        hookSettingsExecutor.shutdownNow();
        launcherIconExecutor.shutdownNow();
        imageDragIoExecutor.shutdownNow();
        visualEffectExecutor.shutdownNow();
        wallpaperExecutor.shutdownNow();
        pipDockExecutor.shutdown();
        runningTaskExecutor.shutdownNow();
        if (supersededOnDefaultDisplay && !embeddedResourcesReleased) {
            Log.w(TAG, "Keep superseded virtual displays for "
                    + SUPERSEDED_DISPLAY_RELEASE_GRACE_MS
                    + "ms while Android completes the pending HOME dispatch");
            mainHandler.postDelayed(() -> releaseEmbeddedResources(true),
                    SUPERSEDED_DISPLAY_RELEASE_GRACE_MS);
        } else {
            releaseEmbeddedResources();
        }
        unregisterSystemBackCallback();
        super.onDestroy();
    }

    private void releaseEmbeddedResources() {
        releaseEmbeddedResources(false);
    }

    private void releaseEmbeddedResources(boolean supersededByReplacement) {
        if (embeddedResourcesReleased) {
            return;
        }
        embeddedResourcesReleased = true;
        for (EmbeddedAppHost host : embeddedHosts) {
            if (host != null) {
                if (supersededByReplacement && host instanceof RootVirtualDisplayHost) {
                    ((RootVirtualDisplayHost) host).releaseForActivityReplacement();
                } else {
                    host.release();
                }
            }
        }
        displayImePolicyExecutor.shutdownNow();
        try {
            sensorPolicyExecutor.execute(persistentRootShell::close);
            sensorPolicyExecutor.shutdown();
        } catch (RuntimeException e) {
            sensorPolicyExecutor.shutdownNow();
            persistentRootShell.close();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_PICK_BACKGROUND && resultCode == RESULT_OK && data != null) {
            saveSelectedBackground(data.getData(), data.getFlags());
        }
        
        
        if (settingsPanelController != null) {
            settingsPanelController.dispatchActivityResult(requestCode, resultCode, data);
        }
    }

    private void exportSessionLog(String diagnosticSummary) {
        SessionLogRecorder recorder = sessionLogRecorder;
        SessionLogRecorder.ExportCallback callback = result -> mainHandler.post(() -> {
            if (activityDestroyed) {
                return;
            }
            String message = result.isSuccessful()
                    ? "日志已导出：Download/" + result.getFileName()
                    : "日志导出失败：" + result.getErrorMessage();
            Toast.makeText(MainActivity.this, message, Toast.LENGTH_LONG).show();
        });
        boolean accepted = recorder == null
                ? SessionLogRecorder.exportSnapshot(this, diagnosticSummary, callback)
                : recorder.export(diagnosticSummary, callback);
        Toast.makeText(this, accepted ? "正在导出日志…" : "日志正在导出",
                Toast.LENGTH_SHORT).show();
    }

    @SuppressLint("GestureBackNavigation")
    @Override
    public void onBackPressed() {
        if (directBootHome || !fullHomeInitialized) {
            return;
        }
        handleSystemBack();
    }

    private boolean isCurrentUserUnlocked() {
        UserManager userManager = getSystemService(UserManager.class);
        return userManager == null || userManager.isUserUnlocked();
    }

    private void showDirectBootHome() {
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window directBootWindow = getWindow();
        directBootWindow.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        directBootWindow.setFormat(PixelFormat.OPAQUE);
        directBootWindow.setBackgroundDrawable(new ColorDrawable(Color.BLACK));
        directBootWindow.setStatusBarColor(Color.BLACK);
        directBootWindow.setNavigationBarColor(Color.BLACK);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        content.setBackgroundColor(Color.BLACK);

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.mipmap.ic_launcher);
        icon.setContentDescription(getString(R.string.app_name));
        int iconSize = dp(72);
        content.addView(icon, new LinearLayout.LayoutParams(iconSize, iconSize));

        TextView label = new TextView(this);
        label.setText(R.string.app_name);
        label.setTextColor(Color.WHITE);
        label.setGravity(Gravity.CENTER);
        setDpTextSize(label, 18f);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelParams.topMargin = dp(16);
        content.addView(label, labelParams);
        root.addView(content, matchFrame());
        setContentView(root);
    }

    private void registerDirectBootUnlockReceiver() {
        if (directBootUnlockReceiverRegistered) {
            return;
        }
        IntentFilter filter = new IntentFilter(Intent.ACTION_USER_UNLOCKED);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(directBootUnlockReceiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(directBootUnlockReceiver, filter);
            }
            directBootUnlockReceiverRegistered = true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to register Direct Boot unlock receiver", e);
        }
        if (isCurrentUserUnlocked()) {
            initializeFullHomeAfterDirectBootUnlock();
        }
    }

    private void unregisterDirectBootUnlockReceiver() {
        if (!directBootUnlockReceiverRegistered) {
            return;
        }
        try {
            unregisterReceiver(directBootUnlockReceiver);
        } catch (RuntimeException ignored) {
        }
        directBootUnlockReceiverRegistered = false;
    }

    private void initializeFullHomeAfterDirectBootUnlock() {
        if (!directBootHome || directBootInitializationRequested || activityDestroyed
                || !isCurrentUserUnlocked()) {
            return;
        }
        directBootInitializationRequested = true;
        unregisterDirectBootUnlockReceiver();
        Log.i(TAG, "User unlocked; initializing full OneStep HOME in place");
        mainHandler.post(() -> {
            if (!activityDestroyed && directBootHome) {
                initializeFullHome();
            }
        });
    }

    private void releaseDirectBootResources() {
        mainHandler.removeCallbacksAndMessages(null);
        mediaRootExecutor.shutdownNow();
        hookSettingsExecutor.shutdownNow();
        displayImePolicyExecutor.shutdownNow();
        sensorPolicyExecutor.shutdownNow();
        visualEffectExecutor.shutdownNow();
        wallpaperExecutor.shutdownNow();
        pipDockExecutor.shutdownNow();
        runningTaskExecutor.shutdownNow();
        launcherIconExecutor.shutdownNow();
        imageDragIoExecutor.shutdownNow();
        persistentRootShell.close();
    }

    private void registerSystemBackCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || systemBackCallback != null) {
            return;
        }
        systemBackCallback = this::handleSystemBack;
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, systemBackCallback);
    }

    private void unregisterSystemBackCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || systemBackCallback == null) {
            return;
        }
        try {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(systemBackCallback);
        } catch (IllegalArgumentException ignored) {
        }
        systemBackCallback = null;
    }

    @SuppressLint("MissingPermission")
    private View createWorkspace() {
        FrameLayout root = new FrameLayout(this);
        rootContainer = root;
        if (pendingWorkspaceForeground != null) setWorkspaceHandoffCover(true);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            updateBottomGestureSafeInsetHeight(insets);
            return insets;
        });
        root.setOnDragListener(this::handleNativeContentDrag);
        root.setBackground(makeWallpaperFallback());

        oneStepBackgroundView = new BlurredBackgroundView(
                this,
                visualEffectExecutor,
                this::loadCurrentListBackgroundDrawable,
                () -> windowSwitchAnimationCritical,
                () -> activityDestroyed);
        oneStepBackgroundView.setBlurEnabled(settingsStore.isBackgroundBlurEnabled());
        oneStepBackgroundView.setOnGlassBackdropChanged(this::refreshDockGlassBackdrop);
        root.addView(oneStepBackgroundView, matchFrame());

        workspace = new WorkspaceFrame();
        workspace.setBackgroundColor(Color.TRANSPARENT);
        workspace.setClipChildren(true);
        workspace.setClipToPadding(true);
        workspace.addOnLayoutChangeListener((view, left, top, right, bottom,
                                             oldLeft, oldTop, oldRight, oldBottom) -> {
            int width = right - left;
            int height = bottom - top;
            int oldWidth = oldRight - oldLeft;
            int oldHeight = oldBottom - oldTop;
            if (width > 0 && height > 0) scheduleWorkspaceEntry();
            if (activityDestroyed || oldWidth <= 0 || oldHeight <= 0
                    || width <= 0 || height <= 0
                    || (width == oldWidth && height == oldHeight)) {
                return;
            }
            view.post(() -> {
                if (!activityDestroyed && view == workspace
                        && view.getWidth() == width && view.getHeight() == height) {
                    updatePinnedStripGeometry();
                    applyWindowLayout(false);
                }
            });
        });
        root.addView(workspace, matchFrame());

        screenContainerBackground = new View(this);
        screenContainerBackground.setBackgroundColor(Color.BLACK);
        workspace.addView(screenContainerBackground, matchFrame());

        topChromeContainer = new FrameLayout(this);
        topChromeContent = new LinearLayout(this);
        topChromeContent.setOrientation(LinearLayout.VERTICAL);
        topChromeContent.setPadding(0, getStatusBarSpacingHeight(), 0, 0);
        topChromeContainer.addView(topChromeContent, matchFrame());
        appendTopChromeRows();
        FrameLayout.LayoutParams topChromeLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, getTopChromeHeight(), Gravity.TOP);
        root.addView(topChromeContainer, topChromeLp);
        createWorkspaceDock(root);

        activeMainSlot = 0;
        firstMainSlot = activeMainSlot;
        dualMainLayout = shouldUseDualMainLayout(getResources().getConfiguration());
        secondMainSlot = dualMainLayout ? 1 : -1;
        multiWindowMode = false;
        initializeSideSlotOrder();

        for (int slot = 0; slot < windowCapacity; slot++) createWindowView(slot);

        mainPaneSwapControl = createMainPaneSwapControl();
        mainPaneSwapWindowManager = getWindowManager();

        setTopChromeVisible(false, false);
        applyWindowLayout(false);
        addCornerTriggers(root);
        return root;
    }

    private void createWindowView(int slot) {
        windowViews[slot] = new OneStepWindowView(
                this, slot == activeMainSlot, windowViewCallbacks);
        windowViews[slot].setMainWindowMode(isMainPaneSlot(slot));
        windowViews[slot].setOnClickListener(v -> {
            if (isWindowSwitchInputGated()) {
                return;
            }
            if (slot == pinnedWindowSlot) {
                return;
            }
            if (isMainPaneSlot(slot)) {
                activateMainPane(slot, true);
            } else {
                swapWithMain(slot);
            }
        });
        windowViews[slot].setOnLongClickListener(v -> {
            if (isWindowSwitchInputGated()) {
                return true;
            }
            if (slot == pinnedWindowSlot) {
                return false;
            }
            if (isMainPaneSlot(slot)) {
                activateMainPane(slot, true);
                syncEmbeddedSlot(slot);
            } else {
                swapWithMain(slot);
            }
            return true;
        });
    }

    private void initializeSideSlotOrder() {
        sideSlotOrder.clear();
        for (int slot = 0; slot < windowCapacity; slot++) {
            if (!isMainPaneSlot(slot)) {
                sideSlotOrder.add(slot);
            }
        }
    }

    private void applyWindowLayout(boolean animate) {
        applyWindowLayout(animate, null);
    }

    private void applyWindowLayout(boolean animate, Runnable onAnimationFinished) {
        applyWindowLayout(animate, onAnimationFinished, true);
    }

    private void applyWindowLayout(boolean animate, Runnable onAnimationFinished,
                                   boolean allowSurfaceLayerAnimation) {
        applyWindowLayout(animate, onAnimationFinished, allowSurfaceLayerAnimation, false);
    }

    private void applyWindowLayout(boolean animate, Runnable onAnimationFinished,
                                   boolean allowSurfaceLayerAnimation, boolean linearHandoff) {
        applyWindowLayout(animate, onAnimationFinished, allowSurfaceLayerAnimation, linearHandoff, null);
    }

    private void applyWindowLayout(boolean animate, Runnable onAnimationFinished,
                                   boolean allowSurfaceLayerAnimation, boolean linearHandoff,
                                   TopComponentMotion motion) {
        if (workspace == null || activityDestroyed) {
            return;
        }
        updateSettingsInputWindow();
        if (windowAnimationController != null) {
            windowAnimationController.completePendingLayout();
        }
        if (workspace.getWidth() == 0 || workspace.getHeight() == 0) {
            workspace.post(() -> applyWindowLayout(false, onAnimationFinished));
            return;
        }

        finishTopComponentMotion(topComponentMotion);
        topComponentMotion = motion;
        appliedBottomGestureSpacingHeight = getBottomGestureSpacingHeight();
        updatePinnedStripGeometry();
        if (motion != null) motion.apply(0d);
        laidOutPinnedWindowSlot = visiblePinnedWindowSlot();
        if (workspaceTaskClient != null) workspaceTaskClient.setDockPresentation(isWorkspaceDockActive());
        refreshWorkspaceDockApps(false);
        Rect[] targetRects = calculateWindowRects();
        if (laidOutPinnedWindowSlot >= 0) {
            laidOutPinnedWindowFrame.set(targetRects[laidOutPinnedWindowSlot]);
        } else {
            laidOutPinnedWindowFrame.setEmpty();
        }
        updateScreenContainerBackground();
        updateWorkspaceDockControl();
        updateWorkspaceDock();
        ensureWindowChildren();
        updateMainPaneSwapControl(targetRects);

        for (int slot = 0; slot < windowCapacity; slot++) {
            // During an animated transition every currently-visible slot
            // stays visible so it glides to its (possibly offscreen) target
            // rect; hiding a departing slot here made it snap in place after
            // the animation finished, which read as a flash. The next
            // non-animated layout pass parks unused slots INVISIBLE so they
            // never intercept touches.
            boolean requestedVisible = shouldShowWindowSlot(slot);
            boolean visible = requestedVisible;
            if (!visible && animate && hasLaidOutWindowFrames()) {
                visible = windowViews[slot].getVisibility() == View.VISIBLE;
            }
            windowViews[slot].setVisibility(visible ? View.VISIBLE : View.INVISIBLE);
            EmbeddedAppHost host = embeddedHosts[slot];
            if (host != null) {
                host.setRenderingEnabled(shouldRenderWindowSlot(slot));
            }
            windowViews[slot].setMainWindowMode(isMainPaneSlot(slot) || slot == pinnedWindowSlot);
            windowViews[slot].setDividerVisible(multiWindowMode);
        }

        Runnable exitCompletion = workspaceExitLayoutCompletion;
        Runnable layoutFinished = () -> {
            if (motion != null) finishTopComponentMotion(motion);
            for (int slot = 0; slot < windowCapacity; slot++) {
                boolean visible = shouldShowWindowSlot(slot);
                windowViews[slot].setVisibility(visible ? View.VISIBLE : View.INVISIBLE);
                EmbeddedAppHost host = embeddedHosts[slot];
                if (host != null) {
                    host.setRenderingEnabled(shouldRenderWindowSlot(slot));
                }
            }
            scheduleWorkspaceTaskPlacement();
            keepMainPaneSwapControlOnTop();
            if (onAnimationFinished != null) {
                onAnimationFinished.run();
            } else if (exitCompletion == null) {
                scheduleEmbeddedSlotRefresh();
            }
            sideSlotResumeController.resume();
            scheduleBottomGestureLayoutUpdate();
            // A relayout can replace the exit animation before its callback runs.
            if (exitCompletion != null && workspaceExitLayoutCompletion == exitCompletion) {
                workspaceExitLayoutCompletion = null;
                exitCompletion.run();
            }
        };

        if (!animate || !hasLaidOutWindowFrames()) {
            cancelWindowSurfaceAnimation();
            for (int slot = 0; slot < windowCapacity; slot++) {
                setWindowFrame(windowViews[slot], targetRects[slot]);
                resetWindowTransform(windowViews[slot]);
            }
            applyWindowZOrder();
            layoutFinished.run();
            return;
        }

        animateWindowFrames(targetRects, layoutFinished, allowSurfaceLayerAnimation, linearHandoff, motion);
    }

    private boolean shouldRenderWindowSlot(int slot) {
        if (exitOneStepPending && slot != activeMainSlot) {
            return false;
        }
        return shouldShowWindowSlot(slot)
                && (isMainPaneSlot(slot) || slot == pinnedWindowSlot || !sideSlotResumeController.isPending(slot));
    }

    private boolean shouldShowWindowSlot(int slot) {
        if (shouldExpandWorkspaceSettings() && slot != activeMainSlot) return false;
        if (slot == pinnedWindowSlot) return visiblePinnedWindowSlot() >= 0;
        if (isWorkspaceDockActive() && !isMainPaneSlot(slot)) return false;
        return isSlotInViewport(slot) && !embeddedSlotClosing[slot]
                && (multiWindowMode || slot == activeMainSlot);
    }

    private void ensureWindowChildren() {
        for (int slot = 0; slot < windowCapacity; slot++) {
            OneStepWindowView windowView = windowViews[slot];
            if (windowView.getParent() != workspace) {
                ViewParent parent = windowView.getParent();
                if (parent instanceof ViewGroup) {
                    ((ViewGroup) parent).removeView(windowView);
                }
                workspace.addView(windowView);
            }
        }
    }

    private void updateScreenContainerBackground() {
        if (screenContainerBackground == null) {
            return;
        }
        screenContainerBackground.setBackgroundColor(!multiWindowMode
                && hasSwappableWindowContent(activeMainSlot) ? Color.BLACK : Color.TRANSPARENT);
        int topMargin = multiWindowMode ? getTopChromeHeight() : 0;
        int bottomMargin = getBottomGestureSpacingHeight();
        FrameLayout.LayoutParams layoutParams =
                (FrameLayout.LayoutParams) screenContainerBackground.getLayoutParams();
        if (layoutParams.topMargin == topMargin && layoutParams.bottomMargin == bottomMargin) {
            return;
        }
        layoutParams.topMargin = topMargin;
        layoutParams.bottomMargin = bottomMargin;
        screenContainerBackground.setLayoutParams(layoutParams);
    }

    private Rect[] calculateWindowRects() {
        Rect[] frames = calculateBaseWindowRects(multiWindowMode, true);
        int pinned = visiblePinnedWindowSlot();
        if (pinned >= 0) frames[pinned] = pinnedWindowFrame();
        Rect area = workspaceWindowArea();
        if (isWorkspaceDockActive() && !area.isEmpty()) {
            int mainBottom = area.bottom - dockHeight(area);
            int first = layoutFirstMainSlot(), second = layoutSecondMainSlot();
            if (second < 0 || second == first || shouldExpandWorkspaceSettings()) {
                frames[activeMainSlot].set(area.left, area.top, area.right, mainBottom);
            } else {
                int gap = dp(2);
                int middle = area.centerX();
                int left = mainOnLeft ? first : second;
                int right = mainOnLeft ? second : first;
                frames[left].set(area.left, area.top, middle - gap / 2, mainBottom);
                frames[right].set(middle + (gap + 1) / 2, area.top, area.right, mainBottom);
            }
            // Park the hidden slots outside the workspace so frame-based hit tests cannot
            // select them over the enlarged main pane. Task bindings are kept intact.
            for (int slot : sideSlotOrder) {
                if (slot != pinned && !isMainPaneSlot(slot)) {
                    frames[slot].offsetTo(area.right + dp(3), area.top);
                }
            }
            return frames;
        }
        if (!multiWindowMode || !experimental.enabled() || area.isEmpty()) return frames;
        if (shouldExpandWorkspaceSettings()) {
            frames[activeMainSlot] = area;
        } else if (!experimental.bounds().isEmpty()) {
            List<Integer> slots = experimentalLayoutSlots();
            List<Rect> defaults = WorkspaceExperimentalLayout.normalizedFrames(frames, area, slots);
            WorkspaceExperimentalLayout.placeFrames(frames, area, slots,
                    WorkspaceExperimentalLayout.resolve(defaults, experimental.bounds()));
        }
        return frames;
    }

    private Rect workspaceWindowArea() {
        int bottom = workspace.getHeight() - getBottomGestureSpacingHeight();
        if (bottom <= 0) return new Rect();
        return new Rect(0, Math.min(getTopChromeHeight(), bottom - 1), workspace.getWidth(), bottom);
    }

    private int layoutFirstMainSlot() {
        return mainPanesSwapped && secondMainSlot >= 0 ? secondMainSlot : firstMainSlot;
    }

    private int layoutSecondMainSlot() {
        return mainPanesSwapped && secondMainSlot >= 0 ? firstMainSlot : secondMainSlot;
    }

    private List<Integer> experimentalLayoutSlots() {
        List<Integer> positions = new ArrayList<>(getEnabledWindowCount());
        if (experimental.tiled() || experimental.custom()) {
            for (int slot = 0; slot < windowCapacity; slot++) {
                if (slot != pinnedWindowSlot && isWindowSlotEnabled(slot)) positions.add(slot);
            }
        } else {
            positions.add(layoutFirstMainSlot());
            if (secondMainSlot >= 0) positions.add(layoutSecondMainSlot());
            positions.addAll(sideSlotOrder.subList(0, getSideWindowCount()));
        }
        return positions;
    }

    private Rect[] calculateBaseWindowRects(boolean multiWindow, boolean useViewport) {
        int contentHeight = workspace.getHeight() - getBottomGestureSpacingHeight();
        List<Integer> visibleSides = useViewport ? visibleSideSlots()
                : sideSlotOrder.subList(0, getSideWindowCount());
        Rect[] frames = WindowLayoutCalculator.calculate(
                windowCapacity,
                workspace.getWidth(),
                contentHeight,
                dp(2),
                getTopChromeHeight(),
                multiWindow,
                verticalWindowLayout,
                activeMainSlot,
                layoutFirstMainSlot(),
                layoutSecondMainSlot(),
                visibleSides,
                visibleSides.size(),
                mainOnLeft,
                dp(3));
        if (!multiWindow || !experimental.enabled() || workspace.getWidth() <= 0 || contentHeight <= 0) {
            return frames;
        }
        Rect area = workspaceWindowArea();
        if (experimental.tiled() || experimental.custom()) {
            WorkspaceExperimentalLayout.placeGrid(frames, area, experimentalLayoutSlots(), dp(2));
        } else if (visibleSides.size() > MAX_SIDE_WINDOWS) {
            WorkspaceExperimentalLayout.placeExtendedSplit(frames, area, layoutFirstMainSlot(),
                    layoutSecondMainSlot(), visibleSides,
                    verticalWindowLayout, mainOnLeft,
                    workspace.getWidth() / (float) Math.max(1, workspace.getHeight()), dp(2));
        }
        return frames;
    }

    private boolean shouldExpandWorkspaceSettings() {
        return multiWindowMode && experimental.enabled()
                && (experimental.allWindowsTouch() || experimental.tiled() || experimental.custom()
                || !experimental.bounds().isEmpty()
                || getSideWindowCount() > MAX_SIDE_WINDOWS)
                && (isInternalSettingsSlot(activeMainSlot) || pendingInternalSettingsSlot == activeMainSlot);
    }

    private ImageView createMainPaneSwapControl() {
        ImageView control = new ImageView(this);
        control.setImageResource(R.drawable.main_pane_swap);
        control.setPadding(
                dp(MAIN_PANE_SWAP_ICON_HORIZONTAL_PADDING_DP),
                dp(MAIN_PANE_SWAP_ICON_VERTICAL_PADDING_DP),
                dp(MAIN_PANE_SWAP_ICON_HORIZONTAL_PADDING_DP),
                dp(MAIN_PANE_SWAP_ICON_VERTICAL_PADDING_DP));
        control.setScaleType(ImageView.ScaleType.FIT_CENTER);
        control.setContentDescription("交换两个主屏幕");
        control.setClickable(true);
        control.setFocusable(true);
        control.setElevation(dp(32));
        control.setTranslationZ(dp(32));

        GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.RECTANGLE);
        background.setCornerRadius(dp(MAIN_PANE_SWAP_BUTTON_WIDTH_DP / 2f));
        background.setColor(0xe629332e);
        background.setStroke(dp(1), 0xb3ffffff);
        control.setBackground(new RippleDrawable(
                ColorStateList.valueOf(0x40ffffff), background, null));
        control.setVisibility(View.GONE);
        control.setOnClickListener(v -> swapMainPanePositions());
        return control;
    }

    private void updateMainPaneSwapControl(Rect[] targetRects) {
        if (mainPaneSwapControl == null) {
            return;
        }
        boolean visible = dualMainLayout && multiWindowMode && !experimental.tiled() && !experimental.custom()
                && !shouldExpandWorkspaceSettings()
                && firstMainSlot >= 0 && secondMainSlot >= 0
                && firstMainSlot < targetRects.length && secondMainSlot < targetRects.length;
        if (!visible) {
            removeMainPaneSwapWindow(false);
            return;
        }

        Rect firstRect = targetRects[firstMainSlot];
        Rect secondRect = targetRects[secondMainSlot];
        Rect leftRect = firstRect.left <= secondRect.left ? firstRect : secondRect;
        Rect rightRect = leftRect == firstRect ? secondRect : firstRect;
        int centerX = (leftRect.right + rightRect.left) / 2;
        int overlapTop = Math.max(leftRect.top, rightRect.top);
        int overlapBottom = Math.min(leftRect.bottom, rightRect.bottom);
        int centerY = (overlapTop + overlapBottom) / 2;
        int buttonWidth = dp(MAIN_PANE_SWAP_BUTTON_WIDTH_DP);
        int buttonHeight = dp(MAIN_PANE_SWAP_BUTTON_HEIGHT_DP);
        int[] workspaceLocation = new int[2];
        workspace.getLocationOnScreen(workspaceLocation);
        showOrUpdateMainPaneSwapWindow(
                workspaceLocation[0] + centerX - buttonWidth / 2,
                workspaceLocation[1] + centerY - buttonHeight / 2,
                buttonWidth,
                buttonHeight);
    }

    private void showOrUpdateMainPaneSwapWindow(
            int left, int top, int width, int height) {
        if (activityDestroyed || rootContainer == null || mainPaneSwapControl == null) {
            return;
        }
        View decorView = getWindow().getDecorView();
        if (!rootContainer.isAttachedToWindow() || decorView.getWindowToken() == null) {
            rootContainer.post(() -> {
                if (!activityDestroyed) {
                    applyWindowLayout(false);
                }
            });
            return;
        }

        if (mainPaneSwapWindowLayoutParams == null) {
            mainPaneSwapWindowLayoutParams = new WindowManager.LayoutParams(
                    width,
                    height,
                    WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            mainPaneSwapWindowLayoutParams.gravity = Gravity.TOP | Gravity.START;
            mainPaneSwapWindowLayoutParams.setTitle("OneStep main pane swap");
        }
        mainPaneSwapWindowLayoutParams.token = decorView.getWindowToken();
        mainPaneSwapWindowLayoutParams.x = left;
        mainPaneSwapWindowLayoutParams.y = top;
        mainPaneSwapWindowLayoutParams.width = width;
        mainPaneSwapWindowLayoutParams.height = height;
        mainPaneSwapControl.setVisibility(View.VISIBLE);

        try {
            if (mainPaneSwapWindowAttached) {
                mainPaneSwapWindowManager.updateViewLayout(
                        mainPaneSwapControl, mainPaneSwapWindowLayoutParams);
            } else {
                mainPaneSwapWindowManager.addView(
                        mainPaneSwapControl, mainPaneSwapWindowLayoutParams);
                mainPaneSwapWindowAttached = true;
            }
        } catch (WindowManager.BadTokenException | IllegalArgumentException e) {
            mainPaneSwapWindowAttached = false;
            mainPaneSwapControl.setVisibility(View.GONE);
            Log.w(TAG, "Unable to attach main pane swap window: "
                    + e.getClass().getSimpleName());
        }
    }

    private void removeMainPaneSwapWindow(boolean immediate) {
        if (!mainPaneSwapWindowAttached || mainPaneSwapWindowManager == null
                || mainPaneSwapControl == null) {
            return;
        }
        try {
            if (immediate) {
                mainPaneSwapWindowManager.removeViewImmediate(mainPaneSwapControl);
            } else {
                mainPaneSwapWindowManager.removeView(mainPaneSwapControl);
            }
        } catch (IllegalArgumentException ignored) {
        }
        mainPaneSwapWindowAttached = false;
        mainPaneSwapControl.setVisibility(View.GONE);
    }

    private void keepMainPaneSwapControlOnTop() {
        if (mainPaneSwapWindowAttached && mainPaneSwapControl != null) {
            mainPaneSwapControl.invalidate();
        }
    }

    private void swapMainPanePositions() {
        if (!dualMainLayout || !multiWindowMode || secondMainSlot < 0
                || exitOneStepPending || isWindowAnimationRunning()
                || !hasSwappableWindowContent(firstMainSlot)
                || !hasSwappableWindowContent(secondMainSlot)) {
            return;
        }
        mainPanesSwapped = !mainPanesSwapped;
        applyWindowLayout(true, null, false);
    }

    private boolean hasLaidOutWindowFrames() {
        for (int slot = 0; slot < windowCapacity; slot++) {
            if (!isSlotInViewport(slot)) {
                continue;
            }
            OneStepWindowView windowView = windowViews[slot];
            if (windowView.getWidth() <= 0 || windowView.getHeight() <= 0) {
                return false;
            }
        }
        return true;
    }

    private void gateWindowSwitchInputForAnimation(long durationMs) {
        windowSwitchInputGateUntilUptime = SystemClock.uptimeMillis()
                + Math.max(0L, durationMs - 100L);
    }

    private boolean isWindowSwitchInputGated() {
        return SystemClock.uptimeMillis() < windowSwitchInputGateUntilUptime;
    }

    private void animateWindowFrames(Rect[] targetRects, Runnable onAnimationFinished,
                                     boolean allowSurfaceLayerAnimation, boolean linearHandoff,
                                     TopComponentMotion motion) {
        long now = SystemClock.uptimeMillis();
        boolean rapidSwitch = lastWindowFrameSwitchAtUptimeMs > 0L
                && now - lastWindowFrameSwitchAtUptimeMs
                < RAPID_MAIN_SLOT_SWITCH_WINDOW_MS;
        lastWindowFrameSwitchAtUptimeMs = now;
        int switchAnimationMs = motion != null
                ? (motion.expanding() ? TOP_COMPONENT_EXPAND_MS : TOP_COMPONENT_COLLAPSE_MS)
                : rapidSwitch ? WINDOW_FRAME_SWITCH_ANIMATION_MS / 2 : WINDOW_FRAME_SWITCH_ANIMATION_MS;
        if (windowAnimationController != null) {
            windowAnimationController.setAnimationDurationMs(switchAnimationMs);
        }
        boolean allowSurfaceLayer = allowSurfaceLayerAnimation
                && !mainPaneSwapWindowAttached
                && !isInternalSettingsVisible();
        gateWindowSwitchInputForAnimation(switchAnimationMs);
        android.animation.TimeInterpolator easing = motion == null ? null : motion.interpolator();
        java.util.function.DoubleConsumer onProgress = motion == null ? null : motion::apply;
        if (linearHandoff && topChromeContainer != null) {
            View chrome = topChromeContainer;
            int height = getTopChromeHeight();
            easing = new android.view.animation.PathInterpolator(.2f, .55f, .3f, 1f);
            onProgress = fraction -> chrome.setTranslationY((float) (-height * (1d - fraction)));
        }
        windowAnimationController.animate(
                targetRects, onAnimationFinished, allowSurfaceLayer, linearHandoff, easing, onProgress);
    }

    private void cancelWindowSurfaceAnimation() {
        finishTopComponentMotion(topComponentMotion);
        if (windowAnimationController != null) {
            windowAnimationController.cancelAndReset();
        }
        if (workspace != null) {
            workspace.removeCallbacks(refreshAllEmbeddedSlotLayoutsRunnable);
        }
        embeddedLayoutRefreshPending = false;
        removeEmbeddedLayoutRefreshPreDrawListener();
    }

    private boolean isWindowAnimationRunning() {
        return windowAnimationController != null && windowAnimationController.isRunning();
    }

    private void beginWindowSwitchAnimationCriticalSection() {
        mainHandler.removeCallbacks(flushDeferredWindowSwitchWorkRunnable);
        windowSwitchAnimationCritical = true;
    }

    private void scheduleDeferredWindowSwitchWorkFlush() {
        mainHandler.removeCallbacks(flushDeferredWindowSwitchWorkRunnable);
        mainHandler.postDelayed(flushDeferredWindowSwitchWorkRunnable,
                POST_ANIMATION_NON_CRITICAL_WORK_DELAY_MS);
    }

    private boolean deferWindowSwitchUiWork(int workFlags) {
        if (!windowSwitchAnimationCritical) {
            return false;
        }
        deferredWindowSwitchUiWork |= workFlags;
        return true;
    }

    private void flushDeferredWindowSwitchWork() {
        if (activityDestroyed) {
            windowSwitchAnimationCritical = false;
            deferredWindowSwitchUiWork = 0;
            return;
        }
        if (isWindowAnimationRunning()) {
            scheduleDeferredWindowSwitchWorkFlush();
            return;
        }
        windowSwitchAnimationCritical = false;
        int workFlags = deferredWindowSwitchUiWork;
        deferredWindowSwitchUiWork = 0;

        if ((workFlags & DEFERRED_MEDIA_SESSION_REFRESH) != 0) {
            refreshActiveMediaController();
        } else if ((workFlags & DEFERRED_MEDIA_UI_REFRESH) != 0) {
            updateMediaUi();
        } else if ((workFlags & DEFERRED_PLAYLIST_REFRESH) != 0) {
            updatePlaylistPanel();
        }
        if ((workFlags & DEFERRED_TOP_COMPONENT_REFRESH) != 0) {
            refreshTopStatusComponents();
        }
    }

    private void applyWindowZOrder() {
        for (int slot : sideSlotOrder) {
            if (!isWindowSlotEnabled(slot)) {
                continue;
            }
            OneStepWindowView sideView = windowViews[slot];
            sideView.setElevation(0f);
            sideView.setTranslationZ(0f);
            sideView.setZ(0f);
            sideView.bringToFront();
        }
        int otherMainSlot = getOtherMainSlot(activeMainSlot);
        if (otherMainSlot >= 0) {
            OneStepWindowView otherMainView = windowViews[otherMainSlot];
            otherMainView.setElevation(dp(4));
            otherMainView.setTranslationZ(dp(4));
            otherMainView.setZ(dp(8));
            otherMainView.bringToFront();
        }
        OneStepWindowView activeMainView = windowViews[activeMainSlot];
        activeMainView.setElevation(dp(8));
        activeMainView.setTranslationZ(dp(8));
        activeMainView.setZ(dp(16));
        activeMainView.bringToFront();
        keepMainPaneSwapControlOnTop();
        workspace.invalidate();
    }

    private int getSideWindowCount() {
        return Math.min(selectedSideWindowCount(), sideSlotOrder.size());
    }

    private boolean scrollsSideWindows() {
        return experimental.scrollSideWindows() && experimental.canScrollSideWindows()
                && supportsParkedSideWindows && getSideWindowCount() > DEFAULT_SIDE_WINDOWS;
    }

    private List<Integer> visibleSideSlots() {
        int count = getSideWindowCount();
        boolean scrolls = scrollsSideWindows();
        return SideWindowViewport.visibleSlots(sideSlotOrder, scrolls ? firstVisibleSideSlot : 0,
                count, scrolls ? DEFAULT_SIDE_WINDOWS : count);
    }

    private boolean isSlotInViewport(int slot) {
        return isMainPaneSlot(slot) || (slot >= 0 && slot == visiblePinnedWindowSlot()) || visibleSideSlots().contains(slot);
    }

    private boolean setFirstVisibleSideSlot(int first) {
        int next = SideWindowViewport.clamp(first, getSideWindowCount(), DEFAULT_SIDE_WINDOWS);
        if (next == firstVisibleSideSlot) return false;
        firstVisibleSideSlot = next;
        settingsStore.saveSideWindowScroll(next);
        return true;
    }

    private boolean revealSideSlot(int position) {
        return scrollsSideWindows() && position >= 0 && position < getSideWindowCount()
                && setFirstVisibleSideSlot(SideWindowViewport.reveal(
                        SideWindowViewport.clamp(firstVisibleSideSlot, getSideWindowCount(), DEFAULT_SIDE_WINDOWS),
                        position, getSideWindowCount(), DEFAULT_SIDE_WINDOWS));
    }

    private boolean isSideRailHorizontal() {
        return verticalWindowLayout && secondMainSlot < 0;
    }

    private int selectedSideWindowCount() {
        return sanitizeSideWindowCount(sideWindowCount, experimental.sideWindowLimit());
    }

    private int getEnabledWindowCount() {
        return (secondMainSlot >= 0 ? 2 : 1) + getSideWindowCount();
    }

    private boolean isWindowSlotEnabled(int slot) {
        if (isMainPaneSlot(slot) || (slot >= 0 && slot == pinnedWindowSlot)) {
            return true;
        }
        int sideIndex = sideSlotOrder.indexOf(slot);
        return sideIndex >= 0 && sideIndex < getSideWindowCount();
    }

    private final class WorkspaceFrame extends FrameLayout {
        private final Rect hit = new Rect();
        private float downX;
        private float downY;
        private boolean horizontal;
        private boolean tracking;

        WorkspaceFrame() { super(MainActivity.this); }

        private boolean canScrollSideRail() {
            return multiWindowMode && !isWorkspaceDockActive() && scrollsSideWindows()
                    && !exitOneStepPending && !activityDestroyed
                    && !workspaceTaskHandoffPending && !isWindowAnimationRunning() && !isWindowSwitchInputGated()
                    && pendingMainAppStartSlot < 0 && !isInternalSettingsVisible();
        }

        private boolean moveViewport(int step) {
            if (step == 0 || !canScrollSideRail()) return false;
            int current = SideWindowViewport.clamp(firstVisibleSideSlot, getSideWindowCount(), DEFAULT_SIDE_WINDOWS);
            int next = SideWindowViewport.clamp(current + step, getSideWindowCount(), DEFAULT_SIDE_WINDOWS);
            if (next == current || !setFirstVisibleSideSlot(next)) return false;
            applyWindowLayout(false);
            sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_SCROLLED);
            return true;
        }

        private int scrollStep(MotionEvent event, float threshold) {
            float dx = event.getX() - downX;
            float dy = event.getY() - downY;
            return SideWindowViewport.swipeStep(horizontal ? dx : dy, horizontal ? dy : dx, threshold);
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN -> {
                    tracking = false;
                    if (!canScrollSideRail()) break;
                    downX = event.getX();
                    downY = event.getY();
                    horizontal = isSideRailHorizontal();
                    for (int slot : visibleSideSlots()) {
                        View view = windowViews[slot];
                        if (view.getVisibility() != View.VISIBLE) continue;
                        view.getHitRect(hit);
                        if (hit.contains((int) downX, (int) downY)) {
                            tracking = true;
                            break;
                        }
                    }
                }
                case MotionEvent.ACTION_MOVE -> {
                    if (tracking && canScrollSideRail()) {
                        int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                        if (scrollStep(event, slop) != 0) return true;
                        float dx = event.getX() - downX;
                        float dy = event.getY() - downY;
                        if (SideWindowViewport.swipeStep(horizontal ? dy : dx, horizontal ? dx : dy, slop) != 0) {
                            tracking = false;
                        }
                    }
                }
                case MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> tracking = false;
                default -> { }
            }
            return super.onInterceptTouchEvent(event);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (!tracking) return super.onTouchEvent(event);
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_UP -> {
                    tracking = false;
                    moveViewport(scrollStep(event, dp(24)));
                }
                case MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> tracking = false;
                default -> { }
            }
            return true;
        }

        @Override public void requestDisallowInterceptTouchEvent(boolean disallowIntercept) {
            if (!disallowIntercept || !tracking) super.requestDisallowInterceptTouchEvent(disallowIntercept);
        }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            if (!canScrollSideRail()) return;
            info.setScrollable(true);
            int count = getSideWindowCount();
            int first = SideWindowViewport.clamp(firstVisibleSideSlot, count, DEFAULT_SIDE_WINDOWS);
            if (first > 0) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
            if (first + DEFAULT_SIDE_WINDOWS < count) {
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
            }
        }

        @Override public boolean performAccessibilityAction(int action, Bundle arguments) {
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD && moveViewport(1)) return true;
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD && moveViewport(-1)) return true;
            return super.performAccessibilityAction(action, arguments);
        }
    }

    private void configureWindowPivot(View view, Rect currentRect, Rect targetRect) {
        if (targetRect.left == 0 && currentRect.left == 0) {
            view.setPivotX(0);
        } else if (targetRect.right == workspace.getWidth()
                && currentRect.right == workspace.getWidth()) {
            view.setPivotX(currentRect.width());
        } else {
            view.setPivotX(currentRect.width() / 2f);
        }

        if (targetRect.top == 0 && currentRect.top == 0) {
            view.setPivotY(0);
        } else if (targetRect.bottom == workspace.getHeight()
                && currentRect.bottom == workspace.getHeight()) {
            view.setPivotY(currentRect.height());
        } else {
            view.setPivotY(currentRect.height() / 2f);
        }
    }

    private float calculateTranslationX(View view, Rect currentRect, Rect targetRect,
                                        float targetScaleX) {
        return targetRect.left - currentRect.left
                - view.getPivotX() * (1f - targetScaleX);
    }

    private float calculateTranslationY(View view, Rect currentRect, Rect targetRect,
                                        float targetScaleY) {
        return targetRect.top - currentRect.top
                - view.getPivotY() * (1f - targetScaleY);
    }

    private Rect getWindowFrame(View view) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) view.getLayoutParams();
        return new Rect(lp.leftMargin, lp.topMargin,
                lp.leftMargin + Math.max(1, lp.width),
                lp.topMargin + Math.max(1, lp.height));
    }

    private void setWindowFrame(View view, Rect rect) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) view.getLayoutParams();
        if (lp == null) {
            lp = new FrameLayout.LayoutParams(rect.width(), rect.height());
        }
        if (lp.width == rect.width() && lp.height == rect.height()
                && lp.leftMargin == rect.left && lp.topMargin == rect.top) {
            return;
        }
        lp.width = rect.width();
        lp.height = rect.height();
        lp.leftMargin = rect.left;
        lp.topMargin = rect.top;
        view.setLayoutParams(lp);
    }

    private void resetWindowTransform(View view) {
        view.animate().cancel();
        view.setTranslationX(0);
        view.setTranslationY(0);
        view.setScaleX(1f);
        view.setScaleY(1f);
    }

    private int getTopChromeHeight() {
        return getStatusBarSpacingHeight() + getTopMediaAreaHeight()
                + getTopNavHeight() + getTopAppStripHeight();
    }

    private Rect pinnedWindowFrame() {
        if (workspace == null || pipActive) return new Rect();
        int width = workspace.getWidth();
        int areaHeight = getTopMediaAreaHeight();
        if (areaHeight == 0) areaHeight = getConfiguredTopMediaAreaHeight();
        int pageHeight = getTopMediaPlayerHeight(areaHeight);
        int stripTop = getStatusBarSpacingHeight();
        int stripHeight = isAdaptivePinnedPage() ? Math.max(1, areaHeight - dp(canResizePinnedStrip() ? 38 : 16))
                : getTopMediaPlayerTopMargin(areaHeight, pageHeight) + pageHeight;
        Rect viewport = topPanelController == null ? new Rect() : topPanelController.getPinnedViewport(workspace);
        if (!viewport.isEmpty() && (topChromeContent == null || !topChromeContent.isLayoutRequested())) {
            stripTop = viewport.top;
            stripHeight = viewport.height();
        }
        int backInset = (int) Math.ceil(WorkspaceEdgeBackGesture.horizontalStartInset(
                width, getResources().getDisplayMetrics().density));
        WindowInsets insets = workspace.getRootWindowInsets();
        int left = Math.max(dp(16), backInset);
        int right = left;
        if (insets != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Insets gestures = insets.getInsets(WindowInsets.Type.systemGestures());
            left = Math.max(left, gestures.left);
            right = Math.max(right, gestures.right);
        }
        PinnedWindowLayout.Frame frame = PinnedWindowLayout.inComponentPage(
                width, stripTop, stripHeight, getStatusBarSafeInsetHeight(), left, right);
        return new Rect(frame.left(), frame.top(), frame.right(), frame.bottom());
    }

    private int visiblePinnedWindowSlot() {
        int slot = pinnedWindowSlot;
        if (slot < 0 || slot >= windowCapacity || areTopComponentsHidden()) return -1;
        // Settings occupies the main pane, not the selected top-component page.
        return WorkspacePinnedPresentationPolicy.visibleSlot(slot, multiWindowMode, windowApps[slot] != null,
                embeddedSlotClosing[slot],
                topPanelController != null && topPanelController.isPinnedComponentVisible(), pipActive);
    }

    private boolean keepsWorkspaceSettingsFocus() {
        return WorkspacePinnedPresentationPolicy.keepsSettingsFocus(activeMainSlot,
                pendingInternalSettingsSlot, isInternalSettingsSlot(activeMainSlot));
    }

    private void setTopChromeVisible(boolean visible, boolean animate) {
        if (topChromeContainer == null) {
            return;
        }
        int chromeHeight = Math.max(1, getTopChromeHeight());
        topChromeContent.setPadding(0, getStatusBarSpacingHeight(), 0, 0);
        ViewGroup.LayoutParams layoutParams = topChromeContainer.getLayoutParams();
        if (layoutParams != null && layoutParams.height != chromeHeight) {
            layoutParams.height = chromeHeight;
            topChromeContainer.setLayoutParams(layoutParams);
        }
        topChromeContainer.animate().cancel();
        if (visible) {
            topChromeContainer.setVisibility(View.VISIBLE);
            if (!animate) {
                topChromeContainer.setTranslationY(0f);
                schedulePipDockBoundsUpdate();
                return;
            }
            topChromeContainer.setTranslationY(-chromeHeight);
            topChromeContainer.animate()
                    .translationY(0f)
                    .setDuration(WINDOW_FRAME_SWITCH_ANIMATION_MS)
                    .setInterpolator(new AccelerateDecelerateInterpolator())
                    .withEndAction(this::schedulePipDockBoundsUpdate)
                    .start();
            return;
        }
        if (!animate) {
            topChromeContainer.setTranslationY(-chromeHeight);
            topChromeContainer.setVisibility(View.GONE);
            return;
        }
        topChromeContainer.animate()
                .translationY(-chromeHeight)
                .setDuration(WINDOW_FRAME_SWITCH_ANIMATION_MS)
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .withEndAction(() -> topChromeContainer.setVisibility(View.GONE))
                .start();
    }

    private void rebuildTopChromeContent() {
        rebuildTopChromeContent(true);
    }

    private void rebuildTopChromeContent(boolean applyLayout) {
        if (topChromeContainer == null || topChromeContent == null) {
            return;
        }
        finishTopComponentMotion(topComponentMotion);
        if (topAppStripScrollView != null) {
            topAppStripScrollView.setAdapter(null);
        }
        shortcutViews.clear();
        topChromeContent.removeAllViews();
        topChromeContent.setPadding(0, getStatusBarSpacingHeight(), 0, 0);
        appendTopChromeRows();

        ViewGroup.LayoutParams rawLp = topChromeContainer.getLayoutParams();
        if (rawLp != null && rawLp.height != getTopChromeHeight()) {
            rawLp.height = getTopChromeHeight();
            topChromeContainer.setLayoutParams(rawLp);
        }
        topChromeContainer.setTranslationY(multiWindowMode ? 0f : -getTopChromeHeight());
        updateShortcutAppStatuses();
        requestRunningTaskStatusRefresh();
        if (applyLayout) {
            applyWindowLayout(false);
            scheduleEmbeddedSlotRefresh();
        }
    }

    private void appendTopChromeRows() {
        topChromeContent.addView(createTopMediaArea(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, getTopMediaAreaHeight()));
        View navigation = createTopNavigationBar();
        View apps = createTopAppStrip();
        workspaceTopAppStripRow = apps;
        boolean appsFirst = experimental.appsFirst();
        topChromeContent.addView(navigation, 1, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, getTopNavHeight()));
        topChromeContent.addView(apps, appsFirst ? 1 : 2, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, getTopAppStripHeight()));
        apps.setVisibility(hideAppListInDock() ? View.GONE : View.VISIBLE);
        topChromeContent.getChildAt(0).setVisibility(areTopComponentsHidden() ? View.GONE : View.VISIBLE);
    }

    private void addCornerTriggers(FrameLayout root) {
        int gestureShieldHeight = getTopGestureShieldHeight();
        statusGestureShield = new View(this);
        statusGestureShield.setBackgroundColor(Color.TRANSPARENT);
        statusGestureShield.setVisibility(View.GONE);
        root.addView(statusGestureShield, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, gestureShieldHeight,
                Gravity.TOP));

        cornerTriggerPreviewLayer = new FrameLayout(this);
        cornerTriggerPreviewLayer.setClipChildren(false);
        cornerTriggerPreviewLayer.setClipToPadding(false);
        cornerTriggerPreviewLayer.setClickable(false);
        cornerTriggerPreviewLayer.setFocusable(false);
        cornerTriggerPreviewLayer.setImportantForAccessibility(
                View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        cornerTriggerPreviewLayer.setVisibility(View.GONE);
        leftCornerTriggerPreview = createCornerTriggerPreviewMask();
        rightCornerTriggerPreview = createCornerTriggerPreviewMask();
        cornerTriggerPreviewLayer.addView(leftCornerTriggerPreview);
        cornerTriggerPreviewLayer.addView(rightCornerTriggerPreview);
        root.addView(cornerTriggerPreviewLayer, matchFrame());

        leftCornerTrigger = createCornerTrigger();
        rightCornerTrigger = createCornerTrigger();
        FrameLayout.LayoutParams leftLp = new FrameLayout.LayoutParams(getCornerTriggerSizePx(),
                getCornerTriggerSizePx(),
                Gravity.START | Gravity.TOP);
        FrameLayout.LayoutParams rightLp = new FrameLayout.LayoutParams(getCornerTriggerSizePx(),
                getCornerTriggerSizePx(),
                Gravity.END | Gravity.TOP);
        root.addView(leftCornerTrigger, leftLp);
        root.addView(rightCornerTrigger, rightLp);
        updateCornerTriggerBounds();
        updateCornerTriggers();
    }

    private int getTopGestureShieldHeight() {
        return Math.max(dp(28), getStatusBarHeight() + dp(8));
    }

    private View createCornerTrigger() {
        View trigger = new View(this);
        trigger.setBackgroundColor(Color.TRANSPARENT);
        trigger.setClickable(false);
        trigger.setFocusable(false);
        trigger.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return trigger;
    }

    private View createCornerTriggerPreviewMask() {
        View preview = new View(this);
        preview.setBackground(makePanelBackground(0x553f8cff, 0xff2f80ff, dp(14)));
        preview.setClipToOutline(true);
        preview.setClickable(false);
        preview.setFocusable(false);
        preview.setLongClickable(false);
        preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return preview;
    }

    private void updateCornerTriggerBounds() {
        int size = getCornerTriggerSizePx();
        updateCornerTriggerBounds(leftCornerTrigger, size, Gravity.START | Gravity.TOP);
        updateCornerTriggerBounds(rightCornerTrigger, size, Gravity.END | Gravity.TOP);
        updateCornerTriggerBounds(leftCornerTriggerPreview, size, Gravity.START | Gravity.TOP);
        updateCornerTriggerBounds(rightCornerTriggerPreview, size, Gravity.END | Gravity.TOP);
    }

    private void updateCornerTriggerBounds(View view, int size, int gravity) {
        if (view == null) {
            return;
        }
        ViewGroup.LayoutParams rawParams = view.getLayoutParams();
        FrameLayout.LayoutParams params = rawParams instanceof FrameLayout.LayoutParams
                ? (FrameLayout.LayoutParams) rawParams
                : new FrameLayout.LayoutParams(size, size, gravity);
        params.width = size;
        params.height = size;
        params.gravity = gravity;
        params.topMargin = multiWindowMode ? 0 : getStatusBarHeight();
        view.setLayoutParams(params);
    }

    private void showCornerTriggerPreview() {
        if (cornerTriggerPreviewLayer == null) {
            return;
        }
        updateCornerTriggerBounds();
        mainHandler.removeCallbacks(cornerTriggerPreviewHideRunnable);
        cornerTriggerPreviewLayer.setAlpha(1f);
        cornerTriggerPreviewLayer.setVisibility(View.VISIBLE);
        mainHandler.postDelayed(cornerTriggerPreviewHideRunnable,
                CORNER_TRIGGER_PREVIEW_HIDE_DELAY_MS);
    }

    private void hideCornerTriggerPreview() {
        if (cornerTriggerPreviewLayer == null) {
            return;
        }
        cornerTriggerPreviewLayer.setAlpha(1f);
        cornerTriggerPreviewLayer.setVisibility(View.GONE);
    }

    private void updateCornerTriggers() {
        int visibility = multiWindowMode || !WorkspaceActivation.isEnabled(this) ? View.GONE : View.VISIBLE;
        updateCornerTriggerBounds();
        if (statusGestureShield != null) {
            statusGestureShield.setVisibility(View.GONE);
        }
        if (leftCornerTrigger != null) {
            leftCornerTrigger.setVisibility(visibility);
            if (visibility == View.VISIBLE) {
                leftCornerTrigger.bringToFront();
            }
        }
        if (rightCornerTrigger != null) {
            rightCornerTrigger.setVisibility(visibility);
            if (visibility == View.VISIBLE) {
                rightCornerTrigger.bringToFront();
            }
        }
        if (rootContainer != null) {
            rootContainer.invalidate();
        }
    }

    private void enterOneStepMode(boolean sideFromLeft) {
        enterOneStepMode(sideFromLeft, null);
    }

    private void enterOneStepMode(boolean sideFromLeft, WorkspaceLaunch.ForegroundTask foreground) {
        if (workspaceTaskHandoffPending || !WorkspaceActivation.isEnabled(this)) return;
        cancelGestureHistoryRestore();
        sideSlotResumeController.cancel();
        suppressEmbeddedStarts = false;
        mainOnLeft = !sideFromLeft;
        directlyFocusedSlot = -1;
        updateTopNavigationControls();
        multiWindowMode = false;
        applyWindowLayout(false);
        int slot = activeMainSlot;
        if (foreground != null && embeddedHosts[slot] instanceof WorkspaceTaskHost host) {
            // The actual foreground task, including Home, owns the main pane before
            // history is restored. A full history is not a reason to skip adoption.
            adoptWorkspaceForeground(slot, host, foreground);
        } else if (foreground == null) {
            // The launcher icon carries no foreground capture.
            finishOneStepEntry(false, true);
        } else {
            cancelGestureEntry();
        }
    }

    private void cancelGestureEntry() {
        Log.i(TAG, "Returning to the previous task after an unsuccessful gesture handoff");
        setWorkspaceNavigationActive(false);
        moveTaskToBack(true);
        setWorkspaceHandoffCover(false);
    }

    private void setWorkspaceHandoffCover(boolean awaitingTask) {
        if (rootContainer != null) rootContainer.setAlpha(awaitingTask ? 0f : 1f);
    }

    private void adoptWorkspaceForeground(int slot, WorkspaceTaskHost host,
                                          WorkspaceLaunch.ForegroundTask foreground) {
        LauncherApp previous = windowApps[slot];
        ComponentName component = foreground.topActivity();
        LauncherApp source = describeWorkspaceTask(component, foreground.user(), foreground.home());
        workspaceTaskHandoffPending = true;
        setWorkspaceNavigationActive(true);
        windowApps[slot] = source;
        windowViews[slot].bind(source, slot);
        windowViews[slot].setLiveAppVisible(true);
        host.adopt(source, foreground, success -> {
            workspaceTaskHandoffPending = false;
            boolean exitAfterEntry = exitAfterWorkspaceHandoff;
            exitAfterWorkspaceHandoff = false;
            if (activityDestroyed) return;
            if (!success) {
                windowApps[slot] = previous;
                renderWindows();
                windowViews[slot].setLiveAppVisible(false);
                cancelGestureEntry();
                return;
            }
            finishOneStepEntry(true, foreground.home());
            if (exitAfterEntry) exitOneStepMode();
        });
    }

    private LauncherApp describeWorkspaceTask(ComponentName component, UserHandle user, boolean home) {
        if (!home) {
            LauncherApp sameApp = null;
            for (LauncherApp app : launcherApps) {
                if (!app.userHandle.equals(user) || !app.packageName.equals(component.getPackageName())) continue;
                if (app.componentName.equals(component)) return app;
                if (sameApp == null) sameApp = app;
            }
            if (sameApp != null) return new LauncherApp(sameApp.label, component, sameApp.icon, user);
        }
        PackageManager packages = getPackageManager();
        String label = component.getShortClassName();
        Drawable icon = packages.getDefaultActivityIcon();
        try {
            ActivityInfo info = packages.getActivityInfo(component, 0);
            label = info.loadLabel(packages).toString();
            icon = info.loadIcon(packages);
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        return home ? LauncherApp.createHomeEntry(label, component, icon, true)
                : new LauncherApp(label, component, icon, user);
    }

    private int workspaceDesktopSlot() {
        for (int slot = 0; slot < windowCapacity; slot++) {
            if (isDisplayedMainDesktopSlot(slot)) return slot;
        }
        return -1;
    }

    private int ensureWorkspaceDesktop() {
        int existing = workspaceDesktopSlot();
        if (existing >= 0 || workspaceTaskClient == null) return existing;
        int slot = activeMainSlot;
        if (hasWindowContent(slot) || embeddedSlotClosing[slot]) {
            slot = findEmptySideSlot();
            if (slot >= 0 && !isSlotInViewport(slot)) slot = -1;
            if (slot < 0) slot = findEmptyInactiveMainSlot();
        }
        if (slot < 0) return -1;
        LauncherApp desktop = workspaceDesktopApp();
        if (desktop == null) return -1;
        startAppInSlot(slot, desktop, false, false);
        return slot;
    }

    private LauncherApp workspaceDesktopApp() {
        String key = resolveDefaultHomeComponentKey();
        ComponentName component = key == null ? null : ComponentName.unflattenFromString(key);
        if (component == null || getPackageName().equals(component.getPackageName())) return null;
        return describeWorkspaceTask(component, android.os.Process.myUserHandle(), true);
    }

    private void showWorkspaceHome(WorkspaceTaskHost target) {
        if (activityDestroyed || !multiWindowMode || exitOneStepPending || workspaceTaskHandoffPending
                || workspaceBackgroundReturnPending) return;
        handleOverlayBack();
        if (windowAnimationController != null) windowAnimationController.finishNow();
        int focused = target == null ? workspaceInteractiveSlot() : target.layoutSlot();
        if (focused < 0 || focused >= windowCapacity || (target != null && embeddedHosts[focused] != target)) return;
        int desktop = workspaceDesktopSlot();
        if (desktop == focused || embeddedSlotClosing[focused]) return;
        if (desktop >= 0) {
            Log.i(TAG, "Workspace Home promoting desktop slot " + desktop + " from main slot " + focused);
            switchMainSlot(desktop, true);
            return;
        }
        LauncherApp home = workspaceDesktopApp();
        if (home == null) return;
        int free = findEmptySideSlot();
        if (free < 0) free = findEmptyInactiveMainSlot();
        if (free >= 0) {
            Log.i(TAG, "Workspace Home attaching desktop in free slot " + free + " from main slot " + focused);
            stageAppForMainPromotion(free, home);
        } else if (target != null) {
            target.replaceWithHome();
        } else if (!(embeddedHosts[focused] instanceof WorkspaceTaskHost host) || !host.hasTask()) {
            replaceAppInSlot(focused, home);
        }
    }

    private void onWorkspaceNavigationTaskPlaced(WorkspaceTaskClient.NavigationPlacement placement) {
        if (activityDestroyed || !multiWindowMode || exitOneStepPending) return;
        handleOverlayBack();
        if (windowAnimationController != null) windowAnimationController.finishNow();
        WorkspaceTaskHost source = placement.source();
        WorkspaceTaskHost target = placement.target();
        int previousPin = pinnedWindowSlot;
        boolean replacedDesktop = false;
        if (source != null && embeddedHosts[source.layoutSlot()] == source) {
            int slot = source.layoutSlot();
            if (slot == pinnedWindowSlot) clearPinnedWindow();
            clearPendingMainAppStart(slot);
            embeddedSyncGenerations[slot]++;
            windowApps[slot] = null;
            clearHostedAppRevealState(slot);
            windowViews[slot].setLiveAppVisible(false);
        }
        if (target != null && embeddedHosts[target.layoutSlot()] == target) {
            int slot = target.layoutSlot();
            if (slot == pinnedWindowSlot && placement.home()) clearPinnedWindow();
            replacedDesktop = !placement.home() && isDisplayedMainDesktopSlot(slot);
            WorkspaceTaskHistoryEntry task = placement.task();
            LauncherApp app = describeWorkspaceTask(task.component, task.user, placement.home());
            clearPendingMainAppStart(slot);
            embeddedSyncGenerations[slot]++;
            target.bindNavigationTask(app, task.taskId);
            windowApps[slot] = app;
            clearHostedAppRevealState(slot);
            windowViews[slot].setLiveAppVisible(true);
        }
        renderWindows();
        if (replacedDesktop && !workspaceBackgroundReturnPending) {
            ensureWorkspaceDesktop();
        }
        if (previousPin != pinnedWindowSlot) applyWindowLayout(false);
        scheduleWorkspaceTaskPlacement();
    }

    private void finishOneStepEntry(boolean linearHandoff, boolean fromDesktop) {
        setWorkspaceNavigationActive(true);
        multiWindowMode = true;
        LauncherApp reservedDesktop = null;
        if (fromDesktop) {
            int desktop = ensureWorkspaceDesktop();
            if (desktop >= 0 && !embeddedSlotClosing[desktop]) {
                promoteWorkspaceMainSlot(desktop);
                reservedDesktop = windowApps[activeMainSlot];
            }
        }
        if (linearHandoff && android.animation.ValueAnimator.areAnimatorsEnabled() && hasLaidOutWindowFrames()) {
            // Restore side tasks only after the captured foreground has finished moving.
            // Launching Home, binding history and sorting the strip before the first frame
            // competes with the surface animation, especially at 120 Hz.
            scheduleGestureHistoryRestore(reservedDesktop);
            applyStatusBarForCurrentMode();
            setTopChromeVisible(true, false);
            topChromeContainer.setTranslationY(-getTopChromeHeight());
            updateCornerTriggers();
            applyWindowLayout(true, () -> {
                if (topChromeContainer != null && multiWindowMode && !exitOneStepPending) {
                    topChromeContainer.setTranslationY(0f);
                    schedulePipDockBoundsUpdate();
                }
                Runnable restore = pendingGestureHistoryRestore;
                if (restore == null) return;
                mainHandler.removeCallbacks(restore);
                mainHandler.postDelayed(restore, 96L);
            }, true, true);
        } else {
            restoreEntrySideWindows(reservedDesktop);
            boolean refreshMainSizeForOneStep = needsMainSizeRefreshForCurrentLayout("OneStep mode");
            applyStatusBarForCurrentMode();
            setTopChromeVisible(true, android.animation.ValueAnimator.areAnimatorsEnabled());
            updateCornerTriggers();
            if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
                applyWindowLayoutWithMainSizeRefresh(refreshMainSizeForOneStep);
            } else {
                applyWindowLayout(false);
                if (refreshMainSizeForOneStep) refreshMainSizeAfterLayout();
            }
        }
        if (fromDesktop) {
            WorkspaceDiagnostics.info("workspace_entry_focus", "source=desktop slot=" + activeMainSlot
                    + " homeReserved=" + isDisplayedMainDesktopSlot(activeMainSlot)
                    + " foregroundAdopted=" + linearHandoff);
        }
        setWorkspaceHandoffCover(false);
    }

    private void scheduleGestureHistoryRestore(LauncherApp reservedDesktop) {
        cancelGestureHistoryRestore();
        pendingGestureHistoryRestore = () -> {
            if (activityDestroyed || !multiWindowMode || exitOneStepPending || workspaceBackgroundReturnPending) {
                pendingGestureHistoryRestore = null;
                return;
            }
            if (isCrossAppRouteUiBusy() || workspaceTaskHandoffPending) {
                mainHandler.postDelayed(pendingGestureHistoryRestore, 64L);
                return;
            }
            pendingGestureHistoryRestore = null;
            // A resize/configuration event can cancel the normal animation completion.
            if (topChromeContainer != null) topChromeContainer.setTranslationY(0f);
            restoreEntrySideWindows(reservedDesktop);
            applyWindowLayout(false);
            WorkspaceDiagnostics.info("workspace_entry", "stage=side_history_ready");
        };
        mainHandler.postDelayed(pendingGestureHistoryRestore, 550L);
    }

    private void cancelGestureHistoryRestore() {
        if (pendingGestureHistoryRestore == null) return;
        mainHandler.removeCallbacks(pendingGestureHistoryRestore);
        pendingGestureHistoryRestore = null;
    }

    private void restoreEntrySideWindows(LauncherApp reservedDesktop) {
        restoreReturnedWorkspaceTasks(reservedDesktop);
        ensureWorkspaceEntryMainWindow();
        List<Integer> pendingSlots = new ArrayList<>();
        for (int slot : sideSlotOrder) {
            if (isSlotInViewport(slot) && !isMainPaneSlot(slot) && slot != pinnedWindowSlot) {
                if (embeddedHosts[slot] instanceof WorkspaceTaskHost host && host.isRestoringHistory()) continue;
                pendingSlots.add(slot);
            }
        }
        sideSlotResumeController.begin(pendingSlots);
    }

    private void ensureWorkspaceEntryMainWindow() {
        int desktop = ensureWorkspaceDesktop();
        if (desktop >= 0 && !hasWindowContent(activeMainSlot) && !embeddedSlotClosing[desktop]) {
            promoteWorkspaceMainSlot(desktop);
        }
    }
    private void leaveDisabledWorkspace() {
        if (activityDestroyed) return;
        pendingWorkspaceSide = WorkspaceLaunch.NO_SIDE;
        pendingWorkspaceForeground = null;
        if (multiWindowMode) {
            exitOneStepMode();
        } else if (!exitOneStepPending) {
            hideInternalSettingsPage();
            moveTaskToBack(true);
        }
    }

    private void exitOneStepMode() {
        if (!multiWindowMode || exitOneStepPending) {
            return;
        }
        closeWindowMoveMode();
        int settingsSlot = findInternalSettingsSlot();
        boolean settingsFocused = settingsSlot == activeMainSlot;
        if (settingsFocused || experimental.enabled()) {
            int preferred = settingsFocused ? settingsReturnSlot : workspaceInteractiveSlot();
            int live = findVisibleWorkspaceTaskSlot(preferred);
            if (live >= 0 && live != pinnedWindowSlot) promoteWorkspaceMainSlot(live);
        }
        directlyFocusedSlot = -1;
        exitOneStepPending = true;
        if (settingsSlot >= 0) {
            OneStepWindowView settingsWindow = windowViews[settingsSlot];
            resetWindowTransform(settingsWindow);
            settingsWindow.setAlpha(1f);
            WorkspaceDiagnostics.info("workspace_exit", "settingsOpen=true targetSlot=" + activeMainSlot);
        }
        hideInternalSettingsPage();
        hideLegacyPanel();
        sideSlotResumeController.pause();
        requestPipUndock();
        applyStatusBarForCurrentMode();
        if (workspaceTaskClient != null) {
            workspaceTaskClient.setFullscreenExitTarget(embeddedHosts[activeMainSlot]);
        }
        suspendEmbeddedStartsForFullscreen();
        updateEmbeddedRenderingForMode();
        mainHandler.postDelayed(this::completeExitOneStepMode,
                EXIT_FULLSCREEN_LAYOUT_DELAY_MS);
    }

    private void completeExitOneStepMode() {
        if (activityDestroyed || !multiWindowMode) {
            exitOneStepPending = false;
            return;
        }
        completeWorkspaceTaskExit();
    }

    private void completeWorkspaceTaskExit() {
        EmbeddedAppHost focusedHost = embeddedHosts[activeMainSlot];
        cancelPendingEmbeddedStarts();
        multiWindowMode = false;
        sideSlotResumeController.cancel();
        applyStatusBarForCurrentMode();
        setTopChromeVisible(false, true);
        updateCornerTriggers();
        workspaceExitLayoutCompletion = () -> {
            if (activityDestroyed) return;
            if (workspaceTaskClient == null) finishWorkspaceExit(true);
            else returnWorkspaceTasks(focusedHost, this::finishWorkspaceExit);
        };
        applyWindowLayout(activityResumed);
    }

    private void finishWorkspaceExit(boolean success) {
        exitOneStepPending = false;
        if (activityDestroyed) return;
        if (!success) {
            if (workspaceTaskClient != null) workspaceTaskClient.setFullscreenExitTarget(null);
            multiWindowMode = true;
            applyStatusBarForCurrentMode();
            setTopChromeVisible(true, true);
            updateCornerTriggers();
            applyWindowLayout(true);
            scheduleWorkspaceEntry();
            Toast.makeText(this, "窗口暂未归还，请重试", Toast.LENGTH_SHORT).show();
            return;
        }
        resetReturnedWorkspace();
        if (pendingWorkspaceSide == WorkspaceLaunch.NO_SIDE) {
            moveTaskToBack(true);
        } else if (pendingWorkspaceForeground == null) {
            // Returning the focused task can put the host behind it before an explicit reopen.
            startActivity(WorkspaceLaunch.createIntent(pendingWorkspaceSide));
        }
    }

    private List<Integer> workspaceHistoryOrder() {
        List<Integer> order = new ArrayList<>(sideSlotOrder.size() + 2);
        order.add(activeMainSlot);
        order.add(getOtherMainSlot(activeMainSlot));
        order.addAll(sideSlotOrder);
        return order;
    }

    private void returnWorkspaceTasks(EmbeddedAppHost focusedHost, Consumer<Boolean> result) {
        workspaceTaskClient.returnTasks(focusedHost, workspaceHistoryOrder(), pinnedWindowSlot, result);
    }

    private void restoreReturnedWorkspaceTasks() {
        restoreReturnedWorkspaceTasks(null);
    }

    private boolean isReservedDesktopHistory(LauncherApp desktop, WorkspaceTaskHistoryEntry task) {
        return desktop != null && desktop.isHomeEntry()
                && desktop.componentName.equals(task.component) && desktop.userHandle.equals(task.user);
    }

    private void restoreReturnedWorkspaceTasks(LauncherApp reservedDesktop) {
        if (workspaceTaskClient == null) return;
        List<WorkspaceTaskHistoryEntry> history = workspaceTaskClient.takeHistory();
        if (history.isEmpty()) return;
        int capturedTaskId = embeddedHosts[activeMainSlot] instanceof WorkspaceTaskHost mainHost
                ? mainHost.taskId() : WorkspaceWindowProtocol.NO_TASK;
        int restoredPinnedTask = WorkspaceWindowProtocol.NO_TASK;
        if (pinnedWindowSlot < 0 && workspaceTaskClient.supportsPinnedWindow()) {
            for (WorkspaceTaskHistoryEntry task : history) {
                if (task.position != WorkspaceWindowProtocol.PINNED_HISTORY_POSITION
                        || task.taskId == capturedTaskId || isReservedDesktopHistory(reservedDesktop, task)) continue;
                int spare = findPinnedHistorySlot();
                if (spare >= 0 && reattachWorkspaceTask(spare, task)) {
                    pinnedWindowSlot = spare;
                    restoredPinnedTask = task.taskId;
                    normalizeSideSlotOrder();
                    updatePinnedComponent(true);
                }
                break;
            }
        }
        List<Integer> order = workspaceHistoryOrder();
        List<WorkspaceTaskHistoryEntry> displaced = new ArrayList<>();
        for (WorkspaceTaskHistoryEntry task : history) {
            if (task.taskId == capturedTaskId || task.taskId == restoredPinnedTask
                    || isReservedDesktopHistory(reservedDesktop, task)) continue;
            int slot = task.position >= 0 && task.position < order.size() ? order.get(task.position) : -1;
            if (slot >= 0 && isWindowSlotEnabled(slot) && !hasWindowContent(slot)) {
                reattachWorkspaceTask(slot, task);
            } else {
                displaced.add(task);
            }
        }
        for (int index = 0; index < displaced.size(); index++) {
            WorkspaceTaskHistoryEntry task = displaced.get(index);
            int slot = findEmptySideSlot();
            if (slot < 0) slot = findEmptyInactiveMainSlot();
            if (slot < 0 && !hasWindowContent(activeMainSlot)) slot = activeMainSlot;
            if (slot < 0) {
                if (reservedDesktop != null) {
                    WorkspaceDiagnostics.info("workspace_entry_focus",
                            "stage=capacity overflow=" + (displaced.size() - index) + " keptInSystem=true");
                }
                break;
            }
            reattachWorkspaceTask(slot, task);
        }
        renderWindows();
    }

    private int findPinnedHistorySlot() {
        for (int index = sideSlotOrder.size() - 1; index >= 0; index--) {
            int slot = sideSlotOrder.get(index);
            if (!hasWindowContent(slot) && !embeddedSlotClosing[slot]) return slot;
        }
        return -1;
    }

    private boolean reattachWorkspaceTask(int slot, WorkspaceTaskHistoryEntry task) {
        if (!(embeddedHosts[slot] instanceof WorkspaceTaskHost host)) return false;
        LauncherApp app = describeWorkspaceTask(task.component, task.user, false);
        if (!host.reattach(app, task.taskId)) return false;
        windowApps[slot] = app;
        windowViews[slot].setLiveAppVisible(true);
        Log.i(TAG, "Restoring workspace task #" + task.taskId + " from position "
                + task.position + " to layout slot " + slot);
        return true;
    }

    private void resetReturnedWorkspace() {
        cancelGestureHistoryRestore();
        hideLegacyPanel();
        pendingBusyAddOrFocusApp = null;
        mainHandler.removeCallbacks(retryPendingBusyAddOrFocusRunnable);
        clearPendingMainAppStart(pendingMainAppStartSlot);
        setWorkspaceNavigationActive(false);
        multiWindowMode = false;
        clearPinnedWindow();
        hideInternalSettingsPage();
        sideSlotResumeController.cancel();
        for (int slot = 0; slot < windowCapacity; slot++) {
            if (embeddedHosts[slot] instanceof WorkspaceTaskHost host) {
                host.cancelPendingReattachment();
                if (windowApps[slot] == null) continue;
                windowApps[slot] = null;
                windowViews[slot].setLiveAppVisible(false);
            }
        }
        applyStatusBarForCurrentMode();
        setTopChromeVisible(false, false);
        updateCornerTriggers();
        renderWindows();
        applyWindowLayout(false);
        scheduleWorkspaceEntry();
    }

    private void updateEmbeddedRenderingForMode() {
        for (int slot = 0; slot < windowCapacity; slot++) {
            EmbeddedAppHost host = embeddedHosts[slot];
            if (host != null) {
                host.setRenderingEnabled(shouldRenderWindowSlot(slot));
            }
        }
    }

    private boolean needsMainSizeRefreshForCurrentLayout(String targetMode) {
        if (workspace == null || workspace.getWidth() <= 0 || workspace.getHeight() <= 0
                || activeMainSlot < 0 || activeMainSlot >= windowViews.length) {
            return false;
        }
        Rect[] targetRects = calculateWindowRects();
        Rect mainRect = targetRects[activeMainSlot];
        return mainRect != null && needsMainSizeRefresh(
                mainRect.width(), mainRect.height(), targetMode);
    }

    private boolean needsMainSizeRefresh(int targetWidth, int targetHeight, String targetMode) {
        if (targetWidth <= 0 || targetHeight <= 0
                || activeMainSlot < 0 || activeMainSlot >= embeddedHosts.length) {
            return false;
        }
        EmbeddedAppHost host = embeddedHosts[activeMainSlot];
        if (!(host instanceof RootVirtualDisplayHost)) {
            return false;
        }
        boolean needsRefresh = ((RootVirtualDisplayHost) host).needsSizeRefreshForTargetAspect(
                targetWidth, targetHeight);
        if (needsRefresh) {
            Log.i(TAG, "Refresh main virtual display for " + targetMode + " aspect: slot="
                    + activeMainSlot + ", target=" + targetWidth + "x" + targetHeight);
        }
        return needsRefresh;
    }

    private void applyWindowLayoutWithMainSizeRefresh(boolean refreshMainSize) {
        if (!refreshMainSize) {
            applyWindowLayout(true);
            return;
        }
        applyWindowLayout(true, () -> {
            refreshAllEmbeddedSlotLayouts();
            refreshMainSizeAfterLayout();
        });
    }

    private void refreshMainSizeAfterLayout() {
        if (activeMainSlot < 0 || activeMainSlot >= embeddedHosts.length
                || embeddedSlotClosing[activeMainSlot]) {
            return;
        }
        EmbeddedAppHost host = embeddedHosts[activeMainSlot];
        if (host != null) {
            host.refreshContainerSize(true);
        }
    }

    private View createTopMediaArea() {
        return topPanelController.createView();
    }

    private float getPipAspectRatio() {
        return topPanelController.getPipAspectRatio();
    }

    private boolean shouldShowTopComponentArea() {
        return topPanelController.shouldShowTopComponentArea();
    }

    private View createTopNavigationBar() {
        FrameLayout navRoot = new FrameLayout(this);
        navRoot.setBackgroundColor(Color.TRANSPARENT);

        topNavLeftControls = new LinearLayout(this);
        topNavLeftControls.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        topNavLeftControls.setPadding(dp(16), 0, 0, 0);
        FrameLayout.LayoutParams leftLp = new FrameLayout.LayoutParams(
                dp(122), ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.START | Gravity.CENTER_VERTICAL);
        navRoot.addView(topNavLeftControls, leftLp);

        topNavPageLeftControl = createTopNavImageControl(
                R.drawable.top_nav_page_left, "应用列表向左");
        topNavPageLeftControl.setOnClickListener(v -> scrollTopAppStripPage(1));
        topNavPageRightControl = createTopNavImageControl(
                R.drawable.top_nav_page_right, "应用列表向右");
        topNavPageRightControl.setOnClickListener(v -> scrollTopAppStripPage(-1));
        topNavDockControl = createTopNavImageControl(
                R.drawable.top_nav_dock, getString(R.string.workspace_dock_enter));
        topNavDockControl.setImageTintList(ColorStateList.valueOf(Color.WHITE));
        topNavDockControl.setOnClickListener(v -> toggleWorkspaceDock());
        topNavDockControl.setOnLongClickListener(v -> {
            reloadMainApp();
            return true;
        });
        topNavComponentsControl = createTopNavImageControl(
                R.drawable.top_nav_components, getString(R.string.top_components_quick_hide));
        topNavComponentsControl.setOnClickListener(v -> toggleTopComponentsQuickly());
        topNavSettingsControl = createTopNavImageControl(
                R.drawable.top_nav_settings, "设置");
        topNavSettingsControl.setOnClickListener(v -> showInternalSettingsPage());
        topNavExpandLeftControl = createTopNavImageControl(
                R.drawable.top_nav_expand_left, "展开");
        topNavExpandLeftControl.setOnClickListener(v -> exitOneStepMode());
        topNavExpandRightControl = createTopNavImageControl(
                R.drawable.top_nav_expand_right, "展开");
        topNavExpandRightControl.setOnClickListener(v -> exitOneStepMode());

        TextView title = new TextView(this);
        title.setText(R.string.app_name);
        title.setGravity(Gravity.CENTER);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setTextColor(0x86ffffff);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setShadowLayer(dp(1), 0, dp(1), 0x26000000);
        title.setTooltipText("长按移动窗口");
        title.setOnLongClickListener(v -> {
            showWindowMoveMode();
            return true;
        });
        setDpTextSize(title, 20);
        FrameLayout.LayoutParams titleLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        navRoot.addView(title, titleLp);

        topNavRightControls = new LinearLayout(this);
        topNavRightControls.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        topNavRightControls.setPadding(0, 0, dp(16), 0);
        FrameLayout.LayoutParams rightLp = new FrameLayout.LayoutParams(
                dp(122), ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.END | Gravity.CENTER_VERTICAL);
        navRoot.addView(topNavRightControls, rightLp);
        updateTopNavigationControls();

        View topLine = new View(this);
        topLine.setBackgroundColor(0x18715f53);
        FrameLayout.LayoutParams topLineLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1), Gravity.TOP);
        navRoot.addView(topLine, topLineLp);

        View bottomLine = new View(this);
        bottomLine.setBackgroundColor(0x18715f53);
        FrameLayout.LayoutParams bottomLineLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1), Gravity.BOTTOM);
        navRoot.addView(bottomLine, bottomLineLp);
        return navRoot;
    }

    private ImageView createTopNavImageControl(int drawableResId, String description) {
        ImageView control = new ImageView(this);
        LayerDrawable icon = new LayerDrawable(new Drawable[]{getDrawable(drawableResId)});
        icon.setLayerSize(0, dp(TOP_NAV_ICON_SIZE_DP), dp(TOP_NAV_ICON_SIZE_DP));
        icon.setLayerGravity(0, Gravity.CENTER);
        control.setImageDrawable(icon);
        control.setScaleType(ImageView.ScaleType.CENTER);
        control.setPadding(0, 0, 0, 0);
        control.setImageAlpha(217);
        control.setContentDescription(description);
        control.setClickable(true);
        control.setFocusable(true);
        return control;
    }

    private void updateTopNavigationControls() {
        if (topNavLeftControls == null || topNavRightControls == null
                || topNavPageLeftControl == null || topNavPageRightControl == null
                || topNavDockControl == null || topNavComponentsControl == null
                || topNavSettingsControl == null || topNavExpandLeftControl == null
                || topNavExpandRightControl == null) {
            return;
        }
        topNavLeftControls.removeAllViews();
        topNavRightControls.removeAllViews();
        updateWorkspaceDockControl();
        updateTopComponentsControl();
        if (verticalWindowLayout || mainOnLeft) {
            addTopNavControl(topNavLeftControls, topNavPageLeftControl);
            addTopNavControl(topNavLeftControls, topNavPageRightControl);
            addTopNavControl(topNavLeftControls, topNavDockControl);
            addTopNavControl(topNavRightControls, topNavComponentsControl);
            addTopNavControl(topNavRightControls, topNavSettingsControl);
            addTopNavControl(topNavRightControls, topNavExpandRightControl);
            return;
        }
        addTopNavControl(topNavLeftControls, topNavExpandLeftControl);
        addTopNavControl(topNavLeftControls, topNavSettingsControl);
        addTopNavControl(topNavLeftControls, topNavComponentsControl);
        addTopNavControl(topNavRightControls, topNavDockControl);
        addTopNavControl(topNavRightControls, topNavPageLeftControl);
        addTopNavControl(topNavRightControls, topNavPageRightControl);
    }

    private void addTopNavControl(LinearLayout container, View control) {
        LinearLayout.LayoutParams layoutParams = new LinearLayout.LayoutParams(
                dp(TOP_NAV_BUTTON_SIZE_DP), dp(TOP_NAV_BUTTON_SIZE_DP));
        if (container.getChildCount() > 0) {
            layoutParams.leftMargin = dp(TOP_NAV_BUTTON_SPACING_DP);
        }
        container.addView(control, layoutParams);
    }

    private boolean canChangePinnedWindow() {
        return multiWindowMode && !activityDestroyed && !exitOneStepPending && !isWindowSwitchInputGated()
                && !workspaceTaskHandoffPending && !workspaceBackgroundReturnPending
                && !isCrossAppRouteUiBusy() && !isInternalSettingsSlot(activeMainSlot)
                && workspaceTaskClient != null && workspaceTaskClient.supportsPinnedWindow();
    }

    private void showWindowMoveMode() {
        if (windowMoveOverlay != null || activityDestroyed || !multiWindowMode) return;
        if (workspaceTaskClient == null || !workspaceTaskClient.isConnected()) {
            showMoveWindowMessage("窗口服务正在连接");
            return;
        }
        if (!workspaceTaskClient.supportsPinnedWindow()) {
            showMoveWindowMessage("当前窗口服务不支持置顶，请检查模块加载状态");
            return;
        }
        if (isInternalSettingsSlot(activeMainSlot)) {
            showMoveWindowMessage("切回应用窗口后即可移动");
            return;
        }
        if (pipActive) {
            showMoveWindowMessage("画中画正在使用顶部组件区");
            return;
        }
        Rect dock = pinnedWindowFrame();
        if (!canChangePinnedWindow() || dock.isEmpty() || workspace.getWindowToken() == null) {
            showMoveWindowMessage("请等窗口切换完成后再长按");
            return;
        }
        List<WorkspaceWindowMoveOverlay.Target> targets = new ArrayList<>();
        for (int slot = 0; slot < windowCapacity; slot++) {
            if (!shouldShowWindowSlot(slot) || !windowViews[slot].isShown()) continue;
            LauncherApp app = windowApps[slot];
            boolean source = isLiveWorkspaceSlot(slot) && app != null && !app.isHomeEntry();
            boolean main = isMainPaneSlot(slot);
            if (!main && !source) continue;
            int taskId = source ? ((WorkspaceTaskHost) embeddedHosts[slot]).taskId() : WorkspaceWindowProtocol.NO_TASK;
            targets.add(new WorkspaceWindowMoveOverlay.Target(slot, taskId, screenFrame(windowViews[slot]), source, main));
        }
        if (targets.stream().noneMatch(WorkspaceWindowMoveOverlay.Target::source)) {
            showMoveWindowMessage("打开应用后才能移动窗口");
            return;
        }
        Rect workspaceFrame = screenFrame(workspace);
        dock.offset(workspaceFrame.left, workspaceFrame.top);
        WorkspaceWindowMoveOverlay overlay = new WorkspaceWindowMoveOverlay(this, targets, dock, pinnedWindowSlot,
                new WorkspaceWindowMoveOverlay.Callbacks() {
                    @Override public void onDrop(WorkspaceWindowMoveOverlay.Target source, int destination) {
                        closeWindowMoveMode();
                        if (!canChangePinnedWindow() || !isLiveWorkspaceSlot(source.slot())
                                || ((WorkspaceTaskHost) embeddedHosts[source.slot()]).taskId() != source.taskId()) return;
                        if (destination >= 0 && source.slot() == pinnedWindowSlot) {
                            returnPinnedWindowToMain(destination, true);
                        } else if (destination < 0 && source.slot() != pinnedWindowSlot) {
                            pinWindow(source.slot());
                        }
                    }

                    @Override public void onCancel() { closeWindowMoveMode(); }
                });
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM,
                PixelFormat.TRANSLUCENT);
        params.token = workspace.getWindowToken();
        params.setTitle(WorkspaceWindowProtocol.MOVE_WINDOW_TITLE);
        try {
            getWindowManager().addView(overlay, params);
            windowMoveOverlay = overlay;
            WorkspaceDiagnostics.info("pinned_window", "stage=move_mode_open sources=" + targets.size());
        } catch (RuntimeException failure) {
            Log.w(TAG, "Cannot open workspace move mode", failure);
            showMoveWindowMessage("暂时无法打开窗口移动模式");
        }
    }

    private void showMoveWindowMessage(String message) {
        Log.i(TAG, "Move window unavailable: " + message);
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private static Rect screenFrame(View view) {
        int[] location = new int[2];
        view.getLocationOnScreen(location);
        return new Rect(location[0], location[1], location[0] + view.getWidth(), location[1] + view.getHeight());
    }

    private boolean closeWindowMoveMode() {
        WorkspaceWindowMoveOverlay overlay = windowMoveOverlay;
        if (overlay == null) return false;
        windowMoveOverlay = null;
        try {
            getWindowManager().removeViewImmediate(overlay);
        } catch (IllegalArgumentException alreadyRemoved) {
            Log.d(TAG, "Workspace move overlay already removed");
        }
        return true;
    }

    private void pinWindow(int source) {
        int previousPin = pinnedWindowSlot;
        if (isMainPaneSlot(source)) {
            int replacement = previousPin;
            if (replacement < 0) {
                for (int slot : visibleSideSlots()) {
                    if (isLiveWorkspaceSlot(slot)) {
                        replacement = slot;
                        break;
                    }
                }
            }
            if (replacement < 0) replacement = findEmptySideSlot();
            if (replacement < 0) {
                Toast.makeText(this, "主窗暂时没有可交换的槽位", Toast.LENGTH_SHORT).show();
                return;
            }
            pinnedWindowSlot = source;
            replaceMainSlot(source, replacement);
        } else {
            int position = sideSlotOrder.indexOf(source);
            if (position < 0) return;
            pinnedWindowSlot = source;
            if (previousPin >= 0) sideSlotOrder.set(position, previousPin);
        }
        directlyFocusedSlot = isLiveWorkspaceSlot(activeMainSlot) ? -1 : source;
        normalizeSideSlotOrder();
        updatePinnedComponent(true);
        updateWorkspaceDockControl();
        applyWindowLayout(true);
        WorkspaceDiagnostics.info("pinned_window", "stage=pinned slot=" + source + " main=" + activeMainSlot);
    }

    private void returnPinnedWindowToMain(int destination, boolean animate) {
        int pin = pinnedWindowSlot;
        if (!canChangePinnedWindow() || !isMainPaneSlot(destination) || embeddedSlotClosing[destination]
                || !isLiveWorkspaceSlot(pin)) return;
        int empty = findEmptySideSlot();
        LauncherApp displaced = windowApps[destination];
        boolean exchange = empty < 0 && isLiveWorkspaceSlot(destination)
                && displaced != null && !displaced.isHomeEntry();
        pinnedWindowSlot = exchange ? destination : -1;
        replaceMainSlot(destination, pin);
        activeMainSlot = pin;
        if (!exchange && displaced != null) {
            if (empty >= 0) sideSlotOrder.set(sideSlotOrder.indexOf(empty), destination);
            else sideSlotOrder.add(Math.min(firstVisibleSideSlot, sideSlotOrder.size()), destination);
        }
        directlyFocusedSlot = -1;
        normalizeSideSlotOrder();
        updatePinnedComponent(exchange);
        updateWorkspaceDockControl();
        applyWindowLayout(animate);
        WorkspaceDiagnostics.info("pinned_window", "stage=" + (exchange ? "exchanged" : "returned") + " slot=" + pin);
    }

    private void replaceMainSlot(int previous, int next) {
        if (firstMainSlot == previous) firstMainSlot = next;
        else secondMainSlot = next;
        if (activeMainSlot == previous) activeMainSlot = next;
    }

    private void clearPinnedWindow() {
        if (pinnedWindowSlot < 0) return;
        if (directlyFocusedSlot == pinnedWindowSlot) directlyFocusedSlot = -1;
        pinnedWindowSlot = -1;
        normalizeSideSlotOrder();
        updatePinnedComponent(false);
    }

    private void updatePinnedComponent(boolean select) {
        if (portraitPinSlot != pinnedWindowSlot) {
            portraitPinSlot = pinnedWindowSlot;
            portraitPinHeight = 0;
            landscapePinHeight = 0;
        }
        if (topPanelController != null) {
            topPanelController.setPinnedComponentAvailable(pinnedWindowSlot >= 0, select);
        }
    }

    private boolean isWorkspaceDockActive() {
        return workspaceDockMode && multiWindowMode && !pipActive;
    }

    private boolean areTopComponentsHidden() {
        if (pipActive) return false;
        if (topComponentsQuickVisible != null) return !topComponentsQuickVisible;
        return isWorkspaceDockActive() && workspaceDockOptions != null && workspaceDockOptions.hideComponents();
    }

    private boolean topMediaPageEnabled() {
        return topComponentsVisible || (!pipActive && Boolean.TRUE.equals(topComponentsQuickVisible));
    }

    private void toggleTopComponentsQuickly() {
        if (activityDestroyed || !multiWindowMode || pipActive || exitOneStepPending
                || workspaceTaskHandoffPending || isWindowSwitchInputGated() || isCrossAppRouteUiBusy()) return;
        int from = getTopMediaAreaHeight();
        boolean oldMediaPageEnabled = topMediaPageEnabled();
        boolean show = areTopComponentsHidden() || !shouldShowTopComponentArea();
        topComponentsQuickVisible = show;
        if (show && oldMediaPageEnabled != topMediaPageEnabled()) rebuildTopChromeContent(false);
        int to = getTopMediaAreaHeight();
        boolean animate = from != to && topChromeContent != null && topChromeContent.getChildCount() > 0
                && workspace != null && workspace.isLaidOut() && windowAnimationController != null
                && hasLaidOutWindowFrames() && android.animation.ValueAnimator.areAnimatorsEnabled();
        TopComponentMotion motion = animate ? new TopComponentMotion(from, to) : null;
        WorkspaceDiagnostics.info("top_components_quick", "visible=" + show + " dock=" + isWorkspaceDockActive()
                + " from=" + from + " to=" + to + " animated=" + animate);
        applyWindowLayout(animate, null, false, false, motion);
    }

    private final class TopComponentMotion {
        private final View area = topChromeContent.getChildAt(0);
        private final View firstRow = topChromeContent.getChildAt(1);
        private final View secondRow = topChromeContent.getChildAt(2);
        private final View arrow = topNavComponentsControl;
        private final Rect clip = new Rect();
        final int from, to, fullHeight;

        TopComponentMotion(int from, int to) {
            this.from = from;
            this.to = to;
            this.fullHeight = Math.max(from, to);
        }

        boolean expanding() { return to > from; }

        android.animation.TimeInterpolator interpolator() {
            return expanding() ? new android.view.animation.PathInterpolator(.18f, .72f, .27f, 1f)
                    : new android.view.animation.PathInterpolator(.4f, 0f, .22f, 1f);
        }

        void apply(double progress) {
            int visibleHeight = from + (int) Math.round((to - from) * progress);
            int width = area.getWidth() > 0 ? area.getWidth() : workspace.getWidth();
            clip.set(0, 0, width, visibleHeight);
            area.setClipBounds(clip);
            area.setAlpha(.32f + .68f * visibleHeight / fullHeight);
            firstRow.setTranslationY(visibleHeight - fullHeight);
            secondRow.setTranslationY(visibleHeight - fullHeight);
            if (arrow != null) arrow.setRotation((float) (180d * (expanding() ? 1d - progress : progress)));
        }

        void reset() {
            area.setClipBounds(null);
            area.setAlpha(1f);
            firstRow.setTranslationY(0);
            secondRow.setTranslationY(0);
            if (arrow != null) arrow.setRotation(arrow.isSelected() ? 180f : 0f);
        }
    }

    private void finishTopComponentMotion(TopComponentMotion motion) {
        if (motion == null || topComponentMotion != motion) return;
        topComponentMotion = null;
        motion.reset();
        updatePinnedStripGeometry();
    }

    private void updateTopComponentsControl() {
        if (topNavComponentsControl == null) return;
        boolean hidden = areTopComponentsHidden() || topPanelController == null || !shouldShowTopComponentArea();
        topNavComponentsControl.setEnabled(multiWindowMode && !pipActive && !activityDestroyed);
        if (topNavComponentsControl.isSelected() == hidden && topNavComponentsControl.getTooltipText() != null) return;
        topNavComponentsControl.setSelected(hidden);
        if (topComponentMotion == null) topNavComponentsControl.setRotation(hidden ? 180f : 0f);
        String label = getString(hidden ? R.string.top_components_quick_show : R.string.top_components_quick_hide);
        topNavComponentsControl.setContentDescription(label);
        topNavComponentsControl.setTooltipText(label);
    }

    private boolean hideAppListInDock() {
        return isWorkspaceDockActive() && workspaceDockOptions != null && workspaceDockOptions.hideAppList();
    }

    private void toggleWorkspaceDock() {
        if (activityDestroyed || !multiWindowMode || pipActive || exitOneStepPending
                || workspaceTaskHandoffPending || isWindowSwitchInputGated() || isCrossAppRouteUiBusy()) return;
        cancelDockInteraction();
        boolean oldMediaPageEnabled = topMediaPageEnabled();
        topComponentsQuickVisible = null;
        workspaceDockMode = !workspaceDockMode;
        hiddenDockAppsThisSession.clear();
        if (directlyFocusedSlot >= 0 && !shouldShowWindowSlot(directlyFocusedSlot)) {
            directlyFocusedSlot = -1;
        }
        updateShortcutAppStatuses();
        WorkspaceDiagnostics.info("workspace_dock", "enabled=" + workspaceDockMode
                + " runningApps=" + workspaceDockApps.size() + " focusSlot=" + workspaceInteractiveSlot());
        if (oldMediaPageEnabled != topMediaPageEnabled()) rebuildTopChromeContent();
        else applyWindowLayout(false);
        requestRunningTaskStatusRefresh();
    }

    private void updateWorkspaceDockControl() {
        if (topNavDockControl == null) return;
        boolean enabled = multiWindowMode && !pipActive && !activityDestroyed;
        boolean active = isWorkspaceDockActive();
        topNavDockControl.setEnabled(enabled);
        topNavDockControl.setImageAlpha(enabled ? (active ? 255 : 217) : 80);
        if (topNavDockControl.isSelected() != active || topNavDockControl.getTooltipText() == null) {
            topNavDockControl.setSelected(active);
            String label = getString(active ? R.string.workspace_dock_exit : R.string.workspace_dock_enter);
            topNavDockControl.setContentDescription(label);
            topNavDockControl.setTooltipText(label);
            topNavDockControl.setBackground(active
                    ? makePanelBackground(0x2affffff, 0x65ffffff, dp(9)) : null);
        }
    }

    private final class WorkspaceDockScrollView extends HorizontalScrollView {
        private final int touchSlop = ViewConfiguration.get(MainActivity.this).getScaledTouchSlop();
        private float startX;
        private float startY;
        private static final int SWIPE_NONE = 0, SWIPE_SWITCH = 1, SWIPE_DISMISS = 2;
        private boolean tracking;
        private boolean intercepting;
        private int swipeKind;
        private LauncherApp swipeTarget;
        private String lastSelectedAppKey;
        private android.view.VelocityTracker glassVelocity;
        private int glassPointerId = -1;

        WorkspaceDockScrollView() { super(MainActivity.this); }

        @Override public boolean dispatchTouchEvent(MotionEvent event) {
            var glass = dockSelectionGlass;
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                recycleGlassVelocity();
                if (glass != null) {
                    View pressed = dockChildAt(event.getX(), event.getY());
                    if (pressed != null) {
                        glassPointerId = event.getPointerId(0);
                        glassVelocity = android.view.VelocityTracker.obtain();
                    }
                    glass.beginContact(pressed);
                }
            }
            if (glassVelocity != null) glassVelocity.addMovement(event);
            boolean handled = super.dispatchTouchEvent(event);
            if (glass != null) {
                if (action == MotionEvent.ACTION_MOVE && swipeKind == SWIPE_SWITCH && glass.hasContact()) {
                    glass.follow(event.getX() + getScrollX() - workspaceDockItems.getLeft());
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
                        || action == MotionEvent.ACTION_POINTER_DOWN
                        || (action == MotionEvent.ACTION_MOVE && !tracking && swipeKind != SWIPE_SWITCH)) {
                    glass.endContact();
                }
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
                    || action == MotionEvent.ACTION_POINTER_DOWN) recycleGlassVelocity();
            return handled;
        }

        @Override protected void onDetachedFromWindow() {
            recycleGlassVelocity();
            if (dockSelectionGlass != null) dockSelectionGlass.endContact();
            super.onDetachedFromWindow();
        }

        private void recycleGlassVelocity() {
            if (glassVelocity != null) glassVelocity.recycle();
            glassVelocity = null;
            glassPointerId = -1;
        }

        private View dockChildAt(float x, float y) {
            if (workspaceDockItems == null) return null;
            x += getScrollX() - workspaceDockItems.getLeft();
            y -= workspaceDockItems.getTop();
            for (int i = 0; i < workspaceDockItems.getChildCount(); i++) {
                View item = workspaceDockItems.getChildAt(i);
                if (x >= item.getLeft() && x < item.getRight() && y >= item.getTop() && y < item.getBottom()) {
                    return item;
                }
            }
            return null;
        }

        @Override protected void onScrollChanged(int x, int y, int oldX, int oldY) {
            super.onScrollChanged(x, y, oldX, oldY);
            refreshDockGlassBackdrop();
            if (dockSelectionGlass != null && canScrollHorizontally(x < oldX ? -1 : 1)) {
                dockSelectionGlass.endContact();
            }
        }

        private boolean canSwipeApps() {
            return !canScrollHorizontally(-1) && !canScrollHorizontally(1) && isWorkspaceDockActive()
                    && !isWindowSwitchInputGated() && !isCrossAppRouteUiBusy();
        }

        private void trackDown(MotionEvent event) {
            tracking = isWorkspaceDockActive() && !isWindowSwitchInputGated() && !isCrossAppRouteUiBusy();
            intercepting = false;
            swipeKind = SWIPE_NONE;
            swipeTarget = null;
            startX = event.getX();
            startY = event.getY();
            if (!tracking || workspaceDockItems == null) return;
            float x = startX + getScrollX() - workspaceDockItems.getLeft();
            float y = startY - workspaceDockItems.getTop();
            for (int i = 0; i < workspaceDockItems.getChildCount(); i++) {
                View item = workspaceDockItems.getChildAt(i);
                if (x >= item.getLeft() && x < item.getRight() && y >= item.getTop()
                        && y < item.getBottom() && item.getTag() instanceof LauncherApp app
                        && (!workspaceDockOptions.forceStop() || !app.isHomeEntry())) {
                    swipeTarget = app;
                    break;
                }
            }
        }

        private boolean takeSwipe(MotionEvent event) {
            if (!tracking || event.getPointerCount() != 1) return false;
            float dx = event.getX() - startX;
            float dy = event.getY() - startY;
            if (Math.abs(dy) > touchSlop && Math.abs(dy) > 1.25f * Math.abs(dx)) {
                tracking = false;
                if (dy < 0 && swipeTarget != null) swipeKind = SWIPE_DISMISS;
            } else if (Math.abs(dx) > touchSlop && Math.abs(dx) > 1.25f * Math.abs(dy)) {
                tracking = false;
                if (canSwipeApps()) swipeKind = SWIPE_SWITCH;
            }
            intercepting = swipeKind != SWIPE_NONE;
            return intercepting;
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN -> trackDown(event);
                case MotionEvent.ACTION_MOVE -> { if (takeSwipe(event)) return true; }
                case MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_DOWN ->
                    tracking = false;
                default -> {}
            }
            // When icons overflow, keep the platform scroller rather than changing applications.
            return super.onInterceptTouchEvent(event);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) trackDown(event);
            if (event.getActionMasked() == MotionEvent.ACTION_MOVE && !intercepting) takeSwipe(event);
            if (event.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN) tracking = false;
            if (!intercepting) return super.onTouchEvent(event);
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_UP -> {
                    float dx = event.getX() - startX;
                    float dy = event.getY() - startY;
                    int action = swipeKind;
                    LauncherApp target = swipeTarget;
                    intercepting = tracking = false;
                    swipeKind = SWIPE_NONE;
                    swipeTarget = null;
                    if (action == SWIPE_SWITCH && Math.abs(dx) >= 2f * touchSlop
                            && Math.abs(dx) > 1.25f * Math.abs(dy)) {
                        View landing = dockSelectionGlass != null && dockSelectionGlass.hasContact()
                                ? dockChildAt(Math.max(0f, Math.min(getWidth() - 1f, event.getX())), startY) : null;
                        if (landing != null && landing.getTag() instanceof LauncherApp app) {
                            float velocity = 0f;
                            if (glassVelocity != null && glassPointerId >= 0) {
                                glassVelocity.computeCurrentVelocity(1000, dp(1450));
                                velocity = glassVelocity.getXVelocity(glassPointerId);
                            }
                            dockSelectionGlass.follow(event.getX() + getScrollX() - workspaceDockItems.getLeft());
                            dockSelectionGlass.releaseTo(landing, velocity);
                            openWorkspaceDockApp(app);
                        } else {
                            swipeToApp(dx < 0f ? 1 : -1);
                        }
                    } else if (action == SWIPE_DISMISS && -dy >= Math.max(dp(32), 2f * touchSlop)
                            && -dy > 1.25f * Math.abs(dx)) {
                        dismissWorkspaceDockApp(target);
                    }
                }
                case MotionEvent.ACTION_POINTER_DOWN -> {
                    swipeKind = SWIPE_NONE;
                    swipeTarget = null;
                }
                case MotionEvent.ACTION_CANCEL -> {
                    intercepting = tracking = false;
                    swipeKind = SWIPE_NONE;
                    swipeTarget = null;
                }
                default -> {}
            }
            return true;
        }

        void rememberSelection(LauncherApp app) { lastSelectedAppKey = app.instanceKey(); }

        private void swipeToApp(int direction) {
            if (!canSwipeApps()) return;
            List<LauncherApp> apps = workspaceDockApps;
            int count = apps.size();
            if (count == 0) return;
            String current = currentDockAppKey();
            if (current == null) current = lastSelectedAppKey;
            int from = direction > 0 ? -1 : 0;
            for (int i = 0; i < count; i++) {
                if (apps.get(i).instanceKey().equals(current)) {
                    from = i;
                    break;
                }
            }
            for (int offset = 1; offset <= count; offset++) {
                LauncherApp app = apps.get(Math.floorMod(from + direction * offset, count));
                if (app.instanceKey().equals(current)) continue;
                openWorkspaceDockApp(app);
                return;
            }
        }
    }

    private void createWorkspaceDock(FrameLayout root) {
        workspaceDock = new WorkspaceDockScrollView();
        workspaceDock.setClipToOutline(true);
        workspaceDock.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> refreshDockGlassBackdrop());
        workspaceDock.setFillViewport(true);
        workspaceDock.setHorizontalScrollBarEnabled(false);
        workspaceDock.setOverScrollMode(View.OVER_SCROLL_NEVER);
        applyWorkspaceDockAppearance();
        workspaceDock.setContentDescription(getString(R.string.workspace_dock_title));
        workspaceDock.setOnDragListener(this::handleNativeContentDrag);
        workspaceDockItems = new LinearLayout(this);
        workspaceDockItems.setGravity(Gravity.CENTER);
        workspaceDockItems.setOrientation(LinearLayout.HORIZONTAL);
        workspaceDockItems.setPadding(dp(4), 0, dp(4), 0);
        workspaceDockItems.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (dockSelectionGlass != null) {
                dockSelectionGlass.iconsChanged();
                updateDockSelectedItems();
                refreshDockGlassBackdrop();
            }
        });
        applyDockSelectionAppearance();
        workspaceDock.addView(workspaceDockItems, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52), Gravity.BOTTOM);
        lp.leftMargin = lp.rightMargin = dp(12);
        root.addView(workspaceDock, lp);
        workspaceDock.setVisibility(View.GONE);
    }

    private void applyWorkspaceDockAppearance() {
        if (workspaceDock == null) return;
        boolean glass = workspaceDockOptions != null && workspaceDockOptions.glass();
        workspaceDock.setBackground(glass
                ? new com.hyper.onestep.ui.widget.DockGlassDrawable(getResources().getDisplayMetrics().density,
                        (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                                == Configuration.UI_MODE_NIGHT_YES)
                : makePanelBackground(0xd82d4036, 0x59ffffff, dp(17)));
        workspaceDock.setElevation(glass ? dp(2) : 0f);
        applyDockSelectionAppearance();
        workspaceDock.invalidateOutline();
        refreshDockGlassBackdrop();
    }

    private void applyDockSelectionAppearance() {
        if (workspaceDockItems == null) return;
        if (dockSelectionGlass != null) dockSelectionGlass.dispose();
        dockSelectionGlass = workspaceDockOptions.glass()
                ? new com.hyper.onestep.ui.widget.DockSelectionGlassDrawable(workspaceDockItems,
                        getResources().getDisplayMetrics().density) : null;
        workspaceDockItems.setForeground(dockSelectionGlass);
        workspaceDockItems.setForegroundGravity(Gravity.FILL);
        for (int i = 0; i < workspaceDockItems.getChildCount(); i++) {
            workspaceDockItems.getChildAt(i).setBackground(null);
        }
        updateDockSelectedItems();
    }

    private void updateDockSelectedItems() {
        if (workspaceDockItems == null) return;
        if (TextUtils.equals(dockPendingSelectionKey, displayedDockSelectedKey)) dockPendingSelectionKey = null;
        View selected = null, pending = null;
        for (int i = 0; i < workspaceDockItems.getChildCount(); i++) {
            View child = workspaceDockItems.getChildAt(i);
            String key = child.getTag() instanceof LauncherApp app ? app.instanceKey() : null;
            boolean active = key != null && key.equals(displayedDockSelectedKey);
            if (key != null && key.equals(dockPendingSelectionKey)) pending = child;
            boolean changed = child.isSelected() != active;
            child.setSelected(active);
            if (active) selected = child;
            if (child.getBackground() == null || (changed && dockSelectionGlass == null)) {
                child.setBackground(new RippleDrawable(ColorStateList.valueOf(0x32ffffff),
                        active && dockSelectionGlass == null
                                ? makePanelBackground(0x23ffffff, Color.TRANSPARENT, dp(12)) : null,
                        makePanelBackground(Color.WHITE, Color.TRANSPARENT, dp(12))));
            }
        }
        if (dockSelectionGlass != null) dockSelectionGlass.select(pending != null ? pending : selected);
    }

    private void refreshDockGlassBackdrop() {
        if (workspaceDock == null || !workspaceDock.isAttachedToWindow() || oneStepBackgroundView == null
                || !(workspaceDock.getBackground() instanceof com.hyper.onestep.ui.widget.DockGlassDrawable glass)) {
            return;
        }
        int[] dock = new int[2];
        int[] backdrop = new int[2];
        workspaceDock.getLocationOnScreen(dock);
        oneStepBackgroundView.getLocationOnScreen(backdrop);
        Bitmap wallpaper = oneStepBackgroundView.getGlassBackdrop();
        int w = oneStepBackgroundView.getWidth(), h = oneStepBackgroundView.getHeight();
        glass.setWallpaper(wallpaper, w, h, dock[0] - backdrop[0], dock[1] - backdrop[1]);
        if (dockSelectionGlass != null && workspaceDockItems != null) {
            int[] strip = new int[2];
            workspaceDockItems.getLocationOnScreen(strip);
            dockSelectionGlass.setWallpaper(wallpaper, w, h, strip[0] - backdrop[0], strip[1] - backdrop[1]);
            dockSelectionGlass.setVisibleRange(Math.max(0, dock[0] - strip[0]), workspaceDock.getWidth());
        }
    }

    private boolean placeWorkspaceDockWindow(int height, int bottom) {
        if (rootContainer == null || !rootContainer.isAttachedToWindow()) return false;
        IBinder token = getWindow().getDecorView().getWindowToken();
        if (token == null) return false;
        int[] location = new int[2];
        workspace.getLocationOnScreen(location);
        int inset = dp(12);
        int left = location[0] + inset;
        int top = location[1] + workspace.getHeight() - bottom - height;
        int width = workspace.getWidth() - 2 * inset;
        if (width <= 0) return false;
        if (workspaceDockWindowAttached && workspaceDockWindowParams != null
                && workspaceDockWindowParams.token == token
                && workspaceDockWindowBounds.left == left && workspaceDockWindowBounds.top == top
                && workspaceDockWindowBounds.width() == width
                && workspaceDockWindowBounds.height() == height) return true;
        if (workspaceDockWindowParams == null) {
            workspaceDockWindowParams = new WindowManager.LayoutParams(width, height,
                    WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            workspaceDockWindowParams.gravity = Gravity.TOP | Gravity.LEFT;
            workspaceDockWindowParams.setFitInsetsTypes(0);
            workspaceDockWindowParams.setTitle(WorkspaceWindowProtocol.DOCK_WINDOW_TITLE);
        }
        WindowManager.LayoutParams params = workspaceDockWindowParams;
        params.token = token;
        params.x = left;
        params.y = top;
        params.width = width;
        params.height = height;
        try {
            if (workspaceDockWindowAttached) {
                getWindowManager().updateViewLayout(workspaceDock, params);
            } else {
                if (workspaceDock.getParent() == rootContainer) rootContainer.removeView(workspaceDock);
                getWindowManager().addView(workspaceDock, params);
                workspaceDockWindowAttached = true;
                WorkspaceDiagnostics.info("dock_input", "stage=attached x=" + left + " y=" + top
                        + " width=" + width + " height=" + height);
            }
            workspaceDockWindowBounds.set(left, top, left + width, top + height);
            if (workspaceDockOptions.glass()) workspaceDock.postOnAnimation(this::refreshDockGlassBackdrop);
            reportedWorkspaceDockWindowFailure = false;
            return true;
        } catch (WindowManager.BadTokenException | IllegalArgumentException | IllegalStateException failure) {
            detachWorkspaceDockWindow();
            if (!reportedWorkspaceDockWindowFailure) {
                reportedWorkspaceDockWindowFailure = true;
                WorkspaceDiagnostics.info("dock_input", "stage=inline_fallback error="
                        + failure.getClass().getSimpleName());
            }
            return false;
        }
    }

    private void detachWorkspaceDockWindow() {
        if (!workspaceDockWindowAttached || workspaceDock == null) return;
        workspaceDockWindowAttached = false;
        workspaceDockWindowBounds.setEmpty();
        try {
            getWindowManager().removeViewImmediate(workspaceDock);
        } catch (IllegalArgumentException ignored) {
            // WindowManager can already have detached the Activity panel.
        }
    }

    private int dockHeight(Rect area) {
        return workspaceDockApps.isEmpty() ? 0 : Math.min(dp(56), Math.max(0, area.height() - dp(44)));
    }

    private void refreshWorkspaceDockApps(boolean relayoutIfNeeded) {
        refreshWorkspaceDockApps(relayoutIfNeeded,
                isWorkspaceDockActive() ? prioritizeTopAppStrip() : null);
    }

    private void refreshWorkspaceDockApps(boolean relayoutIfNeeded, TopAppOrder order) {
        if (order == null) {
            hiddenDockAppsThisSession.clear();
            if (workspaceDockApps.isEmpty()) return;
        }
        boolean hadApps = !workspaceDockApps.isEmpty();
        if (order != null) {
            List<LauncherApp> apps = new ArrayList<>(order.runningCount());
            for (int i = 0; i < order.runningCount(); i++) {
                LauncherApp app = order.apps().get(i);
                if (!hiddenDockAppsThisSession.contains(app.instanceKey())) apps.add(app);
            }
            if (!workspaceDockApps.equals(apps)) workspaceDockApps = apps;
        } else {
            workspaceDockApps = List.of();
        }
        if (relayoutIfNeeded && workspace != null && isWorkspaceDockActive()
                && hadApps != !workspaceDockApps.isEmpty()) {
            workspace.postOnAnimation(() -> {
                if (!exitOneStepPending && !activityDestroyed) applyWindowLayout(false);
            });
        }
    }

    private String currentDockAppKey() {
        if (activeMainSlot < 0 || activeMainSlot >= windowCapacity) return null;
        LauncherApp active = windowApps[activeMainSlot];
        if (active == null) return null;
        for (LauncherApp app : workspaceDockApps) {
            if (app.isSameInstance(active)) return app.instanceKey();
        }
        if (active.isHomeEntry()) return null;
        for (LauncherApp app : workspaceDockApps) {
            if (!app.isHomeEntry() && app.userId() == active.userId()
                    && app.packageName.equals(active.packageName)) return app.instanceKey();
        }
        return null;
    }

    private void updateWorkspaceDock() {
        if (workspaceDock == null || workspace == null) return;
        Rect area = isWorkspaceDockActive() ? workspaceWindowArea() : new Rect();
        int reserved = area.isEmpty() ? 0 : dockHeight(area);
        if (reserved < dp(32) || activityDestroyed || exitOneStepPending) {
            workspaceDock.setVisibility(View.GONE);
            detachWorkspaceDockWindow();
            return;
        }
        workspaceDock.setVisibility(View.VISIBLE);
        int height = reserved - dp(4);
        int bottom = getBottomGestureSpacingHeight() + dp(2);
        if (!placeWorkspaceDockWindow(height, bottom) && rootContainer != null) {
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, height, Gravity.BOTTOM);
            lp.bottomMargin = bottom;
            lp.leftMargin = lp.rightMargin = dp(12);
            if (workspaceDock.getParent() == null) rootContainer.addView(workspaceDock, lp);
            else if (workspaceDock.getParent() == rootContainer) workspaceDock.setLayoutParams(lp);
        }
        List<LauncherApp> apps = workspaceDockApps;
        String selected = currentDockAppKey();
        int cell = Math.max(dp(48), Math.min(dp(66),
                (workspace.getWidth() - dp(32)) / Math.max(1, apps.size())));
        if (apps.equals(displayedDockApps) && cell == displayedDockItemWidth) {
            if (!TextUtils.equals(selected, displayedDockSelectedKey)) {
                displayedDockSelectedKey = selected;
                updateDockSelectedItems();
            }
            return;
        }
        displayedDockApps = apps;
        displayedDockItemWidth = cell;
        displayedDockSelectedKey = selected;
        workspaceDockItems.removeAllViews();
        for (LauncherApp app : apps) {
            ImageView item = new ImageView(this);
            Drawable icon = app.icon;
            if (icon != null && icon.getConstantState() != null) {
                icon = icon.getConstantState().newDrawable(getResources()).mutate();
            }
            item.setImageDrawable(icon);
            item.setScaleType(ImageView.ScaleType.FIT_CENTER);
            item.setPadding(dp(8), dp(8), dp(8), dp(8));
            item.setFocusable(true);
            item.setContentDescription(app.label);
            item.setTag(app);
            item.setOnClickListener(v -> openWorkspaceDockApp(app));
            workspaceDockItems.addView(item,
                    new LinearLayout.LayoutParams(cell, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        updateDockSelectedItems();
        if (dockSelectionGlass != null) {
            dockSelectionGlass.iconsChanged();
            workspaceDockItems.post(() -> {
                if (dockSelectionGlass == null) return;
                updateDockSelectedItems();
                refreshDockGlassBackdrop();
            });
        }
    }

    private void openWorkspaceDockApp(LauncherApp app) {
        if (!isWorkspaceDockActive() || activityDestroyed || exitOneStepPending
                || hyperDragDropSessionActive || nativeContentDragActive || !isShortcutRunning(app)) {
            updateDockSelectedItems();
            return;
        }
        int tap = ++dockTapEpoch;
        if (dockSelectionGlass != null) {
            dockPendingSelectionKey = app.instanceKey();
            updateDockSelectedItems();
            mainHandler.postDelayed(() -> {
                if (tap == dockTapEpoch && dockPendingSelectionKey != null) {
                    dockPendingSelectionKey = null;
                    updateDockSelectedItems();
                }
            }, 2400L);
        }
        requestDockAppSwitch(app, tap, SystemClock.uptimeMillis() + 1300L);
    }

    private void requestDockAppSwitch(LauncherApp app, int tap, long deadline) {
        if (tap != dockTapEpoch || !isWorkspaceDockActive() || activityDestroyed || exitOneStepPending
                || hyperDragDropSessionActive || nativeContentDragActive || !isShortcutRunning(app)) return;
        if (isWindowSwitchInputGated() || isCrossAppRouteUiBusy() || workspaceTaskHandoffPending) {
            if (SystemClock.uptimeMillis() < deadline) {
                mainHandler.postDelayed(() -> requestDockAppSwitch(app, tap, deadline), 32L);
            }
            return;
        }
        WorkspaceDiagnostics.info("dock_input", "stage=select slot=" + findSlot(app)
                + " mode=" + (workspaceDockWindowAttached ? "panel" : "inline"));
        if (workspaceDock instanceof WorkspaceDockScrollView dock) dock.rememberSelection(app);
        dockShareEpoch++;
        animateDockSwitch(app, () -> {
            if (tap == dockTapEpoch) addOrFocusApp(app, false);
        });
    }

    private static boolean screenVisibleRect(View view, Rect result) {
        if (view == null || !view.isShown() || !view.getLocalVisibleRect(result)) return false;
        int[] origin = new int[2];
        view.getLocationOnScreen(origin);
        result.offset(origin[0], origin[1]);
        return true;
    }

    private View dockIconAt(float x, float y) {
        if (!isWorkspaceDockActive() || workspaceDock == null || !workspaceDock.isShown()
                || workspaceDockItems == null) return null;
        Rect dock = new Rect();
        if (!screenVisibleRect(workspaceDock, dock) || !dock.contains((int) x, (int) y)) return null;
        Rect hit = new Rect();
        for (int i = 0; i < workspaceDockItems.getChildCount(); i++) {
            View icon = workspaceDockItems.getChildAt(i);
            if (screenVisibleRect(icon, hit) && hit.contains((int) x, (int) y)) return icon;
        }
        return null;
    }

    private Rect dockIconBounds(LauncherApp app) {
        Rect dock = new Rect();
        if (workspaceDockItems == null || !screenVisibleRect(workspaceDock, dock)) return dock;
        for (int i = 0; app != null && i < workspaceDockItems.getChildCount(); i++) {
            View icon = workspaceDockItems.getChildAt(i);
            if (icon.getTag() instanceof LauncherApp candidate && candidate.isSameInstance(app)) {
                Rect rect = new Rect();
                if (screenVisibleRect(icon, rect) && rect.width() >= dp(12) && rect.height() >= dp(12)) {
                    rect.inset(Math.min(dp(8), rect.width() / 4), Math.min(dp(8), rect.height() / 4));
                    return rect;
                }
                int[] location = new int[2];
                icon.getLocationOnScreen(location);
                return dockEdgeAnchor(dock, location[0] + icon.getWidth() / 2);
            }
        }
        return dockEdgeAnchor(dock, dock.centerX());
    }

    private Rect dockEdgeAnchor(Rect dock, int x) {
        int radius = Math.max(1, Math.min(dp(17), Math.min(dock.width(), dock.height()) / 2));
        int cx = Math.max(dock.left + radius, Math.min(dock.right - radius, x));
        return new Rect(cx - radius, dock.centerY() - radius, cx + radius, dock.centerY() + radius);
    }

    private Rect dockMainBounds() {
        Rect rect = new Rect();
        if (activeMainSlot >= 0 && activeMainSlot < windowCapacity
                && windowViews[activeMainSlot] != null) screenVisibleRect(windowViews[activeMainSlot], rect);
        return rect;
    }

    private int dockTaskId(LauncherApp app) {
        if (app == null) return -1;
        int slot = findSlot(app);
        if (slot < 0 && !app.isHomeEntry()) slot = findSlotHostingPackage(app.packageName, app.userHandle);
        if (slot >= 0 && embeddedHosts[slot] instanceof WorkspaceTaskHost host && host.hasTask()) {
            return host.taskId();
        }
        return settingsStore.shelvedTaskId(app.instanceKey());
    }

    private FrameLayout openDockPreviewPanel() {
        if (dockPreviewPanel != null) return dockPreviewPanel;
        if (rootContainer == null || rootContainer.getWindowToken() == null || activityDestroyed
                || !isWorkspaceDockActive()) return null;
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_SECURE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                android.graphics.PixelFormat.TRANSLUCENT);
        params.token = rootContainer.getWindowToken();
        params.gravity = Gravity.TOP | Gravity.LEFT;
        params.setFitInsetsTypes(0);
        params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        params.setTitle(WorkspaceWindowProtocol.DOCK_PREVIEW_WINDOW_TITLE);
        FrameLayout panel = new FrameLayout(this);
        panel.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        try {
            getWindowManager().addView(panel, params);
            dockPreviewPanel = panel;
            return panel;
        } catch (RuntimeException failure) {
            return null;
        }
    }

    private void closeDockPreviewPanel() {
        FrameLayout panel = dockPreviewPanel;
        dockPreviewPanel = null;
        if (panel != null) {
            panel.removeAllViews();
            try { getWindowManager().removeViewImmediate(panel); }
            catch (IllegalArgumentException ignored) {}
        }
    }

    private void cancelDockInteraction() {
        dockTapEpoch++;
        dockPendingSelectionKey = null;
        updateDockSelectedItems();
        dockSwitchEpoch++;
        dockShareEpoch++;
        keepDockDragSelection();
        if (dockSwitchAnimation != null) {
            dockSwitchAnimation.cancel();
            dockSwitchAnimation = null;
        }
        closeDockPreviewPanel();
        dockDragVisited = false;
    }

    private void animateDockSwitch(LauncherApp target, Runnable switchApp) {
        long requestedAt = SystemClock.uptimeMillis();
        int epoch = ++dockSwitchEpoch;
        Runnable commit = () -> {
            if (epoch != dockSwitchEpoch || activityDestroyed || !isWorkspaceDockActive()) return;
            WorkspaceDiagnostics.info("dock_animation", "stage=commit elapsedMs="
                    + (SystemClock.uptimeMillis() - requestedAt));
            switchApp.run();
        };
        if (dockSwitchAnimation != null) {
            dockSwitchAnimation.cancel();
            dockSwitchAnimation = null;
        }
        closeDockPreviewPanel();
        LauncherApp previous = activeMainSlot < 0 ? null : windowApps[activeMainSlot];
        if (TextUtils.equals(currentDockAppKey(), target.instanceKey())
                || (previous != null && previous.isSameInstance(target))) return;
        WorkspaceTaskClient client = workspaceTaskClient;
        int fromId = dockTaskId(previous), toId = dockTaskId(target);
        Rect pane = dockMainBounds(), from = dockIconBounds(previous), to = dockIconBounds(target);
        if (client == null || fromId < 0 || toId < 0 || dockPreviewInFlight || pane.isEmpty()
                || from.isEmpty() || to.isEmpty() || !android.animation.ValueAnimator.areAnimatorsEnabled()) {
            WorkspaceDiagnostics.info("dock_animation", "stage=direct outgoingTask=" + (fromId >= 0)
                    + " incomingTask=" + (toId >= 0) + " captureBusy=" + dockPreviewInFlight);
            commit.run();
            return;
        }
        // Window attach and snapshot RPC run concurrently. Neither can hold up a switch
        // past this request's deadline; there is no queue of stale snapshot work.
        FrameLayout panel = openDockPreviewPanel();
        if (panel == null) { commit.run(); return; }
        long deadline = requestedAt + DOCK_PREVIEW_BUDGET_MS;
        Bitmap[] frames = new Bitmap[2];
        boolean[] ready = new boolean[1], entered = new boolean[1];
        Runnable start = () -> {
            if (entered[0] || epoch != dockSwitchEpoch || dockPreviewPanel != panel
                    || activityDestroyed || !isWorkspaceDockActive()) return;
            boolean laidOut = panel.isAttachedToWindow() && panel.getWidth() > 0 && panel.getHeight() > 0;
            long elapsed = SystemClock.uptimeMillis() - requestedAt;
            boolean canAnimate = ready[0] && frames[0] != null && laidOut && elapsed <= DOCK_PREVIEW_BUDGET_MS;
            boolean unavailable = ready[0] && frames[0] == null;
            if (!canAnimate && !unavailable && elapsed < DOCK_PREVIEW_BUDGET_MS) return;
            entered[0] = true;
            if (!canAnimate) {
                closeDockPreviewPanel();
                WorkspaceDiagnostics.info("dock_animation", "stage=preview_fallback prepMs=" + elapsed
                        + " ready=" + ready[0] + " laidOut=" + laidOut);
                commit.run();
                return;
            }
            Bitmap incoming = frames[1] != null ? frames[1] : dockIconFrame(target, pane);
            ImageView backdrop = addDockPreviewCard(panel, pane);
            WorkspaceDiagnostics.info("dock_animation", "stage=horizontal_slide prepMs=" + elapsed
                    + " incomingSnapshot=" + (frames[1] != null));
            dockSwitchAnimation = com.hyper.onestep.ui.window.DockSwitchAnimation.play(
                    panel, pane, from, frames[0], to, pane, incoming,
                    commit, () -> {
                        if (epoch != dockSwitchEpoch || dockPreviewPanel != panel) return;
                        if (isDockSwitchTargetVisible(target)) {
                            closeDockPreviewPanel();
                        } else {
                            backdrop.setScaleType(ImageView.ScaleType.FIT_CENTER);
                            backdrop.setImageBitmap(incoming);
                            finishDockSwitchWhenVisible(panel, epoch, target, SystemClock.uptimeMillis() + 180L);
                        }
                    });
        };
        panel.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int l, int t, int r, int b,
                    int oldL, int oldT, int oldR, int oldB) {
                if (r <= l || b <= t) return;
                panel.removeOnLayoutChangeListener(this);
                panel.post(start);
            }
        });
        mainHandler.postAtTime(start, deadline);
        dockPreviewInFlight = true;
        try {
            dockPreviewExecutor.execute(() -> {
                Bitmap outgoing = null, incoming = null;
                try {
                    if (epoch == dockSwitchEpoch && SystemClock.uptimeMillis() < deadline) {
                        outgoing = client.captureDockPreview(previous, fromId);
                    }
                    if (outgoing != null && epoch == dockSwitchEpoch && SystemClock.uptimeMillis() + 10L < deadline) {
                        incoming = client.captureDockPreview(target, toId);
                    }
                } finally {
                    Bitmap oldFrame = outgoing, newFrame = incoming;
                    mainHandler.post(() -> {
                        dockPreviewInFlight = false;
                        if (entered[0] || epoch != dockSwitchEpoch) return;
                        frames[0] = oldFrame;
                        frames[1] = newFrame;
                        ready[0] = true;
                        start.run();
                    });
                }
            });
        } catch (RuntimeException failure) {
            dockPreviewInFlight = false;
            ready[0] = true;
            start.run();
        }
    }

    private boolean isDockSwitchTargetVisible(LauncherApp target) {
        if (activeMainSlot < 0 || activeMainSlot >= windowCapacity) return false;
        LauncherApp active = windowApps[activeMainSlot];
        return active != null && target.userId() == active.userId() && target.packageName.equals(active.packageName)
                && embeddedHosts[activeMainSlot] instanceof WorkspaceTaskHost host && host.hasTask()
                && !isCrossAppRouteUiBusy();
    }

    private void finishDockSwitchWhenVisible(FrameLayout panel, int epoch, LauncherApp target, long deadline) {
        if (epoch != dockSwitchEpoch || dockPreviewPanel != panel) return;
        if (!isWorkspaceDockActive() || isDockSwitchTargetVisible(target) || SystemClock.uptimeMillis() >= deadline) {
            closeDockPreviewPanel();
        } else {
            mainHandler.postDelayed(() -> finishDockSwitchWhenVisible(panel, epoch, target, deadline), 32L);
        }
    }

    private Bitmap dockIconFrame(LauncherApp app, Rect pane) {
        float scale = 320f / Math.max(1, Math.max(pane.width(), pane.height()));
        int width = Math.max(1, Math.round(pane.width() * scale));
        int height = Math.max(1, Math.round(pane.height() * scale));
        Bitmap frame = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(frame);
        canvas.drawColor(0xff26372f);
        Drawable source = app == null ? null : app.icon;
        if (source != null && source.getConstantState() != null) {
            Drawable icon = source.getConstantState().newDrawable(getResources()).mutate();
            int size = Math.max(1, Math.min(width, height) / 4);
            icon.setBounds((width - size) / 2, (height - size) / 2, (width + size) / 2, (height + size) / 2);
            icon.draw(canvas);
        }
        return frame;
    }

    private LauncherApp dockDragTarget(float x, float y) {
        View icon = dockIconAt(x, y);
        return icon != null && icon.getTag() instanceof LauncherApp app
                && !app.isHomeEntry() && app.isCurrentUser() ? app : null;
    }

    private LauncherApp dockDropTarget(float x, float y) {
        LauncherApp icon = dockDragTarget(x, y);
        if (icon != null) return icon;
        if (!isWorkspaceDockActive() || dockDragHoverApp == null) return null;
        Rect target = dockDragPaneBounds();
        return target.contains((int) x, (int) y) ? dockDragHoverApp : null;
    }

    private Rect dockDragPaneBounds() {
        int slot = activeMainSlot;
        LauncherApp active = slot >= 0 && slot < windowCapacity ? windowApps[slot] : null;
        Rect current = dockDragHoverApp != null && active != null
                && dockDragHoverApp.userId() == active.userId()
                && dockDragHoverApp.packageName.equals(active.packageName) ? dockMainBounds() : new Rect();
        return current.isEmpty() ? dockDragMainPane : current;
    }

    private boolean isInDockDragCorridor(float x, float y) {
        if (dockDragHoverApp == null) return false;
        Rect pane = dockDragPaneBounds();
        if (pane.contains((int) x, (int) y)) return true;
        Rect dock = new Rect();
        // Keep the intended target while crossing the narrow gap between Dock and app.
        // The gap itself is not a drop target.
        return !pane.isEmpty() && screenVisibleRect(workspaceDock, dock)
                && x >= pane.left && x < pane.right && y >= pane.bottom && y < dock.top;
    }

    private void updateDockDragHover(float x, float y) {
        LauncherApp hovered = dockDragTarget(x, y);
        if (hovered == null) {
            if (!isInDockDragCorridor(x, y)) {
                clearDockDragHover();
            } else if (!dockDragOverTargetPane && dockDragPaneBounds().contains((int) x, (int) y)) {
                dockDragOverTargetPane = true;
                WorkspaceDiagnostics.info("dock_drag_switch", "stage=entered_target_pane active=" + activeMainSlot);
            }
            return;
        }
        dockDragVisited = true;
        dockDragOverTargetPane = false;
        if (hovered.isSameInstance(dockDragHoverApp)) return;
        if (dockDragOriginSlot < 0) {
            dockDragOriginSlot = activeMainSlot;
            dockDragMainPane.set(dockMainBounds());
            dockDragOriginApp = activeMainSlot >= 0 && activeMainSlot < windowCapacity
                    ? windowApps[activeMainSlot] : null;
        }
        dockDragHoverApp = hovered;
        if (dockSwitchAnimation != null || dockPreviewPanel != null) {
            dockSwitchEpoch++;
            if (dockSwitchAnimation != null) dockSwitchAnimation.cancel();
            dockSwitchAnimation = null;
            closeDockPreviewPanel();
        }
        driveDockDragSwitch(++dockHoverEpoch, hovered, -1, SystemClock.uptimeMillis() + 2500L);
    }

    private void driveDockDragSwitch(int epoch, LauncherApp target, int originalSlot, long deadline) {
        if (epoch != dockHoverEpoch || !isWorkspaceDockActive() || activityDestroyed
                || exitOneStepPending || workspaceBackgroundReturnPending) return;
        if (workspaceTaskHandoffPending || isWindowSwitchInputGated() || isCrossAppRouteUiBusy()) {
            if (SystemClock.uptimeMillis() < deadline) {
                mainHandler.postDelayed(() -> driveDockDragSwitch(epoch, target, originalSlot, deadline), 32L);
            }
            return;
        }
        if (originalSlot >= 0 && originalSlot < windowCapacity && hasWindowContent(originalSlot)
                && (target == null ? isInternalSettingsSlot(originalSlot)
                        : target.isSameInstance(windowApps[originalSlot]))) {
            if (originalSlot != activeMainSlot) switchMainSlot(originalSlot, false);
            return;
        }
        if (target == null) return;
        int slot = findSlot(target);
        if (slot < 0 && !target.isHomeEntry()) slot = findSlotHostingPackage(target.packageName, target.userHandle);
        if (slot >= 0 && !embeddedSlotClosing[slot]) {
            if (slot != activeMainSlot) switchMainSlot(slot, false);
        } else {
            addOrFocusApp(target);
        }
        WorkspaceDiagnostics.info("dock_drag_switch", "stage=" + (originalSlot < 0 ? "hover" : "restore")
                + " active=" + activeMainSlot + " requested=" + slot);
    }

    private ImageView addDockPreviewCard(FrameLayout panel, Rect pane) {
        ImageView card = new ImageView(this);
        card.setBackgroundColor(0xff26372f);
        int[] anchor = new int[2];
        panel.getLocationOnScreen(anchor);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(pane.width(), pane.height());
        lp.leftMargin = pane.left - anchor[0];
        lp.topMargin = pane.top - anchor[1];
        panel.addView(card, lp);
        return card;
    }

    private void clearDockDragHover() {
        if (dockDragHoverApp == null) return;
        dockDragHoverApp = null;
        driveDockDragSwitch(++dockHoverEpoch, dockDragOriginApp, dockDragOriginSlot,
                SystemClock.uptimeMillis() + 2500L);
    }

    private void keepDockDragSelection() {
        dockHoverEpoch++;
        dockDragHoverApp = null;
        dockDragOriginApp = null;
        dockDragOriginSlot = -1;
        dockDragOverTargetPane = false;
        dockDragMainPane.setEmpty();
    }

    private void finishDockDragHover() {
        clearDockDragHover();
        dockDragOriginApp = null;
        dockDragOriginSlot = -1;
        dockDragVisited = false;
        dockDragOverTargetPane = false;
        dockDragMainPane.setEmpty();
    }

    private boolean commitDockShare(LauncherApp target, String text, Uri uri, File staged, String mime) {
        if (target == null || !isWorkspaceDockActive() || activityDestroyed || exitOneStepPending
                || workspaceBackgroundReturnPending || !target.isCurrentUser()
                || (uri == null && TextUtils.isEmpty(text))) return false;
        Intent share = new Intent(Intent.ACTION_SEND).addCategory(Intent.CATEGORY_DEFAULT)
                .setPackage(target.packageName)
                .setType(uri == null ? "text/plain" : TextUtils.isEmpty(mime) ? "application/octet-stream" : mime);
        if (uri == null) {
            share.putExtra(Intent.EXTRA_TEXT, text);
        } else {
            share.putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            share.setClipData(ClipData.newUri(getContentResolver(), "Dock share", uri));
        }
        ComponentName receiver = share.resolveActivity(getPackageManager());
        if (receiver == null || !target.packageName.equals(receiver.getPackageName())) {
            Toast.makeText(this, R.string.workspace_dock_share_unsupported, Toast.LENGTH_SHORT).show();
            return false;
        }
        share.setComponent(receiver);
        if (staged != null) scheduleImageDragFileDeletion(staged);
        final int epoch = ++dockShareEpoch;
        long deadline = SystemClock.uptimeMillis() + 2600L;
        driveDockDragSwitch(++dockHoverEpoch, target, -1, deadline);
        dispatchDockShareWhenReady(epoch, target, share, deadline);
        return true;
    }

    private void dispatchDockShareWhenReady(int epoch, LauncherApp target, Intent share, long deadline) {
        if (epoch != dockShareEpoch || activityDestroyed || !isWorkspaceDockActive() || exitOneStepPending
                || workspaceBackgroundReturnPending) return;
        int slot = activeMainSlot;
        LauncherApp active = slot >= 0 && slot < windowCapacity ? windowApps[slot] : null;
        if (active != null && active.userId() == target.userId() && active.packageName.equals(target.packageName)
                && embeddedHosts[slot] instanceof WorkspaceTaskHost host && host.hasTask()
                && !isCrossAppRouteUiBusy() && host.launchShare(share)) {
            WorkspaceDiagnostics.info("dock_share", "stage=dispatched task=" + host.taskId());
            return;
        }
        if (SystemClock.uptimeMillis() < deadline) {
            mainHandler.postDelayed(() -> dispatchDockShareWhenReady(epoch, target, share, deadline), 48L);
        } else {
            WorkspaceDiagnostics.info("dock_share", "stage=target_not_ready");
            Toast.makeText(this, R.string.workspace_dock_share_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private boolean deliverDockNativeDrop(LauncherApp target, Uri uri, CharSequence text,
                                           String mime, DragEvent event) {
        if (uri == null || !"content".equals(uri.getScheme())) {
            return !TextUtils.isEmpty(text) && commitDockShare(target, text.toString(), null, null, null);
        }
        final DragAndDropPermissions permissions;
        try {
            permissions = event == null ? null : requestDragAndDropPermissions(event);
        } catch (RuntimeException failure) {
            return false;
        }
        final int epoch = ++dockShareEpoch;
        try {
            imageDragIoExecutor.execute(() -> {
                CachedDragContent staged;
                try {
                    staged = copyDragContentToCache(uri, mime);
                } finally {
                    if (permissions != null) permissions.release();
                }
                mainHandler.post(() -> {
                    if (epoch != dockShareEpoch || activityDestroyed || !isWorkspaceDockActive()) {
                        if (staged != null) deleteImageDragFile(staged.file());
                        return;
                    }
                    if (staged == null) {
                        Toast.makeText(this, R.string.workspace_dock_share_failed, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Uri shareUri = localDraggedImageUri(staged.file());
                    if (shareUri == null || !commitDockShare(target, null, shareUri, staged.file(), staged.mimeType())) {
                        deleteImageDragFile(staged.file());
                    }
                });
            });
            return true;
        } catch (RuntimeException failure) {
            if (permissions != null) permissions.release();
            return false;
        }
    }

    private void dismissWorkspaceDockApp(LauncherApp app) {
        if (app == null || !isWorkspaceDockActive() || exitOneStepPending
                || hyperDragDropSessionActive || nativeContentDragActive || workspaceTaskHandoffPending
                || isWindowSwitchInputGated() || isCrossAppRouteUiBusy() || !workspaceDockApps.contains(app)) return;
        String key = app.instanceKey();
        if (!workspaceDockOptions.forceStop()) {
            if (hiddenDockAppsThisSession.add(key)) {
                refreshWorkspaceDockApps(true);
                updateWorkspaceDock();
                WorkspaceDiagnostics.info("dock_dismiss_ui", "action=hide_this_session hiddenCount="
                        + hiddenDockAppsThisSession.size());
            }
            return;
        }
        WorkspaceTaskClient client = workspaceTaskClient;
        if (app.isHomeEntry() || client == null || !dockDismissalsInFlight.add(key)) return;
        int slot = findSlot(app);
        int shelvedId = settingsStore.shelvedTaskId(key);
        int preferredId = slot >= 0 && embeddedHosts[slot] instanceof WorkspaceTaskHost host && host.hasTask()
                ? host.taskId() : shelvedId;
        int generation = runningTaskMonitorGeneration;
        List<LauncherApp> apps = new ArrayList<>(launcherApps);
        try {
            runningTaskExecutor.execute(() -> {
                int removedTaskId = client.dismissDockTask(app, preferredId, true);
                if (removedTaskId >= 0) {
                    recentlyRemovedDockTasks.put(removedTaskId, SystemClock.uptimeMillis() + 10_000L);
                }
                Set<String> updated = queryTaskBackedAppInstances(client, apps, snapshotRemovedDockTasks());
                mainHandler.post(() -> {
                    dockDismissalsInFlight.remove(key);
                    if (activityDestroyed) return;
                    if (removedTaskId >= 0) {
                        settingsStore.removeShelvedTask(key, shelvedId);
                    } else {
                        Toast.makeText(this, R.string.workspace_dock_dismiss_failed, Toast.LENGTH_SHORT).show();
                    }
                    if (runningTaskMonitoringActive && generation == runningTaskMonitorGeneration
                            && workspaceTaskClient == client && isWorkspaceDockActive()) {
                        if (!applyRunningTaskSnapshot(updated) && removedTaskId >= 0) updateShortcutAppStatuses();
                        WorkspaceDiagnostics.info("dock_dismiss_ui", "task=" + removedTaskId + " snapshot="
                                + (updated == null ? "unavailable" : updated.contains(key) ? "other_task" : "cleared")
                                + " icon=" + isShortcutRunning(app));
                    }
                    requestRunningTaskStatusRefresh();
                });
            });
        } catch (RuntimeException failure) {
            dockDismissalsInFlight.remove(key);
            Toast.makeText(this, R.string.workspace_dock_dismiss_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void reloadMainApp() {
        int slot = activeMainSlot;
        if (activityDestroyed || suppressEmbeddedStarts || exitOneStepPending
                || isWindowSwitchInputGated() || isCrossAppRouteUiBusy()
                || slot < 0 || slot >= windowCapacity || embeddedSlotClosing[slot]
                || SystemClock.uptimeMillis() < mainAppReloadAvailableAtUptime
                || isInternalSettingsSlot(slot)) {
            return;
        }
        LauncherApp app = windowApps[slot];
        EmbeddedAppHost host = embeddedHosts[slot];
        OneStepWindowView windowView = windowViews[slot];
        if (app == null || host == null || windowView == null) {
            return;
        }
        embeddedSyncGenerations[slot]++;
        boolean accepted;
        try {
            if (host instanceof RootVirtualDisplayHost) {
                accepted = ((RootVirtualDisplayHost) host).reload(app);
            } else {
                host.refreshContainerSize(true);
                accepted = host.restart(app);
                if (accepted) {
                    windowView.setLiveAppVisible(true);
                }
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Reload main app failed: slot=" + slot
                    + ", app=" + app.packageName, e);
            accepted = false;
        }
        if (!accepted) {
            Toast.makeText(this, "重载失败，请稍后重试", Toast.LENGTH_SHORT).show();
            return;
        }
        Log.i(TAG, "Reload main app requested: slot=" + slot
                + ", app=" + app.packageName + ", user=" + app.userId());
        mainAppReloadAvailableAtUptime = SystemClock.uptimeMillis() + 800L;
    }

    private TextView createTopNavControl(String symbol, float sizeDp, String description) {
        TextView control = new TextView(this);
        control.setText(symbol);
        control.setGravity(Gravity.CENTER);
        control.setTextColor(0xd9ffffff);
        control.setTypeface(Typeface.DEFAULT_BOLD);
        control.setContentDescription(description);
        control.setShadowLayer(dp(1), 0, dp(1), 0x33000000);
        setDpTextSize(control, sizeDp);
        return control;
    }

    private void scrollTopAppStripPage(int visualDirection) {
        RecyclerView scrollView = topAppStripScrollView;
        if (scrollView == null || scrollView.getWidth() <= 0) {
            return;
        }
        scrollView.smoothScrollBy(visualDirection * scrollView.getWidth(), 0);
    }

    private void initMediaMonitoring() {
        topPanelController.startMediaMonitoring();
    }

    private void initAmapNavigationMonitoring() {
        topPanelController.startNavigationMonitoring();
    }

    private void resumeMediaMonitoring() {
        topPanelController.resume();
    }

    private void pauseMediaMonitoring() {
        if (topPanelController != null) {
            topPanelController.pause();
        }
    }

    private void refreshTopStatusComponents() {
        topPanelController.refreshTopStatusComponents();
    }

    private void initializeEmbeddedBridgeState() {
        embeddedStartEpochStore = new EmbeddedStartEpochStore(this);
        embeddedStartEpoch = embeddedStartEpochStore.beginSession();
    }

    private void refreshActiveMediaController() {
        topPanelController.refreshActiveMediaController();
    }

    private void updateMediaUi() {
        topPanelController.updateMediaUi();
    }

    private boolean hidePlaylistPanel() {
        return topPanelController.hidePlaylistPanel();
    }

    private void updatePlaylistPanel() {
        topPanelController.updatePlaylistPanel();
    }

    private View createTopAppStrip() {
        FrameLayout stripRoot = new FrameLayout(this);
        topAppStripRoot = stripRoot;
        stripRoot.setBackgroundColor(Color.TRANSPARENT);
        stripRoot.setClipChildren(true);
        stripRoot.setClipToPadding(true);

        RecyclerView scrollView = new RecyclerView(this);
        topAppStripScrollView = scrollView;
        scrollView.setHorizontalScrollBarEnabled(false);
        scrollView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scrollView.setLayoutManager(new LinearLayoutManager(this, RecyclerView.HORIZONTAL, false));
        scrollView.setHasFixedSize(true);
        scrollView.setItemViewCacheSize(2);
        scrollView.setPadding(dp(getTopAppStripSidePaddingDp()), dp(getTopAppStripVerticalPaddingDp()),
                dp(getTopAppStripSidePaddingDp()), dp(getTopAppStripVerticalPaddingDp()));
        DefaultItemAnimator itemAnimator = new DefaultItemAnimator();
        itemAnimator.setSupportsChangeAnimations(false);
        itemAnimator.setMoveDuration(TOP_APP_REORDER_ANIMATION_MS);
        scrollView.setItemAnimator(itemAnimator);
        stripRoot.addView(scrollView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(getTopAppStripHeightDp()), Gravity.TOP));

        int iconSizeDp = getTopAppIconSizeDp();
        topAppStripAdapter = new TopAppStripAdapter(iconSizeDp,
                dp(getTopAppStripCellWidthDp(iconSizeDp)), new TopAppStripAdapter.Callbacks() {
                    @Override
                    public void bind(AppShortcutView shortcut, LauncherApp app) {
                        shortcut.setOnClickListener(v -> addOrFocusApp(app));
                        installPressDragGesture(shortcut, app);
                        updateShortcutAppStatus(shortcut);
                    }

                    @Override
                    public void attached(AppShortcutView shortcut) {
                        if (!shortcutViews.contains(shortcut)) {
                            shortcutViews.add(shortcut);
                        }
                        updateShortcutAppStatus(shortcut);
                    }

                    @Override
                    public void detached(AppShortcutView shortcut) {
                        shortcutViews.remove(shortcut);
                        if (hoveredContentDropIcon == shortcut) {
                            setContentDropHoverIcon(null);
                        }
                    }
                });
        scrollView.setAdapter(topAppStripAdapter);
        topAppStripAdapter.submitApps(getDisplayedTopAppStripApps());

        imageDragShareTargetScrollView = createImageDragShareTargetStrip();
        imageDragShareTargetScrollView.setVisibility(View.INVISIBLE);
        int configuredHeight = dp(getTopAppStripHeightDp());
        imageDragShareTargetScrollView.setTranslationY(-configuredHeight);
        stripRoot.addView(imageDragShareTargetScrollView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, configuredHeight, Gravity.TOP));
        imageDragShareTargetsVisible = false;
        imageDragShareAnimationGeneration++;
        registerHyperDragDropBridge();

        View bottomLine = new View(this);
        bottomLine.setBackgroundColor(Color.BLACK);
        FrameLayout.LayoutParams lineLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(2), Gravity.BOTTOM);
        stripRoot.addView(bottomLine, lineLp);
        return stripRoot;
    }

    private List<LauncherApp> getDisplayedTopAppStripApps() {
        return prioritizeTopAppStrip().forTopStrip(isWorkspaceDockActive());
    }

    private record TopAppOrder(List<LauncherApp> apps, int runningCount) {
        List<LauncherApp> forTopStrip(boolean dockActive) {
            return dockActive ? apps.subList(runningCount, apps.size()) : apps;
        }
    }

    private TopAppOrder prioritizeTopAppStrip() {
        List<String> configuredOrder = new ArrayList<>(topAppStripApps.size());
        Map<String, LauncherApp> appsByKey = new HashMap<>();
        for (LauncherApp app : topAppStripApps) {
            String key = app.instanceKey();
            configuredOrder.add(key);
            appsByKey.put(key, app);
        }
        List<String> baseOrder = orderTopAppKeysForStrip(configuredOrder);
        List<LauncherApp> runningOrder = new ArrayList<>();
        List<LauncherApp> pinnedOrder = new ArrayList<>();
        List<LauncherApp> restOrder = new ArrayList<>();
        for (String key : baseOrder) {
            LauncherApp app = appsByKey.get(key);
            if (app == null) continue;
            if (isShortcutRunning(app)) {
                runningOrder.add(app);
            } else if (topAppPinnedInstanceKeys.contains(key)) {
                pinnedOrder.add(app);
            } else {
                restOrder.add(app);
            }
        }
        int runningCount = runningOrder.size();
        runningOrder.addAll(pinnedOrder);
        runningOrder.addAll(restOrder);
        return new TopAppOrder(runningOrder, runningCount);
    }

    private HorizontalScrollView createImageDragShareTargetStrip() {
        HorizontalScrollView scrollView = new HorizontalScrollView(this);
        scrollView.setHorizontalScrollBarEnabled(false);
        scrollView.setOverScrollMode(View.OVER_SCROLL_NEVER);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(getTopAppStripSidePaddingDp()),
                dp(getTopAppStripVerticalPaddingDp()),
                dp(getTopAppStripSidePaddingDp()),
                dp(getTopAppStripVerticalPaddingDp()));
        row.setBackgroundColor(Color.TRANSPARENT);
        imageDragShareTargetRow = row;
        scrollView.addView(row, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setHoveredTransferStation(null);
        TextView station = new TextView(this);
        station.setText(R.string.topbar_clipboard);
        station.setTextColor(0xffffffff);
        station.setTextSize(12f);
        station.setSingleLine(true);
        station.setGravity(Gravity.CENTER);
        station.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_transfer_station, 0, 0, 0);
        station.setCompoundDrawablePadding(dp(6));
        station.setPadding(dp(12), 0, dp(12), 0);
        station.setBackground(makeRoundedBackground(0x265ed2bf, dp(10)));
        station.setVisibility(View.GONE);
        transferStationShareTarget = station;
        row.addView(station, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

        int iconSizeDp = getTopAppIconSizeDp();
        int cellWidthDp = getTopAppStripCellWidthDp(iconSizeDp);
        
        hyperDragBuiltInViews.clear();
        for (int index = 0; index < HYPERDRAG_BUILTIN_COUNT; index++) {
            AppShortcutView shortcut = new AppShortcutView(
                    this, false, iconSizeDp, 0);
            shortcut.setStatusIndicatorEnabled(false);
            shortcut.setFocusable(false);
            shortcut.setClickable(false);
            shortcut.setVisibility(View.GONE);
            row.addView(shortcut, new LinearLayout.LayoutParams(
                    dp(cellWidthDp),
                    ViewGroup.LayoutParams.MATCH_PARENT));
            hyperDragBuiltInViews.add(shortcut);
        }
        imageDragShareEntries = buildImageDragShareEntries();
        imageDragShareTargetViews = new View[imageDragShareEntries.size()];
        imageDragShareTargetEnabled = new boolean[imageDragShareEntries.size()];
        for (int index = 0; index < imageDragShareEntries.size(); index++) {
            ImageDragShareEntry entry = imageDragShareEntries.get(index);
            ImageDragShareTarget target = entry.target;
            AppShortcutView shortcut = new AppShortcutView(
                    this, false, iconSizeDp, 0);
            shortcut.setStatusIndicatorEnabled(false);
            Drawable icon = getDrawable(imageDragShareTargetDrawable(target));
            if (entry.app != null && !entry.app.isCurrentUser()
                    && launcherAppRepository != null) {
                icon = launcherAppRepository.addCloneBadge(icon);
            }
            shortcut.bindIcon(icon,
                    imageDragShareTargetDescription(target));
            shortcut.setFocusable(false);
            shortcut.setClickable(false);
            row.addView(shortcut, new LinearLayout.LayoutParams(
                    dp(cellWidthDp),
                    ViewGroup.LayoutParams.MATCH_PARENT));
            imageDragShareTargetViews[index] = shortcut;
            imageDragShareTargetEnabled[index] = false;
        }
        
        imageDragNativeTargetViews.clear();
        for (int index = 0; index < NATIVE_SHARE_TARGET_POOL; index++) {
            AppShortcutView shortcut = new AppShortcutView(
                    this, false, iconSizeDp, 0);
            shortcut.setStatusIndicatorEnabled(false);
            shortcut.setFocusable(false);
            shortcut.setClickable(false);
            shortcut.setVisibility(View.GONE);
            row.addView(shortcut, new LinearLayout.LayoutParams(
                    dp(cellWidthDp),
                    ViewGroup.LayoutParams.MATCH_PARENT));
            imageDragNativeTargetViews.add(shortcut);
        }
        return scrollView;
    }

    private List<ImageDragShareEntry> buildImageDragShareEntries() {
        List<ImageDragShareEntry> entries = new ArrayList<>();
        for (ImageDragShareTarget target : ImageDragShareTarget.values()) {
            if (!target.usesAppInstance()) {
                if (isImageDragSharePackageInstalled(target.packageName())) {
                    entries.add(new ImageDragShareEntry(target, null));
                }
                continue;
            }
            List<LauncherApp> instances = imageDragShareInstances(target.packageName());
            for (LauncherApp app : instances) {
                entries.add(new ImageDragShareEntry(target, app));
            }
        }
        return applyShareTargetLayout(entries);
    }

    private static String shareTargetEntryKey(ImageDragShareEntry entry) {
        return entry.target.name() + ":"
                + (entry.app == null ? 0 : entry.app.userId());
    }

    private List<ImageDragShareEntry> applyShareTargetLayout(
            List<ImageDragShareEntry> entries) {
        List<String> savedOrder = settingsStore.loadShareTargetOrder();
        Set<String> pinned = settingsStore.loadShareTargetPinnedKeys();
        if (savedOrder.isEmpty() && pinned.isEmpty()) {
            return entries;
        }
        Map<String, ImageDragShareEntry> byKey = new LinkedHashMap<>();
        for (ImageDragShareEntry entry : entries) {
            byKey.putIfAbsent(shareTargetEntryKey(entry), entry);
        }
        Set<String> used = new HashSet<>();
        List<ImageDragShareEntry> pinnedEntries = new ArrayList<>();
        List<ImageDragShareEntry> unpinnedEntries = new ArrayList<>();
        for (String key : savedOrder) {
            ImageDragShareEntry entry = byKey.get(key);
            if (entry == null || !used.add(key)) {
                continue;
            }
            if (pinned.contains(key)) {
                pinnedEntries.add(entry);
            } else {
                unpinnedEntries.add(entry);
            }
        }
        List<ImageDragShareEntry> result = new ArrayList<>(entries.size());
        result.addAll(pinnedEntries);
        result.addAll(unpinnedEntries);
        for (ImageDragShareEntry entry : entries) {
            if (used.add(shareTargetEntryKey(entry))) {
                result.add(entry);
            }
        }
        return result;
    }

    private void saveShareTargetLayout(List<String> order, Set<String> pinnedKeys) {
        settingsStore.saveShareTargetOrder(order);
        settingsStore.saveShareTargetPinnedKeys(pinnedKeys);
        imageDragShareEntries = applyShareTargetLayout(buildImageDragShareEntries());
        rebuildImageDragShareTargetViews();
    }

    private void rebuildImageDragShareTargetViews() {
        LinearLayout row = imageDragShareTargetRow;
        HorizontalScrollView scrollView = imageDragShareTargetScrollView;
        if (row == null || scrollView == null) {
            return;
        }
        int iconSizeDp = getTopAppIconSizeDp();
        int cellWidthDp = getTopAppStripCellWidthDp(iconSizeDp);
        Set<View> keep = new HashSet<>(hyperDragBuiltInViews);
        keep.add(transferStationShareTarget);
        List<View> nativeViews = new ArrayList<>(imageDragNativeTargetViews);
        keep.addAll(nativeViews);
        for (int index = row.getChildCount() - 1; index >= 0; index--) {
            View child = row.getChildAt(index);
            if (!keep.contains(child)) {
                row.removeView(child);
            }
        }
        int firstNativeIndex = row.indexOfChild(nativeViews.isEmpty()
                ? null : nativeViews.get(0));
        imageDragShareTargetViews = new View[imageDragShareEntries.size()];
        imageDragShareTargetEnabled = new boolean[imageDragShareEntries.size()];
        int insertIndex = firstNativeIndex < 0 ? row.getChildCount() : firstNativeIndex;
        for (int index = 0; index < imageDragShareEntries.size(); index++) {
            ImageDragShareEntry entry = imageDragShareEntries.get(index);
            ImageDragShareTarget target = entry.target;
            AppShortcutView shortcut = new AppShortcutView(
                    this, false, iconSizeDp, 0);
            shortcut.setStatusIndicatorEnabled(false);
            Drawable icon = getDrawable(imageDragShareTargetDrawable(target));
            if (entry.app != null && !entry.app.isCurrentUser()
                    && launcherAppRepository != null) {
                icon = launcherAppRepository.addCloneBadge(icon);
            }
            shortcut.bindIcon(icon, imageDragShareTargetDescription(target));
            shortcut.setFocusable(false);
            shortcut.setClickable(false);
            row.addView(shortcut, insertIndex + index, new LinearLayout.LayoutParams(
                    dp(cellWidthDp),
                    ViewGroup.LayoutParams.MATCH_PARENT));
            imageDragShareTargetViews[index] = shortcut;
            imageDragShareTargetEnabled[index] = false;
        }
    }

    private List<SettingsPanelController.ShareTargetEntry> loadShareTargetEntries() {
        List<SettingsPanelController.ShareTargetEntry> result = new ArrayList<>();
        Set<String> pinned = settingsStore.loadShareTargetPinnedKeys();
        for (ImageDragShareEntry entry : imageDragShareEntries) {
            String key = shareTargetEntryKey(entry);
            String label = imageDragShareTargetDescription(entry.target);
            if (entry.app != null && !entry.app.isCurrentUser()) {
                label = label + "（分身）";
            }
            Drawable icon = getDrawable(imageDragShareTargetDrawable(entry.target));
            if (entry.app != null && !entry.app.isCurrentUser()
                    && launcherAppRepository != null) {
                icon = launcherAppRepository.addCloneBadge(icon);
            }
            boolean available = resolveImageDragShareActivity(
                    entry.target, "image/*") != null;
            result.add(new SettingsPanelController.ShareTargetEntry(
                    key, label, icon, pinned.contains(key), available));
        }
        
        for (String mime : new String[]{"image/*", "text/plain"}) {
            for (NativeShareTarget target : queryNativeShareTargets(mime)) {
                String key = "native:" + target.packageName;
                boolean seen = false;
                for (SettingsPanelController.ShareTargetEntry added : result) {
                    if (added.key.equals(key)) {
                        seen = true;
                        break;
                    }
                }
                if (seen) {
                    continue;
                }
                result.add(new SettingsPanelController.ShareTargetEntry(
                        key,
                        target.label == null ? target.packageName : target.label.toString(),
                        target.icon,
                        pinned.contains(key),
                        true));
            }
        }
        return result;
    }

    private boolean isImageDragSharePackageInstalled(String packageName) {
        if (TextUtils.isEmpty(packageName)) {
            return false;
        }
        try {
            getPackageManager().getApplicationInfo(
                    packageName, PackageManager.MATCH_DISABLED_COMPONENTS);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private List<LauncherApp> imageDragShareInstances(String packageName) {
        List<LauncherApp> candidates = new ArrayList<>();
        if (launcherAppRepository != null) {
            try {
                candidates.addAll(launcherAppRepository.loadLauncherAppsForPackage(packageName));
            } catch (RuntimeException e) {
                Log.w(TAG, "Cannot enumerate share target instances: " + packageName, e);
            }
        }
        if (candidates.isEmpty()) {
            LauncherApp current = createLauncherAppForPackage(packageName);
            if (current != null) {
                candidates.add(current);
            }
        }
        List<LauncherApp> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (LauncherApp candidate : candidates) {
            if (candidate != null && seen.add(String.valueOf(candidate.userId()))) {
                result.add(candidate);
            }
        }
        result.sort((left, right) -> {
            if (left.isCurrentUser() != right.isCurrentUser()) {
                return left.isCurrentUser() ? -1 : 1;
            }
            return Integer.compare(left.userId(), right.userId());
        });
        return result;
    }

    private int imageDragShareTargetDrawable(ImageDragShareTarget target) {
        switch (target) {
            case WECHAT_TIMELINE:
                return R.drawable.drag_share_wechat_timeline;
            case WECHAT_FAVORITE:
                return R.drawable.drag_share_wechat_favorite;
            case QQ_FAVORITE:
                return R.drawable.drag_share_qq_favorite;
            case QQ_COMPUTER:
                return R.drawable.drag_share_qq_computer;
            case BLUETOOTH:
                return R.drawable.drag_share_bluetooth;
            case PRINT:
                return R.drawable.drag_share_print;
            case ALIPAY:
                return R.drawable.drag_share_alipay;
            case DOUYIN:
                return R.drawable.drag_share_douyin;
            case JD:
                return R.drawable.drag_share_jd;
            case EMAIL:
                return R.drawable.drag_share_email;
            case NOTES:
                return R.drawable.drag_share_notes;
            case SCANNER:
            default:
                return R.drawable.drag_share_scanner;
        }
    }

    private String imageDragShareTargetDescription(ImageDragShareTarget target) {
        switch (target) {
            case WECHAT_TIMELINE:
                return "分享到朋友圈";
            case WECHAT_FAVORITE:
                return "添加到微信收藏";
            case QQ_FAVORITE:
                return "保存到QQ收藏";
            case QQ_COMPUTER:
                return "发送到QQ我的电脑";
            case BLUETOOTH:
                return "蓝牙发送";
            case PRINT:
                return "打印";
            case ALIPAY:
                return "支付宝";
            case DOUYIN:
                return "抖音";
            case JD:
                return "京东";
            case EMAIL:
                return "电子邮件";
            case NOTES:
                return "笔记";
            case SCANNER:
            default:
                return "扫一扫";
        }
    }

    private void showImageDragShareTargets(String mimeType, String nativeMimeType) {
        if (activityDestroyed || topAppStripRoot == null || topAppStripScrollView == null
                || imageDragShareTargetScrollView == null) {
            return;
        }
        transferStationDropAnimating = false;
        if (!hyperDragDropSessionActive) hideHyperDragTargets();
        if (nativeContentDragActive && multiWindowMode && transferStationTarget() == transferStationShareTarget) {
            imageDragShareTargetScrollView.scrollTo(0, 0);
        }
        cancelDragShareTargetQuery();
        int generation = ++imageDragShareAnimationGeneration;
        String resolvedMime = TextUtils.isEmpty(mimeType) ? "image/*" : mimeType;
        Set<String> pinnedShareKeys = settingsStore.loadShareTargetPinnedKeys();
        List<String> savedOrder = settingsStore.loadShareTargetOrder();
        List<ImageDragShareEntry> entries = imageDragShareEntries;
        setHoveredImageDragShareTarget(-1);
        setHoveredNativeShareTarget(-1);
        bindSpecialShareTargets(entries, new boolean[entries.size()], pinnedShareKeys);
        bindNativeShareTargets(Collections.emptyList(), savedOrder, pinnedShareKeys);

        int stripHeight = getTopAppStripHeight();
        imageDragShareTargetsVisible = true;
        startTransferStationCue();
        imageDragShareTargetScrollView.animate().cancel();
        topAppStripScrollView.animate().cancel();
        imageDragShareTargetScrollView.setVisibility(View.VISIBLE);
        imageDragShareTargetScrollView.setTranslationY(-stripHeight);
        topAppStripScrollView.setTranslationY(0f);
        imageDragShareTargetScrollView.animate()
                .translationY(0f)
                .setDuration(IMAGE_DRAG_SHARE_ANIMATION_MS)
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .start();
        topAppStripScrollView.animate()
                .translationY(stripHeight)
                .setDuration(IMAGE_DRAG_SHARE_ANIMATION_MS)
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .start();

        dragShareTargetQuery = dragShareTargetExecutor.submit(() -> {
            boolean[] available = new boolean[entries.size()];
            for (int index = 0; index < entries.size(); index++) {
                if (Thread.currentThread().isInterrupted()) return;
                ImageDragShareEntry entry = entries.get(index);
                available[index] = (!entry.target.usesAppInstance() || entry.app != null)
                        && resolveImageDragShareActivity(entry.target, resolvedMime) != null;
            }
            mainHandler.post(() -> {
                if (isCurrentDragShareTargetQuery(generation) && imageDragShareEntries == entries) {
                    bindSpecialShareTargets(entries, available, pinnedShareKeys);
                }
            });
            List<NativeShareTarget> discovered = TextUtils.isEmpty(nativeMimeType)
                    ? Collections.emptyList() : queryNativeShareTargets(nativeMimeType);
            mainHandler.post(() -> {
                if (!isCurrentDragShareTargetQuery(generation)) return;
                dragShareTargetQuery = null;
                bindNativeShareTargets(discovered, savedOrder, pinnedShareKeys);
            });
        });
    }

    private boolean isCurrentDragShareTargetQuery(int generation) {
        return !activityDestroyed && imageDragShareTargetsVisible
                && generation == imageDragShareAnimationGeneration;
    }

    private void bindSpecialShareTargets(List<ImageDragShareEntry> entries, boolean[] available,
            Set<String> pinnedShareKeys) {
        imageDragShareTargetEnabled = available;
        for (int index = 0; index < entries.size(); index++) {
            View targetView = imageDragShareTargetViews[index];
            if (targetView == null) continue;
            targetView.setVisibility(available[index] ? View.VISIBLE : View.GONE);
            targetView.setAlpha(available[index] ? 1f : 0.28f);
            if (targetView instanceof AppShortcutView shortcut) {
                shortcut.setPinned(pinnedShareKeys.contains(shareTargetEntryKey(entries.get(index))));
            }
        }
    }

    private void cancelDragShareTargetQuery() {
        if (dragShareTargetQuery != null) {
            dragShareTargetQuery.cancel(true);
            dragShareTargetQuery = null;
        }
    }

    private void hideImageDragShareTargets() {
        transferStationDropAnimating = false;
        hideHyperDragTargets();
        cancelDragShareTargetQuery();
        if (topAppStripScrollView == null || imageDragShareTargetScrollView == null) {
            return;
        }
        int stripHeight = getTopAppStripHeight();
        int generation = ++imageDragShareAnimationGeneration;
        boolean animate = imageDragShareTargetsVisible;
        imageDragShareTargetsVisible = false;
        setHoveredImageDragShareTarget(-1);
        imageDragShareTargetScrollView.animate().cancel();
        topAppStripScrollView.animate().cancel();
        if (!animate) {
            imageDragShareTargetScrollView.setTranslationY(-stripHeight);
            imageDragShareTargetScrollView.setVisibility(View.INVISIBLE);
            topAppStripScrollView.setTranslationY(0f);
            return;
        }
        imageDragShareTargetScrollView.animate()
                .translationY(-stripHeight)
                .setDuration(IMAGE_DRAG_SHARE_ANIMATION_MS)
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .withEndAction(() -> {
                    if (generation == imageDragShareAnimationGeneration
                            && !imageDragShareTargetsVisible) {
                        imageDragShareTargetScrollView.setVisibility(View.INVISIBLE);
                    }
                })
                .start();
        topAppStripScrollView.animate()
                .translationY(0f)
                .setDuration(IMAGE_DRAG_SHARE_ANIMATION_MS)
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .start();
        mainHandler.postDelayed(() -> finishHidingImageDragShareTargets(generation),
                IMAGE_DRAG_SHARE_ANIMATION_MS + 32L);
    }

    private void finishHidingImageDragShareTargets(int generation) {
        if (generation != imageDragShareAnimationGeneration
                || imageDragShareTargetsVisible
                || imageDragShareTargetScrollView == null
                || topAppStripScrollView == null) {
            return;
        }
        imageDragShareTargetScrollView.setVisibility(View.INVISIBLE);
        imageDragShareTargetScrollView.setTranslationY(-getTopAppStripHeight());
        topAppStripScrollView.setTranslationY(0f);
    }

    

    private void registerHyperDragDropBridge() {
        if (hyperDragDropHost != null) {
            return;
        }
        hyperDragDropHost = new HyperDragDropBridge.Host() {
            @Override
            public boolean isWorkspacePoint(float x, float y) {
                if (!canStartHyperDragDropSession()) return false;
                for (EmbeddedAppHost host : embeddedHosts) {
                    if (host instanceof WorkspaceTaskHost task && task.containsScreenPoint(x, y)) return true;
                }
                return false;
            }

            @Override
            public boolean onHyperDragStarted(String mimeType, boolean image,
                    boolean textDirectToSlot) {
                return startHyperDragDropSession(mimeType, image, textDirectToSlot);
            }

            @Override
            public void onHyperDragMoved(float x, float y) {
                updateHyperDragDropHover(x, y);
            }

            @Override
            public boolean handlesDockDrag(float x, float y) {
                return hyperDragDropSessionActive && (dockDragVisited || dockDropTarget(x, y) != null);
            }

            @Override
            public HyperDragDropBridge.DockImageDrop prepareDockImageDrop(float x, float y) {
                LauncherApp target = dockDropTarget(x, y);
                if (!hyperDragDropSessionActive || target == null) return null;
                keepDockDragSelection();
                final int epoch = ++dockShareEpoch;
                return (uri, file, mime) -> {
                    if (epoch == dockShareEpoch && uri != null && isWorkspaceDockActive()
                            && !activityDestroyed) commitDockShare(target, null, uri, file, mime);
                };
            }

            @Override
            public int shareControlsBottomOnScreen() {
                return imageDragShareControlsBottomOnScreen();
            }

            @Override
            public boolean transferStationAt(float x, float y, Rect destination) {
                View hit = findTransferStationDropTarget(x, y);
                if (hit == null) return false;
                if (destination != null) destination.set(transferStationHitRect);
                return true;
            }

            @Override
            public void onHyperDragEnded(boolean transferredToStation) {
                endHyperDragDropSession(transferredToStation);
            }

            @Override
            public void onTransferStationAnimationFinished() {
                if (transferStationDropAnimating) hideImageDragShareTargets();
            }

            @Override
            public HyperDragDropBridge.Outcome onHyperDragDropped(float x, float y,
                    String text, Uri stagedImageUri, File stagedImageFile,
                    String imageMime, boolean textDirectToSlot) {
                return dispatchHyperDragDrop(x, y, text, stagedImageUri,
                        stagedImageFile, imageMime, textDirectToSlot);
            }
        };
        HyperDragDropBridge.register(hyperDragDropHost);
    }

    private boolean canStartHyperDragDropSession() {
        return !activityDestroyed && multiWindowMode && !exitOneStepPending
                && !workspaceBackgroundReturnPending && !nativeContentDragActive
                && topAppStripRoot != null && topAppStripScrollView != null
                && imageDragShareTargetScrollView != null;
    }

    private boolean startHyperDragDropSession(String mimeType, boolean image,
            boolean textDirectToSlot) {
        if (!canStartHyperDragDropSession()) return false;
        finishDockDragHover();
        hyperDragDropSessionActive = true;
        hyperDragDropImage = image;
        hyperDragTextDirectToSlot = textDirectToSlot;
        hyperDragDropMime = image
                ? (TextUtils.isEmpty(mimeType) ? "image/png" : mimeType)
                : "text/plain";
        setHoveredTransferStation(null);
        if (transferStationTarget() == transferStationShareTarget) {
            imageDragShareTargetScrollView.scrollTo(0, 0);
        }
        applyHyperDragBuiltInTargets(image);
        showImageDragShareTargets(hyperDragDropMime, hyperDragDropMime);
        return true;
    }

    private void applyHyperDragBuiltInTargets(boolean image) {
        String[] labels = image
                ? new String[]{"保存到本地", "复制图片"}
                : new String[]{"文本分词", "复制文本"};
        int[] icons = image
                ? new int[]{R.drawable.ic_download, R.drawable.ic_copy}
                : new int[]{R.drawable.ic_text_segment, R.drawable.ic_copy};
        for (int index = 0; index < hyperDragBuiltInViews.size(); index++) {
            AppShortcutView view = hyperDragBuiltInViews.get(index);
            if (index >= labels.length) {
                view.setVisibility(View.GONE);
                continue;
            }
            hyperDragBuiltInLabels[index] = labels[index];
            view.bindIcon(getDrawable(icons[index]), labels[index]);
            view.setVisibility(View.VISIBLE);
            view.setAlpha(1f);
            view.setScaleX(1f);
            view.setScaleY(1f);
        }
        hoveredHyperDragBuiltInIndex = -1;
    }

    private void updateHyperDragDropHover(float rawX, float rawY) {
        if (!hyperDragDropSessionActive || activityDestroyed) {
            return;
        }
        updateDockDragHover(rawX, rawY);
        View station = dockDragVisited ? null : findTransferStationDropTarget(rawX, rawY);
        setHoveredTransferStation(station);
        if (dockDragVisited || station != null) {
            setHoveredHyperDragBuiltIn(-1);
            setHoveredImageDragShareTarget(-1);
            setHoveredNativeShareTarget(-1);
            setHyperDragDropHoveredSlot(-1);
            return;
        }
        int builtin = findHyperDragBuiltInTarget(rawX, rawY);
        if (builtin >= 0) {
            
            
            setHoveredImageDragShareTarget(-1);
            setHoveredNativeShareTarget(-1);
            setHyperDragDropHoveredSlot(-1);
            setHoveredHyperDragBuiltIn(builtin);
            return;
        }
        setHoveredHyperDragBuiltIn(-1);
        boolean hoveringShare = updateShareTargetHover(rawX, rawY);
        
        
        int slot = hoveringShare
                || (!hyperDragDropImage && !hyperDragTextDirectToSlot)
                ? -1 : findSlotForNativeContentDrop(rawX, rawY);
        setHyperDragDropHoveredSlot(slot);
    }

    private View transferStationTarget() {
        View entry = topPanelController == null ? null : topPanelController.visibleTransferStationEntry();
        if (transferStationShareTarget != null) {
            int visibility = entry == null ? View.VISIBLE : View.GONE;
            if (transferStationShareTarget.getVisibility() != visibility) {
                transferStationShareTarget.setVisibility(visibility);
            }
        }
        return entry == null ? transferStationShareTarget : entry;
    }

    private View findTransferStationDropTarget(float x, float y) {
        if (!canTargetTransferStation()
                || !Float.isFinite(x) || !Float.isFinite(y) || x < 0f || y < 0f) return null;
        View station = transferStationTarget();
        if (station == null || !station.isShown() || !station.getGlobalVisibleRect(transferStationHitRect)) return null;
        station.getRootView().getLocationOnScreen(imageDragShareLocation);
        transferStationHitRect.offset(imageDragShareLocation[0], imageDragShareLocation[1]);
        return transferStationHitRect.contains((int) x, (int) y) ? station : null;
    }

    private boolean canTargetTransferStation() {
        return (hyperDragDropSessionActive || nativeContentDragActive) && multiWindowMode && !pipActive
                && !activityDestroyed && !exitOneStepPending && !workspaceBackgroundReturnPending;
    }

    private void startTransferStationCue() {
        if (!canTargetTransferStation() || workspace == null) return;
        ViewTreeObserver observer = workspace.getViewTreeObserver();
        if (observer.isAlive()) {
            observer.removeOnPreDrawListener(transferStationCueObserver);
            observer.addOnPreDrawListener(transferStationCueObserver);
        }
        updateTransferStationCue();
    }

    private void updateTransferStationCue() {
        View target = canTargetTransferStation() ? transferStationTarget() : null;
        if (target != null && (!target.isShown() || !target.getGlobalVisibleRect(transferStationCueBounds))) target = null;
        if (target == transferStationCue) return;
        if (transferStationCue != null) transferStationCue.setForeground(transferStationOriginalForeground);
        transferStationCue = target;
        transferStationOriginalForeground = target == null ? null : target.getForeground();
        if (hoveredTransferStation != target) hoveredTransferStation = null;
        if (topPanelController != null) {
            topPanelController.setTransferStationDropCue(target != null && target != transferStationShareTarget);
        }
        WorkspaceDiagnostics.info("transfer_cue", "stage=target_changed route="
                + (hyperDragDropSessionActive ? "hyperdrag" : "native")
                + " target=" + (target == null ? "none" : target == transferStationShareTarget ? "fallback" : "top_bar")
                + " bounds=" + (target == null ? "none" : transferStationCueBounds.toShortString()));
        applyTransferStationCue();
    }

    private void clearTransferStationCue() {
        if (workspace != null && workspace.getViewTreeObserver().isAlive()) {
            workspace.getViewTreeObserver().removeOnPreDrawListener(transferStationCueObserver);
        }
        if (transferStationCue != null) transferStationCue.setForeground(transferStationOriginalForeground);
        transferStationCue = null;
        transferStationOriginalForeground = null;
        hoveredTransferStation = null;
        if (topPanelController != null) topPanelController.setTransferStationDropCue(false);
    }

    private void applyTransferStationCue() {
        if (transferStationCue == null) return;
        boolean hit = transferStationCue == hoveredTransferStation;
        transferStationCue.setForeground(makePanelBackground(
                hit ? 0x385ed2bf : 0x125ed2bf, hit ? 0xffa9fff0 : 0xff67d9c6, dp(10)));
    }

    private void setHoveredTransferStation(View station) {
        if (station != null && station != transferStationCue) updateTransferStationCue();
        if (station != null && station != transferStationCue) station = null;
        if (hoveredTransferStation == station) return;
        hoveredTransferStation = station;
        applyTransferStationCue();
        if (station != null) performHoverHaptic(station);
    }

    private int findHyperDragBuiltInTarget(float rawX, float rawY) {
        for (int index = 0; index < hyperDragBuiltInViews.size(); index++) {
            AppShortcutView view = hyperDragBuiltInViews.get(index);
            if (view.getVisibility() != View.VISIBLE || !view.isShown()
                    || !view.getGlobalVisibleRect(hyperDragBuiltInHitRect)) {
                continue;
            }
            if (hyperDragBuiltInHitRect.contains(Math.round(rawX), Math.round(rawY))) {
                return index;
            }
        }
        return -1;
    }

    private void setHoveredHyperDragBuiltIn(int targetIndex) {
        int previous = hoveredHyperDragBuiltInIndex;
        if (targetIndex == previous) {
            return;
        }
        hoveredHyperDragBuiltInIndex = targetIndex;
        for (int index = 0; index < hyperDragBuiltInViews.size(); index++) {
            AppShortcutView view = hyperDragBuiltInViews.get(index);
            if (view == null) {
                continue;
            }
            boolean hovered = index == targetIndex;
            view.animate().cancel();
            view.animate()
                    .scaleX(hovered ? 1.1f : 1f)
                    .scaleY(hovered ? 1.1f : 1f)
                    .setDuration(100L)
                    .start();
        }
        if (targetIndex >= 0 && targetIndex < hyperDragBuiltInViews.size()) {
            performHoverHaptic(hyperDragBuiltInViews.get(targetIndex));
            showCapsuleNearAnchor(hyperDragBuiltInViews.get(targetIndex),
                    hyperDragBuiltInLabels[targetIndex], true);
        } else {
            hideImageDragShareCapsule();
        }
    }

    private void setHyperDragDropHoveredSlot(int slot) {
        if (slot >= 0 && isMainPaneSlot(slot)) {
            slot = -1;
        }
        if (slot == hoveredHyperDragDropSlot) {
            return;
        }
        OneStepWindowView previous = hoveredHyperDragDropSlot >= 0
                && hoveredHyperDragDropSlot < windowCapacity
                ? windowViews[hoveredHyperDragDropSlot] : null;
        if (previous != null) {
            previous.setDropHovered(false);
        }
        hoveredHyperDragDropSlot = slot;
        OneStepWindowView target = slot >= 0 && slot < windowCapacity
                ? windowViews[slot] : null;
        if (target != null) {
            target.setDropHovered(true);
            setHoveredNativeDropSlot(slot);
        } else {
            setHoveredNativeDropSlot(-1);
        }
    }

    private void endHyperDragDropSession() {
        endHyperDragDropSession(false);
    }

    private void endHyperDragDropSession(boolean transferredToStation) {
        hyperDragDropSessionActive = false;
        finishDockDragHover();
        setHoveredHyperDragBuiltIn(-1);
        
        hideImageDragShareCapsule();
        setHyperDragDropHoveredSlot(-1);
        transferStationDropAnimating = transferredToStation;
        if (!transferredToStation) hideImageDragShareTargets();
    }

    private void hideHyperDragTargets() {
        for (AppShortcutView view : hyperDragBuiltInViews) {
            if (view != null) {
                view.setVisibility(View.GONE);
            }
        }
        clearTransferStationCue();
        if (transferStationShareTarget != null) transferStationShareTarget.setVisibility(View.GONE);
    }

    private HyperDragDropBridge.Outcome dispatchHyperDragDrop(float rawX, float rawY,
            String text, Uri stagedImageUri, File stagedImageFile, String imageMime,
            boolean textDirectToSlot) {
        if (!hyperDragDropSessionActive || !canStartHyperDragDropSession()) {
            return HyperDragDropBridge.Outcome.NONE;
        }
        LauncherApp dockTarget = dockDropTarget(rawX, rawY);
        if (dockTarget != null || dockDragVisited) {
            if (dockTarget == null) clearDockDragHover();
            else {
                keepDockDragSelection();
                if (!hyperDragDropImage || stagedImageUri != null) {
                    commitDockShare(dockTarget, text, stagedImageUri, stagedImageFile, imageMime);
                }
            }
            return HyperDragDropBridge.Outcome.CONSUMED;
        }
        int builtin = findHyperDragBuiltInTarget(rawX, rawY);
        if (builtin >= 0) {
            if (builtin == 0) {
                return hyperDragDropImage
                        ? HyperDragDropBridge.Outcome.BUILTIN_SAVE_LOCAL
                        : HyperDragDropBridge.Outcome.BUILTIN_TEXT_SEGMENTATION;
            }
            return HyperDragDropBridge.Outcome.BUILTIN_COPY;
        }
        if (hyperDragDropImage && stagedImageUri == null) {
            
            return HyperDragDropBridge.Outcome.NONE;
        }
        int special = findImageDragShareTarget(rawX, rawY);
        if (special >= 0) {
            if (hyperDragDropImage) {
                deliverDraggedImageToShareTarget(
                        special, stagedImageFile, imageMime, stagedImageUri);
            } else {
                deliverDraggedTextToShareTarget(special, text);
            }
            return HyperDragDropBridge.Outcome.CONSUMED;
        }
        int nativeIndex = findNativeShareTargetIndex(rawX, rawY);
        if (nativeIndex >= 0 && nativeIndex < imageDragNativeTargets.size()) {
            deliverToHyperDragNativeTarget(imageDragNativeTargets.get(nativeIndex),
                    text, stagedImageUri, stagedImageFile, imageMime);
            return HyperDragDropBridge.Outcome.CONSUMED;
        }
        int slot = findSlotForNativeContentDrop(rawX, rawY);
        if (slot >= 0 && hyperDragDropImage) {
            deliverDraggedImage(slot, stagedImageFile, imageMime, stagedImageUri);
            return HyperDragDropBridge.Outcome.CONSUMED;
        }
        if (slot >= 0 && textDirectToSlot) {
            
            deliverDraggedTextToSlot(slot, text);
            return HyperDragDropBridge.Outcome.CONSUMED;
        }
        
        
        return HyperDragDropBridge.Outcome.NONE;
    }

    private void deliverToHyperDragNativeTarget(NativeShareTarget target, String text,
            Uri stagedImageUri, File stagedImageFile, String imageMime) {
        if (target == null || target.component == null || activityDestroyed) {
            return;
        }
        try {
            Intent share = new Intent(Intent.ACTION_SEND)
                    .addCategory(Intent.CATEGORY_DEFAULT)
                    .setComponent(target.component)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            boolean image = hyperDragDropImage && stagedImageUri != null
                    && "content".equals(stagedImageUri.getScheme());
            if (image) {
                share.setType(TextUtils.isEmpty(imageMime) ? "image/png" : imageMime)
                        .putExtra(Intent.EXTRA_STREAM, stagedImageUri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                share.setClipData(ClipData.newUri(
                        getContentResolver(), "OneStep media", stagedImageUri));
                try {
                    grantUriPermission(target.packageName, stagedImageUri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (RuntimeException ignored) {
                }
            } else if (!TextUtils.isEmpty(text)) {
                share.setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
            } else {
                return;
            }
            launchNativeShareInContainer(target, share);
        } catch (RuntimeException e) {
            Log.w(TAG, "HyperDrag native share failed for " + target.packageName, e);
        }
    }

    private int findImageDragShareTarget(float rawX, float rawY) {
        if (!imageDragShareTargetsVisible || imageDragShareTargetScrollView == null
                || imageDragShareTargetScrollView.getVisibility() != View.VISIBLE) {
            return -1;
        }
        autoScrollImageDragShareTargets(rawX, rawY);
        for (int index = 0; index < imageDragShareTargetViews.length; index++) {
            View target = imageDragShareTargetViews[index];
            if (!imageDragShareTargetEnabled[index] || target == null
                    || !target.getGlobalVisibleRect(imageDragShareHitRect)) {
                continue;
            }
            if (imageDragShareHitRect.contains(Math.round(rawX), Math.round(rawY))) {
                return index;
            }
        }
        return -1;
    }

    private void autoScrollImageDragShareTargets(float rawX, float rawY) {
        if (imageDragShareTargetScrollView == null
                || imageDragShareTargetScrollView.getChildCount() == 0
                || !imageDragShareTargetScrollView.getGlobalVisibleRect(
                imageDragShareHitRect)
                || rawY < imageDragShareHitRect.top
                || rawY > imageDragShareHitRect.bottom) {
            return;
        }
        int edgeSize = Math.min(dp(36), imageDragShareHitRect.width() / 4);
        int delta = 0;
        if (rawX < imageDragShareHitRect.left + edgeSize) {
            delta = -dp(8);
        } else if (rawX > imageDragShareHitRect.right - edgeSize) {
            delta = dp(8);
        }
        if (delta == 0) {
            return;
        }
        View content = imageDragShareTargetScrollView.getChildAt(0);
        int maxScroll = Math.max(
                0, content.getWidth() - imageDragShareTargetScrollView.getWidth());
        int targetScroll = Math.max(0, Math.min(maxScroll,
                imageDragShareTargetScrollView.getScrollX() + delta));
        imageDragShareTargetScrollView.scrollTo(targetScroll, 0);
    }

    private void setHoveredImageDragShareTarget(int targetIndex) {
        int previous = hoveredShareTargetIndex;
        hoveredShareTargetIndex = targetIndex;
        for (int index = 0; index < imageDragShareTargetViews.length; index++) {
            View target = imageDragShareTargetViews[index];
            if (target == null) {
                continue;
            }
            boolean enabled = imageDragShareTargetEnabled[index];
            boolean hovered = enabled && index == targetIndex;
            target.animate().cancel();
            target.setBackground(null);
            target.setAlpha(enabled ? 1f : 0.28f);
            target.animate()
                    .scaleX(hovered ? 1.1f : 1f)
                    .scaleY(hovered ? 1.1f : 1f)
                    .setDuration(100L)
                    .start();
        }
        if (targetIndex != previous) {
            if (targetIndex >= 0) {
                performHoverHaptic(imageDragShareTargetViews[targetIndex]);
                showImageDragShareCapsule(targetIndex);
            } else {
                hideImageDragShareCapsule();
            }
        }
    }

    private void performHoverHaptic(View target) {
        if (target == null) {
            return;
        }
        try {
            target.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        } catch (RuntimeException ignored) {
        }
    }

    private void showImageDragShareCapsule(int targetIndex) {
        if (targetIndex < 0 || targetIndex >= imageDragShareEntries.size()
                || targetIndex >= imageDragShareTargetViews.length) {
            hideImageDragShareCapsule();
            return;
        }
        View anchor = imageDragShareTargetViews[targetIndex];
        if (anchor == null) {
            hideImageDragShareCapsule();
            return;
        }
        showCapsuleNearAnchor(anchor,
                imageDragShareTargetDescription(
                        imageDragShareEntries.get(targetIndex).target));
    }

    private void showContentDropCapsule(View anchor) {
        if (!(anchor.getTag() instanceof LauncherApp)) {
            hideImageDragShareCapsule();
            return;
        }
        showCapsuleNearAnchor(anchor, ((LauncherApp) anchor.getTag()).label);
    }

    private void showCapsuleNearAnchor(View anchor, String label) {
        showCapsuleNearAnchor(anchor, label, false);
    }

    private void showCapsuleNearAnchor(View anchor, String label, boolean belowAnchor) {
        if (rootContainer == null || TextUtils.isEmpty(label)) {
            hideImageDragShareCapsule();
            return;
        }
        if (!anchor.isShown() || !anchor.getGlobalVisibleRect(imageDragShareHitRect)) {
            hideImageDragShareCapsule();
            return;
        }
        TextView capsule = ensureImageDragShareCapsule();
        capsule.setText(label);
        int[] rootOrigin = new int[2];
        rootContainer.getLocationOnScreen(rootOrigin);
        capsule.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int capsuleWidth = capsule.getMeasuredWidth();
        int capsuleHeight = capsule.getMeasuredHeight();
        int x = Math.max(dp(12), Math.min(
                imageDragShareHitRect.centerX() - rootOrigin[0] - capsuleWidth / 2,
                rootContainer.getWidth() - capsuleWidth - dp(12)));
        int y;
        if (belowAnchor) {
            
            
            y = imageDragShareHitRect.bottom - rootOrigin[1] + dp(10);
            int maxY = rootContainer.getHeight() - capsuleHeight - dp(8);
            if (y > maxY) {
                y = maxY;
            }
        } else {
            y = imageDragShareHitRect.top - rootOrigin[1] - capsuleHeight - dp(10);
            if (y < dp(8)) {
                y = imageDragShareHitRect.bottom - rootOrigin[1] + dp(10);
            }
        }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = x;
        lp.topMargin = y;
        if (capsule.getParent() == null) {
            rootContainer.addView(capsule, lp);
        } else {
            capsule.setLayoutParams(lp);
        }
        capsule.setVisibility(View.VISIBLE);
    }

    private TextView ensureImageDragShareCapsule() {
        if (imageDragShareCapsuleView != null) {
            return imageDragShareCapsuleView;
        }
        TextView capsule = new TextView(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF01E1E1E);
        bg.setCornerRadius(dp(18));
        bg.setStroke(dp(1), 0x33FFFFFF);
        capsule.setBackground(bg);
        capsule.setTextColor(0xFFFFFFFF);
        capsule.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        capsule.setSingleLine(true);
        capsule.setPadding(dp(14), dp(7), dp(14), dp(7));
        capsule.setElevation(dp(80));
        capsule.setVisibility(View.GONE);
        imageDragShareCapsuleView = capsule;
        return capsule;
    }

    private void hideImageDragShareCapsule() {
        if (imageDragShareCapsuleView != null) {
            imageDragShareCapsuleView.setVisibility(View.GONE);
        }
    }

    private int imageDragShareControlsBottomOnScreen() {
        if (!imageDragShareTargetsVisible || topAppStripRoot == null || !topAppStripRoot.isShown()) {
            return 0;
        }
        topAppStripRoot.getLocationOnScreen(imageDragShareLocation);
        int bottom = imageDragShareLocation[1] + topAppStripRoot.getHeight();
        TextView capsule = imageDragShareCapsuleView;
        if (capsule != null && capsule.isShown()
                && capsule.getLayoutParams() instanceof FrameLayout.LayoutParams position) {
            // Use the new layout params even if the hover label has not been laid out yet.
            rootContainer.getLocationOnScreen(imageDragShareLocation);
            int capsuleBottom = imageDragShareLocation[1] + position.topMargin + capsule.getMeasuredHeight();
            bottom = Math.max(bottom, capsuleBottom);
        }
        return bottom;
    }

    private void wireLegacyUiBridge() {
        SidebarController.setHost(new SidebarController.Host() {
            @Override public Context getHostContext() {
                return MainActivity.this;
            }

            @Override public void resumeTopView() {
            }

            @Override public void dismissContent(boolean animate) {
                hideLegacyPanel();
            }

            @Override public void showContent(ContentView.ContentType contentType) {
                showLegacyRegionContent(contentType);
            }

            @Override public ContentView.ContentType getCurrentContentType() {
                return legacyContentView == null
                        ? ContentView.ContentType.NONE : legacyContentView.getCurrentContent();
            }

            @Override public void setSidebarMode(int mode) {
                legacySidebarMode = mode;
            }

            @Override public int getSidebarMode() {
                return legacySidebarMode;
            }

            @Override public void toggleMainTaskRotation() {
            }

            @Override public void exitOneStepMode() {
                hideLegacyPanel();
            }

            @Override public SidebarController.DragHandle getSidebarRootView() {
                return () -> {
                };
            }
        });
        MultiTaskController.setLaunchHost(packageName -> {
            LauncherApp app = findLauncherAppByFlatComponent(packageName);
            if (app == null) {
                app = createLauncherAppForPackage(packageName);
            }
            if (app != null) {
                hideLegacyPanel();
                addOrFocusApp(app);
            }
        });
    }

    private void handleEmbeddedAppReleasedToForeground(
            int slot, int taskId, String packageName, String componentName) {
        LauncherApp app = windowApps[slot];
        RootVirtualDisplayHost host = embeddedHosts[slot] instanceof RootVirtualDisplayHost
                ? (RootVirtualDisplayHost) embeddedHosts[slot] : null;
        if (app == null || host == null) {
            return;
        }
        Log.i(TAG, "Release embedded app opened from system recents: slot=" + slot
                + ", app=" + packageName + ", task=" + taskId);
        releasedToForegroundApps[slot] = app;
        releasedToForegroundTaskIds[slot] = Math.max(taskId, 0);
        embeddedSyncGenerations[slot]++;
        windowApps[slot] = null;
        clearHostedAppRevealState(slot);
        host.invalidateTaskResolution();
        windowViews[slot].setLiveAppVisible(false);
        renderWindows();
        if (taskId > 0) {
            
            host.moveHostedTaskToDefaultDisplay(taskId, componentName);
        }
    }

    private void restoreReleasedEmbeddedApps() {
        boolean anyReleased = false;
        for (int slot = 0; slot < windowCapacity; slot++) {
            if (releasedToForegroundApps[slot] != null) {
                anyReleased = true;
                break;
            }
        }
        if (!anyReleased) {
            return;
        }
        for (int slot = 0; slot < windowCapacity; slot++) {
            LauncherApp app = releasedToForegroundApps[slot];
            if (app == null || windowApps[slot] != null) {
                if (app != null) {
                    Log.i(TAG, "Drop released-app memory; slot repurposed: slot=" + slot
                            + ", app=" + app.packageName);
                    releasedToForegroundApps[slot] = null;
                    releasedToForegroundTaskIds[slot] = 0;
                }
                continue;
            }
            int taskId = releasedToForegroundTaskIds[slot];
            releasedToForegroundApps[slot] = null;
            releasedToForegroundTaskIds[slot] = 0;
            RootVirtualDisplayHost host =
                    embeddedHosts[slot] instanceof RootVirtualDisplayHost
                            ? (RootVirtualDisplayHost) embeddedHosts[slot] : null;
            boolean restored = host != null && host.reattachReleasedTask(taskId, app);
            Log.i(TAG, restored
                    ? "Re-embedded released app on return: slot=" + slot
                    + ", app=" + app.packageName
                    : "Released app was killed or gone; leaving slot empty: slot=" + slot
                    + ", app=" + app.packageName);
            if (restored) {
                windowApps[slot] = app;
                windowViews[slot].setLiveAppVisible(true);
                renderWindows();
            }
        }
    }

    private void dropReleasedMemoryIfTaskRemoved(int taskId, String packageName) {
        for (int slot = 0; slot < windowCapacity; slot++) {
            LauncherApp app = releasedToForegroundApps[slot];
            if (app == null) {
                continue;
            }
            boolean packageMatch = TextUtils.equals(app.packageName, packageName);
            boolean taskMatch = taskId > 0
                    && taskId == releasedToForegroundTaskIds[slot];
            if (packageMatch || taskMatch) {
                Log.i(TAG, "Released app removed from recents; dropping restore memory: slot="
                        + slot + ", app=" + app.packageName);
                releasedToForegroundApps[slot] = null;
                releasedToForegroundTaskIds[slot] = 0;
            }
        }
    }

    private int findSlotHostingPackage(String packageName) {
        return findSlotHostingPackage(packageName, null);
    }

    private int findSlotHostingPackage(String packageName, UserHandle user) {
        if (TextUtils.isEmpty(packageName)) {
            return -1;
        }
        for (int slot = 0; slot < windowCapacity; slot++) {
            LauncherApp app = windowApps[slot];
            if (app != null && !app.isHomeEntry()
                    && (user == null || user.equals(app.userHandle))
                    && TextUtils.equals(app.packageName, packageName)) {
                return slot;
            }
        }
        return -1;
    }

    private void handleLegacyPanelBlankTap(float rawX, float rawY) {
        if (activityDestroyed || !legacyPanelShown || legacyRegionDialog == null
                || !legacyRegionDialog.isShowing()) {
            return;
        }
        ContentView.ContentType tapped = topPanelController == null
                ? null : topPanelController.findTopRegionEntryAt((int) rawX, (int) rawY);
        if (tapped != null) {
            showLegacyRegionContent(tapped);
        } else {
            hideLegacyPanel();
        }
    }

    private void showLegacyRegionContent(ContentView.ContentType contentType) {
        if (activityDestroyed || contentType == null || contentType == ContentView.ContentType.NONE) {
            return;
        }
        if (dispatchingLegacyPanelTouch) {
            Dialog dialog = legacyRegionDialog;
            mainHandler.post(() -> {
                if (legacyRegionDialog == dialog) showLegacyRegionContent(contentType);
            });
            return;
        }
        if (activeRegionContentType == contentType) {
            hideLegacyPanel();
            return;
        }
        activeRegionContentType = contentType;
        if (topPanelController != null) {
            topPanelController.setActiveTopRegion(contentType);
        }
        showLegacyPanel();
        if (legacyContentView != null) {
            
            if (legacyContentView.getCurrentContent() != ContentView.ContentType.NONE
                    && legacyContentView.getCurrentContent() != contentType) {
                legacyContentView.dismiss(legacyContentView.getCurrentContent(), false);
            }
            legacyContentView.bringToFront();
            legacyContentView.show(contentType, true);
            Log.d(TAG, "Workspace tools selected: " + contentType);
        }
    }

    private void addLegacyPanelHandle(FrameLayout root) {
        View handle = new View(this);
        GradientDrawable handleBg = new GradientDrawable();
        handleBg.setColor(0x3375aa72);
        handleBg.setCornerRadius(dp(3));
        handle.setBackground(handleBg);
        handle.setOnClickListener(v -> toggleLegacyPanel());
        FrameLayout.LayoutParams handleLp = new FrameLayout.LayoutParams(
                dp(10), dp(88), Gravity.START | Gravity.CENTER_VERTICAL);
        root.addView(handle, handleLp);
    }

    private void toggleLegacyPanel() {
        if (legacyPanelShown) {
            hideLegacyPanel();
        } else {
            showLegacyPanel();
        }
    }

    private void showLegacyPanel() {
        if (activityDestroyed || legacyPanelShown) {
            return;
        }
        if (legacyRegionDialog == null) {
            buildLegacyPanel();
            
            
            legacyRegionDialog = new Dialog(this) {
                @Override public boolean dispatchTouchEvent(MotionEvent event) {
                    if (legacyRegionDialog != this || !isShowing()) return true;
                    boolean wasDispatching = dispatchingLegacyPanelTouch;
                    dispatchingLegacyPanelTouch = true;
                    try {
                        return handleRecentMediaDragTouch(event) || super.dispatchTouchEvent(event);
                    } finally {
                        dispatchingLegacyPanelTouch = wasDispatching;
                    }
                }
            };
            legacyRegionDialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            legacyRegionDialog.setCancelable(true);
            
            
            legacyRegionDialog.setCanceledOnTouchOutside(false);
            legacyRegionDialog.setOnDismissListener(dialog -> closeLegacyPanel((Dialog) dialog, false));
            Window window = legacyRegionDialog.getWindow();
            if (window != null) {
                window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                
                
                window.addFlags(WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
                window.setGravity(Gravity.BOTTOM);
                WindowManager.LayoutParams attrs = window.getAttributes();
                // The system-server layer controller matches the WindowManager title.
                attrs.setTitle(WorkspaceWindowProtocol.TOOLS_WINDOW_TITLE);
                attrs.width = ViewGroup.LayoutParams.MATCH_PARENT;
                attrs.height = ViewGroup.LayoutParams.MATCH_PARENT;
                window.setAttributes(attrs);
                Dialog dialog = legacyRegionDialog;
                window.getDecorView().setOnTouchListener((v, event) -> {
                    if (legacyRegionDialog == dialog && event.getActionMasked() == MotionEvent.ACTION_OUTSIDE) {
                        
                        
                        ContentView.ContentType tapped = topPanelController == null
                                ? null : topPanelController.findTopRegionEntryAt(
                                        (int) event.getRawX(), (int) event.getRawY());
                        if (tapped == null) {
                            Log.d(TAG, "legacy panel outside blank tap raw="
                                    + event.getRawX() + "," + event.getRawY());
                            hideLegacyPanel();
                        }
                    }
                    return false;
                });
            }
            legacyRegionDialog.setContentView(legacyPanel,
                    new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT));
        }
        Window window = legacyRegionDialog.getWindow();
        int availableHeight = rootContainer != null && rootContainer.getHeight() > 0
                ? rootContainer.getHeight() - getTopChromeHeight()
                : 0;
        if (window != null) {
            
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,
                    Math.max(dp(300), availableHeight));
        }
        int cardWidth = rootContainer != null && rootContainer.getWidth() > 0
                ? Math.min(rootContainer.getWidth() - dp(56), dp(620)) : dp(500);
        int cardHeight = Math.max(dp(260),
                availableHeight > 0 ? availableHeight - dp(44) : dp(600));
        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(cardWidth, cardHeight);
        cardLp.gravity = Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM;
        cardLp.bottomMargin = dp(20);
        legacyRegionCard.setLayoutParams(cardLp);
        legacyPanelShown = true;
        legacyRegionDialog.show();
        legacyRegionCard.setAlpha(0f);
        legacyRegionCard.setTranslationY(dp(24));
        legacyRegionCard.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(180L)
                .start();
    }

    private void hideLegacyPanel() {
        Dialog dialog = legacyRegionDialog;
        if (dialog == null) return;
        if (dispatchingLegacyPanelTouch) {
            // Removing Decor while it dispatches can re-enter ViewGroup's touch-target cleanup.
            mainHandler.post(() -> closeLegacyPanel(dialog, true));
        } else {
            closeLegacyPanel(dialog, true);
        }
    }

    private void closeLegacyPanel(Dialog dialog, boolean dismissWindow) {
        if (legacyRegionDialog != dialog) return;
        legacyRegionDialog = null;
        legacyPanelShown = false;
        if (dismissWindow) dialog.dismiss();
        toolsTouchPointerId = -1;
        if (recentMediaDrag != null) finishNativeContentDrag();
        activeRegionContentType = ContentView.ContentType.NONE;
        if (topPanelController != null) {
            topPanelController.setActiveTopRegion(null);
        }
        if (legacyContentView != null
                && legacyContentView.getCurrentContent() != ContentView.ContentType.NONE) {
            legacyContentView.dismiss(legacyContentView.getCurrentContent(), false);
        }
        legacyContentView = null;
        legacyRegionCard = null;
        legacyPanel = null;
    }

    private void buildLegacyPanel() {
        legacyPanel = new FrameLayout(this);
        legacyPanel.setClickable(true);
        legacyPanel.setFocusable(true);

        legacyRegionCard = new FrameLayout(this);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(Color.TRANSPARENT);
        cardBg.setCornerRadius(dp(24));
        legacyRegionCard.setBackground(cardBg);
        legacyRegionCard.setClipToOutline(true);
        
        
        legacyContentView = (ContentView) LayoutInflater.from(this)
                .inflate(R.layout.content_view, legacyRegionCard, false);
        legacyContentView.setBackground(null);
        legacyRegionCard.addView(legacyContentView, matchFrame());
        legacyPanel.addView(legacyRegionCard);

        
        legacyPanel.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                legacyPanelDownRawX = event.getRawX();
                legacyPanelDownRawY = event.getRawY();
            }
            return false;
        });
        legacyPanel.setOnClickListener(v -> {
            if (legacyPanel == v) handleLegacyPanelBlankTap(legacyPanelDownRawX, legacyPanelDownRawY);
        });
        
        
        legacyPanel.setOnDragListener((v, event) -> {
            if (legacyPanel == v && event.getAction() == DragEvent.ACTION_DRAG_STARTED
                    && isNativeMediaDrag(event)) {
                Dialog dialog = legacyRegionDialog;
                if (dialog != null) mainHandler.post(() -> closeLegacyPanel(dialog, true));
            }
            return false;
        });
    }

    private void handleLegacyAppDrop(int slot, String componentFlat) {
        if (componentFlat == null || componentFlat.isEmpty()
                || slot < 0 || slot >= windowCapacity || activityDestroyed) {
            return;
        }
        LauncherApp app = findLauncherAppByFlatComponent(componentFlat);
        if (app == null) {
            ComponentName cn = ComponentName.unflattenFromString(componentFlat);
            if (cn != null) {
                app = createLauncherAppForPackage(cn.getPackageName());
            }
        }
        Log.i("OneStepDrag", "handleLegacyAppDrop: slot=" + slot
                + ", flat=" + componentFlat + ", resolved=" + (app != null));
        hideLegacyPanel();
        if (app != null) {
            startAppInSlot(slot, app);
        }
    }

    private LauncherApp findLauncherAppByFlatComponent(String flat) {
        if (flat == null) {
            return null;
        }
        for (LauncherApp app : launcherApps) {
            if (app.componentName != null && flat.equals(app.componentName.flattenToString())) {
                return app;
            }
            if (flat.equals(app.packageName)) {
                return app;
            }
        }
        return null;
    }

    private static final long EXTENDED_APP_DRAG_PRESS_TIMEOUT_MS = 600L;

    private void installPressDragGesture(View view, LauncherApp app) {
        final float slop = Math.max(
                ViewConfiguration.get(this).getScaledTouchSlop(), dp(10));
        view.setOnLongClickListener(null);
        view.setLongClickable(false);
        view.setOnTouchListener(new View.OnTouchListener() {
            private float downX;
            private float downY;
            private boolean decided;
            private final Runnable pressDrag = new Runnable() {
                @Override
                public void run() {
                    if (!decided) {
                        decided = true;
                        view.setPressed(false);
                        startAppDragFor(view, app);
                    }
                }
            };

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        if (v instanceof AppShortcutView) {
                            ((AppShortcutView) v).setInteractionCleanup(() -> {
                                decided = true;
                                v.removeCallbacks(pressDrag);
                            });
                        }
                        downX = event.getRawX();
                        downY = event.getRawY();
                        decided = false;
                        v.removeCallbacks(pressDrag);
                        v.postDelayed(pressDrag, EXTENDED_APP_DRAG_PRESS_TIMEOUT_MS);
                        // Leave the RecyclerView free to intercept the first horizontal move.
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (!decided) {
                            float dx = event.getRawX() - downX;
                            float dy = event.getRawY() - downY;
                            if (Math.abs(dx) >= slop || Math.abs(dy) >= slop) {
                                decided = true;
                                v.removeCallbacks(pressDrag);
                                v.setPressed(false);
                            }
                        }
                        break;
                    default:
                        decided = true;
                        v.removeCallbacks(pressDrag);
                        break;
                }
                return false;
            }
        });
    }

    private boolean startAppDragFor(View view, LauncherApp app) {
        if (view == null || app == null || app.componentName == null) {
            Log.i("OneStepDrag", "startAppDragFor rejected: view=" + view + ", app=" + app);
            return false;
        }
        try {
            ClipData clipData = new ClipData("onestep-app",
                    new String[]{MultiTaskController.APP_DRAG_MIME},
                    new ClipData.Item(app.componentName.flattenToString()));
            boolean started = view.startDragAndDrop(clipData, new View.DragShadowBuilder(view),
                    MultiTaskController.APP_DRAG_LOCAL_STATE, View.DRAG_FLAG_GLOBAL);
            if (started) {
                
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            }
            Log.i("OneStepDrag", "startAppDragFor: " + app.componentKey()
                    + ", started=" + started);
            return started;
        } catch (Throwable t) {
            Log.w("OneStepDrag", "startAppDragFor failed: " + t);
            return false;
        }
    }

    public boolean beginRecentContentDrag(View source, Uri uri, String mimeType) {
        if (!legacyPanelShown || toolsTouchPointerId < 0
                || (activeRegionContentType != ContentView.ContentType.PHOTO
                    && activeRegionContentType != ContentView.ContentType.FILE
                    && activeRegionContentType != ContentView.ContentType.CLIPBOARD)
                || !canStartHyperDragDropSession() || hyperDragDropSessionActive
                || workspaceTaskClient == null || !workspaceTaskClient.isConnected()
                || uri == null || !"content".equals(uri.getScheme())) {
            return false;
        }
        // Keep the tools window attached so it owns the pointer until release.
        // A global Android drop instead goes directly to the task under the pointer.
        View.DragShadowBuilder builder = new View.DragShadowBuilder(source);
        Point size = new Point();
        Point anchor = new Point();
        builder.onProvideShadowMetrics(size, anchor);
        View shadow = new View(this) {
            @Override protected void onDraw(Canvas canvas) {
                builder.onDrawShadow(canvas);
            }
        };
        shadow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        legacyPanel.addView(shadow, new FrameLayout.LayoutParams(size.x, size.y));
        int[] location = new int[2];
        source.getLocationOnScreen(location);
        int x = location[0] + source.getWidth() / 2;
        int y = location[1] + source.getHeight() / 2;
        legacyPanel.getLocationOnScreen(location);
        recentMediaDrag = new RecentMediaDrag(uri, TextUtils.isEmpty(mimeType) ? "*/*" : mimeType,
                shadow, location[0] + anchor.x, location[1] + anchor.y);
        positionRecentMediaShadow(recentMediaDrag, x, y);
        source.setPressed(false);
        legacyRegionCard.animate().cancel();
        legacyRegionCard.setAlpha(0f);
        nativeContentDragActive = true;
        showImageDragShareTargets(recentMediaDrag.mimeType(), recentMediaDrag.mimeType());
        Log.i(TAG, "Started workspace recent media drag: mime=" + recentMediaDrag.mimeType());
        return true;
    }

    private record RecentMediaDrag(Uri uri, String mimeType, View shadow, int offsetX, int offsetY) {}

    private static void positionRecentMediaShadow(RecentMediaDrag drag, float x, float y) {
        drag.shadow().setTranslationX(x - drag.offsetX());
        drag.shadow().setTranslationY(y - drag.offsetY());
    }

    private boolean handleRecentMediaDragTouch(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            toolsTouchPointerId = event.getPointerId(0);
        }
        RecentMediaDrag drag = recentMediaDrag;
        if (drag == null && action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL
                && action != MotionEvent.ACTION_POINTER_UP) return false;
        int pointer = event.findPointerIndex(toolsTouchPointerId);
        boolean released = (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP)
                && pointer >= 0 && event.getActionIndex() == pointer;
        if (released || action == MotionEvent.ACTION_CANCEL) toolsTouchPointerId = -1;
        if (drag == null) return false;
        if (action == MotionEvent.ACTION_CANCEL || pointer < 0
                || (released && (event.getFlags() & MotionEvent.FLAG_CANCELED) != 0)) {
            finishNativeContentDrag();
        } else if (released) {
            try {
                deliverWorkspaceContentDrop(event.getRawX(pointer), event.getRawY(pointer),
                        drag.uri(), null, drag.mimeType(), null);
            } finally {
                finishNativeContentDrag();
            }
        } else if (action == MotionEvent.ACTION_MOVE) {
            float x = event.getRawX(pointer);
            float y = event.getRawY(pointer);
            positionRecentMediaShadow(drag, x, y);
            updateContentDropHover(x, y);
        }
        return true;
    }

    private boolean handleNativeContentDrag(View view, DragEvent event) {
        if (recentMediaDrag != null) return false;
        switch (event.getAction()) {
            case DragEvent.ACTION_DRAG_STARTED:
                if (activityDestroyed || hyperDragDropSessionActive || !isNativeMediaDrag(event)) return false;
                if (!nativeContentDragActive) {
                    nativeContentDragActive = true;
                    String shareMime = null;
                    try {
                        shareMime = MimeUtils.getCommonMimeType(event);
                    } catch (RuntimeException failure) {
                        Log.w(TAG, "Cannot determine the native share MIME type", failure);
                    }
                    showImageDragShareTargets(nativeDragMimeType(event), shareMime);
                    if (multiWindowMode && workspaceTaskClient != null && workspaceTaskClient.isConnected()) {
                        showNativeDropWindow();
                    }
                }
                return true;
            case DragEvent.ACTION_DRAG_EXITED:
                // Crossing into the full-window receiver can exit the Dock panel before the
                // receiver receives its first LOCATION. Do not roll back during that handoff.
                return nativeContentDragActive;
            case DragEvent.ACTION_DRAG_LOCATION: {
                if (!nativeContentDragActive) return false;
                updateContentDropHover(nativeDragScreenX(view, event), nativeDragScreenY(view, event));
                return true;
            }
            case DragEvent.ACTION_DROP:
                if (!nativeContentDragActive) return false;
                boolean acceptedDrop = deliverNativeContentDrop(view, event);
                WorkspaceDiagnostics.info("workspace_drag", "route=native stage=drop accepted=" + acceptedDrop);
                return acceptedDrop;
            case DragEvent.ACTION_DRAG_ENDED:
                if (nativeContentDragActive) finishNativeContentDrag();
                return false;
            default:
                return nativeContentDragActive;
        }
    }

    private void updateContentDropHover(float rawX, float rawY) {
        updateDockDragHover(rawX, rawY);
        if (dockDragVisited) {
            setHoveredTransferStation(null);
            setHoveredImageDragShareTarget(-1);
            setHoveredNativeShareTarget(-1);
            setContentDropHoverIcon(null);
            setHoveredNativeDropSlot(-1);
            return;
        }
        View station = findTransferStationDropTarget(rawX, rawY);
        setHoveredTransferStation(station);
        boolean hoveringShare;
        if (station != null) {
            setHoveredImageDragShareTarget(-1);
            setHoveredNativeShareTarget(-1);
            hoveringShare = true;
        } else {
            hoveringShare = updateShareTargetHover(rawX, rawY);
        }
        setContentDropHoverIcon(hoveringShare ? null : findContentDropIconUnder(rawX, rawY));
        setHoveredNativeDropSlot(hoveringShare ? -1 : findSlotForNativeContentDrop(rawX, rawY));
    }

    private boolean updateShareTargetHover(float rawX, float rawY) {
        int special = findImageDragShareTarget(rawX, rawY);
        if (special >= 0) {
            setHoveredNativeShareTarget(-1);
            setHoveredImageDragShareTarget(special);
            return true;
        }
        setHoveredImageDragShareTarget(-1);
        int nativeTarget = findNativeShareTargetIndex(rawX, rawY);
        setHoveredNativeShareTarget(nativeTarget);
        return nativeTarget >= 0;
    }

    private void showNativeDropWindow() {
        Dialog receiver = new Dialog(this);
        receiver.requestWindowFeature(Window.FEATURE_NO_TITLE);
        receiver.setCancelable(false);
        Window window = receiver.getWindow();
        if (window == null) return;
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        window.setDecorFitsSystemWindows(false);
        WindowManager.LayoutParams params = window.getAttributes();
        params.setTitle(WorkspaceWindowProtocol.DROP_WINDOW_TITLE);
        params.width = ViewGroup.LayoutParams.MATCH_PARENT;
        params.height = ViewGroup.LayoutParams.MATCH_PARENT;
        params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        params.setFitInsetsTypes(0);
        window.setAttributes(params);
        FrameLayout target = new FrameLayout(this);
        target.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        target.setOnDragListener(this::handleNativeContentDrag);
        receiver.setContentView(target);
        try {
            receiver.show();
            nativeDropWindow = receiver;
            nativeDropSurface = target;
            Log.d(TAG, "Opened native workspace drag receiver");
        } catch (WindowManager.BadTokenException failure) {
            Log.w(TAG, "Cannot open workspace drag receiver", failure);
        }
    }

    private void finishNativeContentDrag() {
        if (!nativeContentDragActive) return;
        nativeContentDragActive = false;
        finishDockDragHover();
        RecentMediaDrag mediaDrag = recentMediaDrag;
        recentMediaDrag = null;
        if (mediaDrag != null) {
            legacyPanel.removeView(mediaDrag.shadow());
            hideLegacyPanel();
        }
        setHoveredNativeDropSlot(-1);
        setContentDropHoverIcon(null);
        setHoveredNativeShareTarget(-1);
        if (!transferStationDropAnimating) hideImageDragShareTargets();
        Dialog receiver = nativeDropWindow;
        nativeDropWindow = null;
        nativeDropSurface = null;
        if (receiver != null) {
            if (nativeDropSlotHighlight != null && nativeDropSlotHighlight.getParent() != workspace) {
                nativeDropSlotHighlight = null;
            }
            // Let ViewRoot finish dispatching DRAG_ENDED before removing its input channel.
            mainHandler.post(receiver::dismiss);
        }
    }

    private void bindNativeShareTargets(List<NativeShareTarget> discovered,
            List<String> savedOrder, Set<String> pinnedKeys) {
        Map<String, NativeShareTarget> byKey = new LinkedHashMap<>();
        for (NativeShareTarget target : discovered) {
            byKey.putIfAbsent("native:" + target.packageName, target);
        }
        List<NativeShareTarget> pinnedList = new ArrayList<>();
        List<NativeShareTarget> orderedList = new ArrayList<>();
        for (String key : savedOrder) {
            NativeShareTarget target = byKey.get(key);
            if (target == null) {
                continue;
            }
            if (pinnedKeys.contains(key)) {
                pinnedList.add(target);
            } else {
                orderedList.add(target);
            }
        }
        Set<String> included = new HashSet<>();
        for (NativeShareTarget target : pinnedList) {
            included.add("native:" + target.packageName);
        }
        for (NativeShareTarget target : orderedList) {
            included.add("native:" + target.packageName);
        }
        for (NativeShareTarget target : discovered) {
            
            if (included.add("native:" + target.packageName)) {
                orderedList.add(target);
            }
        }
        List<NativeShareTarget> ordered = new ArrayList<>(pinnedList);
        ordered.addAll(orderedList);

        imageDragNativeTargets.clear();
        int viewIndex = 0;
        for (NativeShareTarget target : ordered) {
            if (viewIndex >= imageDragNativeTargetViews.size()) {
                break;
            }
            AppShortcutView targetView = imageDragNativeTargetViews.get(viewIndex);
            CharSequence label = target.label;
            targetView.bindIcon(target.icon, label == null ? "" : label.toString());
            targetView.setPinned(pinnedKeys.contains("native:" + target.packageName));
            targetView.setVisibility(View.VISIBLE);
            imageDragNativeTargets.add(target);
            viewIndex++;
        }
        for (; viewIndex < imageDragNativeTargetViews.size(); viewIndex++) {
            imageDragNativeTargetViews.get(viewIndex).setVisibility(View.GONE);
        }
    }

    private List<NativeShareTarget> queryNativeShareTargets(String mimeType) {
        try {
            
            
            Intent probe = new Intent(Intent.ACTION_SEND).setType(mimeType);
            List<ResolveInfo> infos = getPackageManager().queryIntentActivities(
                    probe, PackageManager.MATCH_ALL);
            List<NativeShareTarget> targets = new ArrayList<>();
            Set<String> seenPackages = new HashSet<>();
            for (ResolveInfo info : infos) {
                if (Thread.currentThread().isInterrupted()) break;
                if (info == null || info.activityInfo == null) {
                    continue;
                }
                String pkg = info.activityInfo.packageName;
                if (TextUtils.equals(pkg, getPackageName()) || !seenPackages.add(pkg)) {
                    continue;
                }
                CharSequence label = info.loadLabel(getPackageManager());
                Drawable icon = info.loadIcon(getPackageManager());
                if (TextUtils.isEmpty(label) || icon == null) {
                    continue;
                }
                targets.add(new NativeShareTarget(label, icon, pkg,
                        new ComponentName(pkg, info.activityInfo.name)));
                if (targets.size() >= NATIVE_SHARE_TARGET_POOL) {
                    break;
                }
            }
            return targets;
        } catch (RuntimeException e) {
            Log.w(TAG, "Query native share targets failed for " + mimeType, e);
            return Collections.emptyList();
        }
    }

    private boolean launchNativeShareInContainer(NativeShareTarget target, Intent share) {
        if (share == null || share.getComponent() == null || activityDestroyed) {
            return false;
        }
        if (multiWindowMode && workspaceTaskClient != null) {
            return launchWorkspaceShare(new LauncherApp(target.label.toString(),
                    target.component, target.icon), share);
        }
        int hostedSlot = findSlotHostingPackage(target.packageName);
        if (hostedSlot >= 0
                && embeddedHosts[hostedSlot] instanceof RootVirtualDisplayHost) {
            LauncherApp hostedApp = windowApps[hostedSlot];
            if (hostedApp != null && !hostedApp.isHomeEntry()
                    && ((RootVirtualDisplayHost) embeddedHosts[hostedSlot])
                    .launchImageShareActivity(hostedApp, share)) {
                armImageSharePromotion(hostedSlot, hostedApp, share.getComponent());
                Log.i(TAG, "Native share routed into existing container: pkg="
                        + target.packageName + ", slot=" + hostedSlot);
                return true;
            }
        }
        if (hasRootAccessForAppLaunch()) {
            
            share.putExtra(EXTRA_IMAGE_SHARE_ROUTE, true)
                    .putExtra(EXTRA_IMAGE_SHARE_WAIT_FOR_APP_READY, true);
            routedLaunchIntents.put(target.packageName, share);
            addOrFocusLatestApp(target.packageName);
            Log.i(TAG, "Native share deferred until app ready in container: pkg="
                    + target.packageName);
            return true;
        }
        try {
            ActivityOptions options = ActivityOptions.makeBasic();
            options.setLaunchDisplayId(Display.DEFAULT_DISPLAY);
            startActivity(share, options.toBundle());
            Log.i(TAG, "Native share launched on default display: " + target.component);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.w(TAG, "Cannot start native share target: " + target.packageName, e);
            return false;
        }
    }

    private boolean launchWorkspaceShare(LauncherApp target, Intent share) {
        if (!workspaceTaskClient.isConnected() || !target.isCurrentUser()
                || exitOneStepPending || workspaceBackgroundReturnPending) return false;
        int slot = findSlot(target);
        if (slot < 0) slot = findSlotHostingPackage(target.packageName);
        if (slot >= 0 && windowApps[slot].isCurrentUser()) {
            if (embeddedSlotClosing[slot] || !(embeddedHosts[slot] instanceof WorkspaceTaskHost host)
                    || !host.launchShare(share)) return false;
            if (slot != activeMainSlot) switchMainSlot(slot, true);
            return true;
        }
        routedLaunchIntents.put(target.instanceKey(), share);
        addOrFocusApp(target);
        return true;
    }

    private int findNativeShareTargetIndex(float rawX, float rawY) {
        if (imageDragNativeTargets.isEmpty() || !imageDragShareTargetsVisible
                || imageDragShareTargetScrollView == null
                || imageDragShareTargetScrollView.getVisibility() != View.VISIBLE) {
            return -1;
        }
        autoScrollImageDragShareTargets(rawX, rawY);
        for (int index = 0; index < imageDragNativeTargets.size(); index++) {
            AppShortcutView target = imageDragNativeTargetViews.get(index);
            if (target.getVisibility() != View.VISIBLE || !target.isShown()
                    || !target.getGlobalVisibleRect(imageDragShareHitRect)) {
                continue;
            }
            if (imageDragShareHitRect.contains(Math.round(rawX), Math.round(rawY))) {
                return index;
            }
        }
        return -1;
    }

    private void setHoveredNativeShareTarget(int targetIndex) {
        int previous = hoveredNativeShareTargetIndex;
        if (previous == targetIndex) return;
        hoveredNativeShareTargetIndex = targetIndex;
        for (int index = 0; index < imageDragNativeTargetViews.size(); index++) {
            if (index != previous && index != targetIndex) continue;
            AppShortcutView target = imageDragNativeTargetViews.get(index);
            boolean hovered = index == targetIndex
                    && target.getVisibility() == View.VISIBLE;
            target.animate().cancel();
            target.animate()
                    .scaleX(hovered ? 1.15f : 1f)
                    .scaleY(hovered ? 1.15f : 1f)
                    .setDuration(100L)
                    .start();
        }
        if (targetIndex != previous) {
            if (targetIndex >= 0 && targetIndex < imageDragNativeTargets.size()) {
                performHoverHaptic(imageDragNativeTargetViews.get(targetIndex));
                CharSequence label =
                        imageDragNativeTargets.get(targetIndex).label;
                showCapsuleNearAnchor(imageDragNativeTargetViews.get(targetIndex),
                        label == null ? "" : label.toString());
            } else {
                hideImageDragShareCapsule();
            }
        }
    }

    private View findContentDropIconUnder(float rawX, float rawY) {
        for (AppShortcutView shortcut : shortcutViews) {
            if (shortcut.getVisibility() != View.VISIBLE || !shortcut.isShown()
                    || !shortcut.getGlobalVisibleRect(imageDragShareHitRect)) {
                continue;
            }
            if (imageDragShareHitRect.contains(Math.round(rawX), Math.round(rawY))) {
                return shortcut;
            }
        }
        return null;
    }

    private void setContentDropHoverIcon(View icon) {
        if (hoveredContentDropIcon == icon) {
            return;
        }
        if (hoveredContentDropIcon != null) {
            hoveredContentDropIcon.animate().cancel();
            hoveredContentDropIcon.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(100L)
                    .start();
        }
        hoveredContentDropIcon = icon;
        if (icon == null) {
            if (hoveredShareTargetIndex < 0 && hoveredNativeShareTargetIndex < 0) {
                hideImageDragShareCapsule();
            }
            return;
        }
        icon.animate().cancel();
        icon.animate()
                .scaleX(1.12f)
                .scaleY(1.12f)
                .setDuration(100L)
                .start();
        performHoverHaptic(icon);
        showContentDropCapsule(icon);
    }

    private static boolean isNativeMediaDrag(DragEvent event) {
        ClipDescription description = event.getClipDescription();
        if (description == null || description.getMimeTypeCount() == 0) {
            return false;
        }
        for (int index = 0; index < description.getMimeTypeCount(); index++) {
            String mime = description.getMimeType(index);
            if (mime == null || MultiTaskController.APP_DRAG_MIME.equals(mime)) {
                continue;
            }
            if (mime.indexOf('/') > 0) return true;
        }
        return false;
    }

    private static String nativeDragMimeType(DragEvent event) {
        ClipDescription description = event.getClipDescription();
        if (description != null) {
            for (int index = 0; index < description.getMimeTypeCount(); index++) {
                String mime = description.getMimeType(index);
                if (mime != null && (mime.startsWith("image/") || mime.startsWith("video/"))) {
                    return mime;
                }
            }
            for (int index = 0; index < description.getMimeTypeCount(); index++) {
                String mime = description.getMimeType(index);
                if (mime != null && !MultiTaskController.APP_DRAG_MIME.equals(mime)) {
                    return mime;
                }
            }
        }
        return "*/*";
    }

    private float nativeDragScreenX(View host, DragEvent event) {
        int[] location = new int[2];
        host.getLocationOnScreen(location);
        return event.getX() + location[0];
    }

    private float nativeDragScreenY(View host, DragEvent event) {
        int[] location = new int[2];
        host.getLocationOnScreen(location);
        return event.getY() + location[1];
    }

    private boolean deliverNativeContentDrop(View host, DragEvent event) {
        ClipData clip = event.getClipData();
        ClipData.Item item = clip != null && clip.getItemCount() > 0 ? clip.getItemAt(0) : null;
        return deliverWorkspaceContentDrop(nativeDragScreenX(host, event),
                nativeDragScreenY(host, event), item == null ? null : item.getUri(),
                item == null ? null : item.getText(), nativeDragMimeType(event), event);
    }

    private boolean deliverWorkspaceContentDrop(float rawX, float rawY,
            Uri sourceUri, CharSequence dragTextContent, String advertisedMime, DragEvent nativeDrop) {
        LauncherApp dockTarget = dockDropTarget(rawX, rawY);
        if (dockTarget != null || dockDragVisited) {
            if (dockTarget == null) {
                clearDockDragHover();
                return false;
            }
            keepDockDragSelection();
            return deliverDockNativeDrop(dockTarget, sourceUri, dragTextContent, advertisedMime, nativeDrop);
        }
        View station = findTransferStationDropTarget(rawX, rawY);
        if (station != null) return storeNativeTransfer(station, sourceUri, dragTextContent, advertisedMime, nativeDrop);
        int specialIndex = findImageDragShareTarget(rawX, rawY);
        ImageDragShareEntry special = specialIndex < 0 ? null : imageDragShareEntries.get(specialIndex);
        int nativeIndex = special != null ? -1 : findNativeShareTargetIndex(rawX, rawY);
        NativeShareTarget target = nativeIndex < 0 ? null : imageDragNativeTargets.get(nativeIndex);
        View icon = special == null && target == null ? findContentDropIconUnder(rawX, rawY) : null;
        LauncherApp shortcut = icon != null && icon.getTag() instanceof LauncherApp app ? app : null;
        int slot = special == null && target == null && shortcut == null
                ? findSlotForNativeContentDrop(rawX, rawY) : -1;
        LauncherApp slotApp = slot < 0 ? null : windowApps[slot];
        if (special == null && target == null && shortcut == null && slotApp == null) {
            Log.i(TAG, "Native drag dropped on no target raw=" + rawX + "," + rawY);
            Toast.makeText(this, "松手位置不在槽位上，拖到槽位或应用图标再松手",
                    Toast.LENGTH_SHORT).show();
            return false;
        }
        boolean textDrag = (sourceUri == null || !"content".equals(sourceUri.getScheme()))
                && !TextUtils.isEmpty(dragTextContent);
        if (!textDrag && (sourceUri == null || !"content".equals(sourceUri.getScheme()))) {
            Log.w(TAG, "Native drag drop has no content URI or text; ignored");
            return false;
        }
        if (textDrag) {
            String text = dragTextContent.toString();
            if (special != null) {
                deliverDraggedTextToShareTarget(specialIndex, text);
                return true;
            }
            if (slotApp != null) {
                deliverDraggedTextToSlot(slot, text);
                return true;
            }
            return deliverGenericNativeShare(target, shortcut, "text/plain", null, text);
        }
        DragAndDropPermissions permissions;
        try {
            permissions = nativeDrop == null ? null : requestDragAndDropPermissions(nativeDrop);
        } catch (RuntimeException failure) {
            Log.w(TAG, "Cannot acquire native drag read permission", failure);
            return false;
        }
        imageDragIoExecutor.execute(() -> {
            CachedDragContent staged;
            try {
                staged = copyDragContentToCache(sourceUri, advertisedMime);
            } finally {
                if (permissions != null) permissions.release();
            }
            File cached = staged == null ? null : staged.file();
            Uri shareableUri = cached == null ? null : localDraggedImageUri(cached);
            mainHandler.post(() -> {
                if (activityDestroyed || exitOneStepPending || workspaceBackgroundReturnPending) {
                    deleteImageDragFile(cached);
                    return;
                }
                if (cached == null || shareableUri == null) {
                    deleteImageDragFile(cached);
                    Toast.makeText(this, "无法读取拖拽内容", Toast.LENGTH_SHORT).show();
                    return;
                }
                String mimeType = staged.mimeType();
                if (special != null) {
                    deliverDraggedImageToShareTarget(special, cached, mimeType, shareableUri);
                } else if (slotApp != null) {
                    if (slotApp.isSameInstance(windowApps[slot]) && !embeddedSlotClosing[slot]) {
                        Log.i(TAG, "Delivering workspace media to slot=" + slot + ", mime=" + mimeType);
                        deliverDraggedImage(slot, cached, mimeType, shareableUri);
                    } else {
                        deleteImageDragFile(cached);
                    }
                } else if (deliverGenericNativeShare(target, shortcut, mimeType, shareableUri, null)) {
                    scheduleImageDragFileDeletion(cached);
                } else {
                    deleteImageDragFile(cached);
                }
            });
        });
        Log.i(TAG, "Received workspace media drop: slot=" + slot + ", mime=" + advertisedMime);
        return true;
    }

    private boolean storeNativeTransfer(View station, Uri uri, CharSequence text,
            String mimeType, DragEvent nativeDrop) {
        RecentClipManager history = RecentClipManager.getInstance(this);
        if (uri != null && ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) {
            DragAndDropPermissions permissions;
            try {
                permissions = nativeDrop == null ? null : requestDragAndDropPermissions(nativeDrop);
            } catch (RuntimeException failure) {
                showNativeTransferResult(false);
                return false;
            }
            history.storeTransferredAttachment(uri, mimeType, stored -> {
                if (permissions != null) permissions.release();
                showNativeTransferResult(stored);
            });
        } else if (!TextUtils.isEmpty(text)) {
            history.storeTransferredText(text.toString());
            showNativeTransferResult(true);
        } else {
            return false;
        }

        setHoveredTransferStation(station);
        transferStationDropAnimating = true;
        int generation = imageDragShareAnimationGeneration;
        Drawable highlight = station.getForeground();
        if (highlight != null && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            ObjectAnimator.ofInt(highlight, "alpha", 255, 0).setDuration(220L).start();
            mainHandler.postDelayed(() -> {
                if (transferStationDropAnimating && generation == imageDragShareAnimationGeneration) {
                    hideImageDragShareTargets();
                }
            }, 220L);
        } else {
            hideImageDragShareTargets();
        }
        return true;
    }

    private void showNativeTransferResult(boolean stored) {
        if (!activityDestroyed) {
            Toast.makeText(this, stored ? R.string.transfer_station_saved : R.string.transfer_station_save_failed,
                    Toast.LENGTH_SHORT).show();
        }
    }

    private boolean deliverGenericNativeShare(NativeShareTarget target, LauncherApp app,
                                               String mimeType, Uri uri, String text) {
        Intent share = new Intent(Intent.ACTION_SEND).addCategory(Intent.CATEGORY_DEFAULT)
                .setType(mimeType).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (uri != null) {
            share.putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            share.setClipData(ClipData.newUri(getContentResolver(), "OneStep media", uri));
        } else {
            share.putExtra(Intent.EXTRA_TEXT, text);
        }
        if (target == null) {
            if (app == null) return false;
            ComponentName component = share.setPackage(app.packageName).resolveActivity(getPackageManager());
            if (component == null) return false;
            target = new NativeShareTarget(app.label, app.icon, app.packageName, component);
        }
        return launchNativeShareInContainer(target, share.setComponent(target.component));
    }

    private record CachedDragContent(File file, String mimeType) {}

    private CachedDragContent copyDragContentToCache(Uri sourceUri, String advertisedMime) {
        File directory = imageDragDirectory();
        File output = null;
        try {
            String mimeType = getContentResolver().getType(sourceUri);
            if (TextUtils.isEmpty(mimeType) || mimeType.indexOf('*') >= 0
                    || "application/octet-stream".equals(mimeType)) {
                mimeType = advertisedMime;
            }
            String extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType);
            String suffix = extension == null ? ImageFileNamePolicy.extensionForMime(mimeType)
                    : "." + extension;
            if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory()) {
                throw new IOException("Cannot create drag cache directory");
            }
            try (InputStream in = getContentResolver().openInputStream(sourceUri)) {
                if (in == null) throw new IOException("No stream for dragged content");
                output = File.createTempFile("drag_", suffix, directory);
                try (OutputStream out = new FileOutputStream(output)) {
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        out.write(buffer, 0, read);
                    }
                }
            }
            return new CachedDragContent(output, mimeType);
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "Cannot cache dragged content: " + e.getClass().getSimpleName());
            deleteImageDragFile(output);
            return null;
        }
    }

    private void deliverDraggedTextToSlot(int slot, String text) {
        if (slot < 0 || slot >= windowCapacity || TextUtils.isEmpty(text)) return;
        LauncherApp app = windowApps[slot];
        if (app == null || embeddedSlotClosing[slot]) return;
        if (embeddedHosts[slot] instanceof WorkspaceTaskHost host && !app.isHomeEntry()) {
            Intent share = new Intent(Intent.ACTION_SEND)
                    .addCategory(Intent.CATEGORY_DEFAULT)
                    .setPackage(app.packageName)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, text);
            ComponentName component = share.resolveActivity(getPackageManager());
            if (component != null && host.launchShare(share.setComponent(component))) {
                if (slot != activeMainSlot) switchMainSlot(slot, true);
                return;
            }
        }
        try {
            ClipboardManager clipboard = getSystemService(ClipboardManager.class);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("onestep-paste", text));
                Toast.makeText(this, "已复制，切到目标应用后可粘贴", Toast.LENGTH_SHORT).show();
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Cannot copy shared text", e);
        }
    }

    private void setHoveredNativeDropSlot(int slot) {
        if (slot >= 0 && isMainPaneSlot(slot)) {
            slot = -1;
        }
        if (slot == hoveredNativeDropSlot) {
            return;
        }
        hoveredNativeDropSlot = slot;
        if (workspace == null) {
            return;
        }
        Rect frame = null;
        if (slot >= 0 && slot < windowCapacity) {
            Rect[] frames = calculateWindowRects();
            frame = slot < frames.length ? frames[slot] : null;
        }
        if (frame == null || frame.isEmpty()) {
            hideNativeDropSlotHighlight();
            return;
        }
        View highlight = ensureNativeDropSlotHighlight();
        if (highlight.getParent() == nativeDropSurface) {
            int[] workspaceLocation = new int[2];
            int[] dropLocation = new int[2];
            workspace.getLocationOnScreen(workspaceLocation);
            nativeDropSurface.getLocationOnScreen(dropLocation);
            frame.offset(workspaceLocation[0] - dropLocation[0], workspaceLocation[1] - dropLocation[1]);
        }
        FrameLayout.LayoutParams params =
                (FrameLayout.LayoutParams) highlight.getLayoutParams();
        params.leftMargin = frame.left;
        params.topMargin = frame.top;
        params.width = Math.max(0, frame.width());
        params.height = Math.max(0, frame.height());
        highlight.setLayoutParams(params);
        if (highlight.getVisibility() != View.VISIBLE) {
            highlight.setVisibility(View.VISIBLE);
            highlight.setAlpha(0f);
            highlight.animate().alpha(1f).setDuration(120L).start();
        }
        performHoverHaptic(highlight);
    }

    private View ensureNativeDropSlotHighlight() {
        FrameLayout parent = nativeDropSurface != null ? nativeDropSurface : workspace;
        if (nativeDropSlotHighlight != null && nativeDropSlotHighlight.getParent() == parent) {
            return nativeDropSlotHighlight;
        }
        if (nativeDropSlotHighlight != null && nativeDropSlotHighlight.getParent() instanceof ViewGroup oldParent) {
            oldParent.removeView(nativeDropSlotHighlight);
        }
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(0x1475AA72);
        drawable.setStroke(dp(2), 0xFF75AA72);
        drawable.setCornerRadius(0f);
        View highlight = new View(this);
        highlight.setBackground(drawable);
        highlight.setClickable(false);
        highlight.setFocusable(false);
        parent.addView(highlight, new FrameLayout.LayoutParams(0, 0));
        highlight.setVisibility(View.GONE);
        nativeDropSlotHighlight = highlight;
        return highlight;
    }

    private void hideNativeDropSlotHighlight() {
        if (nativeDropSlotHighlight != null
                && nativeDropSlotHighlight.getVisibility() != View.GONE) {
            nativeDropSlotHighlight.setVisibility(View.GONE);
        }
    }

    private int findSlotForNativeContentDrop(float rawX, float rawY) {
        if (workspace == null) {
            return -1;
        }
        int[] location = new int[2];
        workspace.getLocationOnScreen(location);
        float localX = rawX - location[0];
        float localY = rawY - location[1];
        Rect[] frames = calculateWindowRects();
        for (int slot = 0; slot < windowCapacity && slot < frames.length; slot++) {
            Rect frame = frames[slot];
            if (frame == null || !frame.contains(Math.round(localX), Math.round(localY))) {
                continue;
            }
            if (windowApps[slot] != null && isWindowSlotEnabled(slot)
                    && !embeddedSlotClosing[slot]) {
                return slot;
            }
            return -1;
        }
        return -1;
    }

    private void loadOneStepSettings() {
        settingsStore = new OneStepSettingsStore(this);
        workspaceDockOptions = settingsStore.loadDockOptions();
        experimental = WorkspaceExperimentalSettings.read(this);
        OneStepSettings settings = settingsStore.load();
        topAppIconScalePct = settings.topAppIconScalePct;
        topAppStripSpacingScalePct = settings.topAppStripSpacingScalePct;
        topAppStripVerticalPaddingScalePct = settings.topAppStripVerticalPaddingScalePct;
        topComponentsVisible = settings.topComponentsVisible;
        topComponentScalePct = settings.topComponentScalePct;
        statusBarSpacingEnabled = settings.statusBarSpacingEnabled;
        bottomGestureSpacingEnabled = settings.bottomGestureSpacingEnabled;
        verticalWindowLayout = settings.verticalWindowLayout;
        sideWindowCount = settings.sideWindowCount;
        firstVisibleSideSlot = settingsStore.loadSideWindowScroll();
        int legacyCount = WorkspaceExperimentalSettings.legacyWindowCount(this);
        if (legacyCount > 0) {
            if (experimental.enabled()) {
                int mainCount = shouldUseDualMainLayout(getResources().getConfiguration()) ? 2 : 1;
                int legacySides = legacyCount - mainCount;
                experimental = experimental.unlockSideWindows(legacySides > MAX_SIDE_WINDOWS);
                sideWindowCount = sanitizeSideWindowCount(legacySides, experimental.sideWindowLimit());
                settingsStore.saveSideWindowCount(sideWindowCount);
            }
            WorkspaceExperimentalSettings.save(this, experimental);
        }
        windowCapacity = Math.max(WorkspaceWindowProtocol.NORMAL_TASK_CAPACITY, selectedSideWindowCount() + 3);
        topNavVerticalMarginScalePct = settings.topNavVerticalMarginScalePct;
        oneStepTriggerAreaScalePct = settings.oneStepTriggerAreaScalePct;
        cornerTriggerSensitivityPct = settings.cornerTriggerSensitivityPct;
        logRecordingEnabled = settings.logRecordingEnabled;
    }

    private void reconcileTopAppListConfiguration() {
        OneStepSettingsStore.TopAppListConfig config = settingsStore.loadTopAppListConfig();
        List<String> availableKeys = new ArrayList<>(launcherApps.size());
        Map<String, LauncherApp> appsByKey = new HashMap<>();
        for (LauncherApp app : launcherApps) {
            String key = app.instanceKey();
            availableKeys.add(key);
            appsByKey.put(key, app);
        }
        TopAppListPolicy.State state = TopAppListPolicy.reconcile(
                availableKeys, config.configured, config.orderedKeys, config.selectedKeys);
        List<LauncherApp> orderedCandidates = new ArrayList<>(state.orderedKeys.size());
        List<LauncherApp> selectedApps = new ArrayList<>(state.selectedKeys.size());
        for (String key : state.orderedKeys) {
            LauncherApp app = appsByKey.get(key);
            if (app == null) {
                continue;
            }
            orderedCandidates.add(app);
            if (state.selectedKeys.contains(key)) {
                selectedApps.add(app);
            }
        }
        orderedTopAppCandidates = orderedCandidates;
        topAppStripApps = selectedApps;
        selectedTopAppInstanceKeys = new LinkedHashSet<>(state.selectedKeys);
        Set<String> pinnedSaved = settingsStore.loadTopAppPinnedKeys();
        Set<String> pinned = new LinkedHashSet<>();
        for (String key : state.orderedKeys) {
            if (pinnedSaved.contains(key)) {
                pinned.add(key);
            }
        }
        topAppPinnedInstanceKeys = pinned;
    }

    private void saveTopAppPinnedKeys(Set<String> keys) {
        topAppPinnedInstanceKeys = keys == null
                ? Collections.emptySet() : new LinkedHashSet<>(keys);
        settingsStore.saveTopAppPinnedKeys(topAppPinnedInstanceKeys);
        updateSettingsPageViews();
        updateShortcutAppStatuses();
    }

    private List<String> orderTopAppKeysForStrip(List<String> savedOrder) {
        List<String> pinned = new ArrayList<>();
        List<String> rest = new ArrayList<>();
        for (String key : savedOrder) {
            if (topAppPinnedInstanceKeys.contains(key)) {
                pinned.add(key);
            } else {
                rest.add(key);
            }
        }
        int mode = settingsStore.loadTopAppSortMode();
        if (mode == 1) {
            Map<String, Long> lastUsed = topAppLastUsedCache;
            Map<String, Integer> launchCounts = topAppLaunchCountCache;
            Map<String, String> pkgByKey = topAppPackageByKey();
            rest.sort((left, right) -> {
                String leftPkg = pkgByKey.getOrDefault(left, "");
                String rightPkg = pkgByKey.getOrDefault(right, "");
                int leftCount = launchCounts.getOrDefault(leftPkg, 0);
                int rightCount = launchCounts.getOrDefault(rightPkg, 0);
                if (leftCount != rightCount) {
                    return leftCount < rightCount ? 1 : -1;
                }
                long leftTime = lastUsed.getOrDefault(leftPkg, 0L);
                long rightTime = lastUsed.getOrDefault(rightPkg, 0L);
                if (leftTime != rightTime) {
                    return leftTime < rightTime ? 1 : -1;
                }
                return left.compareToIgnoreCase(right);
            });
        } else if (mode == 2) {
            Map<String, String> labels = topAppLabelByKey();
            rest.sort((left, right) -> {
                int byLabel = labels.getOrDefault(left, left)
                        .compareToIgnoreCase(labels.getOrDefault(right, right));
                return byLabel != 0 ? byLabel : left.compareToIgnoreCase(right);
            });
        }
        List<String> result = new ArrayList<>(pinned);
        result.addAll(rest);
        return result;
    }

    private Map<String, String> topAppPackageByKey() {
        Map<String, String> pkgByKey = new HashMap<>();
        for (LauncherApp app : orderedTopAppCandidates) {
            pkgByKey.putIfAbsent(app.instanceKey(), app.packageName);
        }
        for (LauncherApp app : launcherApps) {
            pkgByKey.putIfAbsent(app.instanceKey(), app.packageName);
        }
        return pkgByKey;
    }

    private static final class TopAppUsageStats {
        final Map<String, Long> lastUsed = new HashMap<>();
        final Map<String, Integer> launchCounts = new HashMap<>();
    }

    private TopAppUsageStats queryTopAppUsageStatsSystem() {
        TopAppUsageStats result = new TopAppUsageStats();
        try {
            UsageStatsManager manager = (UsageStatsManager)
                    getSystemService(Context.USAGE_STATS_SERVICE);
            if (manager == null) {
                return result;
            }
            long now = System.currentTimeMillis();
            UsageEvents events = manager.queryEvents(
                    now - 14L * 24L * 60L * 60L * 1000L, now);
            UsageEvents.Event event = new UsageEvents.Event();
            String lastBackgroundedPackage = null;
            String lastResumedPackage = null;
            long lastResumedTime = 0L;
            while (events != null && events.hasNextEvent()) {
                events.getNextEvent(event);
                int eventType = event.getEventType();
                String pkg = event.getPackageName();
                if (pkg == null) {
                    continue;
                }
                boolean countsAsLaunch = false;
                if (eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                    boolean repeatResume = pkg.equals(lastResumedPackage)
                            && event.getTimeStamp() - lastResumedTime < 2000L;
                    if (!pkg.equals(lastBackgroundedPackage) && !repeatResume) {
                        countsAsLaunch = true;
                    }
                    lastResumedPackage = pkg;
                    lastResumedTime = event.getTimeStamp();
                } else if (eventType == UsageEvents.Event.ACTIVITY_PAUSED) {
                    lastBackgroundedPackage = pkg;
                }
                if (!countsAsLaunch) {
                    continue;
                }
                result.launchCounts.merge(pkg, 1, Integer::sum);
                Long prev = result.lastUsed.get(pkg);
                if (prev == null || event.getTimeStamp() > prev) {
                    result.lastUsed.put(pkg, event.getTimeStamp());
                }
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Query usage events failed", e);
        }
        return result;
    }

    private boolean ensureUsageStatsAccess() {
        try {
            
            
            ShellCommandResult result = runMainPrivilegedCommand(
                    "appops set --user 0 " + BuildConfig.APPLICATION_ID + " GET_USAGE_STATS allow",
                    "grant usage stats access for app frequency sort", true);
            boolean granted = result != null && result.isSuccess();
            if (granted) {
                Log.i(TAG, "Usage stats access granted via appops");
            }
            return granted;
        } catch (RuntimeException e) {
            Log.w(TAG, "Ensure usage stats access failed", e);
            return false;
        }
    }

    private long lastTopAppUsageQueryAt = -30_000L;

    private void refreshTopAppUsageAsync() {
        if (topAppUsageQueryPending) {
            return;
        }
        topAppUsageQueryPending = true;
        lastTopAppUsageQueryAt = SystemClock.uptimeMillis();
        mediaRootExecutor.execute(() -> {
            TopAppUsageStats data = queryTopAppUsageStatsSystem();
            if (data.lastUsed.isEmpty() && !usageStatsAccessEnsured) {
                usageStatsAccessEnsured = ensureUsageStatsAccess();
                if (usageStatsAccessEnsured) {
                    data = queryTopAppUsageStatsSystem();
                }
            }
            TopAppUsageStats resolved = data;
            mainHandler.post(() -> {
                topAppUsageQueryPending = false;
                topAppLastUsedCache = resolved.lastUsed;
                topAppLaunchCountCache = resolved.launchCounts;
                Log.i(TAG, "FREQDBG usage refreshed: packages=" + resolved.lastUsed.size()
                        + " sortMode=" + settingsStore.loadTopAppSortMode());
                updateShortcutAppStatuses();
                
                
                updateSettingsPageViews();
            });
        });
    }

    private Map<String, Long> queryTopAppLastUsedWithAccess() {
        TopAppUsageStats data = queryTopAppUsageStatsSystem();
        if (data.lastUsed.isEmpty() && !usageStatsAccessEnsured) {
            usageStatsAccessEnsured = ensureUsageStatsAccess();
            if (usageStatsAccessEnsured) {
                data = queryTopAppUsageStatsSystem();
            }
        }
        topAppLastUsedCache = data.lastUsed;
        topAppLaunchCountCache = data.launchCounts;
        return data.lastUsed;
    }

    private Map<String, String> topAppLabelByKey() {
        Map<String, String> labels = new HashMap<>();
        for (LauncherApp app : orderedTopAppCandidates) {
            labels.putIfAbsent(app.instanceKey(),
                    app.label == null ? "" : app.label);
        }
        for (LauncherApp app : launcherApps) {
            labels.putIfAbsent(app.instanceKey(),
                    app.label == null ? "" : app.label);
        }
        return labels;
    }

    private void saveTopAppListConfiguration(
            List<String> orderedKeys, Set<String> selectedKeys, boolean manualOrder) {
        if (manualOrder) settingsStore.saveTopAppSortMode(0);
        settingsStore.saveTopAppListConfig(orderedKeys, selectedKeys);
        reconcileTopAppListConfiguration();
        updateSettingsPageViews();
        updateShortcutAppStatuses();
    }

    private void applyTopAppListSortMode(int mode) {
        settingsStore.saveTopAppSortMode(mode);
        OneStepSettingsStore.TopAppListConfig config = settingsStore.loadTopAppListConfig();
        if (!config.configured || config.orderedKeys.size() < 2) {
            updateSettingsPageViews();
            return;
        }
        List<String> ordered = new ArrayList<>(config.orderedKeys);
        if (mode == 1) {
            
            applyFrequencyTopAppListSortAsync();
            return;
        } else if (mode == 2) {
            
            Map<String, String> labels = topAppLabelByKey();
            Collections.sort(ordered, (left, right) -> {
                int byLabel = labels.getOrDefault(left, left)
                        .compareToIgnoreCase(labels.getOrDefault(right, right));
                return byLabel != 0 ? byLabel : left.compareToIgnoreCase(right);
            });
        }
        settingsStore.saveTopAppListConfig(ordered, config.selectedKeys);
        reconcileTopAppListConfiguration();
        updateSettingsPageViews();
        updateShortcutAppStatuses();
    }

    private void applyFrequencyTopAppListSortAsync() {
        if (topAppUsageQueryPending) {
            return;
        }
        topAppUsageQueryPending = true;
        mediaRootExecutor.execute(() -> {
            TopAppUsageStats data = queryTopAppUsageStatsSystem();
            if (data.lastUsed.isEmpty() && !usageStatsAccessEnsured) {
                usageStatsAccessEnsured = ensureUsageStatsAccess();
                if (usageStatsAccessEnsured) {
                    data = queryTopAppUsageStatsSystem();
                }
            }
            final TopAppUsageStats resolved = data;
            mainHandler.post(() -> {
                topAppUsageQueryPending = false;
                topAppLastUsedCache = resolved.lastUsed;
                topAppLaunchCountCache = resolved.launchCounts;
                if (settingsStore.loadTopAppSortMode() != 1) return;
                OneStepSettingsStore.TopAppListConfig current = settingsStore.loadTopAppListConfig();
                List<String> ordered = new ArrayList<>(current.orderedKeys);
                Map<String, String> pkgByKey = topAppPackageByKey();
                Collections.sort(ordered, (left, right) -> {
                    long leftTime = resolved.lastUsed.getOrDefault(
                            pkgByKey.getOrDefault(left, ""), 0L);
                    long rightTime = resolved.lastUsed.getOrDefault(
                            pkgByKey.getOrDefault(right, ""), 0L);
                    if (leftTime != rightTime) {
                        return leftTime < rightTime ? 1 : -1;
                    }
                    return left.compareToIgnoreCase(right);
                });
                settingsStore.saveTopAppListConfig(ordered, current.selectedKeys);
                reconcileTopAppListConfiguration();
                updateSettingsPageViews();
                updateShortcutAppStatuses();
            });
        });
    }

    private String resolveDefaultHomeComponentKey() {
        try {
            
            
            Intent homeIntent = new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_HOME);
            ResolveInfo resolved = getPackageManager()
                    .resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY);
            if (resolved != null && resolved.activityInfo != null
                    && resolved.activityInfo.packageName != null
                    && !resolved.activityInfo.packageName.equals("android")) {
                return new ComponentName(
                        resolved.activityInfo.packageName,
                        resolved.activityInfo.name).flattenToString();
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Resolve default home failed", e);
        }
        return null;
    }

    private List<LauncherApp> loadDefaultHomeCandidates() {
        if (launcherAppRepository == null) {
            return Collections.emptyList();
        }
        try {
            return launcherAppRepository.loadDefaultHomeApps();
        } catch (RuntimeException e) {
            Log.w(TAG, "Loading default HOME candidates failed", e);
            return Collections.emptyList();
        }
    }

    private void setDefaultHomeWithRoot(
            LauncherApp app, SettingsPanelController.DefaultHomeResultCallback callback) {
        if (app == null || callback == null) {
            return;
        }
        hookSettingsExecutor.execute(() -> {
            String targetPackage = mainShellQuote(app.packageName);
            String targetComponent = mainShellQuote(app.componentKey());
            int userId = app.userId();
            String command = "target_package=" + targetPackage + "\n"
                    + "target_component=" + targetComponent + "\n"
                    + "user_id=" + userId + "\n"
                    + "set_output=\"$(cmd package set-home-activity --user \"$user_id\" "
                    + "\"$target_component\" 2>&1)\"\n"
                    + "set_status=$?\n"
                    + "if [ \"$set_status\" -ne 0 ]; then\n"
                    + "  cmd role add-role-holder --user \"$user_id\" "
                    + "android.app.role.HOME \"$target_package\" 0 >/dev/null 2>&1\n"
                    + "fi\n"
                    + "attempt=0\n"
                    + "while [ \"$attempt\" -lt 10 ]; do\n"
                    + "  resolved=\"$(cmd package resolve-activity --brief --user "
                    + "\"$user_id\" -a android.intent.action.MAIN "
                    + "-c android.intent.category.HOME 2>&1)\"\n"
                    + "  case \"$resolved\" in\n"
                    + "    *\"$target_package/\"*) printf '%s\\n' \"$resolved\"; exit 0 ;;\n"
                    + "  esac\n"
                    + "  attempt=$((attempt + 1))\n"
                    + "  sleep 0.1\n"
                    + "done\n"
                    + "printf '%s\\n%s\\n' \"$set_output\" \"$resolved\"\n"
                    + "exit 1";
            ShellCommandResult result = runMainPrivilegedCommand(
                    command, "set default HOME to " + app.componentKey(), true);
            String message = result.isSuccess()
                    ? "已将“" + app.label + "”设为默认桌面"
                    : "设置“" + app.label + "”为默认桌面失败";
            mainHandler.post(() -> {
                if (!activityDestroyed) {
                    callback.onResult(result.isSuccess(), message);
                }
            });
        });
    }

    private void enableHyperOsGestureNavigation(
            SettingsPanelController.DefaultHomeResultCallback callback) {
        if (callback == null) {
            return;
        }
        hookSettingsExecutor.execute(() -> {
            String command = "marker_written=0\n"
                    + "state_helper=\n"
                    + "for module_dir in /data/adb/modules/vanstep_ksu_privapp /data/adb/modules/vanstep_magisk_privapp; do\n"
                    + "  if [ -d \"$module_dir\" ] && [ ! -e \"$module_dir/disable\" ] "
                    + "&& [ ! -e \"$module_dir/remove\" ]; then\n"
                    + "    mkdir -p \"$module_dir/hook-config\"\n"
                    + "    : > \"$module_dir/hook-config/enable-hyperos-third-party-gesture\"\n"
                    + "    chmod 0600 \"$module_dir/hook-config/enable-hyperos-third-party-gesture\"\n"
                    + "    if [ -x \"$module_dir/module-state.sh\" ]; then\n"
                    + "      state_helper=\"$module_dir/module-state.sh\"\n"
                    + "    fi\n"
                    + "    marker_written=1\n"
                    + "    break\n"
                    + "  fi\n"
                    + "done\n"
                    + "if [ -n \"$state_helper\" ]; then\n"
                    + "  \"$state_helper\" snapshot-navigation >/dev/null 2>&1\n"
                    + "fi\n"
                    + "settings put global force_fsg_nav_bar 1\n"
                    + "fsg_mode=\"$(settings get global force_fsg_nav_bar 2>/dev/null)\"\n"
                    + "if [ \"$fsg_mode\" = \"1\" ]; then\n"
                    + "  printf 'force_fsg_nav_bar=%s\\nmarker=%s\\n' "
                    + "\"$fsg_mode\" \"$marker_written\"\n"
                    + "  exit 0\n"
                    + "fi\n"
                    + "printf 'force_fsg_nav_bar=%s\\nmarker=%s\\n' "
                    + "\"$fsg_mode\" \"$marker_written\"\n"
                    + "exit 1";
            ShellCommandResult result = runMainPrivilegedCommand(
                    command, "enable HyperOS gesture navigation", true);
            String message = result.isSuccess()
                    ? "已启用 HyperOS 全面屏手势"
                    : "HyperOS 全面屏手势开关写入失败";
            mainHandler.post(() -> {
                if (!activityDestroyed) {
                    callback.onResult(result.isSuccess(), message);
                }
            });
        });
    }

    private OneStepSettingsPage createSettingsPanelController() {
        return new OneStepSettingsPage(this, new SettingsPanelController.Callbacks() {
            @Override public OneStepWindowView activeMainWindowView() {
                return activeMainSlot >= 0 && activeMainSlot < windowViews.length
                        ? windowViews[activeMainSlot] : null;
            }
            @Override public GradientDrawable panelBackground(
                    int fillColor, int strokeColor, float radius) {
                return makePanelBackground(fillColor, strokeColor, radius);
            }
            @Override public ImageView navigationIcon(int drawableResId, String description) {
                return createTopNavImageControl(drawableResId, description);
            }
            @Override public void applyBackground(ImageView target) {
                applyCurrentListBackground(target);
            }
            @Override public void pickBackground() { pickBackgroundFromGallery(); }
            @Override public boolean backgroundBlurEnabled() {
                return settingsStore.isBackgroundBlurEnabled();
            }
            @Override public void saveBackgroundBlurEnabled(boolean enabled) {
                settingsStore.saveBackgroundBlurEnabled(enabled);
                if (oneStepBackgroundView != null) oneStepBackgroundView.setBlurEnabled(enabled);
            }
            @Override public OneStepSettingsStore.DockOptions dockOptions() {
                return workspaceDockOptions;
            }
            @Override public void saveDockOptions(OneStepSettingsStore.DockOptions options) {
                OneStepSettingsStore.DockOptions previous = workspaceDockOptions;
                workspaceDockOptions = options;
                settingsStore.saveDockOptions(options);
                if (previous.glass() != options.glass()) applyWorkspaceDockAppearance();
                if (isWorkspaceDockActive() && (previous.hideComponents() != options.hideComponents()
                        || previous.hideAppList() != options.hideAppList())) {
                    boolean oldMediaPageEnabled = topMediaPageEnabled();
                    if (previous.hideComponents() != options.hideComponents()) topComponentsQuickVisible = null;
                    if (directlyFocusedSlot >= 0 && !shouldShowWindowSlot(directlyFocusedSlot)) {
                        directlyFocusedSlot = -1;
                    }
                    if (oldMediaPageEnabled != topMediaPageEnabled()) rebuildTopChromeContent();
                    else applyWindowLayout(false);
                }
            }
            @Override public void previewCornerTrigger() { showCornerTriggerPreview(); }
            @Override public int oneStepTriggerAreaScalePct() {
                return oneStepTriggerAreaScalePct;
            }
            @Override public int cornerTriggerSensitivityPct() {
                return cornerTriggerSensitivityPct;
            }
            @Override public int topNavVerticalMarginScalePct() {
                return topNavVerticalMarginScalePct;
            }
            @Override public int topAppIconScalePct() { return topAppIconScalePct; }
            @Override public int topAppStripSpacingScalePct() {
                return topAppStripSpacingScalePct;
            }
            @Override public int topAppStripVerticalPaddingScalePct() {
                return topAppStripVerticalPaddingScalePct;
            }
            @Override public int topComponentScalePct() { return topComponentScalePct; }
            @Override public boolean topComponentsVisible() { return topComponentsVisible; }
            @Override public boolean statusBarSpacingEnabled() {
                return statusBarSpacingEnabled;
            }
            @Override public boolean bottomGestureSpacingEnabled() {
                return bottomGestureSpacingEnabled;
            }
            @Override public boolean windowImeEnabled() {
                return settingsStore.isWindowImeEnabled();
            }
            @Override public void saveWindowImeEnabled(boolean enabled) {
                settingsStore.saveWindowImeEnabled(enabled);
                if (workspaceTaskClient != null) workspaceTaskClient.setWindowImeEnabled(enabled);
            }
            @Override public boolean verticalWindowLayout() { return verticalWindowLayout; }
            @Override public boolean logRecordingEnabled() { return logRecordingEnabled; }
            @Override public int sideWindowCount() { return selectedSideWindowCount(); }
            @Override public int maxSideWindowCount() { return experimental.sideWindowLimit(); }
            @Override public List<LauncherApp> topAppCandidates() {
                return new ArrayList<>(orderedTopAppCandidates);
            }
            @Override public Set<String> selectedTopAppInstanceKeys() {
                return new LinkedHashSet<>(selectedTopAppInstanceKeys);
            }
            @Override public void saveTopAppList(
                    List<String> orderedKeys, Set<String> selectedKeys, boolean manualOrder) {
                MainActivity.this.saveTopAppListConfiguration(orderedKeys, selectedKeys, manualOrder);
            }
            @Override public void setWorkspaceSettingsEditing(boolean editing) {
                workspaceSettingsEditing = editing;
                updateSettingsInputWindow();
                if (editing && isInternalSettingsSlot(activeMainSlot) && !exitOneStepPending
                        && workspaceTaskClient != null) {
                    workspaceTaskClient.focusWorkspaceSettings();
                }
            }
            @Override public void onSettingsClosed() {
                workspaceSettingsEditing = false;
                updateSettingsInputWindow();
                if (multiWindowMode && (experimental.enabled() || pinnedWindowSlot >= 0) && !exitOneStepPending) {
                    int preferred = settingsReturnSlot;
                    workspace.post(() -> settleExperimentalSettingsClose(preferred));
                }
                settingsReturnSlot = -1;
            }
            @Override public float workspaceLayoutAspect() {
                Rect area = workspaceWindowArea();
                return area.width() / (float) Math.max(1, area.height());
            }
            @Override public List<Rect> workspaceLayoutDefaults() {
                return WorkspaceExperimentalLayout.normalizedFrames(calculateBaseWindowRects(true, false),
                        workspaceWindowArea(), experimentalLayoutSlots());
            }
            @Override public void applyExperimentalWorkspace(WorkspaceExperimentalSettings.Config config) {
                MainActivity.this.applyExperimentalWorkspace(config);
            }
            @Override public int topAppListSortMode() {
                return settingsStore.loadTopAppSortMode();
            }
            @Override public void applyTopAppListSortMode(int mode) {
                MainActivity.this.applyTopAppListSortMode(mode);
            }
            @Override public String defaultHomeComponentKey() {
                return MainActivity.this.resolveDefaultHomeComponentKey();
            }
            @Override public Set<String> topAppPinnedKeys() {
                return new LinkedHashSet<>(topAppPinnedInstanceKeys);
            }
            @Override public void saveTopAppPinnedKeys(Set<String> keys) {
                MainActivity.this.saveTopAppPinnedKeys(keys);
            }
            @Override public List<SettingsPanelController.ShareTargetEntry> shareTargetEntries() {
                return MainActivity.this.loadShareTargetEntries();
            }
            @Override public void saveShareTargetLayout(
                    List<String> order, Set<String> pinned) {
                MainActivity.this.saveShareTargetLayout(order, pinned);
            }
            @Override public Map<String, Long> topAppLastUsedCached() {
                return topAppLastUsedCache;
            }
            @Override public Map<String, Integer> topAppLaunchCountsCached() {
                return topAppLaunchCountCache;
            }
            @Override public Map<String, Long> queryTopAppLastUsedSync() {
                return queryTopAppLastUsedWithAccess();
            }
            @Override public Map<String, Integer> queryTopAppLaunchCountsSync() {
                queryTopAppLastUsedWithAccess();
                return topAppLaunchCountCache;
            }
            @Override public List<LauncherApp> defaultHomeCandidates() {
                return MainActivity.this.loadDefaultHomeCandidates();
            }
            @Override public void setDefaultHome(
                    LauncherApp app,
                    SettingsPanelController.DefaultHomeResultCallback callback) {
                MainActivity.this.setDefaultHomeWithRoot(app, callback);
            }
            @Override public void enableHyperOsGestureNavigation(
                    SettingsPanelController.DefaultHomeResultCallback callback) {
                MainActivity.this.enableHyperOsGestureNavigation(callback);
            }
            @Override public void saveOneStepTriggerAreaScale(int value) {
                MainActivity.this.saveOneStepTriggerAreaScale(value);
            }
            @Override public void saveCornerTriggerSensitivity(int value) {
                MainActivity.this.saveCornerTriggerSensitivity(value);
            }
            @Override public void saveTopNavVerticalMarginScale(int value) {
                MainActivity.this.saveTopNavVerticalMarginScale(value);
            }
            @Override public void saveTopAppIconScale(int value) {
                MainActivity.this.saveTopAppIconScale(value);
            }
            @Override public void saveTopAppStripSpacingScale(int value) {
                MainActivity.this.saveTopAppStripSpacingScale(value);
            }
            @Override public void saveTopAppStripVerticalPaddingScale(int value) {
                MainActivity.this.saveTopAppStripVerticalPaddingScale(value);
            }
            @Override public void saveTopComponentsVisible(boolean visible) {
                MainActivity.this.saveTopComponentsVisible(visible);
            }
            @Override public void saveTopComponentScale(int value) {
                MainActivity.this.saveTopComponentScale(value);
            }
            @Override public void saveStatusBarSpacingEnabled(boolean enabled) {
                MainActivity.this.saveStatusBarSpacingEnabled(enabled);
            }
            @Override public void saveBottomGestureSpacingEnabled(boolean enabled) {
                MainActivity.this.saveBottomGestureSpacingEnabled(enabled);
            }
            @Override public void saveVerticalWindowLayout(boolean enabled) {
                MainActivity.this.saveVerticalWindowLayout(enabled);
            }
            @Override public void saveLogRecordingEnabled(boolean enabled) {
                MainActivity.this.saveLogRecordingEnabled(enabled);
            }
            @Override public void saveSideWindowCount(int count) {
                MainActivity.this.saveSideWindowCount(count);
            }
            @Override public void exportSessionLog(String diagnosticSummary) {
                MainActivity.this.exportSessionLog(diagnosticSummary);
            }
            @Override public void onVanStepDisabled() {
                leaveDisabledWorkspace();
            }
            @Override public boolean rootAuthorizationGranted() {
                return persistentRootShell.hasConfirmedRootAccess();
            }
            @Override public void requestRootAuthorization(
                    SettingsPanelController.RootAuthorizationResultCallback callback) {
                MainActivity.this.requestRootAuthorization(callback);
            }
            @Override public boolean openKernelSuManager() {
                return MainActivity.this.openKernelSuManager();
            }
            @Override public boolean workspaceConnected() {
                return workspaceTaskClient != null && workspaceTaskClient.isConnected();
            }
        });
    }

    private TopPanelController createTopPanelController() {
        return new TopPanelController(this, mediaRootExecutor,
                new TopPanelController.Callbacks() {
            @Override public boolean deferWindowSwitchUiWork(int flags) {
                return MainActivity.this.deferWindowSwitchUiWork(flags);
            }
            @Override public boolean pipActive() { return pipActive; }
            @Override public Rect pipRestoreBounds() { return new Rect(pipRestoreBounds); }
            @Override public boolean topComponentsVisible() { return topMediaPageEnabled(); }
            @Override public boolean activityDestroyed() { return activityDestroyed; }
            @Override public void rebuildTopChromeContent() {
                MainActivity.this.rebuildTopChromeContent();
            }
            @Override public void setTopChromeVisible(boolean visible, boolean animate) {
                MainActivity.this.setTopChromeVisible(visible, animate);
            }
            @Override public void schedulePipDockBoundsUpdate() {
                MainActivity.this.schedulePipDockBoundsUpdate();
            }
            @Override public ShellCommandResult runPrivilegedCommand(
                    String command, String description, boolean logOutput) {
                return runMainPrivilegedCommand(command, description, logOutput);
            }
            @Override public String shellQuote(String value) {
                return mainShellQuote(value);
            }
            @Override public GradientDrawable panelBackground(
                    int fillColor, int strokeColor, float radius) {
                return makePanelBackground(fillColor, strokeColor, radius);
            }
            @Override public int topMediaPlayerTopMargin() {
                return getTopMediaPlayerTopMargin();
            }
            @Override public int topMediaPlayerHeight() {
                return getTopMediaPlayerHeight(topMediaAreaHeight());
            }
            @Override public int topMediaAreaHeight() {
                // Keep the pager measured at its full height; motion clips the view,
                // while the workspace uses the final height for its destination bounds.
                return topComponentMotion == null ? getTopMediaAreaHeight() : topComponentMotion.fullHeight;
            }
            @Override public int pipDockTopInset() { return getPipDockTopInset(); }
            @Override public FrameLayout rootContainer() { return rootContainer; }
            @Override public LauncherApp createLauncherApp(String packageName) {
                return createLauncherAppForPackage(packageName);
            }
            @Override public void addOrFocusApp(LauncherApp app) {
                MainActivity.this.addOrFocusApp(app);
            }
            @Override public void showTopRegionContent(
                    ContentView.ContentType contentType) {
                showLegacyRegionContent(contentType);
            }
            @Override public void onPinnedComponentVisibilityChanged() { schedulePinnedStripUpdate(); }
            @Override public boolean canResizePinnedStrip() {
                return MainActivity.this.canResizePinnedStrip();
            }
            @Override public int pinnedStripHeight() { return getTopMediaAreaHeight(); }
            @Override public void onPinnedStripResize(int height) {
                if (!canResizePinnedStrip()) return;
                boolean portrait = !pinnedContentIsLandscape();
                int min = portrait ? compactPinnedStripHeight() : getConfiguredTopMediaAreaHeight();
                int adjusted = Math.max(min, Math.min(maxPinnedStripHeight(portrait), height));
                if (adjusted == (portrait ? portraitPinHeight : landscapePinHeight)) return;
                if (workspaceTaskClient != null) workspaceTaskClient.deferCanvasForPinnedResize();
                if (portrait) portraitPinHeight = adjusted;
                else landscapePinHeight = adjusted;
                schedulePinnedStripUpdate();
            }
            @Override public void onPinnedStripToggle() {
                if (!canResizePinnedStrip()) return;
                if (pinnedContentIsLandscape()) {
                    int base = getConfiguredTopMediaAreaHeight();
                    landscapePinHeight = getTopMediaAreaHeight() > base + dp(2) ? base : 0;
                } else {
                    int compact = compactPinnedStripHeight();
                    int preferred = defaultPortraitPinnedHeight(compact);
                    int expanded = maxPinnedStripHeight(true);
                    int threshold = preferred + (expanded - preferred) / 3;
                    portraitPinHeight = getTopMediaAreaHeight() > threshold ? compact : expanded;
                }
                schedulePinnedStripUpdate();
            }
            @Override public int dp(float value) { return MainActivity.this.dp(value); }
        });
    }

    private WindowAnimationController createWindowAnimationController() {
        return new WindowAnimationController(new WindowAnimationController.Callbacks() {
            @Override public OneStepWindowView[] windowViews() { return windowViews; }
            @Override public EmbeddedAppHost[] embeddedHosts() { return embeddedHosts; }
            @Override public LauncherApp[] windowApps() { return windowApps; }
            @Override public ViewGroup workspace() { return workspace; }
            @Override public Handler mainHandler() { return mainHandler; }
            @Override public int activeMainSlot() { return activeMainSlot; }
            @Override public void beginCriticalSection() {
                beginWindowSwitchAnimationCriticalSection();
            }
            @Override public void applyWindowZOrder() {
                MainActivity.this.applyWindowZOrder();
            }
            @Override public void refreshAllEmbeddedSlotLayouts() {
                MainActivity.this.refreshAllEmbeddedSlotLayouts();
            }
            @Override public void scheduleDeferredWorkFlush() {
                scheduleDeferredWindowSwitchWorkFlush();
            }
        });
    }

    private int getCornerTriggerSizePx() {
        return dp(oneStepTriggerAreaSizeDp(oneStepTriggerAreaScalePct));
    }

    private int getCornerTriggerDistancePx() {
        return Math.max(1, Math.round(dp(CORNER_TRIGGER_DISTANCE_DEFAULT_DP)
                * 100f / Math.max(1, cornerTriggerSensitivityPct)));
    }

    private Uri getSelectedBackgroundUri() {
        return settingsStore == null ? null : settingsStore.getBackgroundUri();
    }

    @SuppressLint("MissingPermission")
    private Drawable loadCurrentListBackgroundDrawable() {
        Uri selectedUri = getSelectedBackgroundUri();
        if (selectedUri != null) {
            try (InputStream inputStream = getContentResolver().openInputStream(selectedUri)) {
                Drawable drawable = Drawable.createFromStream(inputStream, selectedUri.toString());
                if (drawable != null) {
                    return drawable;
                }
            } catch (IOException | RuntimeException ignored) {
            }
        }
        try {
            return WallpaperManager.getInstance(this).getDrawable();
        } catch (RuntimeException e) {
            return makeWallpaperFallback();
        }
    }

    private void applyCurrentListBackground(ImageView target) {
        target.setScaleType(ImageView.ScaleType.CENTER_CROP);
        target.setImageDrawable(loadCurrentListBackgroundDrawable());
    }

    private void refreshTopChromeBackground() {
        if (oneStepBackgroundView != null) {
            oneStepBackgroundView.refreshBackground();
        }
    }

    private boolean isDisplayedMainDesktopSlot(int slot) {
        if (slot < 0 || slot >= windowCapacity || embeddedSlotClosing[slot]) {
            return false;
        }
        LauncherApp app = windowApps[slot];
        return app != null && app.isHomeEntry();
    }

    private int findDisplayedMainDesktopSlot() {
        // The real desktop is kept as a workspace task when another app is opened.
        if (workspaceTaskClient != null) return -1;
        if (isDisplayedMainDesktopSlot(activeMainSlot)) {
            return activeMainSlot;
        }
        int otherMainSlot = getOtherMainSlot(activeMainSlot);
        if (otherMainSlot >= 0 && isDisplayedMainDesktopSlot(otherMainSlot)) {
            return otherMainSlot;
        }
        for (int slot : sideSlotOrder) {
            if (isWindowSlotEnabled(slot) && isDisplayedMainDesktopSlot(slot)) {
                return slot;
            }
        }
        return -1;
    }

    private void showInternalSettingsPage() {
        dumpSlotState("showSettingsPage");
        if (!multiWindowMode || exitOneStepPending || settingsPanelController == null || activeMainSlot < 0
                || activeMainSlot >= windowCapacity || isWindowAnimationRunning()
                || mainSlotSwitchPendingSlot >= 0 || mainContentReplacementPendingSlot >= 0
                || pendingMainAppStartSlot >= 0 || pendingInternalSettingsSlot >= 0) {
            return;
        }
        if (isInternalSettingsVisible()) {
            int settingsSlot = findInternalSettingsSlot();
            if (settingsSlot >= 0 && settingsSlot != activeMainSlot) {
                switchMainSlot(settingsSlot, true);
            } else {
                settingsPanelController.showInWindow(windowViews[activeMainSlot]);
            }
            return;
        }
        settingsReturnSlot = workspaceInteractiveSlot();
        directlyFocusedSlot = -1;
        int emptySideSlot = findEmptySideSlot();
        AppLaunchPlacement placement = AppLaunchPlacement.decide(
                activeMainSlot, windowApps[activeMainSlot] != null, emptySideSlot);
        if (placement.action == AppLaunchPlacement.Action.START_IN_SIDE_AND_PROMOTE) {
            stageInternalSettingsForMainPromotion(placement.targetSlot);
            return;
        }
        if (placement.action == AppLaunchPlacement.Action.REPLACE_MAIN) {
            replaceMainWithInternalSettings();
            return;
        }
        settingsPanelController.showInWindow(windowViews[activeMainSlot]);
        animateInternalSettingsAppear(activeMainSlot);
    }

    private void settleExperimentalSettingsClose(int preferred) {
        if (activityDestroyed || !multiWindowMode || exitOneStepPending || isInternalSettingsVisible()
                || isWindowAnimationRunning()) return;
        if (!hasWindowContent(activeMainSlot) && mainSlotSwitchPendingSlot < 0
                && mainContentReplacementPendingSlot < 0) {
            int next = findVisibleWorkspaceTaskSlot(preferred);
            if (next >= 0) {
                boolean wasMainPane = isMainPaneSlot(next);
                switchMainSlot(next, false);
                if (!wasMainPane && activeMainSlot == next) return;
            }
        }
        applyWindowLayout(false);
    }

    private int findVisibleWorkspaceTaskSlot(int preferred) {
        if (preferred != pinnedWindowSlot && isLiveWorkspaceSlot(preferred)) return preferred;
        int desktop = workspaceDesktopSlot();
        if (isLiveWorkspaceSlot(desktop)) return desktop;
        for (int slot = 0; slot < windowCapacity; slot++) {
            if (slot != pinnedWindowSlot && isLiveWorkspaceSlot(slot)) return slot;
        }
        return -1;
    }

    private boolean isLiveWorkspaceSlot(int slot) {
        return slot >= 0 && slot < windowCapacity && isWindowSlotEnabled(slot) && !embeddedSlotClosing[slot]
                && embeddedHosts[slot] instanceof WorkspaceTaskHost host && host.hasTask();
    }

    private void promoteWorkspaceMainSlot(int slot) {
        if (slot == activeMainSlot) return;
        if (!isMainPaneSlot(slot)) {
            int index = sideSlotOrder.indexOf(slot);
            if (index < 0) return;
            sideSlotOrder.set(index, activeMainSlot);
            if (activeMainSlot == firstMainSlot) firstMainSlot = slot;
            else secondMainSlot = slot;
        }
        activeMainSlot = slot;
    }

    private void hideInternalSettingsPage() {
        pendingInternalSettingsSlot = -1;
        if (settingsPanelController != null) settingsPanelController.hide();
    }

    private boolean isInternalSettingsVisible() {
        return settingsPanelController != null && settingsPanelController.isVisible();
    }

    private boolean isInternalSettingsSlot(int slot) {
        return settingsPanelController != null && slot >= 0 && slot < windowCapacity
                && settingsPanelController.isShownInWindow(windowViews[slot]);
    }

    private int findInternalSettingsSlot() {
        for (int slot = 0; slot < windowCapacity; slot++) {
            if (isInternalSettingsSlot(slot)) {
                return slot;
            }
        }
        return -1;
    }

    private void updateSettingsPageViews() {
        if (settingsPanelController != null) {
            settingsPanelController.refresh();
        }
    }

    private void saveOneStepTriggerAreaScale(int scalePct) {
        int sanitized = sanitizeOneStepTriggerAreaScale(scalePct);
        if (sanitized != oneStepTriggerAreaScalePct) {
            oneStepTriggerAreaScalePct = sanitized;
            settingsStore.saveOneStepTriggerAreaScale(sanitized);
            updateCornerTriggerBounds();
            updateSettingsPageViews();
        }
    }

    private void saveCornerTriggerSensitivity(int sensitivityPct) {
        int sanitized = sanitizeCornerTriggerSensitivity(sensitivityPct);
        if (sanitized == cornerTriggerSensitivityPct) {
            return;
        }
        cornerTriggerSensitivityPct = sanitized;
        settingsStore.saveCornerTriggerSensitivity(sanitized);
        updateSettingsPageViews();
    }

    private void saveTopAppIconScale(int scalePct) {
        int sanitized = sanitizeTopAppIconScale(scalePct);
        if (sanitized == topAppIconScalePct) {
            return;
        }
        topAppIconScalePct = sanitized;
        settingsStore.saveTopAppIconScale(sanitized);
        updateSettingsPageViews();
        rebuildTopChromeContent();
    }

    private void saveTopAppStripSpacingScale(int scalePct) {
        int sanitized = sanitizeTopAppStripSpacingScale(scalePct);
        if (sanitized == topAppStripSpacingScalePct) {
            return;
        }
        topAppStripSpacingScalePct = sanitized;
        settingsStore.saveTopAppStripSpacingScale(sanitized);
        updateSettingsPageViews();
        rebuildTopChromeContent();
    }

    private void saveTopAppStripVerticalPaddingScale(int scalePct) {
        int sanitized = sanitizeTopAppStripVerticalPaddingScale(scalePct);
        if (sanitized == topAppStripVerticalPaddingScalePct) {
            return;
        }
        topAppStripVerticalPaddingScalePct = sanitized;
        settingsStore.saveTopAppStripVerticalPaddingScale(sanitized);
        updateSettingsPageViews();
        rebuildTopChromeContent();
    }

    private void saveTopComponentsVisible(boolean visible) {
        if (visible == topComponentsVisible) {
            return;
        }
        topComponentsQuickVisible = null;
        topComponentsVisible = visible;
        settingsStore.saveTopComponentsVisible(visible);
        if (!visible) {
            requestPipUndock();
        }
        updateSettingsPageViews();
        rebuildTopChromeContent();
        scheduleEmbeddedSlotRefresh(true);
    }

    private void saveTopComponentScale(int scalePct) {
        int sanitized = OneStepSettings.sanitizeTopComponentScale(scalePct);
        if (sanitized == topComponentScalePct) {
            return;
        }
        topComponentScalePct = sanitized;
        settingsStore.saveTopComponentScale(sanitized);
        updateSettingsPageViews();
        rebuildTopChromeContent();
        scheduleEmbeddedSlotRefresh(true);
    }

    private void saveStatusBarSpacingEnabled(boolean enabled) {
        if (enabled == statusBarSpacingEnabled) {
            return;
        }
        statusBarSpacingEnabled = enabled;
        settingsStore.saveStatusBarSpacingEnabled(enabled);
        applyStatusBarForCurrentMode();
        updateSettingsPageViews();
        rebuildTopChromeContent();
        scheduleEmbeddedSlotRefresh(true);
    }

    private void saveBottomGestureSpacingEnabled(boolean enabled) {
        if (enabled == bottomGestureSpacingEnabled) {
            return;
        }
        bottomGestureSpacingEnabled = enabled;
        settingsStore.saveBottomGestureSpacingEnabled(enabled);
        updateSettingsPageViews();
        updateBottomGestureSafeInsetHeight(getWindow().getDecorView().getRootWindowInsets());
        scheduleBottomGestureLayoutUpdate();
    }

    private void saveVerticalWindowLayout(boolean enabled) {
        if (enabled == verticalWindowLayout) {
            return;
        }
        verticalWindowLayout = enabled;
        settingsStore.saveVerticalWindowLayout(enabled);
        updateSettingsPageViews();
        rebuildTopChromeContent();
        scheduleEmbeddedSlotRefresh();
    }

    private void saveLogRecordingEnabled(boolean enabled) {
        if (enabled == logRecordingEnabled) {
            return;
        }
        logRecordingEnabled = enabled;
        settingsStore.saveLogRecordingEnabled(enabled);
        if (enabled) {
            startSessionLogRecording();
        } else {
            stopSessionLogRecording();
        }
        updateSettingsPageViews();
    }

    private void startSessionLogRecording() {
        if (sessionLogRecorder != null) {
            return;
        }
        sessionLogRecorder = new SessionLogRecorder(getApplicationContext());
        sessionLogRecorder.start();
    }

    private void stopSessionLogRecording() {
        SessionLogRecorder recorder = sessionLogRecorder;
        sessionLogRecorder = null;
        if (recorder != null) {
            recorder.close();
        }
    }

    private void saveSideWindowCount(int count) {
        int sanitized = sanitizeSideWindowCount(count, experimental.sideWindowLimit());
        if (sanitized == selectedSideWindowCount()) {
            return;
        }
        sideWindowCount = sanitized;
        settingsStore.saveSideWindowCount(sanitized);
        ensureWorkspaceSlotCapacity();
        updateSettingsPageViews();
        applyWindowLayout(true);
        scheduleEmbeddedSlotRefresh();
    }

    private void applyExperimentalWorkspace(WorkspaceExperimentalSettings.Config config) {
        if (windowAnimationController != null) windowAnimationController.finishNow();
        boolean rearrangeTop = experimental.appsFirst() != config.appsFirst();
        boolean sideLimitChanged = experimental.sideWindowLimit() != config.sideWindowLimit();
        experimental = config;
        ensureWorkspaceSlotCapacity();
        if (sideLimitChanged) updateSettingsPageViews();
        if (!experimental.allWindowsTouch()) directlyFocusedSlot = -1;
        if (workspaceTaskClient != null) {
            workspaceTaskClient.setPreserveTaskCanvas(experimental.preserveTaskCanvas());
            workspaceTaskClient.setAllWindowsTouch(experimental.allWindowsTouch());
        }
        Log.i(TAG, "Workspace layout " + experimental.layout() + " slots=" + getEnabledWindowCount()
                + " edited=" + !experimental.bounds().isEmpty() + " directTouch=" + experimental.allWindowsTouch());
        if (rearrangeTop) rebuildTopChromeContent();
        else applyWindowLayout(false);
    }

    private void ensureWorkspaceSlotCapacity() {
        int required = selectedSideWindowCount() + 3;
        if (required <= windowCapacity) return;
        if (windowAnimationController != null) windowAnimationController.finishNow();
        int oldCapacity = windowCapacity;
        windowCapacity = required;
        for (int slot = oldCapacity; slot < windowCapacity; slot++) {
            sideSlotOrder.add(slot);
            createWindowView(slot);
            installFreshEmbeddedHost(slot);
        }
        renderWindows();
    }

    private void saveTopNavVerticalMarginScale(int scalePct) {
        int sanitized = sanitizeTopNavVerticalMarginScale(scalePct);
        if (sanitized == topNavVerticalMarginScalePct) {
            return;
        }
        topNavVerticalMarginScalePct = sanitized;
        settingsStore.saveTopNavVerticalMarginScale(sanitized);
        updateSettingsPageViews();
        rebuildTopChromeContent();
    }

    private void pickBackgroundFromGallery() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQUEST_PICK_BACKGROUND);
        } catch (ActivityNotFoundException e) {
            Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
            fallback.setType("image/*");
            fallback.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try {
                startActivityForResult(fallback, REQUEST_PICK_BACKGROUND);
            } catch (ActivityNotFoundException ignored) {
                Toast.makeText(this, "找不到相册应用", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void saveSelectedBackground(Uri uri, int flags) {
        if (uri == null) {
            return;
        }
        int readFlag = flags & Intent.FLAG_GRANT_READ_URI_PERMISSION;
        if (readFlag != 0) {
            try {
                getContentResolver().takePersistableUriPermission(uri, readFlag);
            } catch (RuntimeException ignored) {
            }
        }
        settingsStore.saveBackgroundUri(uri);
        updateSettingsPageViews();
        refreshTopChromeBackground();
        syncSelectedBackgroundToSystem(uri);
    }

    private void syncSelectedBackgroundToSystem(Uri uri) {
        try {
            wallpaperExecutor.execute(() -> {
                try (InputStream inputStream = getContentResolver().openInputStream(uri)) {
                    if (inputStream == null) {
                        throw new IOException("Background image stream unavailable");
                    }
                    WallpaperManager wallpaperManager = WallpaperManager.getInstance(this);
                    if (!wallpaperManager.isWallpaperSupported()
                            || !wallpaperManager.isSetWallpaperAllowed()) {
                        throw new SecurityException("Setting the system wallpaper is disabled");
                    }
                    wallpaperManager.setStream(inputStream, null, true,
                            WallpaperManager.FLAG_SYSTEM);
                    Log.i(TAG, "System wallpaper synchronized with OneStep background");
                } catch (IOException | RuntimeException e) {
                    Log.w(TAG, "Synchronize system wallpaper failed: "
                            + e.getClass().getSimpleName(), e);
                    mainHandler.post(() -> {
                        if (!activityDestroyed) {
                            Toast.makeText(this, "系统壁纸同步失败", Toast.LENGTH_SHORT).show();
                        }
                    });
                }
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "Schedule system wallpaper synchronization failed: "
                    + e.getClass().getSimpleName(), e);
        }
    }

    private void createEmbeddedHosts() {
        for (int i = 0; i < windowCapacity; i++) {
            installFreshEmbeddedHost(i);
        }
    }

    private void stopPipMonitoring(boolean restorePosition) {
        pipMonitoringActive = false;
        pipMonitorGeneration++;
        pipQueryInFlight = false;
        mainHandler.removeCallbacks(pipMonitorRunnable);
        mainHandler.removeCallbacks(pipDockBoundsUpdateRunnable);
        if (restorePosition) {
            requestPipUndock();
        }
    }

    private void queryPipStateAsync() {
        if (!pipMonitoringActive || activityDestroyed || pipQueryInFlight) {
            return;
        }
        RootVirtualDisplayHost host = findPipBridgeHost();
        if (host == null) {
            scheduleNextPipQuery(PIP_MONITOR_RETRY_INTERVAL_MS);
            return;
        }
        final int generation = pipMonitorGeneration;
        pipQueryInFlight = true;
        try {
            pipDockExecutor.execute(() -> {
                PinnedTaskState state = host.queryPinnedTaskState();
                mainHandler.post(() -> {
                    if (!pipMonitoringActive || activityDestroyed
                            || generation != pipMonitorGeneration) {
                        return;
                    }
                    pipQueryInFlight = false;
                    if (state != null) {
                        applyPinnedTaskState(state);
                    }
                    // When no pinned task exists there is nothing to watch;
                    // polling at the fast interval only burns CPU for zero
                    // state changes, so idle goes to the slow lane.
                    scheduleNextPipQuery(state == null
                            ? PIP_MONITOR_RETRY_INTERVAL_MS
                            : state.active
                            ? PIP_MONITOR_INTERVAL_MS
                            : PIP_MONITOR_IDLE_INTERVAL_MS);
                });
            });
        } catch (RuntimeException e) {
            pipQueryInFlight = false;
            scheduleNextPipQuery(PIP_MONITOR_RETRY_INTERVAL_MS);
        }
    }

    private void scheduleNextPipQuery(long delayMs) {
        if (!pipMonitoringActive || activityDestroyed) {
            return;
        }
        mainHandler.removeCallbacks(pipMonitorRunnable);
        mainHandler.postDelayed(pipMonitorRunnable, delayMs);
    }

    private void applyPinnedTaskState(PinnedTaskState state) {
        if (!state.active) {
            boolean wasActive = pipActive;
            pipActive = false;
            pipDockApplied = false;
            pipTaskId = -1;
            pipRestoreBounds.setEmpty();
            if (wasActive) {
                rebuildTopChromeContent();
            }
            return;
        }

        boolean taskChanged = pipTaskId != state.taskId;
        float previousAspectRatio = getPipAspectRatio();
        if (taskChanged || (!pipDockApplied && !multiWindowMode)) {
            pipRestoreBounds.set(state.bounds);
        }
        boolean aspectRatioChanged = Math.abs(previousAspectRatio - getPipAspectRatio()) > 0.01f;
        boolean needsRebuild = !pipActive || taskChanged || aspectRatioChanged;
        pipActive = true;
        pipTaskId = state.taskId;
        if (taskChanged) {
            pipDockApplied = false;
        }
        if (needsRebuild) {
            rebuildTopChromeContent();
        }
        schedulePipDockBoundsUpdate();
    }

    private RootVirtualDisplayHost findPipBridgeHost() {
        for (EmbeddedAppHost host : embeddedHosts) {
            if (host instanceof RootVirtualDisplayHost
                    && ((RootVirtualDisplayHost) host).hasRootAccess()) {
                return (RootVirtualDisplayHost) host;
            }
        }
        return null;
    }

    private void schedulePipDockBoundsUpdate() {
        mainHandler.removeCallbacks(pipDockBoundsUpdateRunnable);
        if (!shouldDockPip()) {
            return;
        }
        mainHandler.post(pipDockBoundsUpdateRunnable);
    }

    private boolean shouldDockPip() {
        FrameLayout pipDockSlot = topPanelController == null
                ? null : topPanelController.getPipDockSlot();
        return pipMonitoringActive && pipActive && pipTaskId > 0
                && multiWindowMode && !exitOneStepPending && pipDockSlot != null;
    }

    private void requestPipDockFromSlot() {
        if (!shouldDockPip() || pipDockInFlight || topChromeContainer == null
                || Math.abs(topChromeContainer.getTranslationY()) > 0.5f) {
            return;
        }
        Rect targetBounds = new Rect();
        FrameLayout pipDockSlot = topPanelController.getPipDockSlot();
        if (pipDockSlot == null || !pipDockSlot.getGlobalVisibleRect(targetBounds)
                || targetBounds.width() < dp(48) || targetBounds.height() < dp(48)
                || pipRestoreBounds.isEmpty()) {
            return;
        }
        RootVirtualDisplayHost host = findPipBridgeHost();
        if (host == null) {
            return;
        }
        final int taskId = pipTaskId;
        final Rect restoreBounds = new Rect(pipRestoreBounds);
        final Rect requestedBounds = new Rect(targetBounds);
        pipDockInFlight = true;
        try {
            pipDockExecutor.execute(() -> {
                boolean success = host.dockPinnedTask(taskId, requestedBounds, restoreBounds);
                mainHandler.post(() -> {
                    pipDockInFlight = false;
                    if (activityDestroyed || taskId != pipTaskId) {
                        return;
                    }
                    if (success && shouldDockPip()) {
                        pipDockApplied = true;
                    }
                });
            });
        } catch (RuntimeException e) {
            pipDockInFlight = false;
        }
    }

    private void requestPipUndock() {
        if (pipTaskId <= 0 || pipRestoreBounds.isEmpty()) {
            pipDockApplied = false;
            return;
        }
        RootVirtualDisplayHost host = findPipBridgeHost();
        if (host == null) {
            return;
        }
        final int taskId = pipTaskId;
        final Rect restoreBounds = new Rect(pipRestoreBounds);
        pipDockApplied = false;
        try {
            pipDockExecutor.execute(() -> host.undockPinnedTask(taskId, restoreBounds));
        } catch (RuntimeException ignored) {
        }
    }

    private void initializeWorkspaceTasks() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            showEmbeddingHintIfNeeded("实时窗口需要 Android 12 或更高版本");
            return;
        }
        try {
            workspaceTaskClient = new WorkspaceTaskClient(this, getTaskId(), workspace,
                    () -> {
                        if (workspaceTaskClient == null || !workspaceTaskClient.supportsPinnedWindow()) {
                            closeWindowMoveMode();
                        }
                        boolean parkingSupported = workspaceTaskClient != null
                                && workspaceTaskClient.supportsParkedReattachment();
                        if (supportsParkedSideWindows != parkingSupported) {
                            supportsParkedSideWindows = parkingSupported;
                            if (experimental.scrollSideWindows() && multiWindowMode && !exitOneStepPending) {
                                applyWindowLayout(false);
                            }
                        }
                        if (multiWindowMode && !exitOneStepPending && !workspaceTaskHandoffPending
                                && pendingGestureHistoryRestore == null
                                && workspaceTaskClient != null && workspaceTaskClient.isConnected()
                                && workspaceTaskClient.historySize() > 0) {
                            int previousPin = pinnedWindowSlot;
                            int previousMain = activeMainSlot;
                            restoreReturnedWorkspaceTasks();
                            ensureWorkspaceEntryMainWindow();
                            if (previousPin != pinnedWindowSlot || previousMain != activeMainSlot) applyWindowLayout(false);
                        }
                        for (int slot = 0; slot < windowViews.length; slot++) {
                            if (windowViews[slot] != null && embeddedHosts[slot] instanceof WorkspaceTaskHost) {
                                windowViews[slot].refreshEmbeddedContentVisibility();
                            }
                        }
                        scheduleWorkspaceTaskPlacement();
                        scheduleWorkspaceEntry();
                        updateShortcutAppStatuses();
                        requestRunningTaskStatusRefresh();
                        if (settingsPanelController != null) {
                            settingsPanelController.updateWorkspaceConnection();
                        }
                    }, this::onWorkspaceTaskReady, this::onWorkspaceTaskEnded, this::resetReturnedWorkspace,
                    this::showWorkspaceHome, this::onDirectTaskFocused,
                    this::dispatchMainBack, this::onWorkspaceNavigationTaskPlaced,
                    this::onWorkspaceDesktopLaunch,
                    this::isWindowAnimationRunning,
                    this::workspaceInteractiveSlot, () -> activeMainSlot,
                    () -> pinnedWindowSlot, this::workspaceLaunchCanvas);
            workspaceTaskClient.setPinnedContentAspectRatioListener(this::schedulePinnedStripUpdate);
            workspaceTaskClient.setPreserveTaskCanvas(experimental.preserveTaskCanvas());
            workspaceTaskClient.setAllWindowsTouch(experimental.allWindowsTouch());
            workspaceTaskClient.setWindowImeEnabled(settingsStore.isWindowImeEnabled());
        } catch (RuntimeException e) {
            Log.w(TAG, "Workspace window backend is unavailable", e);
            Toast.makeText(this, "Xposed 系统窗口服务不可用", Toast.LENGTH_LONG).show();
        }
    }

    private Rect workspaceLaunchCanvas() {
        OneStepWindowView main = windowViews[activeMainSlot];
        return main == null ? null : new Rect(0, 0, main.getWidth(), main.getHeight());
    }

    private void onDirectTaskFocused(WorkspaceTaskHost host) {
        int slot = host.layoutSlot();
        int pin = visiblePinnedWindowSlot();
        boolean allowsFocus = experimental.allWindowsTouch() || (pin >= 0 && (slot == pin || slot == activeMainSlot));
        if (!allowsFocus || !multiWindowMode || exitOneStepPending || workspaceTaskHandoffPending
                || keepsWorkspaceSettingsFocus() || isWindowAnimationRunning()
                || slot < 0 || slot >= windowCapacity || embeddedHosts[slot] != host
                || !shouldShowWindowSlot(slot)) return;
        directlyFocusedSlot = slot == activeMainSlot ? -1 : slot;
        scheduleWorkspaceTaskPlacement();
    }

    private int workspaceInteractiveSlot() {
        if (!keepsWorkspaceSettingsFocus() && isLiveWorkspaceSlot(directlyFocusedSlot)
                && shouldShowWindowSlot(directlyFocusedSlot)
                && (experimental.allWindowsTouch() || directlyFocusedSlot == visiblePinnedWindowSlot())) {
            return directlyFocusedSlot;
        }
        return activeMainSlot;
    }

    private void scheduleWorkspaceTaskPlacement() {
        if (workspaceTaskClient == null || activityDestroyed || workspace == null) return;
        if (workspaceTaskPlacementQueued) return;
        workspaceTaskPlacementQueued = true;
        androidx.core.view.OneShotPreDrawListener.add(workspace, () -> {
            workspaceTaskPlacementQueued = false;
            if (workspaceTaskClient == null || activityDestroyed || isWindowAnimationRunning()
                    || workspaceTaskHandoffPending || exitOneStepPending) return;
            workspaceTaskClient.settle();
        });
        workspace.invalidate();
    }

    private void installFreshEmbeddedHost(int slot) {
        if (slot < 0 || slot >= windowCapacity || windowViews[slot] == null) {
            return;
        }
        EmbeddedAppHost host = createEmbeddedHost(this, slot);
        embeddedHosts[slot] = host;
        if (host == null) return;
        host.setRenderingEnabled(shouldRenderWindowSlot(slot));
        if (host.isAvailable()) {
            windowViews[slot].attachEmbeddedHost(host.getView());
            Log.i(TAG, "Embedded host ready for slot " + slot);
        } else {
            Log.w(TAG, "Embedded host unavailable for slot " + slot + ": "
                    + host.getUnavailableReason());
        }
    }

    private EmbeddedAppHost createEmbeddedHost(Context context, int slot) {
        if (workspaceTaskClient == null) return null;
        return new WorkspaceTaskHost(context, slot, workspaceTaskClient);
    }

    private SlotShelfAnimationController createSlotShelfAnimationController() {
        return new SlotShelfAnimationController(this,
                new SlotShelfAnimationController.Callbacks() {
                    @Override public LauncherApp app(int slot) {
                        return slot >= 0 && slot < windowCapacity ? windowApps[slot] : null;
                    }

                    @Override public OneStepWindowView window(int slot) {
                        return slot >= 0 && slot < windowCapacity ? windowViews[slot] : null;
                    }

                    @Override public ShelfTaskHost host(int slot) {
                        EmbeddedAppHost host = slot >= 0 && slot < windowCapacity ? embeddedHosts[slot] : null;
                        return host instanceof ShelfTaskHost ? (ShelfTaskHost) host : null;
                    }

                    @Override public Rect iconBounds(LauncherApp app) {
                        if (app == null) {
                            return null;
                        }
                        for (AppShortcutView shortcut : shortcutViews) {
                            if (topAppStripScrollView != null
                                    && topAppStripScrollView.findContainingViewHolder(shortcut) != null
                                    && shortcut.isShown() && shortcut.getAlpha() > 0f
                                    && app.instanceKey().equals(shortcut.getInstanceKeyValue())) {
                                Rect bounds = new Rect();
                                if (shortcut.getGlobalVisibleRect(bounds) && !bounds.isEmpty()) {
                                    return bounds;
                                }
                            }
                        }
                        return null;
                    }

                    @Override public Rect shelfBounds() {
                        Rect bounds = new Rect();
                        if (topAppStripScrollView != null && topAppStripScrollView.isShown()
                                && topAppStripScrollView.getGlobalVisibleRect(bounds)
                                && !bounds.isEmpty()) {
                            return bounds;
                        }
                        if (topAppStripRoot != null && topAppStripRoot.isShown()
                                && topAppStripRoot.getGlobalVisibleRect(bounds)
                                && !bounds.isEmpty()) {
                            return bounds;
                        }
                        return null;
                    }

                    @Override public void setHidden(int slot, boolean hidden) {
                        if (slot < 0 || slot >= windowCapacity) {
                            return;
                        }
                        if (!hidden) {
                            LauncherApp app = pendingShelvedSlots.remove(slot);
                            if (app != null) {
                                finishShelvedSlot(slot, app);
                            }
                        }
                        windowViews[slot].setShelfAnimationActive(hidden);
                        EmbeddedAppHost host = embeddedHosts[slot];
                        if (host instanceof ShelfTaskHost) {
                            ((ShelfTaskHost) host).setShelfAnimationHidden(hidden);
                        }
                    }

                    @Override public void shelve(int slot, LauncherApp app,
                                                 java.util.function.Consumer<Boolean> completion) {
                        EmbeddedAppHost host = slot >= 0 && slot < windowCapacity
                                ? embeddedHosts[slot] : null;
                        if (!(host instanceof ShelfTaskHost)) {
                            completion.accept(false);
                            return;
                        }
                        ((ShelfTaskHost) host).shelveApp(app, taskId -> {
                            if (taskId > 0) {
                                pendingShelvedSlots.put(slot, app);
                            }
                            completion.accept(taskId > 0);
                        });
                    }

                    @Override public void restoreTask(int slot, LauncherApp app,
                                                       java.util.function.Consumer<Boolean> completion) {
                        pendingShelvedSlots.remove(slot);
                        int taskId = app == null || settingsStore == null
                                ? -1 : settingsStore.shelvedTaskId(app.instanceKey());
                        EmbeddedAppHost host = slot >= 0 && slot < windowCapacity
                                ? embeddedHosts[slot] : null;
                        if (taskId <= 0 || !(host instanceof ShelfTaskHost)) {
                            completion.accept(false);
                            return;
                        }
                        ((ShelfTaskHost) host).restoreShelvedTask(app, taskId,
                                completion);
                    }

                    @Override public void onIdle() {
                        for (Map.Entry<Integer, LauncherApp> entry
                                : new ArrayList<>(pendingShelvedSlots.entrySet())) {
                            finishShelvedSlot(entry.getKey(), entry.getValue());
                        }
                        pendingShelvedSlots.clear();
                        updateShortcutAppStatuses();
                    }
                });
    }

    private ImageDragSessionController createImageDragSessionController() {
        return new ImageDragSessionController(
                new ImageDragSessionController.Callbacks() {
                    @Override public ViewGroup previewContainer() {
                        return rootContainer;
                    }

                    @Override public int previewDisplayId() {
                        return getActivityDisplayId();
                    }

                    @Override public View workspace() { return workspace; }
                    @Override public Rect[] windowFrames() { return calculateWindowRects(); }
                    @Override public int slotCount() { return windowCapacity; }

                    @Override public boolean canDropOnSlot(
                            int sourceSlot, int candidateSlot) {
                        return candidateSlot >= 0 && candidateSlot < windowCapacity
                                && candidateSlot != sourceSlot
                                && isWindowSlotEnabled(candidateSlot)
                                && !embeddedSlotClosing[candidateSlot]
                                && windowApps[candidateSlot] != null;
                    }

                    @Override public void cancelInjectedSourceTouch(int sourceSlot) {
                        EmbeddedAppHost host = sourceSlot >= 0 && sourceSlot < windowCapacity
                                ? embeddedHosts[sourceSlot] : null;
                        if (host instanceof RootVirtualDisplayHost) {
                            ((RootVirtualDisplayHost) host).cancelInjectedTouchForImageDrag();
                        }
                    }

                    @Override public void showShareTargets(String mimeType) {
                        showImageDragShareTargets(mimeType, null);
                    }

                    @Override public int shareControlsBottomOnScreen() {
                        return imageDragShareControlsBottomOnScreen();
                    }

                    @Override public int findShareTarget(float rawX, float rawY) {
                        return findImageDragShareTarget(rawX, rawY);
                    }

                    @Override public void setHoveredShareTarget(int targetIndex) {
                        setHoveredImageDragShareTarget(targetIndex);
                    }

                    @Override public void hideShareTargets() {
                        hideImageDragShareTargets();
                    }

                    @Override public void deliverToShareTarget(
                            int targetIndex, File imageFile,
                            String mimeType, Uri sourceUri) {
                        deliverDraggedImageToShareTarget(
                                targetIndex, imageFile, mimeType, sourceUri);
                    }

                    @Override public void deliverToSlot(
                            int slot, File imageFile, String mimeType, Uri sourceUri) {
                        deliverDraggedImage(slot, imageFile, mimeType, sourceUri);
                    }

                    @Override public int dp(float value) {
                        return MainActivity.this.dp(value);
                    }
                });
    }

    private boolean canAcceptImageDragSource(
            int callingUid, int sourceDisplayId, String sourcePackage) {
        if (callingUid <= 0
                || !ImageDragSourcePolicy.isAllowed(sourcePackage, sourceDisplayId)) {
            return false;
        }
        String[] packages = getPackageManager().getPackagesForUid(callingUid);
        boolean packageMatches = false;
        if (packages != null) {
            for (String packageName : packages) {
                if (TextUtils.equals(sourcePackage, packageName)) {
                    packageMatches = true;
                    break;
                }
            }
        }
        return packageMatches && runOnMainBlocking(() -> {
            RootVirtualDisplayHost sourceHost = findRootVirtualDisplayHost(sourceDisplayId);
            if (sourceHost == null || !sourceHost.hasActiveTouchForImageDrag()) {
                return false;
            }
            int sourceSlot = sourceHost.getSlot();
            LauncherApp sourceApp = sourceSlot >= 0 && sourceSlot < windowCapacity
                    ? windowApps[sourceSlot] : null;
            return sourceApp != null && isWindowSlotEnabled(sourceSlot)
                    && !embeddedSlotClosing[sourceSlot]
                    && TextUtils.equals(sourcePackage, sourceApp.packageName);
        }, 500L);
    }

    private boolean beginImageDragFileBlocking(
            int sourceDisplayId, String sourcePackage, File imageFile,
            String mimeType, Uri sourceUri) {
        return runOnMainBlocking(() -> beginImageDragOnMain(
                sourceDisplayId, sourcePackage, imageFile, mimeType, sourceUri),
                IMAGE_DRAG_CALLBACK_TIMEOUT_MS);
    }

    private boolean runOnMainBlocking(BooleanSupplier operation, long timeoutMs) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return operation.getAsBoolean();
        }
        AtomicBoolean accepted = new AtomicBoolean();
        AtomicBoolean expired = new AtomicBoolean();
        CountDownLatch handled = new CountDownLatch(1);
        Runnable request = () -> {
            try {
                if (!expired.get()) {
                    accepted.set(operation.getAsBoolean());
                }
            } finally {
                handled.countDown();
            }
        };
        if (!mainHandler.post(request)) {
            return false;
        }
        try {
            if (!handled.await(timeoutMs, TimeUnit.MILLISECONDS)) {
                expired.set(true);
                mainHandler.removeCallbacks(request);
                return false;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            expired.set(true);
            mainHandler.removeCallbacks(request);
            return false;
        }
        return accepted.get();
    }

    private boolean beginImageDragOnMain(
            int sourceDisplayId, String sourcePackage, File imageFile,
            String mimeType, Uri sourceUri) {
        RootVirtualDisplayHost sourceHost = findRootVirtualDisplayHost(sourceDisplayId);
        if (sourceHost == null || imageDragSessionController == null
                || !sourceHost.hasActiveTouchForImageDrag()) {
            return false;
        }
        int sourceSlot = sourceHost.getSlot();
        LauncherApp sourceApp = sourceSlot >= 0 && sourceSlot < windowCapacity
                ? windowApps[sourceSlot] : null;
        if (sourceApp == null || !isWindowSlotEnabled(sourceSlot)
                || embeddedSlotClosing[sourceSlot]
                || !TextUtils.equals(sourcePackage, sourceApp.packageName)) {
            return false;
        }
        Uri effectiveSourceUri = sourceUri;
        if (effectiveSourceUri == null
                || !"content".equals(effectiveSourceUri.getScheme())) {
            effectiveSourceUri = localDraggedImageUri(imageFile);
        }
        if (effectiveSourceUri == null) {
            Log.w(TAG, "Cannot expose generic dragged media file to OneStep targets");
            return false;
        }
        boolean started = imageDragSessionController.begin(
                sourceSlot, imageFile,
                TextUtils.isEmpty(mimeType) ? "image/*" : mimeType,
                effectiveSourceUri,
                sourceHost.getLatestTouchRawX(), sourceHost.getLatestTouchRawY());
        Log.i(TAG, "image drag session started=" + started
                + ", source=" + sourcePackage + ", slot=" + sourceSlot
                + ", previewDisplay=" + getActivityDisplayId());
        return started;
    }

    private void deliverDraggedTextToShareTarget(int targetIndex, String text) {
        ImageDragShareEntry entry = targetIndex >= 0
                && targetIndex < imageDragShareEntries.size()
                ? imageDragShareEntries.get(targetIndex) : null;
        ImageDragShareTarget target = entry == null ? null : entry.target;
        if (activityDestroyed || entry == null || target == null || TextUtils.isEmpty(text)) {
            return;
        }
        String mimeType = "text/plain";
        ResolveInfo resolved = resolveImageDragShareActivity(target, mimeType);
        if (resolved == null || resolved.activityInfo == null) {
            Log.w(TAG, "Dragged text share target unavailable: " + target);
            Toast.makeText(this, "该目标不支持文本分享", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent share = new Intent(Intent.ACTION_SEND)
                .addCategory(Intent.CATEGORY_DEFAULT)
                .setPackage(target.packageName())
                .setType(mimeType)
                .setComponent(new ComponentName(
                        resolved.activityInfo.packageName, resolved.activityInfo.name))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(Intent.EXTRA_TEXT, text);
        if (target.initializesAppBeforeColdStartShare()) {
            share.putExtra(EXTRA_IMAGE_SHARE_ROUTE, true)
                    .putExtra(EXTRA_IMAGE_SHARE_WAIT_FOR_APP_READY, true);
        }
        if (!launchImageDragShareTarget(entry, share)) {
            Log.w(TAG, "Dragged text share launch failed: " + target);
            return;
        }
        Log.i(TAG, "Dragged text share launched: target=" + target
                + ", component=" + share.getComponent());
    }

    private void deliverDraggedImageToShareTarget(
            int targetIndex, File imageFile, String mimeType, Uri sourceUri) {
        ImageDragShareEntry entry = targetIndex >= 0
                && targetIndex < imageDragShareEntries.size()
                ? imageDragShareEntries.get(targetIndex) : null;
        deliverDraggedImageToShareTarget(entry, imageFile, mimeType, sourceUri);
    }

    private void deliverDraggedImageToShareTarget(
            ImageDragShareEntry entry, File imageFile, String mimeType, Uri sourceUri) {
        ImageDragShareTarget target = entry == null ? null : entry.target;
        if (activityDestroyed || entry == null || target == null
                || imageFile == null || !imageFile.isFile()
                || sourceUri == null || !"content".equals(sourceUri.getScheme())) {
            deleteImageDragFile(imageFile);
            return;
        }
        String resolvedMime = TextUtils.isEmpty(mimeType) ? "image/*" : mimeType;
        Uri shareUri = grantDraggedImageUri(
                target.packageName(), sourceUri, imageFile, resolvedMime);
        if (shareUri == null) {
            deleteImageDragFile(imageFile);
            return;
        }
        Intent share = createImageDragShareTargetIntent(
                target, shareUri, resolvedMime);
        if (share == null) {
            Log.w(TAG, "Dragged media share target unavailable: " + target);
            deleteImageDragFile(imageFile);
            return;
        }
        if (!launchImageDragShareTarget(entry, share)) {
            Log.w(TAG, "Dragged media share launch failed: " + target);
            deleteImageDragFile(imageFile);
            return;
        }
        Log.i(TAG, "Dragged media share launched: target=" + target
                + ", user=" + (entry.app == null ? 0 : entry.app.userId())
                + ", component=" + share.getComponent()
                + ", sourceAuthority=" + shareUri.getAuthority());
        scheduleImageDragFileDeletion(imageFile);
    }

    private Uri grantDraggedImageUri(
            String packageName, Uri originalUri, File imageFile, String mimeType) {
        Uri shareUri = originalUri;
        if (isQqPackage(packageName) && isOneStepDraggedUri(originalUri)) {
            Uri mediaUri = publishQqCompatibleMedia(imageFile, mimeType);
            if (mediaUri != null) {
                shareUri = mediaUri;
                Log.i(TAG, "Published QQ-compatible media URI: " + mediaUri);
                scheduleImageDragMediaDeletion(mediaUri);
            } else {
                Log.w(TAG, "Cannot publish QQ-compatible media URI; use OneStep cache");
            }
        }
        if (!TextUtils.isEmpty(packageName) && shareUri != null
                && "content".equals(shareUri.getScheme())) {
            try {
                grantUriPermission(packageName, shareUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
                return shareUri;
            } catch (RuntimeException e) {
                Log.w(TAG, "Original dragged media grant failed; use OneStep cache", e);
            }
        }
        Uri localUri = localDraggedImageUri(imageFile);
        if (localUri == null || TextUtils.isEmpty(packageName)) {
            return null;
        }
        try {
            grantUriPermission(packageName, localUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
            return localUri;
        } catch (RuntimeException e) {
            Log.w(TAG, "OneStep cached dragged media grant failed", e);
            return null;
        }
    }

    private boolean isQqPackage(String packageName) {
        return TextUtils.equals(ImageShareTargetPolicy.QQ_PACKAGE, packageName);
    }

    private boolean isOneStepDraggedUri(Uri uri) {
        return uri != null
                && "content".equals(uri.getScheme())
                && TextUtils.equals(getPackageName() + ".drag-files", uri.getAuthority());
    }

    private Uri publishQqCompatibleMedia(File imageFile, String mimeType) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                || imageFile == null || !imageFile.isFile()) {
            return null;
        }
        boolean video = ImageDragSourcePolicy.isVideoMimeType(mimeType);
        String mediaMime;
        if (video) {
            mediaMime = TextUtils.equals(mimeType, "video/*")
                    ? "video/mp4" : mimeType;
        } else {
            mediaMime = ImageDragSourcePolicy.isImageMimeType(mimeType)
                    && !TextUtils.equals(mimeType, "image/*") ? mimeType : "image/png";
        }
        String extension = ImageFileNamePolicy.extensionForMime(mediaMime);
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME,
                "OneStep-" + UUID.randomUUID() + extension);
        values.put(MediaStore.MediaColumns.MIME_TYPE, mediaMime);
        values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                (video ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_PICTURES)
                        + "/OneStep/");
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        ContentResolver resolver = getContentResolver();
        Uri mediaUri = null;
        try {
            mediaUri = resolver.insert(
                    video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                            : MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    values);
            if (mediaUri == null) {
                return null;
            }
            try (InputStream input = new FileInputStream(imageFile);
                 OutputStream output = resolver.openOutputStream(mediaUri, "w")) {
                if (output == null) {
                    throw new IOException("MediaStore returned a null output stream");
                }
                byte[] buffer = new byte[128 * 1024];
                int count;
                while ((count = input.read(buffer)) >= 0) {
                    if (count > 0) {
                        output.write(buffer, 0, count);
                    }
                }
                output.flush();
            }
            ContentValues completed = new ContentValues();
            completed.put(MediaStore.MediaColumns.IS_PENDING, 0);
            resolver.update(mediaUri, completed, null, null);
            return mediaUri;
        } catch (IOException | RuntimeException error) {
            Log.w(TAG, "Cannot publish QQ-compatible media", error);
            if (mediaUri != null) {
                try {
                    resolver.delete(mediaUri, null, null);
                } catch (RuntimeException cleanupError) {
                    Log.w(TAG, "Cannot remove incomplete QQ-compatible media", cleanupError);
                }
            }
            return null;
        }
    }

    private void scheduleImageDragMediaDeletion(Uri mediaUri) {
        if (mediaUri == null) {
            return;
        }
        mainHandler.postDelayed(() -> {
            try {
                getContentResolver().delete(mediaUri, null, null);
            } catch (RuntimeException error) {
                Log.w(TAG, "Cannot remove temporary QQ-compatible media", error);
            }
        }, IMAGE_DRAG_CACHE_TTL_MS);
    }

    private Uri localDraggedImageUri(File imageFile) {
        if (imageFile == null || !imageFile.isFile()) {
            return null;
        }
        try {
            return FileProvider.getUriForFile(
                    this, getPackageName() + ".drag-files", imageFile);
        } catch (RuntimeException e) {
            Log.w(TAG, "Cannot create local dragged media URI", e);
            return null;
        }
    }

    private Intent createImageDragShareTargetIntent(
            ImageDragShareTarget target, Uri uri, String mimeType) {
        ResolveInfo resolved = resolveImageDragShareActivity(target, mimeType);
        if (resolved == null || resolved.activityInfo == null) {
            return null;
        }
        Intent share = new Intent(Intent.ACTION_SEND)
                .addCategory(Intent.CATEGORY_DEFAULT)
                .setPackage(target.packageName())
                .setType(mimeType)
                .setComponent(new ComponentName(
                        resolved.activityInfo.packageName, resolved.activityInfo.name))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (target.initializesAppBeforeColdStartShare()) {
            share.putExtra(EXTRA_IMAGE_SHARE_ROUTE, true)
                    .putExtra(EXTRA_IMAGE_SHARE_WAIT_FOR_APP_READY, true);
        }
        share.putExtra(Intent.EXTRA_STREAM, uri);
        share.setClipData(ClipData.newUri(
                getContentResolver(), "OneStep media", uri));
        return share;
    }

    private ResolveInfo resolveImageDragShareActivity(
            ImageDragShareTarget target, String mimeType) {
        if (target == null || TextUtils.isEmpty(mimeType)) {
            return null;
        }
        Intent probe = new Intent(Intent.ACTION_SEND)
                .addCategory(Intent.CATEGORY_DEFAULT)
                .setPackage(target.packageName())
                .setType(mimeType);
        List<ResolveInfo> candidates;
        try {
            candidates = getPackageManager().queryIntentActivities(
                    probe, PackageManager.MATCH_DEFAULT_ONLY);
        } catch (RuntimeException e) {
            Log.w(TAG, "Query drag share target failed: " + target, e);
            return null;
        }
        ResolveInfo selected = null;
        int selectedPriority = Integer.MAX_VALUE;
        for (ResolveInfo candidate : candidates) {
            if (candidate != null && candidate.activityInfo != null
                    && TextUtils.equals(
                    target.packageName(), candidate.activityInfo.packageName)) {
                int priority = target.activityMatchPriority(candidate.activityInfo.name);
                if (priority >= 0 && priority < selectedPriority) {
                    selected = candidate;
                    selectedPriority = priority;
                }
            }
        }
        return selected;
    }

    private boolean launchImageDragShareTarget(
            ImageDragShareEntry entry, Intent share) {
        ImageDragShareTarget target = entry.target;
        LauncherApp targetApp = entry.app;
        if (multiWindowMode && workspaceTaskClient != null) {
            if (share.getComponent() == null) return false;
            if (targetApp == null) {
                targetApp = new LauncherApp(imageDragShareTargetDescription(target),
                        share.getComponent(), getDrawable(imageDragShareTargetDrawable(target)));
            }
            return launchWorkspaceShare(targetApp, share);
        }
        if (!target.usesAppInstance()) {
            return launchDirectShareInContainer(target, share);
        }
        int targetSlot = targetApp == null ? -1 : findSlot(targetApp);
        if (targetSlot >= 0) {
            EmbeddedAppHost host = embeddedHosts[targetSlot];
            if (host instanceof RootVirtualDisplayHost
                    && ((RootVirtualDisplayHost) host)
                    .launchImageShareActivity(targetApp, share)) {
                armImageSharePromotion(targetSlot, targetApp, share.getComponent());
                return true;
            }
        }
        if (targetApp != null && target.usesAppInstance()) {
            routedLaunchIntents.put(targetApp.instanceKey(), share);
            addOrFocusApp(targetApp);
            return true;
        }
        try {
            ActivityOptions options = ActivityOptions.makeBasic();
            options.setLaunchDisplayId(Display.DEFAULT_DISPLAY);
            startActivity(share, options.toBundle());
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.w(TAG, "Cannot start drag share target on display 0: " + target, e);
            return false;
        }
    }

    private boolean launchDirectShareInContainer(
            ImageDragShareTarget target, Intent share) {
        if (share == null || share.getComponent() == null || activityDestroyed) {
            return false;
        }
        EmbeddedAppHost emptyHost = null;
        int targetSlot = findEmptySideSlot();
        if (targetSlot < 0) {
            targetSlot = findEmptyInactiveMainSlot();
        }
        if (targetSlot >= 0 && targetSlot < windowCapacity) {
            emptyHost = embeddedHosts[targetSlot];
        }
        if (targetSlot >= 0 && !(emptyHost instanceof RootVirtualDisplayHost)) {
            Log.w(TAG, "Cannot place direct share in slot without root display host: slot="
                    + targetSlot);
            return false;
        }

        LauncherApp directShareApp = new LauncherApp(
                imageDragShareTargetDescription(target),
                share.getComponent(),
                getDrawable(imageDragShareTargetDrawable(target)));
        Intent routedShare = new Intent(share)
                .putExtra(EXTRA_IMAGE_SHARE_ROUTE, true);
        routedShare.removeExtra(EXTRA_IMAGE_SHARE_WAIT_FOR_APP_READY);
        routedLaunchIntents.put(directShareApp.instanceKey(), routedShare);

        if (targetSlot >= 0 && targetSlot != activeMainSlot) {
            startAppInSlot(targetSlot, directShareApp);
            Log.i(TAG, "Place direct share in empty OneStep container: target=" + target
                    + ", slot=" + targetSlot);
            return true;
        }

        int mainSlot = activeMainSlot;
        if (mainSlot < 0 || mainSlot >= windowCapacity) {
            routedLaunchIntents.remove(directShareApp.instanceKey());
            return false;
        }
        if (isInternalSettingsSlot(mainSlot)) {
            replaceInternalSettingsWithApp(directShareApp, -1);
        } else {
            replaceAppInSlot(mainSlot, directShareApp);
        }
        Log.i(TAG, "Replace active OneStep main container with direct share: target=" + target
                + ", slot=" + mainSlot);
        return true;
    }

    private void deliverDraggedImage(
            int targetSlot, File imageFile, String mimeType, Uri sourceUri) {
        if (activityDestroyed || imageFile == null || !imageFile.isFile()
                || targetSlot < 0 || targetSlot >= windowCapacity) {
            deleteImageDragFile(imageFile);
            return;
        }
        LauncherApp targetApp = windowApps[targetSlot];
        if (targetApp == null) {
            deleteImageDragFile(imageFile);
            return;
        }
        if (sourceUri == null || !"content".equals(sourceUri.getScheme())) {
            Log.w(TAG, "Dragged image has no shareable original URI");
            deleteImageDragFile(imageFile);
            return;
        }
        String resolvedMime = TextUtils.isEmpty(mimeType) ? "image/png" : mimeType;
        Uri uri = grantDraggedImageUri(
                targetApp.packageName, sourceUri, imageFile, resolvedMime);
        if (uri == null) {
            deleteImageDragFile(imageFile);
            return;
        }
        Intent share = createImageShareIntent(
                targetApp.packageName, uri, resolvedMime);
        if (share == null) {
            Log.w(TAG, "No standard image share target for " + targetApp.packageName);
            Toast.makeText(this, "「" + targetApp.label + "」不支持图片分享",
                    Toast.LENGTH_SHORT).show();
            deleteImageDragFile(imageFile);
            return;
        }
        EmbeddedAppHost host = embeddedHosts[targetSlot];
        if (host instanceof WorkspaceTaskHost nativeHost) {
            if (nativeHost.launchShare(share)) {
                scheduleImageDragFileDeletion(imageFile);
                if (targetSlot != activeMainSlot) switchMainSlot(targetSlot, true);
            } else {
                deleteImageDragFile(imageFile);
                Toast.makeText(this, "「" + targetApp.label + "」分享页启动失败",
                        Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (!(host instanceof RootVirtualDisplayHost)) {
            Log.w(TAG, "Image share target has no root display host: "
                    + targetApp.packageName);
            deleteImageDragFile(imageFile);
            return;
        }
        boolean launched = ((RootVirtualDisplayHost) host)
                .launchImageShareActivity(targetApp, share);
        if (!launched) {
            Log.w(TAG, "Image share activity launch failed: "
                    + targetApp.packageName + ", component="
                    + share.getComponent());
            Toast.makeText(this, "「" + targetApp.label + "」分享页启动失败",
                    Toast.LENGTH_SHORT).show();
            deleteImageDragFile(imageFile);
            return;
        }
        Log.i(TAG, "Image share activity launched before main promotion: target="
                + targetApp.packageName + ", component=" + share.getComponent()
                + ", sourceAuthority=" + uri.getAuthority());
        scheduleImageDragFileDeletion(imageFile);
        armImageSharePromotion(targetSlot, targetApp, share.getComponent());
    }

    private void armImageSharePromotion(
            int targetSlot, LauncherApp targetApp, ComponentName shareComponent) {
        EmbeddedAppHost host = targetSlot >= 0 && targetSlot < windowCapacity
                ? embeddedHosts[targetSlot] : null;
        if (targetApp == null || !(host instanceof RootVirtualDisplayHost)) {
            return;
        }
        pendingImageSharePromotion = new PendingImageSharePromotion(
                targetSlot, targetApp.packageName, targetApp.instanceKey(),
                ((RootVirtualDisplayHost) host).getDisplayId(), shareComponent);
    }

    private void promotePendingImageShareIfReady(
            int event, int displayId, String packageName, String componentName) {
        PendingImageSharePromotion pending = pendingImageSharePromotion;
        if (pending == null
                || event != RootVirtualDisplayBridge.TASK_EVENT_MOVED_TO_FRONT
                || displayId != pending.displayId
                || !TextUtils.equals(packageName, pending.packageName)
                || TextUtils.isEmpty(componentName)
                || !ImageShareTargetPolicy.isShareUiReady(
                packageName, componentName,
                pending.shareComponent == null
                        ? null : pending.shareComponent.getClassName())) {
            return;
        }
        if (pending.targetSlot < 0 || pending.targetSlot >= windowCapacity
                || embeddedSlotClosing[pending.targetSlot]
                || windowApps[pending.targetSlot] == null
                || !TextUtils.equals(windowApps[pending.targetSlot].instanceKey(),
                pending.instanceKey)) {
            pendingImageSharePromotion = null;
            return;
        }
        pendingImageSharePromotion = null;
        Log.i(TAG, "Promote image share after target activity moved to front: target="
                + pending.packageName + ", component=" + componentName
                + ", initial=" + pending.shareComponent);
        if (pending.targetSlot != activeMainSlot) {
            promoteSlotToMain(pending.targetSlot);
        }
    }

    private Intent createImageShareIntent(
            String packageName, Uri uri, String mimeType) {
        String resolvedMime = TextUtils.equals(
                ImageShareTargetPolicy.QQ_PACKAGE, packageName)
                && ImageDragSourcePolicy.isImageMimeType(mimeType)
                ? "image/*" : mimeType;
        Intent probe = new Intent(Intent.ACTION_SEND)
                .addCategory(Intent.CATEGORY_DEFAULT)
                .setPackage(packageName)
                .setType(resolvedMime)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        probe.putExtra(Intent.EXTRA_STREAM, uri);
        probe.setClipData(ClipData.newUri(
                getContentResolver(), "OneStep image", uri));
        List<ResolveInfo> candidates;
        try {
            candidates = getPackageManager().queryIntentActivities(
                    probe, PackageManager.MATCH_DEFAULT_ONLY);
        } catch (RuntimeException e) {
            Log.w(TAG, "Query image share activities failed for " + packageName, e);
            return null;
        }
        String requiredActivity = ImageShareTargetPolicy.requiredActivity(packageName);
        ResolveInfo selected = null;
        for (ResolveInfo candidate : candidates) {
            if (candidate == null || candidate.activityInfo == null
                    || !TextUtils.equals(packageName, candidate.activityInfo.packageName)) {
                continue;
            }
            if (requiredActivity == null) {
                if (selected == null) {
                    selected = candidate;
                }
            } else if (TextUtils.equals(requiredActivity, candidate.activityInfo.name)) {
                selected = candidate;
                break;
            }
        }
        if (selected == null || selected.activityInfo == null) {
            return null;
        }
        ComponentName component = new ComponentName(
                selected.activityInfo.packageName, selected.activityInfo.name);
        return probe.setComponent(component);
    }

    private File imageDragDirectory() {
        return new File(getCacheDir(), "drag");
    }

    private void cleanupStaleImageDragFiles() {
        File[] files = imageDragDirectory().listFiles();
        if (files == null) {
            return;
        }
        long cutoff = System.currentTimeMillis() - IMAGE_DRAG_CACHE_TTL_MS;
        for (File file : files) {
            if (file.isFile() && file.lastModified() < cutoff) {
                deleteImageDragFile(file);
            }
        }
    }

    private void scheduleImageDragFileDeletion(File file) {
        mainHandler.postDelayed(() -> deleteImageDragFile(file), IMAGE_DRAG_CACHE_TTL_MS);
    }

    private static void deleteImageDragFile(File file) {
        if (file != null && file.isFile() && !file.delete()) {
            file.deleteOnExit();
        }
    }

    private boolean onCrossAppLaunch(int sourceDisplayId, String sourcePackage,
                                     Intent intent, String targetPackage,
                                     String sharedImageMimeType,
                                     ParcelFileDescriptor sharedImageDescriptor) {
        if (activityDestroyed || intent == null || TextUtils.isEmpty(sourcePackage)) {
            return false;
        }
        RootVirtualDisplayHost sourceHost = findRootVirtualDisplayHost(sourceDisplayId);
        if (TextUtils.isEmpty(targetPackage)
                || TextUtils.equals(sourcePackage, targetPackage)
                || TextUtils.equals(getPackageName(), targetPackage)) {
            return false;
        }
        if (sourceHost == null) {
            return false;
        }
        int sourceSlot = sourceHost.getSlot();
        LauncherApp sourceApp = sourceSlot >= 0 && sourceSlot < windowCapacity
                ? windowApps[sourceSlot] : null;
        if (sourceApp == null || !TextUtils.equals(sourceApp.packageName, sourcePackage)) {
            return false;
        }
        LauncherApp targetApp = createLauncherAppForPackage(targetPackage);
        if (targetApp == null) {
            return false;
        }
        ComponentName component = intent.getComponent();
        if (component != null && !TextUtils.equals(component.getPackageName(), targetPackage)) {
            return false;
        }
        if (sharedImageDescriptor != null
                && !TextUtils.isEmpty(sharedImageMimeType)
                && sharedImageMimeType.startsWith("image/")) {
            return enqueueCrossAppImageRoute(
                    sourceSlot, sourcePackage, targetApp, intent,
                    sharedImageMimeType, sharedImageDescriptor);
        }
        RoutedAppLaunch routedLaunch = new RoutedAppLaunch(
                sourceSlot, sourcePackage, targetApp, new Intent(intent), null);
        return mainHandler.post(() -> enqueueCrossAppRoute(routedLaunch));
    }

    private boolean enqueueCrossAppImageRoute(
            int sourceSlot, String sourcePackage, LauncherApp targetApp,
            Intent originalIntent, String mimeType,
            ParcelFileDescriptor sharedImageDescriptor) {
        ParcelFileDescriptor descriptorCopy = null;
        File imageFile;
        try {
            descriptorCopy = ParcelFileDescriptor.dup(
                    sharedImageDescriptor.getFileDescriptor());
            imageFile = newSharedImageFile(mimeType);
        } catch (IOException | RuntimeException e) {
            if (descriptorCopy != null) {
                try {
                    descriptorCopy.close();
                } catch (IOException ignored) {
                }
            }
            Log.w(TAG, "Cannot retain cross-app shared image", e);
            return false;
        }
        ParcelFileDescriptor retainedDescriptor = descriptorCopy;
        Intent originalCopy = new Intent(originalIntent);
        try {
            imageDragIoExecutor.execute(() -> {
                if (!copySharedImage(retainedDescriptor, imageFile)) {
                    deleteImageDragFile(imageFile);
                    return;
                }
                Uri localUri;
                Intent localizedIntent;
                try {
                    localUri = FileProvider.getUriForFile(
                            this, getPackageName() + ".drag-files", imageFile);
                    grantUriPermission(targetApp.packageName, localUri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    localizedIntent = localizeImageShareIntent(
                            originalCopy, localUri, mimeType);
                } catch (RuntimeException e) {
                    Log.w(TAG, "Cannot authorize retained shared image", e);
                    deleteImageDragFile(imageFile);
                    return;
                }
                RoutedAppLaunch routedLaunch = new RoutedAppLaunch(
                        sourceSlot, sourcePackage, targetApp,
                        localizedIntent, imageFile);
                if (!mainHandler.post(() -> enqueueCrossAppRoute(routedLaunch))) {
                    deleteImageDragFile(imageFile);
                }
            });
            return true;
        } catch (RuntimeException e) {
            try {
                retainedDescriptor.close();
            } catch (IOException ignored) {
            }
            deleteImageDragFile(imageFile);
            Log.w(TAG, "Cannot queue cross-app image copy", e);
            return false;
        }
    }

    private File newSharedImageFile(String mimeType) throws IOException {
        File directory = imageDragDirectory();
        if ((!directory.isDirectory() && !directory.mkdirs()) || !directory.isDirectory()) {
            throw new IOException("drag cache directory unavailable");
        }
        return new File(directory, "share-" + UUID.randomUUID()
                + ImageFileNamePolicy.extensionForMime(mimeType));
    }

    private boolean copySharedImage(ParcelFileDescriptor descriptor, File destination) {
        long copied = 0L;
        try (ParcelFileDescriptor.AutoCloseInputStream input =
                     new ParcelFileDescriptor.AutoCloseInputStream(descriptor);
             FileOutputStream output = new FileOutputStream(destination)) {
            byte[] buffer = new byte[128 * 1024];
            int count;
            while ((count = input.read(buffer)) >= 0) {
                if (count == 0) {
                    continue;
                }
                copied += count;
                if (copied > MAX_SHARED_IMAGE_BYTES) {
                    throw new IOException("shared image exceeds OneStep limit");
                }
                output.write(buffer, 0, count);
            }
            output.flush();
            if (copied == 0L) {
                throw new IOException("empty shared image");
            }
            Log.i(TAG, "Retained cross-app shared image: bytes=" + copied);
            return true;
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "Retain cross-app shared image failed after bytes=" + copied, e);
            return false;
        }
    }

    private Intent localizeImageShareIntent(Intent original, Uri localUri, String mimeType) {
        Intent localized = new Intent(original)
                .setType(mimeType)
                .putExtra(Intent.EXTRA_STREAM, localUri)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .putExtra(EXTRA_IMAGE_SHARE_ROUTE, true);
        localized.setClipData(ClipData.newUri(
                getContentResolver(), "OneStep image", localUri));
        Intent nested = nestedShareIntent(original);
        if (nested != null) {
            localized.putExtra(Intent.EXTRA_INTENT,
                    localizeImageShareIntent(nested, localUri, mimeType));
        }
        return localized;
    }

    private static Intent nestedShareIntent(Intent intent) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                return intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class);
            }
            return intent.getParcelableExtra(Intent.EXTRA_INTENT);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void enqueueCrossAppRoute(RoutedAppLaunch routedLaunch) {
        if (activityDestroyed || routedLaunch == null) {
            if (routedLaunch != null) {
                deleteImageDragFile(routedLaunch.sharedImageFile);
            }
            return;
        }
        while (pendingCrossAppRoutes.size() >= MAX_PENDING_CROSS_APP_ROUTES) {
            deleteImageDragFile(pendingCrossAppRoutes.removeFirst().sharedImageFile);
        }
        pendingCrossAppRoutes.addLast(routedLaunch);
        mainHandler.removeCallbacks(drainCrossAppRoutesRunnable);
        mainHandler.post(drainCrossAppRoutesRunnable);
    }

    private void drainCrossAppRoutes() {
        if (activityDestroyed || pendingCrossAppRoutes.isEmpty()) {
            return;
        }
        if (isCrossAppRouteUiBusy()) {
            mainHandler.postDelayed(drainCrossAppRoutesRunnable, CROSS_APP_ROUTE_RETRY_MS);
            return;
        }
        RoutedAppLaunch launch = pendingCrossAppRoutes.peekFirst();
        LauncherApp currentSource = launch.sourceSlot >= 0 && launch.sourceSlot < windowCapacity
                ? windowApps[launch.sourceSlot] : null;
        if (currentSource != null
                && TextUtils.equals(currentSource.packageName, launch.sourcePackage)
                && launch.sourceSlot != activeMainSlot) {
            switchMainSlot(launch.sourceSlot, true);
            mainHandler.postDelayed(drainCrossAppRoutesRunnable, CROSS_APP_ROUTE_RETRY_MS);
            return;
        }

        pendingCrossAppRoutes.removeFirst();
        int existingSlot = findSlot(launch.targetApp);
        if (launch.sharedImageFile != null && existingSlot >= 0
                && !embeddedSlotClosing[existingSlot]
                && launchRoutedImageShare(launch, existingSlot)) {
            Log.i(TAG, "Route retained image directly into existing target: source="
                    + launch.sourcePackage + ", target=" + launch.targetApp.packageName
                    + ", slot=" + existingSlot);
            if (!pendingCrossAppRoutes.isEmpty()) {
                mainHandler.postDelayed(
                        drainCrossAppRoutesRunnable, CROSS_APP_ROUTE_RETRY_MS);
            }
            return;
        }
        if (launch.sharedImageFile != null) {
            scheduleImageDragFileDeletion(launch.sharedImageFile);
        }
        routedLaunchIntents.put(launch.targetApp.instanceKey(), launch.intent);
        if (existingSlot >= 0 && existingSlot != activeMainSlot
                && !embeddedSlotClosing[existingSlot]) {
            switchMainSlot(existingSlot, true);
        } else {
            addOrFocusApp(launch.targetApp);
        }
        Log.i(TAG, "Route cross-app launch inside OneStep: source=" + launch.sourcePackage
                + " sourceSlot=" + launch.sourceSlot
                + " target=" + launch.targetApp.packageName
                + " existingSlot=" + existingSlot);
        if (!pendingCrossAppRoutes.isEmpty()) {
            mainHandler.postDelayed(drainCrossAppRoutesRunnable, CROSS_APP_ROUTE_RETRY_MS);
        }
    }

    private boolean launchRoutedImageShare(RoutedAppLaunch launch, int targetSlot) {
        if (launch == null || launch.sharedImageFile == null
                || !launch.sharedImageFile.isFile()
                || targetSlot < 0 || targetSlot >= windowCapacity) {
            return false;
        }
        LauncherApp targetApp = windowApps[targetSlot];
        EmbeddedAppHost host = embeddedHosts[targetSlot];
        if (targetApp == null || !targetApp.isSameInstance(launch.targetApp)
                || !(host instanceof RootVirtualDisplayHost)) {
            return false;
        }
        Uri uri;
        Intent share;
        try {
            uri = FileProvider.getUriForFile(
                    this, getPackageName() + ".drag-files", launch.sharedImageFile);
            grantUriPermission(targetApp.packageName, uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
            share = createImageShareIntent(
                    targetApp.packageName, uri,
                    TextUtils.isEmpty(launch.intent.getType())
                            ? "image/*" : launch.intent.getType());
        } catch (RuntimeException e) {
            Log.w(TAG, "Cannot prepare retained image share", e);
            return false;
        }
        if (share == null || !((RootVirtualDisplayHost) host)
                .launchImageShareActivity(targetApp, share)) {
            Log.w(TAG, "Retained image share launch failed: target="
                    + targetApp.packageName);
            return false;
        }
        scheduleImageDragFileDeletion(launch.sharedImageFile);
        armImageSharePromotion(targetSlot, targetApp, share.getComponent());
        return true;
    }

    private boolean isCrossAppRouteUiBusy() {
        return isWindowAnimationRunning() || mainSlotSwitchPendingSlot >= 0
                || mainContentReplacementPendingSlot >= 0 || pendingMainAppStartSlot >= 0
                || pendingInternalSettingsSlot >= 0;
    }

    private Intent consumeRoutedLaunchIntent(int slot, String packageName) {
        if (slot < 0 || slot >= windowCapacity || TextUtils.isEmpty(packageName)) {
            return null;
        }
        LauncherApp app = windowApps[slot];
        if (app == null || !TextUtils.equals(app.packageName, packageName)) {
            return null;
        }
        Intent routedIntent = routedLaunchIntents.remove(app.instanceKey());
        if (routedIntent == null && app.isCurrentUser()) {
            routedIntent = routedLaunchIntents.remove(packageName);
        }
        if (routedIntent != null
                && routedIntent.getBooleanExtra(EXTRA_IMAGE_SHARE_ROUTE, false)) {
            armImageSharePromotion(slot, app, routedIntent.getComponent());
        }
        return routedIntent;
    }

    private boolean hasRoutedLaunchIntent(LauncherApp app) {
        return app != null && (routedLaunchIntents.containsKey(app.instanceKey())
                || (app.isCurrentUser()
                && routedLaunchIntents.containsKey(app.packageName)));
    }

    private void retryPendingBusyAddOrFocus() {
        LauncherApp app = pendingBusyAddOrFocusApp;
        pendingBusyAddOrFocusApp = null;
        if (activityDestroyed || app == null) {
            return;
        }
        if (isWindowAnimationRunning() || mainSlotSwitchPendingSlot >= 0
                || mainContentReplacementPendingSlot >= 0 || pendingMainAppStartSlot >= 0
                || pendingInternalSettingsSlot >= 0) {
            pendingBusyAddOrFocusApp = app;
            mainHandler.postDelayed(
                    retryPendingBusyAddOrFocusRunnable, CROSS_APP_ROUTE_RETRY_MS);
            return;
        }
        addOrFocusApp(app, pendingBusyAddOrFocusAnimate);
    }

    private void addOrFocusApp(LauncherApp app) {
        addOrFocusApp(app, true);
    }

    private void addOrFocusApp(LauncherApp app, boolean animateSlotSwap) {
        if (app == null) {
            return;
        }
        if (slotShelfAnimationController != null
                && slotShelfAnimationController.restore(app, () -> addOrFocusApp(app, animateSlotSwap))) {
            return;
        }
        Log.i(TAG, "addOrFocusApp: app=" + app.componentKey()
                + ", homeEntry=" + app.isHomeEntry()
                + ", activeMain=" + activeMainSlot);
        if (workspaceTaskClient == null) {
            showEmbeddingHintIfNeeded("Xposed 系统窗口服务不可用");
            return;
        }
        workspaceTaskClient.retryIfDisconnected();
        if (isWindowAnimationRunning() || mainSlotSwitchPendingSlot >= 0
                || mainContentReplacementPendingSlot >= 0 || pendingMainAppStartSlot >= 0
                || pendingInternalSettingsSlot >= 0) {
            Log.i(TAG, "addOrFocusApp deferred: busy, app=" + app.componentKey());
            pendingBusyAddOrFocusApp = app;
            pendingBusyAddOrFocusAnimate = animateSlotSwap;
            mainHandler.removeCallbacks(retryPendingBusyAddOrFocusRunnable);
            mainHandler.postDelayed(
                    retryPendingBusyAddOrFocusRunnable, CROSS_APP_ROUTE_RETRY_MS);
            return;
        }

        if (settingsStore.loadTopAppSortMode() == 1
                && SystemClock.uptimeMillis() - lastTopAppUsageQueryAt >= 30_000L) {
            refreshTopAppUsageAsync();
        }
        boolean replaceMainSettings = isInternalSettingsSlot(activeMainSlot);
        int existingSlot = findSlot(app);
        if (existingSlot < 0 && !app.isHomeEntry()
                && !workspaceTaskClient.hasStartedDesktopLaunch(app)
                && !routedLaunchIntents.containsKey(app.instanceKey())) {
            // An adopted task can be labeled by its current page instead of its launcher activity.
            existingSlot = findSlotHostingPackage(app.packageName, app.userHandle);
        }
        if (existingSlot >= 0 && !embeddedSlotClosing[existingSlot]) {
            if (workspaceTaskClient.hasStartedDesktopLaunch(app)
                    && embeddedHosts[existingSlot] instanceof WorkspaceTaskHost host) {
                host.reuseSlotForDesktopLaunch(app);
                syncEmbeddedSlot(existingSlot);
            } else {
                workspaceTaskClient.discardDesktopLaunch(app);
            }
        }
        if (replaceMainSettings) {
            if (existingSlot >= 0 && embeddedSlotClosing[existingSlot]) {
                return;
            }
            if (existingSlot >= 0 && existingSlot != activeMainSlot) {
                switchMainSlot(existingSlot, animateSlotSwap);
                return;
            }
            int mainDesktopSlot = findDisplayedMainDesktopSlot();
            if (mainDesktopSlot >= 0 && mainDesktopSlot != activeMainSlot) {
                suppressEmbeddedStarts = false;
                stageAppForMainDesktopReplacement(mainDesktopSlot, app);
                return;
            }
            int emptySideSlot = findEmptySideSlot();
            if (emptySideSlot >= 0) {
                stageAppForMainPromotion(emptySideSlot, app);
                return;
            }
            Log.i(TAG, "addOrFocusApp: settings branch fallback replace, app="
                    + app.componentKey() + ", existing=" + existingSlot);
            replaceInternalSettingsWithApp(app, existingSlot);
            return;
        }
        if (existingSlot >= 0) {
            if (embeddedSlotClosing[existingSlot]) {
                Log.i(TAG, "addOrFocusApp blocked: existing slot closing, app="
                        + app.componentKey() + ", slot=" + existingSlot);
                return;
            }
            if (existingSlot != activeMainSlot) {
                switchMainSlot(existingSlot, animateSlotSwap);
                return;
            }
            renderWindows();
            if (embeddedHosts[existingSlot] instanceof RootVirtualDisplayHost) {
                syncEmbeddedSlot(existingSlot);
            }
            return;
        }

        suppressEmbeddedStarts = false;
        int emptySideSlot = findEmptySideSlot();
        boolean mainOccupied = windowApps[activeMainSlot] != null;
        int desktop = workspaceDesktopSlot();
        if (desktop >= 0 && mainOccupied && emptySideSlot < 0 && findEmptyInactiveMainSlot() < 0
                && isWindowSlotEnabled(desktop)) {
            if (isMainPaneSlot(desktop)) {
                if (desktop == activeMainSlot || activateMainPane(desktop, false)) {
                    replaceAppInSlot(desktop, app);
                }
            } else {
                stageAppForMainDesktopReplacement(desktop, app);
            }
            return;
        }
        int mainDesktopSlot = findDisplayedMainDesktopSlot();
        if (mainDesktopSlot >= 0 && mainDesktopSlot != activeMainSlot
                && isMainPaneSlot(mainDesktopSlot)) {
            activateMainPane(mainDesktopSlot, false);
            replaceAppInSlot(mainDesktopSlot, app);
            return;
        }
        int emptyMainSlot = findEmptyInactiveMainSlot();
        int preferredMainSlot = getPreferredNewAppMainSlot();
        AppLaunchPlacement placement = AppLaunchPlacement.decide(
                activeMainSlot, mainOccupied, emptyMainSlot, emptySideSlot, mainDesktopSlot,
                preferredMainSlot);
        Log.i(TAG, "addOrFocusApp placement: app=" + app.componentKey()
                + ", action=" + placement.action + ", targetSlot=" + placement.targetSlot
                + ", mainOccupied=" + mainOccupied + ", emptyMain=" + emptyMainSlot
                + ", emptySide=" + emptySideSlot + ", mainDesktop=" + mainDesktopSlot
                + ", preferredMain=" + preferredMainSlot);
        switch (placement.action) {
            case START_IN_MAIN:
                startAppInSlot(placement.targetSlot, app);
                break;
            case START_IN_EMPTY_MAIN:
                if (activateMainPane(placement.targetSlot, false)) {
                    startAppInSlot(placement.targetSlot, app);
                    scheduleHostedDisplayFocus("app started in empty main pane");
                }
                break;
            case START_IN_SIDE_AND_PROMOTE:
                if (preferredMainSlot >= 0 && preferredMainSlot != activeMainSlot
                        && !activateMainPane(preferredMainSlot, false)) {
                    return;
                }
                stageAppForMainPromotion(placement.targetSlot, app);
                break;
            case REPLACE_SIDE_AND_PROMOTE:
                stageAppForMainDesktopReplacement(placement.targetSlot, app);
                break;
            case REPLACE_MAIN:
                if (isMainPaneSlot(placement.targetSlot)
                        && placement.targetSlot != activeMainSlot
                        && !activateMainPane(placement.targetSlot, false)) {
                    return;
                }
                if (isInternalSettingsSlot(placement.targetSlot)) {
                    replaceInternalSettingsWithApp(app, -1);
                } else {
                    replaceAppInSlot(placement.targetSlot, app);
                }
                break;
        }
    }

    private boolean hasRootAccessForAppLaunch() {
        for (EmbeddedAppHost host : embeddedHosts) {
            if (host instanceof RootVirtualDisplayHost
                    && ((RootVirtualDisplayHost) host).hasRootAccess()) {
                return true;
            }
        }
        return false;
    }

    private void finishShelvedSlot(int slot, LauncherApp app) {
        if (slot < 0 || slot >= windowCapacity || app == null
                || windowApps[slot] == null || !app.isSameInstance(windowApps[slot])) {
            return;
        }
        embeddedSyncGenerations[slot]++;
        windowApps[slot] = null;
        clearHostedAppRevealState(slot);
        clearPendingMainPromotionContent(slot);
        windowViews[slot].setLiveAppVisible(false);
        renderWindows();
        applyWindowLayout(false);
    }

    private int getPreferredNewAppMainSlot() {
        if (!dualMainLayout || !multiWindowMode || secondMainSlot < 0) {
            return -1;
        }
        int edgeMainSlot = getEdgeMainSlot();
        int middleMainSlot = getMiddleMainSlot();
        if (!isMainPaneSlot(edgeMainSlot) || !isMainPaneSlot(middleMainSlot)
                || edgeMainSlot == middleMainSlot || windowApps[edgeMainSlot] == null) {
            return -1;
        }
        return middleMainSlot;
    }

    private void startAppInSlot(int slot, LauncherApp app) {
        startAppInSlot(slot, app, true, false);
    }

    private void stageAppForMainPromotion(int slot, LauncherApp app) {
        if (activityDestroyed || slot < 0 || slot >= windowCapacity || app == null
                || slot == activeMainSlot || windowApps[slot] != null
                || embeddedSlotClosing[slot]
                || (!sideSlotOrder.contains(slot) && !(app.isHomeEntry() && isMainPaneSlot(slot)))
                || isWindowAnimationRunning() || mainSlotSwitchPendingSlot >= 0
                || mainContentReplacementPendingSlot >= 0
                || pendingMainAppStartSlot >= 0 || pendingInternalSettingsSlot >= 0) {
            Log.i(TAG, "stageAppForMainPromotion rejected: slot=" + slot
                    + ", app=" + (app == null ? "null" : app.componentKey())
                    + ", occupied=" + (slot >= 0 && slot < windowCapacity
                            && windowApps[slot] != null)
                    + ", closing=" + (slot >= 0 && slot < windowCapacity
                            && embeddedSlotClosing[slot])
                    + ", inSideOrder=" + sideSlotOrder.contains(slot)
                    + ", animRunning=" + isWindowAnimationRunning()
                    + ", switchPending=" + mainSlotSwitchPendingSlot
                    + ", replacePending=" + mainContentReplacementPendingSlot
                    + ", appStartPending=" + pendingMainAppStartSlot);
            return;
        }
        pendingMainAppStartSlot = slot;
        pendingMainAppStart = app;
        if (!isWorkspaceDockActive() && embeddedHosts[slot] instanceof WorkspaceTaskHost) {
            // Keep the current main pane visible until the new task has bound to its side slot.
            startAppInSlot(slot, app, false, false);
            mainHandler.postDelayed(() -> {
                if (pendingMainAppStartSlot == slot && pendingMainAppStart == app) {
                    clearPendingMainAppStart(slot);
                    scheduleDeferredWindowSwitchWorkFlush();
                }
            }, 8_000L);
            return;
        }
        embeddedSyncGenerations[slot]++;
        windowViews[slot].setLiveAppVisible(false);
        switchMainSlot(slot, !isWorkspaceDockActive());
        if (isPendingMainAppStartSlot(slot)) {
            clearPendingMainAppStart(slot);
            startAppInSlot(slot, app, false, false);
        }
    }

    private boolean isPendingMainAppStartSlot(int slot) {
        return slot >= 0 && slot == pendingMainAppStartSlot && pendingMainAppStart != null;
    }

    private void startPendingMainAppAfterPromotion(int slot) {
        if (!isPendingMainAppStartSlot(slot) || slot != activeMainSlot) {
            return;
        }
        LauncherApp app = pendingMainAppStart;
        clearPendingMainAppStart(slot);
        LauncherApp currentApp = windowApps[slot];
        if (currentApp != null && currentApp.isHomeEntry()) {
            replaceAppInSlot(slot, app);
            return;
        }
        startAppInSlot(slot, app, false, false);
    }

    private void stageAppForMainDesktopReplacement(int slot, LauncherApp app) {
        if (activityDestroyed || slot < 0 || slot >= windowCapacity || app == null
                || slot == activeMainSlot || !isDisplayedMainDesktopSlot(slot)
                || embeddedSlotClosing[slot]
                || !sideSlotOrder.contains(slot) || isWindowAnimationRunning()
                || mainSlotSwitchPendingSlot >= 0 || mainContentReplacementPendingSlot >= 0
                || pendingMainAppStartSlot >= 0 || pendingInternalSettingsSlot >= 0) {
            Log.i(TAG, "stageAppForMainDesktopReplacement rejected: slot=" + slot
                    + ", app=" + (app == null ? "null" : app.componentKey())
                    + ", isDesktop=" + (slot >= 0 && slot < windowCapacity
                            && isDisplayedMainDesktopSlot(slot))
                    + ", closing=" + (slot >= 0 && slot < windowCapacity
                            && embeddedSlotClosing[slot])
                    + ", inSideOrder=" + sideSlotOrder.contains(slot)
                    + ", animRunning=" + isWindowAnimationRunning()
                    + ", switchPending=" + mainSlotSwitchPendingSlot
                    + ", replacePending=" + mainContentReplacementPendingSlot
                    + ", appStartPending=" + pendingMainAppStartSlot);
            return;
        }
        pendingMainAppStartSlot = slot;
        pendingMainAppStart = app;
        embeddedSyncGenerations[slot]++;
        scheduleStagedPromotionWatchdog(slot);
        switchMainSlot(slot, true);
    }

    private void clearPendingMainAppStart(int slot) {
        if (slot != pendingMainAppStartSlot) {
            return;
        }
        pendingMainAppStartSlot = -1;
        pendingMainAppStart = null;
    }

    private void stageInternalSettingsForMainPromotion(int slot) {
        if (activityDestroyed || settingsPanelController == null || slot < 0
                || slot >= windowCapacity || slot == activeMainSlot || windowApps[slot] != null
                || embeddedSlotClosing[slot] || !sideSlotOrder.contains(slot)
                || isWindowAnimationRunning() || mainSlotSwitchPendingSlot >= 0
                || mainContentReplacementPendingSlot >= 0
                || pendingMainAppStartSlot >= 0 || pendingInternalSettingsSlot >= 0) {
            return;
        }
        pendingInternalSettingsSlot = slot;
        embeddedSyncGenerations[slot]++;
        windowViews[slot].setLiveAppVisible(false);
        scheduleStagedPromotionWatchdog(slot);
        switchMainSlot(slot, true);
    }

    private boolean isPendingInternalSettingsSlot(int slot) {
        return slot >= 0 && slot == pendingInternalSettingsSlot;
    }

    private void showPendingInternalSettingsAfterPromotion(int slot) {
        if (!isPendingInternalSettingsSlot(slot) || slot != activeMainSlot
                || settingsPanelController == null) {
            return;
        }
        pendingInternalSettingsSlot = -1;
        if (windowApps[slot] != null || embeddedSlotClosing[slot]) {
            
            return;
        }
        settingsPanelController.showInWindow(windowViews[slot]);
        animateInternalSettingsAppear(slot);
    }

    private void clearPendingMainPromotionContent(int slot) {
        clearPendingMainAppStart(slot);
        if (slot == pendingInternalSettingsSlot) {
            pendingInternalSettingsSlot = -1;
        }
    }

    private void startAppInSlot(int slot, LauncherApp app, boolean animateAppearance,
                                boolean fadeIn) {
        if (activityDestroyed || slot < 0 || slot >= windowCapacity || app == null) {
            return;
        }
        windowApps[slot] = app;
        if (multiWindowMode && revealSideSlot(sideSlotOrder.indexOf(slot))) applyWindowLayout(false);
        renderWindows();
        syncEmbeddedSlot(slot);
        if (animateAppearance) {
            animateWindowAppAppear(slot, app, fadeIn);
        }
    }

    private void replaceAppInSlot(int slot, LauncherApp replacementApp) {
        if (activityDestroyed || slot < 0 || slot >= windowCapacity || replacementApp == null
                || embeddedSlotClosing[slot]) {
            return;
        }
        LauncherApp previousApp = windowApps[slot];
        EmbeddedAppHost previousHost = embeddedHosts[slot];
        if (previousApp == null || previousHost == null) {
            startAppInSlot(slot, replacementApp);
            return;
        }
        if (previousApp.isSameInstance(replacementApp)) {
            startAppInSlot(slot, replacementApp);
            return;
        }

        if (slot == activeMainSlot) {
            previousHost.invalidateTaskResolution();
            mainSlotSwitchGeneration++;
            clearPendingMainSlotSwitch();
            launchMainAppReplacement(slot, previousApp, previousHost, replacementApp);
            return;
        }

        embeddedSlotClosing[slot] = true;
        embeddedSyncGenerations[slot]++;
        previousHost.invalidateTaskResolution();
        windowViews[slot].setLiveAppVisible(false);

        Runnable onClosed = () -> mainHandler.post(() -> {
            if (activityDestroyed || slot < 0 || slot >= windowCapacity
                    || embeddedHosts[slot] != previousHost
                    || windowApps[slot] != previousApp) {
                return;
            }
            embeddedSlotClosing[slot] = false;
            startAppInSlot(slot, replacementApp);
        });
        try {
            previousHost.closeApp(previousApp, onClosed);
        } catch (RuntimeException e) {
            Log.w(TAG, "Replace app close failed for slot " + slot + ": "
                    + e.getClass().getSimpleName());
            onClosed.run();
        }
    }

    private void launchMainAppReplacement(int slot, LauncherApp previousApp,
                                          EmbeddedAppHost previousHost,
                                          LauncherApp replacementApp) {
        OneStepWindowView windowView = windowViews[slot];
        if (windowView == null) {
            startAppInSlot(slot, replacementApp);
            return;
        }
        final int replacementGeneration = ++mainContentReplacementGeneration;
        mainContentReplacementPendingSlot = slot;
        scheduleContentReplacementWatchdog(slot, replacementGeneration);
        windowView.animate().cancel();
        windowView.setAlpha(1f);
        windowView.setScaleX(1f);
        windowView.setScaleY(1f);
        windowView.setTranslationX(0f);
        windowView.setTranslationY(0f);
        beginMainAppReplacementLaunch(slot, previousApp, previousHost,
                replacementApp, windowView, replacementGeneration);
    }

    private void beginMainAppReplacementLaunch(
            int slot, LauncherApp previousApp, EmbeddedAppHost previousHost,
            LauncherApp replacementApp, OneStepWindowView windowView,
            int replacementGeneration) {
        if (replacementGeneration != mainContentReplacementGeneration) {
            return;
        }
        if (activityDestroyed || slot != activeMainSlot
                || embeddedHosts[slot] != previousHost
                || windowApps[slot] != previousApp) {
            mainContentReplacementPendingSlot = -1;
            return;
        }
        embeddedSyncGenerations[slot]++;
        windowApps[slot] = replacementApp;
        
        
        renderWindows();
        setHostedSurfaceAlpha(slot, 1f);
        windowView.setLiveAppVisible(true);
        boolean launchStarted = previousHost.start(replacementApp);
        if (!launchStarted) {
            windowApps[slot] = previousApp;
            mainContentReplacementPendingSlot = -1;
            windowView.setLiveAppVisible(true);
            setHostedSurfaceAlpha(slot, 1f);
            renderWindows();
            showEmbeddingHintIfNeeded(previousHost.getUnavailableReason());
            return;
        }
        mainContentReplacementPendingSlot = -1;
        Log.i(TAG, "Launch replacement with WindowManager starting surface: previous="
                + previousApp.packageName + ", replacement="
                + replacementApp.packageName + ", slot=" + slot);
    }

    private void replaceMainWithInternalSettings() {
        int slot = activeMainSlot;
        LauncherApp previousApp = windowApps[slot];
        EmbeddedAppHost previousHost = embeddedHosts[slot];
        OneStepWindowView windowView = windowViews[slot];
        if (previousApp == null || previousHost == null || windowView == null) {
            windowApps[slot] = null;
            clearHostedAppRevealState(slot);
            renderWindows();
            settingsPanelController.showInWindow(windowView);
            animateInternalSettingsAppear(slot);
            return;
        }

        previousHost.invalidateTaskResolution();
        mainSlotSwitchGeneration++;
        clearPendingMainSlotSwitch();
        final int replacementGeneration = ++mainContentReplacementGeneration;
        mainContentReplacementPendingSlot = slot;
        scheduleContentReplacementWatchdog(slot, replacementGeneration);
        windowView.animate().cancel();
        windowView.setScaleX(1f);
        windowView.setScaleY(1f);
        windowView.setTranslationX(0f);
        windowView.setTranslationY(0f);
        windowView.animate()
                .alpha(0f)
                .setDuration(MAIN_APP_REPLACE_FADE_OUT_MS)
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .withEndAction(() -> {
                    if (replacementGeneration != mainContentReplacementGeneration) {
                        return;
                    }
                    mainContentReplacementPendingSlot = -1;
                    if (activityDestroyed || !multiWindowMode || exitOneStepPending || slot != activeMainSlot
                            || windowApps[slot] != previousApp) {
                        windowView.setAlpha(1f);
                        return;
                    }
                    embeddedSyncGenerations[slot]++;
                    previousHost.sendHome();
                    windowApps[slot] = null;
                    clearHostedAppRevealState(slot);
                    renderWindows();
                    settingsPanelController.showInWindow(windowView);
                    Log.i(TAG, "Show internal settings and let Android background previous "
                            + "main app: previous=" + previousApp.packageName + ", slot=" + slot);
                    animateInternalSettingsAppear(slot);
                })
                .start();
    }

    private void replaceInternalSettingsWithApp(LauncherApp app, int existingSlot) {
        int slot = activeMainSlot;
        OneStepWindowView windowView = windowViews[slot];
        if (windowView == null || !isInternalSettingsSlot(slot)) {
            hideInternalSettingsPage();
            startAppInSlot(slot, app);
            return;
        }

        final int replacementGeneration = ++mainContentReplacementGeneration;
        mainContentReplacementPendingSlot = slot;
        scheduleContentReplacementWatchdog(slot, replacementGeneration);
        windowView.animate().cancel();
        windowView.setScaleX(1f);
        windowView.setScaleY(1f);
        windowView.setTranslationX(0f);
        windowView.setTranslationY(0f);
        windowView.animate()
                .alpha(0f)
                .setDuration(MAIN_APP_REPLACE_FADE_OUT_MS)
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .withEndAction(() -> {
                    if (replacementGeneration != mainContentReplacementGeneration) {
                        return;
                    }
                    mainContentReplacementPendingSlot = -1;
                    if (activityDestroyed || slot != activeMainSlot
                            || !isInternalSettingsSlot(slot)) {
                        windowView.setAlpha(1f);
                        return;
                    }
                    hideInternalSettingsPage();
                    windowView.setAlpha(1f);
                    if (existingSlot >= 0 && existingSlot != slot
                            && existingSlot < windowCapacity
                            && windowApps[existingSlot] != null
                            && !embeddedSlotClosing[existingSlot]) {
                        switchMainSlot(existingSlot, true);
                        return;
                    }
                    startAppInSlot(slot, app, true, true);
                })
                .start();
    }

    private void animateWindowAppAppear(int slot, LauncherApp expectedApp, boolean fadeIn) {
        animateWindowContentAppear(slot, fadeIn, () -> {
            LauncherApp currentApp = windowApps[slot];
            return currentApp != null && currentApp.isSameInstance(expectedApp);
        });
    }

    private void animateInternalSettingsAppear(int slot) {
        if (pinnedWindowSlot >= 0 || shouldExpandWorkspaceSettings()) applyWindowLayout(false);
        animateWindowContentAppear(slot, true, () -> isInternalSettingsSlot(slot));
    }

    private void animateWindowContentAppear(int slot, boolean fadeIn,
                                            BooleanSupplier stillCurrent) {
        if (slot < 0 || slot >= windowCapacity || !isWindowSlotEnabled(slot)
                || !stillCurrent.getAsBoolean()) {
            return;
        }
        OneStepWindowView windowView = windowViews[slot];
        if (windowView == null) {
            return;
        }
        windowView.animate().cancel();
        windowView.setPivotX(windowView.getWidth() / 2f);
        windowView.setPivotY(windowView.getHeight() / 2f);
        windowView.setTranslationX(0f);
        windowView.setTranslationY(0f);
        windowView.setScaleX(WINDOW_SCALE_APPEAR_START);
        windowView.setScaleY(WINDOW_SCALE_APPEAR_START);
        windowView.setAlpha(fadeIn ? 0f : 1f);
        windowView.post(() -> {
            if (isWindowAnimationRunning() || !stillCurrent.getAsBoolean()) {
                return;
            }
            windowView.animate().cancel();
            windowView.setPivotX(windowView.getWidth() / 2f);
            windowView.setPivotY(windowView.getHeight() / 2f);
            windowView.setTranslationX(0f);
            windowView.setTranslationY(0f);
            windowView.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(WINDOW_SCALE_APPEAR_MS)
                    .setInterpolator(new AccelerateDecelerateInterpolator())
                    .start();
        });
    }

    private void refreshAllEmbeddedSlotLayouts() {
        refreshAllEmbeddedSlotLayouts(false);
    }

    private void refreshAllEmbeddedSlotLayouts(boolean forceVirtualDisplayResize) {
        if (isWindowAnimationRunning()) {
            scheduleEmbeddedSlotRefresh(forceVirtualDisplayResize);
            return;
        }
        forceVirtualDisplayResize |= forceEmbeddedLayoutRefresh;
        forceEmbeddedLayoutRefresh = false;
        embeddedLayoutRefreshPending = false;
        if (workspace != null) {
            workspace.removeCallbacks(refreshAllEmbeddedSlotLayoutsRunnable);
        }
        removeEmbeddedLayoutRefreshPreDrawListener();
        for (int slot = 0; slot < windowCapacity; slot++) {
            if (windowViews[slot] == null || embeddedSlotClosing[slot]) {
                continue;
            }
            if (!multiWindowMode && slot != activeMainSlot) {
                continue;
            }
            EmbeddedAppHost host = embeddedHosts[slot];
            boolean renderingEnabled = shouldRenderWindowSlot(slot);
            if (host != null) {
                host.setRenderingEnabled(renderingEnabled);
            }
            if (!renderingEnabled) {
                continue;
            }
            windowViews[slot].requestLayout();
            windowViews[slot].invalidate();
            if (host != null) {
                View hostView = host.getView();
                if (hostView != null) {
                    hostView.requestLayout();
                    hostView.invalidate();
                }
                host.refreshContainerSize(forceVirtualDisplayResize);
            }
        }
    }

    private void scheduleEmbeddedSlotRefresh() {
        scheduleEmbeddedSlotRefresh(false);
    }

    private void scheduleEmbeddedSlotRefresh(boolean forceVirtualDisplayResize) {
        if (workspace == null) {
            return;
        }
        forceEmbeddedLayoutRefresh |= forceVirtualDisplayResize;
        if (embeddedLayoutRefreshPending) {
            return;
        }
        embeddedLayoutRefreshPending = true;
        workspace.removeCallbacks(refreshAllEmbeddedSlotLayoutsRunnable);
        removeEmbeddedLayoutRefreshPreDrawListener();
        if (isWindowAnimationRunning()) {
            workspace.postDelayed(refreshAllEmbeddedSlotLayoutsRunnable,
                    EMBEDDED_LAYOUT_REFRESH_DELAY_MS);
            return;
        }
        if (!workspace.isLayoutRequested()) {
            workspace.requestLayout();
        }
        ViewTreeObserver observer = workspace.getViewTreeObserver();
        if (observer.isAlive()) {
            embeddedLayoutRefreshObserver = observer;
            embeddedLayoutRefreshPreDrawListener = new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    if (embeddedLayoutRefreshPreDrawListener != this) {
                        return true;
                    }
                    workspace.removeCallbacks(refreshAllEmbeddedSlotLayoutsRunnable);
                    runScheduledEmbeddedSlotRefresh();
                    return true;
                }
            };
            observer.addOnPreDrawListener(embeddedLayoutRefreshPreDrawListener);
        }
        workspace.postDelayed(refreshAllEmbeddedSlotLayoutsRunnable,
                EMBEDDED_LAYOUT_REFRESH_DELAY_MS);
    }

    private void runScheduledEmbeddedSlotRefresh() {
        embeddedLayoutRefreshPending = false;
        removeEmbeddedLayoutRefreshPreDrawListener();
        boolean forceVirtualDisplayResize = forceEmbeddedLayoutRefresh;
        forceEmbeddedLayoutRefresh = false;
        refreshAllEmbeddedSlotLayouts(forceVirtualDisplayResize);
    }

    private void cancelScheduledEmbeddedSlotRefresh() {
        if (workspace != null) {
            workspace.removeCallbacks(refreshAllEmbeddedSlotLayoutsRunnable);
        }
        embeddedLayoutRefreshPending = false;
        forceEmbeddedLayoutRefresh = false;
        removeEmbeddedLayoutRefreshPreDrawListener();
    }

    private void removeEmbeddedLayoutRefreshPreDrawListener() {
        if (embeddedLayoutRefreshObserver != null
                && embeddedLayoutRefreshObserver.isAlive()
                && embeddedLayoutRefreshPreDrawListener != null) {
            embeddedLayoutRefreshObserver.removeOnPreDrawListener(
                    embeddedLayoutRefreshPreDrawListener);
        }
        embeddedLayoutRefreshObserver = null;
        embeddedLayoutRefreshPreDrawListener = null;
    }

    private void dispatchMainBack() {
        if (handleOverlayBack()) {
            return;
        }
        dispatchHostedBack();
    }

    private void handleSystemBack() {
        if (handleOverlayBack()) {
            return;
        }
        if (!dispatchHostedBack()) {
            moveTaskToBack(true);
        }
    }

    private void setWorkspaceNavigationActive(boolean active) {
        if (!active) {
            closeWindowMoveMode();
            finishNativeContentDrag();
            if (hyperDragDropSessionActive || transferStationDropAnimating) endHyperDragDropSession();
        }
        WorkspaceTaskClient client = workspaceTaskClient;
        WorkspaceHostedTaskProvider.setWorkspaceActive(getTaskId(), active ? client : null);
        if (client != null) client.setNavigationActive(active);
    }

    private boolean dispatchHostedBack() {
        if (workspaceTaskHandoffPending || exitOneStepPending) return true;
        if (!multiWindowMode) return false;
        if (workspaceTaskClient != null) workspaceTaskClient.dispatchBack();
        return true;
    }

    private void onWorkspaceTaskReady(WorkspaceTaskHost host) {
        int slot = host.layoutSlot();
        if (activityDestroyed || exitOneStepPending || !multiWindowMode || embeddedHosts[slot] != host) return;
        UserHandle chosenProfile = host.takeResolvedLaunchProfile();
        LauncherApp requested = windowApps[slot];
        if (chosenProfile != null && requested != null && !chosenProfile.equals(requested.userHandle)) {
            LauncherApp selected = describeWorkspaceTask(requested.componentName, chosenProfile, false);
            if (isPendingMainAppStartSlot(slot) && pendingMainAppStart.isSameInstance(requested)) {
                pendingMainAppStart = selected;
            }
            windowApps[slot] = selected;
            host.updateBoundApp(selected);
            windowViews[slot].bind(selected, slot);
        }
        if (!isPendingMainAppStartSlot(slot) || !pendingMainAppStart.isSameInstance(windowApps[slot])) return;
        clearPendingMainAppStart(slot);
        switchMainSlot(slot, true);
        scheduleDeferredWindowSwitchWorkFlush();
    }

    private void onWorkspaceDesktopLaunch(WorkspaceTaskClient.DesktopLaunch launch) {
        if (activityDestroyed || exitOneStepPending || workspaceBackgroundReturnPending || !multiWindowMode) return;
        if (launch.taskId() != WorkspaceWindowProtocol.NO_TASK) {
            for (int slot = 0; slot < embeddedHosts.length; slot++) {
                if (embeddedHosts[slot] instanceof WorkspaceTaskHost host && host.taskId() == launch.taskId()
                        && !embeddedSlotClosing[slot] && windowApps[slot] != null) {
                    if (slot != activeMainSlot) switchMainSlot(slot, true);
                    return;
                }
            }
        }
        if (launch.component() != null) {
            addOrFocusApp(describeWorkspaceTask(launch.component(), launch.user(), false));
        }
    }

    private void onWorkspaceTaskEnded(WorkspaceTaskHost host) {
        int slot = host.layoutSlot();
        if (activityDestroyed || exitOneStepPending || workspaceBackgroundReturnPending
                || slot < 0 || slot >= windowCapacity || embeddedHosts[slot] != host || embeddedSlotClosing[slot]) {
            return;
        }
        LauncherApp ended = windowApps[slot];
        if (ended == null) return;
        if (isPendingMainAppStartSlot(slot)) {
            clearPendingMainAppStart(slot);
            scheduleDeferredWindowSwitchWorkFlush();
        }
        clearExitedHostedAppSlot(slot, ended);
        if (!multiWindowMode) return;
        if (host.hasError()) {
            showEmbeddingHintIfNeeded(host.getUnavailableReason());
            if (ended.isHomeEntry()) return;
        }
        int desktop = ensureWorkspaceDesktop();
        if (desktop >= 0 && slot == activeMainSlot && desktop != slot) {
            switchMainSlot(desktop, false);
        }
    }

    private void onHostedAppExitedAfterBack(
            int slot, LauncherApp exitedApp) {
        if (activityDestroyed || exitedApp == null || exitedApp.isHomeEntry()
                || slot < 0 || slot >= windowCapacity || slot != activeMainSlot
                || embeddedSlotClosing[slot]) {
            return;
        }
        LauncherApp currentApp = windowApps[slot];
        if (currentApp == null || !exitedApp.isSameInstance(currentApp)) {
            return;
        }
        suppressEmbeddedStarts = false;
        clearExitedHostedAppSlot(slot, exitedApp);
    }

    private void clearExitedHostedAppSlot(int slot, LauncherApp exitedApp) {
        if (slot < 0 || slot >= windowCapacity || exitedApp == null) {
            return;
        }
        LauncherApp currentApp = windowApps[slot];
        if (currentApp == null || !exitedApp.isSameInstance(currentApp)) {
            return;
        }
        embeddedSyncGenerations[slot]++;
        EmbeddedAppHost host = embeddedHosts[slot];
        if (host instanceof RootVirtualDisplayHost) {
            ((RootVirtualDisplayHost) host).concealHostedSurfaceForDesktopTakeover(exitedApp);
        }
        windowApps[slot] = null;
        clearHostedAppRevealState(slot);
        windowViews[slot].setLiveAppVisible(false);
        renderWindows();
        if (slot == pinnedWindowSlot) {
            closeWindowMoveMode();
            clearPinnedWindow();
            if (multiWindowMode) applyWindowLayout(false);
        }
    }

    private void cancelPendingEmbeddedStarts() {
        suspendEmbeddedStartsForFullscreen();
        mainSlotSwitchGeneration++;
        clearPendingMainSlotSwitch();
        for (int slot = 0; slot < windowCapacity; slot++) {
            if (windowApps[slot] == null || embeddedHosts[slot] == null) {
                continue;
            }
            embeddedSyncGenerations[slot]++;
            embeddedHosts[slot].invalidateTaskResolution();
        }
    }

    private void suspendEmbeddedStartsForFullscreen() {
        if (suppressEmbeddedStarts) {
            return;
        }
        suppressEmbeddedStarts = true;
        embeddedStartEpoch++;
        embeddedStartEpochStore.persist(embeddedStartEpoch);
    }

    private boolean shouldRunEmbeddedStart(int startEpoch) {
        return !suppressEmbeddedStarts && startEpoch == embeddedStartEpoch;
    }

    private boolean handleOverlayBack() {
        if (closeWindowMoveMode()) return true;
        if (legacyPanelShown) {
            hideLegacyPanel();
            return true;
        }
        if (isInternalSettingsSlot(activeMainSlot)) {
            if (settingsPanelController.dismissKeyboard()) return true;
            hideInternalSettingsPage();
            return true;
        }
        if (hidePlaylistPanel()) {
            return true;
        }
        return false;
    }

    private void openSettingsInMain() {
        LauncherApp settingsApp = createLauncherAppForPackage("com.android.settings");
        if (settingsApp == null) {
            Intent settingsIntent = new Intent(Settings.ACTION_SETTINGS);
            ComponentName componentName = settingsIntent.resolveActivity(getPackageManager());
            if (componentName != null) {
                settingsApp = createLauncherAppForPackage(componentName.getPackageName());
            }
        }
        if (settingsApp == null) {
            Toast.makeText(this, "找不到系统设置", Toast.LENGTH_SHORT).show();
            return;
        }
        hideInternalSettingsPage();
        addOrFocusApp(settingsApp);
    }

    private LauncherApp createLauncherAppForPackage(String packageName) {
        try {
            return launcherAppRepository == null
                    ? null : launcherAppRepository.loadLauncherApp(packageName);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void addOrFocusLatestApp(String packageName) {
        for (LauncherApp app : launcherApps) {
            if (TextUtils.equals(app.packageName, packageName)) {
                addOrFocusApp(app);
                return;
            }
        }
        LauncherApp app = createLauncherAppForPackage(packageName);
        if (app != null) {
            addOrFocusApp(app);
        }
    }

    private void swapWithMain(int slot) {
        if (!hasSwappableWindowContent(slot) || !hasSwappableWindowContent(getMiddleMainSlot())) {
            return;
        }
        promoteSlotToMain(slot);
    }

    private void promoteSlotToMain(int slot) {
        if (slot < 0 || slot >= windowCapacity || slot == activeMainSlot
                || embeddedSlotClosing[slot] || !hasWindowContent(slot)) {
            return;
        }
        if (!isMainPaneSlot(slot)) {
            if (!multiWindowMode || workspaceTaskHandoffPending || !isWindowSlotEnabled(slot)
                    || isCrossAppRouteUiBusy()) return;
            if (dualMainLayout && !activateMainPane(getMiddleMainSlot(), false)) return;
            switchMainSlot(slot, !isWorkspaceDockActive());
            return;
        }
        activateMainPane(slot, true);
    }

    private boolean canDismissSideWindow(int slot) {
        return slot >= 0 && slot < windowCapacity && !isMainPaneSlot(slot)
                && (isInternalSettingsSlot(slot)
                || (!experimental.allWindowsTouch() && windowApps[slot] != null && !windowApps[slot].isHomeEntry()));
    }

    private void dismissSideWindow(int slot) {
        if (canDismissSideWindow(slot)) dismissAppWindow(slot, false, null);
    }

    private void dismissAppWindow(int slot, boolean allowMainPane, Runnable completion) {
        StackTraceElement[] callerFrames = new Throwable().getStackTrace();
        StringBuilder caller = new StringBuilder();
        for (int i = 1; i < callerFrames.length && i <= 6; i++) {
            if (caller.length() > 0) {
                caller.append(" <- ");
            }
            caller.append(callerFrames[i].getClassName())
                    .append('.').append(callerFrames[i].getMethodName())
                    .append(':').append(callerFrames[i].getLineNumber());
        }
        Log.i(TAG, "dismissAppWindow: slot=" + slot + ", allowMainPane=" + allowMainPane
                + ", app=" + (slot >= 0 && slot < windowCapacity && windowApps[slot] != null
                ? windowApps[slot].packageName : "-")
                + ", callers=" + caller);
        if (slot < 0 || slot >= windowCapacity || (!allowMainPane && isMainPaneSlot(slot))
                || (windowApps[slot] == null && !isInternalSettingsSlot(slot))
                || embeddedSlotClosing[slot]) {
            if (completion != null) {
                mainHandler.post(completion);
            }
            return;
        }
        if (isInternalSettingsSlot(slot)) {
            dismissInternalSettingsSideWindow(slot);
            return;
        }
        embeddedSlotClosing[slot] = true;
        embeddedSyncGenerations[slot]++;
        LauncherApp dismissedApp = windowApps[slot];
        settingsStore.removeShelvedTask(dismissedApp.instanceKey(),
                settingsStore.shelvedTaskId(dismissedApp.instanceKey()));
        pendingShelvedSlots.remove(slot);
        EmbeddedAppHost dismissedHost = embeddedHosts[slot];
        long dismissStartedUptime = SystemClock.uptimeMillis();
        OneStepWindowView windowView = windowViews[slot];
        int direction = getSideDismissDirection();
        windowView.animate().cancel();
        windowView.setElevation(0f);
        windowView.setTranslationZ(0f);
        windowView.setZ(0f);
        windowViews[activeMainSlot].bringToFront();
        ViewPropertyAnimator animator = windowView.animate()
                .alpha(0.18f)
                .setDuration(SIDE_DISMISS_SETTLE_MS)
                .setInterpolator(new AccelerateDecelerateInterpolator());
        if (isDismissSwipeVertical()) {
            animator.translationY(direction * (windowView.getHeight() + dp(24)));
        } else {
            animator.translationX(direction * (windowView.getWidth() + dp(24)));
        }
        animator.start();
        closeDismissedSlot(slot, dismissedApp, dismissedHost, windowView,
                dismissStartedUptime, allowMainPane, completion);
    }

    private void dismissInternalSettingsSideWindow(int slot) {
        OneStepWindowView windowView = windowViews[slot];
        int direction = getSideDismissDirection();
        windowView.animate().cancel();
        ViewPropertyAnimator animator = windowView.animate()
                .alpha(0.18f)
                .setDuration(SIDE_DISMISS_SETTLE_MS)
                .setInterpolator(new AccelerateDecelerateInterpolator());
        if (isDismissSwipeVertical()) {
            animator.translationY(direction * (windowView.getHeight() + dp(24)));
        } else {
            animator.translationX(direction * (windowView.getWidth() + dp(24)));
        }
        animator.withEndAction(() -> {
            if (activityDestroyed || isMainPaneSlot(slot) || !isInternalSettingsSlot(slot)) {
                return;
            }
            hideInternalSettingsPage();
            windowView.setTranslationX(0f);
            windowView.setTranslationY(0f);
            windowView.setScaleX(1f);
            windowView.setScaleY(1f);
            windowView.setAlpha(1f);
            renderWindows();
        }).start();
    }

    private void closeDismissedSlot(int slot, LauncherApp dismissedApp,
                                    EmbeddedAppHost dismissedHost, OneStepWindowView windowView,
                                    long dismissStartedUptime, boolean allowMainPane,
                                    Runnable completion) {
        Runnable onClosed = () -> finishDismissedSlotAfterAnimation(slot, dismissedApp,
                dismissedHost, windowView, dismissStartedUptime, allowMainPane, completion);
        if (dismissedHost == null) {
            onClosed.run();
            return;
        }
        try {
            if (dismissedHost instanceof WorkspaceTaskHost taskHost) {
                taskHost.moveAppToBackground(dismissedApp);
                onClosed.run();
            } else {
                dismissedHost.closeApp(dismissedApp, onClosed);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Close dismissed app failed for slot " + slot + ": "
                    + e.getClass().getSimpleName());
            onClosed.run();
        }
    }

    private void finishDismissedSlotAfterAnimation(int slot, LauncherApp dismissedApp,
                                                   EmbeddedAppHost dismissedHost,
                                                   OneStepWindowView windowView,
                                                   long dismissStartedUptime,
                                                   boolean allowMainPane, Runnable completion) {
        long animationEndUptime = dismissStartedUptime + SIDE_DISMISS_SETTLE_MS + 16L;
        long remainingMs = Math.max(0L, animationEndUptime - SystemClock.uptimeMillis());
        windowView.postDelayed(() -> {
            if (slot >= 0 && slot < windowCapacity && embeddedSlotClosing[slot]
                    && windowApps[slot] == dismissedApp
                    && embeddedHosts[slot] == dismissedHost) {
                windowView.setLiveAppVisible(false);
                finishDismissedSlot(slot, dismissedApp, dismissedHost, windowView,
                        allowMainPane, completion);
            } else if (completion != null) {
                completion.run();
            }
        }, remainingMs);
    }

    private void finishDismissedSlot(int slot, LauncherApp dismissedApp,
                                     EmbeddedAppHost dismissedHost, OneStepWindowView windowView,
                                     boolean allowMainPane, Runnable completion) {
        mainHandler.post(() -> {
            if (activityDestroyed || slot < 0 || slot >= windowCapacity
                    || !embeddedSlotClosing[slot]
                    || (!allowMainPane && isMainPaneSlot(slot))
                    || embeddedHosts[slot] != dismissedHost
                    || windowApps[slot] != dismissedApp) {
                if (completion != null && !activityDestroyed) {
                    completion.run();
                }
                return;
            }
            windowApps[slot] = null;
            settingsStore.removeShelvedTask(dismissedApp.instanceKey(),
                    settingsStore.shelvedTaskId(dismissedApp.instanceKey()));
            pendingShelvedSlots.remove(slot);
            clearHostedAppRevealState(slot);
            
            clearPendingMainPromotionContent(slot);
            embeddedSlotClosing[slot] = false;
            if (slot == pinnedWindowSlot) clearPinnedWindow();
            windowView.setTranslationX(0f);
            windowView.setTranslationY(0f);
            windowView.setScaleX(1f);
            windowView.setScaleY(1f);
            windowView.setAlpha(1f);
            renderWindows();
            if (multiWindowMode) ensureWorkspaceDesktop();
            applyWindowLayout(false);
            if (completion != null) {
                completion.run();
            }
        });
    }

    private void settleSideWindowBack(OneStepWindowView windowView) {
        windowView.animate().cancel();
        windowView.animate()
                .translationX(0f)
                .translationY(0f)
                .alpha(1f)
                .setDuration(160)
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .start();
    }

    private boolean isSideRailOnLeft() {
        return !mainOnLeft;
    }

    private int getSideDismissDirection() {
        WorkspaceExperimentalSettings.Swipe swipe = experimental.enabled() ? experimental.swipe()
                : WorkspaceExperimentalSettings.Swipe.AUTO;
        if (scrollsSideWindows()) {
            boolean configuredVertical = swipe == WorkspaceExperimentalSettings.Swipe.UP
                    || swipe == WorkspaceExperimentalSettings.Swipe.DOWN;
            if (swipe == WorkspaceExperimentalSettings.Swipe.AUTO || configuredVertical != isSideRailHorizontal()) {
                return isSideRailHorizontal() || !isSideRailOnLeft() ? 1 : -1;
            }
        }
        return switch (swipe) {
            case LEFT, UP -> -1;
            case RIGHT, DOWN -> 1;
            case AUTO -> verticalWindowLayout || !isSideRailOnLeft() ? 1 : -1;
        };
    }

    private boolean isDismissSwipeVertical() {
        if (scrollsSideWindows()) return isSideRailHorizontal();
        WorkspaceExperimentalSettings.Swipe swipe = experimental.enabled() ? experimental.swipe()
                : WorkspaceExperimentalSettings.Swipe.AUTO;
        return switch (swipe) {
            case UP, DOWN -> true;
            case LEFT, RIGHT -> false;
            case AUTO -> verticalWindowLayout;
        };
    }

    private boolean movedPastSideDismissThreshold(float dx, float dy) {
        if (isDismissSwipeVertical()) {
            return dy * getSideDismissDirection() > 0
                    && Math.abs(dy) >= dp(SIDE_DISMISS_DISTANCE_DP)
                    && Math.abs(dy) > Math.abs(dx) * 0.85f;
        }
        int direction = getSideDismissDirection();
        return dx * direction > 0
                && Math.abs(dx) >= dp(SIDE_DISMISS_DISTANCE_DP)
                && Math.abs(dx) > Math.abs(dy) * 0.85f;
    }

    private String dumpSlotState(String where) {
        StringBuilder sb = new StringBuilder("SLOTDUMP ").append(where)
                .append(" active=").append(activeMainSlot)
                .append(" first=").append(firstMainSlot)
                .append(" second=").append(secondMainSlot)
                .append(" sideOrder=").append(sideSlotOrder);
        for (int slot = 0; slot < windowCapacity; slot++) {
            sb.append(" | s").append(slot).append('=');
            if (isInternalSettingsSlot(slot)) {
                sb.append("SET");
            } else if (windowApps[slot] != null) {
                sb.append(windowApps[slot].packageName);
            } else {
                sb.append('-');
            }
        }
        Log.i(TAG, sb.toString());
        return sb.toString();
    }

    private void switchMainSlot(int newMainSlot, boolean animate) {
        if (newMainSlot >= 0 && newMainSlot == pinnedWindowSlot) {
            if (isInternalSettingsVisible()) hideInternalSettingsPage();
            returnPinnedWindowToMain(activeMainSlot, animate);
            return;
        }
        if (windowAnimationController != null) {
            windowAnimationController.finishNow();
        }
        dumpSlotState("switchMainSlot to=" + newMainSlot);
        if (directlyFocusedSlot >= 0 && newMainSlot >= 0 && newMainSlot < windowCapacity) {
            directlyFocusedSlot = -1;
            scheduleWorkspaceTaskPlacement();
        }
        if (newMainSlot >= 0 && newMainSlot < windowCapacity
                && newMainSlot != activeMainSlot && isMainPaneSlot(newMainSlot)) {
            activateMainPane(newMainSlot, true);
            return;
        }
        if (newMainSlot < 0 || newMainSlot >= windowCapacity
                || newMainSlot == activeMainSlot || embeddedSlotClosing[newMainSlot]
                || isWindowAnimationRunning() || mainSlotSwitchPendingSlot >= 0
                || mainContentReplacementPendingSlot >= 0) {
            return;
        }
        int oldMainSlot = activeMainSlot;
        int sideIndex = sideSlotOrder.indexOf(newMainSlot);
        if (sideIndex < 0) {
            return;
        }
        if (mainSlotSwitchPendingSlot == newMainSlot
                && mainSlotSwitchPendingOldSlot == oldMainSlot) {
            return;
        }
        beginWindowSwitchAnimationCriticalSection();
        final int switchGeneration = ++mainSlotSwitchGeneration;
        EmbeddedAppHost promotedHost = embeddedHosts[newMainSlot];
        if (windowApps[newMainSlot] != null
                && promotedHost instanceof RootVirtualDisplayHost) {
            if (mainSlotSwitchPendingSlot >= 0) {
                if (mainSlotSwitchPendingSlot == newMainSlot) {
                    return;
                }
                mainSlotSwitchPendingSlot = newMainSlot;
                return;
            }
            mainSlotSwitchPendingSlot = newMainSlot;
            mainSlotSwitchPendingOldSlot = oldMainSlot;
            scheduleMainSlotSwitchPendingWatchdog(switchGeneration);
            ((RootVirtualDisplayHost) promotedHost).checkDisplayImeLocalPolicy(
                    "slot promoted to main",
                    () -> {
                        if (switchGeneration != mainSlotSwitchGeneration) {
                            clearPendingMainPromotionContent(
                                    mainSlotSwitchPendingSlot);
                            clearPendingMainSlotSwitch();
                            scheduleDeferredWindowSwitchWorkFlush();
                            return;
                        }
                        int targetSlot = mainSlotSwitchPendingSlot;
                        int sourceSlot = mainSlotSwitchPendingOldSlot;
                        clearPendingMainSlotSwitch();
                        finishMainSlotSwitchAfterPolicy(switchGeneration, sourceSlot,
                                targetSlot, animate);
                    },
                    () -> rejectMainSlotSwitch(switchGeneration, oldMainSlot, newMainSlot,
                            "IME policy was not confirmed", "输入法显示策略设置失败，请重试"));
            return;
        }
        finishMainSlotSwitchAfterPolicy(switchGeneration, oldMainSlot,
                newMainSlot, animate);
    }

    private void clearPendingMainSlotSwitch() {
        mainSlotSwitchPendingSlot = -1;
        mainSlotSwitchPendingOldSlot = -1;
    }

    private static final long MAIN_SLOT_SWITCH_PENDING_WATCHDOG_MS = 1500L;

    private void scheduleMainSlotSwitchPendingWatchdog(final int generation) {
        mainHandler.postDelayed(() -> {
            int stuckSlot = mainSlotSwitchPendingSlot;
            if (stuckSlot < 0 || generation != mainSlotSwitchGeneration) {
                return;
            }
            Log.w(TAG, "Main slot switch pending watchdog fired: slot=" + stuckSlot);
            clearPendingMainSlotSwitch();
            if (stuckSlot >= 0 && stuckSlot < windowCapacity) {
                clearPendingMainPromotionContent(stuckSlot);
            }
            scheduleDeferredWindowSwitchWorkFlush();
        }, MAIN_SLOT_SWITCH_PENDING_WATCHDOG_MS);
    }

    private static final long CONTENT_REPLACEMENT_WATCHDOG_MS = 1200L;

    private void scheduleContentReplacementWatchdog(final int slot, final int generation) {
        mainHandler.postDelayed(() -> {
            if (slot < 0 || slot >= windowCapacity
                    || generation != mainContentReplacementGeneration
                    || mainContentReplacementPendingSlot != slot) {
                return;
            }
            Log.w(TAG, "Content replacement watchdog fired: slot=" + slot);
            mainContentReplacementPendingSlot = -1;
            OneStepWindowView view = windowViews[slot];
            if (view != null) {
                view.animate().cancel();
                view.setAlpha(1f);
                view.setScaleX(1f);
                view.setScaleY(1f);
                view.setTranslationX(0f);
                view.setTranslationY(0f);
            }
            renderWindows();
            scheduleDeferredWindowSwitchWorkFlush();
        }, CONTENT_REPLACEMENT_WATCHDOG_MS);
    }

    private static final long STAGED_PROMOTION_WATCHDOG_MS = 3000L;

    private void scheduleStagedPromotionWatchdog(final int slot) {
        if (slot < 0 || slot >= windowCapacity) {
            return;
        }
        mainHandler.postDelayed(() -> {
            if (slot == pendingInternalSettingsSlot
                    || slot == pendingMainAppStartSlot) {
                Log.w(TAG, "Staged promotion watchdog fired: slot=" + slot);
                clearPendingMainPromotionContent(slot);
            }
        }, STAGED_PROMOTION_WATCHDOG_MS);
    }

    private void finishMainSlotSwitchAfterPolicy(int switchGeneration, int oldMainSlot,
                                                 int newMainSlot, boolean animate) {
        if (switchGeneration != mainSlotSwitchGeneration
                || activeMainSlot != oldMainSlot) {
            clearPendingMainPromotionContent(newMainSlot);
            clearPendingMainSlotSwitch();
            scheduleDeferredWindowSwitchWorkFlush();
            return;
        }
        Runnable transferFocus = () -> {
            if (switchGeneration == mainSlotSwitchGeneration
                    && activeMainSlot == newMainSlot) {
                transferMainSlotFocus(switchGeneration, oldMainSlot, newMainSlot);
            }
        };
        Runnable performSwitch = () -> {
            if (switchGeneration != mainSlotSwitchGeneration
                    || activeMainSlot != oldMainSlot) {
                clearPendingMainPromotionContent(newMainSlot);
                clearPendingMainSlotSwitch();
                scheduleDeferredWindowSwitchWorkFlush();
                return;
            }
            if (!completeMainSlotSwitch(oldMainSlot, newMainSlot, animate, transferFocus)) {
                clearPendingMainPromotionContent(newMainSlot);
                clearPendingMainSlotSwitch();
                scheduleDeferredWindowSwitchWorkFlush();
            }
        };
        if (animate && shouldWarmUpIdleWindowSwitch()
                && !canUseSurfaceWindowAnimationForCurrentLayout()) {
            warmUpIdleWindowSwitch(switchGeneration, oldMainSlot, newMainSlot, performSwitch);
        } else {
            performSwitch.run();
        }
    }

    private boolean canUseSurfaceWindowAnimationForCurrentLayout() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return false;
        }
        int liveSurfaceCount = 0;
        for (int slot = 0; slot < windowCapacity; slot++) {
            if (!isWindowSlotEnabled(slot)) {
                continue;
            }
            if (windowApps[slot] != null
                    && embeddedHosts[slot] instanceof WindowAnimationSurface) {
                liveSurfaceCount++;
            }
        }
        return liveSurfaceCount >= 2;
    }

    private boolean shouldWarmUpIdleWindowSwitch() {
        return workspace != null && workspace.isAttachedToWindow()
                && SystemClock.uptimeMillis() - windowAnimationController.getLastAnimationEndUptime()
                >= WINDOW_SWITCH_IDLE_WARMUP_THRESHOLD_MS;
    }

    private void warmUpIdleWindowSwitch(int switchGeneration, int oldMainSlot,
                                        int newMainSlot, Runnable performSwitch) {
        OneStepWindowView oldMainView = windowViews[oldMainSlot];
        OneStepWindowView newMainView = windowViews[newMainSlot];
        if (oldMainView != null) {
            oldMainView.invalidate();
        }
        if (newMainView != null) {
            newMainView.invalidate();
        }
        workspace.invalidate();
        workspace.postOnAnimation(() -> {
            if (switchGeneration != mainSlotSwitchGeneration
                    || activeMainSlot != oldMainSlot
                    || newMainSlot < 0 || newMainSlot >= windowCapacity
                    || embeddedSlotClosing[newMainSlot]) {
                clearPendingMainPromotionContent(newMainSlot);
                clearPendingMainSlotSwitch();
                scheduleDeferredWindowSwitchWorkFlush();
                return;
            }
            workspace.postOnAnimation(performSwitch);
        });
    }

    private void transferMainSlotFocus(int switchGeneration, int oldMainSlot, int newMainSlot) {
        if (workspaceTaskClient != null) {
            scheduleWorkspaceTaskPlacement();
            clearPendingMainSlotSwitch();
            return;
        }
        EmbeddedAppHost oldHost = embeddedHosts[oldMainSlot];
        if (oldHost instanceof RootVirtualDisplayHost) {
            RootVirtualDisplayHost oldRootHost = (RootVirtualDisplayHost) oldHost;
            oldRootHost.depriveHostedInputFocus();
        }
        if (windowApps[newMainSlot] == null) {
            clearPendingMainSlotSwitch();
            return;
        }
        EmbeddedAppHost newHost = embeddedHosts[newMainSlot];
        if (newHost instanceof RootVirtualDisplayHost) {
            RootVirtualDisplayHost newRootHost = (RootVirtualDisplayHost) newHost;
            cancelScheduledHostedDisplayFocus();
            newRootHost.focusHostedDisplayAsync("main slot switched", () -> {
                if (switchGeneration == mainSlotSwitchGeneration
                        && activeMainSlot == newMainSlot) {
                    newRootHost.restoreHostedInputFocus();
                    refreshAllHostedSensorLandscapeRotations();
                }
                if (mainSlotSwitchPendingSlot == newMainSlot
                        && mainSlotSwitchPendingOldSlot == oldMainSlot) {
                    clearPendingMainSlotSwitch();
                }
            });
            return;
        }
        clearPendingMainSlotSwitch();
    }

    private void rejectMainSlotSwitch(int switchGeneration, int oldMainSlot, int newMainSlot,
                                      String logReason, String userMessage) {
        if (switchGeneration != mainSlotSwitchGeneration) {
            clearPendingMainPromotionContent(newMainSlot);
            clearPendingMainSlotSwitch();
            scheduleDeferredWindowSwitchWorkFlush();
            return;
        }
        clearPendingMainPromotionContent(newMainSlot);
        clearPendingMainSlotSwitch();
        scheduleDeferredWindowSwitchWorkFlush();
        if (activityDestroyed || suppressEmbeddedStarts || exitOneStepPending
                || activeMainSlot != oldMainSlot) {
            return;
        }
        if (embeddedSlotClosing[newMainSlot]) {
            return;
        }
        Log.w(TAG, "Keep current main slot because " + logReason + ": slot=" + newMainSlot);
        Toast.makeText(this, userMessage, Toast.LENGTH_SHORT).show();
    }

    private boolean completeMainSlotSwitch(int oldMainSlot, int newMainSlot, boolean animate,
                                            Runnable onLayoutSettled) {
        if (activityDestroyed || suppressEmbeddedStarts || exitOneStepPending
                || !isMainPaneSlot(oldMainSlot) || activeMainSlot != oldMainSlot
                || newMainSlot < 0 || newMainSlot >= windowCapacity
                || newMainSlot == oldMainSlot || embeddedSlotClosing[newMainSlot]
                || !hasWindowContent(newMainSlot)) {
            return false;
        }
        int sideIndex = sideSlotOrder.indexOf(newMainSlot);
        if (sideIndex < 0) {
            return false;
        }
        WorkspaceDiagnostics.info("workspace_exchange", "stage=begin oldSlot=" + oldMainSlot
                + " newSlot=" + newMainSlot + " animated=" + animate);
        if (workspaceTaskClient != null) {
            workspaceTaskClient.beginExistingTaskExchange(embeddedHosts[oldMainSlot], embeddedHosts[newMainSlot]);
        }
        revealSideSlot(sideIndex);
        sideSlotOrder.set(sideIndex, oldMainSlot);
        if (oldMainSlot == firstMainSlot) {
            firstMainSlot = newMainSlot;
        } else {
            secondMainSlot = newMainSlot;
        }
        activeMainSlot = newMainSlot;
        if (isWorkspaceDockActive()) directlyFocusedSlot = -1;
        EmbeddedAppHost oldHost = embeddedHosts[oldMainSlot];
        if (oldHost instanceof RootVirtualDisplayHost) {
            ((RootVirtualDisplayHost) oldHost).syncLaunchRoutingSource();
        }
        EmbeddedAppHost newHost = embeddedHosts[newMainSlot];
        if (newHost instanceof RootVirtualDisplayHost) {
            ((RootVirtualDisplayHost) newHost).syncLaunchRoutingSource();
        }
        if (!isWorkspaceDockActive() && !dualMainLayout && !experimental.tiled() && !experimental.custom()
                && (!experimental.enabled() || experimental.bounds().isEmpty())) {
            mainOnLeft = !mainOnLeft;
        }
        updateTopNavigationControls();
        applyWindowLayout(animate && !isWorkspaceDockActive(), () -> {
            dumpSlotState("switchSettled old=" + oldMainSlot + " new=" + newMainSlot);
            startPendingMainAppAfterPromotion(newMainSlot);
            showPendingInternalSettingsAfterPromotion(newMainSlot);
            refreshEmbeddedSlotsAfterRoleChange(oldMainSlot, newMainSlot);
            LauncherApp newMainApp = windowApps[newMainSlot];
            if (hasRoutedLaunchIntent(newMainApp)) {
                syncEmbeddedSlot(newMainSlot);
            }
            if (onLayoutSettled != null) {
                onLayoutSettled.run();
            }
        });
        if (!isWindowAnimationRunning() && windowSwitchAnimationCritical) {
            scheduleDeferredWindowSwitchWorkFlush();
        }
        return true;
    }

    private void refreshEmbeddedSlotsAfterRoleChange(int oldMainSlot, int newMainSlot) {
        refreshEmbeddedSlotAfterRoleChange(oldMainSlot);
        if (newMainSlot != oldMainSlot) {
            refreshEmbeddedSlotAfterRoleChange(newMainSlot);
        }
    }

    private void refreshEmbeddedSlotAfterRoleChange(int slot) {
        if (slot < 0 || slot >= windowCapacity || embeddedSlotClosing[slot]
                || windowApps[slot] == null) {
            return;
        }
        EmbeddedAppHost host = embeddedHosts[slot];
        if (host != null) {
            host.refreshContainerSize();
        }
    }

    private boolean shouldUseDualMainLayout(Configuration configuration) {
        return configuration != null
                && WindowLayoutModePolicy.shouldUseDualMain(
                        configuration.smallestScreenWidthDp,
                        configuration.screenWidthDp,
                        configuration.screenHeightDp);
    }

    private void applyOneStepRotationPolicy(Configuration configuration) {
        boolean largeScreen = configuration != null
                && WindowLayoutModePolicy.isLargeScreen(
                        configuration.smallestScreenWidthDp);
        int requestedOrientation = largeScreen
                ? ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                : ActivityInfo.SCREEN_ORIENTATION_NOSENSOR;
        if (getRequestedOrientation() != requestedOrientation) {
            setRequestedOrientation(requestedOrientation);
        }
    }

    private boolean reconcileMainPaneCount(Configuration configuration) {
        boolean shouldUseDualMain = shouldUseDualMainLayout(configuration);
        if (shouldUseDualMain == dualMainLayout) {
            return false;
        }
        int firstSide = scrollsSideWindows() ? visibleSideSlots().get(0) : -1;
        dualMainLayout = shouldUseDualMain;
        mainPanesSwapped = false;
        if (shouldUseDualMain) {
            firstMainSlot = activeMainSlot;
            secondMainSlot = chooseSecondMainSlot();
            sideSlotOrder.remove(Integer.valueOf(secondMainSlot));
        } else {
            int demotedMainSlot = activeMainSlot == firstMainSlot
                    ? secondMainSlot : firstMainSlot;
            firstMainSlot = activeMainSlot;
            secondMainSlot = -1;
            if (demotedMainSlot >= 0) {
                sideSlotOrder.remove(Integer.valueOf(demotedMainSlot));
                sideSlotOrder.add(0, demotedMainSlot);
            }
        }
        normalizeSideSlotOrder();
        if (firstSide >= 0) {
            int position = sideSlotOrder.indexOf(firstSide);
            if (position >= 0) setFirstVisibleSideSlot(position);
        }
        for (int slot = 0; slot < windowViews.length; slot++) {
            if (windowViews[slot] != null) {
                windowViews[slot].setMainWindowMode(isMainPaneSlot(slot) || slot == pinnedWindowSlot);
            }
        }
        return true;
    }

    private int chooseSecondMainSlot() {
        int desktop = workspaceTaskClient == null ? -1 : workspaceDesktopSlot();
        int available = -1;
        for (int slot : sideSlotOrder) {
            if (slot == desktop) continue;
            if (hasWindowContent(slot)) return slot;
            if (available < 0) available = slot;
        }
        return available;
    }

    private boolean hasWindowContent(int slot) {
        return slot >= 0 && slot < windowCapacity
                && (windowApps[slot] != null || isInternalSettingsSlot(slot)
                || isPendingMainAppStartSlot(slot)
                || isPendingInternalSettingsSlot(slot));
    }

    private boolean hasSwappableWindowContent(int slot) {
        return slot >= 0 && slot < windowCapacity && !embeddedSlotClosing[slot]
                && (isInternalSettingsSlot(slot)
                || (embeddedHosts[slot] instanceof WorkspaceTaskHost host && host.hasTask()));
    }

    private void normalizeSideSlotOrder() {
        LinkedHashSet<Integer> normalized = new LinkedHashSet<>();
        for (int slot : sideSlotOrder) {
            if (slot >= 0 && slot < windowCapacity && !isMainPaneSlot(slot) && slot != pinnedWindowSlot) {
                normalized.add(slot);
            }
        }
        for (int slot = 0; slot < windowCapacity; slot++) {
            if (!isMainPaneSlot(slot) && slot != pinnedWindowSlot) {
                normalized.add(slot);
            }
        }
        sideSlotOrder.clear();
        sideSlotOrder.addAll(normalized);
    }

    private void configureMainPaneImePolicies() {
        for (int slot = 0; slot < windowCapacity; slot++) {
            if (!isMainPaneSlot(slot) || windowApps[slot] == null
                    || !(embeddedHosts[slot] instanceof RootVirtualDisplayHost)) {
                continue;
            }
            ((RootVirtualDisplayHost) embeddedHosts[slot]).checkDisplayImeLocalPolicy(
                    "slot assigned to large-screen main pane", () -> { }, () -> { });
        }
    }

    private boolean activateMainPane(int slot, boolean requestHostedFocus) {
        if (activityDestroyed || !isMainPaneSlot(slot)) {
            return false;
        }
        if (slot == activeMainSlot) {
            if (directlyFocusedSlot >= 0) {
                directlyFocusedSlot = -1;
                scheduleWorkspaceTaskPlacement();
            }
            if (requestHostedFocus) {
                scheduleHostedDisplayFocus("active main pane selected");
            }
            return true;
        }
        if (isWindowAnimationRunning() || mainSlotSwitchPendingSlot >= 0
                || mainContentReplacementPendingSlot >= 0) {
            return false;
        }
        setActiveMainPane(slot, requestHostedFocus);
        return true;
    }

    private void setActiveMainPane(int slot, boolean requestHostedFocus) {
        int oldMainSlot = activeMainSlot;
        EmbeddedAppHost oldHost = embeddedHosts[oldMainSlot];
        if (oldHost instanceof RootVirtualDisplayHost) {
            ((RootVirtualDisplayHost) oldHost).depriveHostedInputFocus();
        }
        activeMainSlot = slot;
        directlyFocusedSlot = -1;
        updateSettingsInputWindow();
        EmbeddedAppHost newHost = embeddedHosts[slot];
        if (newHost instanceof RootVirtualDisplayHost) {
            ((RootVirtualDisplayHost) newHost).restoreHostedInputFocus();
        }
        syncLaunchRoutingSource(oldMainSlot);
        syncLaunchRoutingSource(slot);
        if (workspace != null) {
            applyWindowZOrder();
        }
        updateTopNavigationControls();
        LauncherApp activeApp = windowApps[slot];
        if (hasRoutedLaunchIntent(activeApp)) {
            syncEmbeddedSlot(slot);
        }
        if (requestHostedFocus) {
            scheduleHostedDisplayFocus("main pane selected");
        }
        refreshAllHostedSensorLandscapeRotations();
    }

    private void syncLaunchRoutingSource(int slot) {
        if (slot >= 0 && slot < embeddedHosts.length
                && embeddedHosts[slot] instanceof RootVirtualDisplayHost) {
            ((RootVirtualDisplayHost) embeddedHosts[slot]).syncLaunchRoutingSource();
        }
    }

    private int getOtherMainSlot(int slot) {
        if (secondMainSlot < 0) {
            return -1;
        }
        if (slot == firstMainSlot) {
            return secondMainSlot;
        }
        if (slot == secondMainSlot) {
            return firstMainSlot;
        }
        return -1;
    }

    private int getMiddleMainSlot() {
        if (!dualMainLayout || secondMainSlot < 0) {
            return activeMainSlot;
        }
        return mainPanesSwapped ? firstMainSlot : secondMainSlot;
    }

    private int getEdgeMainSlot() {
        if (!dualMainLayout || secondMainSlot < 0 || workspace == null
                || workspace.getWidth() <= 0) {
            return activeMainSlot;
        }
        Rect[] rects = calculateWindowRects();
        Rect firstRect = rects[firstMainSlot];
        Rect secondRect = rects[secondMainSlot];
        return MainPaneFullscreenPolicy.selectEdgeMainSlot(
                workspace.getWidth(),
                firstMainSlot, firstRect.left, firstRect.right,
                secondMainSlot, secondRect.left, secondRect.right,
                activeMainSlot);
    }

    private boolean isMainPaneSlot(int slot) {
        return slot >= 0 && (slot == firstMainSlot || slot == secondMainSlot);
    }

    private boolean isMainDisplaySlot(int slot) {
        return slot == activeMainSlot;
    }

    private void syncEmbeddedSlot(int slot) {
        if (slot < 0 || slot >= windowCapacity || windowViews[slot] == null) {
            return;
        }
        LauncherApp app = windowApps[slot];
        int generation = ++embeddedSyncGenerations[slot];
        if (app == null || embeddedSlotClosing[slot]) {
            clearHostedAppRevealState(slot);
            windowViews[slot].setLiveAppVisible(false);
            return;
        }
        EmbeddedAppHost host = embeddedHosts[slot];
        RootVirtualDisplayHost rootHost = host instanceof RootVirtualDisplayHost
                ? (RootVirtualDisplayHost) host : null;
        boolean resolvedRootTask = rootHost != null && rootHost.hasResolvedHostedTask(app);
        boolean keepHostedSurfaceVisible = rootHost != null
                && rootHost.shouldKeepHostedSurfaceVisibleDuringValidation(app);
        if (rootHost != null && !resolvedRootTask && !keepHostedSurfaceVisible) {
            clearHostedAppRevealState(slot);
            windowViews[slot].setLiveAppVisible(false);
        } else {
            setHostedSurfaceAlpha(slot, 1f);
            windowViews[slot].setLiveAppVisible(true);
        }
        windowViews[slot].requestLayout();
        int startEpoch = embeddedStartEpoch;
        windowViews[slot].post(() -> startEmbeddedSlotWhenReady(slot, generation, startEpoch, app,
                EMBEDDED_START_MAX_RETRIES));
    }

    private void startEmbeddedSlotWhenReady(int slot, int generation, int startEpoch,
                                            LauncherApp expectedApp, int retriesLeft) {
        if (slot < 0 || slot >= windowCapacity || generation != embeddedSyncGenerations[slot]
                || embeddedSlotClosing[slot]) {
            return;
        }
        if (!shouldRunEmbeddedStart(startEpoch)) {
            return;
        }
        LauncherApp currentApp = windowApps[slot];
        if (currentApp == null || !currentApp.isSameInstance(expectedApp)) {
            return;
        }

        OneStepWindowView windowView = windowViews[slot];
        EmbeddedAppHost host = embeddedHosts[slot];
        if (windowView == null || host == null) {
            String reason = host == null ? "未创建嵌入宿主" : host.getUnavailableReason();
            Log.w(TAG, "Cannot embed " + currentApp.packageName + " in slot " + slot
                    + ": " + reason);
            showEmbeddingHintIfNeeded(reason);
            if (windowView != null) {
                windowView.setLiveAppVisible(false);
            }
            return;
        }

        View hostView = host.getView();
        boolean ready = windowView.getEmbeddedContentWidth() > 0
                && windowView.getEmbeddedContentHeight() > 0
                && hostView != null
                && hostView.getWidth() > 0
                && hostView.getHeight() > 0;
        boolean canStartBeforeLayout = host.canStartBeforeLayout();
        if (!ready && !canStartBeforeLayout && retriesLeft > 0) {
            windowView.postDelayed(() -> startEmbeddedSlotWhenReady(slot, generation,
                    startEpoch, expectedApp, retriesLeft - 1), EMBEDDED_START_RETRY_MS);
            return;
        }

        Rect frame = getWindowFrame(windowView);
        String hostSize = hostView == null ? "0x0"
                : hostView.getWidth() + "x" + hostView.getHeight();
        Log.i(TAG, "Start embedded slot " + slot
                + " main=" + isMainDisplaySlot(slot)
                + " app=" + currentApp.packageName
                + " frame=" + frame.width() + "x" + frame.height()
                + "@" + frame.left + "," + frame.top
                + " content=" + windowView.getEmbeddedContentWidth()
                + "x" + windowView.getEmbeddedContentHeight()
                + " host=" + hostSize
                + " type=" + host.getClass().getSimpleName());

        boolean live = false;
        if (ready || canStartBeforeLayout) {
            live = host instanceof WorkspaceTaskHost nativeHost
                    ? nativeHost.start(currentApp, consumeRoutedLaunchIntent(slot, currentApp.packageName))
                    : host.start(currentApp);
        }
        boolean revealPending = host instanceof RootVirtualDisplayHost
                && ((RootVirtualDisplayHost) host).isHostedSurfaceRevealPending(currentApp);
        windowView.setLiveAppVisible(live && !revealPending);
        if (!live) {
            String reason = ready ? host.getUnavailableReason() : "嵌入容器未完成布局";
            Log.w(TAG, "Cannot embed " + currentApp.packageName + " in slot " + slot
                    + ": " + reason);
            showEmbeddingHintIfNeeded(reason);
        }
    }

    private void clearHostedAppRevealState(int slot) {
        if (slot < 0 || slot >= windowCapacity) {
            return;
        }
        setHostedSurfaceAlpha(slot, 0f);
    }

    private void setHostedSurfaceAlpha(int slot, float alpha) {
        if (slot < 0 || slot >= windowCapacity) {
            return;
        }
        EmbeddedAppHost host = embeddedHosts[slot];
        if (host instanceof RootVirtualDisplayHost) {
            ((RootVirtualDisplayHost) host).setHostedSurfaceAlpha(alpha);
        }
    }

    private void logSystemPermissionState() {
        for (String permission : REQUIRED_EMBEDDING_PERMISSIONS) {
            int state = checkSelfPermission(permission);
            Log.i(TAG, permission + "="
                    + (state == PackageManager.PERMISSION_GRANTED ? "granted" : "denied"));
        }
        Log.i(TAG, "installMode=" + (isSystemAppInstall() ? "system" : "data"));
    }

    private boolean isSystemAppInstall() {
        int flags = getApplicationInfo().flags;
        return (flags & ApplicationInfo.FLAG_SYSTEM) != 0
                || (flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0;
    }

    private void showEmbeddingHintIfNeeded(String reason) {
        if (embeddingHintShown) {
            return;
        }
        embeddingHintShown = true;
        String detail = TextUtils.isEmpty(reason) ? "" : "：" + reason;
        Toast.makeText(this, "当前环境未开放固定容器内活 App 嵌入" + detail, Toast.LENGTH_LONG).show();
    }

    private void showRootAuthorizationHintIfNeeded() {
        if (rootAuthorizationHintShown || activityDestroyed) {
            return;
        }
        rootAuthorizationHintShown = true;
        Toast.makeText(this, "请授权root权限，如已授权请重启OneStep重试",
                Toast.LENGTH_LONG).show();
    }

    private void startRunningTaskMonitoring() {
        if (activityDestroyed || runningTaskMonitoringActive) {
            return;
        }
        try {
            workspaceTaskChanges.start(this);
        } catch (RuntimeException e) {
            Log.w(TAG, "Task change receiver unavailable", e);
        }
        runningTaskMonitoringActive = true;
        runningTaskRefreshPending = false;
        runningTaskMonitorGeneration++;
        mainHandler.removeCallbacks(runningTaskMonitorRunnable);
        mainHandler.post(runningTaskMonitorRunnable);
    }

    private void stopRunningTaskMonitoring() {
        runningTaskMonitoringActive = false;
        workspaceTaskChanges.stop(this);
        runningTaskQueryInFlight = false;
        runningTaskRefreshPending = false;
        runningTaskMonitorGeneration++;
        mainHandler.removeCallbacks(runningTaskMonitorRunnable);
    }

    private void requestRunningTaskStatusRefresh() {
        if (!runningTaskMonitoringActive || activityDestroyed) {
            return;
        }
        if (runningTaskQueryInFlight) {
            runningTaskRefreshPending = true;
            return;
        }
        mainHandler.removeCallbacks(runningTaskMonitorRunnable);
        mainHandler.postDelayed(
                runningTaskMonitorRunnable, RUNNING_TASK_EVENT_REFRESH_DELAY_MS);
    }

    private void queryRunningTaskStatusesAsync() {
        if (!runningTaskMonitoringActive || activityDestroyed || runningTaskQueryInFlight) {
            return;
        }
        if (workspaceTaskHandoffPending || exitOneStepPending || workspaceBackgroundReturnPending
                || isWindowAnimationRunning()) {
            scheduleNextRunningTaskStatusQuery(180L);
            return;
        }
        final int generation = runningTaskMonitorGeneration;
        final List<LauncherApp> apps = new ArrayList<>(launcherApps);
        final WorkspaceTaskClient client = workspaceTaskClient;
        final Set<Integer> excludedTaskIds = snapshotRemovedDockTasks();
        runningTaskQueryInFlight = true;
        try {
            runningTaskExecutor.execute(() -> {
                Set<String> snapshot = queryTaskBackedAppInstances(client, apps, excludedTaskIds);
                mainHandler.post(() -> finishRunningTaskStatusQuery(generation, snapshot));
            });
        } catch (RuntimeException e) {
            runningTaskQueryInFlight = false;
            scheduleNextRunningTaskStatusQuery(RUNNING_TASK_MONITOR_RETRY_INTERVAL_MS);
        }
    }

    private void finishRunningTaskStatusQuery(int generation, Set<String> snapshot) {
        if (!runningTaskMonitoringActive || activityDestroyed
                || generation != runningTaskMonitorGeneration) {
            return;
        }
        runningTaskQueryInFlight = false;
        applyRunningTaskSnapshot(snapshot);
        boolean refreshAgain = runningTaskRefreshPending;
        runningTaskRefreshPending = false;
        scheduleNextRunningTaskStatusQuery(refreshAgain
                ? RUNNING_TASK_EVENT_REFRESH_DELAY_MS
                : snapshot == null || workspaceTaskChanges.isReceiving()
                ? RUNNING_TASK_MONITOR_RETRY_INTERVAL_MS
                : RUNNING_TASK_MONITOR_INTERVAL_MS);
    }

    private void scheduleNextRunningTaskStatusQuery(long delayMs) {
        if (!runningTaskMonitoringActive || activityDestroyed) {
            return;
        }
        mainHandler.removeCallbacks(runningTaskMonitorRunnable);
        mainHandler.postDelayed(runningTaskMonitorRunnable, delayMs);
    }

    private boolean applyRunningTaskSnapshot(Set<String> snapshot) {
        if (snapshot == null || taskBackedAppInstances.equals(snapshot)) return false;
        taskBackedAppInstances.clear();
        taskBackedAppInstances.addAll(snapshot);
        Log.d(TAG, "Running app status updated, matched shortcuts=" + snapshot.size());
        updateShortcutAppStatuses();
        return true;
    }

    private Set<Integer> snapshotRemovedDockTasks() {
        long now = SystemClock.uptimeMillis();
        recentlyRemovedDockTasks.values().removeIf(expiresAt -> expiresAt <= now);
        return new HashSet<>(recentlyRemovedDockTasks.keySet());
    }

    @SuppressWarnings("deprecation")
    private Set<String> queryTaskBackedAppInstances(WorkspaceTaskClient client, List<LauncherApp> apps,
                                                     Set<Integer> excludedTaskIds) {
        List<RunningTaskAppResolver.TaskIdentity> tasks = new ArrayList<>();
        List<WorkspaceRunningTask> systemTasks = client == null ? null : client.runningTasks();
        if (systemTasks != null) {
            for (WorkspaceRunningTask task : systemTasks) {
                if (excludedTaskIds.contains(task.taskId)) continue;
                tasks.add(new RunningTaskAppResolver.TaskIdentity(task.userId,
                        componentKey(task.launchComponent), "", componentKey(task.baseComponent),
                        componentKey(task.topComponent)));
            }
        } else {
            ActivityManager manager = getSystemService(ActivityManager.class);
            if (manager == null) return null;
            try {
                List<ActivityManager.RunningTaskInfo> running = manager.getRunningTasks(
                        WorkspaceWindowProtocol.MAX_RUNNING_TASKS);
                if (running == null) return null;
                for (ActivityManager.RunningTaskInfo task : running) {
                    if (task == null || !task.isRunning || task.topActivity == null
                            || excludedTaskIds.contains(task.taskId)) continue;
                    ComponentName launch = task.baseIntent == null ? null : task.baseIntent.getComponent();
                    tasks.add(new RunningTaskAppResolver.TaskIdentity(readTaskUserId(task),
                            componentKey(launch), "", componentKey(task.baseActivity), componentKey(task.topActivity)));
                }
            } catch (RuntimeException failure) {
                if (!runningTaskQueryFailureLogged) {
                    runningTaskQueryFailureLogged = true;
                    Log.w(TAG, "Unable to query system tasks for app status", failure);
                }
                return null;
            }
        }
        runningTaskQueryFailureLogged = false;
        List<RunningTaskAppResolver.AppIdentity> appIdentities = new ArrayList<>(apps.size());
        for (LauncherApp app : apps) {
            appIdentities.add(new RunningTaskAppResolver.AppIdentity(
                    app.instanceKey(), app.componentKey(), app.packageName, app.userId()));
        }
        return RunningTaskAppResolver.resolve(appIdentities, tasks);
    }

    private int readTaskUserId(Object taskInfo) {
        // API 37 blocks this field in the app process. The workspace service supplies real task user IDs.
        if (Build.VERSION.SDK_INT < 37) {
            try {
                return taskInfo.getClass().getField("userId").getInt(taskInfo);
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Fall back to the app's user for the restricted ActivityManager task list.
            }
        }
        return android.os.Process.myUserHandle().hashCode();
    }

    private String componentKey(ComponentName componentName) {
        return componentName == null ? "" : componentName.flattenToString();
    }

    private void renderWindows() {
        for (int i = 0; i < windowCapacity; i++) {
            windowViews[i].bind(windowApps[i], i);
        }
        updateWorkspaceDockControl();
        updateShortcutAppStatuses();
        requestRunningTaskStatusRefresh();
    }

    private void updateShortcutAppStatuses() {
        boolean dockActive = isWorkspaceDockActive();
        TopAppOrder order = dockActive || topAppStripAdapter != null ? prioritizeTopAppStrip() : null;
        refreshWorkspaceDockApps(true, dockActive ? order : null);
        updateWorkspaceDock();
        if (topAppStripAdapter != null) topAppStripAdapter.submitApps(order.forTopStrip(dockActive));
        for (AppShortcutView shortcutView : shortcutViews) {
            updateShortcutAppStatus(shortcutView);
        }
    }

    private void updateShortcutAppStatus(AppShortcutView shortcutView) {
        String instanceKey = shortcutView.getInstanceKeyValue();
        boolean taskPresent = isShortcutRunning(shortcutView.getBoundApp());
        boolean foreground = findSlot(instanceKey) >= 0
                || settingsStore.shelvedTaskId(instanceKey) > 0;
        shortcutView.setActive(foreground);
        shortcutView.setPinned(topAppPinnedInstanceKeys.contains(instanceKey));
        shortcutView.setAppStatus(taskPresent ? AppShortcutView.AppStatus.RUNNING : AppShortcutView.AppStatus.NONE);
    }

    private boolean isShortcutRunning(LauncherApp shortcut) {
        if (shortcut == null) return false;
        if (taskBackedAppInstances.contains(shortcut.instanceKey())) return true;
        for (int slot = 0; slot < windowCapacity; slot++) {
            LauncherApp app = windowApps[slot];
            if (app != null && !embeddedSlotClosing[slot]
                    && shortcut.userId() == app.userId() && shortcut.packageName.equals(app.packageName)
                    && embeddedHosts[slot] instanceof WorkspaceTaskHost host && host.hasTask()
                    && !recentlyRemovedDockTasks.containsKey(host.taskId())) {
                return true;
            }
        }
        return false;
    }

    private int findSlot(LauncherApp target) {
        if (target == null) {
            return -1;
        }
        return findSlot(target.instanceKey());
    }

    private int findSlot(String instanceKey) {
        for (int i = 0; i < windowCapacity; i++) {
            LauncherApp app = windowApps[i];
            if (app != null && TextUtils.equals(app.instanceKey(), instanceKey)) {
                return i;
            }
        }
        return -1;
    }

    private int findEmptySideSlot() {
        int offscreen = -1;
        for (int slot : sideSlotOrder) {
            if (isWindowSlotEnabled(slot) && windowApps[slot] == null
                    && !isInternalSettingsSlot(slot)
                    && !isPendingInternalSettingsSlot(slot)
                    && !embeddedSlotClosing[slot]) {
                if (isSlotInViewport(slot)) return slot;
                if (offscreen < 0) offscreen = slot;
            }
        }
        return offscreen;
    }

    private int findEmptyInactiveMainSlot() {
        int otherMainSlot = getOtherMainSlot(activeMainSlot);
        if (otherMainSlot < 0 || embeddedSlotClosing[otherMainSlot]
                || hasWindowContent(otherMainSlot)) {
            return -1;
        }
        return otherMainSlot;
    }

    private FrameLayout.LayoutParams matchFrame() {
        return new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private GradientDrawable makePanelBackground(int fillColor, int strokeColor, float radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fillColor);
        drawable.setCornerRadius(radius);
        drawable.setStroke(dp(1), strokeColor);
        return drawable;
    }

    private GradientDrawable makeRoundedBackground(int fillColor, float radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fillColor);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private GradientDrawable makeWallpaperFallback() {
        return new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{
                0xff9bb68a,
                0xff78b089,
                0xff49a6a1
        });
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private int getTopMediaAreaHeight() {
        if (areTopComponentsHidden() || !shouldShowTopComponentArea()) {
            return 0;
        }
        int componentAreaHeight = getConfiguredTopMediaAreaHeight();
        if (!pipActive) {
            if (!isAdaptivePinnedPage()) return componentAreaHeight;
            float aspect = pinnedContentAspectRatio();
            boolean portrait = aspect <= 1.02f;
            int base = portrait ? compactPinnedStripHeight() : componentAreaHeight;
            int portraitHeight = portraitPinHeight > 0
                    ? portraitPinHeight : defaultPortraitPinnedHeight(base);
            int max = maxPinnedStripHeight(portrait);
            if (!portrait && landscapePinHeight > 0) {
                return Math.max(base, Math.min(max, landscapePinHeight));
            }
            return PinnedWindowLayout.adaptiveHeight(base, max,
                    pinnedUsableWidth(), dp(38) + Math.max(0,
                            getStatusBarSafeInsetHeight() - getStatusBarSpacingHeight()),
                    aspect, portraitHeight);
        }
        int pipHeight = pipRestoreBounds.height() > 0
                ? pipRestoreBounds.height() : dp(TopPanelController.COMPONENT_BASE_HEIGHT_DP);
        return Math.max(componentAreaHeight,
                getPipDockTopInset() + pipHeight + dp(8));
    }

    private boolean isAdaptivePinnedPage() {
        return multiWindowMode && !pipActive && !areTopComponentsHidden() && pinnedWindowSlot >= 0
                && topPanelController != null
                && topPanelController.isPinnedComponentSelected();
    }

    private float pinnedContentAspectRatio() {
        return workspaceTaskClient == null ? 0f : workspaceTaskClient.pinnedContentAspectRatio();
    }

    private boolean canResizePinnedStrip() {
        return isAdaptivePinnedPage();
    }

    private boolean pinnedContentIsLandscape() {
        return pinnedContentAspectRatio() > 1.02f;
    }

    private int pinnedUsableWidth() {
        if (workspace == null || workspace.getWidth() <= 0) return 0;
        int width = workspace.getWidth();
        int edge = Math.max(dp(16), (int) Math.ceil(WorkspaceEdgeBackGesture.horizontalStartInset(
                width, getResources().getDisplayMetrics().density)));
        WindowInsets insets = workspace.getRootWindowInsets();
        if (insets != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Insets gestures = insets.getInsets(WindowInsets.Type.systemGestures());
            return Math.max(0, width - Math.max(edge, gestures.left) - Math.max(edge, gestures.right));
        }
        return Math.max(0, width - 2 * edge);
    }

    private int compactPinnedStripHeight() {
        int base = getConfiguredTopMediaAreaHeight();
        if (workspace == null || workspace.getHeight() <= 0) return base;
        return Math.min(base, Math.max(dp(88), Math.round(workspace.getHeight() * .23f)));
    }

    private int maxPinnedStripHeight(boolean portrait) {
        int base = portrait ? compactPinnedStripHeight() : getConfiguredTopMediaAreaHeight();
        if (workspace == null || workspace.getHeight() <= 0) return base;
        int height = workspace.getHeight();
        int lowerPane = Math.max(dp(144), Math.round(height * (portrait ? .46f : .30f)));
        int available = height - lowerPane - getStatusBarSpacingHeight()
                - getTopNavHeight() - getTopAppStripHeight()
                - (bottomGestureSpacingEnabled || isWorkspaceDockActive() ? bottomGestureSafeInsetHeight + dp(8) : 0)
                - (isWorkspaceDockActive() && !workspaceDockApps.isEmpty() ? dp(56) : 0);
        if (portrait) available = Math.min(available, Math.round(height * .33f));
        return Math.max(base, available);
    }

    private int defaultPortraitPinnedHeight(int base) {
        int preferred = base + dp(32);
        if (workspace != null && workspace.getHeight() > 0) {
            preferred = Math.min(preferred, Math.max(base, Math.round(workspace.getHeight() * .25f)));
        }
        return Math.min(maxPinnedStripHeight(true), preferred);
    }

    private void schedulePinnedStripUpdate() {
        if (workspace == null || pinnedStripUpdatePosted || activityDestroyed) return;
        pinnedStripUpdatePosted = true;
        workspace.postOnAnimation(() -> {
            pinnedStripUpdatePosted = false;
            if (activityDestroyed || workspace == null || topComponentMotion != null) return;
            boolean resized = updatePinnedStripGeometry();
            int slot = visiblePinnedWindowSlot();
            if (resized || slot != laidOutPinnedWindowSlot
                    || (slot >= 0 && !laidOutPinnedWindowFrame.equals(pinnedWindowFrame()))) {
                if (slot != laidOutPinnedWindowSlot) {
                    WorkspaceDiagnostics.info("pinned_window", "stage=viewport_visibility slot=" + slot
                            + " previous=" + laidOutPinnedWindowSlot + " areaHeight=" + getTopMediaAreaHeight());
                }
                applyWindowLayout(false);
            }
        });
    }

    private boolean updatePinnedStripGeometry() {
        if (topChromeContainer == null || topChromeContent == null
                || topChromeContent.getChildCount() == 0 || topPanelController == null) return false;
        boolean changed = false;
        View area = topChromeContent.getChildAt(0);
        updateTopComponentsControl();
        TopComponentMotion motion = topComponentMotion;
        int componentVisibility = motion == null && areTopComponentsHidden() ? View.GONE : View.VISIBLE;
        if (area.getVisibility() != componentVisibility) {
            area.setVisibility(componentVisibility);
            changed = true;
        }
        if (workspaceTopAppStripRow != null) {
            int visibility = hideAppListInDock() ? View.GONE : View.VISIBLE;
            if (workspaceTopAppStripRow.getVisibility() != visibility) {
                workspaceTopAppStripRow.setVisibility(visibility);
                changed = true;
            }
            ViewGroup.LayoutParams appLp = workspaceTopAppStripRow.getLayoutParams();
            if (appLp != null && appLp.height != getTopAppStripHeight()) {
                appLp.height = getTopAppStripHeight();
                workspaceTopAppStripRow.setLayoutParams(appLp);
                changed = true;
            }
        }
        ViewGroup.LayoutParams areaLp = area.getLayoutParams();
        int areaHeight = motion == null ? getTopMediaAreaHeight() : motion.fullHeight;
        if (areaLp.height != areaHeight) {
            areaLp.height = areaHeight;
            area.setLayoutParams(areaLp);
            changed = true;
        }
        ViewGroup.LayoutParams chromeLp = topChromeContainer.getLayoutParams();
        int chromeHeight = getTopChromeHeight() + (motion == null ? 0 : motion.fullHeight - motion.to);
        if (chromeLp != null && chromeLp.height != chromeHeight) {
            chromeLp.height = chromeHeight;
            topChromeContainer.setLayoutParams(chromeLp);
            changed = true;
        }
        topPanelController.updatePinnedStripControls();
        return changed;
    }

    private int getConfiguredTopMediaAreaHeight() {
        return dp(TOP_MEDIA_AREA_MIN_HEIGHT_DP * topComponentScalePct / 100f);
    }

    private int getPipDockTopInset() {
        return (statusBarSpacingEnabled ? 0 : getStatusBarHeight()) + dp(16);
    }

    private int getStatusBarSpacingHeight() {
        return statusBarSpacingEnabled ? getStatusBarSafeInsetHeight() : 0;
    }

    private int getStatusBarSafeInsetHeight() {
        int safeInsetHeight = Math.max(dp(24), getStatusBarHeight());
        WindowInsets windowInsets = getWindow().getDecorView().getRootWindowInsets();
        if (windowInsets == null) {
            return safeInsetHeight;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            android.graphics.Insets topInsets = windowInsets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.statusBars() | WindowInsets.Type.displayCutout());
            return Math.max(safeInsetHeight, topInsets.top);
        }
        safeInsetHeight = Math.max(safeInsetHeight, windowInsets.getStableInsetTop());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                && windowInsets.getDisplayCutout() != null) {
            safeInsetHeight = Math.max(safeInsetHeight,
                    windowInsets.getDisplayCutout().getSafeInsetTop());
        }
        return safeInsetHeight;
    }

    private void updateBottomGestureSafeInsetHeight(WindowInsets insets) {
        if (insets == null) {
            return;
        }
        int bottomInset;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            bottomInset = insets.getInsetsIgnoringVisibility(
                    WindowInsets.Type.navigationBars()
                            | WindowInsets.Type.mandatorySystemGestures()
                            | WindowInsets.Type.displayCutout()).bottom;
        } else {
            bottomInset = Math.max(insets.getStableInsetBottom(),
                    insets.getMandatorySystemGestureInsets().bottom);
            if (insets.getDisplayCutout() != null) {
                bottomInset = Math.max(bottomInset,
                        insets.getDisplayCutout().getSafeInsetBottom());
            }
        }
        if (bottomGestureSafeInsetHeight == bottomInset) {
            return;
        }
        bottomGestureSafeInsetHeight = bottomInset;
        scheduleBottomGestureLayoutUpdate();
    }

    private int getBottomGestureSpacingHeight() {
        if (!multiWindowMode || workspace == null) return 0;
        if (isWorkspaceDockActive()) {
            return Math.min(Math.max(0, workspace.getHeight() - 1), bottomGestureSafeInsetHeight + dp(8));
        }
        if (!bottomGestureSpacingEnabled) return 0;
        int availableHeight = Math.max(0, workspace.getHeight() - getTopChromeHeight() - 1);
        return Math.min(availableHeight, bottomGestureSafeInsetHeight + dp(8));
    }

    private void scheduleBottomGestureLayoutUpdate() {
        if (activityDestroyed || workspace == null || bottomGestureLayoutUpdatePending
                || appliedBottomGestureSpacingHeight == getBottomGestureSpacingHeight()) {
            return;
        }
        bottomGestureLayoutUpdatePending = true;
        workspace.post(() -> {
            bottomGestureLayoutUpdatePending = false;
            if (!activityDestroyed && workspace != null
                    && workspace.getWidth() > 0 && workspace.getHeight() > 0
                    && !isWindowAnimationRunning()
                    && appliedBottomGestureSpacingHeight != getBottomGestureSpacingHeight()) {
                applyWindowLayout(false);
            }
        });
    }

    private int getTopNavHeight() {
        return dp(getTopNavHeightDp());
    }

    private int getTopNavHeightDp() {
        int verticalSpacingDp = Math.round(TOP_NAV_VERTICAL_SPACING_DEFAULT_DP
                * topNavVerticalMarginScalePct / 100f);
        return TOP_NAV_BUTTON_SIZE_DP + verticalSpacingDp;
    }

    private int getTopAppStripHeight() {
        return hideAppListInDock() ? 0 : dp(getTopAppStripHeightDp());
    }

    private int getTopAppStripHeightDp() {
        return getTopBarHeightDp(topAppStripVerticalPaddingScalePct);
    }

    private int getTopBarHeightDp(int scalePct) {
        int scaledHeightDp = Math.round(TOP_BAR_HEIGHT_DEFAULT_DP * scalePct / 100f);
        int contentBlockDp = Math.max(TOP_NAV_CONTENT_HEIGHT_DP, getTopAppIconSizeDp() + 6);
        int minHeightDp = contentBlockDp + getTopBarVerticalPaddingDp(scalePct) * 2;
        return Math.max(minHeightDp, scaledHeightDp);
    }

    private int getTopAppIconSizeDp() {
        return Math.max(1, Math.round(TOP_APP_ICON_SIZE_DEFAULT_DP * topAppIconScalePct / 100f));
    }

    private int getTopAppStripSidePaddingDp() {
        return Math.max(8, Math.round(16 * topAppStripSpacingScalePct / 100f));
    }

    private int getTopAppStripVerticalPaddingDp() {
        return getTopBarVerticalPaddingDp(topAppStripVerticalPaddingScalePct);
    }

    private int getTopBarVerticalPaddingDp(int scalePct) {
        return Math.max(0, Math.round(4 * scalePct / 100f));
    }

    private int getTopAppStripCellWidthDp(int iconSizeDp) {
        int baseWidthDp = iconSizeDp + 28;
        return Math.max(iconSizeDp + 12,
                Math.round(baseWidthDp * topAppStripSpacingScalePct / 100f));
    }

    private int getTopMediaPlayerTopMargin() {
        int areaHeight = getTopMediaAreaHeight();
        return getTopMediaPlayerTopMargin(areaHeight, getTopMediaPlayerHeight(areaHeight));
    }

    private int getTopMediaPlayerTopMargin(int areaHeight, int playerHeight) {
        int centeredTop = (areaHeight - playerHeight) / 2;
        int maxTop = areaHeight - playerHeight - dp(14);
        return Math.max(0, Math.min(centeredTop, maxTop));
    }

    private int getTopMediaPlayerHeight() {
        return getTopMediaPlayerHeight(getTopMediaAreaHeight());
    }

    private int getTopMediaPlayerHeight(int areaHeight) {
        int scaledHeight = dp(TopPanelController.COMPONENT_BASE_HEIGHT_DP * topComponentScalePct / 100f);
        return Math.min(scaledHeight, Math.max(1, areaHeight - dp(14)));
    }

    private int getStatusBarHeight() {
        int resourceId = getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (resourceId <= 0) {
            return dp(24);
        }
        return getResources().getDimensionPixelSize(resourceId);
    }

    private ShellCommandResult runMainPrivilegedCommand(String command, String description,
                                                       boolean logOutput) {
        long startedAt = System.currentTimeMillis();
        ShellCommandResult result = runMainRootCommand(command);
        logMainShellResult(result, description, startedAt, logOutput);
        return result;
    }

    private void requestRootAuthorization(
            SettingsPanelController.RootAuthorizationResultCallback callback) {
        hookSettingsExecutor.execute(() -> {
            ShellCommandResult result = runMainPrivilegedCommand(
                    "id -u", "request ROOT authorization", false);
            boolean granted = result.isSuccess()
                    && outputContainsLine(result.output, "0");
            SettingsPanelController.RootAuthorizationResult authorizationResult = granted
                    ? SettingsPanelController.RootAuthorizationResult.GRANTED
                    : findKernelSuManagerLaunchIntent() != null
                    ? SettingsPanelController.RootAuthorizationResult.KERNEL_SU_ACTION_REQUIRED
                    : SettingsPanelController.RootAuthorizationResult.FAILED;
            mainHandler.post(() -> {
                if (!activityDestroyed) {
                    callback.onResult(authorizationResult);
                }
            });
        });
    }

    private static boolean outputContainsLine(String output, String expected) {
        if (output == null) {
            return false;
        }
        for (String line : output.split("\\n")) {
            if (expected.equals(line.trim())) {
                return true;
            }
        }
        return false;
    }

    private ShellCommandResult runMainRootCommand(String command) {
        return persistentRootShell.run(command, MEDIA_ROOT_COMMAND_TIMEOUT_SECONDS);
    }

    private Intent findKernelSuManagerLaunchIntent() {
        PackageManager packageManager = getPackageManager();
        for (String packageName : KERNEL_SU_MANAGER_PACKAGES) {
            Intent launchIntent = packageManager.getLaunchIntentForPackage(packageName);
            if (launchIntent != null) {
                return launchIntent;
            }
        }
        return null;
    }

    private boolean openKernelSuManager() {
        Intent launchIntent = findKernelSuManagerLaunchIntent();
        if (launchIntent == null) {
            return false;
        }
        
        
        kernelSuAuthorizationReturnPending = true;
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(launchIntent);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            kernelSuAuthorizationReturnPending = false;
            Log.w(TAG, "Unable to open KernelSU manager", e);
            return false;
        }
    }

    private void logMainShellResult(ShellCommandResult result, String description, long startedAt,
                                    boolean logOutput) {
        long elapsedMs = System.currentTimeMillis() - startedAt;
        String output = TextUtils.isEmpty(result.output) ? ""
                : logOutput ? " " + result.output : " <" + result.output.length() + " chars>";
        if (result.exitCode == 0) {
            Log.i(TAG, "Media root command ok(" + elapsedMs + "ms): " + description + output);
        } else {
            Log.w(TAG, "Media root command failed(" + result.exitCode + ", "
                    + elapsedMs + "ms): " + description + output);
        }
    }

    private String mainShellQuote(String value) {
        return "'" + value.replace("'", "'\"'\"'") + "'";
    }

    private static void setDpTextSize(TextView view, float value) {
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP, value);
    }

    private static final class RoutedAppLaunch {
        final int sourceSlot;
        final String sourcePackage;
        final LauncherApp targetApp;
        final Intent intent;
        final File sharedImageFile;

        RoutedAppLaunch(int sourceSlot, String sourcePackage,
                        LauncherApp targetApp, Intent intent, File sharedImageFile) {
            this.sourceSlot = sourceSlot;
            this.sourcePackage = sourcePackage;
            this.targetApp = targetApp;
            this.intent = intent;
            this.sharedImageFile = sharedImageFile;
        }
    }

    private static final class PendingImageSharePromotion {
        final int targetSlot;
        final String packageName;
        final String instanceKey;
        final int displayId;
        final ComponentName shareComponent;

        PendingImageSharePromotion(
                int targetSlot, String packageName, String instanceKey,
                int displayId, ComponentName shareComponent) {
            this.targetSlot = targetSlot;
            this.packageName = packageName;
            this.instanceKey = instanceKey;
            this.displayId = displayId;
            this.shareComponent = shareComponent;
        }
    }

    private static final class ImageDragShareEntry {
        final ImageDragShareTarget target;
        final LauncherApp app;

        ImageDragShareEntry(ImageDragShareTarget target, LauncherApp app) {
            this.target = target;
            this.app = app;
        }
    }

}
