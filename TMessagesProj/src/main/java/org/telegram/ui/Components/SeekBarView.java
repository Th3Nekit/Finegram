/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.text.Layout;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.Pair;
import android.util.StateSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import com.th3nekit.finegram.core.ui.MusicWaveTrack;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Emoji;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Adapters.FiltersView;
import org.telegram.ui.DialogsActivity;

import java.util.ArrayList;
import java.util.Collections;

public class SeekBarView extends FrameLayout implements Theme.Colorable {

    private int themedOuterColor;

    @Override
    public void updateColors() {
        try {
            if (outerPaint1 != null && outerPaint1.getColor() == themedOuterColor) {
                final int color = getThemedColor(Theme.key_player_progress);
                if (color != themedOuterColor) {
                    themedOuterColor = color;
                    setOuterColor(color);
                    invalidate();
                }
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private final SeekBarAccessibilityDelegate seekBarAccessibilityDelegate;

    private Paint innerPaint1;
    private Paint outerPaint1;
    private int thumbSize;
    private int selectorWidth;
    private int thumbX;
    private AnimatedFloat animatedThumbX = new AnimatedFloat(this, 0, 60, CubicBezierInterpolator.EASE_OUT);
    private int thumbDX;
    private float progressToSet = -100;
    private float minProgress = -1;
    private boolean pressed, pressedDelayed;
    public SeekBarViewDelegate delegate;
    private boolean reportChanges;
    private float bufferedProgress;
    private Drawable hoverDrawable;
    private long lastUpdateTime;
    private float currentRadius;
    private int[] pressedState = new int[]{android.R.attr.state_enabled, android.R.attr.state_pressed};
    private float transitionProgress = 1f;
    private int transitionThumbX;
    private int separatorsCount;
    private int lineWidthDp = 3;
    private final MusicWaveTrack musicWave = new MusicWaveTrack();
    private boolean wavyProgress;
    private boolean wavePlaying;
    private float waveEnd;
    private boolean materialTrack;
    private int materialTrackColor;
    private final com.th3nekit.finegram.core.ui.PlayerSpring materialPress = new com.th3nekit.finegram.core.ui.PlayerSpring(900f, .8f);

    private boolean twoSided;
    private final Theme.ResourcesProvider resourcesProvider;
    private final AudioPlayerAlert.ClippingTextViewSwitcher textViewSwitcher;

    public interface SeekBarViewDelegate {
        void onSeekBarDrag(boolean stop, float progress);
        default void onSeekBarPressed(boolean pressed) {};
        default CharSequence getContentDescription() {
            return null;
        }
        default int getStepsCount() {
            return 0;
        }

        default boolean needVisuallyDivideSteps() {
            return false;
        }
    }

    public SeekBarView(Context context) {
        this(context, null);
    }

    public SeekBarView(Context context, Theme.ResourcesProvider resourcesProvider) {
        this(context, false, resourcesProvider);
    }

    public SeekBarView(Context context, boolean inPercents, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        setWillNotDraw(false);
        innerPaint1 = new Paint(Paint.ANTI_ALIAS_FLAG);

        outerPaint1 = new Paint(Paint.ANTI_ALIAS_FLAG);
        outerPaint1.setColor(themedOuterColor = getThemedColor(Theme.key_player_progress));

        selectorWidth = AndroidUtilities.dp(32);
        thumbSize = AndroidUtilities.dp(24);
        currentRadius = AndroidUtilities.dp(6);

        if (Build.VERSION.SDK_INT >= 21) {
            hoverDrawable = Theme.createSelectorDrawable(ColorUtils.setAlphaComponent(getThemedColor(Theme.key_player_progress), 40), 1, AndroidUtilities.dp(16));
            hoverDrawable.setCallback(this);
            hoverDrawable.setVisible(true, false);
        }

        textViewSwitcher = new AudioPlayerAlert.ClippingTextViewSwitcher(context) {
            @Override
            protected TextView createTextView() {
                final TextView textView = new MarqueeTextView(context);
                ThemeBind.textColor(textView, Theme.key_player_time, SeekBarView.this.resourcesProvider);
                textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
                textView.setEllipsize(TextUtils.TruncateAt.END);
                textView.setSingleLine(true);
                textView.setPadding(dp(0), 0, dp(0), dp(0));
                return textView;
            }
        };
        textViewSwitcher.setIsCenter();
        addView(textViewSwitcher, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setAccessibilityDelegate(seekBarAccessibilityDelegate = new FloatSeekBarAccessibilityDelegate(inPercents) {
            @Override
            public float getProgress() {
                return SeekBarView.this.getProgress();
            }

            @Override
            public void setProgress(float progress) {
                pressed = true;
                SeekBarView.this.setProgress(progress);
                setSeekBarDrag(true, progress);
                pressed = false;
            }

            @Override
            protected float getDelta() {
                final int stepsCount = delegate.getStepsCount();
                if (stepsCount > 0) {
                    return 1f / stepsCount;
                } else {
                    return super.getDelta();
                }
            }

            @Override
            public CharSequence getContentDescription(View host) {
                return delegate != null ? delegate.getContentDescription() : null;
            }
        });
    }

    public void setSeparatorsCount(int separatorsCount) {
        this.separatorsCount = separatorsCount;
    }

    public void setColors(int inner, int outer) {
        innerPaint1.setColor(inner);
        outerPaint1.setColor(outer);
        if (hoverDrawable != null) {
            Theme.setSelectorDrawableColor(hoverDrawable, ColorUtils.setAlphaComponent(outer, 40), true);
        }
    }

    public void setTwoSided(boolean value) {
        twoSided = value;
    }

    public boolean isTwoSided() {
        return twoSided;
    }

    public void setInnerColor(int color) {
        innerPaint1.setColor(color);
    }

    public void setOuterColor(int color) {
        outerPaint1.setColor(color);
        if (hoverDrawable != null) {
            Theme.setSelectorDrawableColor(hoverDrawable, ColorUtils.setAlphaComponent(color, 40), true);
        }
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        return onTouch(ev);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return onTouch(event);
    }

    public void setReportChanges(boolean value) {
        reportChanges = value;
    }

    public void setMinProgress(float progress) {
        minProgress = progress;
        if (getProgress() < minProgress) {
            setProgress(minProgress, false);
        }
        invalidate();
    }

    public void setDelegate(SeekBarViewDelegate seekBarViewDelegate) {
        delegate = seekBarViewDelegate;
    }

    boolean captured;
    float sx, sy;
    private int lastHapticBucket = -1;
    boolean onTouch(MotionEvent ev) {
        if (ev.getAction() == MotionEvent.ACTION_DOWN) {
            sx = ev.getX();
            sy = ev.getY();
            lastHapticBucket = -1;
            return true;
        } else if (ev.getAction() == MotionEvent.ACTION_UP || ev.getAction() == MotionEvent.ACTION_CANCEL) {
            captured = false;
            lastHapticBucket = -1;
            if (ev.getAction() == MotionEvent.ACTION_UP) {
                final ViewConfiguration vc = ViewConfiguration.get(getContext());
                if (Math.abs(ev.getY() - sy) < vc.getScaledTouchSlop()) {
                    int additionWidth = (getMeasuredHeight() - thumbSize) / 2;
                    if (!(thumbX - additionWidth <= ev.getX() && ev.getX() <= thumbX + thumbSize + additionWidth)) {
                        thumbX = (int) ev.getX() - thumbSize / 2;
                        if (thumbX < minThumbX()) {
                            thumbX = minThumbX();
                        } else if (thumbX > getMeasuredWidth() - selectorWidth) {
                            thumbX = getMeasuredWidth() - selectorWidth;
                        }
                    }
                    thumbDX = (int) (ev.getX() - thumbX);
                    pressed = pressedDelayed = true;
                }
            }
            if (pressed) {
                if (ev.getAction() == MotionEvent.ACTION_UP) {
                    if (twoSided) {
                        float w = (getMeasuredWidth() - selectorWidth) / 2;
                        if (thumbX >= w) {
                            setSeekBarDrag(false, (thumbX - w) / w);
                        } else {
                            setSeekBarDrag(false, -Math.max(0.01f, 1.0f - (w - thumbX) / w));
                        }
                    } else {
                        setSeekBarDrag(true, (float) thumbX / (float) (getMeasuredWidth() - selectorWidth));
                    }
                }
                if (Build.VERSION.SDK_INT >= 21 && hoverDrawable != null) {
                    hoverDrawable.setState(StateSet.NOTHING);
                }
                delegate.onSeekBarPressed(false);
                pressed = false;
                AndroidUtilities.runOnUIThread(() -> pressedDelayed = false, 50);
                invalidate();
                return true;
            }
        } else if (ev.getAction() == MotionEvent.ACTION_MOVE) {
            if (!captured) {
                final ViewConfiguration vc = ViewConfiguration.get(getContext());
                if (Math.abs(ev.getY() - sy) > vc.getScaledTouchSlop()) {
                    return false;
                }
                if (Math.abs(ev.getX() - sx) > vc.getScaledTouchSlop()) {
                    captured = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    int additionWidth = (getMeasuredHeight() - thumbSize) / 2;
                    if (ev.getY() >= 0 && ev.getY() <= getMeasuredHeight()) {
                        if (!(thumbX - additionWidth <= ev.getX() && ev.getX() <= thumbX + thumbSize + additionWidth)) {
                            thumbX = (int) ev.getX() - thumbSize / 2;
                            if (thumbX < minThumbX()) {
                                thumbX = minThumbX();
                            } else if (thumbX > getMeasuredWidth() - selectorWidth) {
                                thumbX = getMeasuredWidth() - selectorWidth;
                            }
                        }
                        thumbDX = (int) (ev.getX() - thumbX);
                        pressed = pressedDelayed = true;
                        delegate.onSeekBarPressed(true);
                        if (Build.VERSION.SDK_INT >= 21 && hoverDrawable != null) {
                            hoverDrawable.setState(pressedState);
                            hoverDrawable.setHotspot(ev.getX(), ev.getY());
                        }
                        invalidate();
                        return true;
                    }
                }
            } else {
                if (pressed) {
                    thumbX = (int) (ev.getX() - thumbDX);
                    if (thumbX < minThumbX()) {
                        thumbX = minThumbX();
                    } else if (thumbX > getMeasuredWidth() - selectorWidth) {
                        thumbX = getMeasuredWidth() - selectorWidth;
                    }
                    if (reportChanges) {
                        if (twoSided) {
                            float w = (getMeasuredWidth() - selectorWidth) / 2;
                            if (thumbX >= w) {
                                setSeekBarDrag(false, (thumbX - w) / w);
                            } else {
                                setSeekBarDrag(false, -Math.max(0.01f, 1.0f - (w - thumbX) / w));
                            }
                        } else {
                            setSeekBarDrag(false, (float) thumbX / (float) (getMeasuredWidth() - selectorWidth));
                        }
                    }
                    int maxThumb = getMeasuredWidth() - selectorWidth;
                    if (maxThumb > 0) {
                        int bucket = Math.round(((float) thumbX / (float) maxThumb) * 20f);
                        if (lastHapticBucket != -1 && bucket != lastHapticBucket) {
                            com.th3nekit.finegram.core.ui.FGModernAndroidUI.hapticSegmentTick(this, true);
                        }
                        lastHapticBucket = bucket;
                    }
                    if (Build.VERSION.SDK_INT >= 21 && hoverDrawable != null) {
                        hoverDrawable.setHotspot(ev.getX(), ev.getY());
                    }
                    invalidate();
                    return true;
                }
            }
        }
        return false;
    }

    private int minThumbX() {
        return Math.max((int) (minProgress * (getMeasuredWidth() - selectorWidth)), 0);
    }

    public void setLineWidth(int dp) {
        lineWidthDp = dp;
    }

    int lastValue;
    private void setSeekBarDrag(boolean stop, float progress) {
        if (delegate != null) {
            delegate.onSeekBarDrag(stop, progress);
        }
        if (separatorsCount > 1) {
            int value = Math.round((separatorsCount - 1) * progress);
            if (!stop && value != lastValue) {
                AndroidUtilities.vibrateCursor(this);
            }
            lastValue = value;
        }
    }

    public float getProgress() {
        if (getMeasuredWidth() == 0) {
            return progressToSet;
        }
        return thumbX / (float) (getMeasuredWidth() - selectorWidth);
    }

    public void setProgress(float progress) {
        setProgress(progress, false);
    }

    public void setProgress(float progress, boolean animated) {
        if (getMeasuredWidth() == 0) {
            progressToSet = progress;
            return;
        }
        progressToSet = -100;
        int newThumbX;
        if (twoSided) {
            int w = getMeasuredWidth() - selectorWidth;
            float cx = w / 2;
            if (progress < 0) {
                newThumbX = (int) Math.ceil(cx + w / 2 * -(1.0f + progress));
            } else {
                newThumbX = (int) Math.ceil(cx + w / 2 * progress);
            }
        } else {
            newThumbX = (int) Math.ceil((getMeasuredWidth() - selectorWidth) * progress);
        }
        if (thumbX != newThumbX) {
            if (animated) {
                transitionThumbX = thumbX;
                transitionProgress = 0f;
            }
            thumbX = newThumbX;
            if (thumbX < minThumbX()) {
                thumbX = minThumbX();
            } else if (thumbX > getMeasuredWidth() - selectorWidth) {
                thumbX = getMeasuredWidth() - selectorWidth;
            }
            invalidate();
        }
    }

    public void setBufferedProgress(float progress) {
        bufferedProgress = progress;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        lastTimestampLabelWidth = getTimestampLabelWidth();
        textViewSwitcher.measure(MeasureSpec.makeMeasureSpec(lastTimestampLabelWidth, MeasureSpec.EXACTLY), 0);
        if (progressToSet != -100 && getMeasuredWidth() > 0) {
            setProgress(progressToSet);
            progressToSet = -100;
        }
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        int b = getMeasuredHeight() / 2 + AndroidUtilities.dp(14) + textViewSwitcher.getMeasuredHeight() / 2;
        int l = (selectorWidth / 2 + (lastDuration > 1000L * 60 * 10 ? AndroidUtilities.dp(42) : 0)) + AndroidUtilities.dp(25) + AndroidUtilities.dp(8)                              ;

        textViewSwitcher.layout(l, b - textViewSwitcher.getMeasuredHeight(), l + textViewSwitcher.getMeasuredWidth(), b);
    }

    @Override
    protected boolean verifyDrawable(Drawable who) {
        return super.verifyDrawable(who) || who == hoverDrawable;
    }

    public boolean isDragging() {
        return pressed;
    }

    public void setWavyProgress(boolean enabled, boolean playing) {
        if (wavyProgress == enabled && wavePlaying == playing) return;
        wavyProgress = enabled;
        wavePlaying = playing;
        musicWave.resetClock();
        invalidate();
    }

    public void setMaterialTrack(boolean enabled, int active, int track) {
        if (enabled) setOuterColor(active);
        if (materialTrack == enabled && materialTrackColor == track) {
            invalidate();
            return;
        }
        materialTrack = enabled;
        materialTrackColor = track;
        invalidate();
    }

    private void drawMaterialTrack(Canvas canvas) {
        long now = SystemClock.elapsedRealtime();
        long dt = Math.max(0, Math.min(48, now - lastUpdateTime));
        lastUpdateTime = now;
        boolean motion = isAttachedToWindow() && isShown() && hasWindowFocus() && SharedConfig.animationsEnabled()
                && !LiteMode.isPowerSaverApplied() && (Build.VERSION.SDK_INT < 26 || android.animation.ValueAnimator.areAnimatorsEnabled());
        boolean running = wavyProgress && musicWave.beginFrame(now, wavePlaying && !pressed, motion);
        boolean moving = false;
        if (transitionProgress < 1f) {
            transitionProgress = motion ? Math.min(1f, transitionProgress + dt / 225f) : 1f;
            moving = transitionProgress < 1f;
        }
        if (motion) moving |= materialPress.step(pressed ? 1f : 0f, dt / 1000f, .01f);
        else materialPress.snap(pressed ? 1f : 0f);

        final int color = outerPaint1.getColor();
        final float y = getMeasuredHeight() / 2f;
        final float left = selectorWidth / 2f, right = getMeasuredWidth() - selectorWidth / 2f;
        final float x = left + (transitionProgress < 1f
                ? AndroidUtilities.lerp((float) transitionThumbX, (float) thumbX, Easings.easeOutQuad.getInterpolation(transitionProgress))
                : thumbX);
        final float press = materialPress.value;
        final float thickness = AndroidUtilities.dpf2(wavyProgress ? 4 : 12);
        final float half = thickness / 2f;
        final float handle = AndroidUtilities.dpf2(4 - 1.5f * press) / 2f;
        final float handleHeight = AndroidUtilities.dpf2((wavyProgress ? 24 : 32) + 6 * press) / 2f;
        final float gap = handle + AndroidUtilities.dpf2(6);
        final float inner = wavyProgress ? half : AndroidUtilities.dpf2(2);

        final float rest = x + gap;
        if (rest < right) {
            innerPaint1.setColor(materialTrackColor);
            drawExpressiveTrackSegment(canvas, rest, y - half, right, y + half, inner, half, innerPaint1);
            float buffered = left + Math.min(1f, bufferedProgress) * (right - left);
            if (bufferedProgress > 0 && bufferedProgress < 1f && buffered > rest) {
                innerPaint1.setColor(ColorUtils.blendARGB(materialTrackColor, color, .22f));
                drawExpressiveTrackSegment(canvas, rest, y - half, buffered, y + half, inner, half, innerPaint1);
            }
            final float dot = AndroidUtilities.dpf2(2);
            if (right - rest > dot * 3) canvas.drawCircle(right - Math.max(half, dot), y, dot, outerPaint1);
        }
        final float done = x - gap;
        if (done > left) {
            if (wavyProgress) {
                musicWave.drawRunning(canvas, left + half, Math.max(left + half + 1, done - half), right - left, y,
                        AndroidUtilities.dpf2(40), AndroidUtilities.dpf2(3), thickness, color);
            } else {
                drawExpressiveTrackSegment(canvas, left, y - half, done, y + half, half, inner, outerPaint1);
            }
        }
        rect.set(x - handle, y - handleHeight, x + handle, y + handleHeight);
        canvas.drawRoundRect(rect, handle, handle, outerPaint1);
        drawTimestampLabel(canvas);
        if (running || moving) postInvalidateOnAnimation();
    }

    @Override
    protected void onDetachedFromWindow() {
        musicWave.resetClock();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (materialTrack && !twoSided && (timestamps == null || timestamps.isEmpty())) {
            drawMaterialTrack(canvas);
            return;
        }
        int thumbX = this.thumbX;
        if (!twoSided && separatorsCount > 1) {
            float step = (getMeasuredWidth() - selectorWidth) / ((float) separatorsCount - 1f);
            thumbX = (int) animatedThumbX.set(Math.round((thumbX) / step) * step);
        } else if (delegate != null && delegate.needVisuallyDivideSteps()) {
            float step = (getMeasuredWidth() - selectorWidth) / ((float) delegate.getStepsCount() - 1f);
            thumbX = (int) (Math.round((thumbX) / step) * step);
        }
        int y = (getMeasuredHeight() - thumbSize) / 2;
        innerPaint1.setColor(getThemedColor(Theme.key_player_progressBackground));

        float centerY = getMeasuredHeight() / 2f;
        float left = selectorWidth / 2f, right = getMeasuredWidth() - selectorWidth / 2f;
        float top = centerY - AndroidUtilities.dp(lineWidthDp) / 2f, bottom = centerY + AndroidUtilities.dp(lineWidthDp) / 2f;

        boolean wave = wavyProgress && !twoSided;
        boolean expressive = !wave && (timestamps == null || timestamps.isEmpty())
                && com.th3nekit.finegram.preferences.helpers.FGM3Expressive.isExpressiveListsEnabled();
        if (expressive) {
            drawExpressiveSlider(canvas, thumbX, centerY, left, right);
            drawTimestampLabel(canvas);
            return;
        }
        waveEnd = left + thumbX - dp(8);
        boolean animateWave = wave && musicWave.beginFrame(SystemClock.elapsedRealtime(), wavePlaying && !pressed,
                isAttachedToWindow() && isShown() && hasWindowFocus() && SharedConfig.animationsEnabled()
                        && !LiteMode.isPowerSaverApplied() && (Build.VERSION.SDK_INT < 26 || android.animation.ValueAnimator.areAnimatorsEnabled()));
        float inactiveStart = wave ? Math.min(right, left + thumbX + dp(8)) : left;

        rect.set(inactiveStart, top, right, bottom);
        drawProgressBar(canvas, rect, innerPaint1);
        if (bufferedProgress > 0) {
            innerPaint1.setColor(getThemedColor(Theme.key_player_progressCachedBackground));
            rect.set(inactiveStart, top, selectorWidth / 2f + bufferedProgress * (getMeasuredWidth() - selectorWidth), bottom);
            drawProgressBar(canvas, rect, innerPaint1);
        }
        if (twoSided) {
            canvas.drawRect(getMeasuredWidth() / 2 - AndroidUtilities.dp(1), getMeasuredHeight() / 2 - AndroidUtilities.dp(6), getMeasuredWidth() / 2 + AndroidUtilities.dp(1), getMeasuredHeight() / 2 + AndroidUtilities.dp(6), outerPaint1);
            if (thumbX > (getMeasuredWidth() - selectorWidth) / 2) {
                canvas.drawRect(getMeasuredWidth() / 2, getMeasuredHeight() / 2 - AndroidUtilities.dp(1), selectorWidth / 2 + thumbX, getMeasuredHeight() / 2 + AndroidUtilities.dp(1), outerPaint1);
            } else {
                canvas.drawRect(thumbX + selectorWidth / 2, getMeasuredHeight() / 2 - AndroidUtilities.dp(1), getMeasuredWidth() / 2, getMeasuredHeight() / 2 + AndroidUtilities.dp(1), outerPaint1);
            }
        } else {
            if (minProgress >= 0) {
                rect.set(left + minProgress * (right - left), top, left + thumbX, bottom);
                drawProgressBar(canvas, rect, outerPaint1);
                int wasAlpha = outerPaint1.getAlpha();
                rect.set(left, top, left + minProgress * (right - left), bottom);
                outerPaint1.setAlpha((int) (0.50f * wasAlpha));
                drawProgressBar(canvas, rect, outerPaint1);
                outerPaint1.setAlpha(wasAlpha);
            } else {
                rect.set(left, top, left + thumbX, bottom);
                drawProgressBar(canvas, rect, outerPaint1);
            }
        }

        if (hoverDrawable != null) {
            int dx = thumbX + selectorWidth / 2 - AndroidUtilities.dp(16);
            int dy = y + thumbSize / 2 - AndroidUtilities.dp(16);
            hoverDrawable.setBounds(dx, dy, dx + AndroidUtilities.dp(32), dy + AndroidUtilities.dp(32));
            hoverDrawable.draw(canvas);
        }
        boolean needInvalidate = false;
        int newRad = AndroidUtilities.dp(pressed ? 8 : 6);
        long newUpdateTime = SystemClock.elapsedRealtime();
        long dt = newUpdateTime - lastUpdateTime;
        if (dt > 18) {
            dt = 16;
        }
        if (currentRadius != newRad) {
            if (currentRadius < newRad) {
                currentRadius += AndroidUtilities.dp(1) * (dt / 60.0f);
                if (currentRadius > newRad) {
                    currentRadius = newRad;
                }
            } else {
                currentRadius -= AndroidUtilities.dp(1) * (dt / 60.0f);
                if (currentRadius < newRad) {
                    currentRadius = newRad;
                }
            }
            needInvalidate = true;
        }
        if (transitionProgress < 1f) {
            transitionProgress += dt / 225f;
            if (transitionProgress < 1f) {
                needInvalidate = true;
            } else {
                transitionProgress = 1f;
            }
        }

        if (transitionProgress < 1f) {
            final float oldCircleProgress = 1f - Easings.easeInQuad.getInterpolation(Math.min(1f, transitionProgress * 3f));
            final float newCircleProgress = Easings.easeOutQuad.getInterpolation(transitionProgress);
            if (oldCircleProgress > 0f) {
                canvas.drawCircle(transitionThumbX + selectorWidth / 2, y + thumbSize / 2, currentRadius * oldCircleProgress, outerPaint1);
            }
            canvas.drawCircle(thumbX + selectorWidth / 2, y + thumbSize / 2, currentRadius * newCircleProgress, outerPaint1);
        } else {
            canvas.drawCircle(thumbX + selectorWidth / 2, y + thumbSize / 2, currentRadius, outerPaint1);
        }

        drawTimestampLabel(canvas);

        if (needInvalidate) {
            postInvalidateOnAnimation();
        } else if (animateWave) {
            postInvalidateDelayed(33 - SystemClock.uptimeMillis() % 33);
        }
    }

    private final Path m3TrackPath = new Path();
    private final float[] m3Radii = new float[8];

    private void drawExpressiveTrackSegment(Canvas canvas, float l, float t, float r, float b, float leftR, float rightR, Paint paint) {
        if (r - l <= AndroidUtilities.dpf2(1f)) {
            return;
        }
        float maxR = Math.min((b - t) * 0.5f, (r - l) * 0.5f);
        float lr = Math.min(leftR, maxR);
        float rr = Math.min(rightR, maxR);
        m3Radii[0] = m3Radii[1] = lr;
        m3Radii[2] = m3Radii[3] = rr;
        m3Radii[4] = m3Radii[5] = rr;
        m3Radii[6] = m3Radii[7] = lr;
        rect.set(l, t, r, b);
        m3TrackPath.rewind();
        m3TrackPath.addRoundRect(rect, m3Radii, Path.Direction.CW);
        canvas.drawPath(m3TrackPath, paint);
    }

    private void drawExpressiveSlider(Canvas canvas, int thumbX, float centerY, float left, float right) {
        float trackHalf = AndroidUtilities.dpf2(4.25f);
        float tTop = centerY - trackHalf;
        float tBot = centerY + trackHalf;
        float outerR = trackHalf;
        float innerR = AndroidUtilities.dpf2(2f);
        float thumbCenter = left + thumbX;

        boolean needInvalidate = false;
        long now = SystemClock.elapsedRealtime();
        long dt = now - lastUpdateTime;
        if (dt > 18) dt = 16;
        lastUpdateTime = now;

        float targetPress = pressed ? 1f : 0f;
        float targetRad = AndroidUtilities.dp(pressed ? 8 : 6);
        if (currentRadius != targetRad) {
            float step = AndroidUtilities.dp(1) * (dt / 60.0f);
            if (currentRadius < targetRad) {
                currentRadius = Math.min(targetRad, currentRadius + step);
            } else {
                currentRadius = Math.max(targetRad, currentRadius - step);
            }
            needInvalidate = true;
        }
        float pressFrac = Utilities.clamp((currentRadius - AndroidUtilities.dp(6)) / Math.max(1f, AndroidUtilities.dp(2)), 0f, 1f);
        if (transitionProgress < 1f) {
            transitionProgress = Math.min(1f, transitionProgress + dt / 225f);
            if (transitionProgress < 1f) needInvalidate = true;
        }

        float handleHalfW = AndroidUtilities.lerp(AndroidUtilities.dpf2(2f), AndroidUtilities.dpf2(1.75f), pressFrac);
        float handleHalfH = AndroidUtilities.lerp(AndroidUtilities.dpf2(12f), AndroidUtilities.dpf2(13.5f), pressFrac);
        float gap = AndroidUtilities.dpf2(5f);

        float leftSegEnd = Math.min(right, thumbCenter - handleHalfW - gap);
        float rightSegStart = Math.max(left, thumbCenter + handleHalfW + gap);

        int bgColor = getThemedColor(Theme.key_player_progressBackground);
        if (android.graphics.Color.alpha(bgColor) < 48) {
            bgColor = ColorUtils.setAlphaComponent(outerPaint1.getColor(), 56);
        }
        innerPaint1.setColor(bgColor);

        if (twoSided) {
            float mid = (left + right) * 0.5f;
            if (leftSegEnd > left) {
                drawExpressiveTrackSegment(canvas, left, tTop, leftSegEnd, tBot, outerR, innerR, innerPaint1);
            }
            if (right > rightSegStart) {
                drawExpressiveTrackSegment(canvas, rightSegStart, tTop, right, tBot, innerR, outerR, innerPaint1);
            }
            if (thumbCenter > mid) {
                float aL = mid;
                float aR = Math.min(right, thumbCenter - handleHalfW - gap);
                if (aR > aL) {
                    drawExpressiveTrackSegment(canvas, aL, tTop, aR, tBot, innerR, innerR, outerPaint1);
                }
            } else if (thumbCenter < mid) {
                float aL = Math.max(left, thumbCenter + handleHalfW + gap);
                float aR = mid;
                if (aR > aL) {
                    drawExpressiveTrackSegment(canvas, aL, tTop, aR, tBot, innerR, innerR, outerPaint1);
                }
            }
        } else {
            if (right > rightSegStart) {
                drawExpressiveTrackSegment(canvas, rightSegStart, tTop, right, tBot, innerR, outerR, innerPaint1);
            }
            if (bufferedProgress > 0) {
                innerPaint1.setColor(getThemedColor(Theme.key_player_progressCachedBackground));
                float bufRight = Math.min(right, left + bufferedProgress * (right - left));
                if (bufRight > rightSegStart) {
                    drawExpressiveTrackSegment(canvas, rightSegStart, tTop, bufRight, tBot, innerR, outerR, innerPaint1);
                }
            }
            if (leftSegEnd > left) {
                if (minProgress >= 0) {
                    float minX = Math.min(leftSegEnd, left + minProgress * (right - left));
                    int wasAlpha = outerPaint1.getAlpha();
                    outerPaint1.setAlpha((int) (0.50f * wasAlpha));
                    drawExpressiveTrackSegment(canvas, left, tTop, minX, tBot, outerR, innerR, outerPaint1);
                    outerPaint1.setAlpha(wasAlpha);
                    if (leftSegEnd > minX) {
                        drawExpressiveTrackSegment(canvas, minX, tTop, leftSegEnd, tBot, innerR, innerR, outerPaint1);
                    }
                } else {
                    drawExpressiveTrackSegment(canvas, left, tTop, leftSegEnd, tBot, outerR, innerR, outerPaint1);
                }
            }
        }

        if (hoverDrawable != null && (pressed || pressFrac > 0.01f)) {
            int dx = (int) (thumbCenter - AndroidUtilities.dp(16));
            int dy = (int) (centerY - AndroidUtilities.dp(16));
            hoverDrawable.setBounds(dx, dy, dx + AndroidUtilities.dp(32), dy + AndroidUtilities.dp(32));
            hoverDrawable.draw(canvas);
        }

        rect.set(thumbCenter - handleHalfW, centerY - handleHalfH, thumbCenter + handleHalfW, centerY + handleHalfH);
        canvas.drawRoundRect(rect, handleHalfW, handleHalfW, outerPaint1);

        if (needInvalidate) {
            postInvalidateOnAnimation();
        }
    }

    private ArrayList<Pair<Float, CharSequence>> timestamps;
    private CharSequence lastCaption;
    private long lastDuration;

    private float timestampsAppearing = 0;
    private long lastTimestampsAppearingUpdate;
    private final float TIMESTAMP_GAP = 1f;
    private static float[] tmpRadii;
    private static Path tmpPath;

    private int currentTimestamp = -1, lastTimestamp = -1;
    private StaticLayout[] timestampLabel;
    private TextPaint timestampLabelPaint;
    private float timestampChangeT = 1;
    private int timestampChangeDirection;
    private long lastTimestampUpdate;
    private float lastWidth = -1;

    private RectF rect = new RectF();

    public void clearTimestamps() {
        timestamps = null;
        currentTimestamp = -1;
        timestampsAppearing = 0;
        if (timestampLabel != null) {
            timestampLabel[0] = timestampLabel[1] = null;
        }
        lastCaption = null;
        lastDuration = -1;
    }

    public void updateTimestamps(MessageObject messageObject, Long duration) {
        if (messageObject == null) {
            clearTimestamps();
            return;
        }
        if (duration == null) {
            duration = (long) messageObject.getDuration() * 1000L;
        }
        if (duration == null || duration < 0) {
            clearTimestamps();
            return;
        }
        CharSequence text = messageObject.caption;
        if (messageObject.isYouTubeVideo()) {
            if (messageObject.youtubeDescription == null && messageObject.messageOwner.media.webpage.description != null) {
                messageObject.youtubeDescription = SpannableString.valueOf(messageObject.messageOwner.media.webpage.description);
                MessageObject.addUrlsByPattern(messageObject.isOut(), messageObject.youtubeDescription, false, 3, (int) (long) duration, false);
            }
            text = messageObject.youtubeDescription;
        }
        final boolean textChanged = text != lastCaption;
        if (!textChanged && lastDuration == duration) {
            return;
        }
        lastCaption = text;
        lastDuration = duration * 10;

        final int timestampLabelWidth = getTimestampLabelWidth();
        if (timestampLabelWidth != lastTimestampLabelWidth) {
            requestLayout();
        }

        if (!(text instanceof Spanned)) {
            timestamps = null;
            currentTimestamp = -1;
            timestampsAppearing = 0;
            if (timestampLabel != null) {
                timestampLabel[0] = timestampLabel[1] = null;
            }
            return;
        }
        Spanned spanned = (Spanned) text;
        URLSpanNoUnderline[] links;
        try {
            links = spanned.getSpans(0, spanned.length(), URLSpanNoUnderline.class);
        } catch (Exception e) {
            FileLog.e(e);
            timestamps = null;
            currentTimestamp = -1;
            timestampsAppearing = 0;
            if (timestampLabel != null) {
                timestampLabel[0] = timestampLabel[1] = null;
            }
            return;
        }
        timestamps = new ArrayList<>();
        if (textChanged) {
            timestampsAppearing = 0;
        }

        if (timestampLabelPaint == null) {
            timestampLabelPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            timestampLabelPaint.setTextSize(AndroidUtilities.dp(12));
            timestampLabelPaint.setColor(0xffffffff);
        }
        for (int i = 0; i < links.length; ++i) {
            URLSpanNoUnderline link = links[i];
            if (link != null && link.getURL() != null && link.label != null && link.getURL().startsWith("audio?")) {
                Integer seconds = Utilities.parseInt(link.getURL().substring(6));
                if (seconds != null && seconds >= 0) {
                    float position = seconds * 1000L / (float) duration;
                    String label = link.label;
                    SpannableStringBuilder builder = new SpannableStringBuilder(label);
                    Emoji.replaceEmoji(builder, timestampLabelPaint.getFontMetricsInt(), false);
                    timestamps.add(new Pair<>(position, builder));
                }
            }
        }
        Collections.sort(timestamps, (a, b) -> {
            if (a.first > b.first) {
                return 1;
            } else if (b.first > a.first) {
                return -1;
            } else {
                return 0;
            }
        });
    }

    private void drawProgressBar(Canvas canvas, RectF rect, Paint paint) {
        if (rect.right <= rect.left) return;
        if (wavyProgress && !twoSided && paint == outerPaint1) {
            drawWaveProgress(canvas, rect, paint);
            return;
        }
        float radius = AndroidUtilities.dp(2);
        if (timestamps == null || timestamps.isEmpty()) {
            canvas.drawRoundRect(rect, radius, radius, paint);
        } else {
            float lineWidth = rect.bottom - rect.top;
            float left = selectorWidth / 2f;
            float right = getMeasuredWidth() - selectorWidth / 2f;
            AndroidUtilities.rectTmp.set(rect);
            float halfGap = AndroidUtilities.dp(TIMESTAMP_GAP * timestampsAppearing) / 2f;
            if (tmpPath == null) {
                tmpPath = new Path();
            }
            tmpPath.reset();
            float minDur = AndroidUtilities.dp(4) / (right - left);
            int start = -1, end = -1;
            for (int i = 0; i < timestamps.size(); ++i) {
                if (timestamps.get(i).first >= minDur) {
                    start = i;
                    break;
                }
            }
            if (start < 0) {
                start = 0;
            }
            for (int i = timestamps.size() - 1; i >= 0; --i) {
                if (1f - timestamps.get(i).first >= minDur) {
                    end = i + 1;
                    break;
                }
            }
            if (end < 0) {
                end = timestamps.size();
            }
            boolean first = true;
            for (int i = start; i <= end; ++i) {
                float from = i == start ? 0 : timestamps.get(i - 1).first;
                float to = i == end ? 1 : timestamps.get(i).first;
                while (i != end && i != 0 && i < timestamps.size() - 1 && timestamps.get(i).first - from <= minDur) {
                    i++;
                    to = timestamps.get(i).first;
                }

                AndroidUtilities.rectTmp.left = AndroidUtilities.lerp(left, right, from) + (i > 0 ? halfGap : 0);
                AndroidUtilities.rectTmp.right = AndroidUtilities.lerp(left, right, to) - (i < end ? halfGap : 0);

                boolean last;
                if (last = AndroidUtilities.rectTmp.right > rect.right) {
                    AndroidUtilities.rectTmp.right = rect.right;
                }
                if (AndroidUtilities.rectTmp.right < rect.left) {
                    continue;
                }
                if (AndroidUtilities.rectTmp.left < rect.left) {
                    AndroidUtilities.rectTmp.left = rect.left;
                }

                if (tmpRadii == null) {
                    tmpRadii = new float[8];
                }
                if (i == start || last && AndroidUtilities.rectTmp.left >= rect.left) {
                    tmpRadii[0] = tmpRadii[1] = tmpRadii[6] = tmpRadii[7] = radius;
                    tmpRadii[2] = tmpRadii[3] = tmpRadii[4] = tmpRadii[5] = radius * 0.7f * timestampsAppearing;
                } else if (i >= end) {
                    tmpRadii[0] = tmpRadii[1] = tmpRadii[6] = tmpRadii[7] = radius * 0.7f * timestampsAppearing;
                    tmpRadii[2] = tmpRadii[3] = tmpRadii[4] = tmpRadii[5] = radius;
                } else {
                    tmpRadii[0] = tmpRadii[1] = tmpRadii[6] = tmpRadii[7] =
                    tmpRadii[2] = tmpRadii[3] = tmpRadii[4] = tmpRadii[5] = radius * 0.7f * timestampsAppearing;
                }
                tmpPath.addRoundRect(AndroidUtilities.rectTmp, tmpRadii, Path.Direction.CW);

                if (last) {
                    break;
                }
            }
            canvas.drawPath(tmpPath, paint);
        }
    }

    private void drawWaveProgress(Canvas canvas, RectF rect, Paint paint) {
        float origin = selectorWidth / 2f;
        float width = getMeasuredWidth() - selectorWidth;
        float start = rect.left;
        float end = Math.min(rect.right, waveEnd);
        float gap = dp(TIMESTAMP_GAP * timestampsAppearing) / 2f;
        if (timestamps != null) {
            for (int i = 0; i < timestamps.size(); i++) {
                float boundary = origin + timestamps.get(i).first * width;
                if (boundary + gap <= start) continue;
                if (boundary - gap >= end) break;
                musicWave.draw(canvas, start, Math.min(end, boundary - gap), rect.centerY(), origin, waveEnd,
                        AndroidUtilities.density, rect.height(), paint);
                start = Math.max(start, boundary + gap);
            }
        }
        musicWave.draw(canvas, start, end, rect.centerY(), origin, waveEnd,
                AndroidUtilities.density, rect.height(), paint);
    }

    private int timestampIndex = -1;
    private void setTimestampIndex(int index) {
        if (timestampIndex != index) {
            timestampIndex = index;

            if (timestampIndex >= 0 && timestampIndex < timestamps.size()) {
                CharSequence label = timestamps.get(timestampIndex).second;
                textViewSwitcher.setText(label);
            }
        }
    }

    private int lastTimestampLabelWidth;
    private int getTimestampLabelWidth() {
        float left = selectorWidth / 2f + (lastDuration > 1000L * 60 * 10 ? AndroidUtilities.dp(42) : 0);
        float right = getMeasuredWidth() - selectorWidth / 2f - (lastDuration > 1000L * 60 * 10 ? AndroidUtilities.dp(42) : 0);
        return (int) (Math.abs(left - right) - AndroidUtilities.dp(16 + 50));
    }

    private void drawTimestampLabel(Canvas canvas) {
        if (timestamps == null || timestamps.isEmpty()) {
            return;
        }

        float progress = getProgress();

        int timestampIndex = -1;
        for (int i = timestamps.size() - 1; i >= 0; --i) {
            if (timestamps.get(i).first - 0.001f <= progress) {
                timestampIndex = i;
                break;
            }
        }
        setTimestampIndex(timestampIndex);

        if (timestampLabel == null) {
            timestampLabel = new StaticLayout[2];
        }

        float left = selectorWidth / 2f + (lastDuration > 1000L * 60 * 10 ? AndroidUtilities.dp(42) : 0);
        float right = getMeasuredWidth() - selectorWidth / 2f - (lastDuration > 1000L * 60 * 10 ? AndroidUtilities.dp(42) : 0);
        float width = Math.abs(left - right) - AndroidUtilities.dp(16 + 50);

        if (lastWidth > 0 && Math.abs(lastWidth - width) > 0.01f) {
            if (timestampLabel[0] != null) {
                timestampLabel[0] = makeStaticLayout(timestampLabel[0].getText(), (int) width);
            }
            if (timestampLabel[1] != null) {
                timestampLabel[1] = makeStaticLayout(timestampLabel[1].getText(), (int) width);
            }
        }
        lastWidth = width;

        if (timestampIndex != currentTimestamp) {
            timestampLabel[1] = timestampLabel[0];
            if (pressed) {
                AndroidUtilities.vibrateCursor(this);
            }
            if (timestampIndex >= 0 && timestampIndex < timestamps.size()) {
                CharSequence label = timestamps.get(timestampIndex).second;
                if (label == null) {
                    timestampLabel[0] = null;
                } else {
                    timestampLabel[0] = makeStaticLayout(label, (int) width);
                }
            } else {
                timestampLabel[0] = null;
            }
            timestampChangeT = 0;
            if (timestampIndex == -1) {
                timestampChangeDirection = -1;
            } else if (currentTimestamp == -1) {
                timestampChangeDirection = 1;
            } else if (timestampIndex < currentTimestamp) {
                timestampChangeDirection = -1;
            } else if (timestampIndex > currentTimestamp) {
                timestampChangeDirection = 1;
            }
            lastTimestamp = currentTimestamp;
            currentTimestamp = timestampIndex;
        }
        if (timestampChangeT < 1f) {
            long tx = Math.min(17, Math.abs(SystemClock.elapsedRealtime() - lastTimestampUpdate));
            float duration = timestamps.size() > 8 ? 160f : 220f;
            timestampChangeT = Math.min(timestampChangeT + tx / duration, 1);
            invalidate();
            lastTimestampUpdate = SystemClock.elapsedRealtime();
        }
        if (timestampsAppearing < 1f) {
            long tx = Math.min(17, Math.abs(SystemClock.elapsedRealtime() - lastTimestampUpdate));
            timestampsAppearing = Math.min(timestampsAppearing + tx / 200f, 1);
            invalidate();
            lastTimestampsAppearingUpdate = SystemClock.elapsedRealtime();
        }
        float changeT = CubicBezierInterpolator.DEFAULT.getInterpolation(timestampChangeT);

        canvas.save();
        float bottom = getMeasuredHeight() / 2f + AndroidUtilities.dp(14);
        canvas.translate(left + AndroidUtilities.dp(25), bottom);
        timestampLabelPaint.setColor(getThemedColor(Theme.key_player_time));
        if (timestampLabel[1] != null) {
            canvas.save();
            if (timestampChangeDirection != 0) {
                canvas.translate(AndroidUtilities.dp(8) + AndroidUtilities.dp(16) * -timestampChangeDirection * changeT, 0);
            }
            canvas.translate(0, -timestampLabel[1].getHeight() / 2f);
            timestampLabelPaint.setAlpha((int) (255 * (1f - changeT) * timestampsAppearing));
            canvas.restore();
        }
        if (timestampLabel[0] != null) {
            canvas.save();
            if (timestampChangeDirection != 0) {
                canvas.translate(AndroidUtilities.dp(8) + AndroidUtilities.dp(16) * timestampChangeDirection * (1f - changeT), 0);
            }
            canvas.translate(0, -timestampLabel[0].getHeight() / 2f);
            timestampLabelPaint.setAlpha((int) (255 * changeT * timestampsAppearing));
            canvas.restore();
        }
        canvas.restore();
    }

    private StaticLayout makeStaticLayout(CharSequence text, int width) {
        if (timestampLabelPaint == null) {
            timestampLabelPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            timestampLabelPaint.setTextSize(AndroidUtilities.dp(12));
        }
        timestampLabelPaint.setColor(getThemedColor(Theme.key_player_time));
        if (text == null) {
            text = "";
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return StaticLayout.Builder.obtain(text, 0, text.length(), timestampLabelPaint, width)
                    .setMaxLines(1)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setEllipsize(TextUtils.TruncateAt.END)
                    .setEllipsizedWidth(Math.min(AndroidUtilities.dp(400), width))
                    .build();
        } else {
            return new StaticLayout(
                    text,
                    0,
                    text.length(),
                    timestampLabelPaint,
                    width,
                    Layout.Alignment.ALIGN_CENTER,
                    1,
                    0,
                    false,
                    TextUtils.TruncateAt.END,
                    Math.min(AndroidUtilities.dp(400), (int) width)
            );
        }
    }

    public SeekBarAccessibilityDelegate getSeekBarAccessibilityDelegate() {
        return seekBarAccessibilityDelegate;
    }

    private int getThemedColor(int key) {
        return Theme.getColor(key, resourcesProvider);
    }
}
