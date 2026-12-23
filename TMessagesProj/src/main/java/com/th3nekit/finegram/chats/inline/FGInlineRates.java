/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.chats.inline;

import android.app.Activity;
import android.content.SharedPreferences;

import com.th3nekit.finegram.helpers.FGNetwork;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

public final class FGInlineRates {

    private static final String PREF_JSON = "FG_InlineRatesJson";
    private static final String PREF_TS = "FG_InlineRatesTs";
    private static final String PREF_DATE = "FG_InlineRatesDate";
    private static final long TTL_MS = 6L * 60 * 60 * 1000;
    private static final long RETRY_MS = 60 * 1000;

    private static final Map<String, Double> DEFAULTS = new HashMap<>();
    static {
        DEFAULTS.put("USD", 1.0);
        DEFAULTS.put("USDT", 1.0);
        DEFAULTS.put("EUR", 0.9346);
        DEFAULTS.put("RUB", 83.05);
        DEFAULTS.put("GBP", 0.7825);
        DEFAULTS.put("UAH", 45.24);
        DEFAULTS.put("KZT", 464.4);
        DEFAULTS.put("BYN", 3.031);
        DEFAULTS.put("TRY", 51.47);
        DEFAULTS.put("CNY", 6.712);
        DEFAULTS.put("JPY", 161.7);
        DEFAULTS.put("PLN", 4.136);
        DEFAULTS.put("AED", 3.6725);
        DEFAULTS.put("CHF", 0.8664);
        DEFAULTS.put("CAD", 1.4387);
        DEFAULTS.put("AUD", 1.5414);
        DEFAULTS.put("INR", 92.5);
        DEFAULTS.put("KRW", 1333.1);
        DEFAULTS.put("BRL", 5.674);
    }

    private static volatile Map<String, Double> cached;
    private static volatile boolean refreshing;
    private static volatile long lastAttempt;
    private static Runnable listener;

    private FGInlineRates() {
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("mainconfig", Activity.MODE_PRIVATE);
    }

    public static Map<String, Double> getRates() {
        Map<String, Double> map = cached;
        if (map == null) {
            map = loadSaved();
            cached = map;
        }
        maybeRefreshAsync();
        return map;
    }

    public static void setListener(Runnable onRefreshed) {
        listener = onRefreshed;
    }

    public static boolean isRefreshing() {
        return refreshing;
    }

    public static long updatedAt() {
        SharedPreferences prefs = prefs();
        long date = prefs.getLong(PREF_DATE, 0L);
        return date > 0 ? date : prefs.getLong(PREF_TS, 0L);
    }

    public static double convert(double amount, String fromCode, String toCode) {
        if (fromCode.equals(toCode)) {
            return amount;
        }
        Map<String, Double> rates = getRates();
        Double rFrom = rates.get(fromCode);
        Double rTo = rates.get(toCode);
        if (rFrom == null || rTo == null || rFrom <= 0) {
            return Double.NaN;
        }
        return (amount / rFrom) * rTo;
    }

    private static Map<String, Double> loadSaved() {
        Map<String, Double> result = new HashMap<>(DEFAULTS);
        try {
            String raw = prefs().getString(PREF_JSON, null);
            if (raw != null && !raw.isEmpty()) {
                JSONObject obj = new JSONObject(raw);
                Iterator<String> it = obj.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    double v = obj.optDouble(k, -1);
                    if (v > 0 && Double.isFinite(v)) {
                        result.put(k, v);
                    }
                }
                result.put("USDT", 1.0);
            }
        } catch (Throwable ignored) {
        }
        return Collections.unmodifiableMap(result);
    }

    private static void maybeRefreshAsync() {
        long last = prefs().getLong(PREF_TS, 0L);
        long now = System.currentTimeMillis();
        if (refreshing || now - last < TTL_MS || now - lastAttempt < RETRY_MS) {
            return;
        }
        refreshing = true;
        lastAttempt = now;
        FGNetwork.execute(() -> {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL("https://open.er-api.com/v6/latest/USD").openConnection();
                conn.setConnectTimeout(6000);
                conn.setReadTimeout(8000);
                conn.setRequestProperty("Accept", "application/json");
                if (conn.getResponseCode() == 200) {
                    StringBuilder sb = new StringBuilder();
                    try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = br.readLine()) != null) {
                            sb.append(line);
                        }
                    }
                    JSONObject root = new JSONObject(sb.toString());
                    JSONObject rates = root.optJSONObject("rates");
                    if (rates != null && rates.length() > 10) {
                        prefs().edit()
                                .putString(PREF_JSON, rates.toString())
                                .putLong(PREF_TS, System.currentTimeMillis())
                                .putLong(PREF_DATE, root.optLong("time_last_update_unix") * 1000)
                                .apply();
                        cached = loadSaved();
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                if (conn != null) conn.disconnect();
                refreshing = false;
                AndroidUtilities.runOnUIThread(() -> {
                    if (listener != null) listener.run();
                });
            }
        });
    }
}
