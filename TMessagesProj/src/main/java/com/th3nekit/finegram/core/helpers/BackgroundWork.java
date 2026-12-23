/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.helpers;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;

import org.telegram.messenger.FileLog;

public final class BackgroundWork {
    private BackgroundWork() {}

    public static boolean restricted(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return false;
        try {
            final PowerManager power = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            return power != null && !power.isIgnoringBatteryOptimizations(context.getPackageName());
        } catch (Throwable e) {
            return false;
        }
    }

    public static void request(Context context) {
        if (context == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && restricted(context)) {
            final Intent direct = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + context.getPackageName()));
            if (start(context, direct)) return;
            if (start(context, new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))) return;
        }
        if (Build.MANUFACTURER != null && Build.MANUFACTURER.equalsIgnoreCase("xiaomi")) {
            final Intent autostart = new Intent();
            autostart.setComponent(new ComponentName("com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity"));
            if (start(context, autostart)) return;
        }
        start(context, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + context.getPackageName())));
    }

    private static boolean start(Context context, Intent intent) {
        try {
            if (!(context instanceof android.app.Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return true;
        } catch (Throwable e) {
            FileLog.d("background work settings unavailable: " + intent.getAction());
            return false;
        }
    }
}
