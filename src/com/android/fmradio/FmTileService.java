/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.fmradio;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.drawable.Drawable;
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

    private Icon mCookieIcon;

    /**
     * The tile icon: the wavy cookie shape from the main screen with a radio cut out of it.
     * The system tints tile icons, so the shape is drawn as a mask.
     */
    private Icon cookieIcon() {
        if (mCookieIcon != null) {
            return mCookieIcon;
        }
        final int size = (int) (24 * getResources().getDisplayMetrics().density);
        final Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        final Canvas canvas = new Canvas(bitmap);
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.WHITE);

        final float c = size / 2f;
        final float depth = 0.08f;
        final float base = size / 2f / (1f + depth);
        final Path path = new Path();
        for (int i = 0; i <= 180; i++) {
            final double t = 2 * Math.PI * i / 180;
            final double r = base * (1 + depth * Math.cos(9 * t - Math.PI / 2));
            final float x = (float) (c + r * Math.cos(t));
            final float y = (float) (c + r * Math.sin(t));
            if (i == 0) {
                path.moveTo(x, y);
            } else {
                path.lineTo(x, y);
            }
        }
        path.close();
        canvas.drawPath(path, paint);

        // punch the radio symbol out of the middle
        final Drawable radio = getDrawable(R.drawable.ic_fm_radio);
        if (radio != null) {
            final int glyph = (int) (size * 0.52f);
            final Bitmap mask = Bitmap.createBitmap(glyph, glyph, Bitmap.Config.ARGB_8888);
            radio.setBounds(0, 0, glyph, glyph);
            radio.draw(new Canvas(mask));
            final Paint cut = new Paint(Paint.ANTI_ALIAS_FLAG);
            cut.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
            canvas.drawBitmap(mask, c - glyph / 2f, c - glyph / 2f, cut);
        }
        mCookieIcon = Icon.createWithBitmap(bitmap);
        return mCookieIcon;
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
        tile.setIcon(cookieIcon());
        tile.setLabel(getString(R.string.app_name));
        tile.setSubtitle(on ? (TextUtils.isEmpty(name) ? freq : name)
                : getString(R.string.fm_widget_off));
        tile.setContentDescription(getString(R.string.app_name) + ", "
                + (TextUtils.isEmpty(name) ? freq : name));
        tile.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.updateTile();
    }
}
