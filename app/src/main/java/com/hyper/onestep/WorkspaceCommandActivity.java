package com.hyper.onestep;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.util.Log;

import com.hyper.onestep.data.settings.WorkspaceActivation;

/** Permission-gated shell entry that can open the workspace from a cold start. */
public final class WorkspaceCommandActivity extends Activity {
    public static final String ACTION_ON_ONE_STEP = "com.hyper.sidebar.ACTION_ON_ONE_STEP";
    public static final String ACTION_OFF_ONE_STEP = "com.hyper.sidebar.ACTION_OFF_ONE_STEP";
    public static final String ACTION_TOGGLE_ONE_STEP = "com.hyper.sidebar.ACTION_TOGGLE_ONE_STEP";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        dispatch(this, getIntent().getAction());
        finish();
        overridePendingTransition(0, 0);
    }

    public static void dispatch(Context context, String action) {
        if (action == null) return;
        final Boolean target;
        switch (action) {
            case ACTION_ON_ONE_STEP -> target = true;
            case ACTION_OFF_ONE_STEP -> target = false;
            case ACTION_TOGGLE_ONE_STEP -> target = null;
            default -> { return; }
        }
        try {
            if (!MainActivity.handleExternalWorkspaceCommand(target)
                    && !Boolean.FALSE.equals(target) && WorkspaceActivation.isEnabled(context)) {
                context.startActivity(WorkspaceLaunch.createIntent(WorkspaceLaunch.RIGHT));
            }
        } catch (RuntimeException failure) {
            Log.w("VanStep", "Cannot dispatch workspace command: " + action, failure);
        }
    }
}
