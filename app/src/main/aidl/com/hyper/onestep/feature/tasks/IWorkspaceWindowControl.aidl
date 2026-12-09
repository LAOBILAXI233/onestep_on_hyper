package com.hyper.onestep.feature.tasks;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.os.IBinder;
import com.hyper.onestep.feature.tasks.IWorkspaceRecentsCallback;
import com.hyper.onestep.feature.tasks.WorkspaceRunningTask;

interface IWorkspaceWindowControl {
    oneway void launch(int slot, long request, in ComponentName component, in PendingIntent intent,
                in Rect canvas, in Rect frame) = 0;
    oneway void adopt(int slot, long request, int taskId, in ComponentName topActivity,
               long capturedAt) = 1;
    oneway void place(in int[] slots, in long[] requests, in List<Rect> frames,
               int interactiveSlot, boolean settled) = 2;
    oneway void release(int slot, long request, boolean dismiss) = 3;
    oneway void returnTasks(long operation, int focusedSlot, long focusedRequest,
                     in int[] positions, in long[] requests) = 4;
    oneway void close() = 5;
    oneway void dispatchBack() = 6;
    oneway void setNavigationActive(boolean active) = 7;
    oneway void attachHome(int slot, long request, in ComponentName component, in Rect frame) = 8;
    oneway void launchDesktop(int slot, long request, IBinder ticket, in Rect frame) = 9;
    oneway void reattach(int slot, long request, int taskId, in Rect frame) = 10;
    boolean dispatchHome() = 11;
    boolean dispatchRecents(IWorkspaceRecentsCallback callback) = 12;
    oneway void finishRecents(IBinder request) = 13;
    boolean keepsWorkspaceOnStop() = 14;
    oneway void presentRecents(IBinder request) = 15;
    boolean ownsBottomGesture() = 16;
    oneway void replaceWithHome(int slot, long request) = 17;
    boolean selectRecentTask(IBinder request, int taskId) = 18;
    oneway void launchInTask(int slot, long request, in PendingIntent intent) = 19;
    oneway void setFullscreenExitTarget(int slot, long request) = 20;
    boolean ownsEdgeBackGesture() = 21;
    boolean holdEdgeBackGesture(long downTime) = 22;
    boolean isInputMethodTouch(float x, float y) = 23;
    @nullable List<WorkspaceRunningTask> getRunningTasks() = 24;
    boolean ownsDesktopLaunch(int launcherUid, int launcherTaskId) = 25;
    boolean reattachBatch(in int[] slots, in long[] requests, in int[] taskIds,
                         in List<Rect> frames) = 26;
    oneway void focusWorkspaceSettings() = 27;
    oneway void setAllWindowsTouch(boolean enabled) = 28;
    oneway void setPreserveTaskCanvas(boolean enabled) = 29;
    oneway void setWindowImeEnabled(boolean enabled) = 30;
    boolean supportsParkedReattachment() = 31;
    oneway void placeWithPinnedWindow(in int[] slots, in long[] requests, in List<Rect> frames,
                     int interactiveSlot, boolean settled, int mainSlot, int pinnedSlot) = 32;
    boolean supportsPinnedWindow() = 33;
    oneway void preserveCanvasForExchange(int firstSlot, long firstRequest, in Rect firstFrame,
                                    int secondSlot, long secondRequest, in Rect secondFrame) = 34;
    oneway void deferCanvasForPinnedResize() = 35;
    oneway void setDockPresentation(boolean enabled) = 36;
    int dismissDockTask(in ComponentName component, int userId, int preferredTaskId, boolean forceStop) = 37;
    @nullable HardwareBuffer captureDockPreview(in ComponentName component, int userId, int preferredTaskId) = 38;
    boolean ownsEdgeBackGestureAt(float x, float y, long downTime) = 39;
}
