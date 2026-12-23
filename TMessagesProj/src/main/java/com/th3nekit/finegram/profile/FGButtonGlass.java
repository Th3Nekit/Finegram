/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.profile;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;

import androidx.annotation.RequiresApi;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;

public final class FGButtonGlass {

    public interface Backdrop {
        void draw(Canvas canvas);
    }

    private static final int DOWNSCALE = 4;
    private static final float BLUR = 8f;
    private static final float OUTSET = 2f;
    private static final float[] TOP = {1f, 0.75f, 0.42f, 0.24f, 0.12f, 0.03f, 0f};
    private static final float[] BOTTOM = {0.85f, 0.62f, 0.34f, 0.23f, 0.12f, 0.04f, 0f};
    private static final float[] SIDE = {1f, 0.62f, 0.45f, 0.2f, 0.03f, 0f, 0f};

    private Object node;
    private boolean ready;
    private boolean recording;
    private boolean unavailable;
    private float nodeTop;
    private Bitmap overlay;
    private int overlayRadius;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint overlayPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Path clip = new Path();
    private final RectF rect = new RectF();

    public void begin(Canvas canvas, Backdrop backdrop, int width, float offsetY, float top, float height) {
        ready = false;
        if (recording || backdrop == null || unavailable || width <= 0 || Build.VERSION.SDK_INT < 31 || !canvas.isHardwareAccelerated()) return;
        recording = true;
        try {
            record(backdrop, width, offsetY, top, height);
            ready = true;
        } catch (Throwable e) {
            unavailable = true;
            FileLog.e(e);
        } finally {
            recording = false;
        }
    }

    @RequiresApi(31)
    private void record(Backdrop backdrop, int width, float offsetY, float top, float height) {
        if (node == null) {
            final RenderNode created = new RenderNode("fg_button_glass");
            final float radius = AndroidUtilities.dpf2(BLUR) / DOWNSCALE;
            created.setRenderEffect(RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP));
            node = created;
        }
        final RenderNode n = (RenderNode) node;
        final float pad = AndroidUtilities.dpf2(BLUR * 2f);
        nodeTop = top - pad;
        final int w = (int) Math.ceil(width / (float) DOWNSCALE), h = (int) Math.ceil((height + pad * 2f) / DOWNSCALE);
        n.setPosition(0, 0, w, h);
        final Canvas c = n.beginRecording(w, h);
        try {
            c.scale(1f / DOWNSCALE, 1f / DOWNSCALE);
            c.translate(0, -(offsetY + nodeTop));
            backdrop.draw(c);
        } finally {
            n.endRecording();
        }
    }

    public void draw(Canvas canvas, RectF bounds, float radius, int color, float alpha) {
        if (alpha <= 0f || bounds.isEmpty()) return;
        if (ready && !recording && Build.VERSION.SDK_INT >= 31 && canvas.isHardwareAccelerated()) drawBlur(canvas, bounds, radius, alpha);
        fillPaint.setColor(color);
        fillPaint.setAlpha((int) (Color.alpha(color) * alpha));
        canvas.drawRoundRect(bounds, radius, radius, fillPaint);
        final Bitmap bitmap = getOverlay(Math.round(AndroidUtilities.dpf2(27)));
        if (bitmap == null) return;
        overlayPaint.setAlpha((int) (255 * alpha));
        final float k = bounds.width() / (AndroidUtilities.dpf2(27) * 2f);
        final float outset = AndroidUtilities.dpf2(OUTSET) * k;
        rect.set(bounds.left - outset, bounds.top - outset, bounds.right + outset, bounds.top + bounds.width() + outset);
        if (bounds.height() < bounds.width() - 1f) {
            rect.bottom = bounds.bottom + outset;
        }
        canvas.drawBitmap(bitmap, null, rect, overlayPaint);
    }

    @RequiresApi(31)
    private void drawBlur(Canvas canvas, RectF bounds, float radius, float alpha) {
        clip.rewind();
        clip.addRoundRect(bounds, radius, radius, Path.Direction.CW);
        final RenderNode n = (RenderNode) node;
        canvas.save();
        canvas.clipPath(clip);
        if (alpha < 1f) {
            canvas.saveLayerAlpha(bounds, (int) (255 * alpha));
        }
        canvas.translate(0, nodeTop);
        canvas.scale(DOWNSCALE, DOWNSCALE);
        canvas.drawRenderNode(n);
        if (alpha < 1f) {
            canvas.restore();
        }
        canvas.restore();
    }

    private Bitmap getOverlay(int radius) {
        if (overlay != null && overlayRadius == radius) return overlay;
        if (radius <= 0) return null;
        final float density = AndroidUtilities.density;
        final int outset = Math.round(AndroidUtilities.dpf2(OUTSET));
        final int size = (radius + outset) * 2;
        final int[] pixels = new int[size * size];
        final float center = size / 2f;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                final float dx = x + 0.5f - center, dy = y + 0.5f - center;
                final float length = (float) Math.sqrt(dx * dx + dy * dy);
                final float edge = radius - length;
                final float inside = Math.max(0f, Math.min(1f, edge + 0.5f));
                final float d = edge / density;
                if (d < -OUTSET) continue;
                final float fromTop = (float) Math.toDegrees(Math.acos(Math.max(-1f, Math.min(1f, length > 0f ? -dy / length : 0f))));
                final float up = table(TOP, fromTop), down = table(BOTTOM, 180f - fromTop);
                final float side = table(SIDE, Math.abs(fromTop - 90f));
                final float line = 0.30f * Math.max(up, down) * gauss((d - 0.75f) / 0.42f);
                final float glow = 0.05f * Math.max(up, down * 0.7f) * (float) Math.exp(-Math.max(0f, d) / 5f);
                final float white = Math.min(1f, (line + glow) * inside);
                final float dark = 0.34f * side * gauss((d + 0.15f) / 0.5f);
                final float a = white + dark * (1f - white);
                if (a <= 0.002f) continue;
                final int level = Math.round(255f * white / a);
                pixels[y * size + x] = Color.argb(Math.round(255f * a), level, level, level);
            }
        }
        overlay = Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888);
        overlayRadius = radius;
        return overlay;
    }

    private static float table(float[] values, float degrees) {
        final float p = degrees / 15f;
        if (p <= 0f) return values[0];
        if (p >= values.length - 1) return 0f;
        final int i = (int) p;
        return values[i] + (values[i + 1] - values[i]) * (p - i);
    }

    private static float gauss(float v) {
        return (float) Math.exp(-v * v);
    }
}
