/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.net.outbound;

import android.net.Uri;
import android.text.TextUtils;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;
import java.util.TreeSet;

public final class FGOutboundLink {

    public static final class Parsed {
        public final String kind;
        public final String host;
        public final int port;
        public final String title;

        public final JSONObject outbound;
        public final JSONObject xray;
        final JSONObject spare;
        final JSONObject config;

        Parsed(String kind, String host, int port, String title, JSONObject outbound) {
            this(kind, host, port, title, outbound, null, null, null);
        }

        Parsed(String kind, String host, int port, String title, JSONObject outbound, JSONObject xray, JSONObject spare, JSONObject config) {
            this.spare = spare;
            this.config = config;
            this.kind = kind;
            this.host = host;
            this.port = port;
            this.title = title;
            this.outbound = outbound;
            this.xray = xray;
        }

        JSONObject identity() {
            return outbound != null ? outbound : xray != null ? xray : config;
        }

        boolean hasChoice() {
            return outbound != null && spare != null;
        }

        JSONObject template() throws org.json.JSONException {
            if (config != null) return config;
            return new JSONObject().put("outbounds", new JSONArray().put(xray != null ? xray : spare));
        }
    }

    public static final String KIND_VLESS = "vless";
    public static final String KIND_HYSTERIA2 = "hysteria2";
    public static final String KIND_XRAY = "xray";
    private static final String CONFIG_SCHEME = "xray://";
    private static final int MAX_CONFIG_LINK = 48 * 1024;
    private static final int CONFIG_FLAGS = Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP;

    private static final java.util.List<String> FINGERPRINTS = java.util.Arrays.asList("chrome", "firefox", "edge",
            "safari", "360", "qq", "ios", "android", "random", "randomized");

    private FGOutboundLink() {
    }

    public static boolean looksLikeLink(String text) {
        if (text == null) return false;
        final String s = text.trim().toLowerCase(Locale.ROOT);
        return s.startsWith("vless://") || s.startsWith("hy2://") || s.startsWith("hysteria2://") || s.startsWith(CONFIG_SCHEME);
    }

    public static boolean isConfig(String link) {
        return link != null && link.regionMatches(true, 0, CONFIG_SCHEME, 0, CONFIG_SCHEME.length());
    }

