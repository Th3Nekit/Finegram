/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.net.bypass;

import android.os.SystemClock;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

final class FlowsealWs {

    private static final String PATH = "/apiws";
    private static final String[] EDGES = {
            "162.159.140.229", "104.17.40.40", "104.25.10.10", "172.66.40.10", "190.93.246.10",
            "172.64.150.10", "104.20.10.10", "104.24.10.10", "162.159.135.42", "104.18.20.20",
            "188.114.97.7", "172.67.150.20", "104.21.16.10",
    };
    private static final int NEAR_EDGES = 10;
    private static final int MAX_FLYING = 3;
    private static final int MAX_ATTEMPTS = 8;
    private static final long HEAD_START_MS = 600L;
    private static final long OPEN_DEADLINE_MS = 6_500L;
    private static final long TLS_BUDGET_MS = 3_000L;
    private static final long PLAIN_BUDGET_MS = 4_500L;
    private static final long EDGE_REST_MS = 600_000L;
    private static final long MODE_BAN_MS = 600_000L;
    private static final long CIRCUIT_MS = 20_000L;
    private static final long STALL_MS = 8_000L;
    private static final long STALL_MIN_BYTES = 300L;
    private static final int MAX_PACKET = 16 * 1024 * 1024;

    private static final Map<String, Long> restingEdges = new ConcurrentHashMap<>();
    private static final Map<String, Integer> edgeRtt = new ConcurrentHashMap<>();
    private static volatile long tlsClosedUntil;
    private static volatile long plainClosedUntil;
    private static volatile int tlsStalls;
    private static volatile int plainStalls;
    private static volatile long circuitUntil;
    private static volatile int epoch;

    private FlowsealWs() {
    }

    static final class Link {
        final RawWebSocket ws;
        final String base;
        final String edge;
        final boolean tls;
        final int openedIn;

        Link(RawWebSocket ws, String base, String edge, boolean tls, int openedIn) {
            this.ws = ws;
            this.base = base;
            this.edge = edge;
            this.tls = tls;
            this.openedIn = openedIn;
        }

        void close() {
            ws.close();
        }
    }

    private static final class Outcome {
        final Link link;

        Outcome(Link link) {
            this.link = link;
        }
    }

    static void forgetNetwork() {
        epoch++;
        restingEdges.clear();
        edgeRtt.clear();
        tlsClosedUntil = 0L;
        plainClosedUntil = 0L;
        tlsStalls = 0;
        plainStalls = 0;
        circuitUntil = 0L;
    }

    static void clearCircuitBreaker() {
        circuitUntil = 0L;
    }

    private static List<String> edges() {
        final long now = SystemClock.elapsedRealtime();
        final int turn = Math.floorMod(DomainPool.installId().hashCode(), NEAR_EDGES);
        final List<String> order = new ArrayList<>(EDGES.length);
        for (int i = 0; i < EDGES.length; i++) {
            order.add(EDGES[i < NEAR_EDGES ? (turn + i) % NEAR_EDGES : i]);
        }
        final Map<String, Long> rank = new java.util.HashMap<>();
        for (int i = 0; i < order.size(); i++) {
            final String edge = order.get(i);
            final Long rest = restingEdges.get(edge);
            final Integer rtt = edgeRtt.get(edge);
            long value = rtt != null ? rtt / 15 : i < NEAR_EDGES ? 10 : 24;
            if (rest != null && rest > now) {
                value += 100_000L;
            }
            rank.put(edge, value);
        }
        order.sort((a, b) -> Long.compare(rank.get(a), rank.get(b)));
        return order;
    }

    private static boolean[] modes() {
        final long now = SystemClock.elapsedRealtime();
        final boolean tls = tlsClosedUntil <= now;
        final boolean plain = plainClosedUntil <= now;
        if (tls && !plain) {
            return new boolean[]{true};
        }
        if (plain && !tls) {
            return new boolean[]{false};
        }
        return new boolean[]{true, false};
    }

