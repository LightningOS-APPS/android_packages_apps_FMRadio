/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.fmradio;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.text.InputType;
import android.text.TextUtils;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import com.android.fmradio.FmStation.Station;

import java.util.ArrayList;
import java.util.List;

/** LightningOS: renaming stations and small station-list helpers shared by the screens. */
public final class StationEditor {

    private StationEditor() {
    }

    /** Shows the rename dialog; {@code done} runs after the name changes. */
    public static void rename(final Activity activity, final int station, final Runnable done) {
        final Context c = activity.getApplicationContext();
        final String current = FmStation.getStationName(c, station);
        final EditText edit = new EditText(activity);
        edit.setHint(R.string.fm_rename_hint);
        edit.setSingleLine(true);
        edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        if (!TextUtils.isEmpty(current)) {
            edit.setText(current);
            edit.setSelection(current.length());
        }
        final int pad = (int) (24 * activity.getResources().getDisplayMetrics().density);
        final FrameLayout box = new FrameLayout(activity);
        box.setPadding(pad, pad / 3, pad, 0);
        box.addView(edit);

        final AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(activity.getString(R.string.fm_rename_title,
                        FmUtils.formatStation(station)))
                .setView(box)
                .setPositiveButton(R.string.save, (d, w) -> {
                    final String name = edit.getText().toString().trim();
                    if (name.isEmpty()) {
                        return;
                    }
                    setName(c, station, name);
                    Toast.makeText(c, R.string.fm_renamed, Toast.LENGTH_SHORT).show();
                    if (done != null) {
                        done.run();
                    }
                })
                .setNeutralButton(R.string.fm_rename_reset, (d, w) -> {
                    setName(c, station, null);
                    if (done != null) {
                        done.run();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        dialog.getWindow().setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        dialog.show();
        edit.requestFocus();
    }

    /** Saves a user name for the station; null goes back to the broadcast (RDS) name. */
    public static void setName(Context c, int station, String name) {
        final ContentValues values = new ContentValues(2);
        if (name == null) {
            values.putNull(Station.STATION_NAME);
        } else {
            values.put(Station.STATION_NAME, name);
        }
        if (FmStation.isStationExist(c, station)) {
            FmStation.updateStationToDb(c, station, values);
        } else {
            values.put(Station.FREQUENCY, station);
            FmStation.insertStationToDb(c, values);
        }
        FmWidget.updateAll(c);
        FmTileService.refresh(c);
    }

    /** Favourite stations, or every station when there are no favourites, in order. */
    public static List<Integer> savedStations(Context c, boolean favoritesOnly) {
        final List<Integer> out = new ArrayList<>();
        Cursor cursor = null;
        try {
            cursor = c.getContentResolver().query(Station.CONTENT_URI,
                    new String[] { Station.FREQUENCY },
                    favoritesOnly ? Station.IS_FAVORITE + "=1" : null, null,
                    Station.FREQUENCY);
            while (cursor != null && cursor.moveToNext()) {
                out.add(cursor.getInt(0));
            }
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return out;
    }

    /** The next (or previous) saved station after {@code station}, wrapping round. */
    public static int neighbour(Context c, int station, boolean next) {
        List<Integer> list = savedStations(c, true);
        if (list.isEmpty()) {
            list = savedStations(c, false);
        }
        if (list.isEmpty()) {
            return -1;
        }
        if (next) {
            for (int s : list) {
                if (s > station) {
                    return s;
                }
            }
            return list.get(0);
        }
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i) < station) {
                return list.get(i);
            }
        }
        return list.get(list.size() - 1);
    }
}
