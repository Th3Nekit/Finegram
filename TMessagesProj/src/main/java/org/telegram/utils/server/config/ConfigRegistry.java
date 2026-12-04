package org.telegram.utils.server.config;

import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import org.telegram.messenger.FileLog;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;


public final class ConfigRegistry {
    private final HashMap<String, ConfigEntry> entries = new HashMap<>();
    private final HashSet<String> storageKeys = new HashSet<>();
    private final ArrayList<ConfigEntry> pendingChanges = new ArrayList<>();

    void register(@NonNull ConfigEntry entry) {
        if (entries.containsKey(entry.key())) {
            throw new IllegalStateException("Config key registered twice: " + entry.key());
        }
        if (!storageKeys.add(entry.storageKey())) {
            throw new IllegalStateException("Config storage key used twice: " + entry.storageKey());
        }
        entries.put(entry.key(), entry);
    }


    public boolean apply(@NonNull SharedPreferences.Editor editor, @NonNull TLRPC.TL_jsonObject object) {
        final ArrayList<ConfigEntry> changed = new ArrayList<>();
        final HashSet<ConfigEntry> present = new HashSet<>();

        for (int a = 0, N = object.value.size(); a < N; a++) {
            final TLRPC.TL_jsonObjectValue value = object.value.get(a);
            final ConfigEntry entry = entries.get(value.key);
            if (entry == null || value.value == null) {
                continue;
            }
            present.add(entry);
            if (entry.apply(editor, value.value) && !changed.contains(entry)) {
                changed.add(entry);
            }
        }

        for (ConfigEntry entry : entries.values()) {
            if (!present.contains(entry) && entry.applyAbsent(editor)) {
                changed.add(entry);
            }
        }

        pendingChanges.addAll(changed);
        return !changed.isEmpty();
    }


    public void dispatchChanges() {
        final LinkedHashSet<Runnable> listeners = new LinkedHashSet<>();
        for (int a = 0, N = pendingChanges.size(); a < N; a++) {
            pendingChanges.get(a).collectListeners(listeners);
        }
        pendingChanges.clear();
        for (Runnable listener : listeners) {
            try {
                listener.run();
            } catch (Exception e) {
                FileLog.e(e);
            }
        }
    }


    public void load(@NonNull SharedPreferences preferences) {
        for (ConfigEntry entry : entries.values()) {
            entry.load(preferences);
        }
    }
}
