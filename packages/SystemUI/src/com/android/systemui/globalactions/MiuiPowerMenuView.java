/*
 * Copyright (C) 2026 VouloirOS
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.globalactions;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.os.PowerManager;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.dynamicanimation.animation.FloatValueHolder;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import com.android.internal.graphics.ColorUtils;
import com.android.systemui.res.R;

/**
 * MIUI 13 style power menu: a vertical slide track (up powers off, down reboots) over a dimmed,
 * blurred backdrop, plus the advanced restart pills.
 */
@SuppressLint("ViewConstructor")
public class MiuiPowerMenuView extends FrameLayout {

    /** Actions requested by the menu. */
    public interface Callback {
        /** Power the device off. */
        void onPowerOff();

        /** Reboot, with a {@link PowerManager} reboot reason or null for a normal reboot. */
        void onReboot(@Nullable String reason);

        /** Reboot into safe mode. Returns false if not allowed. */
        boolean onSafeMode();

        /** Whether the advanced restart pills may be shown right now. */
        boolean isAdvancedRestartPossible();

        /** The user tapped the backdrop. */
        void onOutsideTap();
    }

    private static final int COLOR_POWER_OFF = 0xFFFF4D4F;
    private static final int COLOR_REBOOT = 0xFF2CC868;
    private static final int COLOR_TRACK = 0x38FFFFFF;

    /** Backdrop darkness at rest, with and without window blur. */
    private static final float SCRIM_BLUR = 0.25f;
    private static final float SCRIM_NO_BLUR = 0.70f;
    private static final float SCRIM_PILLS = 0.60f;

    private static final float ARM_THRESHOLD = 0.85f;
    private static final float DISARM_THRESHOLD = 0.80f;

    private final Callback mCallback;
    private final SliderView mSlider;
    private final LinearLayout mPills;
    private final int mTouchSlop;

    private float mRestScrim = SCRIM_BLUR;
    private float mScrim = SCRIM_BLUR;
    private float mBackdropDownX;
    private float mBackdropDownY;
    private boolean mPillsShown;
    private boolean mCommitted;

    public MiuiPowerMenuView(@NonNull Context context, @NonNull Callback callback) {
        super(context);
        mCallback = callback;
        mTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();

        setClipChildren(false);
        setClipToPadding(false);
        setMotionEventSplittingEnabled(false);

        mSlider = new SliderView(context);
        addView(mSlider, new LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        mPills = new LinearLayout(context);
        mPills.setOrientation(LinearLayout.VERTICAL);
        mPills.setGravity(Gravity.CENTER_HORIZONTAL);
        mPills.setClipChildren(false);
        mPills.setVisibility(GONE);
        addPill(R.string.miui_power_menu_restart_system, null);
        addPill(R.string.miui_power_menu_restart_recovery, PowerManager.REBOOT_RECOVERY);
        addPill(R.string.miui_power_menu_restart_bootloader, PowerManager.REBOOT_BOOTLOADER);
        addPill(R.string.miui_power_menu_restart_fastbootd, PowerManager.REBOOT_FASTBOOT);
        addView(mPills, new LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        applyScrim(mRestScrim);
    }

    /** Darkens the resting backdrop when the window behind cannot be blurred. */
    public void setBlurSupported(boolean supported) {
        mRestScrim = supported ? SCRIM_BLUR : SCRIM_NO_BLUR;
        applyScrim(mRestScrim);
    }

    /** Scales the foreground, leaving the full screen backdrop in place. */
    public void setContentScale(float scale) {
        mSlider.setScaleX(scale);
        mSlider.setScaleY(scale);
        mPills.setScaleX(scale);
        mPills.setScaleY(scale);
    }

    private void applyScrim(float alpha) {
        mScrim = alpha;
        setBackgroundColor(Color.argb(Math.round(alpha * 255), 0, 0, 0));
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mBackdropDownX = event.getX();
                mBackdropDownY = event.getY();
                return true;
            case MotionEvent.ACTION_UP:
                if (!mCommitted
                        && Math.hypot(event.getX() - mBackdropDownX,
                                event.getY() - mBackdropDownY) <= mTouchSlop) {
                    mCallback.onOutsideTap();
                }
                return true;
            default:
                return true;
        }
    }

    private void addPill(int labelRes, @Nullable String reason) {
        TextView pill = new TextView(getContext());
        pill.setText(labelRes);
        pill.setGravity(Gravity.CENTER);
        pill.setTextColor(Color.WHITE);
        pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        pill.setTypeface(Typeface.create("vouloir-sans-medium", Typeface.NORMAL));

        GradientDrawable shape = new GradientDrawable();
        shape.setColor(COLOR_TRACK);
        shape.setCornerRadius(dp(28));
        pill.setBackground(new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), shape, null));

