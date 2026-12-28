/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.newyear;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.view.View;

import com.th3nekit.finegram.core.ui.FGLiveLayer;

import org.telegram.messenger.AndroidUtilities;

public final class FGOnlineStar {

    private static final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path star = new Path();

    private final FGLiveLayer layer;
    private float x, y, size;

    public FGOnlineStar(View view) {
        layer = new FGLiveLayer(view, 66, this::twinkle);
    }

    private static void starPath(float cx, float cy, float outer) {
        star.rewind();
        float inner = outer * 0.5f;
        for (int i = 0; i < 10; i++) {
            double angle = -Math.PI / 2 + Math.PI * i / 5;
            float r = i % 2 == 0 ? outer : inner;
            float x = cx + (float) Math.cos(angle) * r, y = cy + (float) Math.sin(angle) * r;
            if (i == 0) star.moveTo(x, y); else star.lineTo(x, y);
        }
        star.close();
    }

    public void draw(Canvas canvas, float cx, float cy, float progress, int background, int color, boolean live) {
        if (progress <= 0f) return;
        paint.setStyle(Paint.Style.FILL_AND_STROKE);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(AndroidUtilities.dp(1.6f));
        paint.setColor(background);
        starPath(cx, cy, AndroidUtilities.dp(9.5f) * progress);
        canvas.drawPath(star, paint);
        paint.setStrokeWidth(AndroidUtilities.dp(1f));
        paint.setColor(color);
        starPath(cx, cy, AndroidUtilities.dp(6.4f) * progress);
        canvas.drawPath(star, paint);
        if (!NewYear.motion()) return;
        x = cx;
        y = cy;
        size = progress;
        final float reach = AndroidUtilities.dp(9.5f) * progress + AndroidUtilities.dp(4);
        layer.draw(canvas, cx - reach, cy - reach, cx + reach, cy + reach, live);
    }

    private void twinkle(Canvas canvas) {
        final float cx = x, cy = y, progress = size;
        long now = SystemClock.uptimeMillis();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(AndroidUtilities.dp(1.1f));
        for (int i = 0; i < 2; i++) {
            float phase = (now % 1600) / 1600f + i * 0.5f;
            phase -= (float) Math.floor(phase);
            float tw = (float) Math.sin(Math.PI * phase);
            if (tw <= 0.05f) continue;
            double angle = Math.toRadians(-35 + i * 110 + (cx % 40));
            float dist = AndroidUtilities.dp(9.5f) * progress;
            float sx = cx + (float) Math.cos(angle) * dist, sy = cy + (float) Math.sin(angle) * dist;
            float len = AndroidUtilities.dp(2.4f) * tw;
            paint.setColor(0xFFFFFFFF);
            paint.setAlpha((int) (230 * tw * progress));
            canvas.drawLine(sx - len, sy, sx + len, sy, paint);
            canvas.drawLine(sx, sy - len, sx, sy + len, paint);
        }
        paint.setAlpha(255);
    }
}
