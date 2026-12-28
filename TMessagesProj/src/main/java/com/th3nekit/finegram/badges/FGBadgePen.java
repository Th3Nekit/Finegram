/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.badges;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.Typeface;

import androidx.core.graphics.PathParser;

import java.util.HashMap;

abstract class FGBadgePen {

    static final double TAU = Math.PI * 2;
    static final double EIGHTH = Math.PI / 4;
    static final int[] SIDES = {-1, 1};
    static final int[] PAIR = {0, 1};

    private static final int DEPTH = 16;
    private static final double LETTER_BASELINE = 4.1;
    private static final PorterDuffXfermode ERASE = new PorterDuffXfermode(PorterDuff.Mode.DST_OUT);

    double spin;
    double morph;
    double sequence;
    int lap;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint letters = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final HashMap<String, Path> drawings = new HashMap<>();
    private final float[] corners = new float[8];
    private final float[] opacities = new float[DEPTH];
    private final boolean[] erasings = new boolean[DEPTH];
    private Canvas canvas;
    private int depth;
    private int color;
    private float opacity;
    private boolean erasing;

    FGBadgePen() {
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        letters.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        letters.setTextSize(11.4f);
    }

    void start(Canvas canvas, int color) {
        this.canvas = canvas;
        this.color = color | 0xFF000000;
        depth = 0;
        opacity = 1f;
        erasing = false;
        apply();
    }

    private void apply() {
        final int alpha = Math.round(255 * opacity);
        paint.setColor(color & 0xFFFFFF | alpha << 24);
        paint.setXfermode(erasing ? ERASE : null);
        letters.setColor(paint.getColor());
        letters.setXfermode(erasing ? ERASE : null);
    }

    private void save() {
        opacities[depth] = opacity;
        erasings[depth++] = erasing;
        canvas.save();
    }

    void push(double x, double y, double scaleX, double scaleY, double rotation) {
        save();
        canvas.translate((float) x, (float) y);
        if (rotation != 0) canvas.rotate((float) Math.toDegrees(rotation));
        if (scaleX != 1 || scaleY != 1) canvas.scale((float) scaleX, (float) scaleY);
    }

    void cut() {
        save();
        erasing = true;
        apply();
    }

    void hole(boolean solid) {
        save();
        erasing = !solid;
        apply();
    }

    void fade(double alpha) {
        save();
        opacity *= (float) clamp(alpha);
        apply();
    }

    void pop() {
        canvas.restore();
        opacity = opacities[--depth];
        erasing = erasings[depth];
        apply();
    }

    void translate(double x, double y) {
        canvas.translate((float) x, (float) y);
    }

    void scale(double x, double y) {
        canvas.scale((float) x, (float) y);
    }

    void clip() {
        canvas.clipPath(path);
    }

    void width(double width) {
        paint.setStrokeWidth((float) width);
    }

    void begin() {
        path.rewind();
    }

    void moveTo(double x, double y) {
        path.moveTo((float) x, (float) y);
    }

    void lineTo(double x, double y) {
        path.lineTo((float) x, (float) y);
    }

    void quadTo(double x1, double y1, double x2, double y2) {
        path.quadTo((float) x1, (float) y1, (float) x2, (float) y2);
    }

    void cubicTo(double x1, double y1, double x2, double y2, double x3, double y3) {
        path.cubicTo((float) x1, (float) y1, (float) x2, (float) y2, (float) x3, (float) y3);
    }

    void close() {
        path.close();
    }

    void arc(double x, double y, double radius, double from, double to) {
        ellipse(x, y, radius, radius, 0, from, to);
    }

    void ellipse(double x, double y, double radiusX, double radiusY, double rotation, double from, double to) {
        rect.set((float) (x - radiusX), (float) (y - radiusY), (float) (x + radiusX), (float) (y + radiusY));
        if (Math.abs(to - from) >= TAU - 1e-6) {
            path.addOval(rect, Path.Direction.CW);
        } else {
            path.arcTo(rect, (float) Math.toDegrees(from), (float) Math.toDegrees(((to - from) % TAU + TAU) % TAU));
        }
    }

