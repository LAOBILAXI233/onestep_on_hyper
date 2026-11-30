package com.hyper.onestep.feature.tasks;

import android.content.ComponentName;

parcelable WorkspaceRunningTask {
    int userId;
    @nullable ComponentName launchComponent;
    @nullable ComponentName baseComponent;
    @nullable ComponentName topComponent;
}
