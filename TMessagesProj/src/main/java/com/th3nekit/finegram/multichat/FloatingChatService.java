/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.multichat;

import android.app.Activity;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;

import com.th3nekit.finegram.core.helpers.FGResourcesHelper;

import java.util.concurrent.atomic.AtomicLong;

public final class FloatingChatService extends Service implements NotificationCenter.NotificationCenterDelegate {
    private static final String ACTION_START = "com.th3nekit.finegram.multichat.FloatingChatService.START";
    private static final String ACTION_STOP = "com.th3nekit.finegram.multichat.FloatingChatService.STOP";
    static final String ACTION_OPEN = "com.th3nekit.finegram.multichat.FloatingChatService.OPEN";
    private static final String CHANNEL = "floating_chat";
    private static final int NOTIFICATION_ID = 17041;
    private static final AtomicLong requests = new AtomicLong();
    private static volatile Request pending;
    private static volatile Visibility visibility;

    private static final class Request {
        final FloatingChatData.Target target;
        final long id, created;

        Request(FloatingChatData.Target target) {
            this.target = target;
            id = requests.incrementAndGet();
            created = SystemClock.elapsedRealtime();
        }
    }

    private static final class Visibility {
        final FloatingChatData.Target target;
        final boolean visible, input;

        Visibility(FloatingChatData.Target target, boolean visible, boolean input) {
            this.target = target;
            this.visible = visible;
            this.input = input;
        }
    }

    public static boolean isVisible(int account, long dialogId, long topicId) {
        Visibility snapshot = visibility;
        return snapshot != null && snapshot.visible && snapshot.target.account == account
                && snapshot.target.dialogId == dialogId && snapshot.target.topicId == topicId
                && snapshot.target.currentOwner() == snapshot.target.owner && unlocked();
    }

    public static boolean ownsInput() {
        Visibility snapshot = visibility;
        return snapshot != null && snapshot.input && snapshot.target.currentOwner() == snapshot.target.owner && unlocked();
    }

