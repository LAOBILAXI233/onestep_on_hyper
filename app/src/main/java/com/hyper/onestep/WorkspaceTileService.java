package com.hyper.onestep;

import android.app.Activity;
import android.app.BroadcastOptions;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import com.hyper.onestep.data.settings.WorkspaceActivation;
import com.hyper.onestep.feature.tasks.WorkspaceWindowProtocol;

public final class WorkspaceTileService extends TileService {
    private static final long CAPTURE_TIMEOUT_MS = 750L;
    private final Handler main = new Handler(Looper.getMainLooper());
    private long clickGeneration;
    @Override
    public void onStartListening() {
        super.onStartListening();
        Tile tile = getQsTile();
        if (tile != null) {
            tile.setState(Tile.STATE_INACTIVE);
            tile.updateTile();
        }
    }

    @Override
    public void onClick() {
        super.onClick();
        if (isLocked()) unlockAndRun(this::openWorkspace);
        else openWorkspace();
    }

    private void openWorkspace() {
        final long click = ++clickGeneration;
        if (Build.VERSION.SDK_INT < 34 || !WorkspaceActivation.isEnabled(this)) {
            finishClick(click, null);
            return;
        }

        // Capture while the original app is still in front of the activity stack.
        // The result callback belongs to this ordered broadcast, addressed only to android.
        main.postDelayed(() -> finishClick(click, null), CAPTURE_TIMEOUT_MS);
        try {
            Bundle options = BroadcastOptions.makeBasic().setShareIdentityEnabled(true).toBundle();
            sendOrderedBroadcast(new Intent(WorkspaceWindowProtocol.CAPTURE_TILE_TASK)
                            .setPackage("android"), null, options, new BroadcastReceiver() {
                        @Override public void onReceive(Context context, Intent intent) {
                            finishClick(click, getResultCode() == Activity.RESULT_OK
                                    ? getResultExtras(false) : null);
                        }
                    }, main, Activity.RESULT_CANCELED, null, null);
        } catch (RuntimeException unavailable) {
            Log.w("VanStep", "Tile foreground capture unavailable", unavailable);
            finishClick(click, null);
        }
    }

    @SuppressWarnings("deprecation")
    private void finishClick(long click, Bundle identity) {
        if (click != clickGeneration) return;
        ++clickGeneration; // A late result must not launch after the timeout fallback.
        if (isLocked()) return;
        Intent launch = WorkspaceActivation.isEnabled(this) && identity != null
                ? WorkspaceLaunch.createTileIntent(identity) : null;
        if (launch == null) {
            launch = new Intent(this, HomeRedirectActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(
                    this, 0, launch, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_CANCEL_CURRENT
                            | PendingIntent.FLAG_ONE_SHOT));
        } else {
            startActivityAndCollapse(launch);
        }
    }
}
