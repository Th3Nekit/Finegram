/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.multichat;

public final class ChatModesEntry {
    private final long deadline, owner, dialog, topic;
    private final int account;
    private boolean finished;

    public ChatModesEntry(long now, int account, long owner, long dialog, long topic) {
        deadline = now + 350;
        this.account = account; this.owner = owner; this.dialog = dialog; this.topic = topic;
    }

    public int attempt(long now, int account, long owner, long dialog, long topic, boolean resumed, boolean focused) {
        if (finished) return -1;
        if (now >= deadline || !resumed || this.account != account || this.owner != owner || this.dialog != dialog || this.topic != topic) {
            finished = true;
            return -1;
        }
        if (!focused) return 0;
        finished = true;
        return 1;
    }
}
