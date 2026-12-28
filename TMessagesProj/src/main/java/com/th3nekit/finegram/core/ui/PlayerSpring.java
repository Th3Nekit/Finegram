/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui;

public final class PlayerSpring {

    private final float stiffness;
    private final float damping;
    private float velocity;
    public float value;

    public PlayerSpring(float stiffness, float ratio) {
        this.stiffness = stiffness;
        damping = 2f * ratio * (float) Math.sqrt(stiffness);
    }

    public void snap(float target) {
        value = target;
        velocity = 0f;
    }

    public boolean step(float target, float seconds, float precision) {
        if (value == target && velocity == 0f) return false;
        int steps = Math.max(1, (int) Math.ceil(seconds / .004f));
        float dt = seconds / steps;
        for (int i = 0; i < steps; i++) {
            velocity += ((target - value) * stiffness - velocity * damping) * dt;
            value += velocity * dt;
        }
        if (Math.abs(target - value) < precision && Math.abs(velocity) < precision * 20f) {
            snap(target);
            return false;
        }
        return true;
    }
}
