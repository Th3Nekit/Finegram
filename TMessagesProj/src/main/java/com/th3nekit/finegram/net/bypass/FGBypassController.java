/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.net.bypass;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.Utilities;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

public final class FGBypassController implements org.telegram.messenger.NotificationCenter.NotificationCenterDelegate {

    public static final String STATE_OFF = "off";
    public static final String STATE_STARTING = "starting";
    public static final String STATE_RUNNING = "running";
    public static final String STATE_FAILED = "failed";
    public static final String STATE_VPN = "vpn";
    public static final String STATE_PROXY = "proxy";

    private static final long WATCHDOG_INTERVAL_SEC = 30L;

    private static volatile FGBypassController instance;

    public static FGBypassController getInstance() {
        FGBypassController local = instance;
        if (local == null) {
            synchronized (FGBypassController.class) {
                local = instance;
                if (local == null) {
                    local = new FGBypassController();
                    instance = local;
                }
            }
        }
        return local;
    }

    private final Object lifecycleLock = new Object();
    private final AtomicBoolean starting = new AtomicBoolean(false);
    private final AtomicBoolean resumeCheckPending = new AtomicBoolean(false);
    
    private long nextStartToken;
    private long activeStartToken;
    private long watchdogGeneration;
    private volatile boolean running;
    private volatile boolean pausedForProxy;
    private volatile boolean applyingVpnProxyPolicy;
    private static final String VPN_FOREIGN_IDENTITY = "vpn_foreign_proxy_identity";
    private volatile boolean lastStartFailed;
    private volatile String lastError = "";
    private volatile int currentPort;
    private volatile String currentSecret = "";
    private final AtomicReference<Runnable> settingsReloader = new AtomicReference<>();
    private volatile ScheduledExecutorService watchdogPool;
    private volatile ScheduledFuture<?> watchdogTask;
    private static final int BACKGROUND_TICK_DIVIDER = 4;
    private int backgroundTicks;

