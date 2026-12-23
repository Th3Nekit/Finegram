/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class LyricsDocument {
    public enum Sync { PLAIN, LINE, WORD }
    public final String text, sourceName, sourceUrl;
    public final List<Line> lines;
    public final Sync sync;
    public final boolean duet;
    static final int MAX_TEXT = 32 * 1024;
    static final long MAX_TIME = 24 * 60 * 60 * 1000L;

    public LyricsDocument(String text, String sourceName, String sourceUrl, List<Line> lines, Sync sync) {
        this.sourceName = safe(sourceName, 128);
        this.sourceUrl = sourceUrl != null && sourceUrl.startsWith("https://") ? safe(sourceUrl, 2048) : "";
        ArrayList<Line> copy = new ArrayList<>();
        StringBuilder all = new StringBuilder();
        Sync actual = Sync.PLAIN;
        if (lines != null) for (Line line : lines) {
            if (line == null || copy.size() >= 2048 || all.length() + line.text.length() + 1 > MAX_TEXT) break;
            copy.add(line);
            if (all.length() > 0) all.append('\n');
            all.append(line.text);
            if (line.startMs >= 0 && actual == Sync.PLAIN) actual = Sync.LINE;
            if (!line.words.isEmpty()) actual = Sync.WORD;
        }
        boolean left = false, right = false;
        for (Line line : copy) {
            if (line.background) continue;
            if (line.opposite) right = true; else left = true;
        }
        if (right && !left) {
            for (int i = 0; i < copy.size(); i++) {
                Line line = copy.get(i);
                copy.set(i, new Line(line.text, line.startMs, line.endMs, line.words, line.background, false));
            }
            right = false;
        }
        this.duet = left && right;
        this.lines = Collections.unmodifiableList(copy);
        this.text = copy.isEmpty() ? safe(text, MAX_TEXT) : all.toString();
        this.sync = actual;
    }

    public static final class Line {
        public final String text;
        public final long startMs, endMs;
        public final List<Word> words;
        public final boolean background, opposite;
        public Line(String text, long startMs, long endMs, List<Word> words, boolean background) {
            this(text, startMs, endMs, words, background, false);
        }
        public Line(String text, long startMs, long endMs, List<Word> words, boolean background, boolean opposite) {
            this.opposite = opposite;
            this.text = safe(text, MAX_TEXT);
            this.startMs = validTime(startMs);
            this.endMs = this.startMs >= 0 && endMs >= this.startMs ? validTime(endMs) : -1;
            this.background = background;
            ArrayList<Word> copy = new ArrayList<>();
            int previous = 0;
            if (words != null && this.startMs >= 0) for (Word word : words) {
                if (copy.size() >= 4096) break;
                if (word == null || word.startChar < previous || word.endChar > this.text.length()
                        || word.endChar <= word.startChar || word.startMs < this.startMs
                        || word.endMs < word.startMs || (this.endMs >= 0 && word.endMs > this.endMs)
                        || splitSurrogate(this.text, word.startChar) || splitSurrogate(this.text, word.endChar)) continue;
                copy.add(word);
                previous = word.endChar;
            }
            this.words = Collections.unmodifiableList(copy);
        }
    }

    public static final class Word {
        public final int startChar, endChar;
        public final long startMs, endMs;
        public Word(int startChar, int endChar, long startMs, long endMs) {
            this.startChar = startChar;
            this.endChar = endChar;
            this.startMs = validTime(startMs);
            this.endMs = endMs >= this.startMs && this.startMs >= 0 ? validTime(endMs) : -1;
        }
    }

    static long validTime(long time) { return time >= 0 && time <= MAX_TIME ? time : -1; }
    static boolean splitSurrogate(String s, int at) {
        return at > 0 && at < s.length() && Character.isHighSurrogate(s.charAt(at - 1)) && Character.isLowSurrogate(s.charAt(at));
    }
    static String safe(String s, int max) {
        if (s == null) return "";
        int end = Math.min(max, s.length());
        if (splitSurrogate(s, end)) end--;
        StringBuilder out = new StringBuilder(end);
        for (int i = 0; i < end; i++) {
            char c = s.charAt(i);
            out.append((c < 32 && c != '\n' && c != '\t') || c == 127 ? ' ' : c);
        }
        return out.toString();
    }
}