    void roundRect(double x, double y, double width, double height, double radius) {
        roundRect(x, y, width, height, radius, radius, radius, radius);
    }

    void roundRect(double x, double y, double width, double height, double topLeft, double topRight, double bottomRight, double bottomLeft) {
        corners[0] = corners[1] = (float) topLeft;
        corners[2] = corners[3] = (float) topRight;
        corners[4] = corners[5] = (float) bottomRight;
        corners[6] = corners[7] = (float) bottomLeft;
        rect.set((float) x, (float) y, (float) (x + width), (float) (y + height));
        path.addRoundRect(rect, corners, Path.Direction.CW);
    }

    void fillPath() {
        fill(path);
    }

    void strokePath() {
        stroke(path);
    }

    private void fill(Path path) {
        paint.setStyle(Paint.Style.FILL);
        canvas.drawPath(path, paint);
    }

    private void stroke(Path path) {
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawPath(path, paint);
    }

    void fill(String data) {
        fill(drawing(data));
    }

    void stroke(double width, String data) {
        width(width);
        stroke(drawing(data));
    }

    private Path drawing(String data) {
        Path drawing = drawings.get(data);
        if (drawing == null) {
            drawings.put(data, drawing = PathParser.createPathFromPathData(data));
        }
        return drawing;
    }

    void shape(float[] shape, double radius) {
        shape(shape, radius, 0);
    }

    void shape(float[] shape, double radius, double rotation) {
        shape(shape, radius, rotation, shape, 0);
    }

    void shape(float[] from, double radius, double rotation, float[] to, double progress) {
        trace(from, to, progress, radius, rotation);
        fillPath();
    }

    void outline(float[] shape, double width, double radius) {
        outline(shape, width, radius, 0);
    }

    void outline(float[] shape, double width, double radius, double rotation) {
        outline(shape, width, radius, rotation, shape, 0);
    }

    void outline(float[] from, double width, double radius, double rotation, float[] to, double progress) {
        trace(from, to, progress, radius, rotation);
        width(width);
        strokePath();
    }

    private void trace(float[] from, float[] to, double progress, double radius, double rotation) {
        final int count = from.length;
        final double step = TAU / count;
        final float k = (float) progress;
        path.rewind();
        double angle = rotation - step;
        double distance = (from[count - 1] + (to[count - 1] - from[count - 1]) * k) * radius;
        float x = (float) (distance * Math.cos(angle));
        float y = (float) (distance * Math.sin(angle));
        for (int i = 0; i <= count; i++) {
            final int index = i % count;
            angle = rotation + step * i;
            distance = (from[index] + (to[index] - from[index]) * k) * radius;
            final float nextX = (float) (distance * Math.cos(angle));
            final float nextY = (float) (distance * Math.sin(angle));
            if (i == 0) {
                path.moveTo((x + nextX) / 2, (y + nextY) / 2);
            } else {
                path.quadTo(x, y, (x + nextX) / 2, (y + nextY) / 2);
            }
            x = nextX;
            y = nextY;
        }
        path.close();
    }

