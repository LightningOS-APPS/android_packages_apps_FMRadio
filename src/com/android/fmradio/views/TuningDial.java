/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.fmradio.views;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;

import com.android.fmradio.FmUtils;
import com.android.fmradio.R;

/**
 * LightningOS: a horizontal radio dial. Drag it to fine-tune in 0.1 MHz steps, or tap
 * either side to step once. Station values are frequency × 10, like the rest of the app.
 */
public class TuningDial extends View {

    /** Called when the user lets go of the dial on a new station. */
    public interface OnTuneListener {
        void onTune(int station);
    }

    private final Paint mTick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mLabel = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mNeedle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mRect = new RectF();
    private final float mStepPx;
    private final float mDp;
    private final int mTouchSlop;

    private OnTuneListener mListener;
    private float mValue = FmUtils.DEFAULT_STATION;
    private float mDownX;
    private float mLastX;
    private boolean mDragging;
    private int mLastTicked;
    private ValueAnimator mSettle;

    public TuningDial(Context context) {
        this(context, null);
    }

    public TuningDial(Context context, AttributeSet attrs) {
        super(context, attrs);
        mDp = getResources().getDisplayMetrics().density;
        mStepPx = 9 * mDp;
        mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        mTick.setColor(context.getColor(R.color.fm_on_surface_variant));
        mTick.setStrokeCap(Paint.Cap.ROUND);
        mLabel.setColor(context.getColor(R.color.fm_on_surface_variant));
        mLabel.setTextAlign(Paint.Align.CENTER);
        mLabel.setTextSize(11 * getResources().getDisplayMetrics().scaledDensity);
        mNeedle.setColor(context.getColor(R.color.fm_primary));
        setFocusable(true);
    }

    public void setOnTuneListener(OnTuneListener listener) {
        mListener = listener;
    }

    /** Moves the dial to a station, unless the user is holding it. */
    public void setStation(int station) {
        if (mDragging) {
            return;
        }
        animateTo(station);
    }

    public boolean isDragging() {
        return mDragging;
    }

    private void animateTo(float target) {
        if (mSettle != null) {
            mSettle.cancel();
        }
        if (Math.abs(target - mValue) > 60 || !isLaidOut()) {
            mValue = target;
            invalidate();
            return;
        }
        mSettle = ValueAnimator.ofFloat(mValue, target);
        mSettle.setDuration(280);
        mSettle.setInterpolator(new DecelerateInterpolator());
        mSettle.addUpdateListener(a -> {
            mValue = (float) a.getAnimatedValue();
            invalidate();
        });
        mSettle.start();
    }

    private float clamp(float v) {
        return Math.max(FmUtils.LOWEST_STATION, Math.min(FmUtils.HIGHEST_STATION, v));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) {
            return false;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (mSettle != null) {
                    mSettle.cancel();
                }
                mDownX = mLastX = e.getX();
                mLastTicked = Math.round(mValue);
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!mDragging && Math.abs(e.getX() - mDownX) > mTouchSlop) {
                    mDragging = true;
                    mLastX = e.getX();
                }
                if (mDragging) {
                    mValue = clamp(mValue - (e.getX() - mLastX) / mStepPx);
                    mLastX = e.getX();
                    final int now = Math.round(mValue);
                    if (now != mLastTicked) {
                        mLastTicked = now;
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    }
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP: {
                final int target;
                if (mDragging) {
                    target = Math.round(mValue);
                } else {
                    // tap: one step towards the side that was tapped
                    final int now = Math.round(mValue);
                    target = (int) clamp(e.getX() < getWidth() / 2f ? now - 1 : now + 1);
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                mDragging = false;
                animateTo(target);
                if (mListener != null) {
                    mListener.onTune(target);
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                mDragging = false;
                animateTo(Math.round(mValue));
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        final float w = getWidth();
        final float h = getHeight();
        final float cx = w / 2f;
        final int first = (int) Math.floor(mValue - cx / mStepPx) - 1;
        final int last = (int) Math.ceil(mValue + cx / mStepPx) + 1;
        final float bottom = h - 10 * mDp;
        for (int s = first; s <= last; s++) {
            if (s < FmUtils.LOWEST_STATION || s > FmUtils.HIGHEST_STATION) {
                continue;
            }
            final float x = cx + (s - mValue) * mStepPx;
            final float fade = 1f - Math.min(1f, Math.abs(x - cx) / cx);
            final int alpha = (int) (40 + 215 * fade * fade);
            final float len;
            if (s % 10 == 0) {
                len = 22 * mDp;
                mTick.setStrokeWidth(2 * mDp);
                mLabel.setAlpha(alpha);
                canvas.drawText(String.valueOf(s / 10), x, bottom - len - 6 * mDp, mLabel);
            } else if (s % 5 == 0) {
                len = 15 * mDp;
                mTick.setStrokeWidth(1.5f * mDp);
            } else {
                len = 9 * mDp;
                mTick.setStrokeWidth(1.2f * mDp);
            }
            mTick.setAlpha(alpha);
            canvas.drawLine(x, bottom - len, x, bottom, mTick);
        }
        final float nw = 4 * mDp;
        mRect.set(cx - nw / 2f, 8 * mDp, cx + nw / 2f, h - 6 * mDp);
        canvas.drawRoundRect(mRect, nw / 2f, nw / 2f, mNeedle);
    }
}
