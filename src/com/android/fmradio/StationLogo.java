/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.fmradio;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;

/**
 * LightningOS: station logos made from the station's initials ("Jazz Cafe" becomes "JC"),
 * on a rounded square in one of the wallpaper colours. Stations without a name show
 * their frequency instead.
 */
public final class StationLogo {

    private static final int[] BG = {
            R.color.fm_primary_container, R.color.fm_secondary_container,
            R.color.fm_tertiary_container, R.color.fm_container_high
    };
    private static final int[] FG = {
            R.color.fm_on_primary_container, R.color.fm_on_secondary_container,
            R.color.fm_on_tertiary_container, R.color.fm_on_surface
    };

    private StationLogo() {
    }

    /** "Jazz Cafe" → "JC", "Chill" → "CH", "Bolt 101" → "B1"; null when there is no name. */
    public static String initials(String name) {
        if (name == null) {
            return null;
        }
        final String n = name.trim();
        if (n.isEmpty()) {
            return null;
        }
        final String[] parts = n.split("\\s+");
        final StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (sb.length() >= 2) {
                break;
            }
            final int cp = p.codePointAt(0);
            if (Character.isLetterOrDigit(cp)) {
                sb.appendCodePoint(Character.toUpperCase(cp));
            }
        }
        if (sb.length() == 1 && parts.length == 1) {
            final String w = parts[0];
            final int next = Character.charCount(w.codePointAt(0));
            if (next < w.length()) {
                final int cp = w.codePointAt(next);
                if (Character.isLetterOrDigit(cp)) {
                    sb.appendCodePoint(Character.toUpperCase(cp));
                }
            }
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    /** A logo drawable. {@code highlight} uses the strong primary colours (now playing). */
    public static Drawable drawable(Context c, String name, int station, boolean highlight) {
        return drawable(c, name, station, highlight, false);
    }

    /** Like {@link #drawable}, optionally in the wavy "cookie" shape used on the main screen. */
    public static Drawable drawable(Context c, String name, int station, boolean highlight,
            boolean cookie) {
        final String text = initials(name);
        final int bg;
        final int fg;
        if (highlight) {
            bg = c.getColor(R.color.fm_primary);
            fg = c.getColor(R.color.fm_on_primary);
        } else {
            final String key = TextUtils.isEmpty(text) ? String.valueOf(station) : name.trim();
            final int i = Math.abs(key.hashCode() % BG.length);
            bg = c.getColor(BG[i]);
            fg = c.getColor(FG[i]);
        }
        return new LogoDrawable(text != null ? text : FmUtils.formatStation(station),
                text == null, bg, fg, cookie);
    }

    /** The same logo as a bitmap, for notifications and widgets. */
    public static Bitmap bitmap(Context c, String name, int station, boolean highlight,
            int sizePx) {
        return bitmap(c, name, station, highlight, sizePx, false);
    }

    /** Bitmap version, optionally in the cookie shape (widgets can't draw custom shapes). */
    public static Bitmap bitmap(Context c, String name, int station, boolean highlight,
            int sizePx, boolean cookie) {
        final Bitmap b = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        final Drawable d = drawable(c, name, station, highlight, cookie);
        d.setBounds(0, 0, sizePx, sizePx);
        d.draw(new Canvas(b));
        return b;
    }

    private static final class LogoDrawable extends Drawable {
        private final String mText;
        private final boolean mSmall;
        private final boolean mCookie;
        private final Path mPath = new Path();
        private final Paint mBg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mFg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mRect = new RectF();
        private final Rect mTextBounds = new Rect();

        LogoDrawable(String text, boolean small, int bg, int fg, boolean cookie) {
            mText = text;
            mSmall = small;
            mCookie = cookie;
            mBg.setColor(bg);
            mFg.setColor(fg);
            mFg.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            mFg.setTextAlign(Paint.Align.CENTER);
        }

        @Override
        public void draw(Canvas canvas) {
            final Rect b = getBounds();
            final float size = Math.min(b.width(), b.height());
            mRect.set(b.centerX() - size / 2f, b.centerY() - size / 2f,
                    b.centerX() + size / 2f, b.centerY() + size / 2f);
            if (mCookie) {
                // same 9-lobe wavy shape as the main screen
                final float cx = mRect.centerX();
                final float cy = mRect.centerY();
                final float depth = 0.07f;
                final float base = size / 2f / (1f + depth);
                mPath.reset();
                for (int i = 0; i <= 180; i++) {
                    final double t = 2 * Math.PI * i / 180;
                    final double rr = base * (1 + depth * Math.cos(9 * t - Math.PI / 2));
                    final float x = (float) (cx + rr * Math.cos(t));
                    final float y = (float) (cy + rr * Math.sin(t));
                    if (i == 0) {
                        mPath.moveTo(x, y);
                    } else {
                        mPath.lineTo(x, y);
                    }
                }
                mPath.close();
                canvas.drawPath(mPath, mBg);
            } else {
                final float r = size * 0.32f;
                canvas.drawRoundRect(mRect, r, r, mBg);
            }
            mFg.setTextSize(size * (mSmall ? 0.25f : (mCookie ? 0.34f : 0.38f)));
            mFg.getTextBounds(mText, 0, mText.length(), mTextBounds);
            canvas.drawText(mText, mRect.centerX(), mRect.centerY() - mTextBounds.exactCenterY(),
                    mFg);
        }

        @Override
        public void setAlpha(int alpha) {
            mBg.setAlpha(alpha);
            mFg.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
