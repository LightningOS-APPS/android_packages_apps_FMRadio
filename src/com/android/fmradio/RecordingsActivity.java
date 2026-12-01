/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.fmradio;

import android.app.Activity;
import android.app.AlertDialog;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * LightningOS: the recordings list with a built-in player. Recordings live in
 * Documents/FM Recording. Rename and delete from the ⋮ menu on each row.
 */
public class RecordingsActivity extends Activity {

    /** Optional: path of a recording to start playing straight away. */
    public static final String EXTRA_PATH = "path";

    private static final int MENU_RENAME = 1;
    private static final int MENU_DELETE = 2;

    private final List<File> mFiles = new ArrayList<>();
    private final Map<String, Long> mDurations = new HashMap<>();
    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor();
    private final Handler mHandler = new Handler(Looper.getMainLooper());

    private Adapter mAdapter;
    private View mEmpty;
    private View mPlayer;
    private TextView mPlayerTitle;
    private TextView mPlayerPos;
    private TextView mPlayerLen;
    private ImageButton mPlayerPlay;
    private SeekBar mSeek;
    private boolean mUserSeeking;

    private MediaPlayer mMediaPlayer;
    private File mPlaying;
    private AudioManager mAudioManager;
    private AudioFocusRequest mFocusRequest;

    private final Runnable mTicker = new Runnable() {
        @Override
        public void run() {
            if (mMediaPlayer != null) {
                try {
                    final int pos = mMediaPlayer.getCurrentPosition();
                    if (!mUserSeeking) {
                        mSeek.setProgress(pos);
                    }
                    mPlayerPos.setText(DateUtils.formatElapsedTime(pos / 1000));
                } catch (IllegalStateException ignored) {
                }
            }
            mHandler.postDelayed(this, 250);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        CrashActivity.install(this);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        setContentView(R.layout.lightning_recordings);
        mAudioManager = getSystemService(AudioManager.class);

        ((TextView) findViewById(R.id.fm_title)).setText(R.string.fm_recordings_title);
        findViewById(R.id.fm_back).setOnClickListener(v -> finish());

        mEmpty = findViewById(R.id.fm_recordings_empty);
        mPlayer = findViewById(R.id.fm_player);
        mPlayerTitle = findViewById(R.id.fm_player_title);
        mPlayerPos = findViewById(R.id.fm_player_pos);
        mPlayerLen = findViewById(R.id.fm_player_len);
        mPlayerPlay = findViewById(R.id.fm_player_play);
        mSeek = findViewById(R.id.fm_player_seek);

        mPlayerPlay.setOnClickListener(v -> togglePause());
        mSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                if (fromUser) {
                    mPlayerPos.setText(DateUtils.formatElapsedTime(progress / 1000));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
                mUserSeeking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                mUserSeeking = false;
                if (mMediaPlayer != null) {
                    mMediaPlayer.seekTo(s.getProgress());
                }
            }
        });

        final ListView list = findViewById(R.id.fm_recordings_list);
        mAdapter = new Adapter();
        list.setAdapter(mAdapter);
        list.setOnItemClickListener((p, v, pos, id) -> {
            final File f = mFiles.get(pos);
            if (f.equals(mPlaying)) {
                togglePause();
            } else {
                play(f);
            }
        });

        reload();
        final String path = getIntent().getStringExtra(EXTRA_PATH);
        if (path != null) {
            final String filePath = android.net.Uri.parse(path).getPath();
            final File f = filePath == null ? null : new File(filePath);
            if (f != null && f.exists()) {
                play(f);
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mMediaPlayer != null && mMediaPlayer.isPlaying()) {
            togglePause();
        }
    }

    @Override
    protected void onDestroy() {
        mHandler.removeCallbacksAndMessages(null);
        stopPlayback();
        mExecutor.shutdownNow();
        super.onDestroy();
    }

    static File folder() {
        return new File(FmUtils.getDefaultStoragePath(), FmRecorder.FM_RECORD_FOLDER);
    }

