/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.multichat;

public final class SplitChatInputState {
    private boolean active = true;
    private boolean restore;
    private long generation;

    public boolean setActive(boolean value) {
        if (active == value) return false;
        active = value;
        generation++;
        if (!active) restore = false;
        return true;
    }

    public boolean isActive() { return active; }
    public long generation() { return generation; }
    public boolean allows(long value) { return active && generation == value; }
    public void rememberKeyboard(boolean visible) { restore = active && visible; }
    public boolean takeRestore() {
        boolean value = active && restore;
        restore = false;
        return value;
    }
}
