package com.hyper.onestep.feature.tasks;

import com.hyper.onestep.BuildConfig;

public final class WorkspaceWindowProtocol {
    public static final String APP = BuildConfig.APPLICATION_ID;
    public static final String HOME = "com.miui.home";
    public static final String TASK_STATE_AUTHORITY = APP + ".workspace.tasks";
    public static final String OWNS_BOTTOM_GESTURE = "ownsBottomGesture";
    public static final String OWNS_EDGE_BACK_GESTURE = "ownsEdgeBackGesture";
    public static final String OWNS_DESKTOP_LAUNCH = "ownsDesktopLaunch";
    public static final String EDGE_BACK_DOWN_TIME = "edgeBackDownTime";
    public static final String EDGE_BACK_X = "edgeBackX";
    public static final String EDGE_BACK_Y = "edgeBackY";
    public static final String COMMIT_HOME = "commitHome";
    public static final String COMMIT_RECENTS = "commitRecents";
    public static final String PRESENT_RECENTS = "presentRecents";
    public static final String FINISH_RECENTS = "finishRecents";
    public static final String SELECT_RECENTS_TASK = "selectRecentsTask";
    public static final String RECENTS_REQUEST = "recentsRequest";
    public static final String SELECTED_TASK_ID = "selectedTaskId";
    public static final long RECENTS_HANDOFF_TIMEOUT_MS = 2_500L;
    public static final String HOME_HANDLED = "handled";
    public static final String CONNECT = APP + ".action.CONNECT_NATIVE_WORKSPACE_V4";
    public static final String CAPTURE_TILE_TASK = APP + ".action.CAPTURE_TILE_TASK";
    public static final String LEGACY_COMMANDS = APP + ".action.REQUEST_WORKSPACE_COMMANDS";
    public static final String LEGACY_COMMAND_PERMISSION = APP + ".permission.REQUEST_WORKSPACE_COMMANDS";
    public static final String TAKE_LEGACY_COMMANDS = "takeLegacyWorkspaceCommands";
    public static final String LEGACY_BLACKLIST_EDITS = "legacyBlacklistEdits";
    public static final String CLIENT = "workspace_window_client";
    public static final String HOST_TASK = "workspace_host_task";
    public static final String TOOLS_WINDOW_TITLE = "Van Step top tools";
    public static final String DROP_WINDOW_TITLE = "Van Step drag target";
    public static final String DOCK_WINDOW_TITLE = "Van Step workspace dock";
    public static final String DOCK_PREVIEW_WINDOW_TITLE = "Van Step Dock preview";
    public static final String MOVE_WINDOW_TITLE = "Van Step move window";
    public static final int MAX_TASKS = com.hyper.onestep.data.settings.WorkspaceExperimentalSettings.MAX_WINDOWS;
    public static final int PINNED_HISTORY_POSITION = MAX_TASKS;
    public static final int NORMAL_TASK_CAPACITY =
            com.hyper.onestep.data.settings.WorkspaceExperimentalSettings.NORMAL_CAPACITY;
    public static final int NO_TASK = -1;
    public static final int MAX_RUNNING_TASKS = 128;

    private WorkspaceWindowProtocol() {}
}
