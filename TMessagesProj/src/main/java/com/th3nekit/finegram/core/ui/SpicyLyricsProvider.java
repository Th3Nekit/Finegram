/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;
import org.telegram.messenger.BuildConfig;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.TimeZone;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;

import javax.net.ssl.HttpsURLConnection;

public final class SpicyLyricsProvider {
    private static final String ENDPOINT = "https://fin.th3web.com/api/finegram/lyrics/spicy/v1";
    private static final String PROVIDER = "spicy_lyrics";
    private static final String CACHE_VERSION = "spicy-api-v1";
    private static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final long START = System.nanoTime();
    private static final LinkedHashMap<String, Entry> CACHE = new LinkedHashMap<>(16, 0.75f, true);
    private static final WeakHashMap<LyricsDocument, Attribution> CREDITS = new WeakHashMap<>();
    private static long retryAt;
    private static String retryCode = "spicy_unavailable";

    public static final class Attribution {
        public final String catalogueSource, uploaderName, uploaderUrl, makerName, makerUrl;
        private Attribution(JSONObject raw, String catalogueSource) throws IOException {
            this.catalogueSource = catalogueSource;
            JSONObject uploader = raw == null ? null : raw.optJSONObject("Uploader");
            JSONObject maker = raw == null ? null : raw.optJSONObject("Maker");
            uploaderName = name(uploader); uploaderUrl = creditUrl(uploader);
            makerName = name(maker); makerUrl = creditUrl(maker);
        }
        private static String name(JSONObject person) throws IOException {
            if (person == null) return "";
            String value = string(person, "username");
            if (!metadata(value) || compact(value).isEmpty()) throw error("spicy_attribution_invalid");
            return LyricsDocument.safe(value, 128);
        }
        private static String creditUrl(JSONObject person) throws IOException {
            String url = string(person, "url");
            if (url == null) return "";
            if (!url.matches("https://spicylyrics\\.org/uid/[A-Za-z0-9_-]{1,128}")) throw error("spicy_attribution_invalid");
            return url;
        }
    }
    private static final class Entry {
        final LyricsDocument document;
        final long expires;
        final String provider;
        Entry(LyricsDocument document) {
            this.document = document; provider = CACHE_VERSION;
            expires = now() + (document == null ? 60_000 : 3_600_000);
        }
    }
    private SpicyLyricsProvider() {}

    static Attribution attribution(LyricsDocument document) {
        synchronized (CREDITS) {return CREDITS.get(document);}
    }

