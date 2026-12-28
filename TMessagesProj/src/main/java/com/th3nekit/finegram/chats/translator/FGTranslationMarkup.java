/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.chats.translator;

import org.telegram.messenger.Utilities;
import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

final class FGTranslationMarkup {

    private static final String PUNCTUATION = ".,!?:;)»…";

    final String html;

    private final TLRPC.TL_textWithEntities source;
    private final List<List<TLRPC.MessageEntity>> segments = new ArrayList<>();

    FGTranslationMarkup(TLRPC.TL_textWithEntities source) {
        this.source = source;
        html = build();
    }

    boolean blank() {
        return source.text.trim().isEmpty();
    }

    private String build() {
        final String text = source.text;
        final StringBuilder out = new StringBuilder(text.length() + 32);
        final TreeSet<Integer> edges = new TreeSet<>(Arrays.asList(0, text.length()));
        for (TLRPC.MessageEntity entity : source.entities) {
            if (!valid(entity)) continue;
            edges.add(entity.offset);
            edges.add(entity.offset + entity.length);
        }
        int start = -1;
        for (int end : edges) {
            if (start >= 0) segment(out, text, start, end);
            start = end;
        }
        return out.toString();
    }

    private boolean valid(TLRPC.MessageEntity entity) {
        return entity != null && entity.length > 0 && entity.offset >= 0 && entity.offset + entity.length <= source.text.length();
    }

    private void segment(StringBuilder out, String text, int start, int end) {
        final List<TLRPC.MessageEntity> covering = new ArrayList<>();
        boolean fixed = false;
        for (TLRPC.MessageEntity entity : source.entities) {
            if (!valid(entity) || entity.offset > start || entity.offset + entity.length < end) continue;
            covering.add(entity);
            fixed |= untouched(entity);
        }
        if (covering.isEmpty()) {
            escape(out, text, start, end);
            return;
        }
        out.append("<a id=\"").append(segments.size()).append(fixed ? "\" translate=\"no\">" : "\">");
        escape(out, text, start, end);
        out.append("</a>");
        segments.add(covering);
    }

    private static boolean untouched(TLRPC.MessageEntity entity) {
        return entity instanceof TLRPC.TL_messageEntityCode
                || entity instanceof TLRPC.TL_messageEntityPre
                || entity instanceof TLRPC.TL_messageEntityUrl
                || entity instanceof TLRPC.TL_messageEntityEmail
                || entity instanceof TLRPC.TL_messageEntityPhone
                || entity instanceof TLRPC.TL_messageEntityMention
                || entity instanceof TLRPC.TL_messageEntityHashtag
                || entity instanceof TLRPC.TL_messageEntityCashtag
                || entity instanceof TLRPC.TL_messageEntityBotCommand
                || entity instanceof TLRPC.TL_messageEntityBankCard
                || entity instanceof TLRPC.TL_messageEntityCustomEmoji;
    }

    private static void escape(StringBuilder out, String text, int start, int end) {
        for (int i = start; i < end; i++) {
            final char c = text.charAt(i);
            switch (c) {
                case '<': out.append("&lt;"); break;
                case '>': out.append("&gt;"); break;
                case '&': out.append("&amp;"); break;
                case '\n': out.append("<br>"); break;
                default: out.append(c);
            }
        }
    }

