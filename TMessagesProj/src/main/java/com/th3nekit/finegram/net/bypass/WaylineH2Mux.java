/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.net.bypass;

import android.os.SystemClock;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import javax.crypto.Cipher;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

public final class WaylineH2Mux {

    public static final int WL_PAD = 0;
    public static final int WL_OPEN = 1;
    public static final int WL_OPEN_OK = 2;
    public static final int WL_DATA = 3;
    public static final int WL_PING = 4;
    public static final int WL_PONG = 5;
    public static final int WL_CLOSE = 6;

    private static final int FRAME_DATA = 0;
    private static final int FRAME_HEADERS = 1;
    private static final int FRAME_RST_STREAM = 3;
    private static final int FRAME_SETTINGS = 4;
    private static final int FRAME_PING = 6;
    private static final int FRAME_GOAWAY = 7;
    private static final int FRAME_WINDOW_UPDATE = 8;
    private static final int FRAME_CONTINUATION = 9;

    private static final int FLAG_END_STREAM = 0x01;
    private static final int FLAG_ACK = 0x01;
    private static final int FLAG_END_HEADERS = 0x04;
    private static final int FLAG_PADDED = 0x08;
    private static final int FLAG_PRIORITY = 0x20;

    private static final int CONN_RECV_WINDOW = 16 * 1024 * 1024;
    private static final int STREAM_RECV_WINDOW = 4 * 1024 * 1024;
    private static final int MAX_POOL_CONNS_PER_KEY = 4;
    private static final long IDLE_POOL_CLOSE_MS = 120_000L;
    private static final byte[] PREFACE = "PRI * HTTP/2.0\r\n\r\nSM\r\n\r\n".getBytes(StandardCharsets.US_ASCII);
    private static final SecureRandom RNG = new SecureRandom();

    private static final class PoolOwner {
        final ConcurrentHashMap<String, List<H2Conn>> connections = new ConcurrentHashMap<>();
        final ConcurrentHashMap<String, Object> dialLocks = new ConcurrentHashMap<>();
    }

    private static final AtomicReference<PoolOwner> POOL = new AtomicReference<>(new PoolOwner());
    private static final Object REAPER_LOCK = new Object();
    private static final long BACKGROUND_PING_MS = 40_000L;
    private static final long REAPER_INTERVAL_MS = 5_000L;
    private static final long REAPER_BACKGROUND_INTERVAL_MS = 30_000L;
    private static Thread reaperThread;

    private WaylineH2Mux() {
    }

    public static final class PostResponse {
        public final int status;
        public final byte[] body;

        public PostResponse(int status, byte[] body) {
            this.status = status;
            this.body = body;
        }
    }

    public static PostResponse post(String connectHost, String sniHost, String path,
                                    byte[] body, long connectTimeoutMs, long ioTimeoutMs,
                                    String caBundle) throws IOException {
        H2Conn conn = acquireConn(connectHost, sniHost, connectTimeoutMs, caBundle);
        H2Stream stream = conn.newStream(path, sniHost, null, "application/octet-stream");
        try {
            stream.sendData(body != null ? body : new byte[0], true);
            long deadline = System.currentTimeMillis() + Math.max(2000L, ioTimeoutMs);
            int status = stream.awaitHeaders(deadline);
            byte[] resp = stream.readAllData(deadline);
            if (status >= 200) {
                conn.touch();
            }
            return new PostResponse(status, resp);
        } catch (IOException e) {
            stream.resetQuiet();
            throw e;
        }
    }

    public static Stream open(String connectHost, String sniHost, String path,
                              String sessionToken, int dcSigned, byte[] obfsInit64,
                              long connectTimeoutMs, long openTimeoutMs, String caBundle) throws IOException {
        if (obfsInit64 == null || obfsInit64.length < 64) {
            throw new IllegalArgumentException("obfsInit64 must be >= 64 bytes");
        }
        H2Conn conn = acquireConn(connectHost, sniHost, connectTimeoutMs, caBundle);
        H2Stream h2 = conn.newStream(path, sniHost, sessionToken, "application/octet-stream");
        try {
            int pad = RNG.nextInt(25);
            byte[] openPayload = new byte[65 + pad];
            openPayload[0] = (byte) dcSigned;
            System.arraycopy(obfsInit64, 0, openPayload, 1, 64);
            if (pad > 0) {
                byte[] rb = new byte[pad];
                RNG.nextBytes(rb);
                System.arraycopy(rb, 0, openPayload, 65, pad);
            }
            h2.sendData(encodeWlFrame(WL_OPEN, openPayload), false);

            long deadline = System.currentTimeMillis() + Math.max(2000L, openTimeoutMs);
            int status = h2.awaitHeaders(deadline);
            if (status != 200) {
                h2.resetQuiet();
                throw new WaylineTunnel.Refused("wayline edge HTTP " + status, status);
            }

            Stream wl = new Stream(conn, h2);
            while (true) {
                long left = deadline - System.currentTimeMillis();
                if (left <= 0L) {
                    wl.close();
                    throw new IOException("WL_OPEN_OK timeout");
                }
                WlFrame f = wl.readWlFrame(left);
                if (f == null) {
                    wl.close();
                    throw new EOFException("stream closed before WL_OPEN_OK");
                }
                if (f.type == WL_PAD) {
                    continue;
                }
                if (f.type == WL_PING) {
                    wl.sendWlFrame(WL_PONG, f.payload);
                    continue;
                }
                if (f.type == WL_OPEN_OK) {
                    conn.touch();
                    return wl;
                }
                if (f.type == WL_CLOSE) {
                    wl.close();
                    throw new EOFException("WL_CLOSE before WL_OPEN_OK");
                }
                wl.close();
                throw new IOException("unexpected frame " + f.type + " before WL_OPEN_OK");
            }
        } catch (IOException e) {
            h2.resetQuiet();
            throw e;
        }
    }

    public static void closeAll() {
        PoolOwner retired = POOL.getAndSet(new PoolOwner());
        List<H2Conn> all = new ArrayList<>();
        for (List<H2Conn> list : retired.connections.values()) {
            synchronized (list) {
                all.addAll(list);
                list.clear();
            }
        }
        retired.connections.clear();
        for (H2Conn c : all) {
            c.closeQuiet();
        }
    }

