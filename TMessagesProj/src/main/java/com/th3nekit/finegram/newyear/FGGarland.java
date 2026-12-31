/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.newyear;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.view.HapticFeedbackConstants;
import android.view.View;

import androidx.core.graphics.ColorUtils;

import com.th3nekit.finegram.core.ui.FGLiveLayer;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;

import java.util.Calendar;

public final class FGGarland {

    private static final int[] FESTIVE = {0xFFFF4D4D, 0xFFFFC542, 0xFF3DDC84, 0xFF4DA6FF, 0xFFFF6FD8};
    private static final int BULBS_PER_SPAN = 5;
    private static final int MAX_BULBS = 64;

    private final View host;
    private final Paint wire = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint signText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final float[] bulbX = new float[MAX_BULBS];
    private final float[] bulbY = new float[MAX_BULBS];
    private final float[] bulbAngle = new float[MAX_BULBS];
    private final long[] flashAt = new long[MAX_BULBS];
    private final int[] colors = new int[FESTIVE.length];
    private RadialGradient[] glows;
    private int glowAccent;
    private int bulbCount;
    private boolean firedCheck;

    private final FGLiveLayer layer;
    private float left, right, top, alpha;
    private float roomLeft, roomRight, signX = Float.NaN;
    private boolean showGarland, showCountdown;

    public FGGarland(View host) {
        this.host = host;
        layer = new FGLiveLayer(host, 33, this::paint);
        wire.setStyle(Paint.Style.STROKE);
        wire.setStrokeWidth(AndroidUtilities.dp(1.2f));
        wire.setStrokeCap(Paint.Cap.ROUND);
        signText.setTypeface(AndroidUtilities.bold());
        signText.setTextSize(AndroidUtilities.dp(11));
        signText.setTextAlign(Paint.Align.CENTER);
    }

    private void prepareColors() {
        int accent = Theme.getColor(Theme.key_featuredStickers_addButton);
        if (glows != null && accent == glowAccent) return;
        glowAccent = accent;
        System.arraycopy(FESTIVE, 0, colors, 0, FESTIVE.length);
        colors[3] = ColorUtils.blendARGB(accent, 0xFF4DA6FF, 0.25f) | 0xFF000000;
        glows = new RadialGradient[colors.length];
        float r = AndroidUtilities.dp(11);
        for (int i = 0; i < colors.length; i++) {
            glows[i] = new RadialGradient(0, 0, r, new int[]{ColorUtils.setAlphaComponent(colors[i], 150), ColorUtils.setAlphaComponent(colors[i], 0)}, null, Shader.TileMode.CLAMP);
        }
    }

    public void draw(Canvas canvas, float left, float right, float top, float alpha, boolean showGarland, boolean showCountdown, float roomLeft, float roomRight) {
        if (alpha <= 0f || right - left < AndroidUtilities.dp(80)) return;
        this.left = left;
        this.right = right;
        this.top = top;
        this.alpha = alpha;
        this.showGarland = showGarland;
        this.showCountdown = showCountdown;
        this.roomLeft = roomLeft;
        this.roomRight = roomRight;
        final int margin = AndroidUtilities.dp(12);
        layer.draw(canvas, left - margin, top - margin, right + margin, top + AndroidUtilities.dp(64), NewYear.motion());
    }

