/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.net.outbound;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

final class FGOutboundChoice {

    private static final String KEY = "xray";
    private static final int LIMIT = 512;

    private FGOutboundChoice() {
    }

    private static SharedPreferences preferences() {
        return ApplicationLoader.applicationContext.getSharedPreferences("fg_outbound_core", Context.MODE_PRIVATE);
    }

    static boolean xray(String link) {
        return preferences().getStringSet(KEY, Collections.emptySet()).contains(FGSubscriptionParser.digest(link));
    }

    static synchronized void remember(String link, boolean xray) {
        final Set<String> links = new HashSet<>(preferences().getStringSet(KEY, Collections.emptySet()));
        if (links.size() >= LIMIT) links.clear();
        final String key = FGSubscriptionParser.digest(link);
        if (xray ? links.add(key) : links.remove(key)) preferences().edit().putStringSet(KEY, links).apply();
    }
}
