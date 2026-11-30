package com.hyper.onestep.feature.embedding;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Process;

import com.hyper.onestep.feature.logging.WorkspaceDiagnostics;
import com.hyper.onestep.data.settings.WorkspaceActivation;
import com.hyper.onestep.feature.tasks.WorkspaceLauncherProfile;
import com.hyper.onestep.feature.tasks.WorkspaceWindowProtocol;

/** Routes the navigation host's commits to the current workspace session. */
public final class WorkspaceHostedTaskProvider extends ContentProvider {
    private static int workspaceTask = -1;
    private static WorkspaceTaskClient client;
    private static int legacyHost = WorkspaceWindowProtocol.NO_TASK;
    private static IBinder legacyCallback;
    private static Bundle legacyBlacklistEdits = new Bundle();

    static void requestLegacyConnection(Context context, int host, IBinder callback) {
        synchronized (WorkspaceHostedTaskProvider.class) {
            legacyHost = host;
            legacyCallback = callback;
        }
        dispatchLegacyCommands(context);
    }

    static synchronized void clearLegacyConnection(IBinder callback) {
        if (legacyCallback != callback) return;
        legacyHost = WorkspaceWindowProtocol.NO_TASK;
        legacyCallback = null;
    }

    public static void requestLegacyBlacklistEdit(Context context, String packageName, boolean blocked) {
        synchronized (WorkspaceHostedTaskProvider.class) {
            legacyBlacklistEdits.putBoolean(packageName, blocked);
        }
        dispatchLegacyCommands(context);
    }

    private static void dispatchLegacyCommands(Context context) {
        // The broadcast is only a wakeup. The system reads the commands from Van's provider.
        context.sendBroadcast(new Intent(WorkspaceWindowProtocol.LEGACY_COMMANDS).setPackage("android")
                .addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY));
    }

    private static synchronized Bundle takeLegacyCommands() {
        Bundle result = new Bundle();
        result.putInt(WorkspaceWindowProtocol.HOST_TASK, legacyHost);
        result.putBinder(WorkspaceWindowProtocol.CLIENT, legacyCallback);
        result.putBundle(WorkspaceWindowProtocol.LEGACY_BLACKLIST_EDITS, legacyBlacklistEdits);
        legacyBlacklistEdits = new Bundle();
        return result;
    }

    public static synchronized void setWorkspaceActive(int taskId, WorkspaceTaskClient activeClient) {
        if (activeClient != null) {
            workspaceTask = taskId;
            client = activeClient;
        } else if (workspaceTask == taskId) {
            workspaceTask = -1;
            client = null;
        }
    }

    @Override public boolean onCreate() { return true; }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        if (WorkspaceWindowProtocol.TAKE_LEGACY_COMMANDS.equals(method)) {
            return Binder.getCallingUid() == Process.SYSTEM_UID ? takeLegacyCommands() : null;
        }
        Context context = getContext();
        if (context == null || !WorkspaceActivation.isEnabled(context)) return null;
        if (WorkspaceWindowProtocol.OWNS_DESKTOP_LAUNCH.equals(method)) {
            return ownsDesktopLaunch(extras);
        }
        if ((!WorkspaceWindowProtocol.OWNS_BOTTOM_GESTURE.equals(method)
                && !WorkspaceWindowProtocol.OWNS_EDGE_BACK_GESTURE.equals(method)
                && !WorkspaceWindowProtocol.COMMIT_HOME.equals(method)
                && !WorkspaceWindowProtocol.COMMIT_RECENTS.equals(method)
                && !WorkspaceWindowProtocol.PRESENT_RECENTS.equals(method)
                && !WorkspaceWindowProtocol.FINISH_RECENTS.equals(method)
                && !WorkspaceWindowProtocol.SELECT_RECENTS_TASK.equals(method))
                || !ownsNavigation(context, getCallingPackage())) return null;
        WorkspaceTaskClient activeClient;
        int host;
        synchronized (WorkspaceHostedTaskProvider.class) {
            activeClient = client;
            host = workspaceTask;
        }
        boolean handled = activeClient != null && activeClient.dispatchNavigation(method, extras);
        if (activeClient != null) {
            WorkspaceDiagnostics.info("navigation_provider", "method=" + method + " hostTask=" + host
                    + " handled=" + handled);
        }
        Bundle result = new Bundle();
        result.putBoolean(WorkspaceWindowProtocol.HOME_HANDLED, handled);
        return result;
    }

    private static boolean ownsNavigation(Context context, String caller) {
        if (WorkspaceWindowProtocol.HOME.equals(caller)) return true;
        if (!WorkspaceLauncherProfile.canBeColorOs(caller)) return false;
        int uid = Binder.getCallingUid();
        long identity = Binder.clearCallingIdentity();
        try {
            ActivityInfo home = WorkspaceLauncherProfile.defaultActivity(context);
            return home != null && caller.equals(home.packageName) && home.applicationInfo != null
                    && home.applicationInfo.uid == uid
                    && (home.applicationInfo.flags
                        & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
        } finally {
            Binder.restoreCallingIdentity(identity);
        }
    }

    private Bundle ownsDesktopLaunch(Bundle request) {
        String caller = getCallingPackage();
        if (!WorkspaceLauncherProfile.supports(caller) || request == null) return null;
        int uid = Binder.getCallingUid();
        WorkspaceTaskClient active;
        synchronized (WorkspaceHostedTaskProvider.class) { active = client; }
        if (active == null) return null;
        long identity = Binder.clearCallingIdentity();
        try {
            Context context = getContext();
            if (context == null || !caller.equals(WorkspaceLauncherProfile.defaultPackage(context))) return null;
            Bundle result = new Bundle();
            result.putBoolean(WorkspaceWindowProtocol.HOME_HANDLED, active.ownsDesktopLaunch(uid,
                    request.getInt(WorkspaceWindowProtocol.HOST_TASK, WorkspaceWindowProtocol.NO_TASK)));
            return result;
        } finally {
            Binder.restoreCallingIdentity(identity);
        }
    }

    @Override public Cursor query(Uri uri, String[] columns, String where, String[] args, String order) { return null; }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String where, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String where, String[] args) { throw new UnsupportedOperationException(); }
}
