/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui;

import android.graphics.Canvas;
import android.graphics.RecordingCanvas;
import android.graphics.RenderNode;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewParent;
import android.view.animation.AnimationUtils;

import androidx.annotation.RequiresApi;

import org.telegram.messenger.AndroidUtilities;

public final class FGLiveLayer {

    public interface Painter {
        void paint(Canvas canvas);
    }

    private static final long HOST_REFRESH_MS = 1000;
    private static double anchor;

    private final View host;
    private final Runnable refresh;
    private final Painter painter;
    private final long frameMs;
    private final Runnable tick = this::tick;

    private Object node;
    private long hostDrawnAt;
    private boolean layered;
    private boolean pending;

    public FGLiveLayer(View host, long frameMs, Painter painter) {
        this(host, host::invalidate, frameMs, painter);
    }

    public FGLiveLayer(View host, Runnable refresh, long frameMs, Painter painter) {
        this.host = host;
        this.refresh = refresh;
        this.frameMs = frameMs;
        this.painter = painter;
    }

    public void draw(Canvas canvas, float left, float top, float right, float bottom, boolean moving) {
        final boolean main = Looper.myLooper() == Looper.getMainLooper();
        if (!moving || !main || !canvas.isHardwareAccelerated() || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            painter.paint(canvas);
        } else {
            if (node == null) node = new Node();
            ((Node) node).setBounds((int) Math.floor(left), (int) Math.floor(top), (int) Math.ceil(right), (int) Math.ceil(bottom));
            ((Node) node).record(painter);
            ((Node) node).draw(canvas);
        }
        if (!moving || !main || !canvas.isHardwareAccelerated()) return;
        layered = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q;
        hostDrawnAt = SystemClock.uptimeMillis();
        schedule();
    }

    static double nextFrame(double frame, double period, int skip) {
        final double step = period * skip;
        final double passed = (frame - anchor) / step;
        if (passed < 0 || passed > 64 || Math.abs(passed - Math.rint(passed)) * skip < 0.4) {
            anchor = frame;
            return frame + step;
        }
        return anchor + (Math.floor(passed) + 1) * step;
    }

    private void schedule() {
        if (pending) return;
        pending = true;
        final double period = 1000.0 / Math.max(30f, AndroidUtilities.screenRefreshRate);
        final double frame = AnimationUtils.currentAnimationTimeMillis();
        final double next = nextFrame(frame, period, Math.max(1, (int) Math.round(frameMs / period)));
        host.postOnAnimationDelayed(tick, Math.max(0, Math.round(next - period * 0.6 - SystemClock.uptimeMillis())));
    }

    private void tick() {
        pending = false;
        if (!host.isAttachedToWindow() || host.getWindowVisibility() != View.VISIBLE) return;
        final ViewParent parent = host.getParent();
        if (!layered || parent == null || SystemClock.uptimeMillis() - hostDrawnAt >= HOST_REFRESH_MS
                || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            refresh.run();
            return;
        }
        ((Node) node).record(painter);
        parent.onDescendantInvalidated(host, host);
        schedule();
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private static final class Node {
        private final RenderNode renderNode = new RenderNode("FGLive");
        private int left, top;

        void setBounds(int left, int top, int right, int bottom) {
            this.left = left;
            this.top = top;
            renderNode.setPosition(left, top, right, bottom);
        }

        void record(Painter painter) {
            final RecordingCanvas canvas = renderNode.beginRecording();
            try {
                canvas.translate(-left, -top);
                painter.paint(canvas);
            } finally {
                renderNode.endRecording();
            }
        }

        void draw(Canvas canvas) {
            canvas.drawRenderNode(renderNode);
        }
    }
}
