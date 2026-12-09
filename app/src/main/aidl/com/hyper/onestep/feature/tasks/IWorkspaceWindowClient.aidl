package com.hyper.onestep.feature.tasks;

import com.hyper.onestep.feature.tasks.IWorkspaceWindowControl;
import com.hyper.onestep.feature.tasks.WorkspaceTaskHistoryEntry;
import android.content.ComponentName;
import android.os.IBinder;
import android.os.UserHandle;
import android.view.MotionEvent;

oneway interface IWorkspaceWindowClient {
    void onConnected(IWorkspaceWindowControl control, in List<WorkspaceTaskHistoryEntry> history) = 0;
    void onTaskState(int slot, long request, int taskId, String error) = 1;
    void onTasksReturned(long operation, boolean success, in List<WorkspaceTaskHistoryEntry> history) = 2;
    void onBackendReloading(IWorkspaceWindowControl control) = 3;
    void onSideMotion(int slot, long request, in MotionEvent event) = 4;
    void onDesktopLaunch(IWorkspaceWindowControl control, in ComponentName component,
                         in UserHandle user, IBinder ticket) = 5;
    void onSystemHome(IWorkspaceWindowControl control, int slot, long request) = 6;
    void onDesktopTaskLaunched(IWorkspaceWindowControl control, in ComponentName component,
                               in UserHandle user, IBinder ticket, int taskId) = 7;
    void onNavigationTaskPlaced(IWorkspaceWindowControl control, int target, long targetRequest,
                                int source, long sourceRequest, in WorkspaceTaskHistoryEntry task,
                                boolean home) = 8;
    void onEdgeBack(IWorkspaceWindowControl control) = 9;
    void onLaunchProfileResolved(int slot, long request, in UserHandle user) = 10;
    void onDirectFocusChanged(IWorkspaceWindowControl control, int slot, long request) = 11;
    void onPinnedContentAspectRatio(IWorkspaceWindowControl control, int slot, long request, float ratio) = 12;
}
