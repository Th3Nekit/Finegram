/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.profile;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RuntimeShader;
import android.os.Build;

import androidx.annotation.RequiresApi;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

public final class FGGiftDrops {

    private static String bodySource;
    private static String frontSource;
    private static String lightSource;
    private static String lensSource;
    private static boolean broken;

    private FGGiftDrops() {
    }

    public static boolean available() {
        if (Build.VERSION.SDK_INT < 33 || broken) return false;
        if (bodySource != null) return true;
        try {
            Context context = ApplicationLoader.applicationContext;
            bodySource = read(context, R.raw.fg_gift_drop_body);
            frontSource = read(context, R.raw.fg_gift_drop_front);
            lightSource = read(context, R.raw.fg_gift_light);
            lensSource = read(context, R.raw.fg_gift_lens);
            return true;
        } catch (Throwable e) {
            fail(e);
            return false;
        }
    }

    static void fail(Throwable e) {
        broken = true;
        FileLog.e(e);
        android.util.Log.e("FGGiftDrops", "shader unavailable", e);
    }

    private static String read(Context context, int id) throws Exception {
        try (InputStream input = context.getResources().openRawResource(id); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) out.write(buffer, 0, count);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    public static final class State {
        public float cx, cy, radius, alpha;
        public float time, flow, wobble, dim, fill, glow, grow;
        public float pullX, pullY, squashX, squashY;
        public int color;

        float shape() {
            final float pull = radius <= 0f ? 0f : (float) Math.hypot(pullX, pullY) / radius;
            final float squash = (float) Math.hypot(squashX, squashY);
            return radius * (1f + 0.1f * wobble) * (1f + 0.7f * Math.min(pull, 0.8f)) + radius * (0.45f * pull + 1.7f * squash) + AndroidUtilities.density * 2f;
        }

        public float extent() {
            return Math.min(shape() + glowExtent() * 0.5f, radius * 2.1f);
        }

        float glowExtent() {
            final float density = AndroidUtilities.density;
            return Math.max(2f, Math.min(4.5f, radius / density * 0.12f)) * 5f * density;
        }
    }

    public static final class Drop {
        private Object body;
        private Object front;
        private final Paint bodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint frontPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        public final State state = new State();
        public final Lens lens = new Lens();
        public boolean ownLens;
        public final FGGiftSparkles sparkles = new FGGiftSparkles();
        private android.graphics.Bitmap icon;
        private android.graphics.BitmapShader iconShader;

        public void setIcon(android.graphics.Bitmap bitmap) {
            if (icon == bitmap) return;
            icon = bitmap;
            iconShader = null;
        }

        public boolean hasIcon() {
            return icon != null;
        }

        public boolean drawBody(Canvas canvas) {
            return draw(canvas, true);
        }

        public boolean drawFront(Canvas canvas) {
            return draw(canvas, false);
        }

        private boolean draw(Canvas canvas, boolean bodyPass) {
            if (!available() || Build.VERSION.SDK_INT < 33) return false;
            if (state.alpha <= 0f || state.radius <= 0f || !canvas.isHardwareAccelerated()) return true;
            try {
                return drawApi33(canvas, bodyPass);
            } catch (Throwable e) {
                FileLog.e(e);
                return true;
            }
        }

        @RequiresApi(33)
        private boolean drawApi33(Canvas canvas, boolean bodyPass) {
            RuntimeShader shader;
            if (bodyPass) {
                if (body == null) {
                    try {
                        body = new RuntimeShader(bodySource);
                    } catch (Throwable e) {
                        fail(e);
                        return false;
                    }
                    bodyPaint.setShader((RuntimeShader) body);
                }
                shader = (RuntimeShader) body;
            } else {
                if (front == null) {
                    try {
                        front = new RuntimeShader(frontSource);
                    } catch (Throwable e) {
                        fail(e);
                        return false;
                    }
                    frontPaint.setShader((RuntimeShader) front);
                }
                shader = (RuntimeShader) front;
            }
            final float density = AndroidUtilities.density;
            final float box = Math.min(state.shape() + (bodyPass ? state.glowExtent() : AndroidUtilities.density * 2f), state.radius * 2.1f + state.glowExtent());
            final float left = state.cx - box, top = state.cy - box;
            set(shader, "u_origin", left, top);
            set(shader, "u_fw", 1f / density);
            set(shader, "u_p0", box / density, box / density, state.radius / density, density);
            uniforms(shader, state, density);
            set(shader, "u_p3", Color.red(state.color) / 255f, Color.green(state.color) / 255f, Color.blue(state.color) / 255f, state.fill);
            set(shader, "u_p4", state.glow, icon != null ? 1f : 0f, 0f, 0f);
            if (iconShader == null) {
                iconShader = new android.graphics.BitmapShader(icon != null ? icon : emptyIcon(), android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP);
                iconShader.setFilterMode(android.graphics.BitmapShader.FILTER_MODE_LINEAR);
            }
            shader.setInputShader("u_icon", iconShader);
            set(shader, "u_starCount", sparkles.fill(state.radius / density, state.time, state.grow));
            try {
                shader.setFloatUniform("u_stars", sparkles.output());
            } catch (IllegalArgumentException ignored) {
            }
            final Paint paint = bodyPass ? bodyPaint : frontPaint;
            paint.setAlpha((int) (255 * Math.min(1f, state.alpha)));
            canvas.drawRect(left, top, state.cx + box, state.cy + box, paint);
            return true;
        }
    }

    @RequiresApi(33)
    private static void uniforms(RuntimeShader shader, State state, float density) {
        set(shader, "u_p1", state.time % 3600f, state.flow % 3600f, state.wobble, state.dim);
        set(shader, "u_p2", state.pullX / density, state.pullY / density, state.squashX, state.squashY);
    }

    @RequiresApi(33)
    private static void set(RuntimeShader shader, String name, float... values) {
        try {
            if (values.length == 1) shader.setFloatUniform(name, values[0]);
            else if (values.length == 2) shader.setFloatUniform(name, values[0], values[1]);
            else shader.setFloatUniform(name, values[0], values[1], values[2], values[3]);
        } catch (IllegalArgumentException ignored) {
        }
    }

    private static android.graphics.Bitmap empty;

    private static android.graphics.Bitmap emptyIcon() {
        if (empty == null) empty = android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888);
        return empty;
    }

