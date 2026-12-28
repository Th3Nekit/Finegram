/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package org.telegram.messenger;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.LaunchActivity;

import java.util.ArrayList;


public class LocationSharingService extends Service implements NotificationCenter.NotificationCenterDelegate {

    private NotificationCompat.Builder builder;
    private Handler handler;
    private Runnable runnable;
    private int liveTickCounter;

    public LocationSharingService() {
        super();
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.liveLocationsChanged);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        handler = new Handler();
        runnable = () -> {
            handler.postDelayed(runnable, 1000);
            if (Build.VERSION.SDK_INT >= 36 && ++liveTickCounter >= 30) {
                liveTickCounter = 0;
                updateNotification(true);
            }
            Utilities.stageQueue.postRunnable(() -> {
                for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
                    if (!UserConfig.isValidAccount(a)) continue;
                    LocationController.getInstance(a).update();
                }
            });
        };
        handler.postDelayed(runnable, 1000);
    }

    public IBinder onBind(Intent arg2) {
        return null;
    }

    public void onDestroy() {
        super.onDestroy();
        if (handler != null) {
            handler.removeCallbacks(runnable);
        }
        stopForeground(true);
        NotificationManagerCompat.from(ApplicationLoader.applicationContext).cancel(6);
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.liveLocationsChanged);
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.liveLocationsChanged) {
            if (handler != null) {
                handler.post(() -> {
                    ArrayList<LocationController.SharingLocationInfo> infos = getInfos();
                    if (infos.isEmpty()) {
                        stopSelf();
                    } else {
                        updateNotification(true);
                    }
                });
            }
        }
    }

    private ArrayList<LocationController.SharingLocationInfo> getInfos() {
        ArrayList<LocationController.SharingLocationInfo> infos = new ArrayList<>();
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (!UserConfig.isValidAccount(a)) continue;
            ArrayList<LocationController.SharingLocationInfo> arrayList = LocationController.getInstance(a).sharingLocationsUI;
            if (!arrayList.isEmpty()) {
                infos.addAll(arrayList);
            }
        }
        return infos;
    }

    private void updateNotification(boolean post) {
        if (builder == null) {
            return;
        }
        String param;
        ArrayList<LocationController.SharingLocationInfo> infos = getInfos();
        String str;
        if (infos.size() == 1) {
            LocationController.SharingLocationInfo info = infos.get(0);
            long dialogId = info.messageObject.getDialogId();
            int currentAccount = info.messageObject.currentAccount;
            if (DialogObject.isUserDialog(dialogId)) {
                TLRPC.User user = MessagesController.getInstance(currentAccount).getUser(dialogId);
                param = UserObject.getFirstName(user);
                str = LocaleController.getString(R.string.AttachLiveLocationIsSharing);
            } else {
                TLRPC.Chat chat = MessagesController.getInstance(currentAccount).getChat(-dialogId);
                if (chat != null) {
                    param = chat.title;
                } else {
                    param = "";
                }
                str = LocaleController.getString(R.string.AttachLiveLocationIsSharingChat);
            }
        } else {
            param = LocaleController.formatPluralString("Chats", infos.size());
            str = LocaleController.getString(R.string.AttachLiveLocationIsSharingChats);
        }
        String text = String.format(str, LocaleController.getString(R.string.AttachLiveLocation), param);
        builder.setTicker(text);
        builder.setContentText(text);
        if (post) {
            Notification notification = buildNotification(infos, text);
            NotificationManagerCompat.from(ApplicationLoader.applicationContext).notify(6, notification);
        }
    }

    private Notification buildNotification(ArrayList<LocationController.SharingLocationInfo> infos, String text) {
        if (Build.VERSION.SDK_INT < 36) {
            return builder.build();
        }
        Context context = ApplicationLoader.applicationContext;
        Intent intent2 = new Intent(context, LaunchActivity.class);
        intent2.setAction("org.tmessages.openlocations");
        intent2.addCategory(Intent.CATEGORY_LAUNCHER);
        PendingIntent contentIntent = PendingIntent.getActivity(context, 0, intent2, PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Intent stopIntent = new Intent(context, StopLiveLocationReceiver.class);
        PendingIntent stopPending = PendingIntent.getBroadcast(context, 2, stopIntent, PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        NotificationsController.checkOtherNotificationsChannel();
        Notification.Builder nativeBuilder = new Notification.Builder(context, NotificationsController.OTHER_NOTIFICATIONS_CHANNEL)
                .setSmallIcon(R.drawable.live_loc)
                .setContentTitle(com.th3nekit.finegram.core.ui.FGTitles.appName())
                .setContentText(text)
                .setTicker(text)
                .setContentIntent(contentIntent)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_LOCATION_SHARING)
                .setColor(com.th3nekit.finegram.core.ui.FGModernAndroidUI.getNotificationAccentColor())
                .addAction(new Notification.Action.Builder(null, LocaleController.getString(R.string.StopLiveLocation), stopPending).build());

        int maxProgress = 10000;
        int currentProgress = 0;
        boolean indeterminate = true;
        String chipText = null;
        if (infos != null && !infos.isEmpty()) {
            int maxRemaining = -1;
            int totalPeriod = 0;
            for (int i = 0; i < infos.size(); i++) {
                LocationController.SharingLocationInfo info = infos.get(i);
                if (info == null) continue;
                int now = ConnectionsManager.getInstance(info.account).getCurrentTime();
                int remaining = Math.max(0, info.stopTime - now);
                if (info.period > 0 && info.period < 0x7FFFFFFF) {
                    if (remaining > maxRemaining) {
                        maxRemaining = remaining;
                        totalPeriod = info.period;
                    }
                }
            }
            if (maxRemaining >= 0 && totalPeriod > 0) {
                indeterminate = false;
                currentProgress = (int) Math.min(maxProgress, Math.max(0L, ((long) maxRemaining * maxProgress) / totalPeriod));
                if (maxRemaining >= 3600) {
                    chipText = LocaleController.formatPluralString("ShortHoursAgo", (maxRemaining + 1800) / 3600);
                } else {
                    chipText = LocaleController.formatPluralString("ShortMinutesAgo", Math.max(1, (maxRemaining + 30) / 60));
                }
            }
        }
        com.th3nekit.finegram.core.ui.FGModernAndroidUI.applyLiveUpdateProgress(
                nativeBuilder,
                maxProgress,
                currentProgress,
                indeterminate,
                chipText,
                com.th3nekit.finegram.core.ui.FGModernAndroidUI.SEMANTIC_POSITIVE
        );
        return nativeBuilder.build();
    }

    public int onStartCommand(Intent intent, int flags, int startId) {
        if (getInfos().isEmpty()) {
            stopSelf();
            return Service.START_NOT_STICKY;
        }
        try {
            if (builder == null) {
                Intent intent2 = new Intent(ApplicationLoader.applicationContext, LaunchActivity.class);
                intent2.setAction("org.tmessages.openlocations");
                intent2.addCategory(Intent.CATEGORY_LAUNCHER);
                PendingIntent contentIntent = PendingIntent.getActivity(ApplicationLoader.applicationContext, 0, intent2, PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

                builder = new NotificationCompat.Builder(ApplicationLoader.applicationContext);
                builder.setWhen(System.currentTimeMillis());
                builder.setSmallIcon(R.drawable.live_loc);
                builder.setContentIntent(contentIntent);
                NotificationsController.checkOtherNotificationsChannel();
                builder.setChannelId(NotificationsController.OTHER_NOTIFICATIONS_CHANNEL);
                builder.setContentTitle(com.th3nekit.finegram.core.ui.FGTitles.appName());
                Intent stopIntent = new Intent(ApplicationLoader.applicationContext, StopLiveLocationReceiver.class);
                builder.addAction(0, LocaleController.getString(R.string.StopLiveLocation), PendingIntent.getBroadcast(ApplicationLoader.applicationContext, 2, stopIntent, PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            }

            updateNotification(false);
            ArrayList<LocationController.SharingLocationInfo> infos = getInfos();
            String initialText = "";
            if (infos.size() == 1) {
                LocationController.SharingLocationInfo info = infos.get(0);
                long dialogId = info.messageObject.getDialogId();
                int currentAccount = info.messageObject.currentAccount;
                String p;
                String s;
                if (DialogObject.isUserDialog(dialogId)) {
                    TLRPC.User user = MessagesController.getInstance(currentAccount).getUser(dialogId);
                    p = UserObject.getFirstName(user);
                    s = LocaleController.getString(R.string.AttachLiveLocationIsSharing);
                } else {
                    TLRPC.Chat chat = MessagesController.getInstance(currentAccount).getChat(-dialogId);
                    p = chat != null ? chat.title : "";
                    s = LocaleController.getString(R.string.AttachLiveLocationIsSharingChat);
                }
                initialText = String.format(s, LocaleController.getString(R.string.AttachLiveLocation), p);
            } else {
                initialText = String.format(LocaleController.getString(R.string.AttachLiveLocationIsSharingChats), LocaleController.getString(R.string.AttachLiveLocation), LocaleController.formatPluralString("Chats", infos.size()));
            }
            if (!startForegroundCompat(buildNotification(infos, initialText))) {
                showPausedNotification();
                stopSelf();
                return Service.START_NOT_STICKY;
            }
            hidePausedNotification();
        } catch (Throwable e) {
            org.telegram.messenger.FileLog.e(e);
            FileLog.e(e);
        }
        return Service.START_NOT_STICKY;
    }

    private boolean startForegroundCompat(Notification notification) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            startForeground(6, notification);
            return true;
        }
        try {
            startForeground(6, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            return true;
        } catch (Throwable e) {

            FileLog.e(e);
            return false;
        }
    }

    private static final String PAUSED_NOTIFICATION_TAG = "live_location_paused";


    public static void showPausedNotification() {
        boolean hasSharings = false;
        boolean forever = false;
        long timeLeft = 0;
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (!UserConfig.isValidAccount(a)) continue;
            final ArrayList<LocationController.SharingLocationInfo> infos = LocationController.getInstance(a).sharingLocationsUI;
            for (int i = 0; i < infos.size(); i++) {
                final LocationController.SharingLocationInfo info = infos.get(i);
                hasSharings = true;
                if (info.stopTime == Integer.MAX_VALUE) {
                    forever = true;
                } else {
                    timeLeft = Math.max(timeLeft, (info.stopTime - (long) ConnectionsManager.getInstance(info.account).getCurrentTime()) * 1000L);
                }
            }
        }
        if (!hasSharings || !forever && timeLeft <= 0) {
            return;
        }
        try {
            final Context context = ApplicationLoader.applicationContext;
            Intent intent = new Intent(context, LaunchActivity.class);
            intent.setAction("org.tmessages.openlocations");
            intent.addCategory(Intent.CATEGORY_LAUNCHER);
            PendingIntent contentIntent = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Intent stopIntent = new Intent(context, StopLiveLocationReceiver.class);

            final String text = LocaleController.getString(R.string.LiveLocationPausedText);
            NotificationsController.checkOtherNotificationsChannel();
            NotificationCompat.Builder builder = new NotificationCompat.Builder(context, NotificationsController.OTHER_NOTIFICATIONS_CHANNEL);
            builder.setSmallIcon(R.drawable.live_loc);
            builder.setContentTitle(LocaleController.getString(R.string.LiveLocationPausedTitle));
            builder.setContentText(text);
            builder.setStyle(new NotificationCompat.BigTextStyle().bigText(text));
            builder.setContentIntent(contentIntent);
            builder.setAutoCancel(true);
            builder.addAction(0, LocaleController.getString(R.string.StopLiveLocation), PendingIntent.getBroadcast(context, 2, stopIntent, PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            if (!forever) {

                builder.setTimeoutAfter(timeLeft);
            }
            NotificationManagerCompat.from(context).notify(PAUSED_NOTIFICATION_TAG, 6, builder.build());
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public static void hidePausedNotification() {
        NotificationManagerCompat.from(ApplicationLoader.applicationContext).cancel(PAUSED_NOTIFICATION_TAG, 6);
    }
}