    private FGBypassController() {
        AndroidUtilities.runOnUIThread(() -> org.telegram.messenger.NotificationCenter.getGlobalInstance()
                .addObserver(this, org.telegram.messenger.NotificationCenter.proxySettingsChanged), 1);
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == org.telegram.messenger.NotificationCenter.proxySettingsChanged) {
            if (!applyingVpnProxyPolicy && FGBypassConfig.proxyWasOnBeforeVpn) clearVpnProxyIdentity();
            AndroidUtilities.runOnUIThread(this::onProxySelectionChanged, 1);
        }
    }

    private void onProxySelectionChanged() {
        if (!com.th3nekit.finegram.net.bypass.voip.VoipBypassConfig.isDataBypassEnabled()) return;
        if (enforceProxyPause()) return;
        synchronized (lifecycleLock) {
            if (running && !ProxyApplier.isLocalProxyActive(WsBypassCore.LOCAL_PROXY_HOST, currentPort, currentSecret)) {
                retireDataForProxy();
            }
            pausedForProxy = false;
        }
        ensureStarted();
        notifyReloader();
    }

    private boolean enforceProxyPause() {
        if (!ProxyApplier.hasForeignProxy()) return false;
        synchronized (lifecycleLock) {
            if (!pausedForProxy || running || starting.get()) retireDataForProxy();
            pausedForProxy = true;
            lastStartFailed = false;
            lastError = "";
            ensureWatchdogLocked();
            notifyReloader();
        }
        return true;
    }

    private void retireDataForProxy() {
        invalidateStartLocked();
        WsBypassCore.getInstance().stop();
        ProxyApplier.apply(0, false, "", WsBypassCore.LOCAL_PROXY_HOST);
        ProxyApplier.removeLocalFromList(WsBypassCore.LOCAL_PROXY_HOST);
        running = false;
        currentPort = 0;
        currentSecret = "";
    }

    public void setSettingsReloader(Runnable reloader) {
        settingsReloader.set(reloader);
    }

    public void removeSettingsReloader(Runnable reloader) {
        if (reloader != null) {
            settingsReloader.compareAndSet(reloader, null);
        }
    }

    public boolean isRunning() {
        return running;
    }

    public boolean isStarting() {
        return starting.get();
    }

    public String getLastError() {
        return lastError == null ? "" : lastError;
    }

    public boolean blockedByVpn() {
        return com.th3nekit.finegram.net.bypass.voip.VoipBypassConfig
                .isSuspendOnVpnEnabled() && FGVpnDetector.isVpnActive();
    }

    private boolean blockedByVpnFresh() {
        return com.th3nekit.finegram.net.bypass.voip.VoipBypassConfig
                .isSuspendOnVpnEnabled() && FGVpnDetector.isVpnActiveFresh();
    }

    private boolean enforceVpnSuspensionFresh() {
        if (!blockedByVpnFresh()) return false;
        onVpnStateChanged(true);
        return true;
    }

    public void reevaluateForVpnToggle() {
        onVpnStateChanged(FGVpnDetector.isVpnActiveFresh());
    }

    public String getConnectionState() {
        if (!com.th3nekit.finegram.net.bypass.voip.VoipBypassConfig
                .isDataBypassEnabled()) return STATE_OFF;
        if (ProxyApplier.hasForeignProxy()) return STATE_PROXY;
        if (blockedByVpn()) return STATE_VPN;
        if (running) {
            
            try {
                WsBypassCore core = WsBypassCore.getInstance();
                if (!core.isRunning() || !core.isAcceptThreadAlive()) return STATE_FAILED;
                if (!core.hasActiveBridge() || core.getLastBridgeOkAtMs() == 0L) {
                    if (core.hasRouteFailure()) return STATE_FAILED;
                    if (FGBypassConfig.source == FGBypassConfig.SOURCE_RELAY
                            && "unavailable".equals(FGBypassVless.state())
                            && !WsBypassCore.relayFallbackActive()
                            && !WaylineRoute.isFallbackActive()) return STATE_FAILED;
                    return STATE_STARTING;
                }
            } catch (Throwable ignored) {}
            return STATE_RUNNING;
        }
        if (starting.get()) return STATE_STARTING;
        if (lastStartFailed) return STATE_FAILED;
        return STATE_OFF;
    }

    public void ensureStarted() {
        if (!com.th3nekit.finegram.net.bypass.voip.VoipBypassConfig
                .isDataBypassEnabled() || enforceProxyPause() || enforceVpnSuspensionFresh()) return;
        if (running || starting.get()) return;
        startAsync();
    }

    public void scheduleStartupRetries() {
        scheduleStartupRetry(0);
    }

    private static final long[] STARTUP_RETRY_DELAYS = {2_000L, 5_000L, 10_000L, 20_000L, 40_000L};

    private void scheduleStartupRetry(int attempt) {
        if (attempt >= STARTUP_RETRY_DELAYS.length) {
            return;
        }
        org.telegram.messenger.AndroidUtilities.runOnUIThread(() -> {
            if (!com.th3nekit.finegram.net.bypass.voip.VoipBypassConfig.isDataBypassEnabled()) {
                return;
            }
            if (blockedByVpn()) {
                return;
            }
            if (!running && !starting.get()) {
                ensureStarted();
            }
            if (!running) {
                scheduleStartupRetry(attempt + 1);
            }
        }, STARTUP_RETRY_DELAYS[attempt]);
    }

    public void ensureStartedSync() {
        WsBypassCore.dbg("ensureStartedSync: вызван, включён="
                + com.th3nekit.finegram.net.bypass.voip.VoipBypassConfig.isDataBypassEnabled());
        if (!com.th3nekit.finegram.net.bypass.voip.VoipBypassConfig
                .isDataBypassEnabled() || enforceProxyPause() || enforceVpnSuspensionFresh()) return;
        long token = claimStart();
        WsBypassCore.dbg("ensureStartedSync: token=" + token);
        if (token == 0L) return;
        try {
            startSync(token);
        } catch (Throwable t) {
            FileLog.e("FGBypassController.ensureStartedSync", t);
            releaseStart(token);
        }
    }

    public void setEnabled(boolean v) {
        long token = 0L;
        synchronized (lifecycleLock) {
            
            FGBypassConfig.setEnabled(v);
            if (v) {
                if (!enforceProxyPause()) {
                    if (blockedByVpnFresh()) suspendForVpn();
                    else token = claimStartLocked();
                }
            } else {
                stop();
            }
            notifyReloader();
        }
        if (token != 0L) launchStartThread(token);
    }

    public void onVpnStateChanged(boolean vpnActive) {
        applyProxyPolicyForVpn(vpnActive);
        if (com.th3nekit.finegram.net.bypass.voip.VoipBypassConfig.isDataBypassEnabled() && enforceProxyPause()) return;
        boolean suspend = vpnActive && com.th3nekit.finegram.net.bypass.voip.VoipBypassConfig.isSuspendOnVpnEnabled();
        if (suspend) suspendForVpn();
        else resumeAfterVpn();
    }

    private void clearVpnProxyIdentity() {
        FGBypassConfig.setProxyWasOnBeforeVpn(false);
        FGBypassConfig.editor().remove(VPN_FOREIGN_IDENTITY).apply();
    }

    private void applyProxyPolicyForVpn(boolean vpnActive) {
        if (!FGBypassConfig.disableProxyOnVpn) {
            clearVpnProxyIdentity();
            return;
        }
        if (vpnActive && com.th3nekit.finegram.net.bypass.voip.VoipBypassConfig.isDataBypassEnabled()) enforceProxyPause();
        boolean changed = false;
        synchronized (org.telegram.messenger.SharedConfig.getProxyListSync()) {
            try {
                org.telegram.messenger.SharedConfig.ProxyInfo current = org.telegram.messenger.SharedConfig.currentProxy;
                android.content.SharedPreferences settings = org.telegram.messenger.MessagesController.getGlobalMainSettings();
                if (current == null || ProxyApplier.isOwnedProxy(current.settings)) {
                    clearVpnProxyIdentity();
                    return;
                }
                org.telegram.proxy.ProxySettings selected = current.settings;
                if (!selected.equals(org.telegram.proxy.ProxySettings.fromSharedPreferences(settings))) {
                    clearVpnProxyIdentity();
                    return;
                }
                boolean enabled = settings.getBoolean("proxy_enabled", false);
                if (vpnActive) {
                    if (!enabled) return;
                    FGBypassConfig.editor().putString(VPN_FOREIGN_IDENTITY, ProxyApplier.fingerprint(selected)).apply();
                    FGBypassConfig.setProxyWasOnBeforeVpn(true);
                } else {
                    String expected = FGBypassConfig.prefs().getString(VPN_FOREIGN_IDENTITY, "");
                    boolean restore = FGBypassConfig.proxyWasOnBeforeVpn && !enabled
                            && expected.equals(ProxyApplier.fingerprint(selected));
                    clearVpnProxyIdentity();
                    if (!restore) return;
                }
                settings.edit().putBoolean("proxy_enabled", !vpnActive).apply();
                if (org.telegram.messenger.SharedConfig.currentProxy != current || current.settings != selected
                        || !selected.equals(org.telegram.proxy.ProxySettings.fromSharedPreferences(settings))) {
                    clearVpnProxyIdentity();
                    return;
                }
                org.telegram.tgnet.ConnectionsManager.setProxySettings(!vpnActive, selected);
                changed = true;
            } catch (Exception ignored) { clearVpnProxyIdentity(); }
        }
        if (changed) AndroidUtilities.runOnUIThread(() -> {
            applyingVpnProxyPolicy = true;
            try {
                org.telegram.messenger.NotificationCenter.getGlobalInstance().postNotificationName(
                        org.telegram.messenger.NotificationCenter.proxySettingsChanged);
            } finally { applyingVpnProxyPolicy = false; }
        });
    }

    private void suspendForVpn() {
        synchronized (lifecycleLock) {
            
            if (!blockedByVpn()) return;
            invalidateStartLocked();
            cancelWatchdogLocked();
            try { WsBypassCore.getInstance().stop(); } catch (Throwable ignored) {}
            
            try { ProxyApplier.suspendForVpn(WsBypassCore.LOCAL_PROXY_HOST); } catch (Throwable ignored) {}
            try { ProxyApplier.removeLocalFromList(WsBypassCore.LOCAL_PROXY_HOST); } catch (Throwable ignored) {}
            running = false;
            currentPort = 0;
            currentSecret = "";
            notifyReloader();
        }
    }

    private void resumeAfterVpn() {
        long token = 0L;
        synchronized (lifecycleLock) {
            
            if (blockedByVpnFresh()) return;
            try { ProxyApplier.restoreForVpn(); } catch (Throwable ignored) {}
            if (com.th3nekit.finegram.net.bypass.voip.VoipBypassConfig
                    .isDataBypassEnabled()) {
                token = claimStartLocked();
            }
            notifyReloader();
        }
        if (token != 0L) launchStartThread(token);
    }

    public void stop() {
        synchronized (lifecycleLock) {
            invalidateStartLocked();
            cancelWatchdogLocked();
            try {
                WsBypassCore.getInstance().stop();
            } catch (Throwable t) {
                FileLog.e("FGBypassController.stop core error", t);
            }
            try {
                ProxyApplier.apply(0, false, "", WsBypassCore.LOCAL_PROXY_HOST);
            } catch (Throwable t) {
                FileLog.e("FGBypassController.stop proxy error", t);
            }
            try {
                ProxyApplier.removeLocalFromList(WsBypassCore.LOCAL_PROXY_HOST);
            } catch (Throwable ignored) {}
            running = false;
            pausedForProxy = false;
            lastStartFailed = false;
            lastError = "";
            currentPort = 0;
            currentSecret = "";
            notifyReloader();
        }
    }

    public void onAppResume() {
        final boolean dataEnabled = com.th3nekit.finegram.net.bypass.voip.VoipBypassConfig
                .isDataBypassEnabled();
        final boolean suspendOnVpn = com.th3nekit.finegram.net.bypass.voip.VoipBypassConfig
                .isSuspendOnVpnEnabled();
        if (!dataEnabled && !suspendOnVpn) {
            FGVpnDetector.onAppResume();
            return;
        }
        if (!resumeCheckPending.compareAndSet(false, true)) {
            return;
        }
        Utilities.globalQueue.postRunnable(() -> {
            try {
                
                FGVpnDetector.recheckNow();
                if (com.th3nekit.finegram.net.bypass.voip.VoipBypassConfig.isDataBypassEnabled() && enforceProxyPause()) return;
                if (com.th3nekit.finegram.net.bypass.voip.VoipBypassConfig.isDataBypassEnabled()) {
                    WaylineAuth.prefetchAsync();
                }
                WsBypassCore.getInstance().wakeUp();
                WsBypassCore.getInstance().resetResilienceState();
                if (com.th3nekit.finegram.net.bypass.voip.VoipBypassConfig
                        .isDataBypassEnabled() && !enforceVpnSuspensionFresh()
                        && !running && !starting.get()) {
                    startAsync();
                }
            } catch (Throwable ignored) {
            } finally {
                resumeCheckPending.set(false);
                notifyReloader();
            }
        });
    }

    private void startAsync() {
        long token = claimStart();
        if (token == 0L) return;
        launchStartThread(token);
    }

    private long claimStart() {
        synchronized (lifecycleLock) {
            return claimStartLocked();
        }
    }

    private long claimStartLocked() {
        if (enforceProxyPause()) return 0L;
        pausedForProxy = false;
        if (running || activeStartToken != 0L) return 0L;
        long token = ++nextStartToken;
        if (token == 0L) token = ++nextStartToken;
        activeStartToken = token;
        starting.set(true);
        return token;
    }

    private void invalidateStartLocked() {
        activeStartToken = 0L;
        starting.set(false);
    }

    private void releaseStart(long token) {
        synchronized (lifecycleLock) {
            releaseStartLocked(token);
        }
    }

    private void releaseStartLocked(long token) {
        if (activeStartToken != token) return;
        activeStartToken = 0L;
        starting.set(false);
    }

    private void launchStartThread(final long token) {
        notifyReloader();
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                startSync(token);
            }
        }, "wsbypass-start");
        t.setDaemon(true);
        try {
            t.start();
        } catch (Throwable startFailure) {
            synchronized (lifecycleLock) {
                releaseStartLocked(token);
                lastError = String.valueOf(startFailure.getMessage());
                lastStartFailed = true;
                if (com.th3nekit.finegram.net.bypass.voip.VoipBypassConfig
                        .isDataBypassEnabled() && !blockedByVpn()) {
                    ensureWatchdogLocked();
                }
            }
            FileLog.e("FGBypassController start thread failed", startFailure);
            notifyReloader();
        }
    }

    private void startSync(long token) {
        synchronized (lifecycleLock) {
            if (activeStartToken != token) return;
            try {
                
                if (!com.th3nekit.finegram.net.bypass.voip.VoipBypassConfig
                        .isDataBypassEnabled()) {
                    WsBypassCore.dbg("startSync: обход выключен в настройках");
                    return; 
                }
                if (enforceProxyPause()) return;
                if (blockedByVpnFresh()) {
                    WsBypassCore.dbg("startSync: спим под VPN");
                    suspendForVpn();
                    return; 
                }
                int desiredPort = FGBypassConfig.localPort;
                String secret = FGBypassConfig.mtprotoSecret;
                if (secret == null || secret.isEmpty()) {
                    secret = MtprotoHandshake.generateSecretHex();
                    FGBypassConfig.setMtprotoSecret(secret);
                }

                WsBypassCore core = WsBypassCore.getInstance();
                WsBypassCore.dbg("startSync: поднимаю ядро, порт " + desiredPort);
                String err = core.start(desiredPort, secret);
                WsBypassCore.dbg("startSync: ядро ответило " + (err == null || err.isEmpty() ? "ок" : err));
                if (err != null && !err.isEmpty()) {
                    lastError = err;
                    lastStartFailed = true;
                    running = false;
                    ensureWatchdogLocked();
                    return;
                }

                int boundPort = core.getPort();
                currentPort = boundPort;
                currentSecret = core.getSecretHex();
                if (boundPort > 0 && boundPort != desiredPort) {
                    FGBypassConfig.setLocalPort(boundPort);
                }

                boolean proxyApplied;
                try {
                    proxyApplied = ProxyApplier.apply(
                            boundPort, true, currentSecret, WsBypassCore.LOCAL_PROXY_HOST);
                    WsBypassCore.dbg("startSync: прокси прописан = " + proxyApplied
                            + ", порт " + boundPort);
                } catch (Throwable t) {
                    FileLog.e("FGBypassController.startSync proxy apply error", t);
                    lastError = String.valueOf(t.getMessage());
                    lastStartFailed = true;
                    running = false;
                    try { core.stop(); } catch (Throwable ignored) {}
                    currentPort = 0;
                    currentSecret = "";
                    ensureWatchdogLocked();
                    return;
                }
                if (!proxyApplied) {
                    if (enforceProxyPause()) return;
                    if (blockedByVpnFresh()) {
                        
                        lastStartFailed = false;
                        lastError = "";
                        suspendForVpn();
                        return;
                    }
                    lastError = "proxy apply failed";
                    lastStartFailed = true;
                    running = false;
                    try { core.stop(); } catch (Throwable ignored) {}
                    try { ProxyApplier.apply(0, false, "", WsBypassCore.LOCAL_PROXY_HOST); } catch (Throwable ignored) {}
                    try { ProxyApplier.removeLocalFromList(WsBypassCore.LOCAL_PROXY_HOST); } catch (Throwable ignored) {}
                    currentPort = 0;
                    currentSecret = "";
                    ensureWatchdogLocked();
                    return;
                }

                running = true;
                pausedForProxy = false;
                lastStartFailed = false;
                lastError = "";
                try {
                    int account = org.telegram.messenger.UserConfig.selectedAccount;

                    if (com.th3nekit.finegram.net.bypass.voip.VoipBypassConfig.isDataBypassEnabled()) {
                        WaylineAuth.prefetchAsync();
                    }
                    if (com.th3nekit.finegram.net.bypass.voip.VoipBypassConfig.isVoipBypassEnabled()) {
                        com.th3nekit.finegram.net.bypass.voip.VoipRelayAuth.prefetchAsync(account);
                    }
                } catch (Throwable ignored) {}
                ensureWatchdogLocked();
                FileLog.d("FGBypassController: started on 127.0.0.1:" + boundPort);
            } catch (Throwable t) {
                FileLog.e("FGBypassController.startSync error", t);
                if (blockedByVpnFresh()) {
                    lastStartFailed = false;
                    lastError = "";
                    suspendForVpn();
                } else {
                    lastError = String.valueOf(t.getMessage());
                    lastStartFailed = true;
                    running = false;
                    try { WsBypassCore.getInstance().stop(); } catch (Throwable ignored) {}
                    try {
                        ProxyApplier.apply(0, false, "", WsBypassCore.LOCAL_PROXY_HOST);
                    } catch (Throwable ignored) {}
                    try {
                        ProxyApplier.removeLocalFromList(WsBypassCore.LOCAL_PROXY_HOST);
                    } catch (Throwable ignored) {}
                    currentPort = 0;
                    currentSecret = "";
                    ensureWatchdogLocked();
                }
            } finally {
                releaseStartLocked(token);
                notifyReloader();
            }
        }
    }

    private void startWatchdogLocked() {
        cancelWatchdogLocked();
        final long generation = ++watchdogGeneration;
        ScheduledExecutorService pool = Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "wsbypass-watchdog");
                t.setDaemon(true);
                return t;
            }
        });
        watchdogPool = pool;
        try {
            watchdogTask = pool.scheduleAtFixedRate(new Runnable() {
                @Override
                public void run() {
                    try {
                        watchdogTick(generation);
                    } catch (Throwable t) {
                        FileLog.e("FGBypassController watchdog tick error", t);
                    }
                }
            }, WATCHDOG_INTERVAL_SEC, WATCHDOG_INTERVAL_SEC, TimeUnit.SECONDS);
        } catch (Throwable scheduleFailure) {
            watchdogTask = null;
            watchdogPool = null;
            pool.shutdownNow();
            FileLog.e("FGBypassController watchdog start failed", scheduleFailure);
        }
    }

    private void watchdogTick(long generation) {
        synchronized (lifecycleLock) {
            if (generation != watchdogGeneration || watchdogTask == null) return;
            if (org.telegram.messenger.ApplicationLoader.mainInterfacePaused && running && activeStartToken == 0L
                    && WsBypassCore.getInstance().isAcceptThreadAlive()
                    && ++backgroundTicks % BACKGROUND_TICK_DIVIDER != 0) return;
            if (!com.th3nekit.finegram.net.bypass.voip.VoipBypassConfig
                    .isDataBypassEnabled()) return;
            
            if (enforceProxyPause()) return;
            if (blockedByVpnFresh()) {
                suspendForVpn();
                return;
            }
            pausedForProxy = false;
            if (activeStartToken != 0L) return;

            if (!running) {
                FileLog.d("FGBypassController watchdog: enabled but not running, restarting");
                restartCoreLocked();
                return;
            }

            boolean coreAlive;
            try {
                WsBypassCore core = WsBypassCore.getInstance();
                coreAlive = core.isRunning() && core.isAcceptThreadAlive();
            } catch (Throwable t) {
                coreAlive = false;
            }
            if (!coreAlive) {
                FileLog.d("FGBypassController watchdog: core dead while running, restarting");
                restartCoreLocked();
                return;
            }

            int p = currentPort;
            if (p <= 0) return;
            if (!ProxyApplier.isLocalProxyActive(
                    WsBypassCore.LOCAL_PROXY_HOST, p, currentSecret)) {
                retireDataForProxy();
                restartCoreLocked();
            }
        }
    }

    private void restartCoreLocked() {
        if (!com.th3nekit.finegram.net.bypass.voip.VoipBypassConfig
                .isDataBypassEnabled() || activeStartToken != 0L) {
            return;
        }
        if (blockedByVpnFresh()) {
            suspendForVpn();
            return;
        }
        try {
            running = false;
            try { WsBypassCore.getInstance().stop(); } catch (Throwable ignored) {}
            long token = claimStartLocked();
            if (token != 0L) startSync(token);
        } catch (Throwable t) {
            FileLog.e("FGBypassController.restartCore error", t);
        }
    }

    private void cancelWatchdogLocked() {
        watchdogGeneration++;
        ScheduledFuture<?> task = watchdogTask;
        watchdogTask = null;
        if (task != null) task.cancel(false);
        ScheduledExecutorService pool = watchdogPool;
        watchdogPool = null;
        if (pool != null) pool.shutdownNow();
    }

    private void ensureWatchdogLocked() {
        ScheduledFuture<?> task = watchdogTask;
        if (task == null || task.isCancelled() || task.isDone()) {
            startWatchdogLocked();
        }
    }

    private void notifyReloader() {
        final Runnable r = settingsReloader.get();
        if (r == null) return;
        try {
            AndroidUtilities.runOnUIThread(() -> {
                if (settingsReloader.get() == r) {
                    r.run();
                }
            });
        } catch (Throwable ignored) {}
    }
}