    private void reload() {
        mFiles.clear();
        final File[] files = folder().listFiles(f -> f.isFile() && !f.getName().startsWith("."));
        if (files != null) {
            Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
            mFiles.addAll(Arrays.asList(files));
        }
        mEmpty.setVisibility(mFiles.isEmpty() ? View.VISIBLE : View.GONE);
        mAdapter.notifyDataSetChanged();
        for (final File f : mFiles) {
            if (mDurations.containsKey(f.getPath())) {
                continue;
            }
            mExecutor.execute(() -> {
                long ms = 0;
                final MediaMetadataRetriever r = new MediaMetadataRetriever();
                try {
                    r.setDataSource(f.getPath());
                    final String d = r.extractMetadata(
                            MediaMetadataRetriever.METADATA_KEY_DURATION);
                    ms = d == null ? 0 : Long.parseLong(d);
                } catch (Exception ignored) {
                } finally {
                    try {
                        r.release();
                    } catch (Exception ignored) {
                    }
                }
                final long result = ms;
                mHandler.post(() -> {
                    mDurations.put(f.getPath(), result);
                    mAdapter.notifyDataSetChanged();
                });
            });
        }
    }

    private static String baseName(File f) {
        final String n = f.getName();
        final int dot = n.lastIndexOf('.');
        return dot > 0 ? n.substring(0, dot) : n;
    }

    // ---- playback ----

