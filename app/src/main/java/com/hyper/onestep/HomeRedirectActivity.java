package com.hyper.onestep;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

import com.hyper.onestep.ui.settings.VanStepDiagnosticsActivity;
import com.hyper.onestep.ui.settings.VanStepActivationSettingsActivity;
import com.hyper.onestep.data.settings.WorkspaceActivation;

public final class HomeRedirectActivity extends Activity {
    private static final String TAG = "VanStep";
    private static final String ACTION_OPEN_DIAGNOSTICS =
            BuildConfig.APPLICATION_ID + ".action.OPEN_DIAGNOSTICS";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        try {
            startActivity(destination(getIntent()));
        } catch (ActivityNotFoundException e) {
            Log.e(TAG, "Unable to open OneStep", e);
        } finally {
            finish();
            overridePendingTransition(0, 0);
        }
    }

    private Intent destination(Intent request) {
        if (ACTION_OPEN_DIAGNOSTICS.equals(request.getAction())) {
            return new Intent(this, VanStepDiagnosticsActivity.class);
        }
        if (!WorkspaceActivation.isEnabled(this)) {
            return new Intent(this, VanStepActivationSettingsActivity.class);
        }
        Intent workspace = WorkspaceLaunch.createIntent(WorkspaceLaunch.RIGHT);
        if (request.getBooleanExtra(MainActivity.EXTRA_DEFAULT_DISPLAY_RELAY_ATTEMPTED, false)) {
            workspace.putExtra(MainActivity.EXTRA_DEFAULT_DISPLAY_RELAY_ATTEMPTED, true);
        }
        return workspace;
    }
}
