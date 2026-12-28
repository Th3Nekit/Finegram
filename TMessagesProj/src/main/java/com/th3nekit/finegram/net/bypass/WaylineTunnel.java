/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.net.bypass;

import java.io.BufferedInputStream;
import java.io.Closeable;
import java.io.EOFException;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLException;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

public final class WaylineTunnel {

    public interface Side extends Closeable {
        int read(byte[] buf) throws IOException;
        void write(byte[] buf, int off, int len) throws IOException;
        void shutdown();
        @Override
        void close();
    }

    public static final class SocketSide implements Side {
        private final Socket socket;
        private final InputStream in;
        private final OutputStream out;

        public SocketSide(Socket socket) throws IOException {
            this.socket = socket;
            this.in = socket.getInputStream();
            this.out = socket.getOutputStream();
        }

        @Override
        public int read(byte[] buf) throws IOException {
            return in.read(buf);
        }

        @Override
        public void write(byte[] buf, int off, int len) throws IOException {
            out.write(buf, off, len);
            out.flush();
        }

        @Override
        public void shutdown() {
            try {
                socket.shutdownInput();
            } catch (Throwable ignored) {
            }
            try {
                socket.shutdownOutput();
            } catch (Throwable ignored) {
            }
        }

        @Override
        public void close() {
            shutdown();
            try {
                socket.close();
            } catch (Throwable ignored) {
            }
        }
    }

    public static class Refused extends IOException {
        public final int code;

        public Refused(String msg, int code) {
            super(msg);
            this.code = code;
        }
    }

    public static final class Mismatch extends SSLException {
        public Mismatch(String host) {
            super("hostname mismatch: " + host);
        }
    }

    static final AtomicLong MOVED = new AtomicLong();
    private static final Map<String, SSLSocketFactory> VERIFIED = new HashMap<>();
    private static volatile SSLSocketFactory trusting;

    private WaylineTunnel() {
    }

    public static long taken() {
        return MOVED.get();
    }

    static void addTaken(long bytes) {
        if (bytes > 0L) {
            MOVED.addAndGet(bytes);
        }
    }

    static Socket dial(String host, int port, long timeoutMs) throws IOException {
        int ms = (int) Math.max(1000L, Math.min(30000L, timeoutMs));
        InetAddress[] addrs = RawWebSocket.resolveUntil(host,
                System.nanoTime() + java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(ms), null);
        if (addrs == null || addrs.length == 0) {
            throw new IOException("no addresses for " + host);
        }
        IOException last = null;
        for (InetAddress a : addrs) {
            Socket s = new Socket();
            try {
                s.setTcpNoDelay(true);
                s.setKeepAlive(true);
            } catch (Throwable ignored) {
            }
            try {
                s.connect(new InetSocketAddress(a, port), ms);
                s.setSoTimeout(ms);
                return s;
            } catch (IOException e) {
                last = e;
                quiet(s);
            }
        }
        throw last != null ? last : new IOException("connect failed: " + host);
    }

    static SSLSocket secure(Socket raw, String sni, SSLSocketFactory sf, boolean verify,
                            long timeoutMs, boolean endpoint) throws IOException {
        SSLSocket s = (SSLSocket) sf.createSocket(raw, sni, raw.getPort(), true);
        s.setSoTimeout((int) Math.max(1000L, Math.min(30000L, timeoutMs)));
        try {
            if (sni != null && !sni.isEmpty()) {
                javax.net.ssl.SSLParameters params = s.getSSLParameters();
                if (endpoint) {
                    try {
                        params.setEndpointIdentificationAlgorithm("HTTPS");
                    } catch (Throwable ignored) {
                    }
                }
                s.setSSLParameters(params);
            }
        } catch (Throwable ignored) {
        }
        try {
            s.startHandshake();
            if (verify && (!endpoint || android())) {
                HostnameVerifier hv = HttpsURLConnection.getDefaultHostnameVerifier();
                if (!hv.verify(sni, s.getSession())) {
                    throw new Mismatch(sni);
                }
            }
            return s;
        } catch (IOException e) {
            quiet(s);
            throw e;
        }
    }

    static boolean android() {
        String vm = System.getProperty("java.vm.name", "");
        return vm != null && vm.toLowerCase().contains("dalvik");
    }

