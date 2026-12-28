/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui;

import org.telegram.messenger.audioinfo.AudioInfo;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class LyricsParser {
    private static final int MAX_RAW = 2 * 1024 * 1024;
    private static final Pattern LRC_TIME = Pattern.compile("\\[([0-9]{1,3}:[0-5][0-9](?:[:.][0-9]{1,3})?|[0-9]{1,3}:[0-5][0-9]:[0-5][0-9](?:\\.[0-9]{1,3})?)\\]");
    private static final Pattern WORD_TIME = Pattern.compile("<([0-9]{1,3}:[0-5][0-9](?:[:.][0-9]{1,3})?|[0-9]{1,3}:[0-5][0-9]:[0-5][0-9](?:\\.[0-9]{1,3})?)>");
    private static final Pattern OFFSET = Pattern.compile("(?im)^\\s*\\[offset:([+-]?[0-9]{1,9})\\]\\s*$");
    private static final Pattern HEADER = Pattern.compile("(?i)^\\s*\\[(ar|al|ti|au|by|offset|length|re|ve|la|id|tool|lr|hash|total|sign|qq|kana|language|encoding|#):[^\\]]*\\]\\s*$");
    private static final Pattern CUE = Pattern.compile("^\\s*([0-9:. ,]+?)\\s+-->\\s+([0-9:.,]+)(?:\\s+.*)?$");
    private static final Pattern CONTROL = Pattern.compile("[\\p{Cc}&&[^\\n\\t]]");
    private LyricsParser() {}

    static LyricsDocument parse(String raw, String source) {
        if (raw == null || raw.isEmpty() || raw.length() > MAX_RAW || Thread.currentThread().isInterrupted()) return null;
        String s = raw.replace("\r\n", "\n").replace('\r', '\n').replace('\u0085', '\n')
                .replace('\u2028', '\n').replace('\u2029', '\n');
        if (s.startsWith("\ufeff")) s = s.substring(1);
        String trimmed = s.trim();
        if (trimmed.replace("\ufeff", "").trim().isEmpty()) return null;
        try {
            if (trimmed.startsWith("{") || trimmed.startsWith("[{") || trimmed.startsWith("[\n{")) return json(trimmed, source);
            if (trimmed.startsWith("<?xml") || trimmed.matches("(?s)^<(?:[\\w-]+:)?tt(?:\\s|>).*")) return ttml(trimmed, source);
            if (trimmed.startsWith("<") && !WORD_TIME.matcher(trimmed).lookingAt()) return null;
            if (s.contains("-->")) return subtitles(s, source);
            if (LRC_TIME.matcher(s).find()) return lrc(s, source);
            if (WORD_TIME.matcher(trimmed).lookingAt()) {
                StringBuilder bracketed = new StringBuilder();
                for (String row : s.split("\n", -1)) {
                    Matcher marker = WORD_TIME.matcher(row.trim());
                    if (marker.lookingAt()) bracketed.append('[').append(marker.group(1)).append(']');
                    bracketed.append(row.trim()).append('\n');
                }
                return lrc(bracketed.toString(), source);
            }
            return plain(s, source);
        } catch (Exception e) {
            return null;
        }
    }

    static LyricsDocument document(List<LyricsDocument.Line> lines, String source) {
        if (Thread.currentThread().isInterrupted()) return null;
        boolean nonempty = false;
        for (LyricsDocument.Line line : lines) if (!line.text.trim().isEmpty()) { nonempty = true; break; }
        if (!nonempty) return null;
        LyricsDocument d = new LyricsDocument("", source, "", lines, LyricsDocument.Sync.PLAIN);
        return d.text.trim().isEmpty() ? null : d;
    }

    static LyricsDocument sylt(List<AudioInfo.SynchronizedLyric> entries) {
        if (entries == null || entries.isEmpty() || entries.size() > 4096) return null;
        ArrayList<LyricsDocument.Line> lines = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        ArrayList<LyricsDocument.Word> words = new ArrayList<>();
        long lineStart = -1, previous = -1;
        int total = 0;
        for (int i = 0; i < entries.size(); i++) {
            AudioInfo.SynchronizedLyric entry = entries.get(i);
            if (entry == null || entry.text == null || entry.timestampMs < previous
                    || LyricsDocument.validTime(entry.timestampMs) < 0 || Thread.currentThread().isInterrupted()) return null;
            previous = entry.timestampMs;
            total += entry.text.length();
            if (total > LyricsDocument.MAX_TEXT) return null;
            String normalized = entry.text.replace("\r\n", "\n").replace('\r', '\n');
            String[] fragments = normalized.split("\n", -1);
            for (int j = 0; j < fragments.length; j++) {
                if (j > 0) {
                    if (text.length() > 0) lines.add(new LyricsDocument.Line(text.toString(), lineStart, entry.timestampMs, words, false));
                    text = new StringBuilder(); words = new ArrayList<>(); lineStart = -1;
                }
                if (fragments[j].isEmpty()) continue;
                if (lineStart < 0) lineStart = entry.timestampMs;
                int from = text.length(); text.append(fragments[j]);
                long end = i + 1 < entries.size() ? entries.get(i + 1).timestampMs : -1;
                if (fragments.length == 1 || j == fragments.length - 1) addWord(words, text, from, text.length(), entry.timestampMs, end);
            }
        }
        if (text.length() > 0) lines.add(new LyricsDocument.Line(text.toString(), lineStart, -1, words, false));
        return document(lines, "Embedded SYLT");
    }

    private static LyricsDocument plain(String s, String source) {
        String cleaned = MusicLyrics.clean(s);
        if (cleaned == null) return null;
        ArrayList<LyricsDocument.Line> lines = new ArrayList<>();
        for (String line : cleaned.split("\n", -1)) lines.add(new LyricsDocument.Line(line, -1, -1, null, false));
        return document(lines, source);
    }

    private static LyricsDocument lrc(String s, String source) {
        long offset = 0;
        Matcher off = OFFSET.matcher(s);
        while (off.find()) offset = -Long.parseLong(off.group(1));
        ArrayList<LyricsDocument.Line> lines = new ArrayList<>();
        IdentityHashMap<LyricsDocument.Line, Inline> tails = new IdentityHashMap<>();
        for (String raw : s.split("\n", -1)) {
            if (Thread.currentThread().isInterrupted() || lines.size() > 2048) return null;
            if (HEADER.matcher(raw).matches()) continue;
            Matcher m = LRC_TIME.matcher(raw);
            ArrayList<Long> times = new ArrayList<>();
            int at = 0;
            while (m.find(at) && raw.substring(at, m.start()).trim().isEmpty()) {
                times.add(clock(m.group(1), 30, 1, 1));
                at = m.end();
            }
            if (times.isEmpty()) {
                if (!raw.trim().isEmpty()) lines.add(new LyricsDocument.Line(raw.trim(), -1, -1, null, false));
                continue;
            }
            String content = raw.substring(at).trim();
            long first = times.get(0);
            for (long time : times) {
                long start = shifted(time, offset);
                Inline in = inline(content, time - first + offset);
                LyricsDocument.Line line = new LyricsDocument.Line(in.text, start, -1, in.words, false);
                lines.add(line);
                if (in.tailStart >= 0) tails.put(line, in);
            }
        }
        ArrayList<LyricsDocument.Line> ordered = new ArrayList<>(lines);
        IdentityHashMap<LyricsDocument.Line, Long> position = new IdentityHashMap<>();
        long known = -1;
        for (LyricsDocument.Line l : lines) {
            if (l.startMs >= 0) known = l.startMs;
            position.put(l, known);
        }
        ordered.sort(Comparator.comparingLong(position::get));
        for (int i = 0; i < ordered.size(); i++) {
            LyricsDocument.Line l = ordered.get(i);
            long end = -1;
            for (int j = i + 1; l.startMs >= 0 && j < ordered.size(); j++) {
                if (ordered.get(j).startMs > l.startMs) {end = ordered.get(j).startMs; break;}
            }
            List<LyricsDocument.Word> words = l.words;
            Inline tail = tails.get(l);
            if (tail != null) {
                words = new ArrayList<>(l.words);
                long last = tail.tailStart + 2000;
                addWord(words, tail.text, tail.tailFrom, tail.text.length(), tail.tailStart, end >= 0 ? Math.min(end, last) : last);
            }
            ordered.set(i, new LyricsDocument.Line(l.text, l.startMs, end, words, l.background, l.opposite));
        }
        return document(ordered, source);
    }

    private static final class Inline {
        String text;
        ArrayList<LyricsDocument.Word> words = new ArrayList<>();
        int tailFrom;
        long tailStart = -1;
    }
    private static Inline inline(String s, long offset) {
        Inline result = new Inline();
        StringBuilder text = new StringBuilder();
        Matcher m = WORD_TIME.matcher(s);
        int at = 0, wordStart = -1;
        long start = -1;
        while (m.find()) {
            text.append(s, at, m.start());
            long next = shifted(clock(m.group(1), 30, 1, 1), offset);
            if (wordStart >= 0) addWord(result.words, text, wordStart, text.length(), start, next);
            wordStart = text.length();
            start = next;
            at = m.end();
        }
        text.append(s.substring(at));
        result.text = text.toString();
        if (wordStart >= 0 && !result.text.substring(wordStart).trim().isEmpty()) {
            result.tailFrom = wordStart;
            result.tailStart = start;
        }
        return result;
    }
    private static void addWord(List<LyricsDocument.Word> words, CharSequence text, int from, int to, long start, long end) {
        while (from < to && Character.isWhitespace(text.charAt(from))) from++;
        while (to > from && Character.isWhitespace(text.charAt(to - 1))) to--;
        if (to > from && start >= 0 && end >= start) words.add(new LyricsDocument.Word(from, to, start, end));
    }

    private static LyricsDocument subtitles(String s, String source) {
        ArrayList<LyricsDocument.Line> lines = new ArrayList<>();
        String[] raw = s.split("\n", -1);
        for (int i = 0; i < raw.length; i++) {
            Matcher cue = CUE.matcher(raw[i]);
            if (!cue.matches()) continue;
            long start = clock(cue.group(1).trim().replace(',', '.'), 30, 1, 1);
            long end = clock(cue.group(2).replace(',', '.'), 30, 1, 1);
            StringBuilder text = new StringBuilder();
            while (i + 1 < raw.length && !raw[i + 1].trim().isEmpty()) {
                if (text.length() > 0) text.append('\n');
                text.append(raw[++i]);
            }
            String content = text.toString().replaceAll("</?(?:b|i|u|c(?:\\.[\\w-]+)*|v(?: [^>]*)?|lang(?: [^>]*)?|ruby|rt)>", "");
            content = entities(content);
            Inline in = inline(content, 0);
            if (in.tailStart >= 0) addWord(in.words, in.text, in.tailFrom, in.text.length(), in.tailStart, end);
            lines.add(new LyricsDocument.Line(in.text, start, end, in.words, false));
            if (lines.size() >= 2048 || Thread.currentThread().isInterrupted()) break;
        }
        return document(lines, source);
    }

    static boolean safeJson(String s) {
        char[] stack = new char[64];
        int depth = 0;
        boolean quoted = false, escaped = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (quoted) {
                if (c < 32) return false;
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == '"') quoted = false;
            } else if (c == '"') quoted = true;
            else if (c == '\'' || c == '/' || c == '#') return false;
            else if (c == '{' || c == '[') {
                if (depth >= stack.length) return false;
                stack[depth++] = c;
            } else if (c == '}' || c == ']') {
                if (depth == 0 || stack[--depth] != (c == '}' ? '{' : '[')) return false;
            }
        }
        return depth == 0 && !quoted;
    }

    private static LyricsDocument json(String s, String source) throws Exception {
        if (!safeJson(s)) return null;
        JSONTokener tokener = new JSONTokener(s);
        Object root = tokener.nextValue();
        if (tokener.nextClean() != 0) return null;
        JSONObject object = root instanceof JSONObject ? (JSONObject) root : null;
        if (object == null) return null;
        while (object.has("Body")) {
            if (object.optInt("Status", 200) != 200) return null;
            Object body = object.opt("Body");
            if (body instanceof JSONObject) object = (JSONObject) body;
            else if (body instanceof String) return parse((String) body, source);
            else return null;
        }
        if (object.optBoolean("instrumental") || object.optBoolean("Instrumental")) return null;
        String type = object.optString("Type", "");
        JSONArray content = object.optJSONArray(type.equals("Static") ? "Lines" : "Content");
        if (content == null) {
            String raw = value(object, "ttml");
            if (raw == null) raw = value(object, "syncedLyrics");
            LyricsDocument synced = raw == null ? null : parse(raw, source);
            if (synced != null) return synced;
            return plain(value(object, "plainLyrics") == null ? "" : value(object, "plainLyrics"), source);
        }
        ArrayList<LyricsDocument.Line> lines = new ArrayList<>();
        for (int i = 0; i < content.length() && i < 2048; i++) {
            if (Thread.currentThread().isInterrupted()) return null;
            JSONObject item = content.optJSONObject(i);
            if (item == null) {
                Object str = content.opt(i);
                if (type.equals("Static") && str instanceof String) lines.add(new LyricsDocument.Line((String) str, -1, -1, null, false));
                continue;
            }
            boolean opposite = item.optBoolean("OppositeAligned", false);
            if (type.equals("Syllable")) {
                JSONObject lead = item.optJSONObject("Lead");
                LyricsDocument.Line main = lead == null ? null : jsonVocal(lead, false, opposite);
                if (main != null && !main.text.trim().isEmpty()) lines.add(main);
                JSONArray bg = item.optJSONArray("Background");
                if (bg != null) for (int b = 0; b < bg.length() && b < 64; b++) {
                    JSONObject vocal = bg.optJSONObject(b);
                    LyricsDocument.Line back = vocal == null ? null : jsonVocal(vocal, true, opposite);
                    if (back != null && !back.text.trim().isEmpty()) lines.add(back);
                }
            } else if (type.equals("Line") || type.equals("Static")) {
                String text = value(item, "Text");
                if (text != null) lines.add(new LyricsDocument.Line(text, type.equals("Static") ? -1 : seconds(item, "StartTime"),
                        type.equals("Static") ? -1 : seconds(item, "EndTime"), null, false, !type.equals("Static") && opposite));
            }
        }
        return document(lines, source);
    }
    private static LyricsDocument.Line jsonVocal(JSONObject o, boolean background, boolean opposite) {
        StringBuilder text = new StringBuilder();
        ArrayList<LyricsDocument.Word> words = new ArrayList<>();
        JSONArray syllables = o.optJSONArray("Syllables");
        long start = seconds(o, "StartTime"), end = seconds(o, "EndTime");
        if (syllables != null) for (int i = 0; i < syllables.length() && i < 4096; i++) {
            JSONObject syl = syllables.optJSONObject(i);
            if (syl == null) continue;
            String token = value(syl, "Text");
            if (token == null) continue;
            int from = text.length();
            text.append(token);
            long a = seconds(syl, "StartTime"), b = seconds(syl, "EndTime");
            addWord(words, text, from, text.length(), a, b);
            if (a >= 0 && (start < 0 || a < start)) start = a;
            if (b >= 0 && (end < 0 || b > end)) end = b;
            if (!syl.optBoolean("IsPartOfWord") && i + 1 < syllables.length()
                    && text.length() > 0 && !Character.isWhitespace(text.charAt(text.length() - 1))) text.append(' ');
        }
        if (text.length() == 0) text.append(o.optString("Text", ""));
        return new LyricsDocument.Line(text.toString(), start, end, words, background, opposite);
    }
    private static String value(JSONObject o, String name) { Object v = o.opt(name); return v instanceof String ? (String) v : null; }
    private static long seconds(JSONObject o, String field) {
        Object v = o.opt(field);
        if (!(v instanceof Number)) return -1;
        double d = ((Number) v).doubleValue();
        return Double.isFinite(d) && d >= 0 && d * 1000 <= LyricsDocument.MAX_TIME ? Math.round(d * 1000) : -1;
    }

    private static final class Node {
        String name, ns;
        HashMap<String, String> attributes = new HashMap<>();
        ArrayList<Object> children = new ArrayList<>();
        String attr(String key) { return attributes.getOrDefault(key, ""); }
    }
    private static LyricsDocument ttml(String s, String source) throws Exception {
        String upper = s.toUpperCase(Locale.ROOT);
        if (upper.contains("<!DOCTYPE") || upper.contains("<!ENTITY")) return null;
        XmlPullParserFactory f = XmlPullParserFactory.newInstance();
        f.setNamespaceAware(true);
        XmlPullParser p = f.newPullParser();
        p.setInput(new StringReader(s));
        ArrayList<Node> stack = new ArrayList<>();
        Node root = null;
        int count = 0;
        while (p.nextToken() != XmlPullParser.END_DOCUMENT) {
            if (Thread.currentThread().isInterrupted()) return null;
            int event = p.getEventType();
            if (event == XmlPullParser.DOCDECL) return null;
            if (event == XmlPullParser.START_TAG) {
                if (++count > 8192 || stack.size() >= 64) return null;
                Node n = new Node(); n.name = p.getName(); n.ns = p.getNamespace();
                for (int i = 0; i < p.getAttributeCount(); i++) {
                    String ns = p.getAttributeNamespace(i);
                    if (ns.isEmpty() || ns.equals("http://www.w3.org/ns/ttml#parameter")
                            || ns.equals("http://www.w3.org/ns/ttml#metadata") || ns.equals("http://www.w3.org/XML/1998/namespace"))
                        n.attributes.put(p.getAttributeName(i), p.getAttributeValue(i));
                }
                if (stack.isEmpty()) { if (root != null) return null; root = n; }
                else stack.get(stack.size() - 1).children.add(n);
                stack.add(n);
            } else if (event == XmlPullParser.END_TAG) stack.remove(stack.size() - 1);
            else if (event == XmlPullParser.TEXT || event == XmlPullParser.CDSECT || event == XmlPullParser.ENTITY_REF) {
                String t = p.getText();
                if (t == null) return null;
                if (!stack.isEmpty()) stack.get(stack.size() - 1).children.add(t);
            }
        }
        if (root == null || !root.name.equals("tt") || !(root.ns.isEmpty() || root.ns.equals("http://www.w3.org/ns/ttml")
                || root.ns.equals("http://www.w3.org/2006/10/ttaf1"))) return null;
        Timing timing = new Timing();
        timing.apple = s.contains("http://www.apple.com/itunes/dtds/ttml-extensions-1.0");
        timing.fps = number(root.attr("frameRate"), 30);
        String[] multiplier = root.attr("frameRateMultiplier").trim().split("\\s+");
        if (multiplier.length == 2) timing.fps *= number(multiplier[0], 1) / number(multiplier[1], 1);
        timing.sub = number(root.attr("subFrameRate"), 1);
        timing.tick = number(root.attr("tickRate"), root.attr("frameRate").isEmpty() ? 1 : timing.fps * timing.sub);
        if (root.attr("timeBase").equals("clock") || root.attr("timeBase").equals("smpte")
                && !root.attr("dropMode").isEmpty() && !root.attr("dropMode").equals("nonDrop")) return null;
        ArrayList<LyricsDocument.Line> lines = new ArrayList<>();
        walk(root, 0, -1, false, timing, lines);
        return document(lines, source);
    }
    private static final class Timing {double fps, sub, tick; boolean apple; String primary = "";}
    private static boolean opposite(String agent, Timing t) {
        if (agent.isEmpty() || agent.matches("v\\d{4,}")) return false;
        if (t.primary.isEmpty()) { t.primary = agent; return false; }
        return !agent.equals(t.primary);
    }
    private static long begin(Node n, long parent, Timing t, boolean span) {
        String b = n.attr("begin");
        if (b.isEmpty()) return parent;
        long value = clock(b, t.fps, t.sub, t.tick);
        if (value < 0 || parent < 0) return -1;
        return shifted(value, t.apple && span ? 0 : parent);
    }
    private static long end(Node n, long parent, long start, long inherited, Timing t, boolean span) {
        if (!n.attr("end").isEmpty()) {
            long e = clock(n.attr("end"), t.fps, t.sub, t.tick);
            return e < 0 ? -1 : shifted(e, t.apple && span ? 0 : parent);
        }
        if (!n.attr("dur").isEmpty()) {
            long d = clock(n.attr("dur"), t.fps, t.sub, t.tick);
            return d < 0 ? -1 : shifted(start, d);
        }
        return inherited;
    }
    private static void walk(Node n, long parent, long inheritedEnd, boolean preserve, Timing t, List<LyricsDocument.Line> lines) {
        if (lines.size() >= 2048 || Thread.currentThread().isInterrupted()) return;
        if (!(n.ns.isEmpty() || n.ns.equals("http://www.w3.org/ns/ttml") || n.ns.equals("http://www.w3.org/2006/10/ttaf1"))) return;
        if (n.name.equals("head") || n.name.equals("metadata")) return;
        long start = begin(n, parent, t, false), finish = end(n, parent, start, inheritedEnd, t, false);
        preserve = n.attr("space").equals("preserve") || preserve && !n.attr("space").equals("default");
        if (n.name.equals("p")) {
            TextBuilder b = new TextBuilder(preserve);
            b.opposite = opposite(n.attr("agent"), t);
            collect(n, start, finish, preserve, t, b);
            LyricsDocument.Line main = b.line(n.attr("begin").isEmpty() && b.words.isEmpty() && finish < 0 ? -1 : start, finish, false);
            if (!main.text.trim().isEmpty() || b.background.isEmpty()) lines.add(main);
            lines.addAll(b.background);
            return;
        }
        if (n.attr("timeContainer").equals("seq")) {
            long cursor = start;
            for (Object child : n.children) if (child instanceof Node) {
                Node node = (Node) child;
                walk(node, cursor, finish, preserve, t, lines);
                long childStart = begin(node, cursor, t, false);
                long childEnd = end(node, cursor, childStart, -1, t, false);
                if (childEnd < 0) return;
                cursor = childEnd;
            }
        } else for (Object child : n.children) if (child instanceof Node) walk((Node) child, start, finish, preserve, t, lines);
    }
    private static final class TextBuilder {
        StringBuilder text = new StringBuilder();
        ArrayList<LyricsDocument.Word> words = new ArrayList<>();
        ArrayList<LyricsDocument.Line> background = new ArrayList<>();
        boolean preserve, opposite;
        TextBuilder(boolean preserve) {this.preserve = preserve;}
        void append(String s, boolean keep) {
            s = CONTROL.matcher(s).replaceAll(" ");
            if (keep) {text.append(s); return;}
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (Character.isWhitespace(c)) {
                    if (text.length() > 0 && text.charAt(text.length() - 1) != ' ') text.append(' ');
                } else text.append(c);
            }
        }
        LyricsDocument.Line line(long start, long end, boolean bg) {
            if (!preserve) while (text.length() > 0 && text.charAt(text.length() - 1) == ' ') text.setLength(text.length() - 1);
            if (!words.isEmpty()) {
                if (start < 0 || words.get(0).startMs < start) start = words.get(0).startMs;
                for (LyricsDocument.Word w : words) if (end < 0 || w.endMs > end) end = w.endMs;
            }
            return new LyricsDocument.Line(text.toString(), start, end, words, bg, opposite);
        }
    }
    private static void collect(Node n, long parent, long parentEnd, boolean preserve, Timing t, TextBuilder b) {
        for (Object child : n.children) {
            if (child instanceof String) {b.append((String) child, preserve); continue;}
            Node c = (Node) child;
            if (!c.ns.isEmpty() && !c.ns.equals(n.ns)) continue;
            String role = c.attr("role");
            if (role.equals("x-translation") || role.equals("x-roman") || role.equals("x-transliteration")) continue;
            if (c.name.equals("br")) {b.text.append('\n');continue;}
            if (!c.name.equals("span")) continue;
            long start = begin(c, parent, t, true), finish = end(c, parent, start, parentEnd, t, true);
            boolean keep = c.attr("space").equals("preserve") || preserve && !c.attr("space").equals("default");
            if (role.equals("x-bg")) {
                TextBuilder bg = new TextBuilder(keep);
                bg.opposite = b.opposite;
                collect(c, start, finish, keep, t, bg);
                b.background.add(bg.line(start, finish, true));continue;
            }
            int from = b.text.length(), old = b.words.size();
            collect(c, start, finish, keep, t, b);
            if (!c.attr("begin").isEmpty() && (!c.attr("end").isEmpty() || !c.attr("dur").isEmpty()) && old == b.words.size())
                addWord(b.words, b.text, from, b.text.length(), start, finish);
        }
    }
    private static double number(String s, double fallback) {
        try {double d = Double.parseDouble(s);return Double.isFinite(d) && d > 0 ? d : fallback;} catch (Exception e) {return fallback;}
    }
    private static long shifted(long time, long offset) {
        return time < 0 ? -1 : LyricsDocument.validTime(Math.max(0, time + offset));
    }
    private static long clock(String s, double fps, double sub, double tick) {
        if (s == null || s.isEmpty()) return -1;
        try {
            double seconds;
            if (s.matches("[0-9]+(?:\\.[0-9]+)?(?:h|m|s|ms|f|t)")) {
                Matcher m = Pattern.compile("([0-9]+(?:\\.[0-9]+)?)(h|m|s|ms|f|t)").matcher(s);m.matches();
                double value = Double.parseDouble(m.group(1));
                switch (m.group(2)) {
                    case "h":seconds = value * 3600;break;
                    case "m":seconds = value * 60;break;
                    case "ms":seconds = value / 1000;break;
                    case "f":seconds = value / fps;break;
                    case "t":seconds = value / tick;break;
                    default:seconds = value;
                }
            } else {
                String[] parts = s.split(":");
                if (parts.length < 2 || parts.length > 4) return -1;
                if (parts.length == 4) {
                    String[] frames = parts[3].split("\\.");
                    double frame = Double.parseDouble(frames[0]);
                    double subframe = frames.length == 2 ? Double.parseDouble(frames[1]) / sub : 0;
                    if (frame >= fps || subframe >= 1 || Integer.parseInt(parts[1]) >= 60 || Integer.parseInt(parts[2]) >= 60) return -1;
                    seconds = Integer.parseInt(parts[0]) * 3600 + Integer.parseInt(parts[1]) * 60 + Integer.parseInt(parts[2]) + (frame + subframe) / fps;
                } else {
                    double last = Double.parseDouble(parts[parts.length - 1]);
                    if (last >= 60 || last < 0) return -1;
                    seconds = Integer.parseInt(parts[parts.length - 2]) * 60 + last;
                    if (parts.length == 3) {
                        if (Integer.parseInt(parts[1]) >= 60) return -1;
                        seconds += Integer.parseInt(parts[0]) * 3600;
                    }
                }
            }
            return Double.isFinite(seconds) && seconds >= 0 && seconds * 1000 <= LyricsDocument.MAX_TIME ? Math.round(seconds * 1000) : -1;
        } catch (Exception e) {return -1;}
    }
    static String entities(String s) {
        Matcher m = Pattern.compile("&(#x[0-9a-fA-F]+|#[0-9]+|amp|lt|gt|quot|apos|nbsp);").matcher(s);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String name = m.group(1), replacement = m.group();
            switch (name) {
                case "amp":replacement = "&";break;case "lt":replacement = "<";break;
                case "gt":replacement = ">";break;case "quot":replacement = "\"";break;
                case "apos":replacement = "'";break;case "nbsp":replacement = " ";break;
                default:
                    try {
                        int cp = Integer.parseInt(name.substring(name.startsWith("#x") ? 2 : 1), name.startsWith("#x") ? 16 : 10);
                        if (Character.isValidCodePoint(cp) && !(cp >= 0xd800 && cp <= 0xdfff)) replacement = new String(Character.toChars(cp));
                    } catch (Exception ignored) {}
            }
            m.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        m.appendTail(out);return out.toString();
    }
}