    static Link open(int dc, boolean media, BooleanSupplier cancelled) {
        if (SystemClock.elapsedRealtime() < circuitUntil) {
            return null;
        }
        final List<String> bases = TgwsRoute.buildCandidates(dc);
        if (bases.isEmpty()) {
            return null;
        }
        if (media && bases.size() > 2) {
            bases.add(2, bases.remove(0));
        }
        final int startedEpoch = epoch;
        final List<String> edges = edges();
        final boolean[] modes = modes();
        final long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(OPEN_DEADLINE_MS);
        final LinkedBlockingQueue<Outcome> results = new LinkedBlockingQueue<>();
        final AtomicBoolean over = new AtomicBoolean();
        final AtomicBoolean tlsSilent = new AtomicBoolean();
        final AtomicBoolean plainWon = new AtomicBoolean();
        final BooleanSupplier stopped = () -> over.get() || cancelled != null && cancelled.getAsBoolean();
        int attempt = 0;
        int flying = 0;
        long nextAt = 0L;
        try {
            while (!stopped.getAsBoolean()) {
                final long now = System.nanoTime();
                if (now >= deadline) {
                    break;
                }
                if (attempt < MAX_ATTEMPTS && flying < MAX_FLYING && now - nextAt >= 0L) {
                    final int lap = attempt / modes.length;
                    final int step = attempt % modes.length;
                    final boolean tls = modes[(lap & 1) == 0 ? step : modes.length - 1 - step];
                    final String base = bases.get(lap % bases.size());
                    final String edge = (lap & 1) == 0 ? edges.get(lap / 2 % edges.size()) : null;
                    attempt++;
                    flying++;
                    nextAt = now + TimeUnit.MILLISECONDS.toNanos(HEAD_START_MS);
                    dial(dc, base, edge, tls, deadline, stopped, over, tlsSilent, plainWon, startedEpoch, results);
                    continue;
                }
                if (flying == 0) {
                    break;
                }
                long wait = Math.min(deadline - now, TimeUnit.MILLISECONDS.toNanos(100));
                if (attempt < MAX_ATTEMPTS && flying < MAX_FLYING) {
                    wait = Math.min(wait, Math.max(1L, nextAt - now));
                }
                final Outcome outcome = results.poll(wait, TimeUnit.NANOSECONDS);
                if (outcome == null) {
                    continue;
                }
                flying--;
                if (outcome.link == null) {
                    nextAt = System.nanoTime();
                    continue;
                }
                if (startedEpoch == epoch) {
                    if (outcome.link.tls) {
                        tlsClosedUntil = 0L;
                    } else {
                        plainClosedUntil = 0L;
                        plainWon.set(true);
                        if (tlsSilent.get()) {
                            tlsClosedUntil = SystemClock.elapsedRealtime() + MODE_BAN_MS;
                        }
                    }
                    circuitUntil = 0L;
                }
                TgwsRoute.markPreferred(dc, outcome.link.base);
                return outcome.link;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            over.set(true);
            Outcome late;
            while ((late = results.poll()) != null) {
                if (late.link != null) {
                    late.link.close();
                }
            }
        }
        if (startedEpoch == epoch && attempt > 0 && (cancelled == null || !cancelled.getAsBoolean())) {
            circuitUntil = SystemClock.elapsedRealtime() + CIRCUIT_MS;
        }
        return null;
    }

    private static void dial(int dc, String base, String edge, boolean tls, long deadline, BooleanSupplier stopped,
                             AtomicBoolean over, AtomicBoolean tlsSilent, AtomicBoolean plainWon, int startedEpoch,
                             LinkedBlockingQueue<Outcome> results) {
        final Thread worker = new Thread(() -> {
            final String host = TgwsDomains.hostFor(base, dc);
            Link link = null;
            try {
                final long budget = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(tls ? TLS_BUDGET_MS : PLAIN_BUDGET_MS);
                final long started = SystemClock.elapsedRealtime();
                final RawWebSocket ws = RawWebSocket.connectUntil(edge == null ? host : edge, host, PATH, null,
                        budget - deadline < 0L ? budget : deadline, () -> !stopped.getAsBoolean(), tls);
                link = new Link(ws, base, edge, tls, (int) (SystemClock.elapsedRealtime() - started));
                if (edge != null) {
                    restingEdges.remove(edge);
                    noteRtt(edge, link.openedIn / (tls ? 4 : 3));
                }
            } catch (RawWebSocket.CancelledException ignored) {
            } catch (Throwable error) {
                if (tls && plainWon.get() && startedEpoch == epoch
                        && !(error instanceof RawWebSocket.HandshakeException)) {
                    tlsClosedUntil = SystemClock.elapsedRealtime() + MODE_BAN_MS;
                } else if (startedEpoch == epoch && !stopped.getAsBoolean()) {
                    noteFailure(base, edge, tls, error, tlsSilent);
                }
            }
            if (link != null && over.get()) {
                link.close();
                link = null;
            }
            final Outcome mine = new Outcome(link);
            results.offer(mine);
            if (link != null && over.get() && results.remove(mine)) {
                link.close();
            }
        }, "flowseal-dial");
        worker.setDaemon(true);
        try {
            worker.start();
        } catch (Throwable e) {
            results.offer(new Outcome(null));
        }
    }

    private static void noteRtt(String edge, int ms) {
        final Integer old = edgeRtt.get(edge);
        edgeRtt.put(edge, Math.max(1, old == null ? ms : (old + ms) / 2));
    }

    private static void noteFailure(String base, String edge, boolean tls, Throwable error, AtomicBoolean tlsSilent) {
        final int status = error instanceof RawWebSocket.HandshakeException
                ? ((RawWebSocket.HandshakeException) error).statusCode : 0;
        if (status == 0 && tls) {
            tlsSilent.set(true);
        }
        if (edge != null && (status == 403 || status >= 300 && status < 400 || status == 0 && !tls)) {
            restingEdges.put(edge, SystemClock.elapsedRealtime() + EDGE_REST_MS);
        }
        if (status == 429 || status >= 500 || edge == null && (status != 0 || !tls)) {
            TgwsRoute.recordFailure(base, status);
        }
    }

    private static void noteStall(Link link) {
        TgwsRoute.penalizeStalled(link.base);
        if (link.tls) {
            if (++tlsStalls >= 2) {
                tlsStalls = 0;
                tlsClosedUntil = SystemClock.elapsedRealtime() + 3 * MODE_BAN_MS;
            }
        } else if (++plainStalls >= 4) {
            plainStalls = 0;
            plainClosedUntil = SystemClock.elapsedRealtime() + MODE_BAN_MS / 5;
        }
    }

    static void pump(Link link, Socket client, byte[] relayInit, CryptoCtx ctx, int protoKind,
                     BooleanSupplier cancelled, Runnable onDownlink) throws IOException {
        final RawWebSocket ws = link.ws;
        final AtomicBoolean done = new AtomicBoolean();
        final Object meter = new Object();
        final long[] waiting = {0L, 0L};
        Thread up = null;
        try {
            ws.setIdleTimeout(0);
            ws.send(relayInit);
            up = new Thread(() -> {
                try {
                    final InputStream in = client.getInputStream();
                    final Framer framer = new Framer(protoKind);
                    final byte[] buffer = new byte[64 * 1024];
                    int n;
                    while (!done.get() && (n = in.read(buffer)) > 0) {
                        final byte[] plain = ctx.cltDec.update(buffer, 0, n);
                        if (plain == null || plain.length == 0) {
                            continue;
                        }
                        final List<byte[]> packets = framer.feed(plain);
                        if (packets.isEmpty()) {
                            continue;
                        }
                        long bytes = 0L;
                        for (int i = 0; i < packets.size(); i++) {
                            final byte[] sealed = ctx.tgEnc.update(packets.get(i));
                            packets.set(i, sealed);
                            bytes += sealed.length;
                        }
                        ws.sendBatch(packets);
                        WaylineTunnel.addTaken(bytes);
                        synchronized (meter) {
                            if (waiting[0] == 0L) {
                                waiting[1] = SystemClock.uptimeMillis();
                            }
                            waiting[0] += bytes;
                        }
                    }
                } catch (Throwable ignored) {
                } finally {
                    done.set(true);
                    ws.close();
                }
            }, "flowseal-up");
            up.setDaemon(true);
            up.start();
            final OutputStream out = client.getOutputStream();
            while (!done.get() && !cancelled.getAsBoolean()) {
                final byte[] sealed = ws.recv();
                if (sealed == null) {
                    break;
                }
                if (sealed.length == 0) {
                    continue;
                }
                synchronized (meter) {
                    waiting[0] = 0L;
                }
                final byte[] plain = ctx.tgDec.update(sealed);
                if (plain == null || plain.length == 0) {
                    continue;
                }
                out.write(ctx.cltEnc.update(plain));
                WaylineTunnel.addTaken(plain.length);
                if (onDownlink != null) {
                    onDownlink.run();
                }
            }
        } finally {
            final boolean stalled;
            synchronized (meter) {
                stalled = waiting[0] >= STALL_MIN_BYTES && SystemClock.uptimeMillis() - waiting[1] >= STALL_MS;
            }
            if (stalled && !cancelled.getAsBoolean()) {
                noteStall(link);
            } else if (link.tls) {
                tlsStalls = 0;
            } else {
                plainStalls = 0;
            }
            done.set(true);
            ws.close();
            WaylineTunnel.quiet(client);
            if (up != null) {
                try {
                    up.join(500);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    static int measure(int dc) {
        final Link link = open(DomainPool.effectiveDc(dc), false, null);
        if (link == null) {
            return -1;
        }
        try {
            link.ws.setIdleTimeout(3_000);
            final byte[] init = MtprotoHandshake.generateRelayInit(MtprotoHandshake.PROTO_TAG_INTERMEDIATE, dc);
            final Cipher up = cipher(Arrays.copyOfRange(init, 8, 40), Arrays.copyOfRange(init, 40, 56));
            up.update(new byte[64]);
            final byte[] reversed = new byte[48];
            for (int i = 0; i < reversed.length; i++) {
                reversed[i] = init[55 - i];
            }
            final Cipher down = cipher(Arrays.copyOf(reversed, 32), Arrays.copyOfRange(reversed, 32, 48));
            final byte[] nonce = new byte[16];
            new SecureRandom().nextBytes(nonce);
            final ByteBuffer request = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
            request.putInt(40).putLong(0).putLong((System.currentTimeMillis() / 1000) << 32)
                    .putInt(20).putInt(0xbe7e8ef1).put(nonce);
            link.ws.send(init);
            final long asked = SystemClock.elapsedRealtime();
            link.ws.send(up.update(request.array()));
            byte[] answer = new byte[0];
            int rtt = -1;
            while (answer.length < 44) {
                final byte[] part = link.ws.recv();
                if (part == null) {
                    return -1;
                }
                if (rtt < 0) {
                    rtt = (int) Math.max(1L, SystemClock.elapsedRealtime() - asked);
                }
                final byte[] plain = down.update(part);
                final int had = answer.length;
                answer = Arrays.copyOf(answer, had + plain.length);
                System.arraycopy(plain, 0, answer, had, plain.length);
            }
            if (!Arrays.equals(nonce, Arrays.copyOfRange(answer, 28, 44))) {
                return -1;
            }
            if (link.edge != null) {
                noteRtt(link.edge, rtt);
            }
            return rtt;
        } catch (Throwable e) {
            return -1;
        } finally {
            link.close();
        }
    }

    private static Cipher cipher(byte[] key, byte[] iv) throws Exception {
        final Cipher cipher = Cipher.getInstance("AES/CTR/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
        return cipher;
    }

    static final class Framer {

        private final boolean abridged;
        private byte[] data = new byte[0];
        private int size;

        Framer(int protoKind) {
            abridged = protoKind == 1;
        }

        List<byte[]> feed(byte[] chunk) throws IOException {
            if (data.length - size < chunk.length) {
                data = Arrays.copyOf(data, Math.max(size + chunk.length, Math.min(data.length * 2, MAX_PACKET)));
            }
            System.arraycopy(chunk, 0, data, size, chunk.length);
            size += chunk.length;
            final List<byte[]> packets = new ArrayList<>(2);
            int at = 0;
            int length;
            while ((length = packetLength(at)) > 0 && size - at >= length) {
                packets.add(Arrays.copyOfRange(data, at, at + length));
                at += length;
            }
            if (at > 0) {
                size -= at;
                if (size == 0 && data.length > 256 * 1024) {
                    data = new byte[0];
                } else {
                    System.arraycopy(data, at, data, 0, size);
                }
            }
            return packets;
        }

        private int packetLength(int at) throws IOException {
            final int left = size - at;
            if (left < 1) {
                return 0;
            }
            final int length;
            if (abridged) {
                final int first = data[at] & 0x7F;
                if (first < 0x7F) {
                    return 1 + first * 4;
                }
                if (left < 4) {
                    return 0;
                }
                length = 4 + 4 * (data[at + 1] & 0xFF | (data[at + 2] & 0xFF) << 8 | (data[at + 3] & 0xFF) << 16);
            } else {
                if (left < 4) {
                    return 0;
                }
                length = 4 + (data[at] & 0xFF | (data[at + 1] & 0xFF) << 8 | (data[at + 2] & 0xFF) << 16
                        | (data[at + 3] & 0x7F) << 24);
            }
            if (length < 4 || length > MAX_PACKET) {
                throw new IOException("bad packet length");
            }
            return length;
        }
    }
}
