/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.multichat;

public final class FloatingChatGeometry {
    public int x, y, width, height;
    public int left, top, right, bottom;
    private final float density;
    private boolean compact;

    public FloatingChatGeometry(float density) {
        this.density = Math.max(0.1f, density);
    }

    public void setBounds(int left, int top, int right, int bottom) {
        this.left = left;
        this.top = top;
        this.right = Math.max(left + 1, right);
        this.bottom = Math.max(top + 1, bottom);
        if (compact) {
            compact(width, height);
        } else {
            place(x, y, width, height);
        }
    }

    public void place(int x, int y, int width, int height) {
        compact = false;
        this.width = Math.min(right - left, Math.max(Math.round(220 * density), width));
        this.height = Math.min(bottom - top, Math.max(Math.round(180 * density), height));
        this.x = clamp(x, left, right - this.width);
        this.y = clamp(y, top, bottom - this.height);
    }

    public void compact(int width, int height) {
        compact = true;
        this.width = Math.min(right - left, Math.max(1, width));
        this.height = Math.min(bottom - top, Math.max(1, height));
        x = clamp(x, left, right - this.width);
        y = clamp(y, top, bottom - this.height);
    }

    public void move(int dx, int dy) {
        x = clamp(x + dx, left, right - width);
        y = clamp(y + dy, top, bottom - height);
    }

    public int edgeX() {
        return x + width / 2 < left + (right - left) / 2 ? left : right - width;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
