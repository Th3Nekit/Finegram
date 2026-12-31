/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.net.bypass;

import android.content.SharedPreferences;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.proxy.ProxySettings;
import org.telegram.tgnet.ConnectionsManager;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

public final class ProxyApplier {
    private ProxyApplier() {}
    private static final Object PROXY_LIST_LOCK = SharedConfig.getProxyListSync();
    private static final AtomicBoolean NOTIFY_IN_FLIGHT = new AtomicBoolean();
    private static volatile ProxySnapshot snapshot;
    private static volatile boolean vpnSuspended;
    private static final String SNAP_PRESENT = "tgws_proxy_snap_present";
    private static final String SNAP_ENABLED = "tgws_proxy_snap_enabled";
    private static final String SNAP_HOST = "tgws_proxy_snap_host";
    private static final String SNAP_PORT = "tgws_proxy_snap_port";
    private static final String SNAP_USER = "tgws_proxy_snap_user";
    private static final String SNAP_PASS = "tgws_proxy_snap_pass";
    private static final String SNAP_SECRET = "tgws_proxy_snap_secret";
    private static final String SNAP_TYPE = "tgws_proxy_snap_type";
    private static final String SNAP_CALLS = "tgws_proxy_snap_calls";
    private static final String SNAP_CALLS_ALIAS = "tgws_proxy_snap_calls_alias";
    private static final String SNAP_USE_PROXY = "tgws_proxy_snap_use_proxy";
    private static final String SNAP_VPN_SUSPENDED = "tgws_proxy_snap_vpn_suspended";
    private static final String OWNED = "tgws_owned_identities";

    private static SharedPreferences prefs() { return MessagesController.getGlobalMainSettings(); }

    private static final class Selection {
        final SharedConfig.ProxyInfo current;
        final ProxySettings currentSettings, settings;
        final boolean enabled, calls, callsAlias, useProxy;
        Selection() {
            current = SharedConfig.currentProxy;
            currentSettings = current == null ? null : current.settings;
            settings = ProxySettings.fromSharedPreferences(prefs());
            enabled = prefs().getBoolean("proxy_enabled", false);
            calls = prefs().getBoolean("proxy_enabled_calls", false);
            callsAlias = prefs().getBoolean("proxy_calls_enabled", calls);
            useProxy = prefs().getBoolean("calls_use_proxy", calls);
        }
        boolean unchanged() {
            Selection now = new Selection();
            return current == now.current && java.util.Objects.equals(currentSettings, now.currentSettings)
                    && settings.equals(now.settings) && enabled == now.enabled && calls == now.calls
                    && callsAlias == now.callsAlias && useProxy == now.useProxy;
        }
    }

    private static final class ProxySnapshot {
        final ProxySettings settings;
        final boolean enabled, calls, callsAlias, useProxy;
        ProxySnapshot(ProxySettings settings, boolean enabled, boolean calls, boolean callsAlias, boolean useProxy) {
            this.settings = settings; this.enabled = enabled; this.calls = calls;
            this.callsAlias = callsAlias; this.useProxy = useProxy;
        }
    }

    public static String nativeUser(String address, String user, String secret) {
        if (!WsBypassCore.LOCAL_PROXY_HOST.equals(address) || user != null && !user.isEmpty() || secret == null || secret.isEmpty()) return user;
        String own = MtprotoHandshake.validSecretHex(FGBypassConfig.mtprotoSecret);
        return !own.isEmpty() && own.equals(MtprotoHandshake.validSecretHex(secret)) ? "fgkind" : user;
    }

    public static boolean isOwnedProxy(ProxySettings settings) {
        if (settings == null || settings.getType() != ProxySettings.Type.MTPROTO
                || !WsBypassCore.LOCAL_PROXY_HOST.equals(settings.getAddress()) || settings.getPort() <= 0
                || settings.getSecret().isEmpty() || !settings.getUser().isEmpty() || !settings.getPassword().isEmpty()) return false;
        try {
            Set<String> known = prefs().getStringSet(OWNED, java.util.Collections.emptySet());
            if (known.contains(fingerprint(settings))) return true;
            String secret = MtprotoHandshake.validSecretHex(FGBypassConfig.mtprotoSecret);
            String configuredSecret = MtprotoHandshake.validSecretHex(settings.getSecret());
            return !secret.isEmpty() && secret.equals(configuredSecret)
                    && (settings.getPort() == FGBypassConfig.localPort
                    || FGBypassConfig.usedLocalPorts().contains(String.valueOf(settings.getPort())));
        } catch (Throwable ignored) { return false; }
    }

