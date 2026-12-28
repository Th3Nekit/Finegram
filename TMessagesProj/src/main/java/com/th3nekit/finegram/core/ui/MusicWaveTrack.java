/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

public final class MusicWaveTrack {
    private final Path path = new Path();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private long lastFrame;
    private float phase;
    private float amplitude;
    private float shapeLength = -1f;
    private float shapeHeight = -1f;
    private float shapeWave = -1f;

    public boolean beginFrame(long now, boolean playing, boolean motionAllowed) {
        float target = playing ? 1f : 0f;
        long elapsed = lastFrame == 0 ? 0 : Math.max(0, Math.min(48, now - lastFrame));
        lastFrame = now;
        if (!motionAllowed) {
            amplitude = target;
            return false;
        }
        if (playing) phase = (phase + elapsed / 1000f) % 1f;
        float change = elapsed / 150f;
        amplitude = amplitude < target ? Math.min(target, amplitude + change) : Math.max(target, amplitude - change);
        return playing || amplitude != target;
    }

    public void resetClock() {
        lastFrame = 0;
    }

    public void draw(Canvas canvas, float start, float end, float y, float origin, float activeEnd,
                     float density, float thickness, Paint color) {
        if (end <= start || density <= 0 || !Float.isFinite(end) || !Float.isFinite(start)) return;
        float wavelength = 24f * density;
        float height = 3f * density * amplitude;
        float step = Math.max(1f, 2f * density);
        path.rewind();
        for (float x = start; ; x = Math.min(end, x + step)) {
            float taper = Math.max(0f, Math.min(1f, Math.min(x - origin, activeEnd - x) / (wavelength / 4f)));
            float offset = height * taper * (float) Math.sin((x - origin) / wavelength * Math.PI * 2 - phase * Math.PI * 2);
            if (x == start) path.moveTo(x, y + offset);
            else path.lineTo(x, y + offset);
            if (x >= end) break;
        }
        paint.setColor(color.getColor());
        paint.setAlpha(color.getAlpha());
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(thickness);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        canvas.drawPath(path, paint);
    }

    public void drawRunning(Canvas canvas, float start, float end, float length, float y, float wavelength, float height,
                            float thickness, int color) {
        if (end <= start || wavelength <= 0) return;
        float lift = height * amplitude * Math.min(1f, (end - start) / wavelength);
        paint.setColor(color);
        paint.setStrokeWidth(thickness);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        if (lift < .1f) {
            paint.setStyle(Paint.Style.STROKE);
            canvas.drawLine(start, y, end, y, paint);
            return;
        }
        if (shapeLength != length || shapeWave != wavelength || Math.abs(shapeHeight - lift) > .05f) {
            shapeLength = length;
            shapeWave = wavelength;
            shapeHeight = lift;
            path.rewind();
            float step = wavelength / 20f;
            int count = (int) Math.ceil((length + wavelength * 2) / step);
            for (int i = 0; i <= count; i++) {
                float x = i * step;
                float offset = shapeHeight * (float) Math.sin(x / wavelength * Math.PI * 2);
                if (i == 0) path.moveTo(x, offset);
                else path.lineTo(x, offset);
            }
        }
        float shift = phase * wavelength;
        int save = canvas.save();
        canvas.clipRect(start, y - height - thickness, end, y + height + thickness);
        canvas.translate(start - wavelength + shift, y);
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawPath(path, paint);
        canvas.restoreToCount(save);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(start, y + waveAt(0, shift, wavelength), thickness / 2f, paint);
        canvas.drawCircle(end, y + waveAt(end - start, shift, wavelength), thickness / 2f, paint);
    }

    private float waveAt(float x, float shift, float wavelength) {
        return shapeHeight * (float) Math.sin((x - shift) / wavelength * Math.PI * 2);
    }
}
