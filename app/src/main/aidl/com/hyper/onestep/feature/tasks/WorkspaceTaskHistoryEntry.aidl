package com.hyper.onestep.feature.tasks;

import android.content.ComponentName;
import android.os.UserHandle;

parcelable WorkspaceTaskHistoryEntry {
    int position;
    int taskId;
    ComponentName component;
    UserHandle user;
}
