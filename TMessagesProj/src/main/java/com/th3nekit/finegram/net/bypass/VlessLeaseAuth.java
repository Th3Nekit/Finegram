/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.net.bypass;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONObject;
import org.telegram.messenger.UserConfig;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

public final class VlessLeaseAuth {
    private static final String ENDPOINT = "https://fin.th3web.com/finegram/bypass/vless/lease";
    private static final String VERIFY_KEY = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEe8ohzwDwv7CtJSfFnoGaDwbBFWX6Jm+KbARsfT4xYf18ljtK7oai5rt0n9Y3vCYDnXuAqUnLvFLTjo1K3pM79w==";
    private static final String SIGNING_KEY = "finegram_vless_signing";
    private static final String ACCOUNT_KEY = "finegram_vless_account";
    private static final Object KEYS = new Object();
    private static final ConcurrentHashMap<Integer, Cached> cache = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Integer, AtomicLong> generations = new ConcurrentHashMap<>();
    private static final ScheduledExecutorService cancellations = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "vless-auth");
        thread.setDaemon(true);
        return thread;
    });

    private static final java.util.concurrent.locks.ReentrantLock FLIGHT = new java.util.concurrent.locks.ReentrantLock();
    private static volatile long clockOffsetMs;

    private VlessLeaseAuth() {}

    static long now() {
        return System.currentTimeMillis() + clockOffsetMs;
    }

    public static void clearAccount(int account) {
        generations.computeIfAbsent(account, key -> new AtomicLong()).incrementAndGet();
        cache.remove(account);
    }

    public static VlessLease acquire(int account, String location, BooleanSupplier cancelled) throws Exception {
        while (!FLIGHT.tryLock(100, TimeUnit.MILLISECONDS)) {
            if (cancelled.getAsBoolean()) throw unavailable();
        }
        try {
            return acquire(account, location, cancelled, true);
        } catch (ClockSkew skew) {
            return acquire(account, location, cancelled, false);
        } finally {
            FLIGHT.unlock();
        }
    }

    private static VlessLease acquire(int account, String location, BooleanSupplier cancelled, boolean correctClock) throws Exception {
        long owner = UserConfig.getInstance(account).getClientUserId();
        long generation = generations.computeIfAbsent(account, key -> new AtomicLong()).get();
        BooleanSupplier invalid = () -> cancelled.getAsBoolean()
                || !UserConfig.getInstance(account).isClientActivated()
                || UserConfig.getInstance(account).getClientUserId() != owner
                || generations.get(account).get() != generation;
        if (owner == 0 || invalid.getAsBoolean()) throw unavailable();
        Cached previous = cache.get(account);
        if (previous != null && previous.owner == owner && previous.location.equals(location)
                && previous.lease.isValid() && now() < previous.lease.refreshAtMs()) return previous.lease;

        JSONObject request = request(owner);
        if (invalid.getAsBoolean()) throw unavailable();
        HttpsURLConnection connection = null;
        ScheduledFuture<?> watcher = null;
        try {
            URL url = new URL(ENDPOINT);
            connection = (HttpsURLConnection) url.openConnection();
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, null, new SecureRandom());
            connection.setSSLSocketFactory(new ModernTls(context.getSocketFactory()));
            connection.setHostnameVerifier((hostname, session) -> {
                if (!url.getHost().equals(hostname)) return false;
                try { return matches(hostname, (X509Certificate) session.getPeerCertificates()[0]); }
                catch (Exception e) { return false; }
            });
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(7000);
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            byte[] body = request.toString().getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(body.length);
            HttpsURLConnection current = connection;
            watcher = cancellations.scheduleWithFixedDelay(() -> {
                if (invalid.getAsBoolean()) current.disconnect();
            }, 0, 150, TimeUnit.MILLISECONDS);
            try (java.io.OutputStream output = connection.getOutputStream()) { output.write(body); }
            if (invalid.getAsBoolean()) throw unavailable();
            int status = connection.getResponseCode();
            if (status == 400 && correctClock && adoptServerClock(connection)) throw new ClockSkew();
            if (status != 200) throw unavailable();
            long serverDate = connection.getDate();
            if (serverDate > 0) {
                long offset = serverDate - System.currentTimeMillis();
                if (Math.abs(offset) > 60_000) clockOffsetMs = offset;
            }
            byte[] bytes;
            try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[2048];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (invalid.getAsBoolean() || output.size() + count > 16384) throw unavailable();
                    output.write(buffer, 0, count);
                }
                bytes = output.toByteArray();
            }
            String json = verifyResponse(bytes);
            if (invalid.getAsBoolean()) throw unavailable();
            VlessLease lease = VlessLease.parse(json);
            Cached fresh = new Cached(owner, location, lease);
            if (invalid.getAsBoolean() || !lease.isValid()) throw unavailable();
            cache.put(account, fresh);
            if (invalid.getAsBoolean()) {
                cache.remove(account, fresh);
                throw unavailable();
            }
            return lease;
        } catch (ClockSkew skew) {
            throw skew;
        } catch (Exception e) {
            throw unavailable();
        } finally {
            if (watcher != null) watcher.cancel(false);
            if (connection != null) connection.disconnect();
        }
    }

    private static boolean adoptServerClock(HttpsURLConnection connection) {
        try (InputStream input = connection.getErrorStream()) {
            if (input == null) return false;
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[512];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (output.size() + count > 2048) return false;
                output.write(buffer, 0, count);
            }
            JSONObject error = new JSONObject(new String(output.toByteArray(), StandardCharsets.UTF_8));
            if (!"clock_skew".equals(error.optString("error"))) return false;
            long serverTime = error.optLong("server_time", 0);
            if (serverTime <= 0) return false;
            clockOffsetMs = serverTime * 1000 - System.currentTimeMillis();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static final class ClockSkew extends Exception {
        ClockSkew() {
            super("clock_skew", null, false, false);
        }
    }

    private static String verifyResponse(byte[] bytes) throws Exception {
        if (bytes == null || bytes.length > 16384) throw unavailable();
        JSONObject envelope = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
        Object schema = envelope.get("schema");
        if (envelope.length() != 3 || !(schema instanceof Integer || schema instanceof Long)
                || ((Number) schema).longValue() != 1) throw unavailable();
        byte[] payload = Base64.decode(envelope.getString("payload"), Base64.URL_SAFE | Base64.NO_WRAP);
        byte[] signature = Base64.decode(envelope.getString("signature"), Base64.DEFAULT);
        if (payload.length > 8192 || signature.length > 80 || signature.length < 8) throw unavailable();
        Signature verifier = Signature.getInstance("SHA256withECDSA");
        verifier.initVerify(KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(Base64.decode(VERIFY_KEY, Base64.DEFAULT))));
        verifier.update(payload);
        if (!verifier.verify(signature)) throw unavailable();
        return new String(payload, StandardCharsets.UTF_8);
    }

    private static JSONObject request(long owner) throws Exception {
        synchronized (KEYS) {
            KeyStore keys = KeyStore.getInstance("AndroidKeyStore");
            keys.load(null);
            if (!keys.containsAlias(SIGNING_KEY)) {
                KeyPairGenerator generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore");
                generator.initialize(new KeyGenParameterSpec.Builder(SIGNING_KEY, KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                        .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
                        .setDigests(KeyProperties.DIGEST_SHA256).build());
                generator.generateKeyPair();
            }
            if (!keys.containsAlias(ACCOUNT_KEY)) {
                KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore");
                generator.init(new KeyGenParameterSpec.Builder(ACCOUNT_KEY, KeyProperties.PURPOSE_SIGN)
                        .setDigests(KeyProperties.DIGEST_SHA256).build());
                generator.generateKey();
            }
            String publicKey = Base64.encodeToString(keys.getCertificate(SIGNING_KEY).getPublicKey().getEncoded(), Base64.NO_WRAP);
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init((SecretKey) keys.getKey(ACCOUNT_KEY, null));
            String accountTag = hex(mac.doFinal(Long.toString(owner).getBytes(StandardCharsets.UTF_8)));
            byte[] nonceBytes = new byte[16];
            new SecureRandom().nextBytes(nonceBytes);
            String nonce = hex(nonceBytes);
            long timestamp = now() / 1000;
            String data = "FGVLESS1\n" + publicKey + "\n" + accountTag + "\n" + nonce + "\n" + timestamp;
            Signature signer = Signature.getInstance("SHA256withECDSA");
            signer.initSign((PrivateKey) keys.getKey(SIGNING_KEY, null));
            signer.update(data.getBytes(StandardCharsets.UTF_8));
            return new JSONObject().put("schema", 1).put("public_key", publicKey).put("account_tag", accountTag)
                    .put("nonce", nonce).put("timestamp", timestamp)
                    .put("signature", Base64.encodeToString(signer.sign(), Base64.NO_WRAP));
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) result.append(Character.forDigit((value >>> 4) & 15, 16)).append(Character.forDigit(value & 15, 16));
        return result.toString();
    }

    private static boolean matches(String hostname, X509Certificate certificate) throws Exception {
        Collection<List<?>> names = certificate.getSubjectAlternativeNames();
        if (names == null) return false;
        for (List<?> entry : names) {
            if (entry.size() < 2 || !Integer.valueOf(2).equals(entry.get(0)) || !(entry.get(1) instanceof String)) continue;
            String name = ((String) entry.get(1)).toLowerCase(java.util.Locale.ROOT);
            if (hostname.equals(name)) return true;
            if (name.startsWith("*.") && hostname.endsWith(name.substring(1))) {
                String label = hostname.substring(0, hostname.length() - name.length() + 1);
                if (!label.isEmpty() && label.indexOf('.') < 0) return true;
            }
        }
        return false;
    }

    private static IOException unavailable() { return new IOException("VLESS authorization unavailable"); }

    private static final class Cached {
        final long owner;
        final String location;
        final VlessLease lease;
        Cached(long owner, String location, VlessLease lease) {
            this.owner = owner; this.location = location; this.lease = lease;
        }
    }

    private static final class ModernTls extends SSLSocketFactory {
        private final SSLSocketFactory delegate;
        ModernTls(SSLSocketFactory delegate) { this.delegate = delegate; }
        private Socket secure(Socket socket) throws IOException {
            if (!(socket instanceof SSLSocket)) throw unavailable();
            SSLSocket ssl = (SSLSocket) socket;
            ArrayList<String> protocols = new ArrayList<>();
            for (String protocol : ssl.getSupportedProtocols()) {
                if (protocol.equals("TLSv1.3") || protocol.equals("TLSv1.2")) protocols.add(protocol);
            }
            if (protocols.isEmpty()) { socket.close(); throw unavailable(); }
            ssl.setEnabledProtocols(protocols.toArray(new String[0]));
            return socket;
        }
        @Override public String[] getDefaultCipherSuites() { return delegate.getDefaultCipherSuites(); }
        @Override public String[] getSupportedCipherSuites() { return delegate.getSupportedCipherSuites(); }
        @Override public Socket createSocket() throws IOException { return secure(delegate.createSocket()); }
        @Override public Socket createSocket(Socket socket, String host, int port, boolean close) throws IOException { return secure(delegate.createSocket(socket, host, port, close)); }
        @Override public Socket createSocket(String host, int port) throws IOException { return secure(delegate.createSocket(host, port)); }
        @Override public Socket createSocket(String host, int port, InetAddress local, int localPort) throws IOException { return secure(delegate.createSocket(host, port, local, localPort)); }
        @Override public Socket createSocket(InetAddress host, int port) throws IOException { return secure(delegate.createSocket(host, port)); }
        @Override public Socket createSocket(InetAddress host, int port, InetAddress local, int localPort) throws IOException { return secure(delegate.createSocket(host, port, local, localPort)); }
    }
}
