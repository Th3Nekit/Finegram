/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.profile;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.Utilities;

import java.nio.ByteBuffer;

public final class FGPhotoTail {

    public static final float TAIL = 120f;
    private static final float REF = 402f;
    private static final float STRIP = 0.01813417475904215f;
    private static final float BAND_TOP = 327f;
    private static final float BAND_RAMP = 163f * 0.35f;
    private static final float FADE_TOP = 296f;
    private static final float SEAM = 24f;
    private static final float[] FADE_STOPS = {0f, 0.63811f, 0.895151f, 1f};
    private static final float[] FADE_ALPHA = {1f, 1f, 0.32f, 0f};

    public interface Content {
        void draw(Canvas canvas);
    }

    private static final class Tail {
        String key;
        int width;
        Bitmap strip;
        Bitmap band;
    }

    private static Bitmap fade;
    private static int fadeWidth;
    private static boolean fadeLoading;

    private final Runnable onReady;
    private final Tail[] cache = new Tail[6];
    private int cacheNext;
    private String loadingKey;
    private String failedKey;
    private Tail last;

    private final Paint layerPaint = new Paint();
    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint fadePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint seamPaint = new Paint();
    private final Shader seamShader = new LinearGradient(0, 0, 1, 0, 0x00000000, 0xFF000000, Shader.TileMode.CLAMP);
    private final Matrix seamMatrix = new Matrix();
    private final Rect edge = new Rect();
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final float[] radii = new float[8];

    public FGPhotoTail(Runnable onReady) {
        this.onReady = onReady;
        fadePaint.setColor(0xFF000000);
        fadePaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        seamPaint.setShader(seamShader);
        seamPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
    }

    public static float growth(float e) {
        final float p = Math.max(0f, e), n = Math.min(0f, e);
        return Math.max(0f, n * 0.8f + p + p * 0.8f * (1f - p));
    }

    public static float tail(float e) {
        return smooth((clamp(e) - 0.05f) * 2f);
    }

    public static float overPhoto(float e) {
        return smooth((growth(e) - 0.72f) / 0.26f);
    }

    private static float clamp(float v) {
        return v < 0f ? 0f : Math.min(v, 1f);
    }

    private static float smooth(float v) {
        final float t = clamp(v);
        return t * t * (3f - 2f * t);
    }

    public void prepare(ImageReceiver receiver, int width) {
        obtain(receiver, width);
    }

    private Tail obtain(ImageReceiver receiver, int widthPx) {
        final int width = Math.round(widthPx / AndroidUtilities.density);
        if (width <= 0) return null;
        loadFade(width);
        if (receiver == null) return null;
        final Bitmap source = receiver.getBitmap();
        if (source == null || source.isRecycled()) return null;
        final String imageKey = receiver.getImageKey();
        final String key = (imageKey != null ? imageKey : "b" + System.identityHashCode(source)) + (receiver.hasNotThumb() ? "" : "_t");
        for (Tail tail : cache) {
            if (tail != null && tail.width == width && key.equals(tail.key)) return tail;
        }
        if (loadingKey == null && !key.equals(failedKey)) {
            loadingKey = key;
            final Bitmap input = copy(source);
            if (input == null) {
                failedKey = key;
                loadingKey = null;
                return null;
            }
            Utilities.globalQueue.postRunnable(() -> {
                Tail result = null;
                try {
                    result = build(input, width);
                } catch (Throwable e) {
                    FileLog.e(e);
                }
                input.recycle();
                final Tail tail = result;
                AndroidUtilities.runOnUIThread(() -> {
                    loadingKey = null;
                    if (tail == null) {
                        failedKey = key;
                        return;
                    }
                    tail.key = key;
                    cache[cacheNext] = tail;
                    cacheNext = (cacheNext + 1) % cache.length;
                    onReady.run();
                });
            });
        }
        return null;
    }