    private static H2Conn acquireConn(String connectHost, String sniHost,
                                        long connectTimeoutMs, String caBundle) throws IOException {
        String key = connectHost + "|" + sniHost + "|" + (caBundle == null ? "" : caBundle);
        PoolOwner owner = POOL.get();
        List<H2Conn> list = owner.connections.computeIfAbsent(key, k -> new ArrayList<>(4));
        synchronized (list) {
            checkPoolOwner(owner);
            for (int i = list.size() - 1; i >= 0; i--) {
                H2Conn c = list.get(i);
                if (!c.isAlive()) {
                    list.remove(i);
                    c.closeQuiet();
                    continue;
                }
                if (c.hasCapacity()) {
                    c.touch();
                    return c;
                }
            }
        }
        Object lock = owner.dialLocks.computeIfAbsent(key, k -> new Object());
        H2Conn fresh = null;
        boolean accepted = false;
        try {
            synchronized (lock) {
                synchronized (list) {
                    checkPoolOwner(owner);
                    for (int i = list.size() - 1; i >= 0; i--) {
                        H2Conn c = list.get(i);
                        if (!c.isAlive()) {
                            list.remove(i);
                            c.closeQuiet();
                            continue;
                        }
                        if (c.hasCapacity()) {
                            c.touch();
                            return c;
                        }
                    }
                }
                fresh = H2Conn.connect(connectHost, sniHost, connectTimeoutMs, caBundle);
                synchronized (list) {
                    checkPoolOwner(owner);
                    if (!fresh.isAlive()) {
                        throw new IOException("connection already closed");
                    }
                    while (list.size() >= MAX_POOL_CONNS_PER_KEY) {
                        H2Conn drop = list.remove(0);
                        drop.closeQuiet();
                    }
                    list.add(fresh);
                    accepted = true;
                }
                ensureReaper();
                checkPoolOwner(owner);
                return fresh;
            }
        } finally {
            if (fresh != null && !accepted) {
                fresh.closeQuiet();
            }
        }
    }

    private static void checkPoolOwner(PoolOwner owner) throws IOException {
        if (owner != POOL.get()) {
            throw new IOException("connection pool retired");
        }
    }

    private static boolean poolIsEmpty() {
        for (List<H2Conn> list : POOL.get().connections.values()) {
            synchronized (list) {
                if (!list.isEmpty()) {
                    return false;
                }
            }
        }
        return true;
    }

    private static void ensureReaper() {
        synchronized (REAPER_LOCK) {
            if (reaperThread != null) {
                return;
            }
            Thread t = new Thread(() -> {
                while (true) {
                    try {
                        Thread.sleep(org.telegram.messenger.ApplicationLoader.mainInterfacePaused
                                ? REAPER_BACKGROUND_INTERVAL_MS : REAPER_INTERVAL_MS);
                    } catch (InterruptedException e) {
                        synchronized (REAPER_LOCK) {
                            reaperThread = null;
                        }
                        return;
                    }
                    long now = System.currentTimeMillis();
                    for (List<H2Conn> list : POOL.get().connections.values()) {
                        List<H2Conn> dead = null;
                        synchronized (list) {
                            for (int i = list.size() - 1; i >= 0; i--) {
                                H2Conn c = list.get(i);
                                if (!c.isAlive() || (c.activeStreams() == 0 && now - c.lastUsedMs() > IDLE_POOL_CLOSE_MS)) {
                                    list.remove(i);
                                    if (dead == null) {
                                        dead = new ArrayList<>(2);
                                    }
                                    dead.add(c);
                                }
                            }
                        }
                        if (dead != null) {
                            for (H2Conn c : dead) {
                                c.closeQuiet();
                            }
                        }
                    }
                    synchronized (REAPER_LOCK) {
                        if (poolIsEmpty()) {
                            reaperThread = null;
                            return;
                        }
                    }
                }
            }, "wl-h2-reaper");
            t.setDaemon(true);
            reaperThread = t;
            t.start();
        }
    }

    private static byte[] encodeWlFrame(int ftype, byte[] payload) {
        int n = payload == null ? 0 : payload.length;
        byte[] out = new byte[4 + n];
        out[0] = (byte) ftype;
        out[1] = (byte) (n >>> 16);
        out[2] = (byte) (n >>> 8);
        out[3] = (byte) n;
        if (n > 0) {
            System.arraycopy(payload, 0, out, 4, n);
        }
        return out;
    }

    private static final class WlFrame {
        final int type;
        final byte[] payload;

        WlFrame(int type, byte[] payload) {
            this.type = type;
            this.payload = payload;
        }
    }

    public static final class Stream implements WaylineTunnel.Side {
        private final H2Conn conn;
        private final H2Stream h2;
        private final ByteArrayOutputStream readAccum = new ByteArrayOutputStream(8192);
        private byte[] buf = new byte[0];
        private int off = 0;
        private final AtomicBoolean closed = new AtomicBoolean(false);
        private final Object writeLock = new Object();

        Stream(H2Conn conn, H2Stream h2) {
            this.conn = conn;
            this.h2 = h2;
        }

        void sendWlFrame(int ftype, byte[] payload) throws IOException {
            if (closed.get()) {
                throw new EOFException("stream closed");
            }
            byte[] encoded = encodeWlFrame(ftype, payload);
            synchronized (writeLock) {
                h2.sendData(encoded, ftype == WL_CLOSE);
            }
            conn.touch();
        }

        WlFrame readWlFrame(long timeoutMs) throws IOException {
            long deadline = timeoutMs > 0 ? SystemClock.uptimeMillis() + timeoutMs : Long.MAX_VALUE;
            while (buf.length - off < 4) {
                compact();
                long wait = deadline == Long.MAX_VALUE ? 60_000L : Math.max(1L, deadline - SystemClock.uptimeMillis());
                if (deadline != Long.MAX_VALUE && SystemClock.uptimeMillis() >= deadline) {
                    throw new IOException("wl frame header timeout");
                }
                byte[] chunk = h2.pollData(wait);
                if (chunk == null) {
                    if (h2.isEof()) {
                        return null;
                    }
                    continue;
                }
                append(chunk);
            }
            int ftype = buf[off] & 0xFF;
            int n = ((buf[off + 1] & 0xFF) << 16) | ((buf[off + 2] & 0xFF) << 8) | (buf[off + 3] & 0xFF);
            off += 4;
            if (n > 256 * 1024) {
                throw new IOException("wl frame too big: " + n);
            }
            while (buf.length - off < n) {
                compact();
                long wait = deadline == Long.MAX_VALUE ? 60_000L : Math.max(1L, deadline - SystemClock.uptimeMillis());
                if (deadline != Long.MAX_VALUE && SystemClock.uptimeMillis() >= deadline) {
                    throw new IOException("wl frame body timeout");
                }
                byte[] chunk = h2.pollData(wait);
                if (chunk == null) {
                    if (h2.isEof()) {
                        throw new EOFException("eof mid wl frame");
                    }
                    continue;
                }
                append(chunk);
            }
            byte[] payload = n == 0 ? new byte[0] : Arrays.copyOfRange(buf, off, off + n);
            off += n;
            conn.touch();
            return new WlFrame(ftype, payload);
        }

        private void compact() {
            int rem = buf.length - off;
            if (off == 0) {
                return;
            }
            if (rem == 0) {
                buf = new byte[0];
                off = 0;
            } else if (off > 16384) {
                buf = Arrays.copyOfRange(buf, off, buf.length);
                off = 0;
            }
        }

        private void append(byte[] chunk) {
            int rem = buf.length - off;
            byte[] next = new byte[rem + chunk.length];
            if (rem > 0) {
                System.arraycopy(buf, off, next, 0, rem);
            }
            System.arraycopy(chunk, 0, next, rem, chunk.length);
            buf = next;
            off = 0;
        }

        @Override
        public int read(byte[] dst) throws IOException {
            return -1;
        }