    TLRPC.TL_textWithEntities restore(String translated) {
        final TLRPC.TL_textWithEntities result = new TLRPC.TL_textWithEntities();
        final StringBuilder out = new StringBuilder(translated.length());
        final Map<TLRPC.MessageEntity, TLRPC.MessageEntity> open = new IdentityHashMap<>();
        int segment = -1;
        int segmentStart = 0;
        boolean afterBreak = false;
        boolean afterTag = false;
        boolean opened = false;
        for (int i = 0; i < translated.length(); ) {
            final char c = translated.charAt(i);
            if (c == '<') {
                final int close = translated.indexOf('>', i);
                if (close > 0) {
                    final String tag = translated.substring(i + 1, close).trim().toLowerCase(Locale.ROOT);
                    i = close + 1;
                    if (tag.startsWith("br")) {
                        while (out.length() > segmentStart && out.charAt(out.length() - 1) == ' ') out.setLength(out.length() - 1);
                        out.append('\n');
                        afterBreak = true;
                    } else if (tag.startsWith("a ")) {
                        segment = number(tag);
                        segmentStart = out.length();
                        opened = true;
                    } else if (tag.equals("/a")) {
                        add(result.entities, open, segment, segmentStart, out);
                        segment = -1;
                        segmentStart = 0;
                        afterTag = true;
                    }
                    continue;
                }
            }
            char symbol = c;
            i++;
            if (c == '&') {
                final int close = translated.indexOf(';', i);
                if (close > 0 && close - i <= 6) {
                    final int code = decode(translated.substring(i, close));
                    if (code > 0) {
                        i = close + 1;
                        if (code > Character.MAX_VALUE) {
                            out.appendCodePoint(code);
                            afterBreak = afterTag = false;
                            continue;
                        }
                        symbol = (char) code;
                    }
                }
            }
            if (symbol == ' ' && afterBreak) {
                afterBreak = false;
                continue;
            }
            if (afterTag && symbol == ' ' && i < translated.length() && PUNCTUATION.indexOf(translated.charAt(i)) >= 0) {
                afterTag = false;
                continue;
            }
            if (opened && PUNCTUATION.indexOf(symbol) >= 0 && out.length() > 0 && out.charAt(out.length() - 1) == ' ') {
                out.setLength(out.length() - 1);
                segmentStart = out.length();
            }
            opened = false;
            out.append(symbol);
            afterBreak = afterTag = false;
        }
        result.text = out.toString();
        for (TLRPC.MessageEntity entity : result.entities) {
            if (entity instanceof TLRPC.TL_messageEntityBlockquote) coverLines(entity, result.text);
        }
        return result;
    }

    private static void coverLines(TLRPC.MessageEntity entity, String text) {
        final int last = entity.offset + entity.length;
        final int start = text.lastIndexOf('\n', entity.offset - 1) + 1;
        final int end = text.indexOf('\n', last);
        entity.offset = start;
        entity.length = (end < 0 ? text.length() : end) - start;
    }

    private static int number(String tag) {
        final int start = tag.indexOf("id=");
        return start < 0 ? -1 : Utilities.parseInt(tag.substring(start + 3));
    }

    private static int decode(String name) {
        switch (name) {
            case "lt": return '<';
            case "gt": return '>';
            case "amp": return '&';
            case "quot": return '"';
            case "apos": return '\'';
            case "nbsp": return ' ';
        }
        if (!name.startsWith("#")) return 0;
        try {
            return name.startsWith("#x") ? Integer.parseInt(name.substring(2), 16) : Integer.parseInt(name.substring(1));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void add(ArrayList<TLRPC.MessageEntity> entities, Map<TLRPC.MessageEntity, TLRPC.MessageEntity> open, int segment, int start, CharSequence text) {
        if (segment < 0 || segment >= segments.size()) return;
        int end = text.length();
        while (end > start && Character.isWhitespace(text.charAt(end - 1))) end--;
        while (start < end && Character.isWhitespace(text.charAt(start))) start++;
        if (end <= start) return;
        for (TLRPC.MessageEntity entity : segments.get(segment)) {
            final TLRPC.MessageEntity previous = open.get(entity);
            if (previous != null && previous.offset + previous.length <= start && blank(text, previous.offset + previous.length, start)) {
                previous.length = end - previous.offset;
                continue;
            }
            final TLRPC.MessageEntity copy = copy(entity);
            if (copy == null) continue;
            open.put(entity, copy);
            copy.offset = start;
            copy.length = end - start;
            entities.add(copy);
        }
    }

    private static boolean blank(CharSequence text, int start, int end) {
        for (int i = start; i < end; i++) {
            if (!Character.isWhitespace(text.charAt(i))) return false;
        }
        return true;
    }

    private static TLRPC.MessageEntity copy(TLRPC.MessageEntity entity) {
        try {
            final SerializedData out = new SerializedData(entity.getObjectSize());
            entity.serializeToStream(out);
            final SerializedData in = new SerializedData(out.toByteArray());
            return TLRPC.MessageEntity.TLdeserialize(in, in.readInt32(false), false);
        } catch (Exception e) {
            return null;
        }
    }
}