    static String configLink(JSONObject config, String title) throws Exception {
        final java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        try (java.util.zip.GZIPOutputStream output = new java.util.zip.GZIPOutputStream(bytes)) {
            output.write(config.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        return CONFIG_SCHEME + Base64.encodeToString(bytes.toByteArray(), CONFIG_FLAGS) + "#" + Uri.encode(title);
    }

    static Parsed parseConfig(String link) throws Exception {
        if (link.length() > MAX_CONFIG_LINK) throw new IllegalArgumentException("config is too large");
        final int hash = link.indexOf('#');
        final byte[] packed = Base64.decode(link.substring(CONFIG_SCHEME.length(), hash < 0 ? link.length() : hash), CONFIG_FLAGS);
        final String text = FGSubscriptionParser.utf8(FGSubscriptionParser.gunzip(packed));
        FGSubscriptionXray.checkDepth(text);
        final JSONObject config = FGXrayConfig.clean(new JSONObject(text));
        final FGXrayConfig.Server server = FGXrayConfig.server(config);
        final String title = hash < 0 ? "" : Uri.decode(link.substring(hash + 1));
        return new Parsed(KIND_XRAY, server.host, server.port, TextUtils.isEmpty(title) ? server.host : title, null, null, null, config);
    }

    public static Parsed parse(String link) {
        try {
            return FGSubscriptionParser.server(link == null ? null : link.trim()).parsed;
        } catch (FGSubscriptionError ignored) {
            return null;
        }
    }

    static Parsed parseUnchecked(String link) {
        if (!looksLikeLink(link)) return null;
        try {
            final String raw = link.trim();
            final Uri uri = Uri.parse(raw);
            final String scheme = lower(uri.getScheme());
            String host = uri.getHost();
            if (host != null && host.startsWith("[") && host.endsWith("]")) {
                host = host.substring(1, host.length() - 1);
            }
            final int port = uri.getPort() == -1 ? 443 : uri.getPort();
            if (TextUtils.isEmpty(host) || port <= 0 || port > 65535) return null;

            final String userInfo = uri.getUserInfo();
            if (TextUtils.isEmpty(userInfo)) return null;

            final String title = TextUtils.isEmpty(uri.getFragment())
                    ? host : uri.getFragment();

            if ("vless".equals(scheme)) {
                if (onlyXray(uri)) {
                    if (!FGXrayProcess.isAvailable()) return null;
                    return new Parsed(KIND_VLESS, host, port, title, null, xray(uri, host, port, userInfo), null, null);
                }
                return new Parsed(KIND_VLESS, host, port, title, vless(uri, host, port, userInfo), null, spare(uri, host, port, userInfo), null);
            }
            return new Parsed(KIND_HYSTERIA2, host, port, title, hysteria2(uri, host, port, userInfo));
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static JSONObject vless(Uri uri, String host, int port, String uuid) throws Exception {
        final String encryption = param(uri, "encryption");
        if (!TextUtils.isEmpty(encryption) && !"none".equals(encryption)) {
            throw new IllegalArgumentException("unsupported encryption");
        }
        final String security = lower(param(uri, "security"));
        if (!TextUtils.isEmpty(security) && !"none".equals(security)
                && !"tls".equals(security) && !"reality".equals(security)) {
            throw new IllegalArgumentException("unsupported security");
        }
        final JSONObject out = new JSONObject();
        out.put("type", "vless");
        out.put("tag", "out");
        out.put("server", host);
        out.put("server_port", port);
        out.put("uuid", uuid);

        final String flow = param(uri, "flow");
        if (!TextUtils.isEmpty(flow)) out.put("flow", "xtls-rprx-vision");

        final boolean reality = "reality".equals(security);
        if (reality || "tls".equals(security)) {
            final JSONObject tls = new JSONObject();
            tls.put("enabled", true);
            String sni = firstOf(uri, "sni", "peer");
            if (TextUtils.isEmpty(sni)) sni = splitCommaValues(param(uri, "host")).optString(0);
            tls.put("server_name", TextUtils.isEmpty(sni) ? host : sni);
            if (truthy(firstOf(uri, "allowInsecure", "insecure"))) {
                tls.put("insecure", true);
            }
            final String alpn = param(uri, "alpn");
            if (!TextUtils.isEmpty(alpn)) tls.put("alpn", splitCommaValues(alpn));

            final JSONObject utls = new JSONObject();
            utls.put("enabled", true);
            final String fp = param(uri, "fp");
            utls.put("fingerprint", TextUtils.isEmpty(fp) ? "chrome" : fp);
            tls.put("utls", utls);

            if (reality) {
                final JSONObject r = new JSONObject();
                r.put("enabled", true);
                r.put("public_key", param(uri, "pbk"));
                final String sid = param(uri, "sid");
                if (!TextUtils.isEmpty(sid)) r.put("short_id", sid);
                tls.put("reality", r);
            }
            out.put("tls", tls);
        }

        final JSONObject transport = transport(uri, host);
        if (transport != null) out.put("transport", transport);
        return out;
    }

    public static boolean isXhttp(String type) {
        return "xhttp".equalsIgnoreCase(type) || "splithttp".equalsIgnoreCase(type);
    }

    static boolean onlyXray(Uri uri) {
        final String encryption = param(uri, "encryption");
        return isXhttp(param(uri, "type")) || !TextUtils.isEmpty(encryption) && !"none".equals(encryption)
                || !TextUtils.isEmpty(param(uri, "pcs")) || !TextUtils.isEmpty(param(uri, "vcn")) || multi(uri);
    }

    private static boolean multi(Uri uri) {
        return "grpc".equalsIgnoreCase(param(uri, "type")) && "multi".equalsIgnoreCase(param(uri, "mode"));
    }

    private static JSONObject spare(Uri uri, String host, int port, String uuid) {
        if (!FGXrayProcess.isAvailable()) return null;
        try {
            return xray(uri, host, port, uuid);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static JSONObject xray(Uri uri, String host, int port, String uuid) throws Exception {
        final String security = lower(param(uri, "security"));
        if (!TextUtils.isEmpty(security) && !"none".equals(security)
                && !"tls".equals(security) && !"reality".equals(security)) {
            throw new IllegalArgumentException("unsupported security");
        }
        final String encryption = param(uri, "encryption");
        final JSONObject user = new JSONObject();
        user.put("id", uuid);
        user.put("encryption", TextUtils.isEmpty(encryption) ? "none" : encryption);
        final String transport = lower(param(uri, "type"));
        final boolean raw = TextUtils.isEmpty(transport) || "tcp".equals(transport) || "raw".equals(transport);
        final boolean encrypted = !TextUtils.isEmpty(encryption) && !"none".equals(encryption);
        if (!TextUtils.isEmpty(param(uri, "flow")) && (raw || encrypted)) user.put("flow", "xtls-rprx-vision");
        final JSONObject server = new JSONObject();
        server.put("address", host);
        server.put("port", port);
        server.put("users", new JSONArray().put(user));

        final String hostHeader = splitCommaValues(param(uri, "host")).optString(0);
        String sni = firstOf(uri, "sni", "peer");
        if (TextUtils.isEmpty(sni)) sni = hostHeader;
        final String serverName = TextUtils.isEmpty(sni) ? host : sni;
        final String fp = param(uri, "fp");

        final JSONObject stream = new JSONObject();
        if ("reality".equals(security)) {
            stream.put("security", "reality");
            final JSONObject r = new JSONObject();
            r.put("serverName", serverName);
            r.put("publicKey", param(uri, "pbk"));
            final String sid = param(uri, "sid");
            if (!TextUtils.isEmpty(sid)) r.put("shortId", sid);
            final String spx = param(uri, "spx");
            if (!TextUtils.isEmpty(spx)) r.put("spiderX", spx);
            final String pqv = param(uri, "pqv");
            if (!TextUtils.isEmpty(pqv)) r.put("mldsa65Verify", pqv);
            r.put("fingerprint", TextUtils.isEmpty(fp) ? "chrome" : fp);
            stream.put("realitySettings", r);
        } else if ("tls".equals(security)) {
            if (truthy(firstOf(uri, "allowInsecure", "insecure"))) throw new IllegalArgumentException("unsupported insecure");
            stream.put("security", "tls");
            final JSONObject t = new JSONObject();
            t.put("serverName", serverName);
            t.put("fingerprint", TextUtils.isEmpty(fp) ? "chrome" : fp);
            if (truthy(param(uri, "enableSessionResumption"))) t.put("enableSessionResumption", true);
            final String pins = param(uri, "pcs");
            if (!TextUtils.isEmpty(pins)) t.put("pinnedPeerCertSha256", certificatePins(pins));
            final String names = param(uri, "vcn");
            if (!TextUtils.isEmpty(names)) t.put("verifyPeerCertByName", names);
            final String alpn = param(uri, "alpn");
            if (!TextUtils.isEmpty(alpn)) t.put("alpn", splitCommaValues(alpn));
            stream.put("tlsSettings", t);
        } else {
            stream.put("security", "none");
        }

        final JSONObject settings = new JSONObject();
        final String path = param(uri, "path");
        final JSONObject out = new JSONObject();
        out.put("tag", "proxy");
        out.put("protocol", "vless");
        out.put("settings", new JSONObject().put("vnext", new JSONArray().put(server)));
        out.put("streamSettings", stream);
        if (!isXhttp(transport)) {
            if (raw) {
                final String header = lower(param(uri, "headerType"));
                if (!TextUtils.isEmpty(header) && !"none".equals(header)) throw new IllegalArgumentException("unsupported TCP header");
                stream.put("network", "tcp");
            } else if ("ws".equals(transport) || "httpupgrade".equals(transport)) {
                settings.put("path", TextUtils.isEmpty(path) ? "/" : path);
                if (!TextUtils.isEmpty(hostHeader) || !TextUtils.isEmpty(sni)) settings.put("host", TextUtils.isEmpty(hostHeader) ? sni : hostHeader);
                stream.put("network", transport);
                stream.put(transport + "Settings", settings);
            } else if ("grpc".equals(transport)) {
                final String service = firstOf(uri, "serviceName", "path");
                if (!TextUtils.isEmpty(service)) settings.put("serviceName", service);
                if (multi(uri)) settings.put("multiMode", true);
                stream.put("network", "grpc");
                stream.put("grpcSettings", settings);
            } else {
                throw new IllegalArgumentException("unsupported transport");
            }
            return out;
        }
        stream.put("network", "xhttp");
        settings.put("path", TextUtils.isEmpty(path) ? "/" : path);
        settings.put("host", TextUtils.isEmpty(hostHeader) ? serverName : hostHeader);
        final String mode = param(uri, "mode");
        if (!TextUtils.isEmpty(mode)) settings.put("mode", mode);
        final String extra = param(uri, "extra");
        if (!TextUtils.isEmpty(extra)) {
            settings.put("extra", FGSubscriptionXray.extra(extra));
        }
        stream.put("xhttpSettings", settings);
        return out;
    }

    private static JSONObject transport(Uri uri, String host) throws Exception {
        final String type = lower(param(uri, "type"));
        if (TextUtils.isEmpty(type) || "tcp".equals(type) || "raw".equals(type)) {
            final String header = lower(param(uri, "headerType"));
            if (!TextUtils.isEmpty(header) && !"none".equals(header)) {
                throw new IllegalArgumentException("unsupported TCP header");
            }
            return null;
        }

        final JSONObject t = new JSONObject();
        if ("ws".equals(type) || "httpupgrade".equals(type)) {
            t.put("type", type);
            final String path = param(uri, "path");
            t.put("path", TextUtils.isEmpty(path) ? "/" : path);
            if ("ws".equals(type)) applyWebSocketEarlyData(t);
            final String hostHeader = firstOf(uri, "host", "sni");
            if (!TextUtils.isEmpty(hostHeader)) {
                if ("httpupgrade".equals(type)) {
                    t.put("host", hostHeader);
                } else {
                    final JSONObject headers = new JSONObject();
                    headers.put("Host", hostHeader);
                    t.put("headers", headers);
                }
            }
            return t;
        }
        if ("http".equals(type) || "h2".equals(type)) {
            t.put("type", "http");
            final String path = param(uri, "path");
            t.put("path", TextUtils.isEmpty(path) ? "/" : path);
            final String hostHeader = param(uri, "host");
            if (!TextUtils.isEmpty(hostHeader)) t.put("host", splitCommaValues(hostHeader));
            return t;
        }
        if ("grpc".equals(type)) {
            t.put("type", "grpc");
            final String service = firstOf(uri, "serviceName", "path");
            if (!TextUtils.isEmpty(service)) t.put("service_name", service);
            return t;
        }
        throw new IllegalArgumentException("unsupported transport");
    }

    private static void applyWebSocketEarlyData(JSONObject transport) throws Exception {
        final String path = transport.getString("path");
        final int fragment = path.indexOf('#');
        final int end = fragment < 0 ? path.length() : fragment;
        final int query = path.indexOf('?');
        if (query < 0 || query >= end) return;
        StringBuilder retained = new StringBuilder();
        boolean found = false;
        boolean retainedPart = false;
        for (String part : path.substring(query + 1, end).split("&", -1)) {
            final int equals = part.indexOf('=');
            final String name = Uri.decode(equals < 0 ? part : part.substring(0, equals));
            if (!"ed".equals(name)) {
                if (retainedPart) retained.append('&');
                retained.append(part);
                retainedPart = true;
                continue;
            }
            if (found || equals < 0) throw new IllegalArgumentException("invalid early data");
            final String value = Uri.decode(part.substring(equals + 1));
            if (!value.matches("[0-9]+")) throw new IllegalArgumentException("invalid early data");
            final long size = Long.parseLong(value);
            if (size > 0xffffffffL) throw new IllegalArgumentException("invalid early data");
            transport.put("max_early_data", size);
            transport.put("early_data_header_name", "Sec-WebSocket-Protocol");
            found = true;
        }
        if (found) {
            transport.put("path", path.substring(0, query)
                    + (retained.length() == 0 ? "" : "?" + retained)
                    + path.substring(end));
        }
    }

    private static JSONObject hysteria2(Uri uri, String host, int port, String password) throws Exception {
        final JSONObject out = new JSONObject();
        out.put("type", "hysteria2");
        out.put("tag", "out");
        out.put("server", host);
        out.put("server_port", port);
        out.put("password", password);

        final JSONObject tls = new JSONObject();
        tls.put("enabled", true);
        final String sni = firstOf(uri, "sni", "peer");
        tls.put("server_name", TextUtils.isEmpty(sni) ? host : sni);
        if (truthy(firstOf(uri, "insecure", "allowInsecure"))) {
            tls.put("insecure", true);
        }
        final String alpn = param(uri, "alpn");
        if (!TextUtils.isEmpty(alpn)) tls.put("alpn", splitCommaValues(alpn));
        out.put("tls", tls);

        final String obfs = param(uri, "obfs");
        if ("salamander".equalsIgnoreCase(obfs)) {
            final JSONObject o = new JSONObject();
            o.put("type", "salamander");
            o.put("password", param(uri, "obfs-password"));
            out.put("obfs", o);
        }
        return out;
    }

    public static String config(Parsed parsed, FGOutboundCredentials credentials) {
        if (parsed == null || parsed.outbound == null || credentials == null || credentials.port <= 0) return "";
        try {
            final JSONObject root = new JSONObject();

            final JSONObject log = new JSONObject();
            log.put("level", "warn");
            log.put("disabled", true);
            root.put("log", log);

            final JSONObject in = new JSONObject();
            in.put("type", "socks");
            in.put("tag", "in");
            in.put("listen", "127.0.0.1");
            in.put("listen_port", credentials.port);
            final JSONObject user = new JSONObject();
            user.put("username", credentials.username);
            user.put("password", credentials.password);
            in.put("users", new JSONArray().put(user));
            root.put("inbounds", new JSONArray().put(in));

            final JSONObject outbound = new JSONObject(parsed.outbound.toString());
            final JSONObject tls = outbound.optJSONObject("tls");
            final JSONObject utls = tls == null ? null : tls.optJSONObject("utls");
            if (utls != null && !FINGERPRINTS.contains(utls.optString("fingerprint"))) utls.put("fingerprint", "chrome");
            root.put("outbounds", new JSONArray().put(outbound));
            JSONObject resolver = new JSONObject();
            resolver.put("type", "local");
            resolver.put("tag", "system");
            root.put("dns", new JSONObject().put("servers", new JSONArray().put(resolver)));
            root.put("route", new JSONObject().put("default_domain_resolver", "system"));
            return root.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    private static String param(Uri uri, String name) {
        try {
            return uri.getQueryParameter(name);
        } catch (Throwable t) {
            return null;
        }
    }

    private static String firstOf(Uri uri, String... names) {
        for (String name : names) {
            final String value = param(uri, name);
            if (!TextUtils.isEmpty(value)) return value;
        }
        return null;
    }

    private static boolean truthy(String value) {
        return "1".equals(value) || "true".equalsIgnoreCase(value);
    }

    private static String certificatePins(String value) {
        final TreeSet<String> pins = new TreeSet<>();
        for (String part : value.split(",")) {
            if (part.trim().isEmpty()) continue;
            final String pin = part.trim().replace(":", "").toLowerCase(Locale.ROOT);
            if (!pin.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("invalid certificate pin");
            pins.add(pin);
        }
        return String.join(",", pins);
    }

    private static String lower(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }

    private static JSONArray splitCommaValues(String value) {
        final JSONArray array = new JSONArray();
        if (TextUtils.isEmpty(value)) return array;
        for (String part : value.split(",")) {
            final String trimmed = part.trim();
            if (!trimmed.isEmpty()) array.put(trimmed);
        }
        return array;
    }

}