        @Override
        public void write(byte[] src, int offset, int len) throws IOException {
            if (len <= 0) {
                return;
            }
            byte[] p = (offset == 0 && len == src.length) ? src : Arrays.copyOfRange(src, offset, offset + len);
            sendWlFrame(WL_DATA, p);
        }

        @Override
        public void shutdown() {
            if (closed.compareAndSet(false, true)) {
                try {
                    h2.sendData(encodeWlFrame(WL_CLOSE, new byte[0]), true);
                } catch (Throwable ignored) {
                }
                h2.resetQuiet();
            }
        }

        @Override
        public void close() {
            shutdown();
        }

        public long pump(WaylineTunnel.Side client, Cipher cltDec, Cipher tgEnc,
                         Cipher tgDec, Cipher cltEnc, int protoKind,
                         long idleMs, long pingMs, long pingIntervalSec,
                         boolean split, byte[] firstPlain, Runnable onDownlink) throws IOException {
            final WaylineTunnel.Splitter splitter = split ? new WaylineTunnel.Splitter(protoKind) : null;
            final AtomicBoolean done = new AtomicBoolean(false);
            final AtomicBoolean pingOk = new AtomicBoolean(true);
            final AtomicBoolean downlinkNotified = new AtomicBoolean(false);
            final long[] upMoved = {0L};
            final long[] downMoved = {0L};
            final java.util.concurrent.atomic.AtomicLong lastHeard =
                    new java.util.concurrent.atomic.AtomicLong(SystemClock.uptimeMillis());
            final IOException[] firstErr = {null};

            Thread up = new Thread(() -> {
                byte[] cbuf = new byte[65536];
                try {
                    if (firstPlain != null && firstPlain.length > 0) {
                        byte[] data = tgEnc != null ? tgEnc.update(firstPlain) : firstPlain;
                        if (data != null && data.length > 0) {
                            sendDataSplit(data, splitter);
                            upMoved[0] += data.length;
                            WaylineTunnel.addTaken(data.length);
                        }
                    }
                    while (!done.get() && !closed.get()) {
                        int n = client.read(cbuf);
                        if (n <= 0) {
                            break;
                        }
                        byte[] raw = (n == cbuf.length) ? cbuf : Arrays.copyOf(cbuf, n);
                        byte[] plain = cltDec != null ? cltDec.update(raw) : raw;
                        byte[] data = (tgEnc != null && plain != null && plain.length > 0) ? tgEnc.update(plain) : plain;
                        if (data != null && data.length > 0) {
                            sendDataSplit(data, splitter);
                            upMoved[0] += data.length;
                            WaylineTunnel.addTaken(data.length);
                        }
                    }
                } catch (Throwable t) {
                    if (!done.get() && firstErr[0] == null) {
                        firstErr[0] = (t instanceof IOException) ? (IOException) t : new IOException(t);
                    }
                } finally {
                    done.set(true);
                    close();
                }
            }, "wl-h2-up");
            up.setDaemon(true);
            up.start();

            Thread pinger = null;
            if (pingIntervalSec > 0) {
                final long intervalMs = Math.max(1500L, pingIntervalSec * 1000L);
                pinger = new Thread(() -> {
                    final long waitLimit = pingMs > 0 ? pingMs : 5000L;
                    while (!done.get() && !closed.get()) {
                        final long sleptBefore = SystemClock.elapsedRealtime() - SystemClock.uptimeMillis();
                        final long pause = org.telegram.messenger.ApplicationLoader.mainInterfacePaused
                                ? Math.max(intervalMs, BACKGROUND_PING_MS) : intervalMs;
                        try {
                            Thread.sleep(pause);
                        } catch (InterruptedException e) {
                            return;
                        }
                        if (done.get() || closed.get()) {
                            return;
                        }
                        final boolean wokeUp = SystemClock.elapsedRealtime() - SystemClock.uptimeMillis()
                                - sleptBefore > intervalMs;
                        final long askedAt = SystemClock.uptimeMillis();
                        try {
                            sendWlFrame(WL_PING, new byte[]{1});
                        } catch (Throwable t) {
                            pingOk.set(false);
                            done.set(true);
                            close();
                            return;
                        }
                        try {
                            Thread.sleep(waitLimit);
                        } catch (InterruptedException e) {
                            return;
                        }
                        if (wokeUp && lastHeard.get() < askedAt
                                || SystemClock.uptimeMillis() - lastHeard.get() > (pause + waitLimit) * 2) {
                            pingOk.set(false);
                            done.set(true);
                            close();
                            return;
                        }
                    }
                }, "wl-h2-ping");
                pinger.setDaemon(true);
                pinger.start();
            }

            try {
                while (!done.get() && !closed.get()) {
                    WlFrame f = readWlFrame(idleMs > 0 ? idleMs : 60_000L);
                    lastHeard.set(SystemClock.uptimeMillis());
                    if (f == null || f.type == WL_CLOSE) {
                        break;
                    }
                    if (f.type == WL_PAD || f.type == WL_PONG) {
                        continue;
                    }
                    if (f.type == WL_PING) {
                        try {
                            sendWlFrame(WL_PONG, f.payload);
                        } catch (IOException ignored) {
                            break;
                        }
                        continue;
                    }
                    if (f.type == WL_DATA && f.payload.length > 0) {
                        byte[] plain = tgDec != null ? tgDec.update(f.payload) : f.payload;
                        byte[] out = (cltEnc != null && plain != null && plain.length > 0) ? cltEnc.update(plain) : plain;
                        if (out != null && out.length > 0) {
                            client.write(out, 0, out.length);
                            downMoved[0] += out.length;
                            WaylineTunnel.addTaken(out.length);
                            if (onDownlink != null && downlinkNotified.compareAndSet(false, true)) {
                                onDownlink.run();
                            }
                        }
                    }
                }
            } catch (IOException e) {
                if (firstErr[0] == null && !done.get()) {
                    firstErr[0] = e;
                }
            } finally {
                done.set(true);
                close();
                client.shutdown();
                if (pinger != null) {
                    pinger.interrupt();
                }
                try {
                    up.join(1500L);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            }
            return upMoved[0] + downMoved[0];
        }

        private void sendDataSplit(byte[] data, WaylineTunnel.Splitter splitter) throws IOException {
            if (splitter == null) {
                sendWlFrame(WL_DATA, data);
                return;
            }
            List<byte[]> parts = splitter.feed(data);
            if (parts == null || parts.isEmpty()) {
                return;
            }
            if (parts.size() == 1) {
                sendWlFrame(WL_DATA, parts.get(0));
                return;
            }
            ByteArrayOutputStream batch = new ByteArrayOutputStream(data.length + parts.size() * 4);
            for (byte[] p : parts) {
                if (p != null && p.length > 0) {
                    batch.write(encodeWlFrame(WL_DATA, p));
                }
            }
            byte[] all = batch.toByteArray();
            if (all.length > 0) {
                synchronized (writeLock) {
                    h2.sendData(all, false);
                }
                conn.touch();
            }
        }
    }

