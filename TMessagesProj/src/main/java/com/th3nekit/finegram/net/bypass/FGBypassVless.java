/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.net.bypass;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.UserConfig;

import java.io.File;
import java.net.Socket;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

public final class FGBypassVless {
    public interface LeaseProvider {
        VlessLease acquire(int account, String locationId, BooleanSupplier cancelled) throws Exception;
    }
    private static final Object LOCK = new Object();
    private static final AtomicLong generation = new AtomicLong();
    private static volatile LeaseProvider provider = VlessLeaseAuth::acquire;
    private static volatile VlessXray session;
    private static volatile VlessXray checking;
    private static volatile int leaseAccount = -1;
    private static volatile long leaseOwner;
    private static volatile String leaseLocation = "";
    private static volatile String state = "unavailable";
    private static volatile int probeLatencyMs;
    private static volatile long lastHealthyAt;
    private static volatile boolean suspect;
    private static volatile long failedAtMs;
    private static volatile long retriedAtMs;
    private static final long RETRY_GAP_MS = 30_000L;
    private static final long FALLBACK_COOLDOWN_MS = 60_000L;
    private static final long IDLE_VERIFY_NANOS = TimeUnit.SECONDS.toNanos(20);
    private static final java.util.concurrent.atomic.AtomicBoolean warming = new java.util.concurrent.atomic.AtomicBoolean();
    private static final java.util.concurrent.ExecutorService WARM = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "bypass-vless-warm");
        thread.setDaemon(true);
        return thread;
    });

    public static void setLeaseProvider(LeaseProvider value) {
        provider = value;
        stop();
    }

    public static void clearAccount(int account) {
        if (leaseAccount == account || UserConfig.selectedAccount == account) stop();
    }

    static void renewSoon() {
        prewarm(false);
    }

    public static void stop() {
        generation.incrementAndGet();
        VlessXray busy = checking;
        if (busy != null) busy.close();
        synchronized (LOCK) {
            VlessXray old = session; session = null;
            leaseAccount = -1; leaseOwner = 0; leaseLocation = ""; state = "unavailable"; probeLatencyMs = 0;
            suspect = false; failedAtMs = 0; retriedAtMs = 0;
            if (old != null) old.close();
        }
    }

    static boolean onFallback() {
        long at = failedAtMs;
        if (at == 0) return false;
        if (android.os.SystemClock.elapsedRealtime() - at < FALLBACK_COOLDOWN_MS) return true;
        VlessXray current = session;
        return current == null || !current.isAlive();
    }

    static void retryInBackground() {
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - retriedAtMs < RETRY_GAP_MS) return;
        retriedAtMs = now;
        prewarm(true);
    }

    static void suspect() {
        suspect = true;
    }

    static void noteUnanswered(long livedMs) {
        if (livedMs < 5_000L || System.nanoTime() - lastHealthyAt < TimeUnit.SECONDS.toNanos(10)) return;
        markFailed();
    }

    static void markFailed() {
        generation.incrementAndGet();
        synchronized (LOCK) {
            VlessXray old = session;
            session = null;
            state = "unavailable";
            suspect = false;
            failedAtMs = android.os.SystemClock.elapsedRealtime();
            if (old != null) old.close();
        }
    }

    private static void failed(long token, BooleanSupplier cancelled) {
        if (generation.get() != token || cancelled.getAsBoolean()) return;
        failedAtMs = android.os.SystemClock.elapsedRealtime();
    }

    private static void recovered() {
        suspect = false;
        failedAtMs = 0;
    }

    public static String state() {
        VlessXray current = session;
        if (current != null) return current.isAlive() ? "connected" : "unavailable";
        return state;
    }

    public static int probeLatencyMs() {
        VlessXray current = session;
        return current != null && current.isAlive() ? probeLatencyMs : 0;
    }

    public static void noteHealthy() {
        lastHealthyAt = System.nanoTime();
    }

    public static void prewarm(boolean verify) {
        if (!FGBypassConfig.enabled || FGBypassConfig.source == FGBypassConfig.SOURCE_TGWS) return;
        if (!warming.compareAndSet(false, true)) return;
        try {
            WARM.execute(() -> {
                try {
                    int dc = FGBypassConfig.lastDc > 0 ? FGBypassConfig.lastDc : 2;
                    ensure(dc, System.nanoTime() + TimeUnit.SECONDS.toNanos(12), () -> false, verify);
                } catch (Exception ignored) {
                } finally {
                    warming.set(false);
                }
            });
        } catch (RuntimeException e) {
            warming.set(false);
        }
    }

    private static final class Ready {
        final VlessXray process;
        final BooleanSupplier cancelled;
        final long token;
        Ready(VlessXray process, BooleanSupplier cancelled, long token) {
            this.process = process; this.cancelled = cancelled; this.token = token;
        }
    }

    private static Ready ensure(int dc, long deadline, BooleanSupplier routeCancelled, boolean verify) throws Exception {
        if (!FGBypassConfig.enabled || FGBypassConfig.source == FGBypassConfig.SOURCE_TGWS) throw unavailable();
        VlessXray.target(dc);
        int account = leaseAccount;
        VlessXray running = session;
        if (running == null || !running.isAlive() || account < 0 || !UserConfig.getInstance(account).isClientActivated()
                || UserConfig.getInstance(account).getClientUserId() != leaseOwner) account = UserConfig.selectedAccount;
        return ensure(account, dc, deadline, routeCancelled, verify);
    }

    private static Ready ensure(int account, int dc, long deadline, BooleanSupplier routeCancelled, boolean verify) throws Exception {
        if (!UserConfig.getInstance(account).isClientActivated()) throw unavailable();
        long owner = UserConfig.getInstance(account).getClientUserId();
        if (owner == 0) throw unavailable();
        String location = FGBypassLocations.selectedId();
        long token = generation.get();
        LeaseProvider acquisition = provider;
        BooleanSupplier cancelled = () -> routeCancelled.getAsBoolean() || generation.get() != token
                || provider != acquisition
                || !UserConfig.getInstance(account).isClientActivated()
                || UserConfig.getInstance(account).getClientUserId() != owner
                || !FGBypassConfig.enabled || FGBypassConfig.source == FGBypassConfig.SOURCE_TGWS
                || !location.equals(FGBypassLocations.selectedId());
        if (acquisition == null || cancelled.getAsBoolean() || System.nanoTime() >= deadline) throw unavailable();
        VlessLease lease;
        try {
            VlessXray warm = session;
            if (warm == null || !warm.isAlive()) state = "authorizing";
            lease = acquisition.acquire(account, location, () -> cancelled.getAsBoolean() || System.nanoTime() >= deadline);
            if (lease == null || !lease.isValid() || cancelled.getAsBoolean() || System.nanoTime() >= deadline) throw unavailable();
        } catch (Exception e) {
            VlessXray warm = session;
            if (warm != null && warm.isAlive() && leaseAccount == account && leaseOwner == owner
                    && leaseLocation.equals(location) && !cancelled.getAsBoolean() && System.nanoTime() < deadline) {
                lease = warm.lease();
            } else {
                if (generation.get() == token) state = "unavailable";
                failed(token, cancelled);
                throw unavailable();
            }
        }
        VlessXray current;
        synchronized (LOCK) {
            if (cancelled.getAsBoolean() || System.nanoTime() >= deadline) throw unavailable();
            current = session;
            boolean reuse = current != null && leaseAccount == account && leaseOwner == owner
                    && leaseLocation.equals(location) && current.matches(lease);
            if (reuse) {
                current.adopt(lease);
            }
            if (reuse && (suspect || verify && System.nanoTime() - lastHealthyAt > IDLE_VERIFY_NANOS)) {
                checking = current;
                try {
                    VlessMtprotoProbe.verify(current, dc, Math.min(deadline, System.nanoTime() + TimeUnit.SECONDS.toNanos(4)), cancelled);
                    noteHealthy();
                    recovered();
                } catch (Exception stale) {
                    reuse = false;
                } finally {
                    checking = null;
                }
            }
            if (!reuse) {
                if (current != null) current.close();
                session = null;
                leaseAccount = account; leaseOwner = owner; leaseLocation = location;
                state = "connecting";
                File binary = new File(ApplicationLoader.applicationContext.getApplicationInfo().nativeLibraryDir, "libxray.so");
                File directory = new File(ApplicationLoader.applicationContext.getCacheDir(), "bypass-vless");
                File legacy = android.os.Build.VERSION.SDK_INT < 26
                        ? new File(android.os.Environment.getRootDirectory(), "bin") : null;
                current = null;
                try {
                    current = VlessXray.start(binary, directory, lease, cancelled, deadline, legacy);
                    if (cancelled.getAsBoolean()) { current.close(); throw unavailable(); }
                    checking = current;
                    if (cancelled.getAsBoolean()) { current.close(); throw unavailable(); }
                    long probeStarted = System.nanoTime();
                    VlessMtprotoProbe.verify(current, dc, deadline, cancelled);
                    probeLatencyMs = (int) Math.max(1, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - probeStarted));
                    if (cancelled.getAsBoolean()) { current.close(); throw unavailable(); }
                    session = current;
                    noteHealthy();
                    recovered();
                    state = "connected";
                } catch (Exception e) {
                    if (current != null) current.close();
                    state = "unavailable";
                    failed(token, cancelled);
                    throw unavailable();
                } finally {
                    checking = null;
                }
            }
        }
        return new Ready(current, cancelled, token);
    }

    static Connection connect(int dc, long deadline, BooleanSupplier routeCancelled) throws Exception {
        Ready ready = ensure(dc, deadline, routeCancelled, false);
        Socket socket;
        try { socket = ready.process.connect(dc, deadline); }
        catch (Exception e) {
            if (generation.get() == ready.token) state = "unavailable";
            suspect = true;
            failed(ready.token, ready.cancelled);
            throw unavailable();
        }
        if (ready.cancelled.getAsBoolean()) { ready.process.release(socket); socket.close(); throw unavailable(); }
        state = "connected";
        return new Connection(ready.process, socket, ready.cancelled);
    }

    static final class Connection implements AutoCloseable {
        final VlessXray process;
        final Socket socket;
        final BooleanSupplier cancelled;
        Connection(VlessXray process, Socket socket, BooleanSupplier cancelled) {
            this.process = process; this.socket = socket; this.cancelled = cancelled;
        }
        @Override public void close() {
            process.release(socket);
            try { socket.close(); } catch (Exception ignored) {}
        }
    }
    private static java.io.IOException unavailable() { return new java.io.IOException("secure bypass unavailable"); }
    private FGBypassVless() {}
}
