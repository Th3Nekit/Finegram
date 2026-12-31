/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui.glass;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.ui.Cells.RippleDrawableSafe;

public final class FGHeaderSelector extends RippleDrawableSafe {

    private static final float SIZE = 46f;
    private static final float ROUND = SIZE / 2f;

    private final Shape shape;
    private int width;
    private int growth;

    public FGHeaderSelector(int color, float radius) {
        this(color, new Shape(radius));
    }

    private FGHeaderSelector(int color, Shape shape) {
        super(ColorStateList.valueOf(color), null, shape);
        this.shape = shape;
    }

    public void setCornerRadius(float radius) {
        if (shape.radius == radius) return;
        shape.radius = radius;
        invalidateSelf();
    }

    public void setGrowth(int value) {
        if (growth == value) return;
        growth = value;
        final Rect bounds = getBounds();
        if (width > 0) setBounds(bounds.left, bounds.top, bounds.left + width, bounds.bottom);
        invalidateSelf();
    }

    @Override
    public void setBounds(int left, int top, int right, int bottom) {
        width = right - left;
        shape.side = Math.max(0, (width - dp(SIZE)) / 2);
        super.setBounds(left, top, right + growth, bottom);
    }

    private static final class Shape extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private float radius;
        private int side;

        Shape(float radius) {
            this.radius = radius;
            paint.setColor(0xFFFFFFFF);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            final Rect bounds = getBounds();
            final float half = dpf2(SIZE) / 2f, inset = radius >= ROUND ? dpf2(3) : 0f;
            final float corner = Math.min(dpf2(radius), half) - inset;
            rect.set(bounds.left + side, bounds.exactCenterY() - half, bounds.right - side, bounds.exactCenterY() + half);
            rect.inset(inset, inset);
            canvas.drawRoundRect(rect, corner, corner, paint);
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