    private static final class H2Conn {
        private final Socket rawSocket;
        private final SSLSocket sslSocket;
        private final InputStream in;
        private final OutputStream out;
        private final Object writeLock = new Object();
        private final Object winLock = new Object();
        private final ConcurrentHashMap<Integer, H2Stream> streams = new ConcurrentHashMap<>();
        private final AtomicInteger nextStreamId = new AtomicInteger(1);
        private final AtomicBoolean closed = new AtomicBoolean(false);
        private volatile long lastUsedMs = System.currentTimeMillis();
        private long connSendWindow = 65535L;
        private int peerInitialStreamWindow = 65535;
        private int peerMaxFrameSize = 16384;
        private int peerMaxConcurrentStreams = 100;
        private int recvWindowConsumed = 0;

        private H2Conn(Socket rawSocket, SSLSocket sslSocket) throws IOException {
            this.rawSocket = rawSocket;
            this.sslSocket = sslSocket;
            this.in = new BufferedInputStream(sslSocket.getInputStream(), 65536);
            this.out = sslSocket.getOutputStream();
        }

        static H2Conn connect(String connectHost, String sniHost, long timeoutMs, String caBundle) throws IOException {
            SSLSocketFactory sf = WaylineTunnel.verifiedFactory(caBundle);
            Socket raw = WaylineTunnel.dial(connectHost, 443, timeoutMs);
            SSLSocket ssl;
            try {
                ssl = (SSLSocket) sf.createSocket(raw, sniHost, 443, true);
                ssl.setSoTimeout((int) Math.max(3000L, Math.min(30000L, timeoutMs)));
                configureAlpn(ssl, sniHost);
                ssl.startHandshake();
                verifyHostname(sniHost, ssl);
                String proto = selectedAlpn(ssl);
                if (proto != null && !proto.isEmpty() && !"h2".equals(proto)) {
                    throw new IOException("alpn not h2: " + proto);
                }
            } catch (IOException e) {
                WaylineTunnel.quiet(raw);
                throw e;
            }
            H2Conn conn = new H2Conn(raw, ssl);
            conn.sendClientPreface();
            Thread reader = new Thread(conn::readLoop, "wl-h2-reader");
            reader.setDaemon(true);
            reader.start();
            return conn;
        }

        private static void configureAlpn(SSLSocket ssl, String sniHost) {
            try {
                SSLParameters params = ssl.getSSLParameters();
                if (sniHost != null && !sniHost.isEmpty()) {
                    try {
                        params.setEndpointIdentificationAlgorithm("HTTPS");
                    } catch (Throwable ignored) {
                    }
                }
                try {
                    Method setApp = SSLParameters.class.getMethod("setApplicationProtocols", String[].class);
                    setApp.invoke(params, (Object) new String[]{"h2"});
                } catch (Throwable ignored) {
                }
                ssl.setSSLParameters(params);
            } catch (Throwable ignored) {
            }
            try {
                Method m = ssl.getClass().getMethod("setAlpnProtocols", byte[].class);
                m.invoke(ssl, (Object) new byte[]{2, 'h', '2'});
            } catch (Throwable ignored) {
            }
        }

        private static void verifyHostname(String sniHost, SSLSocket ssl) throws IOException {
            if (sniHost == null || sniHost.isEmpty() || !WaylineTunnel.android()) {
                return;
            }
            javax.net.ssl.HostnameVerifier hv = javax.net.ssl.HttpsURLConnection.getDefaultHostnameVerifier();
            if (!hv.verify(sniHost, ssl.getSession())) {
                throw new WaylineTunnel.Mismatch(sniHost);
            }
        }

        private static String selectedAlpn(SSLSocket ssl) {
            try {
                Method m = ssl.getClass().getMethod("getApplicationProtocol");
                Object res = m.invoke(ssl);
                if (res instanceof String && !((String) res).isEmpty()) {
                    return (String) res;
                }
            } catch (Throwable ignored) {
            }
            try {
                Method m = ssl.getClass().getMethod("getAlpnSelectedProtocol");
                Object res = m.invoke(ssl);
                if (res instanceof byte[]) {
                    byte[] b = (byte[]) res;
                    return new String(b, StandardCharsets.US_ASCII);
                }
            } catch (Throwable ignored) {
            }
            return null;
        }

        private void sendClientPreface() throws IOException {
            synchronized (writeLock) {
                out.write(PREFACE);
                byte[] settings = new byte[18];
                putInt16(settings, 0, 2);
                putInt32(settings, 2, 0);
                putInt16(settings, 6, 4);
                putInt32(settings, 8, STREAM_RECV_WINDOW);
                putInt16(settings, 12, 5);
                putInt32(settings, 14, 65536);
                writeFrameLocked(FRAME_SETTINGS, 0, 0, settings, 0, settings.length);

                int delta = CONN_RECV_WINDOW - 65535;
                byte[] wu = new byte[4];
                putInt32(wu, 0, delta);
                writeFrameLocked(FRAME_WINDOW_UPDATE, 0, 0, wu, 0, 4);
                out.flush();
            }
            sslSocket.setSoTimeout(0);
        }

        boolean isAlive() {
            return !closed.get() && !sslSocket.isClosed() && !rawSocket.isClosed();
        }

        boolean hasCapacity() {
            return streams.size() < Math.max(8, peerMaxConcurrentStreams - 4);
        }

        int activeStreams() {
            return streams.size();
        }

        long lastUsedMs() {
            return lastUsedMs;
        }

        void touch() {
            lastUsedMs = System.currentTimeMillis();
        }

        H2Stream newStream(String path, String authority, String sessionToken, String contentType) throws IOException {
            byte[] hpack = encodePostHeaders(path, authority, sessionToken, contentType);
            IOException writeFailure;
            boolean retire;
            synchronized (writeLock) {
                if (!isAlive()) {
                    throw new IOException("h2 connection closed");
                }
                int sid = nextStreamId.getAndAdd(2);
                H2Stream st = new H2Stream(this, sid, peerInitialStreamWindow);
                streams.put(sid, st);
                try {
                    int maxFrag = Math.max(1024, peerMaxFrameSize);
                    if (hpack.length <= maxFrag) {
                        writeFrameLocked(FRAME_HEADERS, FLAG_END_HEADERS, sid, hpack, 0, hpack.length);
                    } else {
                        int off = 0;
                        boolean first = true;
                        while (off < hpack.length) {
                            int n = Math.min(maxFrag, hpack.length - off);
                            boolean last = off + n >= hpack.length;
                            int flags = last ? FLAG_END_HEADERS : 0;
                            writeFrameLocked(first ? FRAME_HEADERS : FRAME_CONTINUATION, flags, sid, hpack, off, n);
                            off += n;
                            first = false;
                        }
                    }
                    out.flush();
                    touch();
                    return st;
                } catch (IOException e) {
                    retire = closed.compareAndSet(false, true);
                    streams.remove(sid);
                    writeFailure = e;
                }
            }
            if (retire) {
                closeOwnedResources();
            }
            throw writeFailure;
        }

