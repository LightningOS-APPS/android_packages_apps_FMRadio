/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.fmradio;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Process;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.PrintWriter;
import java.io.StringWriter;

/**
 * LightningOS: shows a crash on screen in test builds, for phones without adb.
 * Runs in its own process so it survives the crash it reports.
 */
public class CrashActivity extends Activity {

    private static final String EXTRA_TRACE = "trace";

    /** Installs the crash catcher once; only used by the demo (test) build. */
    public static void install(Context context) {
        if (!FmTuner.DEMO) {
            return;
        }
        final Context app = context.getApplicationContext();
        final Thread.UncaughtExceptionHandler previous =
                Thread.getDefaultUncaughtExceptionHandler();
        if (previous instanceof Catcher) {
            return;
        }
        Thread.setDefaultUncaughtExceptionHandler(new Catcher(app));
    }

    private static final class Catcher implements Thread.UncaughtExceptionHandler {
        private final Context mContext;

        Catcher(Context context) {
            mContext = context;
        }

        @Override
        public void uncaughtException(Thread t, Throwable e) {
            try {
                StringWriter sw = new StringWriter();
                e.printStackTrace(new PrintWriter(sw));
                mContext.startActivity(new Intent(mContext, CrashActivity.class)
                        .putExtra(EXTRA_TRACE, "Thread: " + t.getName() + "\n\n" + sw)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                                | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            } catch (Throwable ignored) {
            }
            Process.killProcess(Process.myPid());
            System.exit(10);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final String trace = getIntent().getStringExtra(EXTRA_TRACE);
        final int pad = (int) (16 * getResources().getDisplayMetrics().density);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad * 3, pad, pad);
        root.setBackgroundColor(Color.parseColor("#1B1B1F"));

        TextView title = new TextView(this);
        title.setText("FM Radio crashed");
        title.setTextSize(22);
        title.setTextColor(Color.WHITE);
        root.addView(title);

        Button copy = new Button(this);
        copy.setText("Copy crash log");
        copy.setOnClickListener(v -> {
            ClipboardManager cm = getSystemService(ClipboardManager.class);
            cm.setPrimaryClip(ClipData.newPlainText("FM Radio crash", trace));
            Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show();
        });
        root.addView(copy);

        ScrollView scroll = new ScrollView(this);
        TextView text = new TextView(this);
        text.setText(trace);
        text.setTextIsSelectable(true);
        text.setTypeface(Typeface.MONOSPACE);
        text.setTextSize(11);
        text.setTextColor(Color.parseColor("#E3E2E9"));
        scroll.addView(text);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }
}