    private boolean requestFocus() {
        if (mFocusRequest == null) {
            mFocusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build())
                    .setOnAudioFocusChangeListener(change -> {
                        if (change == AudioManager.AUDIOFOCUS_LOSS
                                || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                            if (mMediaPlayer != null && mMediaPlayer.isPlaying()) {
                                togglePause();
                            }
                        }
                    })
                    .build();
        }
        // the radio pauses while a recording plays
        return mAudioManager.requestAudioFocus(mFocusRequest)
                == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }

    private void abandonFocus() {
        if (mFocusRequest != null) {
            mAudioManager.abandonAudioFocusRequest(mFocusRequest);
        }
    }

    private void play(File f) {
        stopPlayback();
        final MediaPlayer mp = new MediaPlayer();
        try {
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            mp.setDataSource(f.getPath());
            mp.prepare();
        } catch (Exception e) {
            mp.release();
            Toast.makeText(this, R.string.fm_recordings_empty_title, Toast.LENGTH_SHORT).show();
            return;
        }
        mMediaPlayer = mp;
        mPlaying = f;
        mp.setOnCompletionListener(p -> {
            mSeek.setProgress(mSeek.getMax());
            mPlayerPlay.setImageResource(R.drawable.ic_fm_play);
            abandonFocus();
            mAdapter.notifyDataSetChanged();
        });
        requestFocus();
        mp.start();

        mPlayer.setVisibility(View.VISIBLE);
        mPlayerTitle.setText(baseName(f));
        mSeek.setMax(Math.max(1, mp.getDuration()));
        mSeek.setProgress(0);
        mPlayerLen.setText(DateUtils.formatElapsedTime(mp.getDuration() / 1000));
        mPlayerPlay.setImageResource(R.drawable.ic_fm_pause);
        mHandler.removeCallbacks(mTicker);
        mHandler.post(mTicker);
        mAdapter.notifyDataSetChanged();
    }

    private void togglePause() {
        if (mMediaPlayer == null) {
            return;
        }
        if (mMediaPlayer.isPlaying()) {
            mMediaPlayer.pause();
            mPlayerPlay.setImageResource(R.drawable.ic_fm_play);
            abandonFocus();
        } else {
            requestFocus();
            mMediaPlayer.start();
            mPlayerPlay.setImageResource(R.drawable.ic_fm_pause);
        }
        mAdapter.notifyDataSetChanged();
    }

    private void stopPlayback() {
        mHandler.removeCallbacks(mTicker);
        if (mMediaPlayer != null) {
            try {
                mMediaPlayer.stop();
            } catch (IllegalStateException ignored) {
            }
            mMediaPlayer.release();
            mMediaPlayer = null;
        }
        mPlaying = null;
        abandonFocus();
        if (mPlayer != null) {
            mPlayer.setVisibility(View.GONE);
        }
    }

    private boolean isPlaying(File f) {
        return f.equals(mPlaying) && mMediaPlayer != null && mMediaPlayer.isPlaying();
    }

    // ---- rename / delete ----

    private void showMenu(View anchor, final File f) {
        final PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, MENU_RENAME, 0, R.string.fm_recording_rename);
        menu.getMenu().add(0, MENU_DELETE, 1, R.string.fm_recording_delete);
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == MENU_RENAME) {
                rename(f);
            } else if (item.getItemId() == MENU_DELETE) {
                delete(f);
            }
            return true;
        });
        menu.show();
    }

    private void rename(final File f) {
        final EditText edit = new EditText(this);
        edit.setSingleLine(true);
        edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        edit.setText(baseName(f));
        edit.selectAll();
        final int pad = (int) (24 * getResources().getDisplayMetrics().density);
        final FrameLayout box = new FrameLayout(this);
        box.setPadding(pad, pad / 3, pad, 0);
        box.addView(edit);
        new AlertDialog.Builder(this)
                .setTitle(R.string.fm_recording_rename)
                .setView(box)
                .setPositiveButton(R.string.save, (d, w) -> {
                    final String name = edit.getText().toString().trim()
                            .replaceAll("[\\\\/:*?\"<>|]", "_");
                    if (name.isEmpty()) {
                        return;
                    }
                    final String n = f.getName();
                    final int dot = n.lastIndexOf('.');
                    final String ext = dot > 0 ? n.substring(dot) : "";
                    final File target = new File(f.getParentFile(), name + ext);
                    if (target.exists()) {
                        Toast.makeText(this, R.string.fm_recording_exists,
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (f.equals(mPlaying)) {
                        stopPlayback();
                    }
                    if (f.renameTo(target)) {
                        mDurations.put(target.getPath(), mDurations.get(f.getPath()));
                    }
                    reload();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void delete(final File f) {
        new AlertDialog.Builder(this)
                .setMessage(getString(R.string.fm_recording_delete_confirm, baseName(f)))
                .setPositiveButton(R.string.fm_delete, (d, w) -> {
                    if (f.equals(mPlaying)) {
                        stopPlayback();
                    }
                    if (f.delete()) {
                        Toast.makeText(this, R.string.fm_recording_deleted,
                                Toast.LENGTH_SHORT).show();
                    }
                    reload();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private class Adapter extends BaseAdapter {
        @Override
        public int getCount() {
            return mFiles.size();
        }

        @Override
        public Object getItem(int position) {
            return mFiles.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            final View v = convertView != null ? convertView
                    : LayoutInflater.from(RecordingsActivity.this)
                            .inflate(R.layout.lightning_station_row, parent, false);
            final File f = mFiles.get(position);
            final boolean current = f.equals(mPlaying);
            final ImageView icon = v.findViewById(R.id.fm_row_logo);
            icon.setBackgroundResource(current ? R.drawable.fm_pill_primary
                    : R.drawable.fm_tonal_round);
            icon.setImageResource(isPlaying(f) ? R.drawable.ic_fm_pause : R.drawable.ic_fm_play);
            icon.setImageTintList(getColorStateList(current ? R.color.fm_on_primary
                    : R.color.fm_on_secondary_container));
            final int p = (int) (12 * getResources().getDisplayMetrics().density);
            icon.setPadding(p, p, p, p);

            ((TextView) v.findViewById(R.id.fm_row_title)).setText(baseName(f));
            final Long ms = mDurations.get(f.getPath());
            String sub = DateUtils.formatDateTime(RecordingsActivity.this, f.lastModified(),
                    DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME
                            | DateUtils.FORMAT_ABBREV_MONTH);
            if (ms != null && ms > 0) {
                sub += " · " + DateUtils.formatElapsedTime(ms / 1000);
            }
            ((TextView) v.findViewById(R.id.fm_row_subtitle)).setText(sub);
            v.setActivated(current);
            // tapping the row or the round play button plays the recording
            final View.OnClickListener playClick = b -> {
                if (f.equals(mPlaying)) {
                    togglePause();
                } else {
                    play(f);
                }
            };
            v.setOnClickListener(playClick);
            icon.setOnClickListener(playClick);

            final ImageButton more = v.findViewById(R.id.fm_row_action);
            more.setImageResource(R.drawable.ic_fm_more);
            more.setContentDescription(getString(R.string.fm_more));
            more.setOnClickListener(b -> showMenu(b, f));
            return v;
        }
    }
}
