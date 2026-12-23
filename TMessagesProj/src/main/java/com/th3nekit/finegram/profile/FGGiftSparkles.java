/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.profile;

public final class FGGiftSparkles {

    public static final int COUNT = 16;

    private static final class Star {
        double x, y, vx, vy;
        double size, phase, tilt, spin, rate, weight;
        boolean front, keep;
        double pushX, pushY;
    }

    private final Star[] stars = new Star[COUNT];
    private boolean hasCenter;
    private double lastX, lastY;
    private double velocityX, velocityY, accelerationX, accelerationY;
    private double stir;
    private long seed = 7L;
    private final float[] output = new float[COUNT * 8];

    public FGGiftSparkles() {
        for (int i = 0; i < COUNT; i++) {
            final Star s = new Star();
            final double angle = next() * 2.0 * Math.PI;
            final double dist = Math.sqrt(next()) * 0.62 + 0.15;
            final boolean big = next() < 0.3;
            s.x = dist * Math.cos(angle);
            s.y = dist * Math.sin(angle);
            s.size = next() * (big ? 0.03 : 0.025) + (big ? 0.085 : 0.055);
            s.phase = next() * 2.0 * Math.PI;
            s.tilt = (next() - 0.5) * 0.9;
            s.spin = (next() - 0.5) * 0.5;
            s.rate = next() * 0.5 + 0.5;
            s.front = i % 3 != 0;
            s.weight = big ? 1.3 : 0.9;
            s.keep = (i & 1) == 0;
            stars[i] = s;
        }
    }

    private double next() {
        seed = seed * 0x5851f42d4c957f2dL + 0x14057b7ef767814fL;
        return (seed >>> 11) / 9007199254740992.0;
    }

    public void step(float dtRaw, float centerX, float centerY, float radius, float grow) {
        final double dt = Math.min(1.0 / 30.0, dtRaw);
        if (dt <= 0) return;
        if (hasCenter && radius > 1f) {
            final double oldX = velocityX, oldY = velocityY;
            final double vb = 1.0 - Math.exp(-dt / 0.03);
            velocityX += vb * ((centerX - lastX) / dt - velocityX);
            velocityY += vb * ((centerY - lastY) / dt - velocityY);
            final double ab = 1.0 - Math.exp(-dt / 0.05);
            accelerationX += ab * ((velocityX - oldX) / dt - accelerationX);
            accelerationY += ab * ((velocityY - oldY) / dt - accelerationY);
            stir = Math.min(1.0, stir + dt * (Math.hypot(accelerationX, accelerationY) / radius) * 0.08);
            stir *= Math.exp(-dt / 1.6);
            final double g = grow < 0f ? 0.0 : Math.min(1.0, grow);
            final double reach = g * 0.18 + 0.34;
            for (Star s : stars) {
                s.pushX = 0;
                s.pushY = 0;
            }
            for (int i = 0; i < COUNT; i++) {
                final Star a = stars[i];
                if (!a.keep && g >= 0.5) continue;
                for (int j = i + 1; j < COUNT; j++) {
                    final Star b = stars[j];
                    if (!b.keep && g >= 0.5) continue;
                    final double dx = a.x - b.x, dy = a.y - b.y;
                    final double d = Math.max(0.001, Math.hypot(dx, dy));
                    if (d < reach) {
                        final double f = (reach - d) / reach * 2.4;
                        a.pushX += dx / d * f;
                        a.pushY += dy / d * f;
                        b.pushX -= dx / d * f;
                        b.pushY -= dy / d * f;
                    }
                }
            }
            final double k = 0.9 / radius;
            final double inner = g * 0.06 + 0.36;
            for (Star s : stars) {
                final double r = Math.hypot(s.x, s.y);
                final double swirl = stir * 0.9 + 0.08;
                double fx = -s.y * swirl, fy = s.x * swirl;
                if (stir > 0.02) {
                    fx += Math.cos(s.y * 4.0 - s.phase) * Math.sin(s.x * 5.0 + s.phase * 3.0) * 1.2 * stir;
                    fy += Math.cos(s.x * 4.0 + s.phase) * 1.2 * stir;
                }
                final double drag = 3.0 - stir * 1.8;
                double ax = (fx - s.vx) * drag - accelerationX * k * s.weight + s.pushX;
                double ay = s.weight * 0.03 * (1.0 - stir) - accelerationY * k * s.weight + (fy - s.vy) * drag + s.pushY;
                if (r < inner && r > 0.001) {
                    ax += s.x / r * (inner - r) * 6.0;
                    ay += s.y / r * (inner - r) * 6.0;
                }
                if (r > 0.78) {
                    ax += s.x / r * (r - 0.78) * -90.0;
                    ay += s.y / r * (r - 0.78) * -90.0;
                }
                s.vx += dt * ax;
                s.vy += dt * ay;
                final double speed = Math.hypot(s.vx, s.vy);
                if (speed > 5.0) {
                    s.vx *= 5.0 / speed;
                    s.vy *= 5.0 / speed;
                }
                s.x += dt * s.vx;
                s.y += dt * s.vy;
                final double limit = Math.hypot(s.x, s.y);
                if (limit > 0.88) {
                    s.x *= 0.88 / limit;
                    s.y *= 0.88 / limit;
                }
            }
        }
        lastX = centerX;
        lastY = centerY;
        hasCenter = true;
    }

    public int fill(float radius, float time, float grow) {
        final double g = grow < 0f ? 0.0 : Math.min(1.0, grow);
        int n = 0;
        for (Star s : stars) {
            if (!s.keep && 1.0 - g < 0.02) continue;
            final double twinkle = Math.sin(s.phase + time * s.rate);
            final double angle = s.tilt + time * s.spin;
            final double visible = s.keep ? 1.0 : 1.0 - g;
            final double scale = s.keep ? g + g + 1.0 : 1.0;
            final double light = Math.min(1.0, (twinkle * 0.5 + 0.5) * visible);
            final int o = n * 8;
            output[o] = (float) (s.x * radius);
            output[o + 1] = (float) (s.y * radius);
            output[o + 2] = (float) (scale * radius * s.size * (light * 0.2 + 0.8));
            output[o + 3] = (float) Math.cos(angle);
            output[o + 4] = (float) -Math.sin(angle);
            output[o + 5] = (float) (visible * (light * 0.55 + 0.35));
            output[o + 6] = (float) (light * 0.4);
            output[o + 7] = s.front ? 1f : 0f;
            n++;
        }
        return n;
    }

    public float[] output() {
        return output;
    }
}
