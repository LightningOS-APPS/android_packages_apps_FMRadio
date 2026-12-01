/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.fmradio.views;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.LinearInterpolator;

import com.android.fmradio.R;

/**
 * LightningOS: the Material 3 Expressive "cookie" shape behind the frequency. It turns
 * slowly while the radio plays and gives a little bounce when the station changes.
 */
public class BlobView extends View {

    private static final int LOBES = 9;
    private static final float DEPTH = 0.05f;

    private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mPath = new Path();
    private ValueAnimator mSpin;
    private float mAngle;
    private float mScale = 1f;

    public BlobView(Context context) {
        this(context, null);
    }

    public BlobView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mPaint.setColor(context.getColor(R.color.fm_primary_container));
    }

    /** Turns the shape while the radio is playing. */
    public void setSpinning(boolean spinning) {
        if (spinning) {
            if (mSpin != null && mSpin.isRunning()) {
                return;
            }
            final float start = mAngle;
            mSpin = ValueAnimator.ofFloat(0f, 360f);
            mSpin.setDuration(60000);
            mSpin.setRepeatCount(ValueAnimator.INFINITE);
            mSpin.setInterpolator(new LinearInterpolator());
            mSpin.addUpdateListener(a -> {
                mAngle = (start + (float) a.getAnimatedValue()) % 360f;
                invalidate();
            });
            mSpin.start();
        } else if (mSpin != null) {
            mSpin.cancel();
            mSpin = null;
        }
    }

    /** A short squash and stretch, used when the station changes. */
    public void bounce() {
        final ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(450);
        a.addUpdateListener(v -> {
            final float t = (float) v.getAnimatedValue();
            mScale = 1f - 0.06f * (float) Math.sin(t * Math.PI) * (1f - t);
            invalidate();
        });
        a.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        setSpinning(false);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        final float w = getWidth();
        final float h = getHeight();
        final float cx = w / 2f;
        final float cy = h / 2f;
        final float r = Math.min(w, h) / 2f / (1f + DEPTH) * mScale;
        mPath.reset();
        final int steps = 180;
        for (int i = 0; i <= steps; i++) {
            final double t = 2 * Math.PI * i / steps;
            final double rr = r * (1 + DEPTH * Math.cos(LOBES * t));
            final float x = (float) (cx + rr * Math.cos(t));
            final float y = (float) (cy + rr * Math.sin(t));
            if (i == 0) {
                mPath.moveTo(x, y);
            } else {
                mPath.lineTo(x, y);
            }
        }
        mPath.close();
        canvas.save();
        canvas.rotate(mAngle, cx, cy);
        canvas.drawPath(mPath, mPaint);
        canvas.restore();
    }
}
