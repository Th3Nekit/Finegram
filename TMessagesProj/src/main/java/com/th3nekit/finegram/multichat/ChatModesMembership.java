/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.multichat;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public final class ChatModesMembership {
    private final Map<Long, Set<Integer>> normal = new HashMap<>();
    private final Map<Long, Set<Integer>> scheduled = new HashMap<>();

    public synchronized int set(long dialogId, boolean isScheduled, boolean present, int guid) {
        Map<Long, Set<Integer>> map = isScheduled ? scheduled : normal;
        Set<Integer> owners = map.get(dialogId);
        if (present) {
            if (owners == null) {
                owners = new HashSet<>();
                map.put(dialogId, owners);
            }
            if (!owners.add(guid)) return 0;
            return owners.size() == 1 ? 1 : 0;
        }
        if (owners == null || !owners.remove(guid)) return 0;
        if (!owners.isEmpty()) return 0;
        map.remove(dialogId);
        return -1;
    }

    public synchronized boolean contains(long dialogId, boolean isScheduled) {
        return (isScheduled ? scheduled : normal).containsKey(dialogId);
    }

    public synchronized void clear() { normal.clear(); scheduled.clear(); }
}
