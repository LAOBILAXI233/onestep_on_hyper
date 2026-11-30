package com.hyper.onestep.feature.tasks;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;

import androidx.core.content.ContextCompat;

/** Task changes are hints. The workspace still reads its own snapshot when it resumes. */
public final class WorkspaceTaskChanges extends BroadcastReceiver {
    public static final String ACTION = WorkspaceWindowProtocol.APP + ".action.SYSTEM_TASKS_CHANGED";
    private final Runnable onChanged;
    private boolean registered;
    private boolean received;

    public WorkspaceTaskChanges(Runnable onChanged) {
        this.onChanged = onChanged;
    }

    public void start(Context context) {
        if (!registered) {
            ContextCompat.registerReceiver(context, this, new IntentFilter(ACTION),
                    "android.permission.MANAGE_ACTIVITY_TASKS", null, ContextCompat.RECEIVER_EXPORTED);
            registered = true;
        }
    }

    public void stop(Context context) {
        if (registered) {
            registered = false;
            context.unregisterReceiver(this);
        }
        received = false;
    }

    public boolean isReceiving() {
        return received;
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (registered && ACTION.equals(intent.getAction())) {
            received = true;
            onChanged.run();
        }
    }
}