    void line(double width, double... points) {
        begin();
        moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) {
            lineTo(points[i], points[i + 1]);
        }
        width(width);
        strokePath();
    }

    void poly(double radius, double... points) {
        final int count = points.length / 2;
        begin();
        for (int i = 0; i < count; i++) {
            final int before = (i + count - 1) % count * 2;
            final int after = (i + 1) % count * 2;
            final double x = points[i * 2];
            final double y = points[i * 2 + 1];
            double ax = points[before] - x;
            double ay = points[before + 1] - y;
            double bx = points[after] - x;
            double by = points[after + 1] - y;
            final double lengthA = Math.hypot(ax, ay);
            final double lengthB = Math.hypot(bx, by);
            ax /= lengthA;
            ay /= lengthA;
            bx /= lengthB;
            by /= lengthB;
            final double half = Math.acos(clamp(ax * bx + ay * by, -1, 1)) / 2;
            final double inset = radius == 0 ? 0 : Math.min(radius / Math.tan(half), Math.min(lengthA, lengthB) / 2);
            if (i == 0) {
                moveTo(x + ax * inset, y + ay * inset);
            } else {
                lineTo(x + ax * inset, y + ay * inset);
            }
            if (inset > 0) {
                final double bend = 4 / 3.0 * Math.tan((Math.PI - 2 * half) / 4) * Math.tan(half);
                cubicTo(x + ax * inset * (1 - bend), y + ay * inset * (1 - bend),
                        x + bx * inset * (1 - bend), y + by * inset * (1 - bend), x + bx * inset, y + by * inset);
            }
        }
        close();
        fillPath();
    }

    void dot(double x, double y, double radius) {
        if (radius <= 0) return;
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle((float) x, (float) y, (float) radius, paint);
    }

    void box(double x, double y, double width, double height, double radius) {
        rect.set((float) x, (float) y, (float) (x + width), (float) (y + height));
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(rect, (float) radius, (float) radius, paint);
    }

    void pixels(String picture) {
        final String[] rows = picture.split("\\|");
        begin();
        for (int j = 0; j < rows.length; j++) {
            for (int i = 0; i < rows[j].length(); i++) {
                if (rows[j].charAt(i) == '#') {
                    final float x = (i - 4.5f) * 2.42f;
                    final float y = (j - 4f) * 2.42f;
                    path.addRect(x, y, x + 2.46f, y + 2.46f, Path.Direction.CW);
                }
            }
        }
        fillPath();
    }

    void word(String text, double x, double gap, double t) {
        word(text, x, gap, 2.2, t);
    }

    private void word(String text, double x, double gap, double jump, double t) {
        for (int i = 0; i < text.length(); i++) {
            final double y = LETTER_BASELINE - jump * pulse(part(t, i * 0.11, 0.4 + i * 0.11));
            canvas.drawText(text, i, i + 1, (float) x, (float) y, letters);
            x += letters.measureText(text, i, i + 1) + gap;
        }
    }

    void pill(String text, double width, String style, double t) {
        final double height = 8.6;
        final double radius = style.equals("sq") ? mix(3.4, height, morph) : mix(height, 3.4, morph);
        final double inset = style.equals("line") ? 1.4 : 0.4;
        final double top = style.equals("line") ? 1 : 0;
        begin();
        roundRect(inset - width / 2, top - height, width - inset * 2, (height - top) * 2, Math.min(radius, height - top));
        if (style.equals("line")) {
            width(2);
            strokePath();
        } else {
            fade(style.equals("duo") ? 0.32 : 1);
            fillPath();
            pop();
        }
        double length = 0.5 * (text.length() - 1);
        for (int i = 0; i < text.length(); i++) {
            length += letters.measureText(text, i, i + 1);
        }
        hole(style.equals("line") || style.equals("duo"));
        word(text, -length / 2, 0.5, 2.6, t);
        pop();
    }

    static double clamp(double value) {
        return clamp(value, 0, 1);
    }

    static double clamp(double value, double from, double to) {
        return Math.max(from, Math.min(to, value));
    }

    static double part(double t, double from, double to) {
        return clamp((t - from) / (to - from));
    }

    static double mix(double from, double to, double progress) {
        return from + (to - from) * progress;
    }

    static double ease(double t) {
        return t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2;
    }

    static double spring(double t) {
        if (t <= 0) return 0;
        if (t >= 1) return 1;
        return 1 + 2.4 * Math.pow(t - 1, 3) + 1.4 * Math.pow(t - 1, 2);
    }

    static double pulse(double t) {
        final double value = Math.sin(Math.PI * clamp(t));
        return value * value;
    }

    static double hold(double t) {
        return t < 0.22 ? spring(t / 0.22) : t < 0.78 ? 1 : 1 - spring((t - 0.78) / 0.22);
    }
}