        private static byte[] encodePostHeaders(String path, String authority, String sessionToken, String contentType) {
            ByteArrayOutputStream b = new ByteArrayOutputStream(256);
            b.write(0x83);
            b.write(0x87);
            writeLiteralIdx(b, 4, path == null || path.isEmpty() ? "/" : path);
            if (authority != null && !authority.isEmpty()) {
                writeLiteralIdx(b, 1, authority);
            }
            if (contentType != null && !contentType.isEmpty()) {
                writeLiteralName(b, "content-type", contentType);
            }
            if (sessionToken != null && !sessionToken.isEmpty()) {
                writeLiteralName(b, "x-session", sessionToken);
            }
            return b.toByteArray();
        }

        private static void writeLiteralIdx(ByteArrayOutputStream b, int nameIdx, String val) {
            b.write(nameIdx & 0x0F);
            writeHpackStr(b, val.getBytes(StandardCharsets.UTF_8));
        }

        private static void writeLiteralName(ByteArrayOutputStream b, String name, String val) {
            b.write(0x00);
            writeHpackStr(b, name.getBytes(StandardCharsets.US_ASCII));
            writeHpackStr(b, val.getBytes(StandardCharsets.UTF_8));
        }

        private static void writeHpackStr(ByteArrayOutputStream b, byte[] bytes) {
            int len = bytes.length;
            if (len < 127) {
                b.write(len);
            } else {
                b.write(127);
                int v = len - 127;
                while (v >= 128) {
                    b.write((v & 0x7F) | 0x80);
                    v >>>= 7;
                }
                b.write(v);
            }
            b.write(bytes, 0, len);
        }

        void writeStreamData(H2Stream st, byte[] data, int off, int len, boolean endStream) throws IOException {
            int pos = off;
            int end = off + len;
            do {
                int chunk = 0;
                if (pos < end) {
                    long waitUntil = System.currentTimeMillis() + 30_000L;
                    synchronized (winLock) {
                        while (!closed.get() && !st.isReset() && (connSendWindow <= 0L || st.sendWindow <= 0L)) {
                            long left = waitUntil - System.currentTimeMillis();
                            if (left <= 0L) {
                                throw new IOException("h2 send window timeout");
                            }
                            try {
                                winLock.wait(Math.min(500L, left));
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                                throw new IOException("interrupted");
                            }
                        }
                        if (closed.get() || st.isReset()) {
                            throw new EOFException("stream closed during window wait");
                        }
                        long allow = Math.min(connSendWindow, st.sendWindow);
                        chunk = (int) Math.min(Math.min(allow, peerMaxFrameSize), end - pos);
                        connSendWindow -= chunk;
                        st.sendWindow -= chunk;
                    }
                }
                boolean isLast = (pos + chunk >= end);
                int flags = (endStream && isLast) ? FLAG_END_STREAM : 0;
                synchronized (writeLock) {
                    if (closed.get() || st.isReset()) {
                        throw new EOFException("stream closed");
                    }
                    writeFrameLocked(FRAME_DATA, flags, st.id, data, pos, chunk);
                    out.flush();
                }
                pos += chunk;
            } while (pos < end);
        }

        void sendRst(int streamId, int errCode) {
            streams.remove(streamId);
            if (closed.get()) {
                return;
            }
            byte[] p = new byte[4];
            putInt32(p, 0, errCode);
            try {
                synchronized (writeLock) {
                    writeFrameLocked(FRAME_RST_STREAM, 0, streamId, p, 0, 4);
                    out.flush();
                }
            } catch (Throwable ignored) {
            }
        }

        void maybeAckRecvWindow(int streamId, H2Stream st, int len) {
            if (len <= 0 || closed.get()) {
                return;
            }
            int connDelta = 0;
            int streamDelta = 0;
            synchronized (winLock) {
                recvWindowConsumed += len;
                if (recvWindowConsumed >= CONN_RECV_WINDOW / 2) {
                    connDelta = recvWindowConsumed;
                    recvWindowConsumed = 0;
                }
                if (st != null && !st.isEof()) {
                    st.recvConsumed += len;
                    if (st.recvConsumed >= STREAM_RECV_WINDOW / 2) {
                        streamDelta = st.recvConsumed;
                        st.recvConsumed = 0;
                    }
                }
            }
            if (connDelta == 0 && streamDelta == 0) {
                return;
            }
            try {
                synchronized (writeLock) {
                    if (closed.get()) {
                        return;
                    }
                    if (connDelta > 0) {
                        byte[] p = new byte[4];
                        putInt32(p, 0, connDelta);
                        writeFrameLocked(FRAME_WINDOW_UPDATE, 0, 0, p, 0, 4);
                    }
                    if (streamDelta > 0) {
                        byte[] p = new byte[4];
                        putInt32(p, 0, streamDelta);
                        writeFrameLocked(FRAME_WINDOW_UPDATE, 0, streamId, p, 0, 4);
                    }
                    out.flush();
                }
            } catch (Throwable ignored) {
            }
        }

        private void writeFrameLocked(int type, int flags, int streamId, byte[] payload, int off, int len) throws IOException {
            byte[] h = new byte[9];
            h[0] = (byte) (len >>> 16);
            h[1] = (byte) (len >>> 8);
            h[2] = (byte) len;
            h[3] = (byte) type;
            h[4] = (byte) flags;
            h[5] = (byte) ((streamId >>> 24) & 0x7F);
            h[6] = (byte) (streamId >>> 16);
            h[7] = (byte) (streamId >>> 8);
            h[8] = (byte) streamId;
            out.write(h);
            if (len > 0) {
                out.write(payload, off, len);
            }
        }

