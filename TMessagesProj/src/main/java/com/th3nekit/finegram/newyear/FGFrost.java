/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.newyear;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Region;
import android.graphics.Shader;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;

import java.util.Random;

public final class FGFrost {

    private static final long REGROW_MS = 7000;
    private static final int SPOTS = 16;

    public static final int TOP = 1, BOTTOM = 2, LEFT = 4, RIGHT = 8, ALL = 15;

    private final View host;
    private final float depthDp;
    private final int edges;
    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final Path holes = new Path();
    private final RectF tmp = new RectF();
    private final Rect dst = new Rect();
    private final float[] spotX = new float[SPOTS];
    private final float[] spotY = new float[SPOTS];
    private final long[] spotAt = new long[SPOTS];
    private int nextSpot;
    private Bitmap bitmap;
    private int bitmapW, bitmapH;
    private boolean bitmapDark;
    private float lastX = -1, lastY = -1;

    public FGFrost(View host, float depthDp) {
        this(host, depthDp, ALL);
    }

    public FGFrost(View host, float depthDp, int edges) {
        this.host = host;
        this.depthDp = depthDp;
        this.edges = edges;
    }

    private boolean has(int edge) {
        return (edges & edge) != 0;
    }

    public void draw(Canvas canvas, RectF bounds, float radius, float alpha) {
        int w = (int) bounds.width(), h = (int) bounds.height();
        if (w < AndroidUtilities.dp(40) || h < AndroidUtilities.dp(16) || alpha <= 0f) return;
        boolean dark = Theme.isCurrentThemeDark();
        if (bitmap == null || bitmapW != w || bitmapH != h || bitmapDark != dark) {
            build(w, h, dark);
        }
        if (bitmap == null) return;
        long now = SystemClock.uptimeMillis();
        canvas.save();
        clip.rewind();
        clip.addRoundRect(bounds, radius, radius, Path.Direction.CW);
        canvas.clipPath(clip);
        holes.rewind();
        boolean regrowing = false;
        float maxRadius = AndroidUtilities.dp(26);
        for (int i = 0; i < SPOTS; i++) {
            if (spotAt[i] == 0) continue;
            long age = now - spotAt[i];
            if (age >= REGROW_MS) {
                spotAt[i] = 0;
                continue;
            }
            float t = age / (float) REGROW_MS;
            float r = maxRadius * (t < 0.06f ? t / 0.06f : 1f - (t - 0.06f) / 0.94f);
            if (r > 0.5f) holes.addCircle(spotX[i], spotY[i], r, Path.Direction.CW);
            regrowing = true;
        }
        if (!holes.isEmpty()) {
            if (Build.VERSION.SDK_INT >= 26) canvas.clipOutPath(holes);
            else canvas.clipPath(holes, Region.Op.DIFFERENCE);
        }
        bounds.round(dst);
        bitmapPaint.setAlpha((int) (255 * alpha));
        canvas.drawBitmap(bitmap, null, dst, bitmapPaint);
        canvas.restore();
        if (regrowing) host.postInvalidateDelayed(48 - SystemClock.uptimeMillis() % 48);
    }

    public void melt(float x, float y) {
        if (lastX >= 0 && Math.hypot(x - lastX, y - lastY) < AndroidUtilities.dp(10)) return;
        lastX = x;
        lastY = y;
        spotX[nextSpot] = x;
        spotY[nextSpot] = y;
        spotAt[nextSpot] = SystemClock.uptimeMillis();
        nextSpot = (nextSpot + 1) % SPOTS;
        host.invalidate();
    }

    public void release() {
        lastX = lastY = -1;
    }

