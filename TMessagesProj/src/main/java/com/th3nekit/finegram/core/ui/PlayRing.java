/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui;

import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;

import androidx.core.graphics.ColorUtils;

public final class PlayRing {

    private static final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path outline = new Path();
    private static final Path passed = new Path();
    private static final PathMeasure measure = new PathMeasure();
    private static final RectF edge = new RectF();
    private static final RectF corner = new RectF();

    private PlayRing() {
    }

    public static float gap() {
        return dpf2(4);
    }

    public static void draw(Canvas canvas, RectF bounds, float radius, float progress, int color) {
        draw(canvas, bounds, radius, progress, color, dpf2(2));
    }

    public static void draw(Canvas canvas, RectF bounds, float radius, float progress, int color, float stroke) {
        edge.set(bounds);
        edge.inset(stroke / 2f, stroke / 2f);
        final float r = Math.max(0f, Math.min(radius - stroke / 2f, Math.min(edge.width(), edge.height()) / 2f));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(ColorUtils.setAlphaComponent(color, Math.round(Color.alpha(color) * .22f)));
        canvas.drawRoundRect(edge, r, r, paint);
        if (progress <= 0f) return;
        outline.rewind();
        outline.moveTo(edge.centerX(), edge.top);
        outline.lineTo(edge.right - r, edge.top);
        turn(edge.right - 2 * r, edge.top, r, 270);
        outline.lineTo(edge.right, edge.bottom - r);
        turn(edge.right - 2 * r, edge.bottom - 2 * r, r, 0);
        outline.lineTo(edge.left + r, edge.bottom);
        turn(edge.left, edge.bottom - 2 * r, r, 90);
        outline.lineTo(edge.left, edge.top + r);
        turn(edge.left, edge.top, r, 180);
        outline.lineTo(edge.centerX(), edge.top);
        measure.setPath(outline, false);
        passed.rewind();
        measure.getSegment(0, measure.getLength() * Math.min(1f, progress), passed, true);
        paint.setColor(color);
        canvas.drawPath(passed, paint);
    }

    private static void turn(float left, float top, float r, float from) {
        if (r <= 0f) return;
        corner.set(left, top, left + 2 * r, top + 2 * r);
        outline.arcTo(corner, from, 90);
    }
}
