/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.badges;

import java.util.ArrayList;
import java.util.Arrays;

public final class FGBadgeShapes {

    private static final int POINTS = 180;
    private static final int CORNER_STEPS = 14;
    private static final double TAU = Math.PI * 2;
    private static final double TOP = -Math.PI / 2;
    private static final double EIGHTH = Math.PI / 4;

    static final float[] CIRCLE = circle();
    static final float[] COOKIE4 = dent(polygon(4, 0.5, EIGHTH), 0.13);
    static final float[] COOKIE6 = star(6, 0.76, 0.34, 0.4);
    static final float[] COOKIE7 = star(7, 0.8, 0.3, 0.34);
    static final float[] COOKIE9 = star(9, 0.84, 0.2, 0.24);
    static final float[] COOKIE12 = star(12, 0.88, 0.14, 0.16);
    static final float[] CLOVER4 = petals(4, 0.55, 0.46, EIGHTH);
    static final float[] CLOVER8 = star(8, 0.7, 0.2, 0.06);
    static final float[] SUNNY = star(8, 0.8, 0.11, 0.12);
    static final float[] SOFTBURST = star(10, 0.72, 0.1, 0.12);
    static final float[] SQUARE = polygon(4, 0.42, EIGHTH);
    static final float[] DIAMOND = polygon(4, 0.3, TOP);
    static final float[] PENTAGON = polygon(5, 0.28, TOP);
    static final float[] HEXAGON = polygon(6, 0.24, TOP);
    static final float[] STAR5 = star(5, 0.52, 0.12, 0.1);
    static final float[] SPARK = star(4, 0.3, 0.07, 0.34);
    static final float[] GEAR = star(8, 0.74, 0.13, 0.13);
    static final float[][] CHAIN = {COOKIE9, SOFTBURST, PENTAGON, COOKIE4, SUNNY, CLOVER4, COOKIE9};

    private FGBadgeShapes() {
    }

    static void load() {
    }

    public static void cookie(android.graphics.Path path, float size) {
        path.rewind();
        final float half = size / 2f;
        for (int i = 0; i < POINTS; i++) {
            final double angle = TAU * i / POINTS;
            final float x = half + (float) Math.cos(angle) * COOKIE12[i] * half;
            final float y = half + (float) Math.sin(angle) * COOKIE12[i] * half;
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        path.close();
    }

    private static float[] circle() {
        final float[] out = new float[POINTS];
        Arrays.fill(out, 1f);
        return out;
    }

    private static float[] star(int rays, double inner, double tipRadius, double innerRadius) {
        final double[][] points = new double[rays * 2][];
        for (int i = 0; i < rays; i++) {
            final double tip = TOP + TAU * i / rays;
            final double hollow = tip + Math.PI / rays;
            points[i * 2] = new double[]{Math.cos(tip), Math.sin(tip), tipRadius};
            points[i * 2 + 1] = new double[]{inner * Math.cos(hollow), inner * Math.sin(hollow), innerRadius};
        }
        return measure(round(points));
    }

    private static float[] polygon(int sides, double radius, double rotation) {
        final double[][] points = new double[sides][];
        for (int i = 0; i < sides; i++) {
            final double angle = rotation + TAU * i / sides;
            points[i] = new double[]{Math.cos(angle), Math.sin(angle), radius};
        }
        return measure(round(points));
    }

    private static float[] petals(int count, double center, double radius, double rotation) {
        final float[] raw = new float[POINTS];
        for (int i = 0; i < POINTS; i++) {
            for (int k = 0; k < count; k++) {
                final double angle = TAU * i / POINTS - rotation - TAU * k / count;
                final double side = center * Math.sin(angle);
                final double rest = radius * radius - side * side;
                if (Math.cos(angle) > 0 && rest >= 0) {
                    raw[i] = (float) Math.max(raw[i], center * Math.cos(angle) + Math.sqrt(rest));
                }
            }
        }
        final float[] out = new float[POINTS];
        for (int i = 0; i < POINTS; i++) {
            for (int k = -3; k <= 3; k++) {
                out[i] += raw[(i + k + POINTS) % POINTS] / 7f;
            }
        }
        return normalize(out);
    }

    private static float[] dent(float[] shape, double depth) {
        final float[] out = new float[POINTS];
        for (int i = 0; i < POINTS; i++) {
            out[i] = (float) (shape[i] * (1 - depth * (1 + Math.cos(4 * TAU * i / POINTS)) / 2));
        }
        return normalize(out);
    }

    private static float[] normalize(float[] shape) {
        float max = 0;
        for (float value : shape) max = Math.max(max, value);
        for (int i = 0; i < shape.length; i++) shape[i] /= max;
        return shape;
    }

    private static ArrayList<double[]> round(double[][] points) {
        final ArrayList<double[]> out = new ArrayList<>();
        for (int i = 0; i < points.length; i++) {
            final double[] point = points[i];
            final double[] before = points[(i + points.length - 1) % points.length];
            final double[] after = points[(i + 1) % points.length];
            final double lengthA = Math.hypot(before[0] - point[0], before[1] - point[1]);
            final double lengthB = Math.hypot(after[0] - point[0], after[1] - point[1]);
            final double ax = (before[0] - point[0]) / lengthA;
            final double ay = (before[1] - point[1]) / lengthA;
            final double bx = (after[0] - point[0]) / lengthB;
            final double by = (after[1] - point[1]) / lengthB;
            final double half = Math.acos(Math.max(-1, Math.min(1, ax * bx + ay * by))) / 2;
            final double inset = Math.min(point[2] / Math.tan(half), Math.min(lengthA, lengthB) / 2);
            final double radius = inset * Math.tan(half);
            final double middle = Math.hypot(ax + bx, ay + by);
            final double height = radius / Math.sin(half);
            final double centerX = point[0] + (ax + bx) / middle * height;
            final double centerY = point[1] + (ay + by) / middle * height;
            final double start = Math.atan2(point[1] + ay * inset - centerY, point[0] + ax * inset - centerX);
            double sweep = Math.atan2(point[1] + by * inset - centerY, point[0] + bx * inset - centerX) - start;
            if (sweep > Math.PI) sweep -= TAU;
            if (sweep < -Math.PI) sweep += TAU;
            for (int k = 0; k <= CORNER_STEPS; k++) {
                final double angle = start + sweep * k / CORNER_STEPS;
                out.add(new double[]{centerX + radius * Math.cos(angle), centerY + radius * Math.sin(angle)});
            }
        }
        return out;
    }

    private static float[] measure(ArrayList<double[]> points) {
        final float[] out = new float[POINTS];
        for (int i = 0; i < POINTS; i++) {
            final double dx = Math.cos(TAU * i / POINTS);
            final double dy = Math.sin(TAU * i / POINTS);
            double best = 0;
            for (int j = 0; j < points.size(); j++) {
                final double[] from = points.get(j);
                final double[] to = points.get((j + 1) % points.size());
                final double ex = to[0] - from[0];
                final double ey = to[1] - from[1];
                final double cross = dx * ey - dy * ex;
                if (Math.abs(cross) < 1e-9) continue;
                final double distance = (from[0] * ey - from[1] * ex) / cross;
                final double along = (from[0] * dy - from[1] * dx) / cross;
                if (distance > best && along >= -1e-4 && along <= 1.0001) best = distance;
            }
            out[i] = (float) best;
        }
        return normalize(out);
    }
}
