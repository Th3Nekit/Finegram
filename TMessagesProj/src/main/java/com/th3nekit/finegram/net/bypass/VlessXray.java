/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.net.bypass;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

final class VlessXray implements AutoCloseable {
    private static final String[] DC_IPS = {"149.154.175.50", "149.154.167.51", "149.154.175.100",
            "149.154.167.91", "149.154.171.5", "91.105.192.100"};
    private static final Set<String> SWEPT = new HashSet<>();
    private volatile VlessLease lease;
    private final BooleanSupplier cancelled;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final Set<Socket> sockets = new HashSet<>();
    private final byte[] username = new byte[32], password = new byte[32];
    private final int port;
    private final File config;
    private volatile Process process;

    private VlessXray(VlessLease lease, BooleanSupplier cancelled, File directory) throws Exception {
        this.lease = lease;
        this.cancelled = cancelled;
        byte[] user = java.util.UUID.randomUUID().toString().replace("-", "").getBytes(StandardCharsets.US_ASCII);
        byte[] pass = java.util.UUID.randomUUID().toString().replace("-", "").getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(user, 0, username, 0, username.length);
        System.arraycopy(pass, 0, password, 0, password.length);
        try (ServerSocket reserve = new ServerSocket()) {
            reserve.bind(new InetSocketAddress("127.0.0.1", 0));
            port = reserve.getLocalPort();
        }
        config = File.createTempFile("vless-", ".json", directory);
        if (!config.setReadable(false, false) || !config.setReadable(true, true)
                || !config.setWritable(false, false) || !config.setWritable(true, true)) {
            config.delete();
            throw failed();
        }
    }

    static VlessXray start(File binary, File directory, VlessLease lease, BooleanSupplier cancelled,
                           long deadlineNanos, File legacySystemBin) throws Exception {
        if (binary == null || !binary.isFile() || !binary.canExecute() || lease == null || !lease.isValid()
                || cancelled.getAsBoolean()) throw failed();
        if (!directory.isDirectory() && !directory.mkdirs()) throw failed();
        if (!directory.setReadable(false, false) || !directory.setReadable(true, true)
                || !directory.setWritable(false, false) || !directory.setWritable(true, true)
                || !directory.setExecutable(false, false) || !directory.setExecutable(true, true)) throw failed();
        synchronized (SWEPT) {
            if (SWEPT.add(directory.getCanonicalPath())) {
                File[] files = directory.listFiles((dir, name) -> name.startsWith("vless-") && name.endsWith(".json"));
                if (files != null) for (File file : files) if (!file.delete()) throw failed();
            }
        }
        VlessXray handle = new VlessXray(lease, cancelled, directory);
        boolean ready = false;
        try {
            try (OutputStream out = new FileOutputStream(handle.config)) {
                out.write(handle.configuration().toString().getBytes(StandardCharsets.UTF_8));
            }
            handle.check(deadlineNanos);
            ProcessBuilder builder;
            if (legacySystemBin == null) {
                builder = new ProcessBuilder(binary.getAbsolutePath(), "run", "-c", handle.config.getAbsolutePath());
            } else {
                builder = new ProcessBuilder(new File(legacySystemBin, "toybox").getAbsolutePath(), "setsid",
                        new File(legacySystemBin, "sh").getAbsolutePath(), "-c",
                        "set +m; trap 'kill -KILL 0' HUP INT TERM; \"$@\" </dev/null & wait \"$!\"; exit $?",
                        "xray", binary.getAbsolutePath(), "run", "-c", handle.config.getAbsolutePath());
            }
            builder.directory(directory).redirectErrorStream(true);
            builder.environment().put("XRAY_LOCATION_ASSET", directory.getAbsolutePath());
            handle.process = builder.start();
            handle.drain();
            long startupDeadline = Math.min(deadlineNanos, System.nanoTime() + TimeUnit.SECONDS.toNanos(8));
            while (System.nanoTime() < startupDeadline) {
                handle.check(startupDeadline);
                try (Socket socket = handle.authenticated(startupDeadline)) {
                    handle.check(startupDeadline);
                    ready = true;
                    handle.watch();
                    return handle;
                } catch (java.io.IOException retry) {
                    Thread.sleep(40);
                }
            }
            throw failed();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw failed();
        } finally {
            if (!handle.config.delete() && handle.config.exists()) {
                handle.close();
                throw failed();
            }
            if (!ready) handle.close();
        }
    }

    VlessLease lease() {
        return lease;
    }

    boolean matches(VlessLease other) {
        return isAlive() && lease.sameEndpoint(other);
    }

    void adopt(VlessLease other) {
        if (other != null && other.isValid() && lease.sameEndpoint(other)) lease = other;
    }

    boolean isAlive() {
        Process current = process;
        if (closed.get() || current == null || !lease.holds() || cancelled.getAsBoolean()) return false;
        try { current.exitValue(); return false; } catch (IllegalThreadStateException alive) { return true; }
    }

    static String target(int dc) throws Exception {
        if (dc >= 1 && dc <= 5) return DC_IPS[dc - 1];
        if (dc == 203) return DC_IPS[5];
        throw failed();
    }

