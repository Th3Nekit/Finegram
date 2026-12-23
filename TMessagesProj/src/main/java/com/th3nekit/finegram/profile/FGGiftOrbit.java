/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.profile;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class FGGiftOrbit {

    public static final float AVATAR_RADIUS = 60f;
    private static final float REFERENCE = 138f;
    private static final float CRUISE = 0.35f;
    private static final float MAX_SPEED = 8f;
    private static final float[][] RINGS = {
            {96f, 30f, 14f, 30f},
            {138f, 26f, -10f, 26f},
            {176f, 22f, 6f, 22f},
    };
    private static final int[] RING_ORDER = {1, 0, 2};

    public static final class Satellite {
        public final long id;
        public int index;
        int ringIndex;
        float ringRadius, tilt, roll, size;
        float angle, speed;
        final float[] offset = new float[3];
        final float[] offsetVelocity = new float[3];
        float grow, growVelocity;
        float presence, presenceVelocity;
        boolean leaving, held, landing, launched;
        float pop = -1f;
        float pullVelocityX, pullVelocityY;
        float smoothVelocityX, smoothVelocityY;
        float lastX = Float.NaN, lastY = Float.NaN;
        float bodyRadius;
        float px, py, pz;

        public float x, y, z, radius;
        public float pullX, pullY;
        public float squashX, squashY;
        public float growth;
        public float depth;

        Satellite(long id) {
            this.id = id;
        }

        public float ringRadius() {
            return ringRadius;
        }

        public boolean isHeld() {
            return held;
        }
    }

    private final ArrayList<Satellite> satellites = new ArrayList<>();
    private final Map<Satellite, Float> spacing = new HashMap<>();
    private float direction = 1f;
    private float crowd = 1f;
    private boolean reduceMotion;
    private float boundsLeft = -201f, boundsTop = -136f, boundsRight = 201f, boundsBottom = 266f;
    private float clock;

    private static final int TOUCH_NONE = 0, TOUCH_SPIN = 1, TOUCH_HELD = 2;
    private int touch = TOUCH_NONE;
    private Satellite heldSatellite;
    private float startX, startY, translationX, translationY, lastTranslationX;
    private float touchStart;

    public List<Satellite> satellites() {
        return satellites;
    }

    public void setReduceMotion(boolean reduceMotion) {
        this.reduceMotion = reduceMotion;
    }

    public void setBounds(float left, float top, float right, float bottom) {
        boundsLeft = left;
        boundsTop = top;
        boundsRight = right;
        boundsBottom = bottom;
    }

    public void setGifts(long[] ids, boolean appear) {
        final HashMap<Long, Integer> wanted = new HashMap<>();
        for (int i = 0; i < ids.length; i++) wanted.put(ids[i], i);
        for (Satellite s : satellites) {
            final Integer index = wanted.get(s.id);
            if (index == null) {
                s.leaving = true;
            } else {
                s.leaving = false;
                s.index = index;
            }
        }
        float base = 0.6f;
        for (Satellite s : satellites) {
            if (!s.leaving && s.index == 0) {
                base = s.angle;
                break;
            }
        }
        for (int i = 0; i < ids.length; i++) {
            if (find(ids[i]) != null) continue;
            float angle = base + (i % 3) * 2.0943952f;
            for (Satellite s : satellites) {
                if (!s.leaving && s.index == i - 3) {
                    angle = s.angle + (float) Math.PI;
                    break;
                }
            }
            final Satellite s = new Satellite(ids[i]);
            s.index = i;
            s.ringIndex = RING_ORDER[i % 3];
            final float[] ring = RINGS[s.ringIndex];
            s.ringRadius = ring[0];
            s.tilt = ring[1];
            s.roll = ring[2];
            s.size = ring[3];
            s.angle = angle;
            s.speed = CRUISE * direction;
            s.presence = appear ? 0f : 1f;
            satellites.add(s);
        }
        if (heldSatellite != null && heldSatellite.leaving) {
            heldSatellite = null;
            touch = TOUCH_NONE;
        }
    }

    private Satellite find(long id) {
        for (Satellite s : satellites) if (s.id == id && !s.leaving) return s;
        return null;
    }

    public Satellite satellite(long id) {
        for (Satellite s : satellites) if (s.id == id) return s;
        return null;
    }

    static void ringPosition(float angle, float radius, float tiltDeg, float rollDeg, float[] out) {
        final double tilt = tiltDeg * Math.PI / 180.0, roll = rollDeg * Math.PI / 180.0;
        final double c = Math.cos(angle) * radius;
        final double s = Math.sin(angle) * radius;
        final double flat = s * Math.sin(tilt);
        final double cr = Math.cos(roll), sr = Math.sin(roll);
        out[0] = (float) (c * cr - flat * sr);
        out[1] = (float) (c * sr + flat * cr);
        out[2] = (float) (s * Math.cos(tilt));
    }

    private static float wrap(float a) {
        float v = (float) (a % (2 * Math.PI));
        if (v > Math.PI) v -= 2 * Math.PI;
        if (v <= -Math.PI) v += 2 * Math.PI;
        return v;
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }

    private static float softClamp(float v, float lo, float hi) {
        if (v < lo) return lo - 16f * (float) Math.tanh((lo - v) * 0.0625f);
        if (v > hi) return hi + 16f * (float) Math.tanh((v - hi) * 0.0625f);
        return v;
    }

    private void updateSpacing() {
        spacing.clear();
        final ArrayList<Satellite> active = new ArrayList<>();
        for (Satellite s : satellites) if (!s.leaving) active.add(s);
        final int n = active.size();
        if (n < 2) return;
        Collections.sort(active, (a, b) -> Float.compare(wrap(a.angle), wrap(b.angle)));
        final float step = (float) (2 * Math.PI / n);
        double sx = 0, sy = 0;
        for (int i = 0; i < n; i++) {
            final double a = active.get(i).angle - step * i;
            sx += Math.cos(a);
            sy += Math.sin(a);
        }
        final float phase = (float) Math.atan2(sy, sx);
        for (int i = 0; i < n; i++) {
            final Satellite s = active.get(i);
            spacing.put(s, direction * wrap(s.angle - phase - step * i));
        }
    }

    private final float[] ring = new float[3];
    private final float[] ringA = new float[3];
    private final float[] ringB = new float[3];

    public void step(float dtRaw) {
        final float dt = clamp(dtRaw, 0f, 1f / 30f);
        if (dt <= 0f) return;
        clock += dt;
        updateSpacing();
        int active = 0;
        for (Satellite s : satellites) if (!s.leaving) active++;
        final float crowdTarget = active > 3 ? Math.max(0.5f, (active - 4) * -0.06f + 0.92f) : 1f;
        crowd += (crowdTarget - crowd) * (1f - (float) Math.exp(-dt / 0.4f));
        final float speedBlend = 1f - (float) Math.exp(-dt / 0.9f);
        for (Satellite s : satellites) {
            final boolean held = touch == TOUCH_HELD && heldSatellite == s;
            s.held = held;
            if (!held && !s.landing) {
                if (touch != TOUCH_SPIN) {
                    final Float err = spacing.get(s);
                    final float factor = err == null ? 0f : clamp(err * -0.6f, -0.55f, 0.55f);
                    s.speed += speedBlend * (CRUISE * direction * (factor + 1f) - s.speed);
                }
                s.speed = clamp(s.speed, -MAX_SPEED, MAX_SPEED);
                s.angle += dt * s.speed;
            }
            s.growVelocity += dt * (((held ? 1f : 0f) - s.grow) * 200f - (reduceMotion ? 31.112698f : 15f) * s.growVelocity);
            s.grow += dt * s.growVelocity;
            final float presenceDamping = reduceMotion ? 27.828043f : s.leaving ? 14f : 9.5f;
            s.presenceVelocity += dt * (((s.leaving ? 0f : 1f) - s.presence) * 160f - presenceDamping * s.presenceVelocity);
            s.presence += dt * s.presenceVelocity;
            if (s.leaving && s.presence <= 0f) s.presence = 0f;
            final float g = clamp(s.grow, 0f, 1f);
            ringPosition(s.angle, s.ringRadius, s.tilt, s.roll, ring);
            float tx = 0f, ty = 0f, tz = 0f;
            if (held) {
                float rx = 0f, ry = 0f;
                final float len = (float) Math.hypot(translationX, translationY);
                if (len > 0.01f) {
                    final float f = (len - 55f * (float) Math.tanh(len / 110f)) / len;
                    rx = translationX * f;
                    ry = translationY * f;
                }
                final float inset = s.bodyRadius * 0.45f;
                tx = softClamp(ring[0] + rx - 34f * g, boundsLeft + inset, boundsRight - inset) - ring[0];
                ty = softClamp(ring[1] + ry - 46f * g, boundsTop + inset, boundsBottom - inset) - ring[1];
                tz = Math.max(0f, 40f - ring[2]);
            }
            final float stiffness = held ? 260f : 90f;
            final float damping = reduceMotion ? (held ? 35.473934f : 20.871033f) : (held ? 26f : 9f);
            final float ks = dt * stiffness, kd = dt * damping;
            s.offsetVelocity[0] += ks * (tx - s.offset[0]) - kd * s.offsetVelocity[0];
            s.offsetVelocity[1] += ks * (ty - s.offset[1]) - kd * s.offsetVelocity[1];
            s.offsetVelocity[2] += ks * (tz - s.offset[2]) - kd * s.offsetVelocity[2];
            s.offset[0] += dt * s.offsetVelocity[0];
            s.offset[1] += dt * s.offsetVelocity[1];
            s.offset[2] += dt * s.offsetVelocity[2];
            s.px = ring[0] + s.offset[0];
            s.py = ring[1] + s.offset[1];
            s.pz = ring[2] + s.offset[2];
            final float offLen = length(s.offset), velLen = length(s.offsetVelocity);
            if (s.launched && offLen < 3f && velLen < 30f) s.launched = false;
            if (s.landing && Math.abs(s.grow) < 0.025f && Math.abs(s.growVelocity) < 0.3f && offLen < 3f && velLen < 30f) s.landing = false;
            final float depth = (1f - g) * (ring[2] / s.ringRadius) * 0.32f + 1f;
            s.bodyRadius = Math.max(0f, s.presence) * (g + g + 1f) * s.size * crowd * depth;
            s.depth = ring[2] / s.ringRadius;
        }
        for (int k = satellites.size() - 1; k >= 0; k--) {
            final Satellite s = satellites.get(k);
            if (s.leaving && s.presence < 0.02f) {
                satellites.remove(k);
                if (heldSatellite == s) {
                    heldSatellite = null;
                    touch = TOUCH_NONE;
                }
            }
        }
        collide(dt);
        final float velocityBlend = 1f - (float) Math.exp(-dt / 0.05f);
        final float pullDamping = reduceMotion ? 28.684491f : 9f;
        for (Satellite s : satellites) {
            if (!Float.isNaN(s.lastX)) {
                s.smoothVelocityX += ((s.px - s.lastX) / dt - s.smoothVelocityX) * velocityBlend;
                s.smoothVelocityY += ((s.py - s.lastY) / dt - s.smoothVelocityY) * velocityBlend;
            }
            s.lastX = s.px;
            s.lastY = s.py;
            float targetX = s.smoothVelocityX * -0.03f, targetY = s.smoothVelocityY * -0.03f;
            if (s.held) {
                final float len = (float) Math.hypot(s.offset[0], s.offset[1]);
                if (len > 1f) {
                    final float k = Math.min(1f, len / 220f) * s.bodyRadius * 0.4f;
                    targetX -= s.offset[0] / len * k;
                    targetY -= s.offset[1] / len * k;
                }
            }
            s.pullVelocityX += ((targetX - s.pullX) * 170f - s.pullVelocityX * pullDamping) * dt;
            s.pullVelocityY += ((targetY - s.pullY) * 170f - s.pullVelocityY * pullDamping) * dt;
            s.pullX += s.pullVelocityX * dt;
            s.pullY += s.pullVelocityY * dt;
            float jelly = 0f;
            if (s.pop >= 0f) {
                final float t = clock - s.pop;
                jelly = (float) (Math.exp(t * -6.0) * Math.sin(t * 16.0));
                if (t > 1.5f) s.pop = -1f;
            }
            s.x = s.px;
            s.y = s.py;
            s.z = s.pz + (s.held || s.landing ? 500f : 0f);
            s.radius = (jelly * 0.1f + 1f) * s.bodyRadius;
            s.growth = s.grow;
        }
    }

    private static float length(float[] v) {
        return (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
    }

    private void collide(float dt) {
        final int n = satellites.size();
        final float[] sx = new float[n], sy = new float[n];
        for (int i = 0; i < n; i++) {
            final Satellite a = satellites.get(i);
            if (!a.launched || a.held) continue;
            for (int j = 0; j < n; j++) {
                final Satellite b = satellites.get(j);
                if (a == b || b.held) continue;
                float overlap = a.bodyRadius + b.bodyRadius + 4f;
                final float near = 1f - Math.abs(a.pz - b.pz) / (overlap * 1.5f);
                if (near <= 0f) continue;
                float dx = b.px - a.px, dy = b.py - a.py;
                float dist = (float) Math.hypot(dx, dy);
                if (dist < 0.01f) {
                    overlap -= 0.01f;
                    dx = 1f;
                    dy = 0f;
                    dist = 1f;
                } else {
                    overlap -= dist;
                }
                if (overlap <= 0f) continue;
                dx /= dist;
                dy /= dist;
                final float closing = Math.min(0f, dx * (b.offsetVelocity[0] - a.offsetVelocity[0]) + dy * (b.offsetVelocity[1] - a.offsetVelocity[1]));
                final float force = near * (overlap * 260f + closing * -40f);
                push(a, -force * dx * 0.5f, -force * dy * 0.5f, dt);
                push(b, force * dx * 0.5f, force * dy * 0.5f, dt);
                final float smaller = Math.min(a.bodyRadius, b.bodyRadius);
                final float squash = Math.min(0.3f, smaller <= 1f ? overlap : overlap / smaller);
                sx[i] += dx * squash;
                sy[i] += dy * squash;
                sx[j] -= dx * squash;
                sy[j] -= dy * squash;
            }
            if (Math.abs(a.pz) < AVATAR_RADIUS) {
                final float dist = Math.max(0.01f, (float) Math.hypot(a.px, a.py));
                final float overlap = AVATAR_RADIUS + a.bodyRadius * 0.7f - dist;
                if (overlap > 0f) {
                    final float dx = a.px / dist, dy = a.py / dist;
                    final float closing = Math.min(0f, dx * a.offsetVelocity[0] + dy * a.offsetVelocity[1]);
                    final float force = overlap * 260f + closing * -40f;
                    push(a, dx * force, dy * force, dt);
                }
            }
        }
        final float blend = 1f - (float) Math.exp(-dt / 0.08f);
        for (int i = 0; i < n; i++) {
            final Satellite s = satellites.get(i);
            s.squashX += (sx[i] - s.squashX) * blend;
            s.squashY += (sy[i] - s.squashY) * blend;
        }
    }

    private void push(Satellite s, float fx, float fy, float dt) {
        ringPosition(s.angle + 0.001f, s.ringRadius, s.tilt, s.roll, ringA);
        ringPosition(s.angle - 0.001f, s.ringRadius, s.tilt, s.roll, ringB);
        float tx = (ringA[0] - ringB[0]) / 0.002f, ty = (ringA[1] - ringB[1]) / 0.002f;
        final float len = Math.max(1f, (float) Math.hypot(tx, ty));
        tx /= len;
        ty /= len;
        final float along = fx * tx + fy * ty;
        s.speed += dt * (along / len) * 0.5f;
        s.offsetVelocity[0] += dt * (fx - tx * along * 0.5f);
        s.offsetVelocity[1] += dt * (fy - ty * along * 0.5f);
    }

    public Satellite hitTest(float x, float y) {
        final boolean overAvatar = Math.hypot(x, y) < AVATAR_RADIUS;
        Satellite best = null;
        for (Satellite s : satellites) {
            if (s.leaving) continue;
            if (overAvatar && s.pz < 0f) continue;
            if (Math.hypot(x - s.px, y - s.py) >= s.bodyRadius * 1.1f) continue;
            if (best == null || best.pz < s.pz) best = s;
        }
        return best;
    }

    public boolean touchBegan(float x, float y, long timeMs, boolean allowSpin) {
        final Satellite hit = hitTest(x, y);
        startX = x;
        startY = y;
        translationX = translationY = lastTranslationX = 0f;
        touchStart = timeMs / 1000f;
        if (hit != null) {
            touch = TOUCH_HELD;
            heldSatellite = hit;
            hit.speed = 0f;
            hit.landing = false;
            hit.launched = false;
            return true;
        }
        if (!allowSpin) return false;
        touch = TOUCH_SPIN;
        heldSatellite = null;
        for (Satellite s : satellites) {
            s.speed = 0f;
            s.landing = false;
        }
        return true;
    }

    public boolean isHolding() {
        return touch == TOUCH_HELD;
    }

    public boolean isSpinning() {
        return touch == TOUCH_SPIN;
    }

    public void touchMoved(float x, float y) {
        translationX = x - startX;
        translationY = y - startY;
        if (touch == TOUCH_SPIN) {
            final float delta = (translationX - lastTranslationX) / REFERENCE;
            for (Satellite s : satellites) s.angle -= delta;
        }
        lastTranslationX = translationX;
    }

    public Satellite touchEnded(float x, float y, float vx, float vy, long timeMs, boolean cancelled) {
        Satellite tapped = null;
        if (touch == TOUCH_SPIN) {
            final float speed = clamp(vx / -REFERENCE, -MAX_SPEED, MAX_SPEED);
            for (Satellite s : satellites) s.speed = speed;
            if (Math.abs(speed) > 0.25f) direction = speed <= 0f ? -1f : 1f;
        } else if (touch == TOUCH_HELD && heldSatellite != null) {
            final Satellite s = heldSatellite;
            final float angle = nearestFrontAngle(s, s.px, s.py);
            s.angle = angle;
            ringPosition(angle, s.ringRadius, s.tilt, s.roll, ring);
            s.offset[0] = s.px - ring[0];
            s.offset[1] = s.py - ring[1];
            ringPosition(angle + 0.001f, s.ringRadius, s.tilt, s.roll, ringA);
            ringPosition(angle - 0.001f, s.ringRadius, s.tilt, s.roll, ringB);
            final float tx = (ringA[0] - ringB[0]) / 0.002f, ty = (ringA[1] - ringB[1]) / 0.002f;
            final float along = (vx * tx + vy * ty) / Math.max(1f, tx * tx + ty * ty);
            s.speed = clamp(along, -MAX_SPEED, MAX_SPEED);
            float rx = vx - tx * along, ry = vy - ty * along;
            final float len = (float) Math.hypot(rx, ry);
            if (len > 1500f) {
                rx *= 1500f / len;
                ry *= 1500f / len;
            }
            s.offsetVelocity[0] = rx;
            s.offsetVelocity[1] = ry;
            s.offsetVelocity[2] = 0f;
            s.launched = true;
            if (timeMs / 1000f - touchStart < 0.5f && Math.hypot(x - startX, y - startY) < 8.0) {
                if (!reduceMotion) s.pop = clock;
                if (!cancelled) tapped = s;
            }
        }
        touch = TOUCH_NONE;
        heldSatellite = null;
        return tapped;
    }

    private float nearestFrontAngle(Satellite s, float x, float y) {
        float best = (float) (Math.PI / 2), bestDist = Float.MAX_VALUE;
        for (int i = 0; i <= 72; i++) {
            final float angle = (float) ((i * 0.84 / 72.0 + 0.08) * Math.PI);
            ringPosition(angle, s.ringRadius, s.tilt, s.roll, ringA);
            final float d = (float) Math.hypot(ringA[0] - x, ringA[1] - y);
            if (d < bestDist) {
                bestDist = d;
                best = angle;
            }
        }
        return best;
    }

    public static float[] suction(float x, float y, float cx, float cy, float sx, float sy, float suck, float unitsPerDp) {
        if (suck <= 0.001f) return new float[]{x, y, 0f};
        final float dx = x - cx, dy = y - cy;
        final float t = Math.min(1f, (float) Math.hypot(dx, dy) / unitsPerDp / 250f);
        final float s = clamp((suck - t * 0.3f) / (1f - t * 0.3f), 0f, 1f);
        final float s2 = s * s;
        final float swirl = dx >= 0f ? s2 * 1.3f : -s2 * 1.3f;
        final float c = (float) Math.cos(swirl), sn = (float) Math.sin(swirl);
        final float k = 1f - s2;
        final float bx = cx + (sx - cx) * s, by = cy + (sy - cy) * s;
        return new float[]{bx + k * (dx * c - dy * sn), by + k * (dx * sn + dy * c), s};
    }

    public static float[] scaledPull(float px, float py, float radius, float surface) {
        final float len = (float) Math.hypot(px, py);
        if (len <= 0.01f || radius <= 0f) return new float[]{0f, 0f};
        final float limit = radius * 0.55f;
        final float k = limit * (float) Math.tanh(len / limit) / len * (surface / radius);
        return new float[]{px * k, py * k};
    }

    public static float smoothstep(float v) {
        final float t = clamp(v, 0f, 1f);
        return t * t * (3f - t - t);
    }
}
