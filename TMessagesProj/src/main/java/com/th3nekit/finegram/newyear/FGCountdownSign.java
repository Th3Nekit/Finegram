/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.newyear;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.view.View;
import android.view.ViewTreeObserver;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;

import java.util.Calendar;

@SuppressLint("ViewConstructor")
public final class FGCountdownSign extends View implements ViewTreeObserver.OnPreDrawListener {

    public interface Header {
        boolean place(FGCountdownSign sign);
    }

    private static final int SIGN_COLOR = 0xFFB3261E;
    private static final int WIRE_COLOR = 0xFF3E5B3E;

    private final Header header;
    private final FGSignSpot spot = new FGSignSpot();
    private final AnimatedFloat shown = new AnimatedFloat(this, 160, CubicBezierInterpolator.EASE_OUT);
    private final AnimatedFloat expanded = new AnimatedFloat(this, 260, CubicBezierInterpolator.EASE_OUT_QUINT);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint wire = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint timePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint labelPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final char[] time = {'0', '0', ':', '0', '0', ':', '0', '0'};
    private final Runnable tick = this::tick;
    private final String label;
    private final float digitWidth;
    private final float colonWidth;
    private final float compactWidth;
    private final float fullWidth;

    private ViewTreeObserver observer;
    private long second = Long.MIN_VALUE;
    private boolean eve;
    private boolean midnightPosted;
    private boolean allowed;
    private boolean garland;
    private int side = FGSignSpot.NONE;
    private float start;
    private float end;
    private float top;
    private float fade;
    private float clear;

