/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.fmradio;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** LightningOS: "What's new" screen, also shown once after each update. */
public class ChangelogActivity extends Activity {

    private static final class Release {
        final String version;
        final int title;
        final int items;

        Release(String version, int title, int items) {
            this.version = version;
            this.title = title;
            this.items = items;
        }
    }

    /** Newest first. */
    private static final Release[] RELEASES = {
            new Release("2.1", R.string.changelog_2_1_title, R.array.changelog_2_1),
    };

    private static final String PREFS = "lightning";
    private static final String KEY_SEEN = "changelog_seen_version";

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.lightning_changelog);
        ((TextView) findViewById(R.id.fm_title)).setText(R.string.whats_new);
        findViewById(R.id.fm_back).setOnClickListener(v -> finish());

        final LinearLayout list = findViewById(R.id.fm_changelog_list);
        for (Release release : RELEASES) {
            list.addView(card(release));
        }
    }

    private View card(Release release) {
        final LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.fm_card_bg);
        card.setPadding(dp(20), dp(18), dp(20), dp(18));
        final LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        card.setLayoutParams(lp);

        final TextView version = new TextView(this);
        version.setText(getString(R.string.changelog_version, release.version));
        version.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        version.setTextColor(getColor(R.color.fm_primary));
        card.addView(version);

        final TextView title = new TextView(this);
        title.setText(release.title);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        title.setTextColor(getColor(R.color.fm_on_surface));
        title.setPadding(0, dp(2), 0, dp(8));
        card.addView(title);

        for (String item : getResources().getStringArray(release.items)) {
            final TextView line = new TextView(this);
            line.setText("•  " + item);
            line.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            line.setTextColor(getColor(R.color.fm_on_surface_variant));
            line.setPadding(0, dp(4), 0, dp(4));
            card.addView(line);
        }
        return card;
    }

    /** Opens the changelog once after each update (not on a fresh install). */
    static void showIfUpdated(Context context) {
        long current = 0;
        try {
            current = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0).getLongVersionCode();
        } catch (Exception ignored) {
        }
        final SharedPreferences prefs = context.getSharedPreferences(PREFS, MODE_PRIVATE);
        final long seen = prefs.getLong(KEY_SEEN, -1L);
        prefs.edit().putLong(KEY_SEEN, current).apply();
        if (seen != -1L && seen < current) {
            context.startActivity(new Intent(context, ChangelogActivity.class));
        }
    }
}