    private void paint(Canvas canvas) {
        prepareColors();
        long now = SystemClock.uptimeMillis();
        boolean dark = Theme.isCurrentThemeDark();
        float time = now / 1000f;
        float width = right - left;
        int spans = Math.max(2, Math.round(width / AndroidUtilities.dp(92)));
        float spanWidth = width / spans;
        float sag = AndroidUtilities.dp(7);
        bulbCount = 0;
        if (showGarland) {
            wire.setColor(dark ? 0xFF4A5A4A : 0xFF3E5B3E);
            wire.setAlpha((int) (200 * alpha));
            path.rewind();
            path.moveTo(left, top);
            for (int s = 0; s < spans; s++) {
                float x0 = left + spanWidth * s;
                path.quadTo(x0 + spanWidth / 2f, top + sag * 2f, x0 + spanWidth, top);
            }
            canvas.drawPath(path, wire);
            int index = 0;
            for (int s = 0; s < spans && bulbCount < MAX_BULBS; s++) {
                float x0 = left + spanWidth * s;
                for (int k = 0; k < BULBS_PER_SPAN && bulbCount < MAX_BULBS; k++) {
                    float t = (k + 0.5f) / BULBS_PER_SPAN;
                    float x = x0 + spanWidth * t;
                    float y = top + sag * 4f * t * (1f - t);
                    float slope = sag * 4f * (1f - 2f * t) / spanWidth;
                    bulbX[bulbCount] = x;
                    bulbY[bulbCount] = y;
                    bulbAngle[bulbCount] = (float) Math.toDegrees(Math.atan(slope));
                    drawBulb(canvas, bulbCount, index++, x, y, time, now, alpha);
                    bulbCount++;
                }
            }
        }
        if (showCountdown) drawCountdown(canvas, spanWidth, sag);
    }

    private float wireY(float x, float spanWidth, float sag) {
        if (!showGarland) return top;
        float t = (x - left) / spanWidth;
        t -= (float) Math.floor(t);
        return top + sag * 4f * t * (1f - t);
    }

    private void drawBulb(Canvas canvas, int slot, int index, float x, float y, float time, long now, float alpha) {
        int color = colors[index % colors.length];
        float wave = 0.5f + 0.5f * (float) Math.sin(time * 2.6f - index * 0.55f);
        float level = NewYear.motion() ? 0.35f + 0.65f * wave : 0.85f;
        long since = now - flashAt[slot];
        if (flashAt[slot] > 0 && since >= 0 && since < 900) level = Math.max(level, 1f - since / 900f * 0.4f) + 0.35f * (1f - since / 900f);
        level = Math.min(1.35f, level);
        canvas.save();
        canvas.translate(x, y);
        canvas.rotate(bulbAngle[slot]);
        fill.setShader(glows[index % colors.length]);
        fill.setAlpha((int) (255 * alpha * Math.min(1f, level * 0.9f)));
        canvas.drawCircle(0, AndroidUtilities.dp(6), AndroidUtilities.dp(11) * (0.8f + 0.2f * Math.min(1f, level)), fill);
        fill.setShader(null);
        fill.setColor(0xFF2C352C);
        fill.setAlpha((int) (255 * alpha));
        rect.set(-AndroidUtilities.dp(1.6f), 0, AndroidUtilities.dp(1.6f), AndroidUtilities.dp(2.6f));
        canvas.drawRoundRect(rect, AndroidUtilities.dp(0.6f), AndroidUtilities.dp(0.6f), fill);
        int lit = ColorUtils.blendARGB(ColorUtils.blendARGB(color, 0xFF000000, 0.45f), color, Math.min(1f, level));
        if (level > 1f) lit = ColorUtils.blendARGB(lit, Color.WHITE, (level - 1f) * 1.4f);
        fill.setColor(lit);
        fill.setAlpha((int) (255 * alpha));
        rect.set(-AndroidUtilities.dp(2.6f), AndroidUtilities.dp(2.2f), AndroidUtilities.dp(2.6f), AndroidUtilities.dp(9.4f));
        canvas.drawOval(rect, fill);
        fill.setColor(Color.WHITE);
        fill.setAlpha((int) (150 * alpha * Math.min(1f, level)));
        canvas.drawCircle(-AndroidUtilities.dp(0.9f), AndroidUtilities.dp(4.6f), AndroidUtilities.dp(0.9f), fill);
        canvas.restore();
    }

