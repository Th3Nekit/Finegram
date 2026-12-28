/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.helpers;

import android.os.SystemClock;

import androidx.media3.common.C;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public final class FGMusicBeat {

    private static final int STEP_MS = 20;
    private static final int SIZE = 128;
    private static final int AHEAD_MS = 70;
    private static final float BASS_HZ = 150f;

    private final float[] levels = new float[SIZE];
    private volatile long steps;
    private volatile long start = C.TIME_UNSET;
    private volatile boolean moved = true;
    private volatile long asked;

    private int rate, channels;
    private boolean pcm;
    private boolean fresh;
    private int stepFrames, filled;
    private float smoothing, low, lower, energy, peak, average;

    public void onMoved() {
        moved = true;
    }

    public void onFlush(int sampleRate, int channelCount, int encoding) {
        final boolean changed = rate != sampleRate;
        rate = sampleRate;
        channels = channelCount;
        pcm = encoding == C.ENCODING_PCM_16BIT && sampleRate >= 1000 && channelCount > 0;
        stepFrames = Math.max(1, sampleRate * STEP_MS / 1000);
        smoothing = 1f - (float) Math.exp(-2 * Math.PI * BASS_HZ / Math.max(1, sampleRate));
        if (!moved && !changed) return;
        moved = false;
        fresh = true;
        start = C.TIME_UNSET;
        steps = 0;
        filled = 0;
        low = lower = energy = peak = average = 0f;
    }

    public boolean takeFresh() {
        final boolean value = fresh;
        fresh = false;
        return value;
    }

    public void setStart(long positionMs) {
        start = positionMs;
    }

    public void write(ByteBuffer buffer) {
        if (!pcm) return;
        final int frameSize = channels * 2;
        int frames = buffer.remaining() / frameSize;
        if (SystemClock.uptimeMillis() - asked > 1000) {
            for (frames += filled; frames >= stepFrames; frames -= stepFrames) push(0f);
            filled = frames;
            energy = 0f;
            return;
        }
        final ByteBuffer data = buffer.duplicate().order(ByteOrder.nativeOrder());
        final int second = channels > 1 ? 2 : 0;
        for (int i = 0, at = data.position(); i < frames; i++, at += frameSize) {
            final float sample = (data.getShort(at) + data.getShort(at + second)) / 65536f;
            low += smoothing * (sample - low);
            lower += smoothing * (low - lower);
            energy += lower * lower;
            if (++filled >= stepFrames) {
                push(measure((float) Math.sqrt(energy / filled)));
                filled = 0;
                energy = 0f;
            }
        }
    }

    private float measure(float volume) {
        peak = Math.max(volume, peak * 0.995f);
        final float value = volume / Math.max(0.02f, peak);
        final float hit = Math.max(0f, value - average);
        average += (value - average) * 0.06f;
        return Math.min(1f, value * 0.3f + hit * 1.5f);
    }

    private void push(float level) {
        final long step = steps;
        levels[(int) (step % SIZE)] = level;
        steps = step + 1;
    }

    public float at(long positionMs) {
        asked = SystemClock.uptimeMillis();
        final long from = start, ready = steps;
        if (from == C.TIME_UNSET || positionMs < from) return 0f;
        final long now = (positionMs - from) / STEP_MS;
        if (now >= ready || ready - now >= SIZE) return 0f;
        final float place = Math.min(ready - 1, Math.max(0f, (positionMs - from + AHEAD_MS) / (float) STEP_MS - 0.5f));
        final long step = (long) place;
        final float first = levels[(int) (step % SIZE)], second = levels[(int) (Math.min(ready - 1, step + 1) % SIZE)];
        return first + (second - first) * (place - step);
    }
}
