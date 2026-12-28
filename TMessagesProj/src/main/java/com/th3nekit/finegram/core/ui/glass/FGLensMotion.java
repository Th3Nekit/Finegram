/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui.glass;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.Components.CubicBezierInterpolator;

public final class FGLensMotion {
    private static final float MOVE_DURATION = 0.4f;
    private static final float MIN_LIFT_TIME = 0.22f;
    private static final float MAX_VELOCITY_DP = 3000f;
    private static final float VELOCITY_WINDOW = 0.1f;
    private static final float VELOCITY_MIN_INTERVAL = 0.03f;
    private static final float SPRING_STEP = 1f / 480f;
    private static final CubicBezierInterpolator MOVE_CURVE = new CubicBezierInterpolator(0.38f, 0.7f, 0.125f, 1f);

    private final Track center = new Track();
    private final Track width = new Track();
    private final Spring lift = new Spring();
    private final Spring zoom = new Spring();
    private final Spring scaleX = new Spring(1f);
    private final Spring scaleY = new Spring(1f);
    private final Spring drift = new Spring();

    private boolean placed;
    private boolean lifted;
    private float liftedTime = MIN_LIFT_TIME;
    private long lastFrame;

    private float filteredCenter;
    private float filteredVelocity;
    private float filteredAcceleration;

    private final float[] sampleTimes = new float[24];
    private final float[] sampleValues = new float[24];
    private int sampleCount;
    private float clock;

    public boolean isPlaced() {
        return placed;
    }

    public void reset() {
        placed = false;
        lifted = false;
        liftedTime = MIN_LIFT_TIME;
        lastFrame = 0;
        lift.set(0);
        zoom.set(0);
        settleShape();
    }

    public void place(float centerX, float itemWidth) {
        center.place(centerX);
        width.place(itemWidth);
        placed = true;
        sampleCount = 0;
        filteredCenter = centerX;
        filteredVelocity = 0;
        filteredAcceleration = 0;
    }

    public void animateTo(float centerX, float itemWidth) {
        if (!placed) {
            place(centerX, itemWidth);
            return;
        }
        center.animate(centerX, velocity());
        width.animate(itemWidth, 0);
    }

    public void follow(float centerX, float itemWidth) {
        if (!placed) {
            place(centerX, itemWidth);
            return;
        }
        center.follow(centerX);
        width.follow(itemWidth);
    }

    public void setLifted(boolean value) {
        if (lifted != value) {
            lifted = value;
            if (value) liftedTime = 0;
        }
    }

    public float getCenter() {
        return center.value();
    }

    public float getWidth() {
        return Math.max(1f, width.value());
    }

    public float getLift() {
        return Math.max(0f, Math.min(1f, lift.value));
    }

    public float getZoom() {
        return Math.max(0f, Math.min(1f, zoom.value));
    }

    public float getScaleX() {
        return scaleX.value;
    }

    public float getScaleY() {
        return scaleY.value;
    }

    public float getDrift() {
        return drift.value;
    }

    public boolean advance(long now, float itemHeight) {
        if (!placed) return false;
        float dt = lastFrame == 0 ? 0.008f : (now - lastFrame) / 1000f;
        lastFrame = now;
        dt = Math.max(0f, Math.min(0.064f, dt));

        clock += dt;
        center.advance(dt);
        width.advance(dt);
        if (dt > 0 || sampleCount == 0) addSample();

        liftedTime += dt;
        final boolean raised = lifted || liftedTime < MIN_LIFT_TIME;
        lift.advance(raised ? 1f : 0f, 0.25f, 1f, dt);
        final boolean liftBusy = lift.settle(raised ? 1f : 0f, 0.002f);

        zoom.advance(lifted ? 1f : 0f, 0.32f, 1f, dt);
        final boolean zoomBusy = zoom.settle(lifted ? 1f : 0f, 0.002f);

        final boolean flexBusy;
        if (raised || lift.value > 0f) {
            advanceShape(dt, itemHeight, raised);
            flexBusy = true;
        } else {
            flexBusy = relaxShape(dt);
        }

        final boolean busy = center.isRunning() || width.isRunning() || liftBusy || zoomBusy || flexBusy;
        if (!busy) {
            lastFrame = 0;
            sampleCount = 0;
        }
        return busy;
    }

    private void addSample() {
        if (sampleCount == sampleTimes.length) {
            System.arraycopy(sampleTimes, 1, sampleTimes, 0, sampleCount - 1);
            System.arraycopy(sampleValues, 1, sampleValues, 0, sampleCount - 1);
            sampleCount--;
        }
        sampleTimes[sampleCount] = clock;
        sampleValues[sampleCount] = center.value();
        sampleCount++;
    }

    private float velocity() {
        if (sampleCount < 2) return 0;
        final int last = sampleCount - 1;
        int first = last;
        while (first > 0 && sampleTimes[last] - sampleTimes[first - 1] <= VELOCITY_WINDOW) first--;
        final float interval = sampleTimes[last] - sampleTimes[first];
        if (interval <= 0) return 0;
        final float limit = MAX_VELOCITY_DP * AndroidUtilities.density;
        final float value = (sampleValues[last] - sampleValues[first]) / Math.max(interval, VELOCITY_MIN_INTERVAL);
        return Math.max(-limit, Math.min(limit, value));
    }

