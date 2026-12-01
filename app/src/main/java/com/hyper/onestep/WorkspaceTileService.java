package com.hyper.onestep;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

public final class WorkspaceTileService extends TileService {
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

    @SuppressWarnings("deprecation")
    private void openWorkspace() {
        Intent launch = new Intent(this, HomeRedirectActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(
                    this, 0, launch, PendingIntent.FLAG_IMMUTABLE));
        } else {
            startActivityAndCollapse(launch);
        }
    }
}