    static LyricsDocument fetch(String title, String artist, String album, int duration, MusicLyrics.Request request) throws IOException {
        request.checkCancelled();
        if (!metadata(title) || !metadata(artist) || album != null && !metadata(album) || duration < 0 || duration > 86400) return null;
        title = compact(title); artist = compact(artist); album = album == null ? "" : compact(album);
        if (title.isEmpty() || artist.isEmpty()) return null;
        String cacheKey = CACHE_VERSION + "|" + part(title) + part(artist) + part(album) + duration;
        synchronized (CACHE) {
            Entry cached = CACHE.get(cacheKey);
            if (cached != null && cached.provider.equals(CACHE_VERSION) && cached.expires > now()) {
                request.checkCancelled();return cached.document;
            }
            if (now() < retryAt) throw error(retryCode);
        }
        String query = "title=" + encode(title) + "&artist=" + encode(artist);
        if (!album.isEmpty()) query += "&album=" + encode(album);
        if (duration > 0) query += "&duration=" + duration;
        HttpsURLConnection connection = (HttpsURLConnection) new URL(ENDPOINT + "?" + query).openConnection();
        connection.setRequestMethod("GET");connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(5000);connection.setReadTimeout(6000);connection.setUseCaches(false);
        connection.setRequestProperty("Accept", "application/json");connection.setRequestProperty("Cache-Control", "no-store");
        connection.setRequestProperty("User-Agent", "Finegram/" + BuildConfig.BUILD_VERSION_STRING_FINEGRAM);
        try {request.attach(connection);} catch (IOException e) {connection.disconnect();throw e;}
        LyricsDocument document;
        try {
            request.checkCancelled();
            int status = connection.getResponseCode();
            request.checkCancelled();
            if (status >= 300 && status < 400) throw error("spicy_not_configured");
            if (status == 429 || status == 503) setRetry(connection, status == 429 ? "spicy_rate_limited" : "spicy_unavailable");
            String mime = connection.getContentType();
            if (mime == null || !"application/json".equalsIgnoreCase(mime.split(";", 2)[0].trim())) throw error("spicy_not_configured");
            String body = read(connection, status, request);
            JSONObject response;
            try {
                if (!LyricsParser.safeJson(body)) throw error("spicy_response_invalid");
                JSONTokener parser = new JSONTokener(body);
                Object root = parser.nextValue();
                if (!(root instanceof JSONObject) || parser.nextClean() != 0) throw error("spicy_response_invalid");
                response = (JSONObject) root;
            } catch (IOException e) {throw e;} catch (Exception e) {throw error("spicy_response_invalid");}
            if (response.optInt("schema", -1) != 1 || !PROVIDER.equals(string(response, "provider"))) throw error("spicy_not_configured");
            if (status == 404 && ("spicy_no_match".equals(string(response, "code")) || "spicy_no_lyrics".equals(string(response, "code")))) document = null;
            else if (status != 200) {
                String code = string(response, "code");
                if (code == null || !code.matches("spicy_(key_missing|key_invalid|rate_limited|unavailable|not_configured)")) code = "spicy_unavailable";
                synchronized (CACHE) {if (now() < retryAt) retryCode = code;}
                throw error(code);
            } else document = decode(response, title, artist, album, duration);
            request.checkCancelled();
        } finally {request.release(connection);}
        synchronized (CACHE) {
            CACHE.put(cacheKey, new Entry(document));
            while (CACHE.size() > 64) CACHE.remove(CACHE.keySet().iterator().next());
        }
        request.checkCancelled();
        return document;
    }

