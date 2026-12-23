/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.privacy;

import android.content.SharedPreferences;

import com.th3nekit.finegram.core.configs.FinegramPrivacyConfig;

import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;

public final class FGDeletedRetention {
    public static final int[] DAYS = {0, 1, 3, 7, 30, 90};
    private static final long INTERVAL = 6L * 60 * 60 * 1000;
    private static final long DAY = 24L * 60 * 60 * 1000;

    private FGDeletedRetention() {}

    public static void maybeRun() {
        final int days = FinegramPrivacyConfig.INSTANCE.getSavedDeletedDays();
        if (days <= 0) return;
        final long now = System.currentTimeMillis();
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            if (!UserConfig.getInstance(account).isClientActivated()) continue;
            final SharedPreferences preferences = MessagesController.getMainSettings(account);
            final long last = preferences.getLong("FG_SavedDeletedPurgedAt", 0);
            if (last > 0 && last <= now && now - last < INTERVAL) continue;
            preferences.edit().putLong("FG_SavedDeletedPurgedAt", now).apply();
            MessagesController.getInstance(account).purgeSavedDeleted(0, now - days * DAY, null);
        }
    }

    public static void runNow() {
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            if (UserConfig.getInstance(account).isClientActivated()) {
                MessagesController.getMainSettings(account).edit().remove("FG_SavedDeletedPurgedAt").apply();
            }
        }
        maybeRun();
    }
}
