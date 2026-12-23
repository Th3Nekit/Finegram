/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.net.bypass;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;


public final class FGBypassConfig {

    public static final String PREFS_NAME = "finegram_bypass";

    private static volatile SharedPreferences cached;

    public static SharedPreferences prefs() {
        SharedPreferences p = cached;
        if (p == null) {
            synchronized (FGBypassConfig.class) {
                p = cached;
                if (p == null) {
                    p = ApplicationLoader.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                    cached = p;
                }
            }
        }
        return p;
    }

    public static SharedPreferences.Editor editor() {
        return prefs().edit();
    }

    public static boolean enabled = loadEnabledWithSentinel();

    private static boolean loadEnabledWithSentinel() {
        SharedPreferences p = prefs();
        if (!p.getBoolean("configured", false)) {
            p.edit().putBoolean("configured", true).putBoolean("enabled", true).apply();
            return true;
        }
        return p.getBoolean("enabled", true);
    }

    public static void setEnabled(boolean v) {
        com.th3nekit.finegram.net.bypass.voip.VoipBypassConfig.mutateRelayState(() -> {
            if (enabled == v) return false;
            enabled = v;
            return true;
        });
        editor().putBoolean("enabled", v).apply();
    }

    public static int localPort = prefs().getInt("local_port", 0);

    public static java.util.Set<String> usedLocalPorts() {
        final java.util.Set<String> stored = prefs().getStringSet("used_local_ports", null);
        return stored == null ? new java.util.HashSet<>() : new java.util.HashSet<>(stored);
    }

    public static void forgetUsedLocalPort(int v) {
        final java.util.Set<String> used = usedLocalPorts();
        if (used.remove(String.valueOf(v))) {
            editor().putStringSet("used_local_ports", used).apply();
        }
    }

    public static void setLocalPort(int v) {
        localPort = v;
        final java.util.Set<String> used = usedLocalPorts();
        if (v > 0 && used.add(String.valueOf(v))) {
            while (used.size() > 12) {
                used.remove(used.iterator().next());
            }
            editor().putStringSet("used_local_ports", used).apply();
        }
        editor().putInt("local_port", v).apply();
    }

    public static boolean disableProxyOnVpn = prefs().getBoolean("disable_proxy_on_vpn", false);

    public static void setDisableProxyOnVpn(boolean v) {
        disableProxyOnVpn = v;
        editor().putBoolean("disable_proxy_on_vpn", v).apply();
    }

    public static boolean proxyWasOnBeforeVpn = prefs().getBoolean("proxy_was_on_before_vpn", false);

    public static void setProxyWasOnBeforeVpn(boolean v) {
        proxyWasOnBeforeVpn = v;
        editor().putBoolean("proxy_was_on_before_vpn", v).apply();
    }

    public static boolean suspendOnVpn = prefs().getBoolean("suspend_on_vpn", true);

    public static void setSuspendOnVpn(boolean v) {
        com.th3nekit.finegram.net.bypass.voip.VoipBypassConfig.mutateRelayState(() -> {
            if (suspendOnVpn == v) return false;
            suspendOnVpn = v;
            return true;
        });
        editor().putBoolean("suspend_on_vpn", v).apply();
    }

    public static final int SOURCE_TGWS = 0;
    public static final int SOURCE_RELAY = 1;
    public static final int SOURCE_MIXED = 2;
    public static final int SOURCE_WAYLINE = 3;

    private static int normalizeSource(int v) {
        return v == SOURCE_RELAY || v == SOURCE_MIXED || v == SOURCE_WAYLINE ? v : SOURCE_TGWS;
    }

    public static int source = loadSource();

    private static int loadSource() {
        SharedPreferences p = prefs();
        if (p.contains("source")) {
            return normalizeSource(p.getInt("source", SOURCE_MIXED));
        }
        if (p.contains("route")) {
            final int old = p.getInt("route", 0);
            final int migrated = (old == 0 || old == 2) ? SOURCE_RELAY : SOURCE_TGWS;
            p.edit().putInt("source", migrated).remove("route")
                    .remove("tgws_direct").remove("tgws_cloudflare").apply();
            return migrated;
        }
        return SOURCE_MIXED;
    }

    public static void setSource(int v) {
        if (source != normalizeSource(v)) FGBypassVless.stop();
        source = normalizeSource(v);
        editor().putInt("source", source).apply();
    }

    public static boolean tgwsFirst() {
        return source == SOURCE_TGWS;
    }

    public static boolean mixedRouting() {
        return source == SOURCE_MIXED;
    }

    public static boolean waylineOnly() {
        return source == SOURCE_WAYLINE;
    }

    public static int lastDc = prefs().getInt("last_dc", 0);

    public static void rememberDc(int dc) {
        if (dc <= 0 || dc == lastDc) return;
        lastDc = dc;
        editor().putInt("last_dc", dc).apply();
    }

    public static String mtprotoSecret = loadOrGenerateSecret();

    private static String loadOrGenerateSecret() {
        SharedPreferences p = prefs();
        String s = p.getString("mtproto_secret", "");
        String normalized = MtprotoHandshake.validSecretHex(s);
        if (!normalized.isEmpty()) {
            if (!normalized.equals(s)) p.edit().putString("mtproto_secret", normalized).apply();
            return normalized;
        }
        String gen = MtprotoHandshake.generateSecretHex();
        p.edit().putString("mtproto_secret", gen).apply();
        return gen;
    }

    public static void setMtprotoSecret(String v) {
        String norm = MtprotoHandshake.validSecretHex(v);
        if (norm.isEmpty()) {
            
            return;
        }
        mtprotoSecret = norm;
        editor().putString("mtproto_secret", norm).apply();
    }

    private FGBypassConfig() {}
}
