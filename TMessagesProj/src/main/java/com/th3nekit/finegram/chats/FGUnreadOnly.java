/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.chats;

import android.app.Activity;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.tlgen.*;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

public final class FGUnreadOnly {

    private static final String KEY = "FG_UnreadOnlyTabs";
    private static HashSet<Integer> tabs;

    private FGUnreadOnly() {
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("mainconfig", Activity.MODE_PRIVATE);
    }

    private static HashSet<Integer> tabs() {
        if (tabs == null) {
            tabs = new HashSet<>();
            Set<String> stored = prefs().getStringSet(KEY, null);
            if (stored != null) {
                for (String value : stored) {
                    try {
                        tabs.add(Integer.parseInt(value));
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }
        return tabs;
    }

    public static boolean enabled(int key) {
        return tabs().contains(key);
    }

    public static boolean toggle(int key) {
        HashSet<Integer> set = tabs();
        boolean enabled = !set.remove(key);
        if (enabled) set.add(key);
        HashSet<String> stored = new HashSet<>();
        for (Integer value : set) stored.add(String.valueOf(value));
        prefs().edit().putStringSet(KEY, stored).apply();
        return enabled;
    }

    public static boolean unread(TLGen_Dialog dialog) {
        return dialog.unread_count > 0 || dialog.unread_mark || dialog.unread_mentions_count > 0 || dialog.unread_reactions_count > 0;
    }

    public static ArrayList<TLGen_Dialog> filter(int key, ArrayList<TLGen_Dialog> dialogs) {
        if (dialogs == null || !enabled(key)) return dialogs;
        ArrayList<TLGen_Dialog> result = new ArrayList<>(dialogs.size());
        for (int i = 0; i < dialogs.size(); i++) {
            TLGen_Dialog dialog = dialogs.get(i);
            if (dialog == null) continue;
            if (dialog.getClass() != TLGen_Dialog_dialog.class && !(dialog instanceof TLGen_Dialog_dialogFolder) || unread(dialog)) {
                result.add(dialog);
            }
        }
        return result;
    }
}
