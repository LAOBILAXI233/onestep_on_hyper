package com.hyper.onestep.ui.settings;

import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.widget.ImageView;

import com.hyper.onestep.data.settings.OneStepSettingsStore;
import com.hyper.onestep.data.settings.WorkspaceExperimentalSettings;
import com.hyper.onestep.model.LauncherApp;
import com.hyper.onestep.ui.window.OneStepWindowView;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Host callbacks and data used by the workspace settings page. */
public final class SettingsPanelController {
    private SettingsPanelController() {
    }

    public interface Callbacks {
        OneStepWindowView activeMainWindowView();
        GradientDrawable panelBackground(int fillColor, int strokeColor, float radius);
        ImageView navigationIcon(int drawableResId, String description);
        void applyBackground(ImageView target);
        void pickBackground();
        boolean backgroundBlurEnabled();
        void saveBackgroundBlurEnabled(boolean enabled);
        void previewCornerTrigger();
        int oneStepTriggerAreaScalePct();
        int cornerTriggerSensitivityPct();
        int topNavVerticalMarginScalePct();
        int topAppIconScalePct();
        int topAppStripSpacingScalePct();
        int topAppStripVerticalPaddingScalePct();
        boolean topComponentsVisible();
        int topComponentScalePct();
        OneStepSettingsStore.DockOptions dockOptions();
        void saveDockOptions(OneStepSettingsStore.DockOptions options);
        boolean statusBarSpacingEnabled();
        boolean bottomGestureSpacingEnabled();
        boolean windowImeEnabled();
        void saveWindowImeEnabled(boolean enabled);
        boolean verticalWindowLayout();
        boolean logRecordingEnabled();
        int sideWindowCount();
        int maxSideWindowCount();
        List<LauncherApp> topAppCandidates();
        Set<String> selectedTopAppInstanceKeys();
        void saveTopAppList(List<String> orderedKeys, Set<String> selectedKeys, boolean manualOrder);
        void setWorkspaceSettingsEditing(boolean editing);
        void onSettingsClosed();
        float workspaceLayoutAspect();
        List<Rect> workspaceLayoutDefaults();
        void applyExperimentalWorkspace(WorkspaceExperimentalSettings.Config config);

        int topAppListSortMode();

        void applyTopAppListSortMode(int mode);

        String defaultHomeComponentKey();

        Set<String> topAppPinnedKeys();
        void saveTopAppPinnedKeys(Set<String> keys);

        List<ShareTargetEntry> shareTargetEntries();

        void saveShareTargetLayout(List<String> order, Set<String> pinned);

        Map<String, Long> topAppLastUsedCached();

        Map<String, Integer> topAppLaunchCountsCached();

        Map<String, Long> queryTopAppLastUsedSync();

        Map<String, Integer> queryTopAppLaunchCountsSync();
        List<LauncherApp> defaultHomeCandidates();
        void setDefaultHome(LauncherApp app, DefaultHomeResultCallback callback);
        void enableHyperOsGestureNavigation(DefaultHomeResultCallback callback);
        void saveOneStepTriggerAreaScale(int value);
        void saveCornerTriggerSensitivity(int value);
        void saveTopNavVerticalMarginScale(int value);
        void saveTopAppIconScale(int value);
        void saveTopAppStripSpacingScale(int value);
        void saveTopAppStripVerticalPaddingScale(int value);
        void saveTopComponentsVisible(boolean visible);
        void saveTopComponentScale(int value);
        void saveStatusBarSpacingEnabled(boolean enabled);
        void saveBottomGestureSpacingEnabled(boolean enabled);
        void saveVerticalWindowLayout(boolean enabled);
        void saveLogRecordingEnabled(boolean enabled);
        void saveSideWindowCount(int count);
        void exportSessionLog(String diagnosticSummary);
        void onVanStepDisabled();
        boolean rootAuthorizationGranted();
        void requestRootAuthorization(RootAuthorizationResultCallback callback);
        boolean openKernelSuManager();
        boolean workspaceConnected();
    }

    public static final class ShareTargetEntry {
        public final String key;
        public final String label;
        public final Drawable icon;
        public final boolean pinned;
        public final boolean available;

        public ShareTargetEntry(String key, String label, Drawable icon,
                boolean pinned, boolean available) {
            this.key = key;
            this.label = label;
            this.icon = icon;
            this.pinned = pinned;
            this.available = available;
        }
    }

    public interface RootAuthorizationResultCallback {
        void onResult(RootAuthorizationResult result);
    }

    public interface DefaultHomeResultCallback {
        void onResult(boolean success, String message);
    }

    public enum RootAuthorizationResult {
        GRANTED,
        KERNEL_SU_ACTION_REQUIRED,
        FAILED
    }
}
