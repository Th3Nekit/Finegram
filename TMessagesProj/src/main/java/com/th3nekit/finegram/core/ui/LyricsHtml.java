/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui;

import java.util.Locale;
import java.util.ArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class LyricsHtml {
    private static final Pattern TOKEN = Pattern.compile("<!--(?s:.*?)-->|<[^>]*>|[^<]+");
    private static final Pattern CONTAINER = Pattern.compile("(?i)\\bdata-lyrics-container\\s*=\\s*(['\"])true\\1");
    private LyricsHtml() {}
    static LyricsDocument parseGenius(String html, String url) {
        if (html == null || html.length() > 2 * 1024 * 1024) return null;
        Matcher tokens = TOKEN.matcher(html);
        StringBuilder text = new StringBuilder();
        int divDepth = 0, active = -1, found = 0;
        String ignoredTag = "";
        while (tokens.find()) {
            if (Thread.currentThread().isInterrupted()) return null;
            String token = tokens.group();
            if (!token.startsWith("<")) {
                if (active >= 0 && ignoredTag.isEmpty()) text.append(LyricsParser.entities(token));
                if (text.length() > LyricsDocument.MAX_TEXT) return null;
                continue;
            }
            if (token.startsWith("<!--")) continue;
            String tag = token.toLowerCase(Locale.ROOT);
            if (!ignoredTag.isEmpty()) {
                if (tag.matches("</" + ignoredTag + "\\s*>")) ignoredTag = "";
                continue;
            }
            if (tag.matches("<(script|style|button|svg|noscript)(?:\\s[^>]*)?>")) {
                ignoredTag = tag.substring(1).split("[ >]", 2)[0]; continue;
            }
            if (tag.matches("<div(?:\\s[^>]*)?>")) {
                divDepth++;
                if (divDepth > 256) return null;
                if (active < 0 && CONTAINER.matcher(token).find()) {
                    active = divDepth; found++;
                    if (text.length() > 0) text.append('\n');
                }
            } else if (tag.matches("</div\\s*>")) {
                if (divDepth == active) active = -1;
                if (--divDepth < 0) return null;
            } else if (active >= 0 && tag.matches("<br\\s*/?>|</p\\s*>")) text.append('\n');
        }
        if (active >= 0 || found == 0) return null;
        String raw = text.toString().trim();
        if (raw.isEmpty()) return null;
        ArrayList<LyricsDocument.Line> lines = new ArrayList<>();
        for (String line : raw.split("\n", -1)) lines.add(new LyricsDocument.Line(line, -1, -1, null, false));
        return new LyricsDocument(raw, "Genius", url, lines, LyricsDocument.Sync.PLAIN);
    }
}
