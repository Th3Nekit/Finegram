/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.net.bypass;

import android.content.SharedPreferences;

import org.json.JSONObject;
import org.telegram.messenger.UserConfig;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.concurrent.atomic.AtomicBoolean;

public final class WaylineAuth {

    private static final String[] SESSION_URLS = {
            "https://fin.th3web.com/api/v2/wl/finegram/session",
            "https://led.th3web.com/api/v2/wl/finegram/session",
    };
    private static final String PREF_SESSION = "wl_fg_session";
    private static final String PREF_EXPIRY = "wl_fg_expiry";
    private static final long REFRESH_MARGIN_SEC = 3600L;
    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int READ_TIMEOUT_MS = 6000;
    private static final long[] FAIL_BACKOFF_MS = {10_000L, 20_000L, 45_000L};
    private static final SecureRandom RNG = new SecureRandom();
    private static final Object LOCK = new Object();
    private static final AtomicBoolean prefetching = new AtomicBoolean(false);

    private static volatile String cachedSession;
    private static volatile long cachedExpirySec;
    private static volatile long nextRetryAtMs;
    private static volatile int consecutiveFails;

    private WaylineAuth() {
    }

    public static void prefetchAsync() {
        String current = validCached();
        if (current != null) {
            return;
        }
        if (!prefetching.compareAndSet(false, true)) {
            return;
        }
        Thread worker = new Thread(() -> {
            try {
                refresh();
            } catch (Throwable ignored) {
            } finally {
                prefetching.set(false);
            }
        }, "fg-wayline-auth");
        worker.setDaemon(true);
        worker.start();
    }

    static void resetBackoff() {
        consecutiveFails = 0;
        nextRetryAtMs = 0L;
    }

    static void invalidate(String rejectedSession) {
        synchronized (LOCK) {
            if (!rejectedSession.equals(cachedSession)) return;
            cachedSession = null;
            cachedExpirySec = 0L;
            nextRetryAtMs = 0L;
            SharedPreferences.Editor ed = FGBypassConfig.editor();
            ed.remove(PREF_SESSION);
            ed.remove(PREF_EXPIRY);
            ed.apply();
        }
    }

    static String getSession() throws IOException {
        String ready = validCached();
        if (ready != null) {
            return ready;
        }
        final String expiring = cachedSession;
        if (expiring != null && !expiring.isEmpty() && System.currentTimeMillis() / 1000L + 60L < cachedExpirySec) {
            prefetchAsync();
            return expiring;
        }
        return refresh();
    }

    private static String refresh() throws IOException {
        synchronized (LOCK) {
            String ready = validCached();
            if (ready != null) {
                return ready;
            }
            long nowMs = android.os.SystemClock.elapsedRealtime();
            if (nowMs < nextRetryAtMs) {
                throw new IOException("wayline auth backoff");
            }
            IOException lastErr = null;
            long uid = resolveUid();
            String installId = DomainPool.installId();
            for (String url : SESSION_URLS) {
                try {
                    SessionResult res = requestSession(url, uid, installId, System.currentTimeMillis() / 1000L, true);
                    saveSession(res.session, res.expiry);
                    resetBackoff();
                    return res.session;
                } catch (IOException e) {
                    lastErr = e;
                }
            }
            int idx = Math.min(consecutiveFails, FAIL_BACKOFF_MS.length - 1);
            consecutiveFails = Math.min(consecutiveFails + 1, FAIL_BACKOFF_MS.length);
            nextRetryAtMs = android.os.SystemClock.elapsedRealtime() + FAIL_BACKOFF_MS[idx];
            throw lastErr != null ? lastErr : new IOException("wayline auth unavailable");
        }
    }