    private static Bitmap copy(Bitmap source) {
        try {
            final int limit = 720;
            final int side = Math.max(source.getWidth(), source.getHeight());
            final Bitmap readable = Build.VERSION.SDK_INT >= 26 && source.getConfig() == Bitmap.Config.HARDWARE
                    ? source.copy(Bitmap.Config.ARGB_8888, false) : source;
            if (readable == null) return null;
            final float k = side > limit ? limit / (float) side : 1f;
            final int w = Math.max(1, Math.round(source.getWidth() * k)), h = Math.max(1, Math.round(source.getHeight() * k));
            final Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            new Canvas(out).drawBitmap(readable, null, new Rect(0, 0, w, h), new Paint(Paint.FILTER_BITMAP_FLAG));
            if (readable != source) readable.recycle();
            return out;
        } catch (Throwable e) {
            FileLog.e(e);
            return null;
        }
    }

    private static Tail build(Bitmap source, int w) {
        final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        final int tailHeight = (int) TAIL;
        final Bitmap photo = Bitmap.createBitmap(w, w, Bitmap.Config.ARGB_8888);
        final float k = Math.max(w / (float) source.getWidth(), w / (float) source.getHeight());
        final float dw = source.getWidth() * k, dh = source.getHeight() * k;
        new Canvas(photo).drawBitmap(source, null, new RectF((w - dw) / 2f, (w - dh) / 2f, (w + dw) / 2f, (w + dh) / 2f), paint);

        final int stripHeight = Math.max(1, (int) (w * STRIP));
        final Bitmap strip = Bitmap.createBitmap(w, stripHeight, Bitmap.Config.ARGB_8888);
        final Canvas stripCanvas = new Canvas(strip);
        stripCanvas.scale(1f, -1f, 0, stripHeight / 2f);
        stripCanvas.drawBitmap(photo, new Rect(0, w - stripHeight, w, w), new Rect(0, 0, w, stripHeight), null);

        final int total = w + tailHeight;
        final Bitmap full = Bitmap.createBitmap(w, total, Bitmap.Config.ARGB_8888);
        final Canvas fullCanvas = new Canvas(full);
        fullCanvas.drawBitmap(photo, 0, 0, null);
        fullCanvas.drawBitmap(strip, null, new Rect(0, w, w, total), paint);
        photo.recycle();

        final int[] pixels = new int[w * total];
        full.getPixels(pixels, 0, w, 0, 0, w, total);
        full.recycle();
        final float[] line = new float[Math.max(w, total)];
        for (int shift = 0; shift <= 16; shift += 8) {
            final float[] channel = new float[pixels.length];
            for (int i = 0; i < pixels.length; i++) channel[i] = pixels[i] >> shift & 0xFF;
            boxBlur(channel, line, w, total, 15, 3);
            final int clear = ~(0xFF << shift);
            for (int i = 0; i < pixels.length; i++) {
                pixels[i] = pixels[i] & clear | Math.min(255, Math.max(0, Math.round(channel[i]))) << shift;
            }
        }
        final float scale = w / REF;
        final int top = (int) (BAND_TOP * scale);
        final int height = total - top;
        final float ramp = Math.max(1f, BAND_RAMP * scale);
        final int[] out = new int[w * height];
        for (int y = 0; y < height; y++) {
            final int alpha = Math.round(255f * clamp((y + 0.5f + top - BAND_TOP * scale) / ramp));
            for (int x = 0; x < w; x++) {
                out[y * w + x] = pixels[(y + top) * w + x] & 0x00FFFFFF | alpha << 24;
            }
        }
        final Tail tail = new Tail();
        tail.width = w;
        tail.strip = strip;
        tail.band = Bitmap.createBitmap(out, w, height, Bitmap.Config.ARGB_8888);
        return tail;
    }

