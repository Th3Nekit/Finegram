/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.wrapped;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.SystemClock;
import android.text.TextUtils;

import androidx.core.app.NotificationCompat;

import com.th3nekit.finegram.core.helpers.FGResourcesHelper;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.LaunchActivity;

public final class FGWrappedService extends Service {
    public static final String ACTION_OPEN_WRAPPED = "com.th3nekit.finegram.OPEN_WRAPPED";
    public static final String EXTRA_ACCOUNT = "account";
    public static final String EXTRA_PERIOD = "period";

    private static final String ACTION_START = "com.th3nekit.finegram.WRAPPED_START";
    private static final String ACTION_CANCEL = "com.th3nekit.finegram.WRAPPED_CANCEL";
    private static final String CHANNEL = "finegram_wrapped";
    private static final int NOTIFICATION_ID = 0x464757;

    private static volatile FGWrappedService instance;
    private static volatile boolean channelCreated;
    private static volatile int activeAccount = -1;
    private static volatile int activePeriod = -1;
    private static FGWrappedStats.Progress lastProgress;
    private static long lastNotifiedAt;
    private static int lastNotifiedStage = -1;
    private static int lastNotifiedFlood = -1;

    private boolean stopped;
    private boolean foreground;

    static void start(int account, int period, FGWrappedStats.Progress initial) {
        activeAccount = account;
        activePeriod = period;
        lastProgress = initial;
        lastNotifiedAt = 0;
        lastNotifiedStage = -1;
        lastNotifiedFlood = -1;
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) {
            return;
        }
        Intent intent = new Intent(ctx, FGWrappedService.class)
                .setAction(ACTION_START)
                .putExtra(EXTRA_ACCOUNT, account)
                .putExtra(EXTRA_PERIOD, period);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                ctx.startForegroundService(intent);
            } else {
                ctx.startService(intent);
            }
        } catch (RuntimeException ignored) {
            notifyProgress(ctx, account, period, initial);
        }
    }

    static void onProgress(int account, int period, FGWrappedStats.Progress progress) {
        if (account != activeAccount || period != activePeriod || progress == null) {
            return;
        }
        lastProgress = progress;
        long now = SystemClock.elapsedRealtime();
        boolean force = progress.stage != lastNotifiedStage || progress.floodWaitSeconds != lastNotifiedFlood;
        if (!force && now - lastNotifiedAt < 1500) {
            return;
        }
        lastNotifiedAt = now;
        lastNotifiedStage = progress.stage;
        lastNotifiedFlood = progress.floodWaitSeconds;
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx != null) {
            Utilities.globalQueue.postRunnable(() -> {
                if (account == activeAccount && period == activePeriod) {
                    notifyProgress(ctx, account, period, progress);
                }
            });
        }
    }

    static void onFinished(int account, int period, boolean uiVisible) {
        if (account != activeAccount || period != activePeriod) {
            return;
        }
        activeAccount = -1;
        activePeriod = -1;
        lastProgress = null;
        FGWrappedService service = instance;
        if (service != null) {
            service.detachAndStop();
        }
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) {
            return;
        }
        Utilities.globalQueue.postRunnable(() -> {
            NotificationManager manager = ctx.getSystemService(NotificationManager.class);
            if (manager == null) {
                return;
            }
            try {
                ensureChannel(manager);
                if (!uiVisible) {
                    manager.notify(NOTIFICATION_ID, buildReadyNotification(ctx, account, period));
                } else {
                    manager.cancel(NOTIFICATION_ID);
                }
            } catch (RuntimeException ignored) {
            }
        });
    }

    static void onCancelled(int account, int period) {
        if (account != activeAccount || period != activePeriod) {
            return;
        }
        activeAccount = -1;
        activePeriod = -1;
        lastProgress = null;
        FGWrappedService service = instance;
        if (service != null) {
            service.detachAndStop();
        }
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) {
            return;
        }
        Utilities.globalQueue.postRunnable(() -> {
            NotificationManager manager = ctx.getSystemService(NotificationManager.class);
            if (manager != null) {
                try {
                    manager.cancel(NOTIFICATION_ID);
                } catch (RuntimeException ignored) {
                }
            }
        });
    }

    private static void notifyProgress(Context ctx, int account, int period, FGWrappedStats.Progress progress) {
        NotificationManager manager = ctx.getSystemService(NotificationManager.class);
        if (manager == null) {
            return;
        }
        try {
            ensureChannel(manager);
            manager.notify(NOTIFICATION_ID, buildProgressNotification(ctx, account, period, progress));
        } catch (RuntimeException ignored) {
        }
    }

    private static void ensureChannel(NotificationManager manager) {
        if (!channelCreated && Build.VERSION.SDK_INT >= 26 && manager != null) {
            NotificationChannel channel = new NotificationChannel(CHANNEL,
                    LocaleController.getString(R.string.FG_Wrapped_Notif_Channel),
                    NotificationManager.IMPORTANCE_LOW);
            channel.setDescription(LocaleController.getString(R.string.FG_Wrapped_Notif_ChannelDesc));
            channel.setSound(null, null);
            manager.createNotificationChannel(channel);
            channelCreated = true;
        }
    }

    private static PendingIntent openIntent(Context ctx, int account, int period) {
        Intent open = new Intent(ctx, LaunchActivity.class)
                .setAction(ACTION_OPEN_WRAPPED)
                .putExtra(EXTRA_ACCOUNT, account)
                .putExtra(EXTRA_PERIOD, period)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(ctx, NOTIFICATION_ID, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static Notification buildProgressNotification(Context ctx, int account, int period, FGWrappedStats.Progress progress) {
        int percent = progress == null ? 0 : Math.max(0, Math.min(100, Math.round(progress.progress * 100f)));
        String stageTitle = progress == null ? LocaleController.getString(R.string.FG_Wrapped_Loading) : progress.title();
        String detail = progress == null ? "" : progress.detail();
        String secondary = progress == null ? "" : progress.secondaryDetail();
        String body = TextUtils.isEmpty(detail) ? stageTitle : stageTitle + "\n" + detail;
        if (!TextUtils.isEmpty(secondary)) {
            body += "\n" + secondary;
        }

        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(ctx, CHANNEL)
                : new Notification.Builder(ctx);
        PendingIntent cancelIntent = PendingIntent.getService(ctx, NOTIFICATION_ID + 1,
                new Intent(ctx, FGWrappedService.class).setAction(ACTION_CANCEL),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        builder.setSmallIcon(FGResourcesHelper.INSTANCE.getResidentNotificationIcon())
                .setContentTitle(LocaleController.formatString(R.string.FG_Wrapped_Notif_Title, percent))
                .setContentText(TextUtils.isEmpty(detail) ? stageTitle : detail)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setContentIntent(openIntent(ctx, account, period))
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setAutoCancel(false)
                .setCategory(Notification.CATEGORY_PROGRESS)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setShowWhen(false)
                .setProgress(100, percent, percent <= 0)
                .addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,
                        LocaleController.getString(R.string.FG_Wrapped_CancelBtn), cancelIntent).build());
        if (Build.VERSION.SDK_INT >= 36) {
            Api36.apply(builder, percent);
        }
        return builder.build();
    }

    private static Notification buildReadyNotification(Context ctx, int account, int period) {
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(ctx, CHANNEL)
                : new Notification.Builder(ctx);
        builder.setSmallIcon(FGResourcesHelper.INSTANCE.getResidentNotificationIcon())
                .setContentTitle(LocaleController.getString(R.string.FG_Wrapped_Notif_ReadyTitle))
                .setContentText(LocaleController.getString(R.string.FG_Wrapped_Notif_ReadyText))
                .setContentIntent(openIntent(ctx, account, period))
                .setOngoing(false)
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_STATUS)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setShowWhen(true);
        return builder.build();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        ensureChannel(getSystemService(NotificationManager.class));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        String action = intent.getAction();
        if (ACTION_CANCEL.equals(action)) {
            int acc = activeAccount;
            int per = activePeriod;
            detachAndStop();
            if (acc >= 0 && per >= 0) {
                FGWrappedStats.cancel(acc, per);
            }
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        if (!ACTION_START.equals(action)) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        int account = intent.getIntExtra(EXTRA_ACCOUNT, activeAccount);
        int period = intent.getIntExtra(EXTRA_PERIOD, activePeriod);
        stopped = false;
        FGWrappedStats.Progress progress = lastProgress != null ? lastProgress : FGWrappedStats.getActiveProgress(account, period);
        Notification notification = buildProgressNotification(this, account, period, progress);
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(NOTIFICATION_ID, notification);
            }
            foreground = true;
        } catch (RuntimeException ignored) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        if (account < 0 || period < 0 || !FGWrappedStats.isCollecting(account, period)) detachAndStop();
        return START_NOT_STICKY;
    }

    private void detachAndStop() {
        if (stopped || !foreground) {
            return;
        }
        stopped = true;
        foreground = false;
        if (Build.VERSION.SDK_INT >= 24) {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } else {
            stopForeground(true);
        }
        stopSelf();
    }

    @Override
    public void onTimeout(int startId, int foregroundServiceType) {
        detachAndStop();
    }

    @Override
    public void onTimeout(int startId) {
        detachAndStop();
    }

    @Override
    public void onDestroy() {
        if (instance == this) {
            instance = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private static final class Api36 {
        static void apply(Notification.Builder builder, int percent) {
            builder.getExtras().putBoolean(NotificationCompat.EXTRA_REQUEST_PROMOTED_ONGOING, true);
            builder.setShortCriticalText(percent <= 0 ? null : percent + "%");
            Notification.ProgressStyle.Segment segment = new Notification.ProgressStyle.Segment(100);
            if (Build.VERSION.SDK_INT >= 37) {
                try {
                    int information = Notification.class.getField("SEMANTIC_STYLE_INFO").getInt(null);
                    segment.getClass().getMethod("setSemanticStyle", int.class).invoke(segment, information);
                } catch (ReflectiveOperationException | LinkageError ignored) {
                }
            }
            builder.setStyle(new Notification.ProgressStyle().addProgressSegment(segment)
                    .setProgress(percent).setProgressIndeterminate(percent <= 0).setStyledByProgress(true));
        }
    }
}
