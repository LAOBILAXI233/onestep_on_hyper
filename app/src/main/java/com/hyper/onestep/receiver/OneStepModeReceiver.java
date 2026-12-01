package com.hyper.onestep.receiver;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.hyper.onestep.WorkspaceCommandActivity;

/** Broadcast entry retained for existing automation scripts. */
public final class OneStepModeReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent != null) WorkspaceCommandActivity.dispatch(context, intent.getAction());
    }
}
