/*
 * Copyright (C) 2014 The Android Open Source Project
 * SPDX-FileCopyrightText: LightningOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.fmradio;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.text.TextUtils;
import android.util.Log;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import com.android.fmradio.FmStation.Station;
import com.android.fmradio.views.BlobView;
import com.android.fmradio.views.FmSnackBar;
import com.android.fmradio.views.TuningDial;

import java.util.ArrayList;
import java.util.List;

/**
 * Main FM screen.
 *
 * LightningOS: rebuilt as a Material 3 Expressive "now playing" screen: the frequency in a
 * turning cookie shape, the station logo and name (tap to rename), a drag-to-tune dial,
 * seek and saved-station buttons, Save / Speaker / Record chips and a favourites row.
 * The service handling is unchanged from AOSP.
 */
public class FmMainActivity extends Activity {
    private static final String TAG = "FmMainActivity";

    /** Station to tune to when opened from the widget. */
    public static final String EXTRA_TUNE = "com.android.fmradio.extra.TUNE";

    // Request code
    private static final int REQUEST_CODE_FAVORITE = 1;
    public static final int REQUEST_CODE_RECORDING = 2;
    private static final int PERMISSION_REQUEST_POWER_ON = 100;

    // Extra for result of request REQUEST_CODE_RECORDING
    public static final String EXTRA_RESULT_STRING = "result_string";

    private static final int MENU_STATIONS = 1;
    private static final int MENU_RECORDINGS = 2;
    private static final int MENU_RENAME = 3;
    private static final int MENU_WHATS_NEW = 4;

    private static final int[] SLEEP_MINUTES = { 0, 15, 30, 45, 60, 90 };

    // Views
    private View mMainView;
    private View mNoAntennaView;
    private TextView mStatus;
    private TextView mTextStationValue;
    private TextView mTextStationName;
    private TextView mTextRds;
    private ImageView mLogo;
    private BlobView mBlob;
    private TuningDial mDial;
    private ImageButton mButtonPlay;
    private ImageButton mButtonSeekDown;
    private ImageButton mButtonSeekUp;
    private ImageButton mButtonPrevSaved;
    private ImageButton mButtonNextSaved;
    private TextView mChipFavorite;
    private TextView mChipSpeaker;
    private TextView mChipRecord;
    private ImageButton mButtonSleep;
    private TextView mSleepState;
    private LinearLayout mFavoritesRow;

    // State
    private boolean mIsServiceStarted = false;
    private boolean mIsServiceBinded = false;
    private boolean mIsTune = false;
    private boolean mIsDisablePowerMenu = false;
    private boolean mIsActivityForeground = true;
    private boolean mControlsEnabled = false;
    private int mCurrentStation = FmUtils.DEFAULT_STATION;
    private int mPendingTune = 0;

    private FmService mService = null;
    private Context mContext = null;
    private Toast mToast = null;
    private AudioManager mAudioManager = null;

    private final Handler mUiHandler = new Handler(Looper.getMainLooper());
    private final Runnable mSleepTicker = new Runnable() {
        @Override
        public void run() {
            refreshSleepState();
            mUiHandler.postDelayed(this, 20_000);
        }
    };

    private FmListener mFmRadioListener = new FmListener() {
        @Override
        public void onCallBack(Bundle bundle) {
            int flag = bundle.getInt(FmListener.CALLBACK_FLAG);
            if (flag == FmListener.MSGID_FM_EXIT) {
                mHandler.removeCallbacksAndMessages(null);
            }
            // remove tag message first, avoid too many same messages in queue.
            Message msg = mHandler.obtainMessage(flag);
            msg.setData(bundle);
            mHandler.removeMessages(flag);
            mHandler.sendMessage(msg);
        }
    };

