/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.chats.ui;

import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;
import android.os.Build;
import android.view.Choreographer;

public final class MessageMenuAnimator implements Choreographer.FrameCallback {

    public interface Listener {
        void onStart();
        void onProgress(float fraction);
        void onFinish(boolean cancelled);
    }

    private static final long MAX_STEP_NANOS = 24_000_000L;

    private final float durationNanos;
    private final TimeInterpolator interpolator;
    private final Listener listener;
    private int framesBeforeStart;
    private long previousFrame;
    private long elapsed;
    private boolean running;

    public MessageMenuAnimator(long durationMs, int framesBeforeStart, TimeInterpolator interpolator, Listener listener) {
        float scale = Build.VERSION.SDK_INT >= 33 ? ValueAnimator.getDurationScale() : 1f;
        this.durationNanos = Math.max(1f, durationMs * 1_000_000f * scale);
        this.framesBeforeStart = framesBeforeStart;
        this.interpolator = interpolator;
        this.listener = listener;
    }

    public void start() {
        running = true;
        Choreographer.getInstance().postFrameCallback(this);
    }

    public void cancel() {
        if (!running) return;
        running = false;
        Choreographer.getInstance().removeFrameCallback(this);
        listener.onFinish(true);
    }

    @Override
    public void doFrame(long frameTime) {
        if (!running) return;
        if (framesBeforeStart > 0) {
            framesBeforeStart--;
            Choreographer.getInstance().postFrameCallback(this);
            return;
        }
        if (previousFrame == 0) {
            listener.onStart();
        } else {
            elapsed += Math.min(MAX_STEP_NANOS, frameTime - previousFrame);
        }
        previousFrame = frameTime;
        float fraction = Math.min(1f, elapsed / durationNanos);
        listener.onProgress(interpolator.getInterpolation(fraction));
        if (!running) return;
        if (fraction >= 1f) {
            running = false;
            listener.onFinish(false);
        } else {
            Choreographer.getInstance().postFrameCallback(this);
        }
    }
}
