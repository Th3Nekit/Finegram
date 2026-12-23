/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui;

import android.text.TextUtils;

import org.json.JSONArray;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Pattern;

final class LyricsMatch {

    private static final Pattern JUNK = Pattern.compile("[(\\[{][^)\\]}]*(official|video|audio|lyric|clip|клип|видео|visuali[sz]er|remaster|prod\\.?|hd|4k|mv|explicit|премьера)[^)\\]}]*[)\\]}]", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern FEAT_BRACKET = Pattern.compile("[(\\[{][^)\\]}]*(feat|ft\\.)[^)\\]}]*[)\\]}]", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern FEAT = Pattern.compile("\\s+(feat\\.?|ft\\.?|featuring)\\s+.*$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern SPLIT = Pattern.compile("\\s*(?:,|&|;|/|\\+|×|\\s(?:и|and|x|feat\\.?|ft\\.?|featuring|vs\\.?)\\s)\\s*", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern DASH = Pattern.compile("\\s+[-–—]\\s+");

    private LyricsMatch() {
    }

    static String norm(String value) {
        if (value == null) return "";
        String text = Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replace('ё', 'е');
        text = JUNK.matcher(text).replaceAll(" ");
        text = FEAT_BRACKET.matcher(text).replaceAll(" ");
        text = FEAT.matcher(text).replaceAll("");
        text = text.replaceAll("[^\\p{L}\\p{N}]+", " ");
        return text.trim().replaceAll("\\s+", " ");
    }

    static String cleanTitle(String value) {
        if (value == null) return null;
        String text = JUNK.matcher(value).replaceAll(" ").replace('_', ' ');
        return text.trim().replaceAll("\\s+", " ");
    }

    static ArrayList<String> artists(String value) {
        ArrayList<String> out = new ArrayList<>();
        if (value == null) return out;
        for (String part : SPLIT.split(" " + value + " ")) {
            String n = norm(part);
            if (!n.isEmpty()) out.add(n);
        }
        return out;
    }

    static boolean title(String wanted, String got) {
        String a = norm(wanted), b = norm(got);
        if (a.isEmpty() || b.isEmpty()) return false;
        return a.equals(b) || (a.startsWith(b) || b.startsWith(a)) && Math.min(a.length(), b.length()) >= 4;
    }

    static boolean artists(String wanted, JSONArray got) {
        if (got == null || got.length() == 0 || got.length() > 32) return false;
        ArrayList<String> theirs = new ArrayList<>();
        for (int i = 0; i < got.length(); i++) {
            Object name = got.opt(i);
            if (!(name instanceof String)) return false;
            theirs.add(norm((String) name));
        }
        for (String mine : artists(wanted)) {
            for (String other : theirs) {
                if (mine.equals(other) || mine.length() >= 4 && (other.contains(mine) || mine.contains(other) && other.length() >= 4)) return true;
            }
        }
        return false;
    }

    static boolean duration(double actual, int wanted) {
        return wanted <= 0 || Math.abs(actual - wanted) <= Math.max(4, wanted * 0.03);
    }

    static boolean unknownArtist(String value) {
        if (TextUtils.isEmpty(value)) return true;
        String n = norm(value);
        return n.isEmpty() || n.equals("unknown") || n.equals("unknown artist") || n.equals("неизвестен") || n.equals("неизвестный исполнитель") || n.equals("various artists");
    }

    static String[] guess(String title, String artist, String fileName) {
        String t = title, a = artist;
        if (unknownArtist(a)) {
            a = null;
            String source = !TextUtils.isEmpty(t) ? t : fileName;
            if (source != null) {
                int dot = source.lastIndexOf('.');
                if (TextUtils.isEmpty(t) && dot > 0 && source.length() - dot <= 5) source = source.substring(0, dot);
                source = source.replace('_', ' ');
                String[] parts = DASH.split(source, 2);
                if (parts.length == 2 && !parts[0].trim().isEmpty() && !parts[1].trim().isEmpty()) {
                    a = parts[0].trim();
                    t = parts[1].trim();
                } else if (TextUtils.isEmpty(t)) {
                    t = source.trim();
                }
            }
        }
        return new String[]{cleanTitle(t), a == null ? null : a.trim()};
    }
}
