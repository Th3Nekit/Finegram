/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.multichat;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public final class ChatModesState {
    private final Map<Integer, Entry> entries = new HashMap<>();
    private volatile Set<Peer> visible = Collections.emptySet();

    public synchronized void update(int guid, int account, long owner, long dialog, long topic, boolean resumed, boolean content, boolean input) {
        Entry next = new Entry(new Peer(account, owner, dialog, topic), resumed && content, resumed && input);
        Entry old = entries.get(guid);
        if (old != null && old.peer.equals(next.peer) && old.content == next.content && old.input == next.input) return;
        entries.put(guid, next);
        publish();
    }

    public synchronized void remove(int guid) {
        entries.remove(guid);
        publish();
    }

    public synchronized boolean ownsInput(int guid) {
        Entry entry = entries.get(guid);
        return entry != null && entry.input;
    }

    public synchronized boolean canRead(int guid) {
        Entry entry = entries.get(guid);
        return entry != null && entry.content;
    }

    public boolean isVisible(int account, long owner, long dialog, long topic) {
        return visible.contains(new Peer(account, owner, dialog, topic));
    }

    private void publish() {
        Set<Peer> next = new HashSet<>();
        for (Entry entry : entries.values()) if (entry.content) next.add(entry.peer);
        visible = Collections.unmodifiableSet(next);
    }

    private static final class Entry {
        final Peer peer;
        final boolean content, input;
        Entry(Peer peer, boolean content, boolean input) {
            this.peer = peer; this.content = content; this.input = input;
        }
    }

    private static final class Peer {
        final int account;
        final long owner, dialog, topic;
        Peer(int account, long owner, long dialog, long topic) {
            this.account = account; this.owner = owner; this.dialog = dialog; this.topic = topic;
        }
        @Override public boolean equals(Object other) {
            if (!(other instanceof Peer)) return false;
            Peer peer = (Peer) other;
            return account == peer.account && owner == peer.owner && dialog == peer.dialog && topic == peer.topic;
        }
        @Override public int hashCode() { return Objects.hash(account, owner, dialog, topic); }
    }
}
