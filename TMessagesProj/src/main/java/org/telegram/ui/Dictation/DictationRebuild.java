

package org.telegram.ui.Dictation;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.os.SystemClock;
import android.text.Layout;
import android.widget.EditText;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.Stardust;

public class DictationRebuild {


    public static final long SWEEP_MS = 900, MIN_MS = 800, MAX_MS = 1200;
    private long sweepMs = SWEEP_MS;


    public static long durationFor(int oldLines, int newLines) {
        return Math.max(MIN_MS, Math.min(MAX_MS, 700 + 70L * Math.max(oldLines, newLines)));
    }

    public long getDuration() {
        return sweepMs;
    }


    private static final float BLUE_HOLD = .12f, SETTLE_END = .28f, TAIL = .18f;


    public long doneUptime() {
        return start == 0 ? 0 : start + sweepMs + (crossfade ? (long) (TAIL * 1000) : 0);
    }

    public long endUptime() {
        return start == 0 ? 0 : start + sweepMs;
    }

    public static final CubicBezierInterpolator CURVE = new CubicBezierInterpolator(.42, 0, .22, 1);
    private static final float REVEAL_LAG = .06f;
    private static final float SLOPE = .9f;
    private static final int MAX_OLD = 1200, MAX_NEW = 1100;

    private final EditText et;
    private final Stardust dust = new Stardust(2600);
    private boolean active;
    private long start;
    private float f0, f1;
    private Bitmap oldBmp;
    private float[] oldS = new float[0], newS = new float[0];
    private int oldN, newN, oldP, newP;
    private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint maskPaint = new Paint(), tintPaint = new Paint();
    private final LinearGradient maskUp, maskDown, tintGrad;
    private final Matrix m = new Matrix();
    private int tint;
    private int oldScroll, visH;
    private float oldOriginWin, oldShift;
    private final int[] loc = new int[2];

    private float offsetY() {
        return et instanceof org.telegram.ui.Components.EditTextEffects ? ((org.telegram.ui.Components.EditTextEffects) et).getOffsetY() : 0f;
    }
    private float soft;


    private boolean crossfade, anchorOnFirstFrame;
    private float crossHalf;
    private float revealLag = REVEAL_LAG;
    private int[] pxBuf;


    public void setCrossfade(boolean on) {
        crossfade = on;
        anchorOnFirstFrame = on;
        revealLag = on ? 0f : REVEAL_LAG;
        crossHalf = AndroidUtilities.dp(5);
    }


    public float getCrossHalf() {
        return crossHalf;
    }


    public static long crossDurationFor(int oldLines, int newLines) {
        return Math.max(600, Math.min(900, 540 + 60L * Math.max(oldLines, newLines)));
    }


    public void prewarm(int w, int h) {
        if (w <= 0 || h <= 0) return;
        final int need = (w + AndroidUtilities.dp(4)) * h;
        if (pxBuf == null || pxBuf.length < need) {
            try {
                pxBuf = new int[need];
            } catch (Throwable ignore) {
            }
        }
        try {
            final Bitmap b = Bitmap.createBitmap(AndroidUtilities.dp(24), AndroidUtilities.dp(12), Bitmap.Config.ARGB_8888);
            final Canvas c = new Canvas(b);
            c.drawColor(0xFF000000);
            final int saveOldScroll = oldScroll, saveVisH = visH;
            oldScroll = 0;
            visH = b.getHeight();
            final int n = sample(b, 64, true);
            for (int i = 0; i < n; i++) dust.spawn(oldS[i * 3], oldS[i * 3 + 1], 1, -1, .05f, 0f);
            dust.draw(c, 1f);
            dust.clear();
            oldN = 0;
            oldScroll = saveOldScroll;
            visH = saveVisH;
            b.recycle();
        } catch (Throwable ignore) {
        }
    }

    public DictationRebuild(EditText et) {
        this.et = et;

        maskUp = new LinearGradient(0, 0, 1, 0, 0x00000000, 0xFF000000, Shader.TileMode.CLAMP);
        maskDown = new LinearGradient(0, 0, 1, 0, 0xFF000000, 0x00000000, Shader.TileMode.CLAMP);
        tintGrad = new LinearGradient(0, 0, 1, 0, 0x00FFFFFF, 0xFFFFFFFF, Shader.TileMode.CLAMP);
        maskPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        tintPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
        soft = AndroidUtilities.dp(22);
    }

    public boolean isActive() {
        return active;
    }


    public float sweep() {
        if (!active) return -1f;
        if (start == 0) return 0f;
        return CURVE.getInterpolation(Math.min(1f, (SystemClock.uptimeMillis() - start) / (float) sweepMs));
    }

    private float frontAt(float seconds) {
        final float e = CURVE.getInterpolation(Math.max(0f, Math.min(1f, seconds * 1000f / (sweepMs - revealLag * 1000f))));
        return f0 + (f1 - f0) * e;
    }


