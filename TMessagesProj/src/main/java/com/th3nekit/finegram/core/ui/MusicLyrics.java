/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui;

import org.telegram.messenger.audioinfo.AudioInfo;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.HttpsURLConnection;

public final class MusicLyrics {
    private static final int MAX_LYRICS_CHARS = 32 * 1024;
    private static final Pattern WHITESPACE = Pattern.compile("[\\s\\p{Z}]+");
    private static final String TIMESTAMP = "(?:[0-9]{1,3}:)?[0-9]{1,3}:[0-5][0-9](?:[.:][0-9]{1,3})?";
    private static final Pattern INLINE_TIMESTAMP = Pattern.compile("<" + TIMESTAMP + ">");
    private static final Pattern TIMED_LINE = Pattern.compile(
            "^[ \\t]*+(?:(?:\\[" + TIMESTAMP + "\\]|" + INLINE_TIMESTAMP + ")[ \\t]*+)++",
            Pattern.MULTILINE);
    private static final Pattern LRC_HEADER = Pattern.compile(
            "[ \\t]*\\[(?:ar|al|ti|au|by|offset|length|re|ve|la):[^\\]]*\\][ \\t]*",
            Pattern.CASE_INSENSITIVE);

    private MusicLyrics() {}

    public static LyricsDocument parse(String raw, String sourceName) {
        return LyricsParser.parse(raw, sourceName);
    }

    public static LyricsDocument fromAudioInfo(AudioInfo meta) {
        if (meta == null) return null;
        LyricsDocument synced = LyricsParser.sylt(meta.getSynchronizedLyrics());
        LyricsDocument embedded = parse(meta.getLyrics(), "Embedded");
        return synced != null && (embedded == null || synced.sync.ordinal() >= embedded.sync.ordinal()) ? synced : embedded;
    }

    public static SpicyLyricsProvider.Attribution getAttribution(LyricsDocument document) {
        return SpicyLyricsProvider.attribution(document);
    }

    public static final class Request {
        private boolean cancelled;
        private HttpsURLConnection connection;

        public String fetch(String title, String artist, String album, int durationSeconds) throws IOException {
            LyricsDocument document = fetchDocument(title, artist, album, durationSeconds);
            return document == null ? null : document.text;
        }

        public LyricsDocument fetchDocument(String title, String artist, String album, int durationSeconds) throws IOException {
            return SpicyLyricsProvider.fetch(title, artist, album, durationSeconds, this);
        }

        public void cancel() {
            HttpsURLConnection active;
            synchronized (this) {
                cancelled = true;
                active = connection;
                connection = null;
            }
            if (active == null) return;
            if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                com.th3nekit.finegram.helpers.FGNetwork.execute(active::disconnect);
            } else {
                active.disconnect();
            }
        }

        synchronized void checkCancelled() throws InterruptedIOException {
            if (cancelled || Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Lyrics request cancelled");
        }

        synchronized void attach(HttpsURLConnection active) throws InterruptedIOException {
            checkCancelled();
            connection = active;
        }

        void release(HttpsURLConnection active) {
            synchronized (this) {if (connection == active) connection = null;}
            active.disconnect();
        }
    }

    public static String fetch(String title, String artist, String album, int durationSeconds) throws IOException {
        return new Request().fetch(title, artist, album, durationSeconds);
    }

    public static String clean(String raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        if (raw.length() > MAX_LYRICS_CHARS) {
            int end = MAX_LYRICS_CHARS;
            if (Character.isHighSurrogate(raw.charAt(end - 1)) && Character.isLowSurrogate(raw.charAt(end))) {
                end--;
            }
            raw = raw.substring(0, end);
        }
        if (raw.charAt(0) == '\ufeff') {
            raw = raw.substring(1);
        }
        String text = raw.replace("\r\n", "\n").replace('\r', '\n')
                .replace('\u0085', '\n').replace('\u2028', '\n').replace('\u2029', '\n');
        if (TIMED_LINE.matcher(text).find()) {
            StringBuilder plain = new StringBuilder(text.length());
            boolean inHeader = true;
            for (String line : text.split("\n", -1)) {
                if (inHeader && LRC_HEADER.matcher(line).matches()) {
                    continue;
                }
                Matcher time = TIMED_LINE.matcher(line);
                if (time.lookingAt()) {
                    inHeader = false;
                    line = INLINE_TIMESTAMP.matcher(line.substring(time.end())).replaceAll("");
                }
                plain.append(line).append('\n');
            }
            text = plain.toString();
        }
        text = text.trim();
        return text.isEmpty() || WHITESPACE.matcher(text).matches() ? null : text;
    }

}
