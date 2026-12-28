/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui.glass;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.animation.AnimationUtils;

public final class FGGlassPress {
    public static final int NONE = 0;
    public static final int BACK = 1;
    public static final int CENTER = 2;
    public static final int MENU = 3;

    private static final float SIZE_INCREASE_DP = 12f;
    private static final float SPRING_STEP = 1f / 480f;
    private static final float HIGHLIGHT_ALPHA = 0.16f;

    private final RectF bounds = new RectF();
    private final Paint highlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix highlightMatrix = new Matrix();
    private final Shader highlightShader = new RadialGradient(0, 0, 1f, 0xFFFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);

    private final float[] values = {1f, 1f, 0f, 0f, 0f};
    private final float[] speeds = new float[5];
    private final float[] targets = {1f, 1f, 0f, 0f, 0f};

    private int target = NONE;
    private boolean tracking;
    private float downX, downY, touchX, touchY;
    private long lastFrame;

    public FGGlassPress() {
        highlightPaint.setShader(highlightShader);
    }

    public void down(int newTarget, float x, float y) {
        if (target != newTarget) {
            values[0] = values[1] = 1f;
            values[2] = values[3] = values[4] = 0f;
            for (int a = 0; a < speeds.length; a++) speeds[a] = 0f;
        }
        target = newTarget;
        tracking = true;
        downX = touchX = x;
        downY = touchY = y;
        lastFrame = 0;
    }

    public boolean move(float x, float y) {
        if (!tracking) return false;
        touchX = x;
        touchY = y;
        return true;
    }

    public boolean up() {
        if (!tracking) return false;
        tracking = false;
        return true;
    }

    public boolean isActive(int which) {
        return target == which && target != NONE;
    }

    public int getTarget() {
        return target;
    }

    public void setBounds(int which, Rect rect, int padding) {
        if (target == which) {
            bounds.set(rect);
            bounds.inset(padding, padding);
        }
    }

    public boolean advance() {
        if (target == NONE) return false;
        final long now = AnimationUtils.currentAnimationTimeMillis();
        float left = lastFrame == 0 ? 0.008f : Math.max(0f, Math.min(0.064f, (now - lastFrame) / 1000f));
        lastFrame = now;
        computeTargets();
        final float stiffness = tracking ? 417.6f : 230f;
        final float damping = tracking ? 29.2f : 10.9f;
        while (left > 0) {
            final float step = Math.min(SPRING_STEP, left);
            for (int a = 0; a < values.length; a++) {
                final float drag = a == 4 ? 2f * (float) Math.sqrt(stiffness) : damping;
                speeds[a] += (stiffness * (targets[a] - values[a]) - drag * speeds[a]) * step;
                values[a] += speeds[a] * step;
            }
            left -= step;
        }
        if (!tracking && isSettled()) {
            target = NONE;
            values[0] = values[1] = 1f;
            values[2] = values[3] = values[4] = 0f;
            return false;
        }
        return true;
    }

    private boolean isSettled() {
        for (int a = 0; a < values.length; a++) {
            final float precision = a == 2 || a == 3 ? 0.3f : 0.001f;
            if (Math.abs(values[a] - targets[a]) > precision || Math.abs(speeds[a]) > precision * 20f) return false;
        }
        return true;
    }

    private void computeTargets() {
        targets[0] = targets[1] = 1f;
        targets[2] = targets[3] = targets[4] = 0f;
        if (!tracking || bounds.isEmpty()) return;
        final float width = bounds.width();
        final float height = bounds.height();
        final float aspect = width / height;
        final float base = 1f + dpf2(SIZE_INCREASE_DP) / Math.max(width, height);
        targets[0] = targets[1] = base;
        targets[4] = 1f;

        final float x = (touchX - downX) / aspect;
        final float y = touchY - downY;
        final float length = (float) Math.sqrt(x * x + y * y);
        if (length < 0.5f) return;
        final float normalX = x / length;
        final float normalY = y / length;
        final float pull = 1f - 1f / (length / height / (5f * aspect) + 1f);
        final float stretch = 1f + dpf2(16) / aspect / height * pull * aspect * Math.abs(Math.abs(normalX) - Math.abs(normalY));
        final boolean horizontal = Math.abs(normalX) > Math.abs(normalY);
        targets[0] = horizontal ? base * stretch : base / stretch;
        targets[1] = horizontal ? base / stretch : base * stretch;
        targets[2] = normalX * dp(24) * pull;
        targets[3] = normalY * dp(24) * pull;
    }

    public void apply(Canvas canvas, float offsetX, float offsetY) {
        canvas.translate(values[2], values[3]);
        canvas.scale(values[0], values[1], bounds.centerX() - offsetX, bounds.centerY() - offsetY);
    }

    public void drawHighlight(Canvas canvas, float radius) {
        final float alpha = Math.max(0f, Math.min(1f, values[4]));
        if (alpha <= 0.004f) return;
        final float size = dpf2(110);
        highlightMatrix.setScale(size, size);
        highlightMatrix.postTranslate(touchX, touchY);
        highlightShader.setLocalMatrix(highlightMatrix);
        highlightPaint.setAlpha((int) (255 * HIGHLIGHT_ALPHA * alpha));
        final float corner = Math.min(radius, bounds.height() / 2f);
        canvas.drawRoundRect(bounds, corner, corner, highlightPaint);
    }
}
