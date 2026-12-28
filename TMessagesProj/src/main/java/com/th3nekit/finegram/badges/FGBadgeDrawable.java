/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.badges;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public final class FGBadgeDrawable extends Drawable {

    private final int size;
    private int icon;
    private int color;
    private int alpha = 255;
    private boolean pending;

    private final Runnable tick = this::tick;

    public FGBadgeDrawable(int icon, int size, int color) {
        this.icon = icon;
        this.size = size;
        this.color = color;
    }

    private void tick() {
        pending = false;
        invalidateSelf();
    }

    public void setIcon(int icon) {
        if (this.icon == icon) return;
        this.icon = icon;
        invalidateSelf();
    }

    public void setColor(int color) {
        if (this.color == color) return;
        this.color = color;
        invalidateSelf();
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        final boolean animated = FGBadgePainter.animated();
        final float height = Math.min(getBounds().height(), getBounds().width() * FGBadgePainter.BOX / FGBadgeArt.span(icon));
        final float left = getBounds().exactCenterX() - FGBadgePainter.width(icon, height) / 2;
        FGBadgePainter.draw(canvas, icon, color, alpha, left, getBounds().exactCenterY(), height, animated);
        if (animated && !pending && getCallback() != null) {
            pending = true;
            scheduleSelf(tick, SystemClock.uptimeMillis());
        }
    }

    @Override
    public boolean setVisible(boolean visible, boolean restart) {
        pending = false;
        return super.setVisible(visible, restart);
    }

    @Override
    public void setAlpha(int alpha) {
        this.alpha = alpha;
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter filter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    @Override
    public int getIntrinsicWidth() {
        return size;
    }

    @Override
    public int getIntrinsicHeight() {
        return size;
    }
}
