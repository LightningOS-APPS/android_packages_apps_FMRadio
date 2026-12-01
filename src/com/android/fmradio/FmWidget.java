/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.fmradio;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.text.TextUtils;
import android.view.View;
import android.widget.RemoteViews;

import com.android.fmradio.FmStation.Station;

import java.util.ArrayList;
import java.util.List;

/**
 * LightningOS: home screen widget with the station logo, a play pill and the first four
 * favourites, styled like the AudioFX widget. While the radio plays the buttons talk to
 * the radio directly; otherwise they open the app, which turns the radio on.
 */
public class FmWidget extends AppWidgetProvider {

    private static final int[] FAV_IDS = {
            R.id.widget_fav_1, R.id.widget_fav_2, R.id.widget_fav_3, R.id.widget_fav_4
    };

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        updateAll(context);
    }

    private static PendingIntent openApp(Context c, int code, int station) {
        Intent i = new Intent(c, FmMainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (station > 0) {
            i.putExtra(FmMainActivity.EXTRA_TUNE, station);
        }
        return PendingIntent.getActivity(c, code, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent service(Context c, int code, Intent i) {
        return PendingIntent.getService(c, code, i.setClass(c, FmService.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static List<int[]> favorites(Context c) {
        final List<int[]> out = new ArrayList<>();
        Cursor cursor = null;
        try {
            cursor = c.getContentResolver().query(Station.CONTENT_URI,
                    new String[] { Station.FREQUENCY }, Station.IS_FAVORITE + "=1", null,
                    Station.FREQUENCY);
            while (cursor != null && cursor.moveToNext() && out.size() < FAV_IDS.length) {
                out.add(new int[] { cursor.getInt(0) });
            }
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return out;
    }

    /** Redraws every placed widget; safe to call from anywhere. */
    public static void updateAll(Context context) {
        try {
            final AppWidgetManager manager = AppWidgetManager.getInstance(context);
            final int[] ids = manager.getAppWidgetIds(new ComponentName(context, FmWidget.class));
            if (ids == null || ids.length == 0) {
                return;
            }
            final boolean on = FmService.isPoweredUp();
            final int station = FmStation.getCurrentStation(context);
            final String name = FmStation.getStationName(context, station);
            final String freq = context.getString(R.string.fm_station_freq,
                    FmUtils.formatStation(station));

            final RemoteViews v = new RemoteViews(context.getPackageName(), R.layout.widget_fm);
            final int logoPx = (int) (56 * context.getResources().getDisplayMetrics().density);
            v.setImageViewBitmap(R.id.widget_logo,
                    StationLogo.bitmap(context, name, station, on, logoPx, true));
            v.setTextViewText(R.id.widget_name, TextUtils.isEmpty(name) ? freq : name);
            v.setTextViewText(R.id.widget_status, (TextUtils.isEmpty(name) ? "" : freq + " · ")
                    + context.getString(on ? R.string.fm_status_playing : R.string.fm_status_off));
            v.setImageViewResource(R.id.widget_play, on ? R.drawable.ic_fm_pause
                    : R.drawable.ic_fm_play);
            v.setContentDescription(R.id.widget_play,
                    context.getString(on ? R.string.fm_pause : R.string.fm_play));
            v.setOnClickPendingIntent(R.id.widget_play, on
                    ? service(context, 1, new Intent("fmradio.turnoff"))
                    : openApp(context, 1, station));
            v.setOnClickPendingIntent(R.id.widget_title, openApp(context, 2, 0));

            final List<int[]> favs = favorites(context);
            v.setViewVisibility(R.id.widget_favorites, favs.isEmpty() ? View.GONE : View.VISIBLE);
            v.setViewVisibility(R.id.widget_empty, favs.isEmpty() ? View.VISIBLE : View.GONE);
            v.setOnClickPendingIntent(R.id.widget_empty, openApp(context, 3, 0));
            for (int i = 0; i < FAV_IDS.length; i++) {
                if (i >= favs.size()) {
                    v.setViewVisibility(FAV_IDS[i], View.INVISIBLE);
                    continue;
                }
                final int s = favs.get(i)[0];
                final boolean sel = on && s == station;
                final String favName = FmStation.getStationName(context, s);
                v.setViewVisibility(FAV_IDS[i], View.VISIBLE);
                v.setTextViewText(FAV_IDS[i], TextUtils.isEmpty(favName)
                        ? FmUtils.formatStation(s) : favName);
                v.setInt(FAV_IDS[i], "setBackgroundResource",
                        sel ? R.drawable.widget_pill_on : R.drawable.widget_pill_off);
                v.setTextColor(FAV_IDS[i], context.getColor(
                        sel ? R.color.fm_on_primary : R.color.fm_on_surface));
                v.setOnClickPendingIntent(FAV_IDS[i], on
                        ? service(context, 10 + i,
                                new Intent(FmService.FM_TUNE).putExtra(FmService.EXTRA_STATION, s))
                        : openApp(context, 10 + i, s));
            }
            manager.updateAppWidget(ids, v);
        } catch (Exception e) {
            // never let a widget refresh break the caller
        }
    }
}