    public FGCountdownSign(Context context, Header header) {
        super(context);
        this.header = header;
        label = LocaleController.getString(R.string.FG_NY_Countdown_Sign);
        timePaint.setTypeface(AndroidUtilities.bold());
        timePaint.setTextSize(dp(11));
        timePaint.setTextAlign(Paint.Align.CENTER);
        timePaint.setColor(Color.WHITE);
        labelPaint.setTypeface(AndroidUtilities.bold());
        labelPaint.setTextSize(dp(8.5f));
        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setColor(Color.WHITE);
        wire.setStyle(Paint.Style.STROKE);
        wire.setStrokeWidth(dp(1.2f));
        wire.setStrokeCap(Paint.Cap.ROUND);
        float widest = 0f;
        for (char digit = '0'; digit <= '9'; digit++) {
            widest = Math.max(widest, timePaint.measureText(String.valueOf(digit)));
        }
        digitWidth = widest;
        colonWidth = timePaint.measureText(":");
        final float timeWidth = digitWidth * 6 + colonWidth * 2;
        compactWidth = timeWidth + dp(14);
        fullWidth = Math.max(timeWidth, labelPaint.measureText(label)) + dp(18);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public void place(float start, float end, float top, float titleLeft, float titleRight, boolean moving, boolean garland, float fade) {
        this.start = start;
        this.end = end;
        this.top = top;
        this.garland = garland;
        this.fade = fade;
        clear = 1f;
        spot.choose(start, end, titleLeft, titleRight, compactWidth + dp(14), fullWidth + dp(14), dp(4), moving);
    }

    public void avoid(float left, float right, float alpha) {
        if (right <= left || alpha <= 0f || side == FGSignSpot.NONE) return;
        final float width = width(expanded.get());
        final float x = signLeft(width);
        clear = Math.min(clear, FGSignSpot.clearance(x, x + width, left, right, Math.min(1f, alpha), dp(3)));
    }

    private float width(float expand) {
        return lerp(compactWidth, fullWidth, expand);
    }

    private float signLeft(float width) {
        return side == FGSignSpot.RIGHT ? end - dp(4) - width : start + dp(6);
    }

    @Override
    public boolean onPreDraw() {
        final long now = System.currentTimeMillis();
        boolean changed = refreshTime(now);
        final float oldStart = start, oldEnd = end, oldTop = top, oldFade = fade, oldClear = clear;
        final int oldSpot = spot.side;
        final boolean oldWide = spot.wide, oldAllowed = allowed, oldGarland = garland;
        allowed = eve && NewYear.countdown() && header.place(this);
        if (allowed) {
            changed |= oldStart != start || oldEnd != end || oldTop != top || oldFade != fade || Math.abs(oldClear - clear) > 0.004f
                    || oldSpot != spot.side || oldWide != spot.wide || oldGarland != garland;
        }
        if (changed && (allowed || oldAllowed) || oldAllowed != allowed) invalidate();
        return true;
    }

    private boolean refreshTime(long now) {
        if (now / 1000 == second) return false;
        second = now / 1000;
        final Calendar calendar = Calendar.getInstance();
        eve = calendar.get(Calendar.MONTH) == Calendar.DECEMBER && calendar.get(Calendar.DAY_OF_MONTH) == 31;
        if (!eve) return true;
        final Calendar midnight = (Calendar) calendar.clone();
        midnight.add(Calendar.DAY_OF_MONTH, 1);
        midnight.set(Calendar.HOUR_OF_DAY, 0);
        midnight.set(Calendar.MINUTE, 0);
        midnight.set(Calendar.SECOND, 0);
        midnight.set(Calendar.MILLISECOND, 0);
        final long remaining = Math.max(0, midnight.getTimeInMillis() - calendar.getTimeInMillis());
        final int seconds = (int) (remaining / 1000);
        put(0, seconds / 3600);
        put(3, seconds / 60 % 60);
        put(6, seconds % 60);
        if (NewYear.countdown()) {
            if (remaining <= 1000 && !midnightPosted) {
                midnightPosted = true;
                AndroidUtilities.runOnUIThread(this::celebrate, remaining);
            }
            scheduleTick(now);
        }
        return true;
    }

    private void scheduleTick(long now) {
        removeCallbacks(tick);
        postDelayed(tick, 1000 - now % 1000 + 4);
    }

    private void tick() {
        final long now = System.currentTimeMillis();
        if (now / 1000 == second) {
            scheduleTick(now);
        } else {
            invalidate();
        }
    }

    private void celebrate() {
        midnightPosted = false;
        if (isAttachedToWindow() && getContext() instanceof Activity && FGNewYearMoments.claimMidnight()) {
            FGFireworksView.show((Activity) getContext());
        }
    }

    private void put(int index, int value) {
        time[index] = (char) ('0' + value / 10);
        time[index + 1] = (char) ('0' + value % 10);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        final boolean settled = allowed && side == spot.side && side != FGSignSpot.NONE;
        float alpha = shown.set(settled);
        if (alpha <= 0f && side != spot.side) {
            side = allowed ? spot.side : FGSignSpot.NONE;
            expanded.set(spot.wide ? 1f : 0f, true);
            if (side != FGSignSpot.NONE) postInvalidateOnAnimation();
            return;
        }
        if (side == FGSignSpot.NONE) return;
        final float expand = expanded.set(settled ? spot.wide ? 1f : 0f : expanded.get());
        alpha *= fade * clear;
        if (alpha <= 0f) return;

        final float width = width(expand);
        final float height = lerp((float) dp(20), (float) dp(30), expand);
        final float left = signLeft(width);
        final float y = top + dp(garland ? 20 : 12);
        final float center = left + width / 2f;
        wire.setColor(WIRE_COLOR);
        wire.setAlpha((int) (200 * alpha));
        for (int direction = -1; direction <= 1; direction += 2) {
            final float x = center + direction * width / 4f;
            canvas.drawLine(x, garland ? FGGarland.wireY(x, dp(6), getWidth() - dp(6), top) : top, x, y, wire);
        }
        rect.set(left, y, left + width, y + height);
        fill.setColor(SIGN_COLOR);
        fill.setAlpha((int) (240 * alpha));
        canvas.drawRoundRect(rect, dp(9), dp(9), fill);
        final float labelAlpha = Math.max(0f, expand * 2f - 1f);
        if (labelAlpha > 0f) {
            labelPaint.setAlpha((int) (200 * alpha * labelAlpha));
            canvas.drawText(label, center, y + dp(11), labelPaint);
        }
        timePaint.setAlpha((int) (255 * alpha));
        final float baseline = y + lerp((float) dp(14), (float) dp(24), expand);
        float x = center - (digitWidth * 6 + colonWidth * 2) / 2f;
        for (int i = 0; i < time.length; i++) {
            final float cell = time[i] == ':' ? colonWidth : digitWidth;
            canvas.drawText(time, i, 1, x + cell / 2f, baseline, timePaint);
            x += cell;
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        observer = getViewTreeObserver();
        observer.addOnPreDrawListener(this);
        second = Long.MIN_VALUE;
    }

    @Override
    protected void onDetachedFromWindow() {
        if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(this);
        getViewTreeObserver().removeOnPreDrawListener(this);
        observer = null;
        removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }
}
