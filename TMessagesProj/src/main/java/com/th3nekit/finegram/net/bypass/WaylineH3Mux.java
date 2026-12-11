package com.th3nekit.finegram.net.bypass;

import android.content.Context;
import android.os.Build;

import org.telegram.messenger.ApplicationLoader;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import javax.crypto.Cipher;

public final class WaylineH3Mux {

    private static final int MAX_CONSECUTIVE_FAILS = 2;
    private static final long COOLDOWN_MS = 45_000L;
    private static final SecureRandom RNG = new SecureRandom();
    private static final ExecutorService H3_EXECUTOR = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "wl-h3-cb");
        t.setDaemon(true);
        return t;
    });
    private static final Set<Stream> ACTIVE_STREAMS = ConcurrentHashMap.newKeySet();
    private static final Object ENGINE_LOCK = new Object();
    private static volatile Object engineInstance;
    private static volatile boolean engineInitFailed = false;
    private static final AtomicInteger consecutiveFails = new AtomicInteger(0);
    private static volatile long cooldownUntilMs = 0L;

    private WaylineH3Mux() {
    }

    public static boolean isSupported() {
        return Build.VERSION.SDK_INT >= 34 && !engineInitFailed && getEngine() != null;
    }

    public static boolean inCooldown() {
        return System.currentTimeMillis() < cooldownUntilMs;
    }

    public static void clearCooldown() {
        consecutiveFails.set(0);
        cooldownUntilMs = 0L;
    }

    public static Stream open(String host, String path, String sessionToken,
                              int dcSigned, byte[] obfsInit64, long timeoutMs) throws IOException {
        if (obfsInit64 == null || obfsInit64.length < 64) {
            throw new IllegalArgumentException("obfsInit64 must be >= 64 bytes");
        }
        if (Build.VERSION.SDK_INT < 34) {
            throw new IOException("http3 requires android 14+");
        }
        if (inCooldown()) {
            throw new IOException("h3 in cooldown");
        }
        Object engine = getEngine();
        if (engine == null) {
            throw new IOException("http3 engine unavailable");
        }

        Stream stream = null;
        try {
            String url = "https://" + host + (path == null || path.isEmpty() ? "/sync/v1" : path);
            stream = new Stream();
            ACTIVE_STREAMS.add(stream);
            stream.start(engine, url, sessionToken, dcSigned, obfsInit64, timeoutMs);
            consecutiveFails.set(0);
            cooldownUntilMs = 0L;
            return stream;
        } catch (WaylineTunnel.Refused ref) {
            if (stream != null) {
                stream.close();
            }
            consecutiveFails.set(0);
            throw ref;
        } catch (IOException e) {
            if (stream != null) {
                stream.close();
            }
            recordFailure();
            throw e;
        } catch (Throwable t) {
            if (stream != null) {
                stream.close();
            }
            recordFailure();
            throw new IOException("h3 open failed: " + t.getMessage(), t);
        }
    }

    public static void closeAll() {
        for (Stream s : new ArrayList<>(ACTIVE_STREAMS)) {
            s.close();
        }
        ACTIVE_STREAMS.clear();
    }

    private static void recordFailure() {
        if (consecutiveFails.incrementAndGet() >= MAX_CONSECUTIVE_FAILS) {
            cooldownUntilMs = System.currentTimeMillis() + COOLDOWN_MS;
        }
    }

    private static Object getEngine() {
        if (Build.VERSION.SDK_INT < 34 || engineInitFailed) {
            return null;
        }
        Object ready = engineInstance;
        if (ready != null) {
            return ready;
        }
        synchronized (ENGINE_LOCK) {
            if (engineInstance != null) {
                return engineInstance;
            }
            if (engineInitFailed) {
                return null;
            }
            Context ctx = ApplicationLoader.applicationContext;
            if (ctx == null) {
                return null;
            }
            try {
                Class<?> builderCls = Class.forName("android.net.http.HttpEngine$Builder");
                Object builder = builderCls.getConstructor(Context.class).newInstance(ctx);
                invokeOpt(builderCls, builder, "setEnableHttp2", new Class<?>[]{boolean.class}, false);
                invokeOpt(builderCls, builder, "setEnableQuic", new Class<?>[]{boolean.class}, true);
                File storage = new File(ctx.getCacheDir(), "wl-h3");
                if (!storage.exists()) {
                    storage.mkdirs();
                }
                invokeOpt(builderCls, builder, "setStoragePath", new Class<?>[]{String.class}, storage.getAbsolutePath());
                Method addHint = builderCls.getMethod("addQuicHint", String.class, int.class, int.class);
                addHint.invoke(builder, "ams.th3web.com", 443, 443);
                addHint.invoke(builder, "hel.th3web.com", 443, 443);
                Object built = builderCls.getMethod("build").invoke(builder);
                engineInstance = built;
                return built;
            } catch (Throwable t) {
                engineInitFailed = true;
                return null;
            }
        }
    }

    private static void invokeOpt(Class<?> cls, Object target, String name, Class<?>[] sig, Object... args) {
        try {
            cls.getMethod(name, sig).invoke(target, args);
        } catch (Throwable ignored) {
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
        private final Object writeLock = new Object();
        private final Object openLock = new Object();
        private final ArrayDeque<ByteBuffer> pendingWrites = new ArrayDeque<>();
        private final BlockingQueue<byte[]> readQueue = new LinkedBlockingQueue<>();
        private final AtomicBoolean closed = new AtomicBoolean(false);
        private volatile Object h3Stream;
        private volatile Method writeMethod;
        private volatile Method flushMethod;
        private volatile Method readMethod;
        private volatile Method cancelMethod;
        private volatile boolean writeInFlight = false;
        private volatile boolean eof = false;
        private volatile int httpStatus = -1;
        private volatile Throwable terminalError;
        private volatile String negotiatedProtocol = "";
        private byte[] buf = new byte[0];
        private int off = 0;

        void start(Object engine, String url, String sessionToken, int dcSigned,
                   byte[] obfsInit64, long timeoutMs) throws Exception {
            Class<?> cbIf = Class.forName("android.net.http.BidirectionalStream$Callback");
            Class<?> streamCls = Class.forName("android.net.http.BidirectionalStream");
            Class<?> builderCls = Class.forName("android.net.http.BidirectionalStream$Builder");
            Class<?> infoCls = Class.forName("android.net.http.UrlResponseInfo");
            Method getStatus = infoCls.getMethod("getHttpStatusCode");
            Method getProto = infoCls.getMethod("getNegotiatedProtocol");

            writeMethod = streamCls.getMethod("write", ByteBuffer.class, boolean.class);
            flushMethod = streamCls.getMethod("flush");
            readMethod = streamCls.getMethod("read", ByteBuffer.class);
            cancelMethod = streamCls.getMethod("cancel");

            int pad = RNG.nextInt(25);
            byte[] openPayload = new byte[65 + pad];
            openPayload[0] = (byte) dcSigned;
            System.arraycopy(obfsInit64, 0, openPayload, 1, 64);
            if (pad > 0) {
                byte[] rb = new byte[pad];
                RNG.nextBytes(rb);
                System.arraycopy(rb, 0, openPayload, 65, pad);
            }
            final byte[] openFrame = encodeWlFrame(WaylineH2Mux.WL_OPEN, openPayload);

            InvocationHandler handler = (proxy, method, args) -> {
                String name = method.getName();
                if ("onStreamReady".equals(name)) {
                    Object s = args[0];
                    enqueueWrite(ByteBuffer.wrap(openFrame), false);
                    readMethod.invoke(s, ByteBuffer.allocateDirect(65536));
                } else if ("onResponseHeadersReceived".equals(name)) {
                    Object info = args[1];
                    int st = (Integer) getStatus.invoke(info);
                    Object p = getProto.invoke(info);
                    negotiatedProtocol = p == null ? "" : String.valueOf(p);
                    synchronized (openLock) {
                        httpStatus = st;
                        openLock.notifyAll();
                    }
                    if (st != 200) {
                        terminalError = new WaylineTunnel.Refused("wayline h3 HTTP " + st, st);
                        markEof();
                    }
                } else if ("onReadCompleted".equals(name)) {
                    Object s = args[0];
                    ByteBuffer bb = (ByteBuffer) args[2];
                    boolean endOfStream = args.length >= 4 && Boolean.TRUE.equals(args[3]);
                    bb.flip();
                    int rem = bb.remaining();
                    if (rem > 0) {
                        byte[] chunk = new byte[rem];
                        bb.get(chunk);
                        readQueue.offer(chunk);
                    }
                    if (endOfStream || closed.get()) {
                        markEof();
                    } else {
                        bb.clear();
                        try {
                            readMethod.invoke(s, bb);
                        } catch (Throwable t) {
                            markEof();
                        }
                    }
                } else if ("onWriteCompleted".equals(name)) {
                    onWriteDone();
                } else if ("onSucceeded".equals(name)) {
                    markEof();
                } else if ("onFailed".equals(name)) {
                    Throwable ex = args.length >= 3 && args[2] instanceof Throwable ? (Throwable) args[2] : null;
                    terminalError = ex != null ? ex : new IOException("h3 stream failed");
                    markEof();
                } else if ("onCanceled".equals(name)) {
                    if (terminalError == null) {
                        terminalError = new EOFException("h3 stream canceled");
                    }
                    markEof();
                }
                return null;
            };

            Object callback = Proxy.newProxyInstance(WaylineH3Mux.class.getClassLoader(), new Class<?>[]{cbIf}, handler);
            Method newBuilder = engine.getClass().getMethod("newBidirectionalStreamBuilder",
                    String.class, java.util.concurrent.Executor.class, cbIf);
            Object builder = newBuilder.invoke(engine, url, H3_EXECUTOR, callback);
            builderCls.getMethod("setHttpMethod", String.class).invoke(builder, "POST");
            Method addHeader = builderCls.getMethod("addHeader", String.class, String.class);
            addHeader.invoke(builder, "content-type", "application/octet-stream");
            if (sessionToken != null && !sessionToken.isEmpty()) {
                addHeader.invoke(builder, "x-session", sessionToken);
            }
            Object builtStream = builderCls.getMethod("build").invoke(builder);
            h3Stream = builtStream;
            streamCls.getMethod("start").invoke(builtStream);

            long deadline = System.currentTimeMillis() + Math.max(1500L, timeoutMs);
            synchronized (openLock) {
                while (httpStatus < 0 && !eof && terminalError == null) {
                    long left = deadline - System.currentTimeMillis();
                    if (left <= 0L) {
                        throw new IOException("h3 open headers timeout");
                    }
                    openLock.wait(left);
                }
            }
            if (terminalError != null) {
                if (terminalError instanceof IOException) {
                    throw (IOException) terminalError;
                }
                throw new IOException(terminalError);
            }
            if (httpStatus != 200) {
                throw new WaylineTunnel.Refused("wayline h3 HTTP " + httpStatus, httpStatus);
            }

            while (true) {
                long left = deadline - System.currentTimeMillis();
                if (left <= 0L) {
                    throw new IOException("h3 WL_OPEN_OK timeout");
                }
                WlFrame f = readWlFrame(left);
                if (f == null) {
                    if (terminalError instanceof IOException) {
                        throw (IOException) terminalError;
                    }
                    throw new EOFException("h3 closed before WL_OPEN_OK");
                }
                if (f.type == WaylineH2Mux.WL_PAD) {
                    continue;
                }
                if (f.type == WaylineH2Mux.WL_PING) {
                    sendWlFrame(WaylineH2Mux.WL_PONG, f.payload);
                    continue;
                }
                if (f.type == WaylineH2Mux.WL_OPEN_OK) {
                    return;
                }
                if (f.type == WaylineH2Mux.WL_CLOSE) {
                    throw new EOFException("h3 WL_CLOSE before WL_OPEN_OK");
                }
                throw new IOException("h3 unexpected frame " + f.type);
            }
        }

        private void enqueueWrite(ByteBuffer data, boolean endOfStream) throws IOException {
            Object s = h3Stream;
            if (s == null || closed.get()) {
                throw new EOFException("h3 stream closed");
            }
            synchronized (writeLock) {
                if (closed.get()) {
                    throw new EOFException("h3 stream closed");
                }
                if (!writeInFlight && pendingWrites.isEmpty()) {
                    writeInFlight = true;
                    try {
                        writeMethod.invoke(s, data, endOfStream);
                        flushMethod.invoke(s);
                    } catch (Throwable t) {
                        writeInFlight = false;
                        throw new IOException("h3 write failed", t);
                    }
                } else {
                    pendingWrites.addLast(data);
                }
            }
        }

        private void onWriteDone() {
            Object s = h3Stream;
            synchronized (writeLock) {
                ByteBuffer next = pendingWrites.pollFirst();
                if (next == null || s == null || closed.get()) {
                    writeInFlight = false;
                    return;
                }
                try {
                    writeMethod.invoke(s, next, false);
                    flushMethod.invoke(s);
                } catch (Throwable t) {
                    writeInFlight = false;
                    terminalError = t;
                    markEof();
                }
            }
        }

        private void markEof() {
            eof = true;
            readQueue.offer(new byte[0]);
            synchronized (openLock) {
                openLock.notifyAll();
            }
        }

        void sendWlFrame(int ftype, byte[] payload) throws IOException {
            if (closed.get()) {
                throw new EOFException("h3 stream closed");
            }
            enqueueWrite(ByteBuffer.wrap(encodeWlFrame(ftype, payload)), ftype == WaylineH2Mux.WL_CLOSE);
        }

        WlFrame readWlFrame(long timeoutMs) throws IOException {
            long deadline = timeoutMs > 0 ? System.currentTimeMillis() + timeoutMs : Long.MAX_VALUE;
            while (buf.length - off < 4) {
                compact();
                long wait = deadline == Long.MAX_VALUE ? 60_000L : Math.max(1L, deadline - System.currentTimeMillis());
                if (deadline != Long.MAX_VALUE && System.currentTimeMillis() >= deadline) {
                    throw new IOException("h3 wl header timeout");
                }
                byte[] chunk = pollChunk(wait);
                if (chunk == null) {
                    if (eof) {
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
                throw new IOException("h3 wl frame too big: " + n);
            }
            while (buf.length - off < n) {
                compact();
                long wait = deadline == Long.MAX_VALUE ? 60_000L : Math.max(1L, deadline - System.currentTimeMillis());
                if (deadline != Long.MAX_VALUE && System.currentTimeMillis() >= deadline) {
                    throw new IOException("h3 wl body timeout");
                }
                byte[] chunk = pollChunk(wait);
                if (chunk == null) {
                    if (eof) {
                        throw new EOFException("eof mid h3 wl frame");
                    }
                    continue;
                }
                append(chunk);
            }
            byte[] payload = n == 0 ? new byte[0] : Arrays.copyOfRange(buf, off, off + n);
            off += n;
            return new WlFrame(ftype, payload);
        }

        private byte[] pollChunk(long waitMs) throws IOException {
            byte[] c = readQueue.poll();
            if (c != null) {
                return c.length == 0 ? null : c;
            }
            if (eof) {
                return null;
            }
            try {
                c = readQueue.poll(waitMs, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("interrupted");
            }
            if (c == null || c.length == 0) {
                return null;
            }
            return c;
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
        public int read(byte[] dst) {
            return -1;
        }

        @Override
        public void write(byte[] src, int offset, int len) throws IOException {
            if (len <= 0) {
                return;
            }
            byte[] p = (offset == 0 && len == src.length) ? src : Arrays.copyOfRange(src, offset, offset + len);
            sendWlFrame(WaylineH2Mux.WL_DATA, p);
        }

        @Override
        public void shutdown() {
            if (closed.compareAndSet(false, true)) {
                ACTIVE_STREAMS.remove(this);
                Object s = h3Stream;
                if (s != null && cancelMethod != null) {
                    try {
                        cancelMethod.invoke(s);
                    } catch (Throwable ignored) {
                    }
                }
                markEof();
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
            final AtomicBoolean downlinkNotified = new AtomicBoolean(false);
            final long[] upMoved = {0L};
            final long[] downMoved = {0L};
            final long[] lastHeard = {System.currentTimeMillis()};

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
                } catch (Throwable ignored) {
                } finally {
                    done.set(true);
                    close();
                }
            }, "wl-h3-up");
            up.setDaemon(true);
            up.start();

            Thread pinger = null;
            if (pingIntervalSec > 0) {
                final long intervalMs = Math.max(1500L, pingIntervalSec * 1000L);
                pinger = new Thread(() -> {
                    while (!done.get() && !closed.get()) {
                        try {
                            Thread.sleep(intervalMs);
                        } catch (InterruptedException e) {
                            return;
                        }
                        if (done.get() || closed.get()) {
                            return;
                        }
                        try {
                            sendWlFrame(WaylineH2Mux.WL_PING, new byte[]{1});
                        } catch (Throwable t) {
                            done.set(true);
                            close();
                            return;
                        }
                        long waitLimit = pingMs > 0 ? pingMs : 5000L;
                        if (System.currentTimeMillis() - lastHeard[0] > idleMs + waitLimit) {
                            done.set(true);
                            close();
                            return;
                        }
                    }
                }, "wl-h3-ping");
                pinger.setDaemon(true);
                pinger.start();
            }

            try {
                while (!done.get() && !closed.get()) {
                    WlFrame f = readWlFrame(idleMs > 0 ? idleMs : 60_000L);
                    lastHeard[0] = System.currentTimeMillis();
                    if (f == null || f.type == WaylineH2Mux.WL_CLOSE) {
                        break;
                    }
                    if (f.type == WaylineH2Mux.WL_PAD || f.type == WaylineH2Mux.WL_PONG) {
                        continue;
                    }
                    if (f.type == WaylineH2Mux.WL_PING) {
                        try {
                            sendWlFrame(WaylineH2Mux.WL_PONG, f.payload);
                        } catch (IOException ignored) {
                            break;
                        }
                        continue;
                    }
                    if (f.type == WaylineH2Mux.WL_DATA && f.payload.length > 0) {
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
            } catch (IOException ignored) {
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
                sendWlFrame(WaylineH2Mux.WL_DATA, data);
                return;
            }
            List<byte[]> parts = splitter.feed(data);
            if (parts == null || parts.isEmpty()) {
                return;
            }
            if (parts.size() == 1) {
                sendWlFrame(WaylineH2Mux.WL_DATA, parts.get(0));
                return;
            }
            ByteArrayOutputStream batch = new ByteArrayOutputStream(data.length + parts.size() * 4);
            for (byte[] p : parts) {
                if (p != null && p.length > 0) {
                    batch.write(encodeWlFrame(WaylineH2Mux.WL_DATA, p));
                }
            }
            byte[] all = batch.toByteArray();
            if (all.length > 0) {
                enqueueWrite(ByteBuffer.wrap(all), false);
            }
        }
    }
}