    public static void start(Activity activity, int account, long dialogId, long topicId) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || !activity.hasWindowFocus()) {
            if (activity != null) Toast.makeText(activity, LocaleController.getString(R.string.FG_Floating_NotFocused), Toast.LENGTH_LONG).show();
            return;
        }
        long owner = account >= 0 && account < UserConfig.MAX_ACCOUNT_COUNT
                ? UserConfig.getInstance(account).getClientUserId() : 0;
        FloatingChatData.Target target = new FloatingChatData.Target(account, owner, dialogId, topicId);
        if (!target.valid() || !unlocked() || Build.VERSION.SDK_INT < 26) {
            Toast.makeText(activity, LocaleController.getString(Build.VERSION.SDK_INT < 26 ? R.string.FG_Floating_AndroidRequired : !unlocked() ? R.string.FG_Floating_Locked : target.unavailableReason()), Toast.LENGTH_LONG).show();
            return;
        }
        Request request = new Request(target);
        pending = request;
        if (Settings.canDrawOverlays(activity)) {
            launch(activity, request);
        } else {
            Intent intent = target.put(new Intent(activity, FloatingChatPermissionActivity.class))
                    .putExtra("request", request.id).putExtra("created", request.created);
            try { activity.startActivity(intent); }
            catch (RuntimeException e) {
                if (pending == request) pending = null;
                Toast.makeText(activity, LocaleController.getString(R.string.FG_Floating_SettingsUnavailable), Toast.LENGTH_LONG).show();
            }
        }
    }

    static boolean permissionValid(Intent intent) {
        Request request = pending;
        FloatingChatData.Target target = FloatingChatData.Target.from(intent);
        return request != null && FloatingChatState.acceptPermission(intent.getLongExtra("request", 0),
                request.id, intent.getLongExtra("created", 0), SystemClock.elapsedRealtime(), target.owner, target.currentOwner())
                && request.target.account == target.account && request.target.owner == target.owner
                && request.target.dialogId == target.dialogId && request.target.topicId == target.topicId
                && target.valid() && unlocked();
    }

    static void cancelPermission(Intent intent) {
        Request request = pending;
        if (request != null && intent != null && request.id == intent.getLongExtra("request", 0)) pending = null;
    }

    static boolean permissionGranted(Activity activity, Intent intent) {
        if (!activity.isFinishing() && activity.hasWindowFocus() && permissionValid(intent)
                && Settings.canDrawOverlays(activity)) {
            return launch(activity, pending);
        }
        return false;
    }

    private static boolean launch(Activity activity, Request request) {
        if (request == null || pending != request || !request.target.valid() || !unlocked()) {
            return false;
        }
        Intent intent = request.target.put(new Intent(activity, FloatingChatService.class).setAction(ACTION_START))
                .putExtra("request", request.id).putExtra("created", request.created);
        try {
            activity.startForegroundService(intent);
            return true;
        } catch (RuntimeException e) {
            pending = null;
            Toast.makeText(activity, LocaleController.getString(R.string.FG_Floating_StartError), Toast.LENGTH_LONG).show();
            return false;
        }
    }

    static boolean unlocked() {
        Context context = ApplicationLoader.applicationContext;
        if (context == null || SharedConfig.appLocked || SharedConfig.isWaitingForPasscodeEnter || AndroidUtilities.needShowPasscode()) {
            return false;
        }
        if (!SharedConfig.passcodeHash.isEmpty() && SharedConfig.autoLockIn != 0 && SharedConfig.lastPauseTime != 0
                && SystemClock.elapsedRealtime() / 1000 >= (long) SharedConfig.lastPauseTime + SharedConfig.autoLockIn) {
            return false;
        }
        KeyguardManager keyguard = (KeyguardManager) context.getSystemService(Context.KEYGUARD_SERVICE);
        PowerManager power = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        return keyguard != null && !keyguard.isKeyguardLocked() && power != null && power.isInteractive();
    }

    private FloatingChatData data;
    private FloatingChatWindow window;
    private boolean receiverRegistered;
    private boolean lockObservers;
    private boolean connectionLease;
    private int leaseAccount;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable guard = new Runnable() {
        @Override
        public void run() {
            if (data == null || !data.target.valid() || !unlocked() || !Settings.canDrawOverlays(FloatingChatService.this)) {
                shutdown();
            } else {
                handler.postDelayed(this, 750);
            }
        }
    };
    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            shutdown();
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        ApplicationLoader.postInitApplication();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            shutdown();
            return START_NOT_STICKY;
        }
        if (ACTION_STOP.equals(intent.getAction())) {
            shutdown();
            return START_NOT_STICKY;
        }
        if (ACTION_OPEN.equals(intent.getAction())) {
            if (data != null) {
                openMain(0);
            } else {
                shutdown();
            }
            return START_NOT_STICKY;
        }
        if (ACTION_START.equals(intent.getAction())) {
            try {
                enterForeground(FloatingChatData.Target.from(intent));
            } catch (RuntimeException e) {
                shutdown();
                return START_NOT_STICKY;
            }
        }
        if (!ACTION_START.equals(intent.getAction()) || !permissionValid(intent) || !Settings.canDrawOverlays(this)) {
            if (data == null) {
                shutdown();
            }
            return START_NOT_STICKY;
        }
        FloatingChatData.Target target = pending.target;
        pending = null;
        try {
            dispose();
            data = new FloatingChatData(target, new FloatingChatData.Listener() {
                @Override
                public void changed() {
                    if (window != null) {
                        window.refresh();
                        publishVisibility();
                    }
                }

                @Override
                public void stopped() {
                    shutdown();
                }

                @Override
                public void queued() {
                    if (window != null) {
                        window.queued();
                    }
                }

                @Override
                public void sendFinished(boolean success, String text) {
                    if (window != null) {
                        window.sendFinished(success, text);
                    }
                }

                @Override
                public void openMain(int messageId) {
                    FloatingChatService.this.openMain(messageId);
                }
            });
            leaseAccount = target.account;
            ConnectionsManager.getInstance(leaseAccount).setAppPaused(false, false);
            connectionLease = true;
            window = new FloatingChatWindow(this, data, this::shutdown, this::openMain, this::publishVisibility);
            window.show();
            IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
            filter.addAction(Intent.ACTION_SHUTDOWN);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            } else {
                registerReceiver(screenReceiver, filter);
            }
            receiverRegistered = true;
            NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.didSetPasscode);
            NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.screenStateChanged);
            lockObservers = true;
            publishVisibility();
            handler.post(guard);
        } catch (RuntimeException e) {
            Toast.makeText(this, LocaleController.getString(R.string.FG_Floating_StartError), Toast.LENGTH_LONG).show();
            shutdown();
        }
        return START_NOT_STICKY;
    }

    private void enterForeground(FloatingChatData.Target target) {
        Notification notification = notification(target);
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private Notification notification(FloatingChatData.Target target) {
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        NotificationChannel channel = new NotificationChannel(CHANNEL,
                LocaleController.getString(R.string.FG_Floating_Title), NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);
        channel.setLockscreenVisibility(Notification.VISIBILITY_SECRET);
        manager.createNotificationChannel(channel);
        PendingIntent open = PendingIntent.getActivity(this, 1,
                target.put(new Intent(this, FloatingChatPermissionActivity.class).setAction(ACTION_OPEN)),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent close = PendingIntent.getService(this, 2,
                new Intent(this, FloatingChatService.class).setAction(ACTION_STOP), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(FGResourcesHelper.INSTANCE.getResidentNotificationIcon()).setContentTitle(LocaleController.getString(R.string.FG_Floating_Title))
                .setContentText(LocaleController.getString(R.string.FG_Floating_Notification))
                .setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_SECRET)
                .setContentIntent(open).setDeleteIntent(close)
                .addAction(new Notification.Action.Builder(null, LocaleController.getString(R.string.FG_Floating_Open), open).build())
                .addAction(new Notification.Action.Builder(null, LocaleController.getString(R.string.FG_Floating_Close), close).build()).build();
    }

    private void publishVisibility() {
        if (data == null || window == null || !data.target.valid() || !unlocked()) {
            visibility = null;
        } else {
            visibility = new Visibility(data.target, data.state.canRead(), data.state.ownsInput());
        }
    }

    private void openMain(int messageId) {
        if (data != null && data.target.currentOwner() == data.target.owner && unlocked()) {
            if (window != null) {
                window.saveDraft();
            }
            try {
                startActivity(data.target.mainIntent(this, messageId));
            } catch (RuntimeException e) {
                Toast.makeText(this, LocaleController.getString(R.string.FG_Floating_StartError), Toast.LENGTH_LONG).show();
            }
        }
        shutdown();
    }

    private void dispose() {
        visibility = null;
        handler.removeCallbacksAndMessages(null);
        if (receiverRegistered) {
            unregisterReceiver(screenReceiver);
            receiverRegistered = false;
        }
        if (lockObservers) {
            lockObservers = false;
            NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.didSetPasscode);
            NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.screenStateChanged);
        }
        if (window != null) {
            window.destroy();
            window = null;
        }
        if (data != null) {
            data.close(data.loggedOut || data.target.currentOwner() != data.target.owner);
            data = null;
        }
        if (connectionLease) {
            connectionLease = false;
            ConnectionsManager.getInstance(leaseAccount).releaseAppResume();
        }
    }

    private void shutdown() {
        dispose();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        dispose();
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (!unlocked()) {
            shutdown();
        }
    }
}
