/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.newyear;

import android.os.SystemClock;

import com.th3nekit.finegram.core.configs.FinegramNewYearConfig;

import org.telegram.messenger.LiteMode;
import org.telegram.messenger.SharedConfig;

import java.util.Calendar;

public final class NewYear {

    private static long seasonCheckedAt = -1;
    private static boolean season;

    private NewYear() {
    }

    public static boolean inSeason() {
        long now = SystemClock.elapsedRealtime();
        if (seasonCheckedAt < 0 || now - seasonCheckedAt > 60_000) {
            Calendar calendar = Calendar.getInstance();
            int month = calendar.get(Calendar.MONTH);
            int day = calendar.get(Calendar.DAY_OF_MONTH);
            season = month == Calendar.DECEMBER && day >= 15 || month == Calendar.JANUARY && day <= 14;
            seasonCheckedAt = now;
        }
        return season;
    }

    public static boolean active() {
        FinegramNewYearConfig config = FinegramNewYearConfig.INSTANCE;
        return config.getEnabled() && (!config.getSeasonOnly() || inSeason());
    }

    public static boolean motion() {
        return SharedConfig.animationsEnabled() && !LiteMode.isPowerSaverApplied();
    }

    public static boolean garland() { return active() && FinegramNewYearConfig.INSTANCE.getGarland(); }
    public static boolean frost() { return active() && FinegramNewYearConfig.INSTANCE.getFrost(); }
    public static boolean tiltSnow() { return active() && FinegramNewYearConfig.INSTANCE.getTiltSnow() && motion(); }
    public static boolean onlineStar() { return active() && FinegramNewYearConfig.INSTANCE.getOnlineStar(); }
    public static boolean countdown() { return active() && FinegramNewYearConfig.INSTANCE.getCountdown(); }
    public static boolean greeting() { return active() && FinegramNewYearConfig.INSTANCE.getGreeting() && motion(); }
    public static boolean giftBox() { return active() && FinegramNewYearConfig.INSTANCE.getGiftBox(); }
    public static boolean frostLetters() { return active() && FinegramNewYearConfig.INSTANCE.getFrostLetters() && motion(); }

    public static int resolvedEventType() {
        int pref = FinegramNewYearConfig.INSTANCE.getEventType();
        if (pref != FinegramNewYearConfig.EVENT_AUTO) {
            return pref;
        }
        Calendar cal = Calendar.getInstance();
        int m = cal.get(Calendar.MONTH);
        int d = cal.get(Calendar.DAY_OF_MONTH);
        if (m == Calendar.DECEMBER && d >= 15 || m == Calendar.JANUARY && d <= 14) {
            return FinegramNewYearConfig.EVENT_NEW_YEAR;
        }
        if (m == Calendar.FEBRUARY && d >= 13 && d <= 15) {
            return FinegramNewYearConfig.EVENT_VALENTINE;
        }
        if (m == Calendar.OCTOBER && d >= 29 || m == Calendar.NOVEMBER && d <= 1) {
            return FinegramNewYearConfig.EVENT_HALLOWEEN;
        }
        return FinegramNewYearConfig.EVENT_NONE;
    }

    public static void changed() {
        seasonCheckedAt = -1;
    }
}
