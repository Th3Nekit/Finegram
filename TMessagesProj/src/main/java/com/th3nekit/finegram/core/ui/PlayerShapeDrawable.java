/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.LiteMode;
import org.telegram.messenger.SharedConfig;

public final class PlayerShapeDrawable extends Drawable {

    public static final float FULL = Float.MAX_VALUE;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();
    private final float[] radii = new float[8];
    private final PlayerSpring left = new PlayerSpring(900f, .72f);
    private final PlayerSpring right = new PlayerSpring(900f, .72f);
    private final PlayerSpring press = new PlayerSpring(1400f, 1f);
    private float leftTarget = FULL;
    private float rightTarget = FULL;
    private float pressedRadius;
    private int fromColor;
    private int color;
    private int content;
    private float colorProgress = 1f;
    private boolean pressed;
    private boolean placed;
    private long lastFrame;
    private Runnable onPress;
    private boolean ring;
    private int ringColor;
    private float ringProgress;

    public void setRing(boolean visible, int color, float progress) {
        progress = Math.max(0f, Math.min(1f, progress));
        if (ring == visible && ringColor == color && Math.abs(ringProgress - progress) < .001f) return;
        ring = visible;
        ringColor = color;
        ringProgress = progress;
        invalidateSelf();
    }

    public PlayerShapeDrawable setPressedRadius(float radius) {
        pressedRadius = radius;
        return this;
    }

    public PlayerShapeDrawable setOnPress(Runnable listener) {
        onPress = listener;
        return this;
    }

    public void setShape(float left, float right) {
        if (leftTarget == left && rightTarget == right) return;
        leftTarget = left;
        rightTarget = right;
        invalidateSelf();
    }

    public void setColors(int background, int content) {
        if (color == background && this.content == content) return;
        if (color != background) {
            fromColor = currentColor();
            colorProgress = placed && canAnimate() ? 0f : 1f;
            color = background;
        }
        this.content = content;
        invalidateSelf();
    }

    public boolean isPressed() {
        return pressed;
    }

    public static boolean canAnimate() {
        return SharedConfig.animationsEnabled() && !LiteMode.isPowerSaverApplied();
    }

    private int currentColor() {
        return colorProgress >= 1f ? color : ColorUtils.blendARGB(fromColor, color, colorProgress);
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(@NonNull int[] state) {
        boolean now = false;
        for (int value : state) {
            if (value == android.R.attr.state_pressed) {
                now = true;
                break;
            }
        }
        if (pressed == now) return false;
        pressed = now;
        invalidateSelf();
        if (onPress != null) onPress.run();
        return true;
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect bounds = getBounds();
        if (bounds.isEmpty()) return;
        long now = SystemClock.uptimeMillis();
        float dt = lastFrame == 0 ? .016f : Math.min(.048f, (now - lastFrame) / 1000f);
        float half = Math.min(bounds.width(), bounds.height()) / 2f;
        float leftTo = Math.min(half, pressed ? pressedRadius : leftTarget);
        float rightTo = Math.min(half, pressed ? pressedRadius : rightTarget);
        boolean moving = false;
        if (!placed || !canAnimate()) {
            placed = true;
            left.snap(leftTo);
            right.snap(rightTo);
            press.snap(pressed ? 1f : 0f);
            colorProgress = 1f;
        } else {
            moving = left.step(leftTo, dt, .1f);
            moving |= right.step(rightTo, dt, .1f);
            moving |= press.step(pressed ? 1f : 0f, dt, .01f);
            if (colorProgress < 1f) {
                colorProgress = Math.min(1f, colorProgress + dt / .22f);
                moving = true;
            }
        }
        lastFrame = moving ? now : 0;
        float l = Math.max(0f, Math.min(half, left.value));
        float r = Math.max(0f, Math.min(half, right.value));
        rect.set(bounds);
        if (ring) {
            float gap = PlayRing.gap();
            PlayRing.draw(canvas, rect, Math.min(half, Math.max(l, r) + gap), ringProgress, ringColor);
            rect.inset(gap, gap);
            l = Math.min(l, half - gap);
            r = Math.min(r, half - gap);
        }
        int fill = currentColor();
        if (press.value > 0f) fill = ColorUtils.blendARGB(fill, ColorUtils.setAlphaComponent(content, 255), .12f * Math.min(1f, press.value));
        paint.setColor(fill);
        if (Math.abs(l - r) < .5f) {
            canvas.drawRoundRect(rect, l, l, paint);
        } else {
            radii[0] = radii[1] = radii[6] = radii[7] = l;
            radii[2] = radii[3] = radii[4] = radii[5] = r;
            path.rewind();
            path.addRoundRect(rect, radii, Path.Direction.CW);
            canvas.drawPath(path, paint);
        }
        if (moving) invalidateSelf();
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
    }

    @Override
    public int getOpacity() {
        return Color.alpha(color) == 0 ? PixelFormat.TRANSPARENT : PixelFormat.TRANSLUCENT;
    }
}
