/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.net.bypass;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.InetAddress;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

public final class VlessLease {
    private static final Set<String> FIELDS = new HashSet<>(Arrays.asList(
            "schema", "expires_at", "server_ip", "port", "uuid", "security", "server_name",
            "public_key", "short_id", "fingerprint", "flow"));
    private final String ip, uuid, security, hostname, publicKey, shortId, fingerprint, flow;
    private final int port;
    private static final long GRACE_MS = 180_000L;
    private final long expiresAtMs, refreshAtMs, deadlineNanos;

    private VlessLease(JSONObject j, long now) throws Exception {
        Iterator<?> keys = j.keys();
        while (keys.hasNext()) if (!FIELDS.contains(keys.next())) throw invalid();
        if (number(j, "schema") != 1) throw invalid();
        long expires = number(j, "expires_at");
        if (expires <= now / 1000 + 5 || expires > now / 1000 + 86400) throw invalid();
        expiresAtMs = expires * 1000;
        refreshAtMs = expiresAtMs - Math.min(300_000L, (expiresAtMs - now) / 3);
        deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(expiresAtMs - now);
        ip = literalIp(string(j, "server_ip"));
        long p = number(j, "port");
        if (p < 1 || p > 65535) throw invalid();
        port = (int) p;
        uuid = string(j, "uuid").toLowerCase(Locale.ROOT);
        if (!UUID.fromString(uuid).toString().equals(uuid) || uuid.equals("00000000-0000-0000-0000-000000000000")) throw invalid();
        security = string(j, "security");
        if (!security.equals("tls") && !security.equals("reality")) throw invalid();
        hostname = string(j, "server_name").toLowerCase(Locale.ROOT);
        if (hostname.length() > 253 || !hostname.contains(".") || hostname.matches("[0-9.]+")) throw invalid();
        for (String label : hostname.split("\\.", -1)) {
            if (!label.matches("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?")) throw invalid();
        }
        flow = optional(j, "flow", "");
        if (!flow.isEmpty() && !flow.equals("xtls-rprx-vision")) throw invalid();
        fingerprint = optional(j, "fingerprint", "chrome");
        if (!Arrays.asList("chrome", "firefox", "safari", "edge").contains(fingerprint)) throw invalid();
        publicKey = optional(j, "public_key", "");
        shortId = optional(j, "short_id", "");
        if (security.equals("reality")) {
            if (!publicKey.matches("[A-Za-z0-9_-]{43}")) throw invalid();
            byte[] key = android.util.Base64.decode(publicKey, android.util.Base64.URL_SAFE | android.util.Base64.NO_WRAP | android.util.Base64.NO_PADDING);
            if (key.length != 32 || !publicKey.equals(android.util.Base64.encodeToString(key,
                    android.util.Base64.URL_SAFE | android.util.Base64.NO_WRAP | android.util.Base64.NO_PADDING))) throw invalid();
            int nonzero = 0;
            for (byte value : key) nonzero |= value;
            if (nonzero == 0 || (key[31] & 0x80) != 0) throw invalid();
            byte[] reversed = new byte[32];
            for (int i = 0; i < key.length; i++) reversed[i] = key[31 - i];
            java.math.BigInteger point = new java.math.BigInteger(1, reversed);
            java.math.BigInteger prime = java.math.BigInteger.ONE.shiftLeft(255).subtract(java.math.BigInteger.valueOf(19));
            if (point.equals(java.math.BigInteger.ONE) || point.compareTo(prime.subtract(java.math.BigInteger.ONE)) >= 0
                    || point.equals(new java.math.BigInteger("00b8495f16056286fdb1329ceb8d09da6ac49ff1fae35616aeb8413b7c7aebe0", 16))
                    || point.equals(new java.math.BigInteger("57119fd0dd4e22d8868e1c58c45c44045bef839c55b1d0b1248c50a3bc959c5f", 16))) throw invalid();
            if (!shortId.matches("(?:[a-fA-F0-9]{2}){0,8}")) throw invalid();
        } else if (!publicKey.isEmpty() || !shortId.isEmpty()) {
            throw invalid();
        }
    }

    public static VlessLease parse(String json) throws Exception {
        if (json == null || json.length() > 8192) throw invalid();
        try {
            return new VlessLease(new JSONObject(json), VlessLeaseAuth.now());
        } catch (Exception e) {
            throw invalid();
        }
    }

    long expiresAtMs() {
        return expiresAtMs;
    }

    long refreshAtMs() {
        return refreshAtMs;
    }

    boolean holds() {
        return VlessLeaseAuth.now() < expiresAtMs + GRACE_MS;
    }

    public boolean isValid() {
        return VlessLeaseAuth.now() < expiresAtMs && System.nanoTime() < deadlineNanos;
    }

    boolean sameEndpoint(VlessLease other) {
        return other != null && port == other.port
                && ip.equals(other.ip) && uuid.equals(other.uuid) && security.equals(other.security)
                && hostname.equals(other.hostname) && publicKey.equals(other.publicKey)
                && shortId.equals(other.shortId) && fingerprint.equals(other.fingerprint) && flow.equals(other.flow);
    }

    JSONObject outbound() throws Exception {
        JSONObject user = new JSONObject().put("id", uuid).put("encryption", "none");
        if (!flow.isEmpty()) user.put("flow", flow);
        JSONObject stream = new JSONObject().put("network", "tcp").put("security", security);
        if (security.equals("tls")) {
            stream.put("tlsSettings", new JSONObject().put("serverName", hostname)
                    .put("allowInsecure", false).put("minVersion", "1.2").put("maxVersion", "1.3")
                    .put("fingerprint", fingerprint));
        } else {
            stream.put("realitySettings", new JSONObject().put("serverName", hostname)
                    .put("password", publicKey).put("publicKey", publicKey).put("shortId", shortId)
                    .put("fingerprint", fingerprint).put("show", false));
        }
        return new JSONObject().put("tag", "vless").put("protocol", "vless")
                .put("settings", new JSONObject().put("vnext", new JSONArray().put(new JSONObject()
                        .put("address", ip).put("port", port).put("users", new JSONArray().put(user)))))
                .put("streamSettings", stream);
    }

    static String literalIp(String value) throws Exception {
        if (value == null || value.length() > 45 || value.contains("%")) throw invalid();
        if (value.contains(":")) {
            if (!value.matches("[a-fA-F0-9:]+")) throw invalid();
        } else {
            String[] parts = value.split("\\.", -1);
            if (parts.length != 4) throw invalid();
            for (String part : parts) {
                if (!part.matches("0|[1-9][0-9]{0,2}") || Integer.parseInt(part) > 255) throw invalid();
            }
        }
        InetAddress address = InetAddress.getByName(value);
        if (address.isAnyLocalAddress() || address.isMulticastAddress()) throw invalid();
        return address.getHostAddress();
    }

    private static String string(JSONObject j, String key) throws Exception {
        Object value = j.get(key);
        if (!(value instanceof String) || ((String) value).isEmpty()) throw invalid();
        return (String) value;
    }
    private static String optional(JSONObject j, String key, String fallback) throws Exception {
        if (!j.has(key)) return fallback;
        Object value = j.get(key);
        if (!(value instanceof String)) throw invalid();
        return (String) value;
    }
    private static long number(JSONObject j, String key) throws Exception {
        Object value = j.get(key);
        if (!(value instanceof Integer) && !(value instanceof Long)) throw invalid();
        return ((Number) value).longValue();
    }
    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("invalid secure VLESS lease");
    }
}