    private static void boxBlur(float[] data, float[] line, int w, int h, int r, int passes) {
        final float k = 1f / (r * 2 + 1);
        for (int pass = 0; pass < passes; pass++) {
            for (int y = 0; y < h; y++) {
                final int row = y * w;
                float sum = data[row] * (r + 1);
                for (int x = 1; x <= r; x++) sum += data[row + Math.min(x, w - 1)];
                for (int x = 0; x < w; x++) {
                    line[x] = sum * k;
                    sum += data[row + Math.min(x + r + 1, w - 1)] - data[row + Math.max(x - r, 0)];
                }
                System.arraycopy(line, 0, data, row, w);
            }
            for (int x = 0; x < w; x++) {
                float sum = data[x] * (r + 1);
                for (int y = 1; y <= r; y++) sum += data[Math.min(y, h - 1) * w + x];
                for (int y = 0; y < h; y++) {
                    line[y] = sum * k;
                    sum += data[Math.min(y + r + 1, h - 1) * w + x] - data[Math.max(y - r, 0) * w + x];
                }
                for (int y = 0; y < h; y++) data[y * w + x] = line[y];
            }
        }
    }

    private void loadFade(int w) {
        if (fade != null && fadeWidth == w || fadeLoading) return;
        fadeLoading = true;
        Utilities.globalQueue.postRunnable(() -> {
            Bitmap result = null;
            try {
                result = buildFade(w);
            } catch (Throwable e) {
                FileLog.e(e);
            }
            final Bitmap bitmap = result;
            AndroidUtilities.runOnUIThread(() -> {
                fadeLoading = false;
                if (bitmap != null) {
                    fade = bitmap;
                    fadeWidth = w;
                    onReady.run();
                }
            });
        });
    }

