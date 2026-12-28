/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 *
 * Connection scheme and domain list format follow tg-ws-proxy (MIT, Copyright (c) 2026 Flowseal).
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.net.bypass;

import android.content.SharedPreferences;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public final class TgwsDomains {

    private static final String[] BUILT_IN = {
            "virkgj.com",
            "vmmzovy.com",
            "mkuosckvso.com",
            "zaewayzmplad.com",
            "twdmbzcm.com",
            "awzwsldi.com",
            "clngqrflngqin.com",
            "tjacxbqtj.com",
            "bxaxtxmrw.com",
            "dmohrsgmohcrwb.com",
            "vwbmtmoi.com",
            "khgrre.com",
            "ulihssf.com",
            "tmhqsdqmfpmk.com",
            "xwuwoqbm.com",
            "orgcnunpj.com",
            "zhkuldz.com",
            "zypoljnslxa.com",
            "efabnxaowuzs.com",
            "zaftuzsftqdq.com",
    };

    private static final String[] REMOTE_SOURCES = {
            "https://raw.githubusercontent.com/Flowseal/tg-ws-proxy/main/.github/cfproxy-domains.txt",
            "https://raw.githubusercontent.com/oruviyex18/AndMTProto/main/.github/cfproxy-domains.txt",
            "https://raw.githubusercontent.com/spatiumstas/tg-ws-proxy-go/main-go/.github/cfproxy-domains.txt",
            "https://th3web.com/finegram/ws-domains.txt",
    };

    private static final String GITHUB_RAW_FALLBACK_IP = "185.199.109.133";

    private static final String KEY_LIST = "tgws_domains";
    private static final String KEY_FETCHED = "tgws_domains_at";

    private static final long REFRESH_INTERVAL_MS = 2L * 60 * 60 * 1000;

    private static final long RETRY_INTERVAL_MS = 15L * 60 * 1000;
    private static final int FETCH_TIMEOUT_MS = 5_000;

    private static final int MIN_VALID = 3;

    private static final AtomicBoolean fetching = new AtomicBoolean(false);
    private static final AtomicBoolean launchRefreshDone = new AtomicBoolean(false);

    private static volatile List<String> cached;
    private static volatile long triedAt;

    private TgwsDomains() {}

    public static List<String> ordered() {
        List<String> all = decoded();
        if (all.isEmpty()) return all;
        int base = Math.floorMod(DomainPool.installId().hashCode(), all.size());
        List<String> out = new ArrayList<>(all.size());
        for (int i = 0; i < all.size(); i++) {
            out.add(all.get((base + i) % all.size()));
        }
        return out;
    }

    public static String hostFor(String baseDomain, int dc) {
        return "kws" + DomainPool.effectiveDc(dc) + "." + baseDomain;
    }

    private static List<String> decoded() {
        List<String> list = cached;
        if (list != null) return list;
        synchronized (TgwsDomains.class) {
            if (cached != null) return cached;
            String stored = FGBypassConfig.prefs().getString(KEY_LIST, "");
            List<String> parsed = parse(stored);
            if (parsed.size() < MIN_VALID) {
                parsed = parse(join(BUILT_IN));
            }
            cached = parsed;
            return parsed;
        }
    }

    private static String join(String[] lines) {
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            sb.append(line).append('\n');
        }
        return sb.toString();
    }

    private static List<String> parse(String body) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (body == null || body.isEmpty()) return new ArrayList<>(out);
        for (String raw : body.split("\n")) {
            String line = raw.trim();
            if (line.isEmpty() || line.charAt(0) == '#') continue;
            String domain = decode(line);
            if (domain != null) out.add(domain);
        }
        return new ArrayList<>(out);
    }

    static String decode(String source) {
        String line = source.trim().toLowerCase(java.util.Locale.ROOT);
        if (!line.endsWith(".com")) {
            return line.endsWith(".co.uk") ? line : null;
        }
        String body = line.substring(0, line.length() - 4);
        int shift = 0;
        for (int i = 0; i < body.length(); i++) {
            if (Character.isLetter(body.charAt(i))) shift++;
        }
        StringBuilder out = new StringBuilder(body.length() + 6);
        for (int i = 0; i < body.length(); i++) {
            char c = body.charAt(i);
            if (c >= 'a' && c <= 'z') {
                out.append((char) (Math.floorMod(c - 'a' - shift, 26) + 'a'));
            } else {
                out.append(c);
            }
        }
        out.append(".co.uk");
        String decoded = out.toString();
        return decoded.length() > ".co.uk".length() ? decoded : null;
    }

    public static void refreshOnLaunchAsync() {
        if (!launchRefreshDone.compareAndSet(false, true)) {
            refreshIfStale();
            return;
        }
        startRefresh(FGBypassConfig.prefs(), System.currentTimeMillis());
    }

    public static void refreshIfStale() {
        if (triedAt != 0L && android.os.SystemClock.elapsedRealtime() - triedAt < RETRY_INTERVAL_MS) return;
        SharedPreferences prefs = FGBypassConfig.prefs();
        long last = prefs.getLong(KEY_FETCHED, 0);
        long now = System.currentTimeMillis();
        if (now - last < REFRESH_INTERVAL_MS && now >= last) return;
        startRefresh(prefs, now);
    }

    private static void startRefresh(SharedPreferences prefs, long now) {
        if (!fetching.compareAndSet(false, true)) return;
        triedAt = android.os.SystemClock.elapsedRealtime();
        final Thread worker = new Thread(() -> {
            try {
                LinkedHashSet<String> merged = new LinkedHashSet<>();
                String nonce = Long.toHexString(System.nanoTime());
                for (String baseUrl : REMOTE_SOURCES) {
                    String url = baseUrl.contains("raw.githubusercontent.com")
                            ? baseUrl + "?r=" + nonce : baseUrl;
                    String body = fetch(url);
                    List<String> parsed = parse(body);
                    if (parsed.size() < MIN_VALID && baseUrl.contains("raw.githubusercontent.com")) {
                        body = fetchViaIp(url, GITHUB_RAW_FALLBACK_IP);
                        parsed = parse(body);
                    }
                    if (parsed.size() >= MIN_VALID) {
                        merged.addAll(parsed);
                        if (merged.size() >= 20 && baseUrl.contains("Flowseal/tg-ws-proxy")) {
                            break;
                        }
                    }
                }
                if (merged.size() >= MIN_VALID) {
                    merged.addAll(parse(join(BUILT_IN)));
                    List<String> finalList = new ArrayList<>(merged);
                    synchronized (TgwsDomains.class) {
                        cached = finalList;
                    }
                    StringBuilder persisted = new StringBuilder(finalList.size() * 20);
                    for (String d : finalList) {
                        persisted.append(d).append('\n');
                    }
                    prefs.edit().putString(KEY_LIST, persisted.toString()).putLong(KEY_FETCHED, now).apply();
                    WsBypassCore.dbg("tgws: обновлён список, доменов " + finalList.size());
                } else {
                    WsBypassCore.dbg("tgws: список не обновлён");
                }
            } catch (Throwable ignored) {
            } finally {
                fetching.set(false);
            }
        }, "tgws-domains");
        worker.setDaemon(true);
        worker.setPriority(Thread.MIN_PRIORITY);
        try {
            worker.start();
        } catch (Throwable t) {
            fetching.set(false);
        }
    }

    private static String fetchViaIp(String url, String ip) {
        java.net.Socket raw = null;
        javax.net.ssl.SSLSocket ssl = null;
        try {
            URL u = new URL(url);
            String host = u.getHost();
            String path = u.getPath() + (u.getQuery() != null ? "?" + u.getQuery() : "");
            raw = new java.net.Socket();
            raw.connect(new java.net.InetSocketAddress(ip, 443), FETCH_TIMEOUT_MS);
            raw.setSoTimeout(FETCH_TIMEOUT_MS);
            ssl = (javax.net.ssl.SSLSocket) ((javax.net.ssl.SSLSocketFactory) javax.net.ssl.SSLSocketFactory.getDefault())
                    .createSocket(raw, host, 443, true);
            ssl.startHandshake();
            if (!javax.net.ssl.HttpsURLConnection.getDefaultHostnameVerifier().verify(host, ssl.getSession())) {
                return "";
            }
            java.io.OutputStream out = ssl.getOutputStream();
            out.write(("GET " + path + " HTTP/1.0\r\nHost: " + host
                    + "\r\nAccept: text/plain\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            out.flush();
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            try (InputStream in = ssl.getInputStream()) {
                byte[] chunk = new byte[4096];
                int read;
                while ((read = in.read(chunk)) > 0 && buffer.size() < 64 * 1024) {
                    buffer.write(chunk, 0, read);
                }
            }
            String full = new String(buffer.toByteArray(), StandardCharsets.UTF_8);
            int sep = full.indexOf("\r\n\r\n");
            if (sep < 0) return "";
            String header = full.substring(0, sep);
            if (!header.contains(" 200 ")) return "";
            return full.substring(sep + 4);
        } catch (Throwable ignored) {
            return "";
        } finally {
            try { if (ssl != null) ssl.close(); } catch (Throwable ignored) {}
            try { if (raw != null) raw.close(); } catch (Throwable ignored) {}
        }
    }

    private static String fetch(String url) {
        HttpURLConnection con = null;
        try {
            con = (HttpURLConnection) new URL(url).openConnection();
            con.setConnectTimeout(FETCH_TIMEOUT_MS);
            con.setReadTimeout(FETCH_TIMEOUT_MS);
            con.setInstanceFollowRedirects(true);
            con.setRequestProperty("Accept", "text/plain");
            if (con.getResponseCode() != 200) return "";
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            try (InputStream in = con.getInputStream()) {
                byte[] chunk = new byte[4096];
                int read;
                while ((read = in.read(chunk)) > 0 && buffer.size() < 64 * 1024) {
                    buffer.write(chunk, 0, read);
                }
            }
            return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "";
        } finally {
            if (con != null) {
                try { con.disconnect(); } catch (Throwable ignored) {}
            }
        }
    }
}