    static boolean certProblem(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof Mismatch || t instanceof CertificateException) {
                return true;
            }
            String name = t.getClass().getName();
            if (name.endsWith("CertPathValidatorException") || name.endsWith("CertPathBuilderException")) {
                return true;
            }
            if (t.getCause() == t) {
                break;
            }
        }
        return false;
    }

    static SSLSocketFactory verifiedFactory(String bundle) {
        String key = bundle == null ? "" : bundle;
        synchronized (VERIFIED) {
            SSLSocketFactory ready = VERIFIED.get(key);
            if (ready != null) {
                return ready;
            }
            SSLSocketFactory made = null;
            if (!key.isEmpty()) {
                try {
                    made = bundleFactory(key);
                } catch (Throwable ignored) {
                    made = null;
                }
            }
            if (made == null) {
                made = (SSLSocketFactory) SSLSocketFactory.getDefault();
            }
            VERIFIED.put(key, made);
            return made;
        }
    }

    private static SSLSocketFactory bundleFactory(String path) throws Exception {
        java.security.cert.CertificateFactory cf = java.security.cert.CertificateFactory.getInstance("X.509");
        KeyStore ks = KeyStore.getInstance(KeyStore.getDefaultType());
        ks.load(null, null);
        int n = 0;
        try (InputStream pem = new BufferedInputStream(new FileInputStream(path))) {
            Collection<? extends Certificate> all = cf.generateCertificates(pem);
            for (Certificate c : all) {
                ks.setCertificateEntry("ca" + (n++), c);
            }
        }
        if (n == 0) {
            return null;
        }
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(ks);
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(null, tmf.getTrustManagers(), null);
        return ctx.getSocketFactory();
    }

    static SSLSocketFactory trustingFactory() throws IOException {
        SSLSocketFactory ready = trusting;
        if (ready != null) {
            return ready;
        }
        try {
            TrustManager all = new X509TrustManager() {
                @Override
                public void checkClientTrusted(X509Certificate[] chain, String authType) {
                }

                @Override
                public void checkServerTrusted(X509Certificate[] chain, String authType) {
                }

                @Override
                public X509Certificate[] getAcceptedIssuers() {
                    return new X509Certificate[0];
                }
            };
            SSLContext ctx = SSLContext.getInstance("TLS");
            ctx.init(null, new TrustManager[]{all}, null);
            trusting = ctx.getSocketFactory();
            return trusting;
        } catch (Exception e) {
            throw new SSLException(e);
        }
    }

    static void quiet(Closeable c) {
        if (c == null) {
            return;
        }
        try {
            c.close();
        } catch (Throwable ignored) {
        }
    }

    static void quiet(Socket s) {
        if (s == null) {
            return;
        }
        try {
            s.close();
        } catch (Throwable ignored) {
        }
    }

    static byte[] readExact(InputStream in, int n) throws IOException {
        byte[] out = new byte[n];
        int off = 0;
        while (off < n) {
            int r = in.read(out, off, n - off);
            if (r < 0) {
                throw new EOFException("eof after " + off);
            }
            off += r;
        }
        return out;
    }

    static final class Splitter {
        private static final int MAGIC_INIT = 0x56160200;
        private static final int MAGIC_RPC = 0x7A991E63;
        private static final int STATE_NONE = 0;
        private static final int STATE_INIT = 1;
        private static final int STATE_RPC = 2;

        private final int kind;
        private final SecureRandom rng = new SecureRandom();
        private final byte[] hdr = new byte[4];
        private int hdrLen = 0;
        private int expected = -1;
        private int seen = 0;
        private int state = STATE_NONE;

        Splitter(int kind) {
            this.kind = kind;
        }

        List<byte[]> feed(byte[] chunk) {
            if (chunk == null || chunk.length == 0) {
                return null;
            }
            if (kind == 1) {
                List<byte[]> one = new ArrayList<>(1);
                one.add(chunk);
                return one;
            }
            List<byte[]> out = null;
            int pos = 0;
            int len = chunk.length;
            while (pos < len) {
                if (expected < 0) {
                    int need = 4 - hdrLen;
                    int take = Math.min(need, len - pos);
                    System.arraycopy(chunk, pos, hdr, hdrLen, take);
                    hdrLen += take;
                    pos += take;
                    if (hdrLen < 4) {
                        break;
                    }
                    int w = (hdr[0] & 0xFF)
                            | ((hdr[1] & 0xFF) << 8)
                            | ((hdr[2] & 0xFF) << 16)
                            | ((hdr[3] & 0x7F) << 24);
                    expected = Math.max(0, w);
                    seen = 0;
                    state = (w == 64 || w == 65 || w == 67) ? STATE_INIT : STATE_RPC;
                    if (expected == 0) {
                        if (out == null) {
                            out = new ArrayList<>(2);
                        }
                        out.add(hdr.clone());
                        hdrLen = 0;
                        expected = -1;
                    }
                } else {
                    int left = expected - seen;
                    int take = Math.min(left, len - pos);
                    byte[] piece;
                    if (seen == 0 && hdrLen == 4) {
                        piece = new byte[4 + take];
                        System.arraycopy(hdr, 0, piece, 0, 4);
                        System.arraycopy(chunk, pos, piece, 4, take);
                        hdrLen = 0;
                    } else {
                        piece = Arrays.copyOfRange(chunk, pos, pos + take);
                    }
                    pos += take;
                    seen += take;
                    if (out == null) {
                        out = new ArrayList<>(2);
                    }
                    if (seen >= 4 && state == STATE_INIT && piece.length >= 4 && (MAGIC_INIT ^ MAGIC_RPC) != 0) {
                        int cut = Math.min(piece.length, 4 + rng.nextInt(12));
                        if (cut > 0 && cut < piece.length) {
                            out.add(Arrays.copyOf(piece, cut));
                            out.add(Arrays.copyOfRange(piece, cut, piece.length));
                        } else {
                            out.add(piece);
                        }
                        state = STATE_NONE;
                    } else {
                        out.add(piece);
                    }
                    if (seen >= expected) {
                        expected = -1;
                        seen = 0;
                        hdrLen = 0;
                        state = STATE_NONE;
                    }
                }
            }
            return out;
        }
    }
}
