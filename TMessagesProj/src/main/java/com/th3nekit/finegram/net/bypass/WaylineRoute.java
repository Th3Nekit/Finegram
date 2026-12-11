package com.th3nekit.finegram.net.bypass;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

import javax.net.ssl.SSLSocket;

public final class WaylineRoute {

    private static final long DIRECT_COOLDOWN_MS = 60_000L;
    private static final long CASCADE_COOLDOWN_MS = 30_000L;
    private static final long H3_TIMEOUT_MS = 1800L;
    private static final long DIRECT_H2_CONNECT_MS = 2500L;
    private static final long CASCADE_H2_CONNECT_MS = 6000L;
    private static final long OPEN_TIMEOUT_MS = 7000L;
    private static final long IDLE_MS = 55_000L;
    private static final long PING_TIMEOUT_MS = 6000L;
    private static final long PING_INTERVAL_SEC = 18L;

    static final class Endpoint {
        final String location;
        final String sniHost;
        final String fallbackIp;
        final String path;
        final boolean direct;

        Endpoint(String location, String sniHost, String fallbackIp, String path, boolean direct) {
            this.location = location;
            this.sniHost = sniHost;
            this.fallbackIp = fallbackIp;
            this.path = path;
            this.direct = direct;
        }

        boolean hasFixedAddress() {
            return this == NL_PRIMARY || this == NL_BACKUP;
        }

        String connectHost() {
            return hasFixedAddress() ? fallbackIp : resolveOrFallback(sniHost, fallbackIp);
        }

        String key() {
            return fallbackIp + "|" + sniHost + path;
        }
    }

    private static final Endpoint NL_DIRECT = new Endpoint("nl", "ams.th3web.com", "153.80.240.208", "/sync/v1", true);
    private static final Endpoint NL_CASCADE = new Endpoint("nl", "led.th3web.com", "90.156.169.56", "/sync/nl", false);
    private static final Endpoint NL_PRIMARY = new Endpoint("nl", "hel.th3web.com", "144.31.207.74", "/sync/v1", true);
    private static final Endpoint NL_BACKUP = new Endpoint("nl", "hel.th3web.com", "144.31.54.197", "/sync/v1", true);
    private static final Endpoint FI_DIRECT = new Endpoint("fi", "hel.th3web.com", "109.172.54.219", "/sync/v1", true);
    private static final Endpoint FI_CASCADE = new Endpoint("fi", "led.th3web.com", "90.156.169.56", "/sync/fi", false);

    private static final ConcurrentHashMap<String, Long> COOLDOWNS = new ConcurrentHashMap<>();
    private static volatile boolean fallbackActive = false;
    private static volatile String activeProtoName = "";
    private static volatile int lastLatencyMs = -1;

    private WaylineRoute() {
    }

    public static void clearCooldowns() {
        COOLDOWNS.clear();
        WaylineH3Mux.clearCooldown();
    }

    public static boolean isFallbackActive() {
        return fallbackActive;
    }

    public static String activeProto() {
        return activeProtoName;
    }

    public static int lastLatencyMs() {
        return lastLatencyMs;
    }

    public static boolean openAndPump(Socket client, int dcSigned, byte[] relayInit, CryptoCtx ctx,
                                      int protoKind, byte[] firstPlain, BooleanSupplier cancelled,
                                      Runnable onDownlink) {
        String selected = FGBypassLocations.selectedId();
        List<Endpoint> order = buildOrder(selected);
        for (Endpoint ep : order) {
            if (cancelled != null && cancelled.getAsBoolean()) {
                return false;
            }
            if (inCooldown(ep)) {
                continue;
            }
            boolean triedRefreshedAuth = false;
            for (int authPass = 0; authPass < 2; authPass++) {
                String session;
                try {
                    session = WaylineAuth.getSession(authPass > 0);
                } catch (IOException e) {
                    return false;
                }
                if (cancelled != null && cancelled.getAsBoolean()) {
                    return false;
                }
                try {
                    if (ep.direct && !ep.hasFixedAddress() && WaylineH3Mux.isSupported() && !WaylineH3Mux.inCooldown()) {
                        long t0 = android.os.SystemClock.elapsedRealtime();
                        try {
                            WaylineH3Mux.Stream h3 = WaylineH3Mux.open(
                                    ep.sniHost, ep.path, session, dcSigned, relayInit, H3_TIMEOUT_MS);
                            int rtt = (int) Math.max(1L, android.os.SystemClock.elapsedRealtime() - t0);
                            markConnected(selected, ep, "h3", rtt);
                            try (WaylineTunnel.SocketSide side = new WaylineTunnel.SocketSide(client)) {
                                h3.pump(side, ctx.cltDec, ctx.tgEnc, ctx.tgDec, ctx.cltEnc, protoKind,
                                        IDLE_MS, PING_TIMEOUT_MS, PING_INTERVAL_SEC, true, firstPlain, onDownlink);
                            } catch (IOException closedStream) {
                                return true;
                            } finally {
                                h3.close();
                            }
                            return true;
                        } catch (WaylineTunnel.Refused ref) {
                            throw ref;
                        } catch (IOException ignored) {
                        }
                    }

                    if (cancelled != null && cancelled.getAsBoolean()) {
                        return false;
                    }
                    String connectHost = ep.connectHost();
                    long connTimeout = ep.direct ? DIRECT_H2_CONNECT_MS : CASCADE_H2_CONNECT_MS;
                    long openTimeout = ep.direct ? DIRECT_H2_CONNECT_MS + 1500L : OPEN_TIMEOUT_MS;
                    long t0 = android.os.SystemClock.elapsedRealtime();
                    WaylineH2Mux.Stream h2 = WaylineH2Mux.open(
                            connectHost, ep.sniHost, ep.path, session, dcSigned, relayInit,
                            connTimeout, openTimeout, null);
                    int rtt = (int) Math.max(1L, android.os.SystemClock.elapsedRealtime() - t0);
                    markConnected(selected, ep, "h2", rtt);
                    try (WaylineTunnel.SocketSide side = new WaylineTunnel.SocketSide(client)) {
                        h2.pump(side, ctx.cltDec, ctx.tgEnc, ctx.tgDec, ctx.cltEnc, protoKind,
                                IDLE_MS, PING_TIMEOUT_MS, PING_INTERVAL_SEC, true, firstPlain, onDownlink);
                    } catch (IOException closedStream) {
                        return true;
                    } finally {
                        h2.close();
                    }
                    return true;
                } catch (WaylineTunnel.Refused ref) {
                    if ((ref.code == 401 || ref.code == 404) && !triedRefreshedAuth) {
                        triedRefreshedAuth = true;
                        WaylineAuth.invalidate();
                        continue;
                    }
                    recordFailure(ep);
                    break;
                } catch (Throwable t) {
                    recordFailure(ep);
                    break;
                }
            }
        }
        return false;
    }