    private static String validCached() {
        long now = System.currentTimeMillis() / 1000L;
        String sess = cachedSession;
        long exp = cachedExpirySec;
        if (sess == null || sess.isEmpty()) {
            SharedPreferences prefs = FGBypassConfig.prefs();
            sess = prefs.getString(PREF_SESSION, null);
            exp = prefs.getLong(PREF_EXPIRY, 0L);
            if (sess != null && !sess.isEmpty()) {
                cachedSession = sess;
                cachedExpirySec = exp;
            }
        }
        if (sess != null && !sess.isEmpty() && now + REFRESH_MARGIN_SEC < exp) {
            return sess;
        }
        return null;
    }

    private static void saveSession(String session, long expiry) {
        cachedSession = session;
        cachedExpirySec = expiry;
        FGBypassConfig.editor()
                .putString(PREF_SESSION, session)
                .putLong(PREF_EXPIRY, expiry)
                .apply();
    }

    private static long resolveUid() {
        try {
            UserConfig uc = UserConfig.getInstance(UserConfig.selectedAccount);
            long uid = uc != null ? uc.getClientUserId() : 0L;
            if (uid > 0L) {
                return uid;
            }
        } catch (Throwable ignored) {
        }
        String iid = DomainPool.installId();
        long h = 0x517CC1B727220A95L;
        for (int i = 0; i < iid.length(); i++) {
            h = (h * 31L) ^ iid.charAt(i);
        }
        long pos = Math.abs(h & 0x7FFFFFFFL);
        return Math.max(100_000L, pos);
    }

    private static String randomHex16Bytes() {
        byte[] b = new byte[16];
        RNG.nextBytes(b);
        StringBuilder sb = new StringBuilder(32);
        for (byte x : b) {
            sb.append(Character.forDigit((x >>> 4) & 0xF, 16));
            sb.append(Character.forDigit(x & 0xF, 16));
        }
        return sb.toString();
    }

    private static final class SessionResult {
        final String session;
        final long expiry;

        SessionResult(String session, long expiry) {
            this.session = session;
            this.expiry = expiry;
        }
    }

    private static SessionResult requestSession(String endpoint, long uid, String installId,
                                                long timestamp, boolean allowSkewRetry) throws IOException {
        HttpURLConnection conn = null;
        try {
            JSONObject bodyJson = new JSONObject();
            bodyJson.put("schema", 1);
            bodyJson.put("uid", uid);
            bodyJson.put("install_id", installId);
            bodyJson.put("nonce", randomHex16Bytes());
            bodyJson.put("timestamp", timestamp);
            byte[] rawBody = bodyJson.toString().getBytes(StandardCharsets.UTF_8);

            conn = (HttpURLConnection) new URL(endpoint).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setDoOutput(true);
            conn.setUseCaches(false);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("Accept", "application/json");
            try (OutputStream os = conn.getOutputStream()) {
                os.write(rawBody);
            }

            int code = conn.getResponseCode();
            InputStream is = code >= 200 && code < 400 ? conn.getInputStream() : conn.getErrorStream();
            String respText = readAllText(is);
            JSONObject json = respText.isEmpty() ? new JSONObject() : new JSONObject(respText);

            if (code == 400 && allowSkewRetry && "clock_skew".equals(json.optString("detail"))) {
                long serverTime = json.optLong("server_time", 0L);
                if (serverTime > 0L) {
                    return requestSession(endpoint, uid, installId, serverTime, false);
                }
            }
            if (code != 200) {
                throw new IOException("session HTTP " + code);
            }
            JSONObject base = json.optJSONObject("base");
            if (base == null) {
                throw new IOException("missing base cred");
            }
            String sess = base.optString("session", "");
            long expiry = base.optLong("expiry", 0L);
            if (sess.isEmpty()) {
                throw new IOException("empty session");
            }
            return new SessionResult(sess, expiry);
        } catch (IOException e) {
            throw e;
        } catch (Throwable t) {
            throw new IOException("session parse error", t);
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static String readAllText(InputStream is) throws IOException {
        if (is == null) {
            return "";
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream(512);
        byte[] buf = new byte[512];
        int n;
        while ((n = is.read(buf)) > 0) {
            baos.write(buf, 0, n);
        }
        return baos.toString("UTF-8");
    }
}
