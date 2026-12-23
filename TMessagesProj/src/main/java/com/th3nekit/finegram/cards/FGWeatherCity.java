/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.cards;

import android.text.TextUtils;

import com.th3nekit.finegram.helpers.FGNetwork;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class FGWeatherCity {

    public interface Callback {
        void onResult(List<FGWeatherCity> cities);
    }

    private static final String ENDPOINT = "https://geocoding-api.open-meteo.com/v1/search";
    private static final int LIMIT = 8;
    private static final int MAX_BYTES = 256 * 1024;

    private static final Map<String, String> SHORT_NAMES = new HashMap<>();
    static {
        SHORT_NAMES.put("питер", "Санкт-Петербург");
        SHORT_NAMES.put("спб", "Санкт-Петербург");
        SHORT_NAMES.put("мск", "Москва");
        SHORT_NAMES.put("екб", "Екатеринбург");
        SHORT_NAMES.put("нск", "Новосибирск");
        SHORT_NAMES.put("нижний", "Нижний Новгород");
        SHORT_NAMES.put("ростов", "Ростов-на-Дону");
    }

    public final String name;
    public final String region;
    public final double lat;
    public final double lng;

    private FGWeatherCity(String name, String region, double lat, double lng) {
        this.name = name;
        this.region = region;
        this.lat = lat;
        this.lng = lng;
    }

    public void select() {
        try {
            FGCardsConfig.setCustomWeather(new JSONObject().put("lat", lat).put("lng", lng).toString(), name);
        } catch (JSONException e) {
            FileLog.e(e);
        }
    }

    public static void search(String query, Callback callback) {
        String name = query.trim();
        String full = SHORT_NAMES.get(name.toLowerCase(Locale.ROOT));
        String request = full != null ? full : name;
        Locale locale = LocaleController.getInstance().getCurrentLocale();
        String language = (locale != null ? locale : Locale.getDefault()).getLanguage();
        FGNetwork.execute(() -> {
            List<FGWeatherCity> cities = null;
            try {
                cities = parse(download(request, language));
            } catch (Exception e) {
                FileLog.e(e);
            }
            List<FGWeatherCity> result = cities;
            AndroidUtilities.runOnUIThread(() -> callback.onResult(result));
        });
    }

    private static String download(String name, String language) throws IOException {
        URL url = new URL(ENDPOINT + "?name=" + URLEncoder.encode(name, "UTF-8") + "&count=" + LIMIT
                + "&language=" + language + "&format=json");
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(8000);
        try {
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                throw new IOException("HTTP " + connection.getResponseCode());
            }
            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                    if (out.size() > MAX_BYTES) throw new IOException("Response is too large");
                }
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            connection.disconnect();
        }
    }

    private static List<FGWeatherCity> parse(String json) throws JSONException {
        List<FGWeatherCity> cities = new ArrayList<>();
        JSONArray results = new JSONObject(json).optJSONArray("results");
        if (results == null) return cities;
        for (int i = 0; i < results.length(); i++) {
            JSONObject item = results.getJSONObject(i);
            String name = item.optString("name");
            if (TextUtils.isEmpty(name)) continue;
            String area = item.optString("admin1");
            String country = item.optString("country");
            String region = TextUtils.isEmpty(area) || area.equals(name) ? country
                    : TextUtils.isEmpty(country) ? area : area + ", " + country;
            cities.add(new FGWeatherCity(name, region, item.getDouble("latitude"), item.getDouble("longitude")));
        }
        return cities;
    }
}