    public static int measureLocation(String locationId, int timeoutMs) {
        long deadline = android.os.SystemClock.elapsedRealtime() + timeoutMs;
        for (Endpoint ep : buildOrder(locationId)) {
            if (!FGBypassLocations.AUTO.equals(locationId) && !ep.location.equals(locationId)) continue;
            int remaining = (int) (deadline - android.os.SystemClock.elapsedRealtime());
            if (remaining <= 0) break;
            int rtt = probeTls(ep.sniHost, ep.connectHost(), Math.min(remaining, 2000));
            if (rtt > 0) return rtt;
        }
        return -1;
    }

    private static int probeTls(String sniHost, String ip, int timeoutMs) {
        long t0 = android.os.SystemClock.elapsedRealtime();
        Socket raw = new Socket();
        SSLSocket ssl = null;
        try {
            raw.setTcpNoDelay(true);
            raw.connect(new InetSocketAddress(ip, 443), timeoutMs);
            ssl = WaylineTunnel.secure(raw, sniHost, WaylineTunnel.verifiedFactory(null), true, timeoutMs, true);
            return (int) Math.max(1L, android.os.SystemClock.elapsedRealtime() - t0);
        } catch (Throwable ignored) {
            return -1;
        } finally {
            WaylineTunnel.quiet(ssl);
            WaylineTunnel.quiet(raw);
        }
    }

    private static void markConnected(String selectedLocation, Endpoint ep, String proto, int rttMs) {
        COOLDOWNS.remove(ep.key());
        activeProtoName = proto;
        lastLatencyMs = rttMs;
        fallbackActive = !FGBypassLocations.AUTO.equals(selectedLocation) && !ep.location.equals(selectedLocation);
        FGBypassLocations.markConnected(ep.location);
    }

    private static List<Endpoint> buildOrder(String selected) {
        List<Endpoint> raw = new ArrayList<>(6);
        if ("fi".equals(selected)) {
            raw.add(FI_DIRECT);
            raw.add(FI_CASCADE);
        }
        raw.add(NL_PRIMARY);
        raw.add(NL_BACKUP);
        raw.add(NL_CASCADE);
        raw.add(NL_DIRECT);
        if (!"fi".equals(selected)) {
            raw.add(FI_DIRECT);
            raw.add(FI_CASCADE);
        }
        return raw;
    }

    private static boolean inCooldown(Endpoint ep) {
        Long until = COOLDOWNS.get(ep.key());
        if (until == null) {
            return false;
        }
        if (android.os.SystemClock.elapsedRealtime() >= until) {
            COOLDOWNS.remove(ep.key(), until);
            return false;
        }
        return true;
    }

    private static void recordFailure(Endpoint ep) {
        long cd = ep.direct ? DIRECT_COOLDOWN_MS : CASCADE_COOLDOWN_MS;
        COOLDOWNS.put(ep.key(), android.os.SystemClock.elapsedRealtime() + cd);
    }

    static String resolveOrFallback(String host, String fallbackIp) {
        try {
            InetAddress[] addrs = InetAddress.getAllByName(host);
            if (addrs != null) {
                for (InetAddress a : addrs) {
                    String ip = a.getHostAddress();
                    if (ip != null && !ip.startsWith("198.18.") && !ip.startsWith("198.19.")) {
                        return ip;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return fallbackIp;
    }
}
