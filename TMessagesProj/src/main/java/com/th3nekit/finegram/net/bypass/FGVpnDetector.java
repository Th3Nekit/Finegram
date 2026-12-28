/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.net.bypass;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Looper;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.atomic.AtomicBoolean;

public final class FGVpnDetector {

    private static volatile boolean started;
    private static volatile boolean callbackRegistered;
    private static volatile boolean vpnActive;
    private static final long VPN_LOSS_CONFIRM_DELAY_MS = 1200L;
    private static final Object VPN_LOSS_LOCK = new Object();
    private static volatile Runnable pendingVpnLossCheck;
    private static long vpnLossGeneration;

    private static final String LEAN_PACKAGE = "com.th3web.lean";
    private static final byte[] CAPTURE_PROBE_ADDRESS = {(byte) 192, 0, 2, 1};
    private static final int CAPTURE_PROBE_PORT = 9;
    private static final int CAPTURE_PROBE_TIMEOUT_MS = 400;
    private static final long CAPTURE_RECHECK_ACTIVE_MS = 15_000L;
    private static final long CAPTURE_RECHECK_IDLE_MS = 30_000L;
    private static final long CAPTURE_RECHECK_BACKGROUND_MS = 60_000L;
    private static final AtomicBoolean captureProbeRunning = new AtomicBoolean();
    private static final AtomicBoolean captureTickScheduled = new AtomicBoolean();
    private static volatile boolean captureActive;

    public static boolean isVpnActive() {
        if (callbackRegistered) return vpnActive;
        Boolean probed = probeVpnState();
        if (Boolean.TRUE.equals(probed)) {
            setVpnActive(true);
        } else if (Boolean.FALSE.equals(probed) && vpnActive) {
            
            scheduleVpnLossConfirmation();
        }
        
        return vpnActive;
    }

    private static ConnectivityManager cm() {
        try {
            Context ctx = ApplicationLoader.applicationContext;
            if (ctx == null) return null;
            return (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
        } catch (Throwable t) {
            return null;
        }
    }

    public static boolean probeVpnActive() {
        Boolean state = probeVpnState();
        return state != null ? state : vpnActive;
    }

    public static boolean isVpnActiveFresh() {
        Boolean state = probeVpnState();
        if (state == null) return vpnActive;
        if (state) {
            setVpnActive(true);
            return true;
        }
        if (vpnActive) {
            scheduleVpnLossConfirmation();
            
            return true;
        }
        return false;
    }

    private static boolean looksLikeVpn(NetworkCapabilities caps) {
        return caps != null
                && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                && !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN);
    }

    private static Boolean probeVpnState() {
        try {
            ConnectivityManager cm = cm();
            if (cm == null) return captureActive ? Boolean.TRUE : null;

            final Network active = cm.getActiveNetwork();
            if (active != null) {
                return looksLikeVpn(cm.getNetworkCapabilities(active)) || captureActive;
            }

            for (Network n : cm.getAllNetworks()) {
                if (looksLikeVpn(cm.getNetworkCapabilities(n))) {
                    return Boolean.TRUE;
                }
            }
        } catch (Throwable ignored) {
            return captureActive ? Boolean.TRUE : null;
        }
        return captureActive;
    }

    public static boolean isCaptureActive() {
        return captureActive;
    }

