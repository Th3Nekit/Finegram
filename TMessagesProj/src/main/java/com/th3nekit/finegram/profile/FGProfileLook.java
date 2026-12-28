/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.profile;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Build;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.ui.ActionBar.Theme;

public final class FGProfileLook {

    public final int top, mid, bottom;
    public final int card, label, value, separator, highlight;
    private final double darken, shade, lift;

    public FGProfileLook(int center, int edge) {
        final double[] c = rgb(center), e = rgb(edge);
        final double[] t = {c[0] * 0.915, c[1] * 0.915, c[2] * 0.915};
        final double[] m = new double[3];
        for (int i = 0; i < 3; i++) m[i] = t[i] + (e[i] - t[i]) * 0.75;
        top = color(t);
        mid = color(m);
        bottom = color(e);
        final double y = luminance(m);
        final double lightness = y <= 0.008856 ? y * 903.3 : Math.pow(y, 1.0 / 3.0) * 116.0 - 16.0;
        if (lightness < 26.0) {
            darken = 0.0;
            shade = 0.0;
            lift = 0.06;
        } else {
            final double v = Math.max(0.0, Math.min(1.0, (lightness - 52.0) / 14.0));
            darken = 0.12;
            shade = (v * v * (3.0 - v - v) * 0.08 + 0.1) * 0.6;
            lift = 0.0;
        }
        final double[] b = rgb(bottom), w = fill(b);
        final double before = b[0] * 0.2126 + b[1] * 0.7152 + b[2] * 0.0722, after = w[0] * 0.2126 + w[1] * 0.7152 + w[2] * 0.0722;
        card = lift > 0.0 ? Color.argb(byteOf(lift), 255, 255, 255) : Color.argb(byteOf(before > 0.0 ? 1.0 - after / before : 0.0), 0, 0, 0);
        final double[] f = fill(m);
        final double[] h = new double[3];
        for (int i = 0; i < 3; i++) h[i] = overlay(overlay(f[i], 1.0, 1.0), 1.0, 0.5);
        double mix = 0.0;
        double[] l = h.clone();
        while (true) {
            final double max = Math.max(l[0], Math.max(l[1], l[2])), min = Math.min(l[0], Math.min(l[1], l[2]));
            if (max <= 0.0 || (max - min) / max <= 0.3) {
                final double ink = luminance(l), paper = luminance(f);
                if ((Math.max(ink, paper) + 0.05) / (Math.min(ink, paper) + 0.05) >= 3.5) break;
            }
            if (mix >= 0.7) break;
            mix += 0.02;
            for (int i = 0; i < 3; i++) l[i] = h[i] + (1.0 - h[i]) * mix;
        }
        label = color(l);
        value = 0xFFFFFFFF;
        separator = 0x26FFFFFF;
        highlight = 0x1AFFFFFF;
    }

    public static int accentPage(int source, int base) {
        final boolean dark = AndroidUtilities.computePerceivedBrightness(base) < .5f;
        final float[] hsv = new float[3];
        Color.colorToHSV(source | 0xFF000000, hsv);
        hsv[1] = Math.min(hsv[1], dark ? .55f : .5f);
        hsv[2] = dark ? .45f : .95f;
        return ColorUtils.blendARGB(base, Color.HSVToColor(hsv), dark ? .38f : .3f);
    }

    public static int cardTint(int page) {
        if (!Theme.isCurrentThemeDark()) return 0xCCFFFFFF;
        return ColorUtils.calculateLuminance(page | 0xFF000000) >= 0.05 ? 0x4D000000 : 0x1CFFFFFF;
    }

    public static int average(Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled() || bitmap.getWidth() <= 0 || bitmap.getHeight() <= 0) {
            return 0;
        }
        if (Build.VERSION.SDK_INT >= 26 && bitmap.getConfig() == Bitmap.Config.HARDWARE) {
            return 0;
        }
        try {
            final int w = bitmap.getWidth();
            final int h = bitmap.getHeight();
            final int top = (int) (h * .55f);
            long r = 0, g = 0, b = 0;
            int n = 0;
            for (int yi = 0; yi < 8; yi++) {
                final int y = Math.min(h - 1, top + (h - 1 - top) * yi / 7);
                for (int xi = 0; xi < 16; xi++) {
                    final int x = Math.min(w - 1, (w - 1) * xi / 15);
                    final int c = bitmap.getPixel(x, y);
                    if (Color.alpha(c) < 0x80) {
                        continue;
                    }
                    r += Color.red(c);
                    g += Color.green(c);
                    b += Color.blue(c);
                    n++;
                }
            }
            if (n == 0) {
                return 0;
            }
            return Color.rgb((int) (r / n), (int) (g / n), (int) (b / n));
        } catch (Throwable e) {
            FileLog.e(e);
            return 0;
        }
    }

    public int fill(int base) {
        return color(fill(rgb(base)));
    }

    private double[] fill(double[] base) {
        final double[] out = new double[3];
        for (int i = 0; i < 3; i++) {
            double v = overlay(base[i], 0.0, darken);
            v += (0.0 - v) * shade;
            v += lift * (1.0 - v);
            out[i] = v;
        }
        return out;
    }

    private static double overlay(double base, double blend, double alpha) {
        final double o = base < 0.5 ? (base + base) * blend : 1.0 - (2.0 * (1.0 - base)) * (1.0 - blend);
        return base + alpha * (o - base);
    }

    private static double luminance(double[] c) {
        return linear(c[0]) * 0.2126 + linear(c[1]) * 0.7152 + linear(c[2]) * 0.0722;
    }

    private static double linear(double v) {
        return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }

    private static double[] rgb(int color) {
        return new double[]{Color.red(color) / 255.0, Color.green(color) / 255.0, Color.blue(color) / 255.0};
    }

    private static int color(double[] c) {
        return Color.rgb(byteOf(c[0]), byteOf(c[1]), byteOf(c[2]));
    }

    private static int byteOf(double v) {
        return (int) Math.round(Math.max(0.0, Math.min(1.0, v)) * 255.0);
    }
}
