/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.newyear;

final class FGSignSpot {

    static final int NONE = 0;
    static final int LEFT = 1;
    static final int RIGHT = 2;

    int side = NONE;
    boolean wide;

    void choose(float start, float end, float titleLeft, float titleRight, float compact, float full, float slack, boolean moving) {
        final boolean hasTitle = titleRight > titleLeft;
        final float left = hasTitle ? titleLeft - start : 0f;
        final float right = hasTitle ? end - titleRight : end - start;
        if (left >= (side == LEFT ? compact : compact + slack)) {
            side = LEFT;
        } else if (right >= (side == RIGHT ? compact : compact + slack)) {
            side = RIGHT;
        } else {
            side = NONE;
        }
        wide = side == RIGHT && (wide ? right >= full : !moving && right >= full + slack);
    }

    static float clearance(float signLeft, float signRight, float left, float right, float alpha, float soft) {
        final float distance = Math.max(left - signRight, signLeft - right);
        final float free = Math.max(0f, Math.min(1f, (distance + soft) / soft));
        return 1f - alpha * (1f - free);
    }
}