    private static boolean leanInstalled() {
        try {
            Context ctx = ApplicationLoader.applicationContext;
            if (ctx == null) return false;
            ctx.getPackageManager().getPackageInfo(LEAN_PACKAGE, 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean probeCapture() {
        if (!leanInstalled()) return false;
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(InetAddress.getByAddress(CAPTURE_PROBE_ADDRESS), CAPTURE_PROBE_PORT),
                    CAPTURE_PROBE_TIMEOUT_MS);
            return true;
        } catch (Throwable t) {
            return false;
        } finally {
            try {
                socket.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private static void refreshCapture() {
        if (!captureProbeRunning.compareAndSet(false, true)) return;
        try {
            boolean now = probeCapture();
            if (now != captureActive) {
                captureActive = now;
                recheck();
            }
        } finally {
            captureProbeRunning.set(false);
            scheduleCaptureTick();
        }
    }

    private static void refreshCaptureAsync() {
        try {
            Thread thread = new Thread(FGVpnDetector::refreshCapture, "fg-capture-probe");
            thread.setDaemon(true);
            thread.start();
        } catch (Throwable ignored) {
        }
    }

    private static void scheduleCaptureTick() {
        boolean background = ApplicationLoader.mainInterfacePaused;
        if (!captureActive && (background || !leanInstalled())) return;
        if (!captureTickScheduled.compareAndSet(false, true)) return;
        AndroidUtilities.runOnUIThread(() -> {
            captureTickScheduled.set(false);
            if (captureActive || !ApplicationLoader.mainInterfacePaused) {
                refreshCaptureAsync();
            }
        }, background ? CAPTURE_RECHECK_BACKGROUND_MS : captureActive ? CAPTURE_RECHECK_ACTIVE_MS : CAPTURE_RECHECK_IDLE_MS);
    }

    public static void start() {
        if (started) return;
        synchronized (FGVpnDetector.class) {
            if (started) return;
            try {
                ConnectivityManager cm = cm();
                if (cm == null) return;
                
                Boolean initial = probeVpnState();
                if (initial != null) {
                    updateVpnState(initial, 0L, false, false);
                }
                
                NetworkRequest req = new NetworkRequest.Builder()
                        .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                        .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                        .build();
                cm.registerNetworkCallback(req, new ConnectivityManager.NetworkCallback() {
                    @Override public void onAvailable(Network network) {
                        refreshCaptureAsync();
                        recheck();
                    }
                    @Override public void onCapabilitiesChanged(Network network, NetworkCapabilities caps) {
                        if (looksLikeVpn(caps)) {
                            setVpnActive(true);
                        } else {
                            recheck();
                        }
                    }
                    @Override public void onLost(Network network) {
                        refreshCaptureAsync();
                        recheck();
                    }
                });
                callbackRegistered = true;
                started = true;
            } catch (Throwable ignored) {
                
            }
        }
        refreshCaptureAsync();
    }

    public static void onAppResume() {
        if (started) refreshCaptureAsync();
    }

    public static void recheckNow() {
        if (!started) start();
        if (Looper.myLooper() == Looper.getMainLooper()) {
            refreshCaptureAsync();
        } else {
            refreshCapture();
        }
        recheck();
    }

    private static void recheck() {
        try {
            Boolean now = probeVpnState();
            if (now != null) setVpnActive(now);
        } catch (Throwable ignored) {
        }
    }

    private static void setVpnActive(boolean now) {
        if (!now) {
            scheduleVpnLossConfirmation();
            return;
        }
        Runnable pending;
        synchronized (VPN_LOSS_LOCK) {
            vpnLossGeneration++;
            pending = pendingVpnLossCheck;
            pendingVpnLossCheck = null;
        }
        if (pending != null) AndroidUtilities.cancelRunOnUIThread(pending);
        publishVpnState(true);
    }

    private static void scheduleVpnLossConfirmation() {
        final Runnable check;
        final long generation;
        synchronized (VPN_LOSS_LOCK) {
            if (!vpnActive || pendingVpnLossCheck != null) return;
            generation = ++vpnLossGeneration;
            check = () -> {
                synchronized (VPN_LOSS_LOCK) {
                    if (generation != vpnLossGeneration) return;
                    pendingVpnLossCheck = null;
                }
                Boolean confirmed = probeVpnState();
                if (Boolean.TRUE.equals(confirmed)) {
                    setVpnActive(true);
                    return;
                }
                if (Boolean.FALSE.equals(confirmed)) {
                    
                    updateVpnState(false, generation, true, true);
                }
            };
            pendingVpnLossCheck = check;
        }
        AndroidUtilities.runOnUIThread(check, VPN_LOSS_CONFIRM_DELAY_MS);
    }

    private static void publishVpnState(boolean now) {
        updateVpnState(now, 0L, false, true);
    }

    private static boolean updateVpnState(boolean now, long expectedLossGeneration,
                                          boolean requireGeneration, boolean notifyController) {
        return com.th3nekit.finegram.net.bypass.voip.VoipBypassConfig
                .mutateRelayState(() -> {
                    synchronized (VPN_LOSS_LOCK) {
                        if (requireGeneration && expectedLossGeneration != vpnLossGeneration) {
                            return false;
                        }
                        if (now == vpnActive) return false;
                        vpnActive = now;
                        if (notifyController) {
                            
                            AndroidUtilities.runOnUIThread(() ->
                                    FGBypassController.getInstance()
                                            .onVpnStateChanged(vpnActive));
                        }
                        return true;
                    }
                });
    }

    private FGVpnDetector() {}
}