    public boolean begin(float band0, float band1, boolean dark, int tintColor) {
        cancel();
        final Layout l = et.getLayout();
        if (l == null || l.getWidth() <= 0 || l.getHeight() <= 0) return false;
        try {
            oldBmp = Bitmap.createBitmap(l.getWidth() + AndroidUtilities.dp(4), l.getHeight(), Bitmap.Config.ARGB_8888);
        } catch (Throwable e) {
            return false;
        }
        drawLayout(l, new Canvas(oldBmp));

        oldScroll = et.getScrollY();
        visH = Math.max(1, et.getHeight() - et.getTotalPaddingTop() - et.getTotalPaddingBottom());
        oldN = sample(oldBmp, MAX_OLD, true);
        et.getLocationInWindow(loc);
        oldOriginWin = loc[1] + et.getTotalPaddingTop() - oldScroll + offsetY();
        f0 = band0;
        f1 = band1;
        if (tint != tintColor || tintPaint.getColorFilter() == null) {
            tint = tintColor;
            tintPaint.setColorFilter(new android.graphics.PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN));
        }
        dust.clear();
        dust.setDark(dark);
        dust.tones = DictationGlow.themeTones(dark);
        dust.lift = AndroidUtilities.dp(10);
        return true;
    }


    public void afterReplace(long durationMs) {
        sweepMs = durationMs;
        final Layout l = et.getLayout();
        newN = 0;
        if (l != null && l.getWidth() > 0 && l.getHeight() > 0) {
            Bitmap b = null;
            try {
                b = Bitmap.createBitmap(l.getWidth() + AndroidUtilities.dp(4), l.getHeight(), Bitmap.Config.ARGB_8888);
                drawLayout(l, new Canvas(b));
                newN = sample(b, MAX_NEW, false);
            } catch (Throwable ignore) {
            } finally {
                if (b != null) b.recycle();
            }
        }
        oldP = newP = 0;


        start = SystemClock.uptimeMillis();
        startFired = false;
        active = true;
        et.invalidate();
    }


    public long timeToFront(float d) {
        if (f1 <= f0) return 0;
        float lo = 0, hi = sweepMs / 1000f;
        for (int i = 0; i < 24; i++) {
            final float mid = (lo + hi) / 2f;
            if (frontAt(mid) < d) lo = mid; else hi = mid;
        }
        return (long) (hi * 1000f);
    }


    public long textStartMs() {
        return timeToFront(SLOPE * oldScroll);
    }

    public long textEndMs() {
        final Layout l = et.getLayout();
        final float w = l != null ? l.getWidth() : 0;
        return timeToFront(w + SLOPE * (oldScroll + visH)) + (long) (revealLag * 1000);
    }

    public void cancel() {
        active = false;
        start = 0;
        if (oldBmp != null) {
            oldBmp.recycle();
            oldBmp = null;
        }
        dust.clear();
    }

    private void drawLayout(Layout l, Canvas c) {
        et.getPaint().setColor(et.getCurrentTextColor());
        l.draw(c);
    }


    private int sample(Bitmap b, int max, boolean old) {
        final int w = b.getWidth(), h = b.getHeight();
        if (pxBuf == null || pxBuf.length < w * h) pxBuf = new int[w * h];
        final int[] px = pxBuf;
        b.getPixels(px, 0, w, 0, 0, w, h);
        final int step = Math.max(1, Math.round(AndroidUtilities.density * .8f));
        int cand = 0;
        for (int y = 0; y < h; y += step) for (int x = 0; x < w; x += step) if ((px[y * w + x] >>> 24) > 90) cand++;
        final float keep = cand > max ? max / (float) cand : 1f;
        float[] s = old ? oldS : newS;
        if (s.length < Math.min(cand, max + 32) * 3) s = new float[(Math.min(cand, max + 32)) * 3];
        int n = 0;
        for (int y = 0; y < h; y += step) {
            for (int x = 0; x < w; x += step) {
                if ((px[y * w + x] >>> 24) <= 90) continue;
                if (old && (y < oldScroll - step || y > oldScroll + visH + step)) continue;
                if (dust.rand() > keep || (n + 1) * 3 > s.length) continue;
                final float fx = x + (dust.rand() - .5f) * step, fy = y + (dust.rand() - .5f) * step;
                s[n * 3] = fx;
                s[n * 3 + 1] = fy;
                s[n * 3 + 2] = fx + SLOPE * fy;
                n++;
            }
        }
        sortByD(s, n);
        if (old) oldS = s; else newS = s;
        return n;
    }

    private static void sortByD(float[] s, int n) {

        final Integer[] idx = new Integer[n];
        for (int i = 0; i < n; i++) idx[i] = i;
        java.util.Arrays.sort(idx, (a, b) -> Float.compare(s[a * 3 + 2], s[b * 3 + 2]));
        final float[] c = java.util.Arrays.copyOf(s, n * 3);
        for (int i = 0; i < n; i++) {
            final int j = idx[i];
            s[i * 3] = c[j * 3];
            s[i * 3 + 1] = c[j * 3 + 1];
            s[i * 3 + 2] = c[j * 3 + 2];
        }
    }

    private Runnable onStart;


    public void setOnStart(Runnable r) {
        onStart = r;
    }

    private boolean startFired;

    private float elapsed() {
        if (!startFired) {
            startFired = true;
            if (anchorOnFirstFrame) start = SystemClock.uptimeMillis();
            final Runnable r = onStart;
            onStart = null;
            if (r != null) r.run();
        }
        return (SystemClock.uptimeMillis() - start) / 1000f;
    }


    private void place(LinearGradient g, float a, float b) {
        final float len = (float) Math.sqrt(1 + SLOPE * SLOPE);
        final float ux = 1f / len, uy = SLOPE / len;

        final float ta = a / len, tb = b / len;
        m.reset();
        m.setScale(Math.max(.01f, tb - ta), 1);
        m.postRotate((float) Math.toDegrees(Math.atan2(uy, ux)));
        m.postTranslate(ta * ux, ta * uy);
        g.setLocalMatrix(m);
    }


    public int beginNew(Canvas c, float originX, float originY, int w, int h) {
        return c.saveLayer(originX - AndroidUtilities.dp(8), originY - AndroidUtilities.dp(40), originX + w + AndroidUtilities.dp(8), originY + h + AndroidUtilities.dp(40), null);
    }


    public void endNew(Canvas c, int sc, float originX, float originY, int w, int h) {
        final float t = elapsed();
        final float front = frontAt(t);
        final float reveal = frontAt(t - revealLag);
        final float l = -AndroidUtilities.dp(8), tp = -AndroidUtilities.dp(40), r = w + AndroidUtilities.dp(8), b = h + AndroidUtilities.dp(40);
        c.save();
        c.translate(originX, originY);

        if (crossfade) {


            final float a = frontAt(t - SETTLE_END), b2 = frontAt(t - BLUE_HOLD);
            place(tintGrad, a, Math.max(a + 1f, b2));

            final float over = t - sweepMs / 1000f;
            tintPaint.setAlpha(over <= 0f ? 255 : (int) (255 * Math.max(0f, 1f - over / TAIL)));
        } else {
            place(tintGrad, reveal - AndroidUtilities.dp(48), reveal);
        }
        tintPaint.setShader(tintGrad);
        c.drawRect(l, tp, r, b, tintPaint);

        if (crossfade) place(maskDown, front - crossHalf, front + crossHalf);
        else place(maskDown, reveal - soft, reveal);
        maskPaint.setShader(maskDown);
        c.drawRect(l, tp, r, b, maskPaint);
        c.restore();
        c.restoreToCount(sc);


        et.getLocationInWindow(loc);
        oldShift = oldOriginWin - (loc[1] + et.getTotalPaddingTop() - et.getScrollY() + offsetY());
        c.save();
        c.translate(originX, originY + oldShift);

        if (oldBmp != null && front - (crossfade ? crossHalf : soft) < f1) {
            final int s2 = c.saveLayer(l, oldScroll - AndroidUtilities.dp(2), Math.max(r, oldBmp.getWidth()), oldScroll + visH + AndroidUtilities.dp(2), null);
            c.drawBitmap(oldBmp, 0, 0, bmpPaint);
            if (crossfade) place(maskUp, front - crossHalf, front + crossHalf);
            else place(maskUp, front, front + soft);
            maskPaint.setShader(maskUp);
            c.drawRect(l, tp, Math.max(r, oldBmp.getWidth()), Math.max(b, oldBmp.getHeight() + AndroidUtilities.dp(40)), maskPaint);
            c.restoreToCount(s2);
        }
        spawn(front);
        dust.draw(c, 1f);
        c.restore();


        if (t * 1000f >= sweepMs + (crossfade ? TAIL * 1000f : 0f)) {
            cancel();
        } else {
            et.invalidate();
        }
    }

    private void spawn(float front) {
        final float dp1 = AndroidUtilities.density;

        final float left = Math.max(.05f, (sweepMs - (SystemClock.uptimeMillis() - start)) / 1000f);

        while (oldP < oldN && oldS[oldP * 3 + 2] <= front) {
            final int o = oldP * 3;
            oldP++;
            if (crossfade) {


                if (dust.rand() < .45f) continue;
                dust.spawn(oldS[o], oldS[o + 1], (26f + 60f * dust.rand()) * dp1, -(10f + 44f * dust.rand()) * dp1, Math.min(left, .12f + .14f * dust.rand()), 0f);
                continue;
            }
            dust.spawn(oldS[o], oldS[o + 1], (10f + 34f * dust.rand()) * dp1, -(6f + 20f * dust.rand()) * dp1, Math.min(left, .26f + .3f * dust.rand()), 0f);
        }

        while (newP < newN && newS[newP * 3 + 2] <= front) {
            final int o = newP * 3;
            final float qx = newS[o], qy = newS[o + 1] - oldShift;
            newP++;
            final float sy = et.getScrollY();
            if (newS[o + 1] < sy - AndroidUtilities.dp(2) || newS[o + 1] > sy + visH + AndroidUtilities.dp(2)) continue;
            dust.spawnConverge(qx + (6f + 16f * dust.rand()) * dp1, qy + (dust.rand() - .5f) * 14f * dp1, qx, qy, Math.min(left, revealLag + .04f + .08f * dust.rand()), 0f);
        }
    }
}
