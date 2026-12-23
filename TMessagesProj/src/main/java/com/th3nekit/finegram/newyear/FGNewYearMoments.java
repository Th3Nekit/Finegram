/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.newyear;

import android.app.Activity;
import android.content.SharedPreferences;
import android.view.View;

import org.telegram.messenger.ApplicationLoader;

import java.util.Calendar;
import java.util.Locale;
import java.util.regex.Pattern;

public final class FGNewYearMoments {

    private static final Pattern GREETING = Pattern.compile(
            "(?iu)(с\\s+(наступающим|новым\\s+годом|нг\\b|рождеством)|счастливого\\s+нового\\s+года|happy\\s+new\\s+year|merry\\s+christmas|з\\s+новим\\s+роком|🎆|🎇|🎄|🥂)");

    private FGNewYearMoments() {
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("fg_newyear", Activity.MODE_PRIVATE);
    }

    public static boolean claimMidnight() {
        int year = Calendar.getInstance().get(Calendar.YEAR);
        Calendar now = Calendar.getInstance();
        if (now.get(Calendar.MONTH) == Calendar.DECEMBER) year++;
        String key = String.format(Locale.US, "midnight_%d", year);
        if (prefs().getBoolean(key, false)) return false;
        prefs().edit().putBoolean(key, true).apply();
        return true;
    }

    public static boolean isGreeting(CharSequence text) {
        return text != null && text.length() <= 4096 && GREETING.matcher(text).find();
    }

    public static void onMessageSent(Activity activity, View from, CharSequence text) {
        if (activity != null && NewYear.greeting() && isGreeting(text)) {
            FGFireworksView.burst(activity, from);
        }
    }
}
