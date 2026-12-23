/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.news;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;

public final class FGNewsManager {

    private static final String PREFS_PREFIX = "fg_news_prefs_";
    private static final String KEY_NEWS_ONLY = "news_only_ids";
    private static final String KEY_DISLIKED = "disliked_ids";
    private static final String KEY_LIKED = "liked_ids";
    private static final int MAX_LIKED_IDS = 20;
    private static final int FAST_ACCOUNTS = 16;

    private static final HashMap<Integer, HashSet<Long>> newsOnlyCache = new HashMap<>();
    private static final HashMap<Integer, HashSet<Long>> dislikedCache = new HashMap<>();
    private static final AtomicReferenceArray<HashSet<Long>> newsOnlyFast = new AtomicReferenceArray<>(FAST_ACCOUNTS);

    private FGNewsManager() {
    }

    private static SharedPreferences prefs(int account) {
        return ApplicationLoader.applicationContext
                .getSharedPreferences(PREFS_PREFIX + account, Context.MODE_PRIVATE);
    }

    private static synchronized HashSet<Long> getSet(
            int account,
            HashMap<Integer, HashSet<Long>> cache,
            String key
    ) {
        HashSet<Long> set = cache.get(account);
        if (set == null) {
            set = parseSet(prefs(account).getString(key, ""));
            cache.put(account, set);
        }
        return set;
    }

    public static boolean isLocalNewsOnly(int account, long channelId) {
        if (channelId <= 0) {
            return false;
        }
        if (account >= 0 && account < FAST_ACCOUNTS) {
            HashSet<Long> snap = newsOnlyFast.get(account);
            if (snap != null) {
                return !snap.isEmpty() && snap.contains(channelId);
            }
            synchronized (FGNewsManager.class) {
                snap = newsOnlyFast.get(account);
                if (snap == null) {
                    snap = new HashSet<>(getSet(account, newsOnlyCache, KEY_NEWS_ONLY));
                    newsOnlyFast.set(account, snap);
                }
                return !snap.isEmpty() && snap.contains(channelId);
            }
        }
        synchronized (FGNewsManager.class) {
            return getSet(account, newsOnlyCache, KEY_NEWS_ONLY).contains(channelId);
        }
    }

    public static synchronized void setLocalNewsOnly(int account, long channelId, boolean inNews) {
        if (channelId <= 0) {
            return;
        }
        HashSet<Long> set = getSet(account, newsOnlyCache, KEY_NEWS_ONLY);
        boolean changed = inNews ? set.add(channelId) : set.remove(channelId);
        if (changed) {
            if (account >= 0 && account < FAST_ACCOUNTS) {
                newsOnlyFast.set(account, new HashSet<>(set));
            }
            prefs(account).edit().putString(KEY_NEWS_ONLY, joinSet(set)).apply();
        }
    }

    public static synchronized boolean isLocalDisliked(int account, long channelId) {
        if (channelId <= 0) {
            return false;
        }
        return getSet(account, dislikedCache, KEY_DISLIKED).contains(channelId);
    }

    public static synchronized void addLocalDisliked(int account, long channelId) {
        if (channelId <= 0) {
            return;
        }
        HashSet<Long> set = getSet(account, dislikedCache, KEY_DISLIKED);
        if (set.add(channelId)) {
            prefs(account).edit().putString(KEY_DISLIKED, joinSet(set)).apply();
        }
    }

    public static synchronized List<Long> getLocalLikedIds(int account) {
        return parseList(prefs(account).getString(KEY_LIKED, ""));
    }

    public static synchronized void addLocalLiked(int account, long channelId) {
        if (channelId <= 0) {
            return;
        }
        ArrayList<Long> list = parseList(prefs(account).getString(KEY_LIKED, ""));
        list.remove(channelId);
        list.add(0, channelId);
        if (list.size() > MAX_LIKED_IDS) {
            list.subList(MAX_LIKED_IDS, list.size()).clear();
        }
        prefs(account).edit().putString(KEY_LIKED, joinList(list)).apply();
    }

    private static HashSet<Long> parseSet(String raw) {
        return new HashSet<>(parseList(raw));
    }

    private static ArrayList<Long> parseList(String raw) {
        ArrayList<Long> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        for (String part : raw.split(",")) {
            try {
                long id = Long.parseLong(part.trim());
                if (id > 0 && !out.contains(id)) {
                    out.add(id);
                }
            } catch (NumberFormatException ignore) {
            }
        }
        return out;
    }

    private static String joinSet(HashSet<Long> ids) {
        return joinList(new ArrayList<>(ids));
    }

    private static String joinList(List<Long> ids) {
        StringBuilder sb = new StringBuilder();
        for (Long id : ids) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(id);
        }
        return sb.toString();
    }
}