    public interface Content {
        void draw(Canvas canvas);
    }

    public static final class Lens {
        private static final int MAX = 8;
        private Object shader;
        private Object node;
        private boolean unavailable;
        private final State[] states = new State[MAX];
        private int count;
        private final float[] a = new float[MAX * 4], b = new float[MAX * 4], c = new float[MAX * 4];

        public void reset() {
            count = 0;
        }

        public boolean add(State state) {
            if (count >= MAX) return false;
            states[count++] = state;
            return true;
        }

        public void draw(Canvas canvas, Content content) {
            if (count == 0 || unavailable || !available() || Build.VERSION.SDK_INT < 33 || !canvas.isHardwareAccelerated()) return;
            try {
                drawApi33(canvas, content);
            } catch (Throwable e) {
                unavailable = true;
                FileLog.e(e);
                android.util.Log.e("FGGiftDrops", "lens unavailable", e);
            }
        }

        @RequiresApi(33)
        private void drawApi33(Canvas canvas, Content content) {
            if (shader == null) shader = new RuntimeShader(lensSource);
            if (node == null) node = new android.graphics.RenderNode("fg_gift_lens");
            final android.graphics.RenderNode n = (android.graphics.RenderNode) node;
            final RuntimeShader s = (RuntimeShader) shader;
            final float density = AndroidUtilities.density;
            float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
            for (int i = 0; i < count; i++) {
                final State state = states[i];
                final float reach = Math.min(state.radius * 2.1f, state.shape()) + state.radius * 0.5f + density * 2f;
                minX = Math.min(minX, state.cx - reach);
                minY = Math.min(minY, state.cy - reach);
                maxX = Math.max(maxX, state.cx + reach);
                maxY = Math.max(maxY, state.cy + reach);
            }
            final int left = (int) Math.floor(minX), top = (int) Math.floor(minY);
            final int width = (int) Math.ceil(maxX) - left + 1, height = (int) Math.ceil(maxY) - top + 1;
            n.setPosition(0, 0, width, height);
            n.setClipToBounds(true);
            final android.graphics.RecordingCanvas rc = n.beginRecording(width, height);
            try {
                rc.translate(-left, -top);
                content.draw(rc);
            } finally {
                n.endRecording();
            }
            for (int i = 0; i < count; i++) {
                final State state = states[i];
                final int o = i * 4;
                a[o] = state.cx - left;
                a[o + 1] = state.cy - top;
                a[o + 2] = state.radius / density;
                a[o + 3] = Math.min(state.radius * 2.1f, state.shape());
                b[o] = state.time % 3600f;
                b[o + 1] = state.flow % 3600f;
                b[o + 2] = state.wobble;
                b[o + 3] = Math.min(1f, state.alpha);
                c[o] = state.pullX / density;
                c[o + 1] = state.pullY / density;
                c[o + 2] = state.squashX;
                c[o + 3] = state.squashY;
            }
            final double sigma = density * 0.5 * 0.57735 + 0.5;
            final double w1 = Math.exp(-1.0 / (2.0 * sigma * sigma)), w2 = Math.exp(-4.0 / (2.0 * sigma * sigma));
            final double norm = 1.0 + 2.0 * (w1 + w2);
            s.setFloatUniform("u_a", a);
            s.setFloatUniform("u_b", b);
            s.setFloatUniform("u_c", c);
            s.setFloatUniform("u_count", count);
            s.setFloatUniform("u_scale", density);
            s.setFloatUniform("u_soft", (float) ((w1 + 2.0 * w2) / (w1 + w2)), (float) ((w1 + w2) / norm), (float) (1.0 / norm));
            n.setRenderEffect(android.graphics.RenderEffect.createRuntimeShaderEffect(s, "content"));
            canvas.save();
            canvas.translate(left, top);
            canvas.drawRenderNode(n);
            canvas.restore();
        }
    }

