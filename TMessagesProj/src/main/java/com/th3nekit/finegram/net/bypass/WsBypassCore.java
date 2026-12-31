/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.net.bypass;

import org.telegram.messenger.FileLog;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class WsBypassCore {

    public static final String LOCAL_PROXY_HOST = "127.0.0.1";

    private volatile long lastBridgeOkAtMs = 0L;
    private volatile boolean lastRouteFailed;
    public boolean hasRouteFailure() { return lastRouteFailed; }
    public long getLastBridgeOkAtMs() { return lastBridgeOkAtMs; }
    private final Object bridgeStateLock = new Object();
    private int activeBridges;
    private long bridgeGeneration;
    public boolean hasActiveBridge() {
        synchronized (bridgeStateLock) {
            return activeBridges > 0;
        }
    }
    private long getBridgeGeneration() {
        synchronized (bridgeStateLock) {
            return bridgeGeneration;
        }
    }
    private boolean isBridgeGenerationCurrent(long generation) {
        synchronized (bridgeStateLock) {
            return generation == bridgeGeneration;
        }
    }
    private void markBridgeOk(long generation) {
        synchronized (bridgeStateLock) {
            if (generation == bridgeGeneration && activeBridges > 0) {
                lastBridgeOkAtMs = System.currentTimeMillis();
            }
        }
    }
    private boolean markBridgeStarted(long generation) {
        synchronized (bridgeStateLock) {
            if (generation != bridgeGeneration) {
                return false;
            }
            if (activeBridges++ == 0) {
                lastBridgeOkAtMs = 0L;
            }
            return true;
        }
    }
    private void markBridgeStopped(long generation) {
        synchronized (bridgeStateLock) {
            if (generation != bridgeGeneration) {
                return;
            }
            if (activeBridges > 0) {
                activeBridges--;
            }
            if (activeBridges == 0) {
                lastBridgeOkAtMs = 0L;
            }
        }
    }
    private void invalidateBridgeGeneration() {
        synchronized (bridgeStateLock) {
            bridgeGeneration++;
            lastRouteFailed = false;
            activeBridges = 0;
            lastBridgeOkAtMs = 0L;
        }
    }

    static volatile boolean DEBUG = org.telegram.messenger.BuildVars.LOGS_ENABLED;   
    static final java.util.concurrent.atomic.AtomicInteger CONN_SEQ = new java.util.concurrent.atomic.AtomicInteger();

    static void decodeMtproto(int connId, String dir, byte[] plain) {
        if (!DEBUG || plain == null || plain.length < 4) return;
        try {
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < Math.min(40, plain.length); i++) hex.append(String.format("%02x", plain[i] & 0xFF));
            
            long flen = (plain[0] & 0xFFL) | ((plain[1] & 0xFFL) << 8) | ((plain[2] & 0xFFL) << 16) | ((plain[3] & 0xFFL) << 24);
            String interp;
            if (flen == 4 && plain.length >= 8) {
                int err = (plain[4] & 0xFF) | ((plain[5] & 0xFF) << 8) | ((plain[6] & 0xFF) << 16) | ((plain[7] & 0xFF) << 24);
                interp = "TRANSPORT ERROR code=" + err;
            } else if (plain.length >= 28) {
                boolean authZero = true;
                for (int i = 4; i < 12; i++) if (plain[i] != 0) { authZero = false; break; }
                if (authZero) {
                    long cons = (plain[24] & 0xFFL) | ((plain[25] & 0xFFL) << 8) | ((plain[26] & 0xFFL) << 16) | ((plain[27] & 0xFFL) << 24);
                    String name = cons == 0x05162463L ? "resPQ" : cons == 0xd0e8075cL ? "server_DH_params_ok"
                            : cons == 0x79cb045dL ? "server_DH_params_fail" : cons == 0x3bcbf734L ? "dh_gen_ok"
                            : cons == 0xbe7e8ef1L ? "req_pq_multi" : cons == 0xd712e4beL ? "req_DH_params"
                            : cons == 0xf5045f1fL ? "set_client_DH_params" : String.format("0x%08x", cons);
                    interp = "UNENCRYPTED auth msg: " + name + " (flen=" + flen + ")";
                } else {
                    interp = "ENCRYPTED (auth_key set, flen=" + flen + ") — session active";
                }
            } else {
                interp = "flen=" + flen + " short";
            }
            dbg("conn#" + connId + " " + dir + " mtproto: " + interp + " | hex=" + hex);
        } catch (Throwable ignored) {}
    }

    static volatile boolean SPLIT_UP = false;
    static void dbg(String msg) {
        if (!DEBUG) return;
        try { android.util.Log.i("NMWSBYPASS", msg); } catch (Throwable ignored) {}
        try { FileLog.d("wsbypass: " + msg); } catch (Throwable ignored) {}
    }

    private static final double WS_BLACKLIST_TTL_SEC = 420.0;
    private static final long WS_ROUTE_DEADLINE_MS = 9_000L;
    private static final long KEEPALIVE_IDLE_MS = 25_000L;

    private static final long KEEPALIVE_DEAD_MS = 40_000L;
    private static final long STALL_PROBE_MS = 3_500L;
    private static final long FILES_VIA_VLESS_MS = 5 * 60_000L;
    private static volatile long filesViaVlessUntil;
    private static final long STALL_PONG_MS = 2_500L;
    private static final int STALL_PING_WRITE_MS = 5_000;
    private static final long BULK_WINDOW_MS = 1_000L;
    private static final long BULK_BYTES = 32L * 1024L;
    private static final long BULK_HOLD_MS = 8_000L;
    private static final long BULK_HOLD_MAX_MS = 30_000L;
    private static final long SLOW_UPLINK_BYTES_PER_SEC = 16L * 1024L;

    private static final long WS_RELAY_BUDGET_MS = 2_000L;
    private static final long VLESS_BUDGET_MS = 2_800L;
    private static final long VLESS_OWN_BUDGET_MS = 6_000L;
    private static final long RELAY_FALLBACK_MS = 3_500L;
    private static final long RELAY_FRESH_MS = 60_000L;
    private static volatile long relayOkAtMs;

    public static boolean relayFallbackActive() {
        if (WaylineRoute.isFallbackActive()) {
            return true;
        }
        long at = relayOkAtMs;
        return at != 0 && android.os.SystemClock.elapsedRealtime() - at < RELAY_FRESH_MS;
    }
    private static final long WS_TGWS_BUDGET_MS = 4_000L;
    private static final long ROUTE_HEDGE_MS = 900L;
    private static final long RELAY_HOST_MIN_BUDGET_MS = 2_500L;
    private static final long RELAY_BACKOFF_BASE_MS = 5_000L;
    private static final long RELAY_BACKOFF_MAX_MS = 60_000L;

    private static final int SOCK_RCVBUF = 1024 * 1024;
    private static final int SOCK_SNDBUF = 1024 * 1024;
    private static final int RECV_CHUNK = 256 * 1024;
    private static final int UPLOAD_FIRST_FRAME_BYTES = 16 * 1024;
    private static final int FIRST_FRAME_PEEK_MS = 150;
    private static final byte[] NO_DATA = new byte[0];
    private static final int HANDSHAKE_READ_TIMEOUT_MS = 10_000;
    private static final int LISTEN_BACKLOG = 64;

    private static final int MAX_HANDLER_THREADS = 512;

    private static volatile WsBypassCore instance;

    public static WsBypassCore getInstance() {
        WsBypassCore local = instance;
        if (local == null) {
            synchronized (WsBypassCore.class) {
                local = instance;
                if (local == null) {
                    local = new WsBypassCore();
                    instance = local;
                }
            }
        }
        return local;
    }

    private final Object lifecycleLock = new Object();
    private volatile boolean running;
    private volatile int port;
    private volatile ServerSocket listener;
    private volatile Thread acceptThread;
    private volatile ExecutorService handlerPool;
    private volatile byte[] secretBytes = new byte[0];
    private static final int[] TRANSFER_KINDS = {MtprotoHandshake.KIND_DOWNLOAD, MtprotoHandshake.KIND_UPLOAD};
    private volatile String secretHex = "";

    private final Object trackedLock = new Object();
    private final Set<Object> tracked = new HashSet<>();

    public boolean isRunning() {
        return running;
    }

    public int getPort() {
        return port;
    }

    public static boolean ownsProxy(String address, int localPort) {
        WsBypassCore core = getInstance();
        return core.running && localPort != 0 && localPort == core.port && LOCAL_PROXY_HOST.equals(address);
    }

    public void measurePing(int dc, java.util.function.LongConsumer done) {
        new Thread(() -> {
            long rtt = -1;
            try {
                if (FGBypassConfig.tgwsFirst()) {
                    rtt = TgwsRoute.measure(dc);
                } else {
                    rtt = WaylineRoute.measureLocation(FGBypassLocations.selectedId(), 2500);
                }
            } catch (Throwable t) {
                FileLog.e(t);
            }
            done.accept(rtt);
        }, "fg-bypass-ping").start();
    }

    public boolean isAcceptThreadAlive() {
        if (!running) return false;
        if (listener == null) return false;
        Thread at = acceptThread;
        return at != null && at.isAlive();
    }

    public String getSecretHex() {
        return secretHex;
    }

    public synchronized String start(int desiredPort, String secretHexIn) {
        synchronized (lifecycleLock) {
            try {
                stopLocked();
                resetResilienceState();

                String sec = MtprotoHandshake.validSecretHex(secretHexIn);
                if (sec == null || sec.isEmpty()) {
                    sec = MtprotoHandshake.generateSecretHex();
                }
                byte[] secBytes = MtprotoHandshake.toBytes16(sec);
                if (secBytes == null) {
                    return "invalid secret";
                }

                int bindPort = desiredPort;
                if (bindPort <= 0 || bindPort > 65535) {
                    bindPort = 0;
                }

                ServerSocket srv = new ServerSocket();
                try {
                    srv.setReuseAddress(true);
                } catch (Throwable ignored) {}
                try {
                    srv.setReceiveBufferSize(SOCK_RCVBUF);
                } catch (Throwable ignored) {}
                try {
                    srv.bind(new InetSocketAddress(InetAddress.getByName(LOCAL_PROXY_HOST), bindPort), LISTEN_BACKLOG);
                } catch (IOException ex) {
                    
                    if (bindPort != 0) {
                        try { srv.close(); } catch (Throwable ignored) {}
                        srv = new ServerSocket();
                        try { srv.setReuseAddress(true); } catch (Throwable ignored2) {}
                        try { srv.setReceiveBufferSize(SOCK_RCVBUF); } catch (Throwable ignored2) {}
                        try {
                            srv.bind(new InetSocketAddress(InetAddress.getByName(LOCAL_PROXY_HOST), 0), LISTEN_BACKLOG);
                        } catch (IOException ex2) {
                            try { srv.close(); } catch (Throwable ignored2) {}
                            return ex2.getMessage() == null ? "bind failed" : ex2.getMessage();
                        }
                    } else {
                        try { srv.close(); } catch (Throwable ignored) {}
                        return ex.getMessage() == null ? "bind failed" : ex.getMessage();
                    }
                }

                this.listener = srv;
                this.port = srv.getLocalPort();
                this.secretHex = sec;
                this.secretBytes = secBytes;

                ThreadPoolExecutor pool = new ThreadPoolExecutor(
                        0, MAX_HANDLER_THREADS,
                        60L, TimeUnit.SECONDS,
                        new java.util.concurrent.SynchronousQueue<Runnable>(),
                        new ThreadFactory() {
                            @Override
                            public Thread newThread(Runnable r) {
                                Thread t = new Thread(r, "wsbypass-handler");
                                t.setDaemon(true);
                                return t;
                            }
                        },
                        new ThreadPoolExecutor.AbortPolicy());
                this.handlerPool = pool;

                this.running = true;
                final long generation = getBridgeGeneration();
                Thread accept = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        acceptLoop(generation);
                    }
                }, "wsbypass-accept");
                accept.setDaemon(true);
                this.acceptThread = accept;
                accept.start();

                WaylineAuth.prefetchAsync();
                TgwsDomains.refreshOnLaunchAsync();

                FileLog.d("WsBypassCore started on " + LOCAL_PROXY_HOST + ":" + this.port);
                return "";
            } catch (Throwable t) {
                FileLog.e("WsBypassCore.start failed", t);
                try { stopLocked(); } catch (Throwable ignored) {}
                return t.getMessage() == null ? "start failed" : t.getMessage();
            }
        }
    }

    public void stop() {
        synchronized (lifecycleLock) {
            stopLocked();
        }
    }

    public void wakeUp() {
        if (!running) {
            return;
        }
        FGBypassVless.prewarm(true);
        resetResilienceState();
        WaylineAuth.prefetchAsync();
    }

    public void onNetworkChanged() {
        FGBypassVless.stop();
        WaylineH2Mux.closeAll();
        WaylineH3Mux.closeAll();
        TgwsRoute.forgetNetwork();
        if (!running) {
            return;
        }
        FGBypassVless.prewarm(false);
        resetResilienceState();
        WaylineAuth.prefetchAsync();
    }

    public void resetResilienceState() {
        TgwsRoute.clearCooldowns();
        FlowsealH2.clearCircuitBreaker();
        FlowsealWs.clearCircuitBreaker();
        WaylineRoute.clearCooldowns();
        WaylineAuth.resetBackoff();
    }

    private void stopLocked() {
        running = false;
        relayOkAtMs = 0;
        FGBypassVless.stop();
        WaylineH2Mux.closeAll();
        WaylineH3Mux.closeAll();
        invalidateBridgeGeneration();
        ServerSocket s = listener;
        listener = null;
        if (s != null) {
            try { s.close(); } catch (Throwable ignored) {}
        }
        List<Object> retired = detachTracked();

        ExecutorService hp = handlerPool;
        handlerPool = null;
        if (hp != null) hp.shutdownNow();

        Thread at = acceptThread;
        acceptThread = null;
        WsSocketCleanup.close(retired, at);
    }

    private void acceptLoop(long generation) {
        try {
            while (running && isBridgeGenerationCurrent(generation)) {
                ServerSocket srv = listener;
                if (srv == null) break;
                
                try {
                    Socket conn;
                    try {
                        conn = srv.accept();
                    } catch (IOException ex) {
                        if (!running || srv.isClosed()) break;
                        Thread.sleep(50);
                        continue;
                    }
                    try {
                        try { conn.setTcpNoDelay(true); } catch (Throwable ignored) {}
                        try {
                            conn.setReceiveBufferSize(SOCK_RCVBUF);
                            conn.setSendBufferSize(SOCK_SNDBUF);
                        } catch (Throwable ignored) {}
                    } catch (Throwable ignored) {}

                    dbg("accept: tgnet connected to local proxy from " + conn.getRemoteSocketAddress());
                    if (!trackIfGenerationCurrent(conn, generation)) {
                        closeQuietly(conn);
                        continue;
                    }
                    final Socket fc = conn;
                    ExecutorService pool = handlerPool;
                    if (pool == null) {
                        untrack(fc);
                        closeQuietly(fc);
                        break;
                    }
                    try {
                        pool.submit(new Runnable() {
                            @Override
                            public void run() {
                                handleClient(fc, generation);
                            }
                        });
                    } catch (Throwable t) {
                        untrack(fc);
                        closeQuietly(fc);
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                } catch (Throwable iter) {
                    FileLog.e("WsBypassCore.acceptLoop iteration error", iter);
                    
                    try { Thread.sleep(50); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
                }
            }
        } finally {
            
            synchronized (lifecycleLock) {
                if (Thread.currentThread() == acceptThread) {
                    running = false;
                    FileLog.d("WsBypassCore.acceptLoop exited; running cleared");
                }
            }
        }
    }

    private void handleClient(Socket conn, long generation) {
        try {
            if (!isBridgeGenerationCurrent(generation)) {
                return;
            }
            byte[] connectionSecret = secretBytes;
            conn.setSoTimeout(HANDSHAKE_READ_TIMEOUT_MS);
            byte[] initPacket = recvExact(conn, MtprotoHandshake.HANDSHAKE_LEN);
            conn.setSoTimeout(0);
            if (!isBridgeGenerationCurrent(generation)) {
                return;
            }

            MtprotoHandshake.HandshakeResult hr = MtprotoHandshake.tryHandshake(initPacket, connectionSecret);
            for (int i = 0; hr == null && i < TRANSFER_KINDS.length && connectionSecret.length > 0; i++) {
                final byte[] kindSecret = MtprotoHandshake.secretForKind(connectionSecret, TRANSFER_KINDS[i]);
                hr = MtprotoHandshake.tryHandshake(initPacket, kindSecret);
                if (hr != null) {
                    hr = hr.withKind(TRANSFER_KINDS[i]);
                    connectionSecret = kindSecret;
                }
            }
            if (hr == null) { dbg("handshake: FAILED to parse tgnet init (" + initPacket.length + "B) — secret mismatch?"); return; }

            if (!runIfBridgeGenerationCurrent(generation, () -> lastRouteFailed = false)) return;
            int dc = hr.dcId;
            boolean isMedia = hr.isMedia;
            FGBypassConfig.rememberDc(dc);
            dbg("handshake OK: dc=" + dc + " media=" + isMedia + " kind=" + hr.kind
                    + " protoTag=" + org.telegram.messenger.Utilities.bytesToHex(hr.protoTag));
            int relayDcIdx = isMedia ? -dc : dc;
            byte[] relayInit = MtprotoHandshake.generateRelayInit(hr.protoTag, relayDcIdx);
            CryptoCtx ctx = CryptoCtx.build(hr.decPrekeyIv, connectionSecret, relayInit);
            if (ctx == null) return;
            if (!isBridgeGenerationCurrent(generation)) return;

            final int effectiveDc = DomainPool.effectiveDc(dc);
            final int wlDcSigned = isMedia ? -effectiveDc : effectiveDc;
            final int protoKind = protoKindForTag(hr.protoTag);
            final byte[] firstPlain = NO_DATA;
            final int source = FGBypassConfig.source;
            final boolean isMediaTransfer = hr.kind == MtprotoHandshake.KIND_UPLOAD
                    || hr.kind == MtprotoHandshake.KIND_DOWNLOAD;

            if (source == FGBypassConfig.SOURCE_WAYLINE) {
                if (!runWayline(conn, wlDcSigned, relayInit, ctx, protoKind, firstPlain, generation, false)) {
                    runIfBridgeGenerationCurrent(generation, () -> lastRouteFailed = true);
                }
                return;
            }
            if (source == FGBypassConfig.SOURCE_TGWS) {
                if (!runFlowseal(conn, effectiveDc, isMediaTransfer, relayInit, ctx, protoKind, generation)
                        && !runFlowsealH2(conn, effectiveDc, ctx, protoKind, firstPlain, generation, null)) {
                    runIfBridgeGenerationCurrent(generation, () -> lastRouteFailed = true);
                }
                return;
            }
            if (source == FGBypassConfig.SOURCE_MIXED) {
                if (isMediaTransfer) {
                    if (runFlowseal(conn, effectiveDc, true, relayInit, ctx, protoKind, generation)) {
                        return;
                    }
                    if (!isBridgeGenerationCurrent(generation)) {
                        return;
                    }
                    if (!runWayline(conn, wlDcSigned, relayInit, ctx, protoKind, firstPlain, generation, false)) {
                        runIfBridgeGenerationCurrent(generation, () -> lastRouteFailed = true);
                    }
                    return;
                }
                if (runWayline(conn, wlDcSigned, relayInit, ctx, protoKind, firstPlain, generation, false)) {
                    return;
                }
                if (!isBridgeGenerationCurrent(generation)) {
                    return;
                }
                if (!runFlowseal(conn, effectiveDc, false, relayInit, ctx, protoKind, generation)
                        && !runFlowsealH2(conn, effectiveDc, ctx, protoKind, firstPlain, generation, null)) {
                    runIfBridgeGenerationCurrent(generation, () -> lastRouteFailed = true);
                }
                return;
            }

            FGBypassVless.Connection vless = null;
            if (FGBypassVless.onFallback()) {
                FGBypassVless.retryInBackground();
            } else {
                try {
                    long ownDeadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(VLESS_OWN_BUDGET_MS);
                    vless = FGBypassVless.connect(effectiveDc, ownDeadline,
                            () -> !running || !isBridgeGenerationCurrent(generation));
                } catch (Exception ignored) {
                }
            }
            if (vless != null) {
                final FGBypassVless.Connection connection = vless;
                final boolean[] answered = {false};
                final long openedAt = android.os.SystemClock.uptimeMillis();
                try (FGBypassVless.Connection owned = connection) {
                    if (!trackIfGenerationCurrent(connection.socket, generation)) return;
                    if (!markBridgeStarted(generation)) { untrack(connection.socket); return; }
                    try {
                        VlessTcpBridge.run(conn, connection.socket, relayInit, ctx, firstPlain,
                                connection.cancelled, () -> {
                                    answered[0] = true;
                                    markBridgeOk(generation);
                                    FGBypassVless.noteHealthy();
                                });
                    } finally {
                        untrack(connection.socket);
                        markBridgeStopped(generation);
                        if (!answered[0] && running && isBridgeGenerationCurrent(generation)
                                && !connection.cancelled.getAsBoolean()) {
                            FGBypassVless.noteUnanswered(android.os.SystemClock.uptimeMillis() - openedAt);
                        }
                    }
                }
                return;
            }
            if (!isBridgeGenerationCurrent(generation)) {
                return;
            }
            runWayline(conn, wlDcSigned, relayInit, ctx, protoKind, firstPlain, generation, true);
        } catch (Throwable t) {
            
        } finally {
            closeQuietly(conn);
            untrack(conn);
        }
    }

    private static int protoKindForTag(byte[] tag) {
        if (Arrays.equals(tag, MtprotoHandshake.PROTO_TAG_ABRIDGED)) return 1;
        if (Arrays.equals(tag, MtprotoHandshake.PROTO_TAG_SECURE)) return 3;
        return 2;
    }

    private boolean runWayline(final Socket conn, final int dcSigned, final byte[] relayInit,
                               final CryptoCtx ctx, final int protoKind, final byte[] firstPlain,
                               final long generation, final boolean recordRelayFallback) {
        if (!markBridgeStarted(generation)) {
            return false;
        }
        try {
            boolean opened = WaylineRoute.openAndPump(
                    conn,
                    dcSigned,
                    relayInit,
                    ctx,
                    protoKind,
                    firstPlain,
                    () -> !running || !isBridgeGenerationCurrent(generation),
                    () -> {
                        markBridgeOk(generation);
                        if (recordRelayFallback) {
                            relayOkAtMs = android.os.SystemClock.elapsedRealtime();
                        }
                    });
            if (!opened && recordRelayFallback) {
                runIfBridgeGenerationCurrent(generation, () -> lastRouteFailed = true);
            }
            return opened;
        } finally {
            markBridgeStopped(generation);
        }
    }

    private boolean runFlowseal(final Socket conn, final int effectiveDc, final boolean media,
                                final byte[] relayInit, final CryptoCtx ctx, final int protoKind,
                                final long generation) {
        if (!markBridgeStarted(generation)) {
            return false;
        }
        try {
            final java.util.function.BooleanSupplier cancelled =
                    () -> !running || !isBridgeGenerationCurrent(generation);
            final FlowsealWs.Link link = FlowsealWs.open(effectiveDc, media, cancelled);
            if (link == null) {
                return false;
            }
            try {
                FlowsealWs.pump(link, conn, relayInit, ctx, protoKind, cancelled, () -> markBridgeOk(generation));
            } catch (Throwable ignored) {
            } finally {
                link.close();
            }
            return true;
        } finally {
            markBridgeStopped(generation);
        }
    }

    private boolean runFlowsealH2(final Socket conn, final int effectiveDc, final CryptoCtx ctx,
                                  final int protoKind, final byte[] firstPlain, final long generation,
                                  final byte[][] outUnsentPlain) {
        if (!markBridgeStarted(generation)) {
            return false;
        }
        try {
            List<TgwsRoute.Candidate> candidates = TgwsRoute.candidateHosts(effectiveDc);
            WaylineTunnel.SocketSide side = new WaylineTunnel.SocketSide(conn);
            return FlowsealH2.pumpWithCandidates(
                    side,
                    candidates,
                    effectiveDc,
                    ctx,
                    protoKind,
                    firstPlain,
                    () -> !running || !isBridgeGenerationCurrent(generation),
                    () -> markBridgeOk(generation),
                    outUnsentPlain);
        } catch (Throwable t) {
            return false;
        } finally {
            markBridgeStopped(generation);
        }
    }

    private static boolean isLocalNetworkError(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof java.net.UnknownHostException || t instanceof java.net.NoRouteToHostException) {
                return true;
            }
            String message = t.getMessage();
            if (message != null && (message.contains("ENETUNREACH") || message.contains("EHOSTUNREACH")
                    || message.contains("Network is unreachable"))) {
                return true;
            }
            if (t.getCause() == t) {
                break;
            }
        }
        return false;
    }

    private static long nowElapsedMs() {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime());
    }

    private boolean trackIfGenerationCurrent(Object closer, long generation) {
        if (closer == null) return false;
        synchronized (bridgeStateLock) {
            if (generation != bridgeGeneration) return false;
            synchronized (trackedLock) {
                tracked.add(closer);
            }
            return true;
        }
    }

    private boolean runIfBridgeGenerationCurrent(long generation, Runnable action) {
        synchronized (bridgeStateLock) {
            if (generation != bridgeGeneration) return false;
            action.run();
            return true;
        }
    }

    private void untrack(Object closer) {
        if (closer == null) return;
        synchronized (trackedLock) {
            tracked.remove(closer);
        }
    }

    private List<Object> detachTracked() {
        List<Object> snapshot;
        synchronized (trackedLock) {
            snapshot = new ArrayList<>(tracked);
            tracked.clear();
        }
        return snapshot;
    }

    private static byte[] recvExact(Socket conn, int size) throws IOException {
        InputStream in = conn.getInputStream();
        byte[] out = new byte[size];
        int off = 0;
        while (off < size) {
            int r = in.read(out, off, size - off);
            if (r < 0) throw new IOException("unexpected eof");
            off += r;
        }
        return out;
    }

    private static byte[] cipherUpdate(javax.crypto.Cipher cipher, byte[] data) {
        if (cipher == null || data == null || data.length == 0) return new byte[0];
        try {
            byte[] out = cipher.update(data);
            return out == null ? new byte[0] : out;
        } catch (Throwable t) {
            return new byte[0];
        }
    }

    private static byte[] ensureCipherBuffer(javax.crypto.Cipher cipher, int inputLength,
                                             byte[] current) {
        if (cipher == null) {
            return current;
        }
        int required = Math.max(inputLength + 32, cipher.getOutputSize(inputLength));
        return current.length >= required ? current : new byte[required];
    }

    private static int cipherUpdateInto(javax.crypto.Cipher cipher, byte[] input, int inputLength,
                                        byte[] output) throws javax.crypto.ShortBufferException {
        if (cipher == null || input == null || inputLength <= 0) {
            return 0;
        }
        return cipher.update(input, 0, inputLength, output, 0);
    }

    private static void shutdownWrite(Socket s) {
        if (s == null) return;
        try { s.shutdownOutput(); } catch (Throwable ignored) {}
    }

    private static void closeQuietly(Socket s) {
        if (s == null) return;
        try { s.close(); } catch (Throwable ignored) {}
    }

    private static void lowerPriority() {
        try {
            int target = Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - 2);
            Thread.currentThread().setPriority(target);
        } catch (Throwable ignored) {}
    }

    public static boolean isWsBypassPluginFile(File file) {
        if (file == null || !file.exists() || !file.isFile()) return false;
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(file))) {
            String line;
            int lines = 0;
            while ((line = r.readLine()) != null && lines < 30) {
                lines++;
                String trimmed = line.trim();
                if (trimmed.startsWith("__id__")) {
                    int eq = trimmed.indexOf('=');
                    if (eq < 0) continue;
                    String rhs = trimmed.substring(eq + 1).trim();
                    if (rhs.length() < 2) continue;
                    char q = rhs.charAt(0);
                    if (q != '"' && q != '\'') continue;
                    int end = rhs.indexOf(q, 1);
                    if (end < 0) continue;
                    String id = rhs.substring(1, end);
                    return "wsbypass".equals(id);
                }
            }
        } catch (Throwable t) {
            FileLog.e("обход: isWsBypassPluginFile failed", t);
        }
        return false;
    }
}