    private void advanceShape(float dt, float itemHeight, boolean tracking) {
        if (dt <= 0) return;
        final float density = AndroidUtilities.density;
        final float keep = (float) Math.pow(0.7f, dt * 120f);
        final float previousCenter = filteredCenter;
        final float previousSpeed = Math.abs(filteredVelocity);
        filteredCenter = mix(center.value(), filteredCenter, keep);
        filteredVelocity = mix((filteredCenter - previousCenter) / density / dt, filteredVelocity, keep);
        filteredAcceleration = mix((Math.abs(filteredVelocity) - previousSpeed) / dt, filteredAcceleration, keep);

        final float w = Math.max(1f, getWidth() / density);
        final float h = Math.max(1f, itemHeight / density);
        final float size = Math.max(0f, Math.min(1f, (Math.min(w, h) - 37f) / 33f));
        final float points = mix(10f, 100f, size);
        final float min = mix(0.9f, 0.75f, size);
        final float max = mix(1.1f, 1.15f, size);
        final float force = filteredAcceleration / mix(2000f, 2500f, size);
        final float response = mix(0.444f, 0.5f, size);
        final float damping = tracking ? mix(0.56f, 0.9f, size) : mix(0.56f, 1f, size);

        final float along = softClamp(mix(1f, max, force), Math.max(min, (w - points) / w), Math.min((w + points) / w, max));
        final float across = softClamp(mix(1f, min, force), Math.max(min, (h - points) / h), Math.min((h + points) / h, max));
        scaleX.advance(along, response, damping, dt);
        scaleY.advance(across, response, damping, dt);
        drift.advance((1f - along) * 0.5f * getWidth() * Math.signum(filteredVelocity), response, damping, dt);
    }

    private boolean relaxShape(float dt) {
        filteredCenter = center.value();
        filteredVelocity = 0;
        filteredAcceleration = 0;
        scaleX.advance(1f, 0.444f, 0.56f, dt);
        scaleY.advance(1f, 0.444f, 0.56f, dt);
        drift.advance(0f, 0.444f, 0.56f, dt);
        final boolean x = scaleX.settle(1f, 0.0008f);
        final boolean y = scaleY.settle(1f, 0.0008f);
        final boolean d = drift.settle(0f, 0.25f);
        return x || y || d;
    }

    private void settleShape() {
        scaleX.set(1f);
        scaleY.set(1f);
        drift.set(0f);
        filteredVelocity = 0;
        filteredAcceleration = 0;
    }

    private static float mix(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float softClamp(float value, float min, float max) {
        final float reach = Math.max(0.0001f, (max - min) / 3f);
        if (value > max) return max + reach * (float) Math.tanh(0.55f * (value - max) / reach);
        if (value < min) return min - reach * (float) Math.tanh(0.55f * (min - value) / reach);
        return value;
    }

    private static final class Spring {
        private float value;
        private float velocity;

        Spring() {
            this(0f);
        }

        Spring(float value) {
            this.value = value;
        }

        void set(float target) {
            value = target;
            velocity = 0;
        }

        void advance(float target, float response, float ratio, float dt) {
            final double omega = 2 * Math.PI / response;
            final float stiffness = (float) (omega * omega);
            final float damping = (float) (2 * omega * ratio);
            float left = dt;
            while (left > 0) {
                final float step = Math.min(SPRING_STEP, left);
                velocity += (stiffness * (target - value) - damping * velocity) * step;
                value += velocity * step;
                left -= step;
            }
        }

        boolean settle(float target, float precision) {
            if (Math.abs(value - target) < precision && Math.abs(velocity) < precision * 20f) {
                set(target);
                return false;
            }
            return true;
        }
    }

    private static final class Track {
        private static final float DECAY = 7f / MOVE_DURATION;
        private static final float END_VALUE = (float) (MOVE_DURATION * Math.exp(-DECAY * MOVE_DURATION));
        private static final float END_SLOPE = (float) ((1f - DECAY * MOVE_DURATION) * Math.exp(-DECAY * MOVE_DURATION));
        private static final float CARRY_A = (3f * END_VALUE - END_SLOPE * MOVE_DURATION) / (MOVE_DURATION * MOVE_DURATION);
        private static final float CARRY_B = (END_SLOPE - 2f * END_VALUE / MOVE_DURATION) / (MOVE_DURATION * MOVE_DURATION);

        private float target;
        private float distance;
        private float carried;
        private float time = MOVE_DURATION;

        void place(float value) {
            target = value;
            distance = 0;
            carried = 0;
            time = MOVE_DURATION;
        }

        void animate(float value, float velocity) {
            distance = value() - value;
            target = value;
            carried = velocity;
            time = 0;
        }

        void follow(float value) {
            target = value;
        }

        void advance(float dt) {
            if (time < MOVE_DURATION) {
                time = Math.min(MOVE_DURATION, time + dt);
            }
        }

        boolean isRunning() {
            return time < MOVE_DURATION;
        }

        float value() {
            if (time >= MOVE_DURATION) return target;
            final float left = 1f - MOVE_CURVE.getInterpolation(time / MOVE_DURATION);
            final float carry = (float) (time * Math.exp(-DECAY * time)) - (CARRY_A * time * time + CARRY_B * time * time * time);
            return target + distance * left + carried * carry;
        }
    }
}