    private void build(int w, int h, boolean dark) {
        float scale = 0.5f;
        int bw = Math.max(1, (int) (w * scale)), bh = Math.max(1, (int) (h * scale));
        Bitmap result;
        try {
            result = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        } catch (Throwable e) {
            bitmap = null;
            return;
        }
        Canvas c = new Canvas(result);
        Random random = new Random(w * 31L + h);
        float depth = AndroidUtilities.dp(depthDp) * scale;
        float reach = Math.min(depth * 2.4f, Math.min(bw, bh) * 0.85f);
        Paint haze = new Paint(Paint.ANTI_ALIAS_FLAG);
        java.util.ArrayList<float[]> list = new java.util.ArrayList<>();
        if (has(TOP) && has(LEFT)) list.add(new float[]{0, 0, 0});
        if (has(TOP) && has(RIGHT)) list.add(new float[]{bw, 0, 90});
        if (has(BOTTOM) && has(RIGHT)) list.add(new float[]{bw, bh, 180});
        if (has(BOTTOM) && has(LEFT)) list.add(new float[]{0, bh, 270});
        float[][] corners = list.toArray(new float[0][]);
        for (float[] corner : corners) {
            haze.setShader(new RadialGradient(corner[0], corner[1], reach * 1.3f, 0x38FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawCircle(corner[0], corner[1], reach * 1.3f, haze);
        }
        Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        line.setColor(0xFFFFFFFF);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        for (float[] corner : corners) {
            int fronds = 5 + random.nextInt(3);
            for (int i = 0; i < fronds; i++) {
                float angle = corner[2] + 8 + (74f * i / Math.max(1, fronds - 1)) + (random.nextFloat() - 0.5f) * 8;
                float length = reach * (0.45f + random.nextFloat() * 0.55f);
                fern(c, line, random, corner[0], corner[1], angle, length, 0);
            }
        }
        float step = Math.max(8f, AndroidUtilities.dp(26) * scale);
        for (float x = step; x < bw - step; x += step * (0.8f + random.nextFloat() * 0.6f)) {
            if (has(TOP) && random.nextFloat() < 0.22f) fern(c, line, random, x, 0, 90 + (random.nextFloat() - 0.5f) * 60, depth * (0.7f + random.nextFloat() * 0.5f), 0);
            if (has(BOTTOM) && random.nextFloat() < 0.22f) fern(c, line, random, x, bh, 270 + (random.nextFloat() - 0.5f) * 60, depth * (0.7f + random.nextFloat() * 0.5f), 0);
        }
        for (float y = step; y < bh - step; y += step * (0.8f + random.nextFloat() * 0.6f)) {
            float weight = has(TOP) && has(BOTTOM) ? 1f : has(TOP) ? 1f - y / bh : has(BOTTOM) ? y / bh : 0.5f;
            float chance = 0.22f * weight * weight;
            float size = depth * (0.7f + random.nextFloat() * 0.5f) * (0.6f + 0.4f * weight);
            if (has(LEFT) && random.nextFloat() < chance) fern(c, line, random, 0, y, (random.nextFloat() - 0.5f) * 60, size, 0);
            if (has(RIGHT) && random.nextFloat() < chance) fern(c, line, random, bw, y, 180 + (random.nextFloat() - 0.5f) * 60, size, 0);
        }
        bitmapPaint.setColorFilter(new PorterDuffColorFilter(dark ? 0xFFDDF1FF : 0xFF8FBCD9, PorterDuff.Mode.SRC_IN));
        if (bitmap != null) bitmap.recycle();
        bitmap = result;
        bitmapW = w;
        bitmapH = h;
        bitmapDark = dark;
    }

    private static void fern(Canvas c, Paint paint, Random random, float x, float y, float angle, float length, int level) {
        if (length < 1.5f || level > 3) return;
        double rad = Math.toRadians(angle);
        float ex = x + (float) Math.cos(rad) * length;
        float ey = y + (float) Math.sin(rad) * length;
        paint.setStrokeWidth(Math.max(0.45f, 1.1f - level * 0.25f));
        paint.setAlpha(Math.max(40, 150 - level * 38));
        c.drawLine(x, y, ex, ey, paint);
        int sides = (int) (length / 3.2f);
        for (int i = 1; i <= sides; i++) {
            float t = i / (float) (sides + 1);
            float bx = x + (ex - x) * t, by = y + (ey - y) * t;
            float side = length * (1f - t) * (0.32f + random.nextFloat() * 0.16f);
            float turn = (i % 2 == 0 ? 60 : -60) + (random.nextFloat() - 0.5f) * 10;
            fern(c, paint, random, bx, by, angle + turn, side, level + 1);
        }
    }
}