        pill.setOnClickListener(v -> {
            if (!mCommitted) {
                mCommitted = true;
                mCallback.onReboot(reason);
            }
        });

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams((int) dp(220), (int) dp(56));
        params.topMargin = mPills.getChildCount() == 0 ? 0 : (int) dp(12);
        mPills.addView(pill, params);
    }

    /** Morphs the green thumb into the stack of restart pills. */
    private void showPills() {
        if (mPillsShown) return;
        mPillsShown = true;

        final float originY = mSlider.getTop() + mSlider.thumbCenterY();
        mPills.setVisibility(INVISIBLE);
        mPills.post(() -> {
            mPills.setVisibility(VISIBLE);
            for (int i = 0; i < mPills.getChildCount(); i++) {
                View pill = mPills.getChildAt(i);
                float centerY = mPills.getTop() + pill.getTop() + pill.getHeight() / 2f;
                pill.setTranslationY(originY - centerY);
                pill.setScaleX(mSlider.thumbDiameter() / pill.getWidth());
                pill.setAlpha(0f);
                pill.animate()
                        .translationY(0f)
                        .scaleX(1f)
                        .alpha(1f)
                        .setStartDelay(i * 25L)
                        .setDuration(320)
                        .setInterpolator(new PathInterpolator(0.2f, 0.9f, 0.2f, 1f))
                        .start();
            }
            mPills.getChildAt(0).requestAccessibilityFocus();
        });

        mSlider.animate()
                .alpha(0f)
                .setDuration(160)
                .withEndAction(() -> mSlider.setVisibility(INVISIBLE))
                .start();

        ValueAnimator scrim = ValueAnimator.ofFloat(mScrim, Math.max(SCRIM_PILLS, mRestScrim));
        scrim.addUpdateListener(a -> applyScrim((float) a.getAnimatedValue()));
        scrim.setDuration(320);
        scrim.start();
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    /** The track, thumb, guide dots, end icons and labels. */
    private final class SliderView extends View {
        private static final int ZONE_NONE = 0;
        private static final int ZONE_POWER = 1;
        private static final int ZONE_REBOOT = 2;

        private final float mTrackWidth;
        private final float mTrackHeight;
        private final float mThumbRadius;
        private final float mTravel;
        private final float mLabelHeight;
        private final float mTrackTop;

        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mLabelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint mChevronPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF mTrack = new RectF();
        private final Path mPath = new Path();
        private final Drawable mPowerIcon;
        private final Drawable mRebootIcon;

        /** Thumb displacement in px; negative is up. */
        private float mOffset;
        private float mArmed;
        private boolean mIsArmed;
        private int mArmedColor = COLOR_POWER_OFF;
        private float mDotPhase;
        private float mDownY;
        private float mDownOffset;
        private int mDownZone;
        private boolean mTracking;
        private boolean mDragging;

        private final ValueAnimator mDotAnimator = ValueAnimator.ofFloat(0f, 1f);
        private ValueAnimator mArmAnimator;
        private final SpringAnimation mSpring;
        private final Runnable mLongPress = this::onIconLongPress;

        SliderView(Context context) {
            super(context);
            mTrackWidth = getResources().getDimension(R.dimen.miui_power_menu_track_width);
            mTrackHeight = getResources().getDimension(R.dimen.miui_power_menu_track_height);
            mThumbRadius = getResources().getDimension(R.dimen.miui_power_menu_thumb_size) / 2f;
            mTravel = (mTrackHeight - mTrackWidth) / 2f;

            mLabelPaint.setColor(Color.WHITE);
            mLabelPaint.setTextAlign(Paint.Align.CENTER);
            mLabelPaint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13,
                    getResources().getDisplayMetrics()));
            mLabelPaint.setTypeface(Typeface.create("vouloir-sans-medium", Typeface.NORMAL));
            Paint.FontMetrics metrics = mLabelPaint.getFontMetrics();
            mLabelHeight = metrics.descent - metrics.ascent;
            mTrackTop = mLabelHeight + dp(10);

            mChevronPaint.setStyle(Paint.Style.STROKE);
            mChevronPaint.setStrokeWidth(dp(2));
            mChevronPaint.setStrokeCap(Paint.Cap.ROUND);
            mChevronPaint.setStrokeJoin(Paint.Join.ROUND);

            mPowerIcon = context.getDrawable(R.drawable.ic_miui_power_off).mutate();
            mRebootIcon = context.getDrawable(R.drawable.ic_miui_reboot).mutate();

            mDotAnimator.setDuration(1200);
            mDotAnimator.setRepeatCount(ValueAnimator.INFINITE);
            mDotAnimator.setInterpolator(new LinearInterpolator());
            mDotAnimator.addUpdateListener(a -> {
                mDotPhase = (float) a.getAnimatedValue();
                invalidate();
            });

            mSpring = new SpringAnimation(new FloatValueHolder());
            mSpring.setSpring(new SpringForce(0f)
                    .setStiffness(SpringForce.STIFFNESS_MEDIUM)
                    .setDampingRatio(SpringForce.DAMPING_RATIO_LOW_BOUNCY));
            mSpring.addUpdateListener((animation, value, velocity) -> setOffset(value));

            setContentDescription(context.getString(R.string.miui_power_menu_slider_description));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        }

        float thumbCenterY() {
            return mTrackTop + mTrackHeight / 2f + mOffset;
        }

        float thumbDiameter() {
            return mThumbRadius * 2f;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension((int) Math.max(dp(200), mTrackWidth),
                    (int) Math.ceil(mTrackHeight + 2 * mTrackTop));
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            mDotAnimator.start();
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            mDotAnimator.cancel();
            mSpring.cancel();
            removeCallbacks(mLongPress);
        }

        private float progress() {
            return Math.min(1f, Math.abs(mOffset) / mTravel);
        }

        private void setOffset(float offset) {
            mOffset = Math.max(-mTravel, Math.min(mTravel, offset));
            final float p = progress();
            if (mOffset != 0) {
                mArmedColor = mOffset < 0 ? COLOR_POWER_OFF : COLOR_REBOOT;
            }
            if (!mIsArmed && p >= ARM_THRESHOLD && mDragging) {
                setArmed(true);
                performHapticFeedback(HapticFeedbackConstants.CONFIRM);
            } else if (mIsArmed && p < DISARM_THRESHOLD) {
                setArmed(false);
            }
            if (!mPillsShown) {
                applyScrim(mRestScrim + (1f - mRestScrim) * Math.min(1f, p / ARM_THRESHOLD));
            }
            invalidate();
        }

        private void setArmed(boolean armed) {
            mIsArmed = armed;
            if (mArmAnimator != null) mArmAnimator.cancel();
            mArmAnimator = ValueAnimator.ofFloat(mArmed, armed ? 1f : 0f);
            mArmAnimator.setDuration(160);
            mArmAnimator.setInterpolator(new DecelerateInterpolator());
            mArmAnimator.addUpdateListener(a -> {
                mArmed = (float) a.getAnimatedValue();
                invalidate();
            });
            mArmAnimator.start();
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            final float cx = getWidth() / 2f;
            final float centerY = mTrackTop + mTrackHeight / 2f;
            final float bottom = mTrackTop + mTrackHeight;
            final float thumbY = thumbCenterY();
            final float p = progress();
            final boolean up = mOffset < 0;
            final float collapse = (mTrackHeight - mTrackWidth) * p;

            // Track: the edge opposite to the drag closes in on the destination circle.
            mTrack.set(cx - mTrackWidth / 2f, mTrackTop, cx + mTrackWidth / 2f, bottom);
            if (up) {
                mTrack.bottom -= collapse;
            } else {
                mTrack.top += collapse;
            }
            final float trackAlpha = 1f - mArmed;
            if (p < 0.02f) {
                mPaint.setColor(COLOR_TRACK);
            } else {
                // Trail: brightest around the thumb, fading away behind it.
                float far = up ? mTrack.bottom : mTrack.top;
                int near = withAlpha(Color.WHITE, (0x38 + 0x48 * p) / 255f);
                int tail = withAlpha(Color.WHITE, (0x38 * (1f - p)) / 255f);
                mPaint.setColor(Color.WHITE);
                mPaint.setShader(new LinearGradient(0, thumbY, 0, far, near, tail,
                        Shader.TileMode.CLAMP));
            }
            mPaint.setAlpha(Math.round(mPaint.getAlpha() * trackAlpha));
            canvas.drawRoundRect(mTrack, mTrackWidth / 2f, mTrackWidth / 2f, mPaint);
            mPaint.setShader(null);

            // Guide dots ripple outwards from the thumb, and disappear once dragging.
            final float dotsAlpha = Math.max(0f, 1f - p * 4f);
            if (dotsAlpha > 0f) {
                for (int i = 0; i < 2; i++) {
                    float phase = (mDotPhase - i * 0.18f + 1f) % 1f;
                    float pulse = phase < 0.6f ? (float) Math.sin(Math.PI * phase / 0.6f) : 0f;
                    mPaint.setColor(withAlpha(Color.WHITE, (0.25f + 0.65f * pulse) * dotsAlpha));
                    float distance = dp(42 + i * 12);
                    canvas.drawCircle(cx, centerY - distance, dp(1.5f), mPaint);
                    canvas.drawCircle(cx, centerY + distance, dp(1.5f), mPaint);
                }
            }

            // End icons: the opposite one fades out as the drag progresses.
            final float fade = Math.max(0f, 1f - p * 1.4f);
            final float topAlpha = mOffset > 0 ? fade : 1f - mArmed;
            final float bottomAlpha = mOffset < 0 ? fade : 1f - mArmed;
            drawIcon(canvas, mPowerIcon, cx, mTrackTop + mTrackWidth / 2f, topAlpha);
            drawIcon(canvas, mRebootIcon, cx, bottom - mTrackWidth / 2f, bottomAlpha);

            // Thumb: white with chevrons, morphing into the colored action circle.
            mPaint.setColor(ColorUtils.blendARGB(Color.WHITE, mArmedColor, mArmed));
            canvas.drawCircle(cx, thumbY, mThumbRadius, mPaint);
            mChevronPaint.setColor(withAlpha(0xFF8A8A8E, 1f - mArmed));
            drawChevron(canvas, cx, thumbY - dp(7), -dp(4));
            drawChevron(canvas, cx, thumbY + dp(7), dp(4));
            if (mArmed > 0f) {
                drawIcon(canvas, up ? mPowerIcon : mRebootIcon, cx, thumbY, mArmed);
            }

            // Labels: the opposite one fades out.
            final Paint.FontMetrics metrics = mLabelPaint.getFontMetrics();
            mLabelPaint.setAlpha(Math.round(255 * (mOffset > 0 ? fade : 1f)));
            canvas.drawText(getContext().getString(R.string.miui_power_menu_power_off), cx,
                    mTrackTop - dp(10) - metrics.descent, mLabelPaint);
            mLabelPaint.setAlpha(Math.round(255 * (mOffset < 0 ? fade : 1f)));
            canvas.drawText(getContext().getString(R.string.miui_power_menu_reboot), cx,
                    bottom + dp(10) - metrics.ascent, mLabelPaint);
        }

        private int withAlpha(int color, float alpha) {
            return ColorUtils.setAlphaComponent(color,
                    Math.round(255 * Math.max(0f, Math.min(1f, alpha))));
        }

        private void drawIcon(Canvas canvas, Drawable icon, float cx, float cy, float alpha) {
            if (alpha <= 0f) return;
            final int half = (int) dp(12);
            icon.setBounds((int) cx - half, (int) cy - half, (int) cx + half, (int) cy + half);
            icon.setAlpha(Math.round(255 * alpha));
            icon.draw(canvas);
        }

        private void drawChevron(Canvas canvas, float cx, float cy, float height) {
            mPath.rewind();
            mPath.moveTo(cx - dp(6), cy - height / 2f);
            mPath.lineTo(cx, cy + height / 2f);
            mPath.lineTo(cx + dp(6), cy - height / 2f);
            canvas.drawPath(mPath, mChevronPaint);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (mPillsShown || mCommitted) return false;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    final float x = event.getX();
                    final float y = event.getY();
                    // Outside the track (with some slack) is the backdrop.
                    if (Math.abs(x - getWidth() / 2f) > mTrackWidth / 2f + dp(16)
                            || y < mTrackTop - dp(16)
                            || y > mTrackTop + mTrackHeight + dp(16)) {
                        return false;
                    }
                    mSpring.cancel();
                    mTracking = true;
                    mDragging = false;
                    mDownY = y;
                    mDownOffset = mOffset;
                    mDownZone = y < mTrackTop + mTrackWidth ? ZONE_POWER
                            : y > mTrackTop + mTrackHeight - mTrackWidth ? ZONE_REBOOT
                            : ZONE_NONE;
                    if (mDownZone != ZONE_NONE) {
                        postDelayed(mLongPress, ViewConfiguration.getLongPressTimeout());
                    }
                    return true;
                }
                case MotionEvent.ACTION_MOVE: {
                    if (!mTracking) return true;
                    final float dy = event.getY() - mDownY;
                    if (!mDragging && Math.abs(dy) > mTouchSlop) {
                        mDragging = true;
                        removeCallbacks(mLongPress);
                    }
                    if (mDragging) setOffset(mDownOffset + dy);
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    removeCallbacks(mLongPress);
                    if (!mTracking) return true;
                    mTracking = false;
                    if (mDragging) {
                        mDragging = false;
                        if (mIsArmed) {
                            commit(mOffset < 0);
                        } else {
                            springBack();
                        }
                    } else {
                        onTap(mDownZone);
                    }
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    removeCallbacks(mLongPress);
                    mTracking = false;
                    mDragging = false;
                    springBack();
                    return true;
                default:
                    return true;
            }
        }

        private void springBack() {
            mSpring.setStartValue(mOffset);
            mSpring.animateToFinalPosition(0f);
        }

        /**
         * A tap on the reboot icon opens the restart pills. A tap never powers off or reboots by
         * itself; it only hints at the slide direction.
         */
        private void onTap(int zone) {
            if (zone == ZONE_REBOOT && mCallback.isAdvancedRestartPossible()) {
                mArmedColor = COLOR_REBOOT;
                mOffset = mTravel;
                setArmed(true);
                performHapticFeedback(HapticFeedbackConstants.CONFIRM);
                showPills();
            } else if (zone != ZONE_NONE) {
                mSpring.setStartValue(mOffset);
                mSpring.setStartVelocity((zone == ZONE_POWER ? -1 : 1) * dp(500));
                mSpring.animateToFinalPosition(0f);
            }
        }

        private void onIconLongPress() {
            if (!mTracking || mDragging || mCommitted) return;
            mTracking = false;
            if (mCallback.onSafeMode()) {
                mCommitted = true;
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            }
        }

        private void commit(boolean powerOff) {
            if (powerOff) {
                mCommitted = true;
                mCallback.onPowerOff();
            } else if (mCallback.isAdvancedRestartPossible()) {
                showPills();
            } else {
                mCommitted = true;
                mCallback.onReboot(null);
            }
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
                    R.id.miui_power_menu_action_power_off,
                    getContext().getString(R.string.miui_power_menu_power_off)));
            info.addAction(new AccessibilityNodeInfo.AccessibilityAction(
                    R.id.miui_power_menu_action_reboot,
                    getContext().getString(R.string.miui_power_menu_reboot)));
        }

        @Override
        public boolean performAccessibilityAction(int action, Bundle arguments) {
            if (!mPillsShown && !mCommitted) {
                if (action == R.id.miui_power_menu_action_power_off) {
                    commit(true);
                    return true;
                }
                if (action == R.id.miui_power_menu_action_reboot) {
                    commit(false);
                    return true;
                }
            }
            return super.performAccessibilityAction(action, arguments);
        }
    }
}