    private Handler mHandler = new Handler(Looper.getMainLooper()) {
        @Override
        public void handleMessage(Message msg) {
            Bundle bundle;
            switch (msg.what) {
                case FmListener.MSGID_POWERUP_FINISHED: {
                    bundle = msg.getData();
                    boolean isPowerup = (mService.getPowerStatus() == FmService.POWER_UP);
                    mCurrentStation = bundle.getInt(FmListener.KEY_TUNE_TO_STATION);
                    refreshStationUI(mCurrentStation);
                    if (!isPowerup) {
                        showToast(getString(R.string.not_available));
                    }
                    refreshControls(isPowerup);
                    break;
                }
                case FmListener.MSGID_SWITCH_ANTENNA: {
                    bundle = msg.getData();
                    boolean hasAntenna = bundle.getBoolean(FmListener.KEY_IS_SWITCH_ANTENNA)
                            || FmUtils.hasBuiltInFmAntennaSupport() || FmTuner.DEMO;
                    if (!hasAntenna) {
                        refreshSpeaker(false);
                    }
                    showAntennaState(hasAntenna);
                    break;
                }
                case FmListener.MSGID_POWERDOWN_FINISHED:
                    refreshControls(false);
                    break;
                case FmListener.MSGID_TUNE_FINISHED: {
                    bundle = msg.getData();
                    boolean isTune = bundle.getBoolean(FmListener.KEY_IS_TUNE);
                    boolean isPowerUp = (mService.getPowerStatus() == FmService.POWER_UP);
                    // tune finished, should make power enable
                    mIsDisablePowerMenu = false;
                    float frequency = bundle.getFloat(FmListener.KEY_TUNE_TO_STATION);
                    mCurrentStation = FmUtils.computeStation(frequency);
                    refreshStationUI(mCurrentStation);
                    refreshControls(isPowerUp);
                    break;
                }
                case FmListener.MSGID_FM_EXIT:
                    finish();
                    break;
                case FmListener.LISTEN_RDSSTATION_CHANGED:
                    bundle = msg.getData();
                    refreshStationUI(bundle.getInt(FmListener.KEY_RDS_STATION));
                    break;
                case FmListener.LISTEN_PS_CHANGED:
                    refreshStationUI(mCurrentStation);
                    break;
                case FmListener.LISTEN_RT_CHANGED:
                    bundle = msg.getData();
                    setRadioText(bundle.getString(FmListener.KEY_RT_INFO));
                    break;
                case FmListener.LISTEN_SPEAKER_MODE_CHANGED:
                    bundle = msg.getData();
                    refreshSpeaker(bundle.getBoolean(FmListener.KEY_IS_SPEAKER_MODE));
                    break;
                case FmListener.LISTEN_RECORDSTATE_CHANGED:
                    if (mService != null) {
                        mService.updatePlayingNotification();
                    }
                    break;
                default:
                    break;
            }
        }
    };

