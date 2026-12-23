/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.plugins;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

public final class FGPluginPins {

    private static final String PINNED_KEYS = "pinned_keys";

    private FGPluginPins() {
    }

    public static String key(String pluginId, boolean dex) {
        return (dex ? "dex:" : "python:") + pluginId;
    }

    public static boolean isPinned(String key) {
        return pinnedKeys().contains(key);
    }

    public static synchronized void setPinned(String key, boolean pinned) {
        final Set<String> keys = new HashSet<>(pinnedKeys());
        if (pinned ? keys.add(key) : keys.remove(key)) {
            preferences().edit().putStringSet(PINNED_KEYS, keys).apply();
        }
    }

    public static List<String> pinnedFirst(List<String> order) {
        final Set<String> pinned = pinnedKeys();
        final List<String> sorted = new ArrayList<>(order);
        sorted.sort(Comparator.comparing(key -> !pinned.contains(key)));
        return sorted;
    }

    public static void clearAfterUninstall(String key, File file, Runnable uninstall, BooleanSupplier stillInstalled) {
        final boolean existed = file.exists();
        uninstall.run();
        if (existed && !file.exists() && isPinned(key) && !stillInstalled.getAsBoolean()) {
            setPinned(key, false);
        }
    }

    private static Set<String> pinnedKeys() {
        return preferences().getStringSet(PINNED_KEYS, Collections.emptySet());
    }

    private static SharedPreferences preferences() {
        return ApplicationLoader.applicationContext.getSharedPreferences("finegram_plugin_pins", Context.MODE_PRIVATE);
    }
}