    Socket connect(int dc, long deadlineNanos) throws Exception {
        String ip = target(dc);
        Socket socket = authenticated(deadlineNanos);
        synchronized (sockets) {
            if (!isAlive()) { socket.close(); throw failed(); }
            sockets.add(socket);
        }
        boolean connected = false;
        try {
            socket.setSoTimeout((int) Math.max(1, Math.min(6000, TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime()))));
            OutputStream out = socket.getOutputStream();
            byte[] address = java.net.InetAddress.getByName(ip).getAddress();
            out.write(new byte[]{5, 1, 0, 1}); out.write(address); out.write(new byte[]{1, (byte)187}); out.flush();
            InputStream in = socket.getInputStream();
            byte[] reply = read(in, 4);
            if (reply[0] != 5 || reply[1] != 0 || reply[2] != 0) throw failed();
            int size;
            if (reply[3] == 1) size = 4;
            else if (reply[3] == 4) size = 16;
            else if (reply[3] == 3) size = read(in, 1)[0] & 255;
            else throw failed();
            read(in, size + 2);
            check(deadlineNanos);
            socket.setSoTimeout(0);
            connected = true;
            return socket;
        } finally {
            if (!connected) { release(socket); socket.close(); }
        }
    }

    void release(Socket socket) { synchronized (sockets) { sockets.remove(socket); } }

    private Socket authenticated(long deadline) throws Exception {
        check(deadline);
        Socket socket = new Socket();
        boolean ok = false;
        try {
            int timeout = (int) Math.max(1, Math.min(500, TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())));
            socket.connect(new InetSocketAddress("127.0.0.1", port), timeout);
            socket.setSoTimeout(timeout);
            socket.setTcpNoDelay(true);
            InputStream in = socket.getInputStream(); OutputStream out = socket.getOutputStream();
            out.write(new byte[]{5, 1, 2}); out.flush();
            byte[] greeting = read(in, 2);
            if (greeting[0] != 5 || greeting[1] != 2) throw failed();
            out.write(1); out.write(username.length); out.write(username); out.write(password.length); out.write(password); out.flush();
            byte[] auth = read(in, 2);
            if (auth[0] != 1 || auth[1] != 0) throw failed();
            check(deadline);
            ok = true;
            return socket;
        } finally { if (!ok) socket.close(); }
    }

    JSONObject configuration() throws Exception {
        JSONObject settings = new JSONObject().put("auth", "password").put("udp", false).put("ip", "127.0.0.1")
                .put("accounts", new JSONArray().put(new JSONObject().put("user", new String(username, StandardCharsets.US_ASCII))
                        .put("pass", new String(password, StandardCharsets.US_ASCII))));
        JSONObject inbound = new JSONObject().put("tag", "bypass").put("listen", "127.0.0.1").put("port", port)
                .put("protocol", "socks").put("settings", settings).put("sniffing", new JSONObject().put("enabled", false));
        JSONArray ips = new JSONArray(); for (String ip : DC_IPS) ips.put(ip + "/32");
        JSONObject allow = new JSONObject().put("type", "field").put("inboundTag", new JSONArray().put("bypass"))
                .put("network", "tcp").put("ip", ips).put("port", "443").put("outboundTag", "vless");
        JSONObject deny = new JSONObject().put("type", "field").put("inboundTag", new JSONArray().put("bypass"))
                .put("outboundTag", "deny");
        return new JSONObject().put("log", new JSONObject().put("loglevel", "none").put("access", "none").put("error", "none"))
                .put("inbounds", new JSONArray().put(inbound))
                .put("outbounds", new JSONArray().put(new JSONObject().put("tag", "deny").put("protocol", "blackhole")).put(lease.outbound()))
                .put("routing", new JSONObject().put("domainStrategy", "AsIs").put("rules", new JSONArray().put(allow).put(deny)));
    }

    private void check(long deadline) throws Exception {
        if (closed.get() || cancelled.getAsBoolean() || !lease.holds() || Thread.currentThread().isInterrupted()
                || System.nanoTime() >= deadline || (process != null && !isAlive())) throw failed();
    }
    private void drain() {
        Thread thread = new Thread(() -> {
            try (InputStream in = process.getInputStream()) { byte[] buffer = new byte[4096]; while (in.read(buffer) != -1) {} }
            catch (Exception ignored) {} finally { close(); }
        }, "bypass-vless-drain"); thread.setDaemon(true); thread.start();
    }
    private void watch() {
        Thread thread = new Thread(() -> {
            try {
                while (isAlive()) {
                    final long left = lease.refreshAtMs() - VlessLeaseAuth.now();
                    if (left <= 0) FGBypassVless.renewSoon();
                    Thread.sleep(left <= 0 ? 15_000L : Math.max(250L, Math.min(30_000L, left)));
                }
            } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            finally { close(); }
        }, "bypass-vless-lease"); thread.setDaemon(true); thread.start();
    }
    @Override public void close() {
        if (!closed.compareAndSet(false, true)) return;
        synchronized (sockets) { for (Socket socket : sockets) try { socket.close(); } catch (Exception ignored) {} sockets.clear(); }
        Process current = process;
        if (current != null) {
            current.destroy();
            Thread reaper = new Thread(() -> {
                try { if (android.os.Build.VERSION.SDK_INT >= 26 && !current.waitFor(250, TimeUnit.MILLISECONDS)) current.destroyForcibly(); }
                catch (InterruptedException e) { current.destroyForcibly(); Thread.currentThread().interrupt(); }
                try { current.getInputStream().close(); current.getOutputStream().close(); } catch (Exception ignored) {}
            }, "bypass-vless-stop");
            reaper.setDaemon(true);
            reaper.start();
        }
        config.delete();
        java.util.Arrays.fill(username, (byte)0); java.util.Arrays.fill(password, (byte)0);
    }
    private static byte[] read(InputStream in, int size) throws Exception {
        byte[] data = new byte[size]; int offset = 0;
        while (offset < size) { int n = in.read(data, offset, size - offset); if (n < 0) throw failed(); offset += n; }
        return data;
    }
    private static java.io.IOException failed() { return new java.io.IOException("secure bypass connection unavailable"); }
}
