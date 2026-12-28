/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.net.outbound;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class FGXrayConfig {

    static final String INBOUND = "in";

    private static final Set<String> SERVICE = new HashSet<>(Arrays.asList("freedom", "blackhole", "dns", "loopback"));
    private static final Set<String> SERVERS = new HashSet<>(Arrays.asList(
            "vless", "vmess", "trojan", "shadowsocks", "socks", "http", "wireguard", "hysteria"));
    private static final Set<String> BANNED = new HashSet<>(Arrays.asList("masterkeylog", "certificates", "certificatefile", "keyfile"));
    private static final List<String> ROOT_KEYS = Arrays.asList("outbounds", "routing", "dns", "observatory", "burstObservatory");
    private static final Pattern DURATION = Pattern.compile("([0-9]+(?:\\.[0-9]+)?)(ms|h|m|s)");
    private static final int MIN_PROBE_SECONDS = 60;
    private static final String PROBE_URL = "https://www.google.com/generate_204";

    static final class Server {
        final String protocol, host;
        final int port;

        Server(String protocol, String host, int port) {
            this.protocol = protocol;
            this.host = host;
            this.port = port;
        }
    }

    private FGXrayConfig() {
    }

    static boolean needed(JSONObject config) {
        final JSONArray outbounds = config.optJSONArray("outbounds");
        if (outbounds == null) return false;
        int servers = 0;
        for (int i = 0; i < outbounds.length(); i++) {
            final JSONObject outbound = outbounds.optJSONObject(i);
            if (outbound == null) return false;
            if (!isServer(outbound)) continue;
            servers++;
            if (!via(outbound).isEmpty()) return true;
            final JSONObject stream = outbound.optJSONObject("streamSettings");
            if (stream != null && !stream.isNull("finalmask")) return true;
        }
        if (servers < 2) return false;
        final JSONObject routing = config.optJSONObject("routing");
        if (routing == null) return false;
        final JSONArray balancers = routing.optJSONArray("balancers");
        if (balancers != null && balancers.length() > 0) return true;
        final JSONArray rules = routing.optJSONArray("rules");
        if (rules == null) return false;
        final Map<String, JSONObject> byTag = byTag(outbounds);
        for (int i = 0; i < rules.length(); i++) {
            final JSONObject rule = rules.optJSONObject(i);
            if (rule != null && isServer(byTag.get(rule.optString("outboundTag", "")))) return true;
        }
        return false;
    }

    static JSONObject clean(JSONObject source) throws JSONException {
        final JSONObject root = new JSONObject();
        for (String key : ROOT_KEYS) {
            if (!source.isNull(key)) root.put(key, copy(source.get(key)));
        }
        final JSONArray outbounds = outbounds(root.getJSONArray("outbounds"));
        final Map<String, JSONObject> tags = byTag(outbounds);
        root.put("outbounds", outbounds);
        final JSONObject dns = root.optJSONObject("dns");
        root.remove("dns");
        final JSONObject names = dns == null ? null : dns(dns);
        if (names != null && names.length() > 0) root.put("dns", names);
        final JSONObject routing = root.optJSONObject("routing");
        root.remove("routing");
        if (routing != null) {
            final JSONArray balancers = balancers(routing.optJSONArray("balancers"), tags);
            final JSONArray rules = rules(routing.optJSONArray("rules"), tags, balancers, services(source));
            final JSONObject cleaned = new JSONObject();
            for (String key : Arrays.asList("domainStrategy", "domainMatcher")) {
                if (routing.opt(key) instanceof String) cleaned.put(key, routing.getString(key));
            }
            if (balancers.length() > 0) cleaned.put("balancers", balancers);
            cleaned.put("rules", rules);
            root.put("routing", cleaned);
            observe(root, balancers);
        } else {
            root.remove("observatory");
            root.remove("burstObservatory");
        }
        return root;
    }

    static Server server(JSONObject config) throws JSONException {
        final JSONObject outbound = config.getJSONArray("outbounds").getJSONObject(0);
        final String protocol = protocol(outbound);
        final JSONObject settings = outbound.getJSONObject("settings");
        JSONObject target = settings;
        if ("wireguard".equals(protocol)) {
            final String endpoint = settings.getJSONArray("peers").getJSONObject(0).getString("endpoint");
            final int colon = endpoint.lastIndexOf(':');
            if (colon <= 0) throw new JSONException("wireguard endpoint");
            return new Server(protocol, bare(endpoint.substring(0, colon)), port(endpoint.substring(colon + 1)));
        }
        for (String key : Arrays.asList("vnext", "servers")) {
            final JSONArray list = settings.optJSONArray(key);
            if (list != null && list.length() > 0) target = list.getJSONObject(0);
        }
        return new Server(protocol, bare(target.getString("address")), port(target.get("port")));
    }

    static JSONObject build(JSONObject template, int port, String username, String password) throws JSONException {
        final JSONObject root = (JSONObject) copy(template);
        root.put("log", new JSONObject().put("loglevel", "warning").put("access", "none").put("dnsLog", false));
        final JSONObject settings = new JSONObject().put("auth", "password")
                .put("accounts", new JSONArray().put(new JSONObject().put("user", username).put("pass", password)))
                .put("udp", false).put("ip", "127.0.0.1");
        root.put("inbounds", new JSONArray().put(new JSONObject().put("tag", INBOUND).put("listen", "127.0.0.1").put("port", port)
                .put("protocol", "socks").put("settings", settings).put("sniffing", new JSONObject().put("enabled", false))));
        return root;
    }

    private static JSONArray outbounds(JSONArray source) throws JSONException {
        final List<JSONObject> kept = new ArrayList<>();
        final Set<String> through = new HashSet<>();
        for (int i = 0; i < source.length(); i++) {
            final JSONObject outbound = source.getJSONObject(i);
            final String protocol = protocol(outbound);
            if (!SERVERS.contains(protocol) && !SERVICE.contains(protocol) || "loopback".equals(protocol)) continue;
            check(outbound);
            final JSONObject stream = outbound.optJSONObject("streamSettings");
            final JSONObject socket = stream == null ? null : stream.optJSONObject("sockopt");
            if (socket != null) {
                for (String key : Arrays.asList("mark", "interface", "tproxy", "customSockopt")) socket.remove(key);
            }
            if ("wireguard".equals(protocol)) outbound.getJSONObject("settings").put("noKernelTun", true);
            through.add(via(outbound));
            kept.add(outbound);
        }
        final Set<String> tags = new HashSet<>();
        for (JSONObject outbound : kept) tags.add(outbound.optString("tag", ""));
        JSONObject main = null, spare = null;
        for (Iterator<JSONObject> iterator = kept.iterator(); iterator.hasNext(); ) {
            final JSONObject outbound = iterator.next();
            final String via = via(outbound);
            if (!via.isEmpty() && !tags.contains(via)) {
                iterator.remove();
                continue;
            }
            if (!isServer(outbound)) continue;
            if (spare == null) spare = outbound;
            if (main == null && (outbound.optString("tag", "").isEmpty() || !through.contains(outbound.optString("tag", "")))) main = outbound;
        }
        if (main == null) main = spare;
        if (main == null) throw new JSONException("no servers");
        kept.remove(main);
        kept.add(0, main);
        final JSONArray result = new JSONArray();
        for (JSONObject outbound : kept) result.put(outbound);
        return result;
    }

    private static JSONArray balancers(JSONArray source, Map<String, JSONObject> tags) throws JSONException {
        final JSONArray result = new JSONArray();
        for (int i = 0; source != null && i < source.length(); i++) {
            final JSONObject balancer = source.optJSONObject(i);
            final JSONArray selector = balancer == null ? null : balancer.optJSONArray("selector");
            if (selector == null || balancer.optString("tag", "").isEmpty()) continue;
            boolean found = false;
            for (int j = 0; j < selector.length() && !found; j++) {
                final String prefix = selector.optString(j, "");
                for (Map.Entry<String, JSONObject> entry : tags.entrySet()) {
                    if (entry.getKey().startsWith(prefix) && isServer(entry.getValue())) found = true;
                }
            }
            if (!found) continue;
            if (!isServer(tags.get(balancer.optString("fallbackTag", "")))) balancer.remove("fallbackTag");
            result.put(balancer);
        }
        return result;
    }

    private static JSONArray rules(JSONArray source, Map<String, JSONObject> tags, JSONArray balancers, Set<String> services) throws JSONException {
        final Set<String> groups = new HashSet<>();
        for (int i = 0; i < balancers.length(); i++) groups.add(balancers.getJSONObject(i).getString("tag"));
        final JSONArray result = new JSONArray();
        for (int i = 0; source != null && i < source.length(); i++) {
            final JSONObject rule = source.optJSONObject(i);
            if (rule == null) continue;
            final String balancer = rule.optString("balancerTag", "");
            final JSONObject target = tags.get(rule.optString("outboundTag", ""));
            if (balancer.isEmpty() ? target == null : !groups.contains(balancer)) continue;
            if (balancer.isEmpty() && "freedom".equals(protocol(target)) && !shaped(target)) continue;
            if (!inbound(rule, services)) continue;
            if (telegram(rule)) {
                for (String key : Arrays.asList("domain", "domains", "ip")) rule.remove(key);
                if (rule.isNull("network")) rule.put("network", "tcp,udp");
            }
            boolean usable = true;
            for (String key : Arrays.asList("domain", "domains", "ip", "source", "sourceIP", "localIP")) usable &= plain(rule, key);
            if (!usable) continue;
            rule.remove("webhook");
            if (!conditional(rule)) rule.put("network", "tcp,udp");
            result.put(rule);
        }
        return result;
    }

    private static boolean inbound(JSONObject rule, Set<String> services) throws JSONException {
        if (rule.isNull("inboundTag")) return true;
        boolean own = false;
        for (String tag : strings(rule.get("inboundTag"))) own |= !services.contains(tag);
        if (!own) return false;
        rule.put("inboundTag", new JSONArray().put(INBOUND));
        return true;
    }

    private static Set<String> services(JSONObject source) {
        final Set<String> result = new HashSet<>(Arrays.asList("api", "dns", "dns-in", "dns-out", "metrics", "metrics_in"));
        for (String key : Arrays.asList("api", "dns", "metrics")) {
            final JSONObject object = source.optJSONObject(key);
            if (object == null) continue;
            result.add(object.optString("tag", key));
            final JSONArray servers = object.optJSONArray("servers");
            for (int i = 0; servers != null && i < servers.length(); i++) {
                final JSONObject server = servers.optJSONObject(i);
                if (server != null) result.add(server.optString("tag", key));
            }
        }
        return result;
    }

    private static boolean telegram(JSONObject rule) throws JSONException {
        for (String key : Arrays.asList("domain", "domains", "ip")) {
            if (rule.isNull(key)) continue;
            for (String value : strings(rule.get(key))) {
                final String name = value.toLowerCase(Locale.ROOT);
                if (name.startsWith("geosite:telegram") || name.startsWith("geoip:telegram")) return true;
            }
        }
        return false;
    }

    private static boolean plain(JSONObject object, String key) throws JSONException {
        if (object.isNull(key)) return true;
        final JSONArray kept = new JSONArray();
        for (String value : strings(object.get(key))) if (!external(value)) kept.put(value);
        if (kept.length() == 0) return false;
        object.put(key, kept);
        return true;
    }

    private static boolean external(String value) {
        String name = value.toLowerCase(Locale.ROOT);
        if (name.startsWith("!")) name = name.substring(1);
        return name.startsWith("geosite:") || name.startsWith("geoip:") || name.startsWith("ext:")
                || name.startsWith("ext-ip:") || name.startsWith("ext-domain:") || name.startsWith("ext-site:");
    }

    private static boolean conditional(JSONObject rule) {
        final Iterator<String> keys = rule.keys();
        while (keys.hasNext()) {
            if (!Arrays.asList("type", "outboundTag", "balancerTag", "ruleTag", "domainMatcher").contains(keys.next())) return true;
        }
        return false;
    }

    private static JSONObject dns(JSONObject source) throws JSONException {
        final JSONObject result = new JSONObject();
        final JSONObject hosts = source.optJSONObject("hosts");
        if (hosts != null) {
            final JSONObject kept = new JSONObject();
            final Iterator<String> names = hosts.keys();
            while (names.hasNext()) {
                final String name = names.next();
                if (!external(name)) kept.put(name, hosts.get(name));
            }
            if (kept.length() > 0) result.put("hosts", kept);
        }
        final JSONArray servers = source.optJSONArray("servers"), kept = new JSONArray();
        for (int i = 0; servers != null && i < servers.length(); i++) {
            final Object value = servers.get(i);
            if (value instanceof String) {
                if (!"fakedns".equalsIgnoreCase((String) value)) kept.put(value);
            } else if (value instanceof JSONObject) {
                final JSONObject server = (JSONObject) value;
                if ("fakedns".equalsIgnoreCase(server.optString("address", ""))) continue;
                boolean usable = plain(server, "domains");
                for (String key : Arrays.asList("expectIPs", "expectedIPs", "unexpectedIPs")) {
                    if (!plain(server, key)) server.remove(key);
                }
                if (usable) kept.put(server);
            }
        }
        if (kept.length() > 0) result.put("servers", kept);
        if (result.length() > 0 && source.opt("queryStrategy") instanceof String) result.put("queryStrategy", source.getString("queryStrategy"));
        return result;
    }

    private static void observe(JSONObject root, JSONArray balancers) throws JSONException {
        final boolean observed = !root.isNull("observatory") || !root.isNull("burstObservatory");
        if (balancers.length() == 0) {
            root.remove("observatory");
            root.remove("burstObservatory");
            return;
        }
        final JSONArray selector = new JSONArray();
        boolean ping = false;
        for (int i = 0; i < balancers.length(); i++) {
            final JSONObject strategy = balancers.getJSONObject(i).optJSONObject("strategy");
            final String type = strategy == null ? "" : strategy.optString("type", "").toLowerCase(Locale.ROOT);
            if (!type.equals("leastping") && !type.equals("leastload")) continue;
            ping = true;
            for (String prefix : strings(balancers.getJSONObject(i).get("selector"))) selector.put(prefix);
        }
        if (ping && !observed) {
            root.put("observatory", new JSONObject().put("subjectSelector", selector).put("probeUrl", PROBE_URL)
                    .put("probeInterval", "1m").put("enableConcurrency", true));
        }
        final JSONObject observatory = root.optJSONObject("observatory"), burst = root.optJSONObject("burstObservatory");
        if (observatory != null) calm(observatory, "probeInterval");
        if (burst != null && burst.optJSONObject("pingConfig") != null) calm(burst.optJSONObject("pingConfig"), "interval");
    }

    private static void calm(JSONObject object, String key) throws JSONException {
        if (!(object.opt(key) instanceof String)) return;
        final Matcher parts = DURATION.matcher(object.getString(key));
        double seconds = 0;
        while (parts.find()) {
            final double value = Double.parseDouble(parts.group(1));
            final String unit = parts.group(2);
            seconds += "h".equals(unit) ? value * 3600 : "m".equals(unit) ? value * 60 : "s".equals(unit) ? value : value / 1000;
        }
        if (seconds < MIN_PROBE_SECONDS) object.put(key, "1m");
    }

    private static boolean shaped(JSONObject freedom) {
        final JSONObject settings = freedom.optJSONObject("settings");
        final JSONObject stream = freedom.optJSONObject("streamSettings");
        return settings != null && (!settings.isNull("fragment") || !settings.isNull("noises") || !settings.isNull("noise"))
                || stream != null && !stream.isNull("finalmask") || !via(freedom).isEmpty();
    }

    private static String via(JSONObject outbound) {
        final JSONObject proxy = outbound.optJSONObject("proxySettings");
        final String tag = proxy == null ? "" : proxy.optString("tag", "");
        if (!tag.isEmpty()) return tag;
        final JSONObject stream = outbound.optJSONObject("streamSettings");
        final JSONObject socket = stream == null ? null : stream.optJSONObject("sockopt");
        return socket == null ? "" : socket.optString("dialerProxy", "");
    }

    private static boolean isServer(JSONObject outbound) {
        return outbound != null && SERVERS.contains(protocol(outbound));
    }

    private static String protocol(JSONObject outbound) {
        return outbound.optString("protocol", "").toLowerCase(Locale.ROOT);
    }

    private static Map<String, JSONObject> byTag(JSONArray outbounds) {
        final Map<String, JSONObject> result = new LinkedHashMap<>();
        for (int i = 0; i < outbounds.length(); i++) {
            final JSONObject outbound = outbounds.optJSONObject(i);
            final String tag = outbound == null ? "" : outbound.optString("tag", "");
            if (!tag.isEmpty() && !result.containsKey(tag)) result.put(tag, outbound);
        }
        return result;
    }

    private static List<String> strings(Object value) {
        final List<String> result = new ArrayList<>();
        if (value instanceof JSONArray) {
            final JSONArray array = (JSONArray) value;
            for (int i = 0; i < array.length(); i++) result.add(String.valueOf(array.opt(i)));
        } else {
            for (String part : String.valueOf(value).split(",")) if (!part.trim().isEmpty()) result.add(part.trim());
        }
        return result;
    }

    private static void check(Object value) throws JSONException {
        if (value instanceof JSONObject) {
            final JSONObject object = (JSONObject) value;
            final Iterator<String> keys = object.keys();
            while (keys.hasNext()) {
                final String key = keys.next();
                if (BANNED.contains(key.toLowerCase(Locale.ROOT))) throw new JSONException("unsupported option");
                check(object.get(key));
            }
        } else if (value instanceof JSONArray) {
            for (int i = 0; i < ((JSONArray) value).length(); i++) check(((JSONArray) value).get(i));
        }
    }

    private static Object copy(Object value) throws JSONException {
        if (value instanceof JSONObject) {
            final JSONObject result = new JSONObject();
            final Iterator<String> keys = ((JSONObject) value).keys();
            while (keys.hasNext()) {
                final String key = keys.next();
                result.put(key, copy(((JSONObject) value).get(key)));
            }
            return result;
        }
        if (value instanceof JSONArray) {
            final JSONArray result = new JSONArray();
            for (int i = 0; i < ((JSONArray) value).length(); i++) result.put(copy(((JSONArray) value).get(i)));
            return result;
        }
        return value;
    }

    private static String bare(String host) throws JSONException {
        final String value = host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
        if (value.isEmpty() || value.length() > 253 || !value.matches("[^\\s\\p{Cntrl}/?#@\\[\\]]+")) throw new JSONException("server address");
        return value;
    }

    private static int port(Object value) throws JSONException {
        final String text = String.valueOf(value);
        if (!text.matches("[0-9]{1,5}")) throw new JSONException("server port");
        final int port = Integer.parseInt(text);
        if (port < 1 || port > 65535) throw new JSONException("server port");
        return port;
    }
}
