/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.drawer;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.R;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

public final class FGDrawerItems {

    private FGDrawerItems() {
    }

    public static final int ITEM_ARCHIVE = 1;
    public static final int ITEM_CONTACTS = 2;
    public static final int ITEM_CALLS = 3;
    public static final int ITEM_SAVED = 4;
    public static final int ITEM_NEW_GROUP = 5;
    public static final int ITEM_NEW_CHANNEL = 6;
    public static final int ITEM_SETTINGS = 7;
    public static final int ITEM_PLUGINS = 8;
    public static final int ITEM_QR = 9;
    public static final int ITEM_PROFILE = 10;
    public static final int ITEM_FINEGRAM = 11;
    public static final int ITEM_WRAPPED = 12;
    public static final int ITEM_NEWS = 13;
    public static final int ITEM_GHOST = 14;

    private static final int[] DEFAULT_ORDER = {
            ITEM_PROFILE, ITEM_NEWS, ITEM_CONTACTS, ITEM_CALLS, ITEM_SAVED, ITEM_WRAPPED, ITEM_ARCHIVE,
            ITEM_NEW_GROUP, ITEM_NEW_CHANNEL,
            ITEM_SETTINGS, ITEM_FINEGRAM, ITEM_PLUGINS, ITEM_GHOST, ITEM_QR
    };

    public static boolean startsGroup(int item) {
        return item == ITEM_NEW_GROUP || item == ITEM_SETTINGS;
    }

    private static final String PREFS_NAME = "finegram_drawer";
    private static final String KEY_ORDER = "order";
    private static final String KEY_HIDDEN = "hidden";

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static int titleOf(int item) {
        switch (item) {
            case ITEM_ARCHIVE: return R.string.ArchivedChats;
            case ITEM_CONTACTS: return R.string.Contacts;
            case ITEM_CALLS: return R.string.Calls;
            case ITEM_SAVED: return R.string.SavedMessages;
            case ITEM_NEW_GROUP: return R.string.NewGroup;
            case ITEM_NEW_CHANNEL: return R.string.NewChannel;
            case ITEM_SETTINGS: return R.string.Settings;
            case ITEM_PLUGINS: return R.string.FG_Plugins;
            case ITEM_QR: return R.string.AuthAnotherClient;
            case ITEM_PROFILE: return R.string.MyProfile;
            case ITEM_FINEGRAM: return R.string.FGP_AdvancedSettings;
            case ITEM_WRAPPED: return R.string.FG_Wrapped;
            case ITEM_NEWS: return R.string.NewsTitle;
            case ITEM_GHOST: return R.string.FG_Ghost;
            default: return 0;
        }
    }

    public static int iconOf(int item) {
        int event = com.th3nekit.finegram.newyear.NewYear.resolvedEventType();
        if (event == com.th3nekit.finegram.core.configs.FinegramNewYearConfig.EVENT_NEW_YEAR) {
            switch (item) {
                case ITEM_SAVED: return R.drawable.msg_gift_premium;
                case ITEM_PLUGINS: return R.drawable.filled_gift_simple;
            }
        } else if (event == com.th3nekit.finegram.core.configs.FinegramNewYearConfig.EVENT_VALENTINE) {
            switch (item) {
                case ITEM_SAVED: return R.drawable.msg_reactions_filled;
                case ITEM_PLUGINS: return R.drawable.msg_gift_premium;
            }
        } else if (event == com.th3nekit.finegram.core.configs.FinegramNewYearConfig.EVENT_HALLOWEEN) {
            switch (item) {
                case ITEM_SAVED: return R.drawable.filled_fire;
                case ITEM_PLUGINS: return R.drawable.msg_mask;
            }
        }
        switch (item) {
            case ITEM_ARCHIVE: return R.drawable.msg_archive;
            case ITEM_CONTACTS: return R.drawable.msg_contacts;
            case ITEM_CALLS: return R.drawable.msg_calls;
            case ITEM_SAVED: return R.drawable.msg_saved;
            case ITEM_NEW_GROUP: return R.drawable.msg_groups;
            case ITEM_NEW_CHANNEL: return R.drawable.msg_channel;
            case ITEM_SETTINGS: return R.drawable.msg_settings;
            case ITEM_PLUGINS: return R.drawable.msg_customize;
            case ITEM_QR: return R.drawable.msg_qrcode;
            case ITEM_PROFILE: return R.drawable.left_status_profile;
            case ITEM_FINEGRAM: return R.drawable.msg_settings_old;
            case ITEM_WRAPPED: return R.drawable.msg_stats;
            case ITEM_NEWS: return R.drawable.tabs_news_24;
            case ITEM_GHOST: return R.drawable.fg_shortcut_ghost_glyph;
            default: return 0;
        }
    }

    public static int actionTitleOf(int item) {
        return item == ITEM_GHOST ? com.th3nekit.finegram.privacy.FGGhost.toggleTitle() : titleOf(item);
    }

    private static final long WRAPPED_OPENS_AT = 1796072400000L;

    public static boolean released(int item) {
        return item != ITEM_WRAPPED || System.currentTimeMillis() >= WRAPPED_OPENS_AT;
    }

    public static List<Integer> visible() {
        final LinkedHashSet<Integer> hidden = parse(prefs().getString(KEY_HIDDEN, ""));
        final List<Integer> out = new ArrayList<>();
        for (int item : order()) {
            if (!hidden.contains(item)) {
                out.add(item);
            }
        }
        return out;
    }

    public static List<Integer> order() {
        final LinkedHashSet<Integer> saved = parse(prefs().getString(KEY_ORDER, ""));
        final List<Integer> out = new ArrayList<>();
        for (int item : saved) {
            if (titleOf(item) != 0 && released(item)) {
                out.add(item);
            }
        }
        for (int item : DEFAULT_ORDER) {
            if (!out.contains(item) && released(item)) {
                out.add(item);
            }
        }
        return out;
    }

    public static boolean isHidden(int item) {
        return parse(prefs().getString(KEY_HIDDEN, "")).contains(item);
    }

    public static void setHidden(int item, boolean hidden) {
        final LinkedHashSet<Integer> all = parse(prefs().getString(KEY_HIDDEN, ""));
        if (hidden) {
            all.add(item);
        } else {
            all.remove(item);
        }
        prefs().edit().putString(KEY_HIDDEN, join(all)).apply();
    }

    public static void saveOrder(List<Integer> items) {
        prefs().edit().putString(KEY_ORDER, join(items)).apply();
    }

    public static void reset() {
        prefs().edit().remove(KEY_ORDER).remove(KEY_HIDDEN).apply();
    }

    private static LinkedHashSet<Integer> parse(String raw) {
        final LinkedHashSet<Integer> out = new LinkedHashSet<>();
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        for (String part : raw.split(",")) {
            try {
                out.add(Integer.parseInt(part.trim()));
            } catch (NumberFormatException ignore) {
            }
        }
        return out;
    }

    private static String join(Iterable<Integer> items) {
        final StringBuilder sb = new StringBuilder();
        for (Integer item : items) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(item);
        }
        return sb.toString();
    }
}
