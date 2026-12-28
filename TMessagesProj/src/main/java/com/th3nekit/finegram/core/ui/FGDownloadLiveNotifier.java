/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.SystemClock;
import android.text.TextUtils;
import android.text.format.Formatter;

import androidx.core.content.ContextCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DownloadController;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.ImageLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.LaunchActivity;

import java.util.ArrayList;

public final class FGDownloadLiveNotifier {

    private static final int NOTIFICATION_ID = 49162;
    private static final String CHANNEL_ID = "finegram_live_downloads";
    private static final long UPDATE_INTERVAL_MS = 650L;

    private static long lastPostAt;
    private static boolean posted;
    private static boolean channelCreated;
    private static final Runnable recheckRunnable = () -> updateOnUi(true);

    private FGDownloadLiveNotifier() {
    }

    public static void onStateChanged(boolean immediate) {
        if (Build.VERSION.SDK_INT < 36) {
            return;
        }
        if (!immediate && SystemClock.elapsedRealtime() - lastPostAt < UPDATE_INTERVAL_MS) {
            return;
        }
        AndroidUtilities.runOnUIThread(() -> updateOnUi(immediate));
    }

    private static void updateOnUi(boolean immediate) {
        if (Build.VERSION.SDK_INT < 36) {
            return;
        }
        Context context = ApplicationLoader.applicationContext;
        if (context == null) {
            return;
        }
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm == null) {
            return;
        }
        int activeCount = 0;
        long totalLoaded = 0L;
        long totalSize = 0L;
        String firstName = null;

        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (!UserConfig.getInstance(a).isClientActivated()) {
                continue;
            }
            ArrayList<MessageObject> list = DownloadController.getInstance(a).downloadingFiles;
            if (list == null || list.isEmpty()) {
                continue;
            }
            FileLoader loader = FileLoader.getInstance(a);
            for (int i = 0; i < list.size(); i++) {
                MessageObject msg = list.get(i);
                if (msg == null) {
                    continue;
                }
                TLRPC.Document doc = msg.getDocument();
                if (doc == null) {
                    continue;
                }
                String attachName = FileLoader.getAttachFileName(doc);
                if (TextUtils.isEmpty(attachName) || !loader.isLoadingFile(attachName)) {
                    continue;
                }
                activeCount++;
                if (firstName == null) {
                    String name = FileLoader.getDocumentFileName(doc);
                    if (!TextUtils.isEmpty(name)) {
                        firstName = name;
                    }
                }
                long[] progress = ImageLoader.getInstance().getFileProgressSizes(attachName);
                long docTotal = doc.size > 0 ? doc.size : 0L;
                if (progress != null && progress.length >= 2) {
                    totalLoaded += Math.max(0L, progress[0]);
                    totalSize += progress[1] > 0 ? progress[1] : docTotal;
                } else {
                    totalSize += docTotal;
                }
            }
        }

        AndroidUtilities.cancelRunOnUIThread(recheckRunnable);
        if (activeCount == 0) {
            if (posted) {
                posted = false;
                lastPostAt = 0L;
                try {
                    nm.cancel(NOTIFICATION_ID);
                } catch (Throwable ignored) {
                }
            }
            return;
        }

        if (!immediate && SystemClock.elapsedRealtime() - lastPostAt < UPDATE_INTERVAL_MS) {
            if (posted) AndroidUtilities.runOnUIThread(recheckRunnable, 3000L);
            return;
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                || !nm.areNotificationsEnabled()) {
            return;
        }

        ensureChannel(nm);

        String title;
        if (activeCount == 1 && !TextUtils.isEmpty(firstName)) {
            title = firstName;
        } else {
            title = LocaleController.getString(R.string.Downloading) + (activeCount > 1 ? " (" + activeCount + ")" : "");
        }

        boolean indeterminate = totalSize <= 0L;
        int progress = indeterminate ? 0 : (int) Math.min(10000L, Math.max(0L, (totalLoaded * 10000L) / totalSize));
        int percent = progress / 100;

        String detail = indeterminate
                ? LocaleController.getString(R.string.Downloading)
                : Formatter.formatShortFileSize(context, totalLoaded) + " / " + Formatter.formatShortFileSize(context, totalSize);

        Intent openIntent = new Intent(context, LaunchActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent contentIntent = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Notification.Builder builder = new Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(title)
                .setContentText(detail)
                .setContentIntent(contentIntent)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_PROGRESS)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setColor(FGModernAndroidUI.getNotificationAccentColor())
                .setProgress(10000, progress, indeterminate);

        FGModernAndroidUI.applyLiveUpdateProgress(
                builder,
                10000,
                progress,
                indeterminate,
                indeterminate ? null : percent + "%",
                FGModernAndroidUI.SEMANTIC_INFO
        );

        try {
            nm.notify(NOTIFICATION_ID, builder.build());
            posted = true;
            lastPostAt = SystemClock.elapsedRealtime();
            AndroidUtilities.runOnUIThread(recheckRunnable, 3000L);
        } catch (Throwable ignored) {
        }
    }

    private static void ensureChannel(NotificationManager nm) {
        if (channelCreated || Build.VERSION.SDK_INT < 26) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                LocaleController.getString(R.string.Downloading),
                NotificationManager.IMPORTANCE_LOW
        );
        channel.setShowBadge(false);
        channel.enableVibration(false);
        channel.setSound(null, null);
        nm.createNotificationChannel(channel);
        channelCreated = true;
    }
}
