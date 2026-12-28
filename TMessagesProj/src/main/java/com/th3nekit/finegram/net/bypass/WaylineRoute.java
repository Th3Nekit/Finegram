/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.net.bypass;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

import javax.net.ssl.SSLSocket;

public final class WaylineRoute {

    private static final long COOLDOWN_MS = 8_000L;
    private static final long DIRECT_H2_CONNECT_MS = 2500L;
    private static final long CASCADE_H2_CONNECT_MS = 3500L;
    private static final long OPEN_TIMEOUT_MS = 7000L;
    private static final long IDLE_MS = 100_000L;
    private static final long PING_TIMEOUT_MS = 6000L;
    private static final long PING_INTERVAL_SEC = 18L;

    static final class Endpoint {
        final String location;
        final String sniHost;
        final String path;
        final boolean direct;

        Endpoint(String location, String sniHost, String path, boolean direct) {
            this.location = location;
            this.sniHost = sniHost;
            this.path = path;
            this.direct = direct;
        }

        String key() {
            return sniHost + path;
        }
    }

    private static final List<Endpoint> ENDPOINTS = java.util.Arrays.asList(
            new Endpoint("nl", "led.th3web.com", "/sync/nl", false),
            new Endpoint("nl", "ams.th3web.com", "/sync/v1", true));

    private static volatile ConcurrentHashMap<String, Long> cooldowns = new ConcurrentHashMap<>();
    private static volatile boolean fallbackActive = false;
    private static volatile String activeProtoName = "";
    private static volatile int lastLatencyMs = -1;

    private WaylineRoute() {
    }

    public static void clearCooldowns() {
        cooldowns = new ConcurrentHashMap<>();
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
        ConcurrentHashMap<String, Long> routeCooldowns = cooldowns;
        for (Endpoint ep : ENDPOINTS) {
            if (cancelled != null && cancelled.getAsBoolean()) {
                return false;
            }
            if (inCooldown(routeCooldowns, ep)) {
                continue;
            }
            for (int authPass = 0; authPass < 2; authPass++) {
                String session;
                try {
                    session = WaylineAuth.getSession();
                } catch (IOException e) {
                    WsBypassCore.dbg("Wayline session unavailable: " + e.getClass().getSimpleName());
                    return false;
                }
                if (cancelled != null && cancelled.getAsBoolean()) {
                    return false;
                }
                try {
                    long connTimeout = ep.direct ? DIRECT_H2_CONNECT_MS : CASCADE_H2_CONNECT_MS;
                    long openTimeout = ep.direct ? DIRECT_H2_CONNECT_MS + 1500L : OPEN_TIMEOUT_MS;
                    long t0 = android.os.SystemClock.elapsedRealtime();
                    WaylineH2Mux.Stream h2 = WaylineH2Mux.open(
                            ep.sniHost, ep.sniHost, ep.path, session, dcSigned, relayInit,
                            connTimeout, openTimeout, null);
                    int rtt = (int) Math.max(1L, android.os.SystemClock.elapsedRealtime() - t0);
                    markConnected(routeCooldowns, selected, ep, "h2", rtt);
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
                    if (cancelled != null && cancelled.getAsBoolean()) return false;
                    WsBypassCore.dbg("Wayline HTTP " + ref.code + " at " + ep.sniHost + ep.path);
                    if (authPass == 0 && (ref.code == 401 || ref.code == 403 || ref.code == 404)) {
                        WaylineAuth.invalidate(session);
                        continue;
                    }
                    recordFailure(routeCooldowns, ep);
                    break;
                } catch (IOException e) {
                    if (cancelled != null && cancelled.getAsBoolean()) return false;
                    WsBypassCore.dbg("Wayline " + e.getClass().getSimpleName() + " at " + ep.sniHost + ep.path);
                    recordFailure(routeCooldowns, ep);
                    break;
                }
            }
        }
        return false;
    }

    public static int measureLocation(String locationId, int timeoutMs) {
        long deadline = android.os.SystemClock.elapsedRealtime() + timeoutMs;
        for (Endpoint ep : ENDPOINTS) {
            if (!FGBypassLocations.AUTO.equals(locationId) && !ep.location.equals(locationId)) continue;
            int remaining = (int) (deadline - android.os.SystemClock.elapsedRealtime());
            if (remaining <= 0) break;
            int rtt = probeTls(ep.sniHost, Math.min(remaining, 2000));
            if (rtt > 0) return rtt;
        }
        return -1;
    }

    private static int probeTls(String sniHost, int timeoutMs) {
        long t0 = android.os.SystemClock.elapsedRealtime();
        Socket raw = new Socket();
        SSLSocket ssl = null;
        try {
            raw.setTcpNoDelay(true);
            raw.connect(new InetSocketAddress(sniHost, 443), timeoutMs);
            ssl = WaylineTunnel.secure(raw, sniHost, WaylineTunnel.verifiedFactory(null), true, timeoutMs, true);
            return (int) Math.max(1L, android.os.SystemClock.elapsedRealtime() - t0);
        } catch (Throwable ignored) {
            return -1;
        } finally {
            WaylineTunnel.quiet(ssl);
            WaylineTunnel.quiet(raw);
        }
    }

    private static void markConnected(ConcurrentHashMap<String, Long> routeCooldowns, String selectedLocation,
                                      Endpoint ep, String proto, int rttMs) {
        routeCooldowns.remove(ep.key());
        activeProtoName = proto;
        lastLatencyMs = rttMs;
        fallbackActive = !FGBypassLocations.AUTO.equals(selectedLocation) && !ep.location.equals(selectedLocation);
        FGBypassLocations.markConnected(ep.location);
    }

    private static boolean inCooldown(ConcurrentHashMap<String, Long> routeCooldowns, Endpoint ep) {
        Long until = routeCooldowns.get(ep.key());
        if (until == null) {
            return false;
        }
        if (android.os.SystemClock.elapsedRealtime() >= until) {
            routeCooldowns.remove(ep.key(), until);
            return false;
        }
        return true;
    }

    private static void recordFailure(ConcurrentHashMap<String, Long> routeCooldowns, Endpoint ep) {
        routeCooldowns.put(ep.key(), android.os.SystemClock.elapsedRealtime() + COOLDOWN_MS);
    }
}