    public static final class Light {
        private Object shader;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float[] drops = new float[48];
        private final float[] colors = new float[48];
        private int count;

        public void reset() {
            count = 0;
        }

        public void add(float x, float y, float radius, int color, float strength) {
            if (count >= 12) return;
            drops[count * 4] = x;
            drops[count * 4 + 1] = y;
            drops[count * 4 + 2] = radius;
            colors[count * 4] = Color.red(color) / 255f;
            colors[count * 4 + 1] = Color.green(color) / 255f;
            colors[count * 4 + 2] = Color.blue(color) / 255f;
            colors[count * 4 + 3] = strength;
            count++;
        }

        public void draw(Canvas canvas, float cx, float cy, float halfW, float halfH, float corner, float alpha) {
            if (count == 0 || alpha <= 0f || !available() || Build.VERSION.SDK_INT < 33 || !canvas.isHardwareAccelerated()) return;
            try {
                drawApi33(canvas, cx, cy, halfW, halfH, corner, alpha);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }

        @RequiresApi(33)
        private void drawApi33(Canvas canvas, float cx, float cy, float halfW, float halfH, float corner, float alpha) {
            if (shader == null) {
                shader = new RuntimeShader(lightSource);
                paint.setShader((RuntimeShader) shader);
                paint.setBlendMode(android.graphics.BlendMode.PLUS);
            }
            final RuntimeShader s = (RuntimeShader) shader;
            s.setFloatUniform("u_center", cx, cy);
            s.setFloatUniform("u_half", halfW, halfH);
            s.setFloatUniform("u_corner", Math.min(corner, Math.min(halfW, halfH)));
            s.setFloatUniform("u_rim", AndroidUtilities.dp(7));
            s.setFloatUniform("u_count", count);
            s.setFloatUniform("u_drops", drops);
            s.setFloatUniform("u_colors", colors);
            paint.setAlpha((int) (255 * Math.min(1f, alpha)));
            canvas.drawRect(cx - halfW - 2, cy - halfH - 2, cx + halfW + 2, cy + halfH + 2, paint);
        }
    }
}
