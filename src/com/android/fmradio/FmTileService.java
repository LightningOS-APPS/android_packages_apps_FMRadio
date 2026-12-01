/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.fmradio;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.text.TextUtils;

/**
 * LightningOS: Quick Settings tile. Shows the station that's on and turns the radio off;
 * when the radio is off, tapping it opens the app on the last station and turns it on
 * (Android won't let a tile start the radio in the background).
 */
public class FmTileService extends TileService {

    /** Asks the system to refresh the tile; safe to call from anywhere. */
    public static void refresh(Context context) {
        try {
            requestListeningState(context, new ComponentName(context, FmTileService.class));
        } catch (Exception ignored) {
            // the tile isn't added, or this isn't allowed right now
        }
    }

    @Override
    public void onStartListening() {
        updateTile();
    }

    @Override
    public void onClick() {
        if (FmService.isPoweredUp()) {
            startService(new Intent("fmradio.turnoff").setClass(this, FmService.class));
            // the service refreshes the tile once the radio is off
            return;
        }
        final Intent open = new Intent(this, FmMainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(FmMainActivity.EXTRA_TUNE, FmStation.getCurrentStation(this));
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        } else {
            startActivityAndCollapse(open);
        }
    }

    private void updateTile() {
        final Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        final boolean on = FmService.isPoweredUp();
        final int station = FmStation.getCurrentStation(this);
        final String name = FmStation.getStationName(this, station);
        final String freq = getString(R.string.fm_station_freq, FmUtils.formatStation(station));
        tile.setIcon(Icon.createWithResource(this, R.drawable.ic_fm_radio));
        tile.setLabel(getString(R.string.app_name));
        tile.setSubtitle(on ? (TextUtils.isEmpty(name) ? freq : name)
                : getString(R.string.fm_widget_off));
        tile.setContentDescription(getString(R.string.app_name) + ", "
                + (TextUtils.isEmpty(name) ? freq : name));
        tile.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.updateTile();
    }
}