    private final ServiceConnection mServiceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName className, IBinder service) {
            mService = ((FmService.ServiceBinder) service).getService();
            if (null == mService) {
                Log.e(TAG, "onServiceConnected, mService is null");
                finish();
                return;
            }
            mService.registerFmRadioListener(mFmRadioListener);
            mService.setFmMainActivityForeground(mIsActivityForeground);
            if (FmRecorder.STATE_RECORDING != mService.getRecorderState()) {
                mService.removeNotification();
            }
            if (!mService.isServiceInited()) {
                if (mPendingTune > 0) {
                    mCurrentStation = mPendingTune;
                    mPendingTune = 0;
                }
                mService.initService(mCurrentStation);
                powerUpFm();
            } else if (mService.isDeviceOpen()) {
                // tune to station during changing language, we need to tune
                // again when service bind success
                if (mIsTune) {
                    tuneStation(mCurrentStation);
                    mIsTune = false;
                }
                updateCurrentStation();
                updateMenuStatus();
                handlePendingTune();
            } else {
                // Normal case will not come here; need to exit FM for this case
                exitService();
                finish();
            }
            refreshSleepState();
        }

        @Override
        public void onServiceDisconnected(ComponentName className) {
        }
    };

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        CrashActivity.install(this);
        // Bind the activity to FM audio stream.
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        setContentView(R.layout.lightning_main);
        mContext = getApplicationContext();
        mAudioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);

        mMainView = findViewById(R.id.fm_main);
        mNoAntennaView = findViewById(R.id.fm_no_antenna);
        mStatus = findViewById(R.id.fm_status);
        mTextStationValue = findViewById(R.id.station_value);
        mTextStationName = findViewById(R.id.station_name);
        mTextRds = findViewById(R.id.station_rds);
        mLogo = findViewById(R.id.fm_logo);
        mBlob = findViewById(R.id.fm_blob);
        mDial = findViewById(R.id.fm_dial);
        mButtonPlay = findViewById(R.id.play_button);
        mButtonSeekDown = findViewById(R.id.button_prevstation);
        mButtonSeekUp = findViewById(R.id.button_nextstation);
        mButtonPrevSaved = findViewById(R.id.fm_btn_prev_saved);
        mButtonNextSaved = findViewById(R.id.fm_btn_next_saved);
        mChipFavorite = findViewById(R.id.button_add_to_favorite);
        mChipSpeaker = findViewById(R.id.fm_chip_speaker);
        mChipRecord = findViewById(R.id.fm_chip_record);
        mButtonSleep = findViewById(R.id.fm_btn_sleep);
        mSleepState = findViewById(R.id.fm_sleep_state);
        mFavoritesRow = findViewById(R.id.fm_favorites_row);

        mButtonPlay.setOnClickListener(v -> {
            if (mService == null) {
                return;
            }
            v.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
            if (mService.getPowerStatus() == FmService.POWER_UP) {
                powerDownFm();
            } else {
                powerUpFm();
            }
        });
        mButtonSeekDown.setOnClickListener(v -> seekStation(mCurrentStation, false));
        mButtonSeekUp.setOnClickListener(v -> seekStation(mCurrentStation, true));
        mButtonPrevSaved.setOnClickListener(v -> jumpSaved(false));
        mButtonNextSaved.setOnClickListener(v -> jumpSaved(true));
        mChipFavorite.setOnClickListener(v -> updateFavoriteStation());
        mChipSpeaker.setOnClickListener(v -> {
            if (mService != null) {
                setSpeakerPhoneOn(!mService.isSpeakerUsed());
            }
        });
        mChipRecord.setOnClickListener(v -> {
            Intent recordIntent = new Intent(this, FmRecordActivity.class);
            recordIntent.putExtra(FmStation.CURRENT_STATION, mCurrentStation);
            startActivityForResult(recordIntent, REQUEST_CODE_RECORDING);
        });
        mButtonSleep.setOnClickListener(v -> showSleepDialog());
        findViewById(R.id.fm_btn_more).setOnClickListener(this::showMoreMenu);
        findViewById(R.id.fm_name_row).setOnClickListener(
                v -> StationEditor.rename(this, mCurrentStation, this::onStationsChanged));
        mDial.setOnTuneListener(station -> {
            if (station == mCurrentStation) {
                return;
            }
            if (mService != null && mService.getPowerStatus() == FmService.POWER_UP) {
                tuneStation(station);
            } else {
                mCurrentStation = station;
                FmStation.setCurrentStation(mContext, station);
                refreshStationUI(station);
            }
        });

        mCurrentStation = FmStation.getCurrentStation(mContext);
        readTuneExtra(getIntent());
        refreshStationUI(mCurrentStation);
        refreshControls(false);
        if (savedInstanceState == null) {
            ChangelogActivity.showIfUpdated(this);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        readTuneExtra(intent);
        if (mService != null) {
            handlePendingTune();
        }
    }

    private void readTuneExtra(Intent intent) {
        final int station = intent == null ? 0 : intent.getIntExtra(EXTRA_TUNE, 0);
        if (FmUtils.isValidStation(station)) {
            mPendingTune = station;
            intent.removeExtra(EXTRA_TUNE);
        }
    }

    /** Widget asked for a station: tune to it, turning the radio on if needed. */
    private void handlePendingTune() {
        if (mPendingTune <= 0 || mService == null) {
            return;
        }
        final int station = mPendingTune;
        mPendingTune = 0;
        if (mService.getPowerStatus() == FmService.POWER_UP) {
            if (station != mCurrentStation) {
                tuneStation(station);
            }
        } else if (mService.getPowerStatus() == FmService.POWER_DOWN) {
            mCurrentStation = station;
            FmStation.setCurrentStation(mContext, station);
            refreshStationUI(station);
            powerUpFm();
        }
    }

    // ---- favourites, renaming, saved stations ----

    private void updateFavoriteStation() {
        if (FmStation.isFavoriteStation(mContext, mCurrentStation)) {
            FmStation.removeFromFavorite(mContext, mCurrentStation);
        } else {
            if (FmStation.isStationExist(mContext, mCurrentStation)) {
                FmStation.addToFavorite(mContext, mCurrentStation);
            } else {
                ContentValues values = new ContentValues(2);
                values.put(Station.FREQUENCY, mCurrentStation);
                values.put(Station.IS_FAVORITE, true);
                FmStation.insertStationToDb(mContext, values);
            }
            mChipFavorite.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
        }
        onStationsChanged();
    }

    private void onStationsChanged() {
        refreshStationUI(mCurrentStation);
        FmWidget.updateAll(mContext);
        if (mService != null) {
            mService.updatePlayingNotification();
        }
    }

    private void jumpSaved(boolean next) {
        final int target = StationEditor.neighbour(mContext, mCurrentStation, next);
        if (target < 0) {
            showToast(getString(R.string.fm_no_saved));
            return;
        }
        playStation(target);
    }

    private void playStation(int station) {
        if (mService == null) {
            return;
        }
        if (mService.getPowerStatus() == FmService.POWER_UP) {
            if (station != mCurrentStation) {
                tuneStation(station);
            }
        } else if (mService.getPowerStatus() == FmService.POWER_DOWN) {
            mCurrentStation = station;
            FmStation.setCurrentStation(mContext, station);
            refreshStationUI(station);
            powerUpFm();
        }
    }

    private void refreshFavoritesRow() {
        mFavoritesRow.removeAllViews();
        final LayoutInflater inflater = LayoutInflater.from(this);
        final boolean on = mService != null && mService.getPowerStatus() == FmService.POWER_UP;
        final List<Integer> favorites = StationEditor.savedStations(mContext, true);
        for (final int station : favorites) {
            final View tile = inflater.inflate(R.layout.lightning_favorite_tile, mFavoritesRow,
                    false);
            final String name = FmStation.getStationName(mContext, station);
            final boolean current = station == mCurrentStation;
            ((ImageView) tile.findViewById(R.id.fm_tile_logo)).setImageDrawable(
                    StationLogo.drawable(this, name, station, current && on));
            final TextView label = tile.findViewById(R.id.fm_tile_label);
            label.setText(FmUtils.formatStation(station));
            label.setTextColor(getColor(current ? R.color.fm_primary
                    : R.color.fm_on_surface_variant));
            tile.setContentDescription(TextUtils.isEmpty(name)
                    ? FmUtils.formatStation(station) : name);
            tile.setOnClickListener(v -> playStation(station));
            tile.setOnLongClickListener(v -> {
                showFavoriteMenu(v, station);
                return true;
            });
            mFavoritesRow.addView(tile);
        }

        // "+" tile opens the station list
        final View add = inflater.inflate(R.layout.lightning_favorite_tile, mFavoritesRow, false);
        final ImageView addIcon = add.findViewById(R.id.fm_tile_logo);
        addIcon.setBackgroundResource(R.drawable.fm_tile_add);
        addIcon.setImageResource(R.drawable.ic_fm_add);
        addIcon.setImageTintList(getColorStateList(R.color.fm_on_surface_variant));
        final int pad = (int) (16 * getResources().getDisplayMetrics().density);
        addIcon.setPadding(pad, pad, pad, pad);
        ((TextView) add.findViewById(R.id.fm_tile_label)).setText(
                favorites.isEmpty() ? R.string.fm_chip_save : R.string.fm_menu_stations);
        add.setContentDescription(getString(R.string.fm_add_favorite));
        add.setOnClickListener(v -> enterStationList());
        mFavoritesRow.addView(add);
    }

    private void showFavoriteMenu(View anchor, final int station) {
        final PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 1, 0, R.string.fm_menu_rename);
        menu.getMenu().add(0, 2, 1, R.string.fm_menu_remove_favorite);
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) {
                StationEditor.rename(this, station, this::onStationsChanged);
            } else {
                FmStation.removeFromFavorite(mContext, station);
                onStationsChanged();
            }
            return true;
        });
        menu.show();
    }

    private void showMoreMenu(View anchor) {
        final PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, MENU_STATIONS, 0, R.string.fm_menu_stations);
        menu.getMenu().add(0, MENU_RECORDINGS, 1, R.string.fm_menu_recordings);
        menu.getMenu().add(0, MENU_RENAME, 2, R.string.fm_menu_rename);
        menu.getMenu().add(0, MENU_WHATS_NEW, 3, R.string.whats_new);
        menu.getMenu().findItem(MENU_STATIONS).setEnabled(mControlsEnabled);
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case MENU_STATIONS:
                    enterStationList();
                    break;
                case MENU_RECORDINGS:
                    startActivity(new Intent(this, RecordingsActivity.class));
                    break;
                case MENU_RENAME:
                    StationEditor.rename(this, mCurrentStation, this::onStationsChanged);
                    break;
                case MENU_WHATS_NEW:
                    startActivity(new Intent(this, ChangelogActivity.class));
                    break;
                default:
                    break;
            }
            return true;
        });
        menu.show();
    }

    // ---- sleep timer ----

    private void showSleepDialog() {
        if (mService == null) {
            return;
        }
        final String[] labels = new String[SLEEP_MINUTES.length];
        for (int i = 0; i < SLEEP_MINUTES.length; i++) {
            final int m = SLEEP_MINUTES[i];
            labels[i] = m == 0 ? getString(R.string.fm_sleep_off)
                    : m == 60 ? getString(R.string.fm_sleep_hour)
                    : m == 90 ? getString(R.string.fm_sleep_90)
                    : getString(R.string.fm_sleep_minutes, m);
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.fm_sleep_title)
                .setItems(labels, (d, which) -> {
                    final int minutes = SLEEP_MINUTES[which];
                    mService.setSleepTimer(minutes);
                    showToast(minutes == 0 ? getString(R.string.fm_sleep_cancelled)
                            : getString(R.string.fm_sleep_set, minutes));
                    refreshSleepState();
                })
                .show();
    }

    private void refreshSleepState() {
        final int left = mService == null ? 0 : mService.getSleepMinutesLeft();
        if (left > 0) {
            mSleepState.setVisibility(View.VISIBLE);
            mSleepState.setText(getString(R.string.fm_sleep_left, left));
            mButtonSleep.setImageTintList(getColorStateList(R.color.fm_primary));
        } else {
            mSleepState.setVisibility(View.GONE);
            mButtonSleep.setImageTintList(getColorStateList(R.color.fm_on_surface_variant));
        }
    }

    // ---- UI refresh ----

    private void refreshStationUI(int station) {
        final boolean changed = !mTextStationValue.getText().toString()
                .equals(FmUtils.formatStation(station));
        mTextStationValue.setText(FmUtils.formatStation(station));
        if (changed) {
            mBlob.bounce();
        }
        mDial.setStation(station);

        final boolean favorite = FmStation.isFavoriteStation(mContext, station);
        mChipFavorite.setSelected(favorite);
        mChipFavorite.setText(favorite ? R.string.fm_chip_saved : R.string.fm_chip_save);
        mChipFavorite.setCompoundDrawablesRelativeWithIntrinsicBounds(
                favorite ? R.drawable.ic_fm_star : R.drawable.ic_fm_star_border, 0, 0, 0);

        String stationName = "";
        String radioText = "";
        ContentResolver resolver = mContext.getContentResolver();
        Cursor cursor = null;
        try {
            cursor = resolver.query(Station.CONTENT_URI, FmStation.COLUMNS,
                    Station.FREQUENCY + "=?", new String[] { String.valueOf(station) }, null);
            if (cursor != null && cursor.moveToFirst()) {
                stationName = cursor.getString(cursor.getColumnIndex(Station.STATION_NAME));
                if (TextUtils.isEmpty(stationName)) {
                    stationName = cursor.getString(
                            cursor.getColumnIndex(Station.PROGRAM_SERVICE));
                }
                radioText = cursor.getString(cursor.getColumnIndex(Station.RADIO_TEXT));
            }
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }

        if (TextUtils.isEmpty(stationName)) {
            mTextStationName.setText(R.string.fm_name_station);
            mTextStationName.setTextColor(getColor(R.color.fm_on_surface_variant));
            mTextStationName.setTextSize(16);
            mLogo.setVisibility(View.GONE);
        } else {
            mTextStationName.setText(stationName);
            mTextStationName.setTextColor(getColor(R.color.fm_on_surface));
            mTextStationName.setTextSize(22);
            mLogo.setVisibility(View.VISIBLE);
            mLogo.setImageDrawable(StationLogo.drawable(this, stationName, station, false));
        }
        setRadioText(radioText);
        refreshFavoritesRow();
    }

    private void setRadioText(String text) {
        mTextRds.setText(text);
        mTextRds.setVisibility(TextUtils.isEmpty(text) ? View.GONE : View.VISIBLE);
        mTextRds.setSelected(true); // marquee
    }

    /** Enables the controls and shows the play state. */
    private void refreshControls(boolean enabled) {
        mControlsEnabled = enabled;
        final boolean isPowerUp = mService != null
                && mService.getPowerStatus() == FmService.POWER_UP;
        final boolean busy = mService != null
                && (mService.isSeeking() || mService.getPowerStatus() == FmService.DURING_POWER_UP);

        mButtonSeekDown.setEnabled(enabled);
        mButtonSeekUp.setEnabled(enabled);
        mButtonPrevSaved.setEnabled(enabled || !isPowerUp);
        mButtonNextSaved.setEnabled(enabled || !isPowerUp);
        mChipFavorite.setEnabled(true);
        mChipRecord.setEnabled(enabled && isPowerUp);
        mChipSpeaker.setEnabled(enabled && mService != null
                && !mService.isBluetoothHeadsetInUse());
        mDial.setEnabled(!busy);
        mButtonSeekDown.setAlpha(enabled ? 1f : 0.38f);
        mButtonSeekUp.setAlpha(enabled ? 1f : 0.38f);

        mButtonPlay.setEnabled(mService != null && !busy
                && (isPowerUp || !mIsDisablePowerMenu));
        mButtonPlay.setImageResource(isPowerUp ? R.drawable.ic_fm_pause : R.drawable.ic_fm_play);
        mButtonPlay.setContentDescription(getString(isPowerUp ? R.string.fm_pause
                : R.string.fm_play));
        mBlob.setSpinning(isPowerUp);

        int statusText = isPowerUp ? R.string.fm_status_playing : R.string.fm_status_off;
        if (busy) {
            statusText = R.string.fm_status_tuning;
        }
        String status = getString(statusText);
        if (FmTuner.DEMO) {
            status = status + " · " + getString(R.string.fm_status_demo);
        }
        mStatus.setText(status);
        mStatus.setCompoundDrawablesRelativeWithIntrinsicBounds(
                isPowerUp ? R.drawable.ic_fm_wave : 0, 0, 0, 0);

        if (mService != null) {
            refreshSpeaker(mService.isSpeakerUsed());
        }
        refreshFavoritesRow();
    }

    private void refreshSpeaker(boolean isSpeaker) {
        mChipSpeaker.setSelected(isSpeaker);
        mChipSpeaker.setText(isSpeaker ? R.string.fm_chip_speaker : R.string.fm_chip_headphones);
        mChipSpeaker.setCompoundDrawablesRelativeWithIntrinsicBounds(
                isSpeaker ? R.drawable.ic_fm_speaker : R.drawable.ic_fm_headset, 0, 0, 0);
    }

    private void showAntennaState(boolean hasAntenna) {
        mMainView.setVisibility(hasAntenna ? View.VISIBLE : View.GONE);
        mNoAntennaView.setVisibility(hasAntenna ? View.GONE : View.VISIBLE);
    }

    // ---- lifecycle ----

    @Override
    public void onStart() {
        super.onStart();
        showAntennaState(isAntennaAvailable());
        if (null == startService(new Intent(FmMainActivity.this, FmService.class))) {
            Log.e(TAG, "onStart, cannot start FM service");
            return;
        }
        mIsServiceStarted = true;
        mIsServiceBinded = bindService(new Intent(FmMainActivity.this, FmService.class),
                mServiceConnection, Context.BIND_AUTO_CREATE);
        if (!mIsServiceBinded) {
            Log.e(TAG, "onStart, cannot bind FM service");
            finish();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        mIsActivityForeground = true;
        mUiHandler.post(mSleepTicker);
        if (null == mService) {
            return;
        }
        mService.setFmMainActivityForeground(mIsActivityForeground);
        if (FmRecorder.STATE_RECORDING != mService.getRecorderState()) {
            mService.removeNotification();
        }
        updateMenuStatus();
        refreshStationUI(mCurrentStation);
    }

    @Override
    public void onPause() {
        mIsActivityForeground = false;
        mUiHandler.removeCallbacks(mSleepTicker);
        if (null != mService) {
            mService.setFmMainActivityForeground(mIsActivityForeground);
        }
        super.onPause();
    }

    @Override
    public void onStop() {
        if (null != mService) {
            mService.setNotificationClsName(FmMainActivity.class.getName());
            mService.updatePlayingNotification();
        }
        if (mIsServiceBinded) {
            unbindService(mServiceConnection);
            mIsServiceBinded = false;
        }
        mBlob.setSpinning(false);
        super.onStop();
    }

    @Override
    public void onDestroy() {
        mHandler.removeCallbacksAndMessages(null);
        mUiHandler.removeCallbacksAndMessages(null);
        if (mService != null) {
            mService.unregisterFmRadioListener(mFmRadioListener);
        }
        mFmRadioListener = null;
        if (mIsServiceBinded) {
            unbindService(mServiceConnection);
            mIsServiceBinded = false;
        }
        super.onDestroy();
    }

    private boolean isAntennaAvailable() {
        if (FmTuner.DEMO || FmUtils.hasBuiltInFmAntennaSupport()) {
            return true;
        }
        return mAudioManager.isWiredHeadsetOn();
    }

    private void enterStationList() {
        if (mService != null && mService.isActivityForeground()) {
            Intent intent = new Intent();
            intent.setClass(FmMainActivity.this, FmFavoriteActivity.class);
            startActivityForResult(intent, REQUEST_CODE_FAVORITE);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (RESULT_OK == resultCode) {
            if (REQUEST_CODE_RECORDING == requestCode) {
                final Uri playUri = data.getData();
                boolean isSaved = playUri != null;
                String title = data.getStringExtra(EXTRA_RESULT_STRING);
                String action = null;
                FmSnackBar.OnActionTriggerListener listener = null;
                if (isSaved) {
                    action = getString(R.string.toast_listen);
                    listener = () -> startActivity(new Intent(this, RecordingsActivity.class)
                            .putExtra(RecordingsActivity.EXTRA_PATH, playUri.toString()));
                }
                FmSnackBar.make(FmMainActivity.this, title, action, listener,
                        FmSnackBar.DEFAULT_DURATION).show();
            } else if (REQUEST_CODE_FAVORITE == requestCode) {
                int iStation =
                        data.getIntExtra(FmFavoriteActivity.ACTIVITY_RESULT, mCurrentStation);
                mCurrentStation = iStation;
                mIsDisablePowerMenu = true;
                if (null == mService) {
                    mIsTune = true;
                    return;
                }
                if (mService.getPowerStatus() == FmService.POWER_UP) {
                    tuneStation(iStation);
                } else {
                    mIsDisablePowerMenu = false;
                    FmStation.setCurrentStation(mContext, iStation);
                    powerUpFm();
                }
            }
        }
        refreshStationUI(mCurrentStation);
    }

    private void powerUpFm() {
        refreshControls(false);
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] { Manifest.permission.RECORD_AUDIO },
                    PERMISSION_REQUEST_POWER_ON);
            return;
        }
        mService.setRecordingPermission(true);
        mService.powerUpAsync(FmUtils.computeFrequency(mCurrentStation));
    }

    private void powerDownFm() {
        refreshControls(false);
        mService.powerDownAsync();
    }

    private void setSpeakerPhoneOn(boolean isSpeaker) {
        mService.setSpeakerPhoneOn(isSpeaker);
        refreshSpeaker(isSpeaker);
    }

    private void tuneStation(final int station) {
        refreshControls(false);
        mService.tuneStationAsync(FmUtils.computeFrequency(station));
    }

    private void seekStation(final int station, boolean direction) {
        refreshControls(false);
        mStatus.setText(R.string.fm_status_tuning);
        mService.seekStationAsync(FmUtils.computeFrequency(station), direction);
    }

    @Override
    public void onBackPressed() {
        if ((null != mService) && (mService.getPowerStatus() == FmService.POWER_DOWN)) {
            refreshControls(false);
            exitService();
            return;
        }
        super.onBackPressed();
    }

    private void showToast(CharSequence text) {
        if (null == mToast) {
            mToast = Toast.makeText(mContext, text, Toast.LENGTH_SHORT);
        }
        mToast.setText(text);
        mToast.show();
    }

    private void exitService() {
        if (mIsServiceBinded) {
            unbindService(mServiceConnection);
            mIsServiceBinded = false;
        }
        if (mIsServiceStarted) {
            stopService(new Intent(FmMainActivity.this, FmService.class));
            mIsServiceStarted = false;
        }
        finish();
    }

    private void updateCurrentStation() {
        int freq = mService.getFrequency();
        if (FmUtils.isValidStation(freq) && mCurrentStation != freq) {
            mCurrentStation = freq;
            FmStation.setCurrentStation(mContext, mCurrentStation);
            refreshStationUI(mCurrentStation);
        }
    }

    private void updateMenuStatus() {
        int powerStatus = mService.getPowerStatus();
        boolean isPowerUp = (powerStatus == FmService.POWER_UP);
        boolean isDuringPowerup = (powerStatus == FmService.DURING_POWER_UP);
        boolean isSeeking = mService.isSeeking();
        refreshControls(!(isSeeking || isDuringPowerup) && isPowerUp);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
            int[] grantResults) {
        if (permissions.length <= 0 || grantResults.length <= 0) {
            showToast(getString(R.string.missing_required_permission));
            return;
        }
        if (requestCode == PERMISSION_REQUEST_POWER_ON) {
            boolean granted = (grantResults[0] == PackageManager.PERMISSION_GRANTED);
            if (granted) {
                if (mService != null) {
                    mService.setRecordingPermission(true);
                    powerUpFm();
                }
            } else {
                showToast(getString(R.string.missing_required_permission));
                refreshControls(false);
            }
        }
    }
}