    private static LyricsDocument decode(JSONObject response, String title, String artist, String album, int duration) throws IOException {
        JSONObject track = response.optJSONObject("track");
        JSONObject lyrics = response.optJSONObject("lyrics");
        String id = string(track, "id");
        double actual = numeric(track, "duration");
        if (track == null || lyrics == null || id == null || !id.matches("[A-Za-z0-9]{22}")
                || !LyricsMatch.title(title, string(track, "title")) || !LyricsMatch.artists(artist, track.optJSONArray("artists"))
                || !finite(actual) || actual <= 0 || actual > 86400 || !LyricsMatch.duration(actual, duration)
                || !id.equals(string(lyrics, "id"))) throw error("spicy_track_mismatch");
        String catalogueSource = string(lyrics, "source");
        if (catalogueSource == null || !catalogueSource.matches("[A-Za-z0-9_-]{1,64}")) throw error("spicy_response_invalid");
        String type = string(lyrics, "Type");
        if (!"Static".equals(type) && !"Line".equals(type) && !"Syllable".equals(type)) throw error("spicy_response_invalid");
        validateTimes(lyrics, Math.min(LyricsDocument.MAX_TIME, Math.round(actual * 1000) + 2000), 0);
        Attribution credits = new Attribution(lyrics.optJSONObject("UploadAttribution"), catalogueSource);
        LyricsDocument parsed = MusicLyrics.parse(lyrics.toString(), "Spicy Lyrics");
        if (parsed == null) return null;
        LyricsDocument document = new LyricsDocument(parsed.text, "Spicy Lyrics", "https://spicylyrics.org/", parsed.lines, parsed.sync);
        synchronized (CREDITS) {CREDITS.put(document, credits);}
        return document;
    }
    private static void validateTimes(Object value, long limit, int depth) throws IOException {
        if (depth > 64 || Thread.currentThread().isInterrupted()) throw error("spicy_response_invalid");
        if (value instanceof JSONObject) {
            JSONObject object = (JSONObject) value;
            for (String name : new String[]{"StartTime", "EndTime"}) if (object.has(name) && !object.isNull(name)) {
                double time = numeric(object, name);
                if (!finite(time) || time < 0 || time * 1000 > limit) throw error("spicy_timing_invalid");
            }
            if (object.has("StartTime") && !object.isNull("StartTime") && object.has("EndTime") && !object.isNull("EndTime")
                    && numeric(object, "StartTime") > numeric(object, "EndTime")) throw error("spicy_timing_invalid");
            java.util.Iterator<String> names = object.keys();
            while (names.hasNext()) {
                Object child = object.opt(names.next());
                if (child instanceof JSONObject || child instanceof JSONArray) validateTimes(child, limit, depth + 1);
            }
        } else if (value instanceof JSONArray) {
            JSONArray array = (JSONArray) value;
            if (array.length() > 8192) throw error("spicy_response_invalid");
            for (int i = 0; i < array.length(); i++) validateTimes(array.opt(i), limit, depth + 1);
        }
    }
    private static String read(HttpsURLConnection connection, int status, MusicLyrics.Request request) throws IOException {
        if (connection.getContentLength() > MAX_BYTES) throw error("spicy_response_too_large");
        InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
        if (stream == null) throw error("spicy_not_configured");
        try (InputStream input = stream) {
            long deadline = now() + 8000;
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            while (true) {
                request.checkCancelled();
                int count = input.read(buffer, 0, Math.min(buffer.length, MAX_BYTES - body.size() + 1));
                request.checkCancelled();
                if (now() > deadline) throw new SocketTimeoutException("spicy_body_timeout");
                if (count < 0) break;
                if (count > MAX_BYTES - body.size()) throw error("spicy_response_too_large");
                body.write(buffer, 0, count);
            }
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(body.toByteArray())).toString();
        }
    }
    private static void setRetry(HttpsURLConnection connection, String code) {
        String header = connection.getHeaderField("Retry-After");
        long delay = 1000;
        try {delay = Math.min(3600, Math.max(1, Long.parseLong(header))) * 1000;} catch (Exception e) {
            try {
                SimpleDateFormat format = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US);
                format.setTimeZone(TimeZone.getTimeZone("GMT"));format.setLenient(false);
                Date date = format.parse(header);if (date != null) delay = date.getTime() - System.currentTimeMillis();
            } catch (Exception ignored) {}
        }
        delay = Math.min(3_600_000, Math.max(1000, delay));
        long next = now() + delay + ThreadLocalRandom.current().nextLong(delay / 3 + 1);
        synchronized (CACHE) {retryAt = Math.max(retryAt, next);retryCode = code;}
    }
    private static boolean metadata(String value) {
        if (value == null || value.length() > 256) return false;
        for (int i = 0; i < value.length(); i++) if (Character.isISOControl(value.charAt(i))) return false;
        return true;
    }
    private static String string(JSONObject object, String name) {Object v = object == null ? null : object.opt(name);return v instanceof String ? (String) v : null;}
    private static double numeric(JSONObject object, String name) {Object v = object == null ? null : object.opt(name);return v instanceof Number ? ((Number) v).doubleValue() : Double.NaN;}
    private static boolean finite(double v) {return !Double.isInfinite(v) && !Double.isNaN(v);}
    private static String compact(String v) {return v.replaceAll("[\\s\\p{Z}]+", " ").trim();}
    private static String key(String v) {return v == null ? "" : Normalizer.normalize(compact(v).toLowerCase(Locale.ROOT), Normalizer.Form.NFC);}
    private static String part(String v) {String key = key(v);return key.length() + ":" + key;}
    private static String encode(String v) throws IOException {return URLEncoder.encode(v, "UTF-8");}
    private static IOException error(String code) {return new IOException(code);}
    private static long now() {return (System.nanoTime() - START) / 1_000_000;}
}