        private void readLoop() {
            int hdrStreamId = 0;
            boolean hdrEndStream = false;
            ByteArrayOutputStream hdrBlock = null;
            try {
                byte[] fh = new byte[9];
                while (!closed.get()) {
                    if (!readFullyNoThrow(in, fh, 9)) {
                        break;
                    }
                    int len = ((fh[0] & 0xFF) << 16) | ((fh[1] & 0xFF) << 8) | (fh[2] & 0xFF);
                    int type = fh[3] & 0xFF;
                    int flags = fh[4] & 0xFF;
                    int sid = ((fh[5] & 0x7F) << 24) | ((fh[6] & 0xFF) << 16) | ((fh[7] & 0xFF) << 8) | (fh[8] & 0xFF);
                    if (len > 1024 * 1024) {
                        break;
                    }
                    byte[] payload = len == 0 ? new byte[0] : WaylineTunnel.readExact(in, len);
                    touch();

                    if (type == FRAME_DATA) {
                        int dataOff = 0;
                        int dataLen = len;
                        if ((flags & FLAG_PADDED) != 0 && len > 0) {
                            int padLen = payload[0] & 0xFF;
                            dataOff = 1;
                            dataLen = Math.max(0, len - 1 - padLen);
                        }
                        H2Stream st = streams.get(sid);
                        if (st != null && dataLen > 0) {
                            st.pushData(Arrays.copyOfRange(payload, dataOff, dataOff + dataLen));
                        }
                        maybeAckRecvWindow(sid, st, len);
                        if ((flags & FLAG_END_STREAM) != 0 && st != null) {
                            st.markEof();
                            streams.remove(sid);
                        }
                    } else if (type == FRAME_HEADERS) {
                        int off = 0;
                        int end = len;
                        if ((flags & FLAG_PADDED) != 0 && end > 0) {
                            int padLen = payload[0] & 0xFF;
                            off = 1;
                            end = Math.max(1, end - padLen);
                        }
                        if ((flags & FLAG_PRIORITY) != 0) {
                            off += 5;
                        }
                        hdrStreamId = sid;
                        hdrEndStream = (flags & FLAG_END_STREAM) != 0;
                        if ((flags & FLAG_END_HEADERS) != 0) {
                            deliverHeaders(sid, payload, off, Math.max(0, end - off), hdrEndStream);
                            hdrBlock = null;
                        } else {
                            hdrBlock = new ByteArrayOutputStream(256);
                            if (end > off) {
                                hdrBlock.write(payload, off, end - off);
                            }
                        }
                    } else if (type == FRAME_CONTINUATION) {
                        if (hdrBlock != null && sid == hdrStreamId) {
                            hdrBlock.write(payload);
                            if ((flags & FLAG_END_HEADERS) != 0) {
                                byte[] full = hdrBlock.toByteArray();
                                hdrBlock = null;
                                deliverHeaders(sid, full, 0, full.length, hdrEndStream);
                            }
                        }
                    } else if (type == FRAME_SETTINGS) {
                        if ((flags & FLAG_ACK) == 0) {
                            applyPeerSettings(payload);
                            synchronized (writeLock) {
                                writeFrameLocked(FRAME_SETTINGS, FLAG_ACK, 0, new byte[0], 0, 0);
                                out.flush();
                            }
                        }
                    } else if (type == FRAME_PING) {
                        if ((flags & FLAG_ACK) == 0 && payload.length == 8) {
                            synchronized (writeLock) {
                                writeFrameLocked(FRAME_PING, FLAG_ACK, 0, payload, 0, 8);
                                out.flush();
                            }
                        }
                    } else if (type == FRAME_WINDOW_UPDATE && payload.length >= 4) {
                        int inc = ((payload[0] & 0x7F) << 24) | ((payload[1] & 0xFF) << 16) | ((payload[2] & 0xFF) << 8) | (payload[3] & 0xFF);
                        if (inc > 0) {
                            synchronized (winLock) {
                                if (sid == 0) {
                                    connSendWindow += inc;
                                } else {
                                    H2Stream st = streams.get(sid);
                                    if (st != null) {
                                        st.sendWindow += inc;
                                    }
                                }
                                winLock.notifyAll();
                            }
                        }
                    } else if (type == FRAME_RST_STREAM) {
                        H2Stream st = streams.remove(sid);
                        if (st != null) {
                            st.markReset();
                        }
                        synchronized (winLock) {
                            winLock.notifyAll();
                        }
                    } else if (type == FRAME_GOAWAY) {
                        break;
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                closeQuiet();
            }
        }

        private void applyPeerSettings(byte[] p) {
            for (int i = 0; i + 6 <= p.length; i += 6) {
                int id = ((p[i] & 0xFF) << 8) | (p[i + 1] & 0xFF);
                int val = ((p[i + 2] & 0xFF) << 24) | ((p[i + 3] & 0xFF) << 16)
                        | ((p[i + 4] & 0xFF) << 8) | (p[i + 5] & 0xFF);
                if (id == 3 && val > 0) {
                    peerMaxConcurrentStreams = val;
                } else if (id == 4 && val >= 0) {
                    int diff = val - peerInitialStreamWindow;
                    peerInitialStreamWindow = val;
                    synchronized (winLock) {
                        for (H2Stream st : streams.values()) {
                            st.sendWindow += diff;
                        }
                        winLock.notifyAll();
                    }
                } else if (id == 5 && val >= 16384 && val <= 16777215) {
                    peerMaxFrameSize = val;
                }
            }
        }

        private void deliverHeaders(int sid, byte[] block, int off, int len, boolean endStream) {
            int status = parseHpackStatus(block, off, len);
            H2Stream st = streams.get(sid);
            if (st != null) {
                st.setStatus(status);
                if (endStream) {
                    st.markEof();
                    streams.remove(sid);
                }
            }
        }

        void closeQuiet() {
            if (closed.compareAndSet(false, true)) {
                closeOwnedResources();
            }
        }

        private void closeOwnedResources() {
            for (H2Stream st : streams.values()) {
                st.markReset();
            }
            streams.clear();
            synchronized (winLock) {
                winLock.notifyAll();
            }
            WaylineTunnel.quiet(rawSocket);
            WaylineTunnel.quiet(sslSocket);
        }

        private static boolean readFullyNoThrow(InputStream in, byte[] dst, int n) {
            int off = 0;
            try {
                while (off < n) {
                    int r = in.read(dst, off, n - off);
                    if (r < 0) {
                        return false;
                    }
                    off += r;
                }
                return true;
            } catch (IOException e) {
                return false;
            }
        }
    }

    private static final class H2Stream {
        final H2Conn conn;
        final int id;
        long sendWindow;
        int recvConsumed = 0;
        private volatile int status = -1;
        private volatile boolean eof = false;
        private volatile boolean reset = false;
        private final BlockingQueue<byte[]> queue = new LinkedBlockingQueue<>();
        private final Object headerLock = new Object();

        H2Stream(H2Conn conn, int id, long initialWindow) {
            this.conn = conn;
            this.id = id;
            this.sendWindow = initialWindow;
        }

        void setStatus(int code) {
            synchronized (headerLock) {
                if (this.status < 0) {
                    this.status = code;
                }
                headerLock.notifyAll();
            }
        }

        int awaitHeaders(long deadlineMs) throws IOException {
            synchronized (headerLock) {
                while (status < 0 && !reset && !eof) {
                    long left = deadlineMs - System.currentTimeMillis();
                    if (left <= 0L) {
                        throw new IOException("h2 response headers timeout");
                    }
                    try {
                        headerLock.wait(left);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IOException("interrupted");
                    }
                }
                if (status < 0) {
                    throw new EOFException("h2 stream reset before headers");
                }
                return status;
            }
        }

        void sendData(byte[] data, boolean endStream) throws IOException {
            conn.writeStreamData(this, data, 0, data.length, endStream);
        }

        void pushData(byte[] chunk) {
            queue.offer(chunk);
        }

        void markEof() {
            eof = true;
            queue.offer(new byte[0]);
            synchronized (headerLock) {
                headerLock.notifyAll();
            }
        }

        void markReset() {
            reset = true;
            eof = true;
            queue.offer(new byte[0]);
            synchronized (headerLock) {
                headerLock.notifyAll();
            }
        }

        boolean isEof() {
            return eof;
        }

        boolean isReset() {
            return reset;
        }

        byte[] pollData(long waitMs) throws IOException {
            if (reset) {
                throw new EOFException("h2 stream reset");
            }
            byte[] c = queue.poll();
            if (c != null) {
                return c.length == 0 ? null : c;
            }
            if (eof) {
                return null;
            }
            try {
                c = queue.poll(waitMs, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("interrupted");
            }
            if (reset) {
                throw new EOFException("h2 stream reset");
            }
            if (c == null || c.length == 0) {
                return null;
            }
            return c;
        }

        byte[] readAllData(long deadlineMs) throws IOException {
            ByteArrayOutputStream baos = new ByteArrayOutputStream(1024);
            while (true) {
                if (reset) {
                    throw new EOFException("h2 stream reset");
                }
                byte[] c = queue.poll();
                if (c != null) {
                    if (c.length > 0) {
                        baos.write(c);
                        continue;
                    }
                    if (eof) {
                        break;
                    }
                }
                if (eof) {
                    break;
                }
                long left = deadlineMs - System.currentTimeMillis();
                if (left <= 0L) {
                    throw new IOException("h2 response body timeout");
                }
                try {
                    c = queue.poll(left, TimeUnit.MILLISECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("interrupted");
                }
                if (c != null && c.length > 0) {
                    baos.write(c);
                }
            }
            return baos.toByteArray();
        }

        void resetQuiet() {
            reset = true;
            eof = true;
            queue.offer(new byte[0]);
            conn.sendRst(id, 0x08);
        }
    }

    private static int parseHpackStatus(byte[] b, int off, int len) {
        int end = off + len;
        int i = off;
        while (i < end) {
            int cur = b[i] & 0xFF;
            if ((cur & 0x80) != 0) {
                int[] res = decodeHpackInt(b, i, end, 7);
                int idx = res[0];
                i = res[1];
                int s = staticStatus(idx);
                if (s > 0) {
                    return s;
                }
            } else if ((cur & 0x40) != 0) {
                int[] res = decodeHpackInt(b, i, end, 6);
                int idx = res[0];
                i = res[1];
                String name = idx == 0 ? decodeHpackString(b, i, end) : staticName(idx);
                if (idx == 0) {
                    i = skipHpackString(b, i, end);
                }
                String val = decodeHpackString(b, i, end);
                i = skipHpackString(b, i, end);
                if (":status".equals(name)) {
                    try {
                        return Integer.parseInt(val);
                    } catch (Throwable ignored) {
                    }
                }
            } else if ((cur & 0x20) != 0) {
                int[] res = decodeHpackInt(b, i, end, 5);
                i = res[1];
            } else {
                int[] res = decodeHpackInt(b, i, end, 4);
                int idx = res[0];
                i = res[1];
                String name = idx == 0 ? decodeHpackString(b, i, end) : staticName(idx);
                if (idx == 0) {
                    i = skipHpackString(b, i, end);
                }
                String val = decodeHpackString(b, i, end);
                i = skipHpackString(b, i, end);
                if (":status".equals(name)) {
                    try {
                        return Integer.parseInt(val);
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        return 0;
    }

    private static int staticStatus(int idx) {
        switch (idx) {
            case 8: return 200;
            case 9: return 204;
            case 10: return 206;
            case 11: return 304;
            case 12: return 400;
            case 13: return 404;
            case 14: return 500;
            default: return -1;
        }
    }

    private static String staticName(int idx) {
        if (idx >= 8 && idx <= 14) {
            return ":status";
        }
        return "";
    }

    private static int[] decodeHpackInt(byte[] b, int i, int end, int n) {
        if (i >= end) {
            return new int[]{0, i};
        }
        int mask = (1 << n) - 1;
        int val = b[i++] & mask;
        if (val < mask) {
            return new int[]{val, i};
        }
        int m = 0;
        while (i < end) {
            int next = b[i++] & 0xFF;
            val += (next & 0x7F) << m;
            if ((next & 0x80) == 0) {
                break;
            }
            m += 7;
        }
        return new int[]{val, i};
    }

    private static int skipHpackString(byte[] b, int i, int end) {
        if (i >= end) {
            return end;
        }
        int[] res = decodeHpackInt(b, i, end, 7);
        return Math.min(end, res[1] + res[0]);
    }

    private static String decodeHpackString(byte[] b, int i, int end) {
        if (i >= end) {
            return "";
        }
        boolean huff = (b[i] & 0x80) != 0;
        int[] res = decodeHpackInt(b, i, end, 7);
        int len = res[0];
        int start = res[1];
        if (start + len > end) {
            return "";
        }
        if (!huff) {
            return new String(b, start, len, StandardCharsets.US_ASCII);
        }
        return decodeHuffman(b, start, len);
    }

    private static String decodeHuffman(byte[] src, int off, int len) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(len * 2);
        HuffNode cur = HUFF_ROOT;
        int cbits = 0;
        int current = 0;
        for (int i = 0; i < len; i++) {
            int b = src[off + i] & 0xFF;
            current = (current << 8) | b;
            cbits += 8;
            while (cbits >= 8) {
                int idx = (current >>> (cbits - 8)) & 0xFF;
                cur = cur.children[idx];
                cbits -= cur.terminal ? cur.bits : 8;
                if (cur.terminal) {
                    if (cur.symbol == 256) {
                        return out.toString(StandardCharsets.US_ASCII);
                    }
                    out.write(cur.symbol);
                    cur = HUFF_ROOT;
                }
            }
        }
        while (cbits > 0) {
            int idx = (current << (8 - cbits)) & 0xFF;
            cur = cur.children[idx];
            if (cur.terminal && cur.bits <= cbits) {
                if (cur.symbol == 256) {
                    break;
                }
                out.write(cur.symbol);
                cur = HUFF_ROOT;
                cbits -= cur.bits;
            } else {
                break;
            }
        }
        return out.toString(StandardCharsets.US_ASCII);
    }

    private static final class HuffNode {
        final HuffNode[] children;
        final int symbol;
        final int bits;
        final boolean terminal;

        HuffNode() {
            this.children = new HuffNode[256];
            this.symbol = 0;
            this.bits = 0;
            this.terminal = false;
        }

        HuffNode(int symbol, int bits) {
            this.children = null;
            this.symbol = symbol;
            this.bits = bits;
            this.terminal = true;
        }
    }

    private static final HuffNode HUFF_ROOT = buildHuffman();

    private static HuffNode buildHuffman() {
        int[] codes = {
                0x1ff8, 0x7fffd8, 0xfffffe2, 0xfffffe3, 0xfffffe4, 0xfffffe5, 0xfffffe6, 0xfffffe7,
                0xfffffe8, 0xffffea, 0x3ffffffc, 0xfffffe9, 0xfffffea, 0x3ffffffd, 0xfffffeb, 0xfffffec,
                0xfffffed, 0xfffffee, 0xfffffef, 0xffffff0, 0xffffff1, 0xffffff2, 0x3ffffffe, 0xffffff3,
                0xffffff4, 0xffffff5, 0xffffff6, 0xffffff7, 0xffffff8, 0xffffff9, 0xffffffa, 0xffffffb,
                0x14, 0x3f8, 0x3f9, 0xffa, 0x1ff9, 0x15, 0xf8, 0x7fa,
                0x3fa, 0x3fb, 0xf9, 0x7fb, 0xfa, 0x16, 0x17, 0x18,
                0x0, 0x1, 0x2, 0x19, 0x1a, 0x1b, 0x1c, 0x1d,
                0x1e, 0x1f, 0x5c, 0xfb, 0x7ffc, 0x20, 0xffb, 0x3fc,
                0x1ffa, 0x21, 0x5d, 0x5e, 0x5f, 0x60, 0x61, 0x62,
                0x63, 0x64, 0x65, 0x66, 0x67, 0x68, 0x69, 0x6a,
                0x6b, 0x6c, 0x6d, 0x6e, 0x6f, 0x70, 0x71, 0x72,
                0xfc, 0x73, 0xfd, 0x1ffb, 0x7fff0, 0x1ffc, 0x3ffc, 0x22,
                0x7ffd, 0x3, 0x23, 0x4, 0x24, 0x5, 0x25, 0x26,
                0x27, 0x6, 0x74, 0x75, 0x28, 0x29, 0x2a, 0x7,
                0x2b, 0x76, 0x2c, 0x8, 0x9, 0x2d, 0x77, 0x78,
                0x79, 0x7a, 0x7b, 0x7ffe, 0x7fc, 0x3ffd, 0x1ffd, 0xffffffc,
                0xfffe6, 0x3fffd2, 0xfffe7, 0xfffe8, 0x3fffd3, 0x3fffd4, 0x3fffd5, 0x7fffd9,
                0x3fffd6, 0x7fffda, 0x7fffdb, 0x7fffdc, 0x7fffdd, 0x7fffde, 0xffffeb, 0x7fffdf,
                0xffffec, 0xffffed, 0x3fffd7, 0x7fffe0, 0xffffee, 0x7fffe1, 0x7fffe2, 0x7fffe3,
                0x7fffe4, 0x1fffdc, 0x3fffd8, 0x7fffe5, 0x3fffd9, 0x7fffe6, 0x7fffe7, 0xffffef,
                0x3fffda, 0x1fffdd, 0xfffe9, 0x3fffdb, 0x3fffdc, 0x7fffe8, 0x7fffe9, 0x1fffde,
                0x7fffea, 0x3fffdd, 0x3fffde, 0xfffff0, 0x1fffdf, 0x3fffdf, 0x7fffeb, 0x7fffec,
                0x1fffe0, 0x1fffe1, 0x3fffe0, 0x1fffe2, 0x7fffed, 0x3fffe1, 0x7fffee, 0x7fffef,
                0xfffea, 0x3fffe2, 0x3fffe3, 0x3fffe4, 0x7ffff0, 0x3fffe5, 0x3fffe6, 0x7ffff1,
                0x3ffffe0, 0x3ffffe1, 0xfffeb, 0x7fff1, 0x3fffe7, 0x7ffff2, 0x3fffe8, 0x1ffffec,
                0x3ffffe2, 0x3ffffe3, 0x3ffffe4, 0x7ffffde, 0x7ffffdf, 0x3ffffe5, 0xfffff1, 0x1ffffed,
                0x7fff2, 0x1fffe3, 0x3ffffe6, 0x7ffffe0, 0x7ffffe1, 0x3ffffe7, 0x7ffffe2, 0xfffff2,
                0x1fffe4, 0x1fffe5, 0x3ffffe8, 0x3ffffe9, 0xffffffd, 0x7ffffe3, 0x7ffffe4, 0x7ffffe5,
                0xfffec, 0xfffff3, 0xfffed, 0x1fffe6, 0x3fffe9, 0x1fffe7, 0x1fffe8, 0x7ffff3,
                0x3fffea, 0x3fffeb, 0x1ffffee, 0x1ffffef, 0xfffff4, 0xfffff5, 0x3ffffea, 0x7ffff4,
                0x3ffffeb, 0x7ffffe6, 0x3ffffec, 0x3ffffed, 0x7ffffe7, 0x7ffffe8, 0x7ffffe9, 0x7ffffea,
                0x7ffffeb, 0xffffffe, 0x7ffffec, 0x7ffffed, 0x7ffffee, 0x7ffffef, 0x7fffff0, 0x3ffffee,
                0x3fffffff
        };
        byte[] lengths = {
                13, 23, 28, 28, 28, 28, 28, 28, 28, 24, 30, 28, 28, 30, 28, 28,
                28, 28, 28, 28, 28, 28, 30, 28, 28, 28, 28, 28, 28, 28, 28, 28,
                6, 10, 10, 12, 13, 6, 8, 11, 10, 10, 8, 11, 8, 6, 6, 6,
                5, 5, 5, 6, 6, 6, 6, 6, 6, 6, 7, 8, 15, 6, 12, 10,
                13, 6, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7, 7,
                7, 7, 7, 7, 7, 7, 7, 7, 8, 7, 8, 13, 19, 13, 14, 6,
                15, 5, 6, 5, 6, 5, 6, 6, 6, 5, 7, 7, 6, 6, 6, 5,
                6, 7, 6, 5, 5, 6, 7, 7, 7, 7, 7, 15, 11, 14, 13, 28,
                20, 22, 20, 20, 22, 22, 22, 23, 22, 23, 23, 23, 23, 23, 24, 23,
                24, 24, 22, 23, 24, 23, 23, 23, 23, 21, 22, 23, 22, 23, 23, 24,
                22, 21, 20, 22, 22, 23, 23, 21, 23, 22, 22, 24, 21, 22, 23, 23,
                21, 21, 22, 21, 23, 22, 23, 23, 20, 22, 22, 22, 23, 22, 22, 23,
                26, 26, 20, 19, 22, 23, 22, 25, 26, 26, 26, 27, 27, 26, 24, 25,
                19, 21, 26, 27, 27, 26, 27, 24, 21, 21, 26, 26, 28, 27, 27, 27,
                20, 24, 20, 21, 22, 21, 21, 23, 22, 22, 25, 25, 24, 24, 26, 23,
                26, 27, 26, 26, 27, 27, 27, 27, 27, 28, 27, 27, 27, 27, 27, 26,
                30
        };
        HuffNode root = new HuffNode();
        for (int i = 0; i < codes.length; i++) {
            int code = codes[i];
            int len = lengths[i];
            HuffNode cur = root;
            while (len > 8) {
                len -= 8;
                int idx = (code >>> len) & 0xFF;
                if (cur.children[idx] == null) {
                    cur.children[idx] = new HuffNode();
                }
                cur = cur.children[idx];
            }
            HuffNode term = new HuffNode(i, len);
            int shift = 8 - len;
            int start = (code << shift) & 0xFF;
            int end = start + (1 << shift);
            for (int j = start; j < end; j++) {
                cur.children[j] = term;
            }
        }
        return root;
    }

    private static void putInt16(byte[] b, int off, int v) {
        b[off] = (byte) (v >>> 8);
        b[off + 1] = (byte) v;
    }

    private static void putInt32(byte[] b, int off, int v) {
        b[off] = (byte) (v >>> 24);
        b[off + 1] = (byte) (v >>> 16);
        b[off + 2] = (byte) (v >>> 8);
        b[off + 3] = (byte) v;
    }
}