    private void drawCountdown(Canvas canvas, float spanWidth, float sag) {
        Calendar calendar = Calendar.getInstance();
        boolean eve = calendar.get(Calendar.MONTH) == Calendar.DECEMBER && calendar.get(Calendar.DAY_OF_MONTH) == 31;
        if (!eve) return;
        Calendar midnight = (Calendar) calendar.clone();
        midnight.add(Calendar.DAY_OF_MONTH, 1);
        midnight.set(Calendar.HOUR_OF_DAY, 0);
        midnight.set(Calendar.MINUTE, 0);
        midnight.set(Calendar.SECOND, 0);
        midnight.set(Calendar.MILLISECOND, 0);
        long remaining = midnight.getTimeInMillis() - calendar.getTimeInMillis();
        long seconds = Math.max(0, remaining / 1000);
        String text = String.format(java.util.Locale.US, "%02d:%02d:%02d", seconds / 3600, (seconds / 60) % 60, seconds % 60);
        String label = LocaleController.getString(R.string.FG_NY_Countdown_Sign);
        float room = roomRight - roomLeft;
        float timeWidth = signText.measureText(text);
        float w = Math.max(timeWidth, signText.measureText(label) * 0.82f) + AndroidUtilities.dp(18);
        boolean compact = w > room;
        if (compact) w = timeWidth + AndroidUtilities.dp(14);
        if (w <= room) {
            drawSign(canvas, text, compact ? null : label, w, spanWidth, sag);
        } else {
            signX = Float.NaN;
        }
        if (remaining <= 1000 && !firedCheck) {
            firedCheck = true;
            AndroidUtilities.runOnUIThread(() -> {
                if (host.getContext() instanceof android.app.Activity && FGNewYearMoments.claimMidnight()) {
                    FGFireworksView.show((android.app.Activity) host.getContext());
                }
                firedCheck = false;
            }, Math.max(0, remaining));
        }
        host.postInvalidateDelayed(Math.max(16, 1000 - calendar.get(Calendar.MILLISECOND)));
    }

    private void drawSign(Canvas canvas, String text, String label, float w, float spanWidth, float sag) {
        float target = (roomLeft + roomRight) / 2f;
        if (Float.isNaN(signX) || !NewYear.motion() || Math.abs(target - signX) < 1f) signX = target;
        else signX += (target - signX) * 0.25f;
        float cx = Math.max(roomLeft + w / 2f, Math.min(roomRight - w / 2f, signX));
        float h = AndroidUtilities.dp(label != null ? 30 : 20);
        float y = top + AndroidUtilities.dp(showGarland ? 20 : 12);
        wire.setColor(0xFF3E5B3E);
        wire.setAlpha((int) (200 * alpha));
        for (int side = -1; side <= 1; side += 2) {
            float x = cx + side * w / 4f;
            canvas.drawLine(x, wireY(x, spanWidth, sag), x, y, wire);
        }
        rect.set(cx - w / 2f, y, cx + w / 2f, y + h);
        fill.setColor(0xFFB3261E);
        fill.setAlpha((int) (240 * alpha));
        canvas.drawRoundRect(rect, AndroidUtilities.dp(9), AndroidUtilities.dp(9), fill);
        signText.setColor(Color.WHITE);
        if (label != null) {
            signText.setAlpha((int) (200 * alpha));
            float labelSize = signText.getTextSize();
            signText.setTextSize(AndroidUtilities.dp(8.5f));
            canvas.drawText(label, cx, y + AndroidUtilities.dp(11), signText);
            signText.setTextSize(labelSize);
        }
        signText.setAlpha((int) (255 * alpha));
        canvas.drawText(text, cx, y + AndroidUtilities.dp(label != null ? 24 : 14), signText);
    }

    public boolean touch(float x, float y) {
        float radius = AndroidUtilities.dp(16);
        int hit = -1;
        float best = radius * radius;
        for (int i = 0; i < bulbCount; i++) {
            float dx = bulbX[i] - x, dy = bulbY[i] + AndroidUtilities.dp(5) - y;
            float d = dx * dx + dy * dy;
            if (d < best) {
                best = d;
                hit = i;
            }
        }
        if (hit < 0) return false;
        long now = SystemClock.uptimeMillis();
        for (int i = 0; i < bulbCount; i++) {
            int distance = Math.abs(i - hit);
            if (distance <= 2) flashAt[i] = now + distance * 70L;
        }
        try {
            host.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        } catch (Exception ignored) {
        }
        host.invalidate();
        return true;
    }
}