    public static boolean hasForeignProxy() {
        synchronized (PROXY_LIST_LOCK) {
            try {
                Selection selected = new Selection();
                if (!selected.enabled) return false;
                if (selected.currentSettings != null && !isOwnedProxy(selected.currentSettings)) return true;
                return !isOwnedProxy(selected.settings);
            } catch (Throwable ignored) { return true; }
        }
    }

    private static boolean activeOwn() {
        Selection selected = new Selection();
        return selected.enabled && isOwnedProxy(selected.settings)
                && (selected.currentSettings == null || selected.settings.equals(selected.currentSettings));
    }

    private static boolean suspendedOwn() {
        Selection selected = new Selection();
        return isVpnSuspended() && !selected.enabled && isOwnedProxy(selected.settings)
                && (selected.currentSettings == null || selected.settings.equals(selected.currentSettings));
    }

    static String fingerprint(ProxySettings settings) throws Exception {
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        java.io.DataOutputStream output = new java.io.DataOutputStream(bytes);
        output.writeInt(ProxySettings.typeToInt(settings.getType())); output.writeInt(settings.getPort());
        for (String value : new String[]{settings.getAddress(), settings.getUser(), settings.getPassword(), settings.getSecret()}) {
            byte[] encoded = value.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            output.writeInt(encoded.length); output.write(encoded);
        }
        byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray());
        return android.util.Base64.encodeToString(digest, android.util.Base64.NO_WRAP);
    }

    private static void remember(ProxySettings settings) throws Exception {
        Set<String> known = new HashSet<>(prefs().getStringSet(OWNED, java.util.Collections.emptySet()));
        known.add(fingerprint(settings));
        if (!prefs().edit().putStringSet(OWNED, known).commit()) throw new java.io.IOException("proxy ownership unavailable");
    }

    private static ProxySettings.Type legacySnapshotType(String secret, int port) {
        if (secret != null && (secret.regionMatches(true, 0, "vless://", 0, 8) || secret.regionMatches(true, 0, "xray://", 0, 7)
                || secret.regionMatches(true, 0, "hy2://", 0, 6) || secret.regionMatches(true, 0, "hysteria2://", 0, 12))) return ProxySettings.Type.OUTBOUND;
        if (port == 0) return ProxySettings.Type.WEB;
        return secret == null || secret.isEmpty() ? ProxySettings.Type.SOCKS5 : ProxySettings.Type.MTPROTO;
    }

    private static void loadSnapshot() {
        if (snapshot != null || !prefs().getBoolean(SNAP_PRESENT, false)) return;
        String secret = prefs().getString(SNAP_SECRET, ""); int port = prefs().getInt(SNAP_PORT, 0);
        ProxySettings settings = ProxySettings.builder().setType(prefs().contains(SNAP_TYPE)
                        ? ProxySettings.intToType(prefs().getInt(SNAP_TYPE, 0)) : legacySnapshotType(secret, port))
                .setAddress(prefs().getString(SNAP_HOST, "")).setPort(port).setUser(prefs().getString(SNAP_USER, ""))
                .setPassword(prefs().getString(SNAP_PASS, "")).setSecret(secret).build();
        boolean calls = prefs().getBoolean(SNAP_CALLS, false);
        snapshot = new ProxySnapshot(settings, prefs().getBoolean(SNAP_ENABLED, false), calls,
                prefs().getBoolean(SNAP_CALLS_ALIAS, calls), prefs().getBoolean(SNAP_USE_PROXY, calls));
    }

    private static void captureSnapshot(Selection selected) {
        loadSnapshot();
        if (snapshot != null) return;
        boolean ours = isOwnedProxy(selected.currentSettings != null ? selected.currentSettings : selected.settings);
        ProxySettings settings = ours ? ProxySettings.EMPTY
                : selected.currentSettings != null ? selected.currentSettings : selected.settings;
        snapshot = new ProxySnapshot(settings, !ours && selected.enabled, !ours && selected.calls,
                !ours && selected.callsAlias, !ours && selected.useProxy);
        ProxySnapshot saved = snapshot;
        prefs().edit().putBoolean(SNAP_PRESENT, true).putBoolean(SNAP_ENABLED, saved.enabled)
                .putString(SNAP_HOST, settings.getAddress()).putInt(SNAP_PORT, settings.getPort())
                .putString(SNAP_USER, settings.getUser()).putString(SNAP_PASS, settings.getPassword())
                .putString(SNAP_SECRET, settings.getSecret()).putInt(SNAP_TYPE, ProxySettings.typeToInt(settings.getType()))
                .putBoolean(SNAP_CALLS, saved.calls).putBoolean(SNAP_CALLS_ALIAS, saved.callsAlias)
                .putBoolean(SNAP_USE_PROXY, saved.useProxy).commit();
    }

    private static void discardSnapshot(boolean discardCalls) {
        snapshot = null;
        prefs().edit().remove(SNAP_PRESENT).remove(SNAP_ENABLED).remove(SNAP_HOST).remove(SNAP_PORT)
                .remove(SNAP_USER).remove(SNAP_PASS).remove(SNAP_SECRET).remove(SNAP_TYPE).remove(SNAP_CALLS)
                .remove(SNAP_CALLS_ALIAS).remove(SNAP_USE_PROXY).commit();
        setVpnSuspended(false);
        if (discardCalls) finishCalls(false);
    }

    private static void finishCalls(boolean restore) {
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            SharedPreferences accountPrefs = MessagesController.getMainSettings(account);
            String key = "tgws_proxy_p2p_backup_" + account;
            if (!accountPrefs.contains(key)) continue;
            SharedPreferences.Editor editor = accountPrefs.edit();
            int saved = accountPrefs.getInt(key, -1);
            if (restore && saved >= 0 && accountPrefs.getInt("calls_p2p", -1) == 2) editor.putInt("calls_p2p", saved);
            editor.remove(key).apply();
        }
    }

    private static boolean writeSelection(Selection expected, ProxySettings settings, boolean enabled,
                                          boolean calls, boolean callsAlias, boolean useProxy, boolean suspend) {
        SharedConfig.ProxyInfo target = !suspend && settings.isValid() ? SharedConfig.addProxy(new SharedConfig.ProxyInfo(settings)) : null;
        if (!expected.unchanged()) return false;
        SharedConfig.currentProxy = target;
        SharedPreferences.Editor editor = prefs().edit();
        editor.putInt("proxy_type", ProxySettings.typeToInt(settings.getType())).putString("proxy_ip", settings.getAddress())
                .putInt("proxy_port", settings.getPort()).putString("proxy_user", settings.getUser())
                .putString("proxy_pass", settings.getPassword()).putString("proxy_secret", settings.getSecret())
                .putBoolean("proxy_enabled", enabled).putBoolean("proxy_enabled_calls", calls)
                .putBoolean("proxy_calls_enabled", callsAlias).putBoolean("calls_use_proxy", useProxy);
        if (!editor.commit() || SharedConfig.currentProxy != target
                || !settings.equals(ProxySettings.fromSharedPreferences(prefs()))
                || prefs().getBoolean("proxy_enabled", !enabled) != enabled) return false;
        ConnectionsManager.setProxySettings(enabled, settings);
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            if (SharedConfig.currentProxy != target || !settings.equals(ProxySettings.fromSharedPreferences(prefs()))) return false;
            if (UserConfig.getInstance(account).isClientActivated()) ConnectionsManager.getInstance(account).checkConnection();
        }
        SharedConfig.markProxyListChanged();
        Utilities.globalQueue.postRunnable(() -> { SharedConfig.saveProxyList(); SharedConfig.saveConfig(); });
        AndroidUtilities.runOnUIThread(NOTIFY_RUNNABLE, 0);
        return SharedConfig.currentProxy == target && settings.equals(ProxySettings.fromSharedPreferences(prefs()));
    }

    private static boolean restoreSnapshot(boolean suspended) {
        loadSnapshot();
        if (!(suspended ? suspendedOwn() : activeOwn())) { discardSnapshot(true); return true; }
        ProxySnapshot previous = snapshot;
        Selection expected = new Selection();
        ProxySettings settings = previous == null ? ProxySettings.EMPTY : previous.settings;
        boolean restored = writeSelection(expected, settings, previous != null && previous.enabled,
                previous != null && previous.calls, previous != null && previous.callsAlias, previous != null && previous.useProxy, false);
        if (restored) { finishCalls(true); discardSnapshot(false); }
        else if (!activeOwn() && !suspendedOwn()) discardSnapshot(true);
        return restored;
    }

    public static synchronized boolean apply(int port, boolean enable, String secret, String localHost) {
        synchronized (PROXY_LIST_LOCK) {
            try {
                SharedConfig.loadProxyList();
                if (!enable) {
                    if (suspendedOwn() && FGBypassConfig.suspendOnVpn && FGVpnDetector.isVpnActiveFresh()) return true;
                    return restoreSnapshot(suspendedOwn());
                }
                if (hasForeignProxy() || FGBypassConfig.suspendOnVpn && FGVpnDetector.isVpnActiveFresh()) {
                    if (hasForeignProxy()) discardSnapshot(true);
                    return false;
                }
                String sec = secret == null ? "" : secret.trim();
                if (!WsBypassCore.LOCAL_PROXY_HOST.equals(localHost) || port <= 0 || port > 65535
                        || sec.isEmpty() || !sec.equals(MtprotoHandshake.validSecretHex(sec))) return false;
                Selection expected = new Selection();
                if (!activeOwn() && !suspendedOwn()) discardSnapshot(true);
                if (!expected.unchanged()) return false;
                captureSnapshot(expected);
                if (!expected.unchanged()) { discardSnapshot(true); return false; }
                ProxySettings target = ProxySettings.builder().setType(ProxySettings.Type.MTPROTO)
                        .setAddress(localHost).setPort(port).setSecret(sec).build();
                remember(target);
                if (!expected.unchanged()) { discardSnapshot(true); return false; }
                boolean calls = com.th3nekit.finegram.net.bypass.voip.VoipBypassConfig.isVoipBypassEnabled();
                if (!writeSelection(expected, target, true, calls, calls, calls, false)) {
                    if (!activeOwn()) discardSnapshot(true);
                    return false;
                }
                setVpnSuspended(false);
                if (calls) {
                    for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
                        SharedPreferences p = MessagesController.getMainSettings(account);
                        String key = "tgws_proxy_p2p_backup_" + account;
                        if (!p.contains(key)) p.edit().putInt(key, p.getInt("calls_p2p", -1)).apply();
                        p.edit().putInt("calls_p2p", 2).apply();
                    }
                }
                return isLocalProxyActive(localHost, port, sec);
            } catch (Throwable ignored) { return false; }
        }
    }

    public static boolean isVpnSuspended() { return vpnSuspended || prefs().getBoolean(SNAP_VPN_SUSPENDED, false); }
    private static void setVpnSuspended(boolean value) { vpnSuspended = value; prefs().edit().putBoolean(SNAP_VPN_SUSPENDED, value).apply(); }

    public static synchronized void suspendForVpn(String localHost) {
        synchronized (PROXY_LIST_LOCK) {
            if (!activeOwn()) { if (hasForeignProxy()) discardSnapshot(true); return; }
            Selection expected = new Selection();
            captureSnapshot(expected);
            if (!expected.unchanged()) { discardSnapshot(true); return; }
            setVpnSuspended(true);
            if (!expected.unchanged() || !writeSelection(expected, expected.settings, false, false, false, false, true)) {
                if (!suspendedOwn()) discardSnapshot(true);
            }
        }
    }

    public static synchronized void restoreForVpn() {
        synchronized (PROXY_LIST_LOCK) {
            if (!isVpnSuspended() || FGVpnDetector.isVpnActiveFresh()) return;
            if (!suspendedOwn()) { discardSnapshot(true); return; }
            restoreSnapshot(true);
        }
    }

    public static boolean isLocalProxyActive(String host, int port, String secret) {
        synchronized (PROXY_LIST_LOCK) {
            ProxySettings wanted = ProxySettings.builder().setType(ProxySettings.Type.MTPROTO)
                    .setAddress(host).setPort(port).setSecret(secret).build();
            Selection selected = new Selection();
            return selected.enabled && isOwnedProxy(wanted) && wanted.equals(selected.settings)
                    && selected.currentSettings != null && wanted.equals(selected.currentSettings)
                    && isLocalEntryPresent(host, port);
        }
    }

    public static boolean isLocalEntryPresent(String host, int port) {
        synchronized (PROXY_LIST_LOCK) {
            for (SharedConfig.ProxyInfo entry : SharedConfig.proxyList) {
                if (host.equals(entry.settings.getAddress()) && port == entry.settings.getPort() && isOwnedProxy(entry.settings)) return true;
            }
            return false;
        }
    }

    public static synchronized void forceClearCurrent(String host) {
        synchronized (PROXY_LIST_LOCK) {
            if (SharedConfig.currentProxy != null && host.equals(SharedConfig.currentProxy.settings.getAddress())
                    && isOwnedProxy(SharedConfig.currentProxy.settings)) { SharedConfig.currentProxy = null; SharedConfig.markProxyListChanged(); }
        }
    }

    public static synchronized void removeLocalFromList(String host) {
        synchronized (PROXY_LIST_LOCK) {
            SharedConfig.loadProxyList();
            boolean changed = false;
            for (SharedConfig.ProxyInfo entry : new ArrayList<>(SharedConfig.proxyList)) {
                if (!host.equals(entry.settings.getAddress()) || !isOwnedProxy(entry.settings)) continue;
                if (entry == SharedConfig.currentProxy && prefs().getBoolean("proxy_enabled", false)) continue;
                if (entry == SharedConfig.currentProxy) SharedConfig.currentProxy = null;
                changed |= SharedConfig.proxyList.remove(entry);
            }
            if (changed) { SharedConfig.markProxyListChanged(); SharedConfig.saveProxyList(); }
        }
    }

    private static final Runnable NOTIFY_RUNNABLE = () -> {
        if (!NOTIFY_IN_FLIGHT.compareAndSet(false, true)) return;
        try { NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged); }
        finally { NOTIFY_IN_FLIGHT.set(false); }
    };
}
