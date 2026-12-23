/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui;

import java.util.ArrayList;
import java.util.Comparator;

public final class LyricsTimeline {
    private static final long ENTER_LEAD_MS = 260, ENTER_MS = 420, EXIT_MS = 520;
    private final LyricsDocument document;
    private final int[] ordered;
    private final long[] ends;
    private final long[] prefixEnds;

    public LyricsTimeline(LyricsDocument document, long durationMs) {
        this.document = document;
        ArrayList<Integer> timed = new ArrayList<>();
        ends = new long[document.lines.size()];
        for (int i = 0; i < document.lines.size(); i++) {
            if (document.lines.get(i).startMs >= 0) timed.add(i);
        }
        timed.sort(Comparator.comparingLong(i -> document.lines.get(i).startMs));
        ordered = new int[timed.size()];
        prefixEnds = new long[timed.size()];
        long maximum = -1;
        for (int n = 0; n < ordered.length; n++) {
            int i = ordered[n] = timed.get(n);
            LyricsDocument.Line line = document.lines.get(i);
            long end = line.endMs;
            if (end <= line.startMs) {
                int next = n + 1;
                while (next < timed.size() && document.lines.get(timed.get(next)).startMs <= line.startMs) next++;
                end = next < timed.size() ? document.lines.get(timed.get(next)).startMs
                        : durationMs > line.startMs ? durationMs : Long.MAX_VALUE;
            }
            ends[i] = end;
            prefixEnds[n] = maximum = Math.max(maximum, end);
        }
    }

    private int latest(long positionMs) {
        int lo = 0, hi = ordered.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (document.lines.get(ordered[mid]).startMs <= positionMs) lo = mid + 1;
            else hi = mid;
        }
        return lo - 1;
    }

    public int focusAt(long positionMs) {
        int latest = latest(positionMs), fallback = -1;
        for (int n = latest; n >= 0; n--) {
            int i = ordered[n];
            if (fallback < 0 && !document.lines.get(i).background) fallback = i;
            if (prefixEnds[n] <= positionMs) break;
            if (isActive(i, positionMs) && !document.lines.get(i).background) return i;
        }
        if (fallback >= 0) return fallback;
        for (int n = latest; n >= 0; n--) if (!document.lines.get(ordered[n]).background) return ordered[n];
        return latest < 0 ? -1 : ordered[latest];
    }

    public boolean isActive(int line, long positionMs) {
        return positionMs >= 0 && line >= 0 && line < ends.length
                && document.lines.get(line).startMs >= 0
                && positionMs >= document.lines.get(line).startMs && positionMs < ends[line];
    }

    private static float smooth(float t) { return t * t * (3 - 2 * t); }

    private float entered(long start, long positionMs) {
        float t = (positionMs - (start - ENTER_LEAD_MS)) / (float) ENTER_MS;
        return t <= 0 ? 0 : t >= 1 ? 1 : smooth(t);
    }

    public float emphasis(int line, long positionMs) {
        if (positionMs < 0 || line < 0 || line >= ends.length) return 0f;
        long start = document.lines.get(line).startMs;
        if (start < 0) return 0f;
        long end = ends[line];
        if (positionMs < end || end == Long.MAX_VALUE) return entered(start, positionMs);
        long since = positionMs - end;
        if (since >= EXIT_MS) return 0f;
        return entered(start, end) * smooth(1f - since / (float) EXIT_MS);
    }

    public boolean upcoming(int line, long positionMs) {
        if (positionMs < 0 || line < 0 || line >= ends.length) return false;
        long start = document.lines.get(line).startMs;
        return start >= 0 && start - positionMs > 0 && start - positionMs <= ENTER_LEAD_MS + 120;
    }

    public long seekAt(int line, int word) {
        if (line < 0 || line >= document.lines.size()) return -1;
        LyricsDocument.Line value = document.lines.get(line);
        if (word >= 0 && word < value.words.size()) {
            LyricsDocument.Word token = value.words.get(word);
            if (token.startMs >= 0 && token.endMs > token.startMs) return token.startMs;
        }
        return value.startMs;
    }

    public static float fill(LyricsDocument.Word word, long positionMs) {
        if (positionMs < 0 || word.startMs < 0 || word.endMs <= word.startMs || positionMs <= word.startMs) return 0;
        if (positionMs >= word.endMs) return 1;
        return (float) (positionMs - word.startMs) / (word.endMs - word.startMs);
    }
    public static float graphemeFill(LyricsDocument.Word word, long positionMs, int ordinal, int count) {
        if (count <= 0 || ordinal < 0 || ordinal >= count) return 0;
        return Math.max(0, Math.min(1, fill(word, positionMs) * count - ordinal));
    }

}
