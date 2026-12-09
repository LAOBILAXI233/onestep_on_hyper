package com.hyper.onestep.ui.window;

/** The top pin's visibility and the main pane's keyboard focus are independent. */
public final class WorkspacePinnedPresentationPolicy {
    private WorkspacePinnedPresentationPolicy() {}

    public static int visibleSlot(int pinnedSlot, boolean workspaceActive, boolean pinnedTaskPresent,
                                  boolean pinnedTaskClosing, boolean pinnedPageVisible, boolean pipActive) {
        return pinnedSlot >= 0 && workspaceActive && pinnedTaskPresent && !pinnedTaskClosing
                && pinnedPageVisible && !pipActive ? pinnedSlot : -1;
    }

    public static boolean keepsSettingsFocus(int activeMainSlot, int pendingSettingsSlot,
                                             boolean settingsInActiveMain) {
        return settingsInActiveMain || (activeMainSlot >= 0 && pendingSettingsSlot == activeMainSlot);
    }
}