    private static Bitmap buildFade(int w) {
        final float scale = w / REF;
        final int total = w + (int) TAIL;
        final float[] data = new float[w * total];
        final float cx = 201.5f * scale, cy = 138f * scale, rx = 743.6f * scale, ry = 331f * scale;
        final float clipBottom = 469f * scale;
        for (int y = 0; y < total; y++) {
            final float dy = (y + 0.5f - cy) / ry;
            for (int x = 0; x < w; x++) {
                if (y + 0.5f > clipBottom) continue;
                final float dx = (x + 0.5f - cx) / rx;
                data[y * w + x] = fadeAlpha((float) Math.sqrt(dx * dx + dy * dy));
            }
        }
        boxBlur(data, new float[Math.max(w, total)], w, total, 10, 3);
        final int top = (int) (FADE_TOP * scale);
        final int height = total - top;
        final Bitmap out = Bitmap.createBitmap(w, height, Bitmap.Config.ALPHA_8);
        final int stride = out.getRowBytes();
        final byte[] bytes = new byte[stride * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < w; x++) {
                bytes[y * stride + x] = (byte) Math.round(255f * (1f - clamp(data[(y + top) * w + x])));
            }
        }
        out.copyPixelsFromBuffer(ByteBuffer.wrap(bytes));
        return out;
    }

    private static float fadeAlpha(float t) {
        if (t >= 1f) return 0f;
        for (int i = 1; i < FADE_STOPS.length; i++) {
            if (t <= FADE_STOPS[i]) {
                final float k = (t - FADE_STOPS[i - 1]) / (FADE_STOPS[i] - FADE_STOPS[i - 1]);
                return FADE_ALPHA[i - 1] + (FADE_ALPHA[i] - FADE_ALPHA[i - 1]) * k;
            }
        }
        return 0f;
    }

    public void draw(Canvas canvas, Content content, float left, float top, float width, int viewWidth, float expand, float radius, ImageReceiver first, ImageReceiver second, float mix) {
        final float t = tail(expand);
        final float scale = width / viewWidth;
        final float unit = scale * AndroidUtilities.density;
        final float right = left + width;
        final float bottom = top + width + t * TAIL * unit;
        final float fadeTop = top + width * FADE_TOP / REF;
        Tail a = obtain(first, viewWidth);
        if (a == null) a = last;
        else last = a;
        Tail b = mix > 0f ? obtain(second, viewWidth) : null;
        if (b == a) b = null;

        final int base = canvas.save();
        if (radius > 0.5f && expand < 1f) {
            final float e = clamp(expand);
            final float topRadius = radius * (1f - e), bottomRadius = radius * (1f - e);
            radii[0] = radii[1] = radii[2] = radii[3] = topRadius;
            radii[4] = radii[5] = radii[6] = radii[7] = bottomRadius;
            path.rewind();
            rect.set(left, top, right, bottom);
            path.addRoundRect(rect, radii, Path.Direction.CW);
            canvas.clipPath(path);
        } else {
            canvas.clipRect(left, top, right, bottom);
        }

        canvas.save();
        canvas.clipRect(left, top, right, fadeTop);
        content.draw(canvas);
        canvas.restore();

        final int layer = canvas.saveLayer(left, fadeTop, right, bottom, layerPaint);
        canvas.clipRect(left, fadeTop, right, bottom);
        content.draw(canvas);
        if (a != null && b != null) {
            drawTails(canvas, a, b, left, top, width, bottom, unit, t, mix);
        } else if (a != null) {
            drawStrip(canvas, a, left, top, width, unit);
            drawBand(canvas, a, left, top, width, t);
        }
        if (fade != null) {
            fadePaint.setAlpha(Math.round(255f * t));
            rect.set(left, fadeTop, right, top + width + TAIL * unit);
            final float exactTop = top + (int) (FADE_TOP * fadeWidth / REF) * (width / fadeWidth);
            rect.top = exactTop;
            canvas.drawBitmap(fade, null, rect, fadePaint);
        }
        canvas.restoreToCount(layer);
        canvas.restoreToCount(base);
    }

    private void drawTails(Canvas canvas, Tail a, Tail b, float left, float top, float width, float bottom, float unit, float t, float mix) {
        final float seam = Math.round(left + width * (1f - mix));
        final float soft = Math.min(SEAM * unit, Math.min(seam - left, left + width - seam));
        drawStrip(canvas, a, seam - width, top, width, unit);
        drawStrip(canvas, b, seam, top, width, unit);
        drawBand(canvas, a, seam - width, top, width, t);
        if (soft < 1f) {
            drawBand(canvas, b, seam, top, width, t);
            return;
        }
        drawBandEdge(canvas, a, a.width - 1, seam, seam + soft, top, width, t);
        final int layer = canvas.saveLayer(seam - soft, top + (int) (BAND_TOP * b.width / REF) * (width / b.width), left + width, bottom, null);
        drawBandEdge(canvas, b, 0, seam - soft, seam, top, width, t);
        drawBand(canvas, b, seam, top, width, t);
        seamMatrix.setScale(soft * 2f, 1f);
        seamMatrix.postTranslate(seam - soft, 0);
        seamShader.setLocalMatrix(seamMatrix);
        canvas.drawRect(seam - soft, top, seam + soft, bottom, seamPaint);
        canvas.restoreToCount(layer);
    }

    private void drawStrip(Canvas canvas, Tail tail, float left, float top, float width, float unit) {
        bitmapPaint.setAlpha(255);
        rect.set(left, top + width, left + width, top + width + TAIL * unit);
        canvas.drawBitmap(tail.strip, null, rect, bitmapPaint);
    }

    private void drawBand(Canvas canvas, Tail tail, float left, float top, float width, float t) {
        drawBand(canvas, tail, null, left, left + width, top, width, t);
    }

    private void drawBandEdge(Canvas canvas, Tail tail, int column, float left, float right, float top, float width, float t) {
        edge.set(column, 0, column + 1, tail.band.getHeight());
        drawBand(canvas, tail, edge, left, right, top, width, t);
    }

    private void drawBand(Canvas canvas, Tail tail, Rect source, float left, float right, float top, float width, float t) {
        final float px = width / tail.width;
        final float bandTop = top + (int) (BAND_TOP * tail.width / REF) * px;
        bitmapPaint.setAlpha(Math.round(255f * t));
        rect.set(left, bandTop, right, bandTop + tail.band.getHeight() * px);
        canvas.drawBitmap(tail.band, source, rect, bitmapPaint);
    }
}
