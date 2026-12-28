/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.net.bypass;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

import javax.crypto.Cipher;

public final class FlowsealH2 {

    private static final int MAX_REPLAY_ATTEMPTS = 2;
    private static final int MAX_PROBE_CANDIDATES = 4;
    private static final long PROBE_CONNECT_TIMEOUT_MS = 3_500L;
    private static final long ROUTE_DEADLINE_MS = 8_000L;
    private static final long CIRCUIT_BREAKER_MS = 45_000L;
    private static final int MAX_PACKET_SIZE = 4 * 1024 * 1024;
    private static final SecureRandom RNG = new SecureRandom();
    private static volatile long circuitOpenUntilMs;

    private FlowsealH2() {
    }

    static void clearCircuitBreaker() {
        circuitOpenUntilMs = 0L;
    }

    static boolean isCircuitOpen() {
        return android.os.SystemClock.elapsedRealtime() < circuitOpenUntilMs;
    }

    private static void openCircuit() {
        circuitOpenUntilMs = android.os.SystemClock.elapsedRealtime() + CIRCUIT_BREAKER_MS;
    }

    public static int probe(String host, long timeoutMs) {
        long t0 = android.os.SystemClock.elapsedRealtime();
        try {
            WaylineH2Mux.PostResponse r = WaylineH2Mux.post(host, host, "/", new byte[0], timeoutMs, timeoutMs, null);
            if (r.status > 0 && r.status < 500 && r.status != 429) {
                return (int) Math.max(1L, android.os.SystemClock.elapsedRealtime() - t0);
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    public static byte[] exchange(String connectHost, String sniHost, byte[] packet,
                                  long timeoutMs, String caBundle) throws IOException {
        IOException last = null;
        for (int attempt = 0; attempt < MAX_REPLAY_ATTEMPTS; attempt++) {
            try {
                WaylineH2Mux.PostResponse resp = WaylineH2Mux.post(
                        connectHost, sniHost, "/api", packet, timeoutMs, timeoutMs, caBundle);
                if (resp.status == 200) {
                    return resp.body != null ? resp.body : new byte[0];
                }
                if (resp.status == 500 || resp.status == 502 || resp.status == 503 || resp.status == 504) {
                    last = new WaylineTunnel.Refused("flowseal h2 HTTP " + resp.status, resp.status);
                    continue;
                }
                throw new WaylineTunnel.Refused("flowseal h2 HTTP " + resp.status, resp.status);
            } catch (IOException e) {
                if (e instanceof WaylineTunnel.Refused && ((WaylineTunnel.Refused) e).code < 500) {
                    throw e;
                }
                last = e;
            }
        }
        throw last != null ? last : new IOException("flowseal h2 exchange failed");
    }

    public static boolean pumpWithCandidates(WaylineTunnel.Side client, List<TgwsRoute.Candidate> candidates,
                                            int dc, CryptoCtx ctx, int protoKind, byte[] firstPlain,
                                            BooleanSupplier cancelled, Runnable onDownlink,
                                            byte[][] outUnsentPlain) {
        if (candidates == null || candidates.isEmpty() || isCircuitOpen()) {
            if (outUnsentPlain != null) {
                outUnsentPlain[0] = firstPlain;
            }
            return false;
        }
        PacketReader reader = new PacketReader(client, ctx.cltDec, protoKind, firstPlain);
        byte[] tmp = new byte[32768];
        byte[] firstPacket;
        try {
            firstPacket = reader.nextPacket(tmp);
        } catch (IOException e) {
            if (outUnsentPlain != null) {
                outUnsentPlain[0] = reader.snapshotAll();
            }
            return false;
        }
        if (firstPacket == null) {
            return true;
        }
        WaylineTunnel.addTaken(firstPacket.length);

        TgwsRoute.Candidate chosen = null;
        byte[] firstReply = null;
        long routeDeadline = android.os.SystemClock.elapsedRealtime() + ROUTE_DEADLINE_MS;
        int attempts = 0;
        for (TgwsRoute.Candidate c : candidates) {
            if (attempts >= MAX_PROBE_CANDIDATES) {
                break;
            }
            if (cancelled != null && cancelled.getAsBoolean()) {
                return false;
            }
            long remaining = routeDeadline - android.os.SystemClock.elapsedRealtime();
            if (remaining < 800L) {
                break;
            }
            attempts++;
            long stepTimeout = Math.min(PROBE_CONNECT_TIMEOUT_MS, remaining);
            try {
                WaylineH2Mux.PostResponse resp = WaylineH2Mux.post(
                        c.host, c.host, "/api", firstPacket, stepTimeout, stepTimeout, null);
                if (resp.status == 200) {
                    firstReply = resp.body != null ? resp.body : new byte[0];
                    circuitOpenUntilMs = 0L;
                    chosen = c;
                    break;
                }
                TgwsRoute.recordFailure(c.base, resp.status);
            } catch (IOException e) {
                int code = e instanceof WaylineTunnel.Refused ? ((WaylineTunnel.Refused) e).code : 0;
                TgwsRoute.recordFailure(c.base, code);
            }
        }
        if (chosen == null) {
            if (attempts >= MAX_PROBE_CANDIDATES || android.os.SystemClock.elapsedRealtime() >= routeDeadline) {
                openCircuit();
            }
            if (outUnsentPlain != null) {
                outUnsentPlain[0] = reader.snapshotAll();
            }
            return false;
        }

        TgwsRoute.markPreferred(dc, chosen.base);
        reader.commit();
        try {
            if (firstReply != null && firstReply.length > 0) {
                byte[] framed = encodeReply(protoKind, firstReply);
                byte[] out = ctx.cltEnc != null ? ctx.cltEnc.update(framed) : framed;
                if (out != null && out.length > 0) {
                    client.write(out, 0, out.length);
                    WaylineTunnel.addTaken(out.length);
                    if (onDownlink != null) {
                        onDownlink.run();
                    }
                }
            } else if (onDownlink != null) {
                onDownlink.run();
            }

            while (cancelled == null || !cancelled.getAsBoolean()) {
                byte[] packet = reader.nextPacket(tmp);
                if (packet == null) {
                    break;
                }
                WaylineTunnel.addTaken(packet.length);
                byte[] reply = exchange(chosen.host, chosen.host, packet, 15_000L, null);
                reader.commit();
                if (reply != null && reply.length > 0) {
                    byte[] framed = encodeReply(protoKind, reply);
                    byte[] out = ctx.cltEnc != null ? ctx.cltEnc.update(framed) : framed;
                    if (out != null && out.length > 0) {
                        client.write(out, 0, out.length);
                        WaylineTunnel.addTaken(out.length);
                    }
                }
            }
        } catch (IOException e) {
            TgwsRoute.penalizeStalled(chosen.base);
        }
        return true;
    }

    public static long pump(WaylineTunnel.Side client, String connectHost, String sniHost,
                            CryptoCtx ctx, int protoKind, byte[] firstPlain,
                            Runnable onDownlink) throws IOException {
        PacketReader reader = new PacketReader(client, ctx.cltDec, protoKind, firstPlain);
        AtomicBoolean downlinkNotified = new AtomicBoolean(false);
        long moved = 0L;
        byte[] tmp = new byte[32768];
        while (true) {
            byte[] packet = reader.nextPacket(tmp);
            if (packet == null) {
                break;
            }
            reader.commit();
            moved += packet.length;
            WaylineTunnel.addTaken(packet.length);
            byte[] reply = exchange(connectHost, sniHost, packet, 15_000L, null);
            if (reply != null && reply.length > 0) {
                byte[] framed = encodeReply(protoKind, reply);
                byte[] out = ctx.cltEnc != null ? ctx.cltEnc.update(framed) : framed;
                if (out != null && out.length > 0) {
                    client.write(out, 0, out.length);
                    moved += out.length;
                    WaylineTunnel.addTaken(out.length);
                    if (onDownlink != null && downlinkNotified.compareAndSet(false, true)) {
                        onDownlink.run();
                    }
                }
            }
        }
        return moved;
    }

    private static final class PacketReader {
        private final WaylineTunnel.Side client;
        private final Cipher dec;
        private final int kind;
        private final ByteArrayOutputStream buf = new ByteArrayOutputStream(8192);
        private byte[] raw = new byte[0];
        private int committedOff = 0;
        private int off = 0;

        PacketReader(WaylineTunnel.Side client, Cipher dec, int kind, byte[] firstPlain) {
            this.client = client;
            this.dec = dec;
            this.kind = kind;
            if (firstPlain != null && firstPlain.length > 0) {
                this.raw = firstPlain;
            }
        }

        void commit() {
            committedOff = off;
        }

        byte[] snapshotAll() {
            int rem = raw.length - committedOff;
            if (rem <= 0) {
                return null;
            }
            return Arrays.copyOfRange(raw, committedOff, raw.length);
        }

        byte[] nextPacket(byte[] ioBuf) throws IOException {
            if (kind == 1) {
                if (!ensureBytes(1, ioBuf)) {
                    return null;
                }
                int b0 = raw[committedOff] & 0x7F;
                int hdrLen = 1;
                int words;
                if (b0 == 0x7F) {
                    if (!ensureBytes(4, ioBuf)) {
                        return null;
                    }
                    final int start = committedOff;
                    words = (raw[start + 1] & 0xFF) | ((raw[start + 2] & 0xFF) << 8) | ((raw[start + 3] & 0xFF) << 16);
                    hdrLen = 4;
                } else {
                    words = b0;
                }
                int bodyLen = words * 4;
                if (bodyLen < 0 || bodyLen > MAX_PACKET_SIZE) {
                    throw new IOException("abridged packet too large: " + bodyLen);
                }
                if (!ensureBytes(hdrLen + bodyLen, ioBuf)) {
                    return null;
                }
                final int start = committedOff;
                off = start + hdrLen + bodyLen;
                return Arrays.copyOfRange(raw, start + hdrLen, off);
            }
            if (!ensureBytes(4, ioBuf)) {
                return null;
            }
            int totalLen = (raw[committedOff] & 0xFF)
                    | ((raw[committedOff + 1] & 0xFF) << 8)
                    | ((raw[committedOff + 2] & 0xFF) << 16)
                    | ((raw[committedOff + 3] & 0x7F) << 24);
            if (totalLen < 0 || totalLen > MAX_PACKET_SIZE) {
                throw new IOException("intermediate packet too large: " + totalLen);
            }
            if (!ensureBytes(4 + totalLen, ioBuf)) {
                return null;
            }
            final int start = committedOff;
            int bodyLen = kind == 3 ? (totalLen & ~3) : totalLen;
            off = start + 4 + totalLen;
            return Arrays.copyOfRange(raw, start + 4, start + 4 + bodyLen);
        }

        private boolean ensureBytes(int need, byte[] ioBuf) throws IOException {
            while (raw.length - committedOff < need) {
                compact();
                int n = client.read(ioBuf);
                if (n <= 0) {
                    return false;
                }
                byte[] slice = (n == ioBuf.length) ? ioBuf : Arrays.copyOf(ioBuf, n);
                byte[] plain = dec != null ? dec.update(slice) : slice;
                if (plain != null && plain.length > 0) {
                    buf.reset();
                    int rem = raw.length - committedOff;
                    if (rem > 0) {
                        buf.write(raw, committedOff, rem);
                    }
                    buf.write(plain);
                    raw = buf.toByteArray();
                    off = off - committedOff;
                    committedOff = 0;
                }
            }
            return true;
        }

        private void compact() {
            if (committedOff == 0) {
                return;
            }
            int rem = raw.length - committedOff;
            if (rem == 0) {
                raw = new byte[0];
                committedOff = 0;
                off = 0;
            } else if (committedOff > 8192) {
                raw = Arrays.copyOfRange(raw, committedOff, raw.length);
                off -= committedOff;
                committedOff = 0;
            }
        }
    }

    private static byte[] encodeReply(int kind, byte[] body) {
        if (kind == 1) {
            int words = body.length / 4;
            byte[] out;
            if (words < 0x7F) {
                out = new byte[1 + body.length];
                out[0] = (byte) words;
                System.arraycopy(body, 0, out, 1, body.length);
            } else {
                out = new byte[4 + body.length];
                out[0] = 0x7F;
                out[1] = (byte) (words & 0xFF);
                out[2] = (byte) ((words >>> 8) & 0xFF);
                out[3] = (byte) ((words >>> 16) & 0xFF);
                System.arraycopy(body, 0, out, 4, body.length);
            }
            return out;
        }
        int pad = kind == 3 ? RNG.nextInt(4) : 0;
        int totalLen = body.length + pad;
        byte[] out = new byte[4 + totalLen];
        out[0] = (byte) (totalLen & 0xFF);
        out[1] = (byte) ((totalLen >>> 8) & 0xFF);
        out[2] = (byte) ((totalLen >>> 16) & 0xFF);
        out[3] = (byte) ((totalLen >>> 24) & 0xFF);
        System.arraycopy(body, 0, out, 4, body.length);
        if (pad > 0) {
            byte[] p = new byte[pad];
            RNG.nextBytes(p);
            System.arraycopy(p, 0, out, 4 + body.length, pad);
        }
        return out;
    }
}
