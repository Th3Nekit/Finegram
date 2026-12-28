/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.chats.inline;

import android.text.Spannable;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.URLSpan;

import com.th3nekit.finegram.core.configs.FinegramChatsConfig;

import org.telegram.ui.Components.TextStyleSpan;
import org.telegram.ui.Components.URLSpanNoUnderline;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class FGInlineHighlights {

    public static final int TYPE_PRICE = 1;
    public static final int TYPE_UNIT = 2;
    public static final int TYPE_TIME = 3;

    public static final class Match {
        public final int type;
        public final String raw;
        public final double value;
        public final String code;
        public final int hour;
        public final int minute;
        public final int tzOffsetMinutes;
        public final String tzLabel;

        Match(int type, String raw, double value, String code, int hour, int minute, int tzOffsetMinutes, String tzLabel) {
            this.type = type;
            this.raw = raw;
            this.value = value;
            this.code = code;
            this.hour = hour;
            this.minute = minute;
            this.tzOffsetMinutes = tzOffsetMinutes;
            this.tzLabel = tzLabel;
        }
    }

    public static final class FGInlineSpan extends URLSpanNoUnderline {
        public final Match match;

        public FGInlineSpan(Match match) {
            super("fg-inline://" + match.type + "/" + match.raw);
            this.match = match;
        }

        @Override
        public void updateDrawState(TextPaint ds) {
            super.updateDrawState(ds);
            ds.setUnderlineText(true);
        }
    }

    private static final Pattern PRICE_PREFIX = Pattern.compile("(?<![\\w.,])([\\$€£₽¥₴₸])\\s?(\\d{1,3}(?:[ \\u00A0\\u202F,]\\d{3})*(?:[.,]\\d{1,2})?|\\d+(?:[.,]\\d{1,2})?)(?![\\w])");
    private static final Pattern PRICE_SUFFIX = Pattern.compile("(?<![\\w.,])(\\d{1,3}(?:[ \\u00A0\\u202F,]\\d{3})*(?:[.,]\\d{1,2})?|\\d+(?:[.,]\\d{1,2})?)\\s?(USD|USDT|EUR|RUB|GBP|UAH|KZT|BYN|TRY|CNY|JPY|PLN|AED|CHF|CAD|AUD|₽|€|\\$|£|₴|₸|руб\\.?|долл\\.?|евро)(?![\\p{L}\\d])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern UNIT_PATTERN = Pattern.compile("(?<![\\w.,])(-?\\d+(?:[.,]\\d{1,3})?)\\s?(km/h|mph|m/s|км/ч|м/с|fl\\s?oz|mm|cm|km|in(?!\\s+\\p{L})|ft|yd|mi|mg|kg|oz|lb|lbs|ml|gal|°C|°F|°K|мм|см|км|кг|мл|дюйм(?:а|ов)?|фут(?:а|ов)?|мил[ьия]|фунт(?:а|ов)?|KB|MB|GB|TB|КБ|МБ|ГБ|ТБ)(?![\\p{L}\\d/])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern TIME_PATTERN = Pattern.compile("(?<![\\w:])(\\d{1,2})(?::(\\d{2}))?\\s?(AM|PM)?\\s?(UTC|GMT|MSK|МСК|EST|EDT|CST|CDT|MST|MDT|PST|PDT|CET|CEST|BST|IST|JST|KST|EET|EEST|TRT|YEKT|ЕКБ|ALMT)([+-]\\d{1,2}(?::\\d{2})?)?(?![\\p{L}\\d])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final Map<String, Integer> TZ_OFFSETS = new HashMap<>();
    static {
        TZ_OFFSETS.put("UTC", 0);
        TZ_OFFSETS.put("GMT", 0);
        TZ_OFFSETS.put("BST", 60);
        TZ_OFFSETS.put("CET", 60);
        TZ_OFFSETS.put("CEST", 120);
        TZ_OFFSETS.put("EET", 120);
        TZ_OFFSETS.put("EEST", 180);
        TZ_OFFSETS.put("MSK", 180);
        TZ_OFFSETS.put("МСК", 180);
        TZ_OFFSETS.put("TRT", 180);
        TZ_OFFSETS.put("YEKT", 300);
        TZ_OFFSETS.put("ЕКБ", 300);
        TZ_OFFSETS.put("ALMT", 300);
        TZ_OFFSETS.put("IST", 330);
        TZ_OFFSETS.put("JST", 540);
        TZ_OFFSETS.put("KST", 540);
        TZ_OFFSETS.put("EST", -300);
        TZ_OFFSETS.put("EDT", -240);
        TZ_OFFSETS.put("CST", -360);
        TZ_OFFSETS.put("CDT", -300);
        TZ_OFFSETS.put("MST", -420);
        TZ_OFFSETS.put("MDT", -360);
        TZ_OFFSETS.put("PST", -480);
        TZ_OFFSETS.put("PDT", -420);
    }

    private FGInlineHighlights() {
    }

    public static void apply(CharSequence text) {
        if (!FinegramChatsConfig.INSTANCE.getInlineHighlights() || !(text instanceof Spannable)) {
            return;
        }
        int len = text.length();
        if (len < 2 || len > 4096) {
            return;
        }
        Spannable sp = (Spannable) text;
        String str = text.toString();
        boolean hasDigit = false;
        for (int i = 0; i < len; i++) {
            char c = str.charAt(i);
            if (c >= '0' && c <= '9') {
                hasDigit = true;
                break;
            }
        }
        if (!hasDigit) {
            return;
        }

        List<int[]> occupied = collectOccupied(sp, len);

        Matcher m1 = PRICE_PREFIX.matcher(str);
        while (m1.find()) {
            int s = m1.start();
            int e = m1.end();
            if (overlaps(occupied, s, e)) continue;
            String code = mapCurrency(m1.group(1));
            double val = parseNumber(m1.group(2));
            if (code != null && val > 0 && Double.isFinite(val)) {
                addSpan(sp, occupied, s, e, new Match(TYPE_PRICE, str.substring(s, e), val, code, 0, 0, 0, null));
            }
        }

        Matcher m2 = PRICE_SUFFIX.matcher(str);
        while (m2.find()) {
            int s = m2.start();
            int e = m2.end();
            if (overlaps(occupied, s, e)) continue;
            if ("try".equals(m2.group(2))) continue;
            String code = mapCurrency(m2.group(2));
            double val = parseNumber(m2.group(1));
            if (code != null && val > 0 && Double.isFinite(val)) {
                addSpan(sp, occupied, s, e, new Match(TYPE_PRICE, str.substring(s, e), val, code, 0, 0, 0, null));
            }
        }

        Matcher m3 = TIME_PATTERN.matcher(str);
        while (m3.find()) {
            int s = m3.start();
            int e = m3.end();
            if (overlaps(occupied, s, e)) continue;
            String hourStr = m3.group(1);
            String minStr = m3.group(2);
            String ampm = m3.group(3);
            String tz = m3.group(4);
            String offStr = m3.group(5);
            if (minStr == null && ampm == null) {
                continue;
            }
            int h = parseIntSafe(hourStr);
            int min = minStr != null ? parseIntSafe(minStr) : 0;
            if (min < 0 || min > 59) continue;
            if (ampm != null) {
                if (h < 1 || h > 12) continue;
                boolean pm = ampm.equalsIgnoreCase("PM");
                if (pm && h < 12) h += 12;
                if (!pm && h == 12) h = 0;
            } else if (h < 0 || h > 23) {
                continue;
            }
            Integer baseOff = TZ_OFFSETS.get(tz.toUpperCase(Locale.ROOT));
            if (baseOff == null) continue;
            int totalOff = baseOff;
            if (offStr != null && !offStr.isEmpty()) {
                totalOff += parseSignedOffsetMinutes(offStr);
            }
            String label = tz.toUpperCase(Locale.ROOT) + (offStr != null ? offStr : "");
            addSpan(sp, occupied, s, e, new Match(TYPE_TIME, str.substring(s, e), 0, null, h, min, totalOff, label));
        }

        Matcher m4 = UNIT_PATTERN.matcher(str);
        while (m4.find()) {
            int s = m4.start();
            int e = m4.end();
            if (overlaps(occupied, s, e)) continue;
            double val = parseNumber(m4.group(1));
            String unit = normalizeUnit(m4.group(2));
            if (unit != null && Double.isFinite(val)) {
                addSpan(sp, occupied, s, e, new Match(TYPE_UNIT, str.substring(s, e), val, unit, 0, 0, 0, null));
            }
        }
    }

    private static List<int[]> collectOccupied(Spannable sp, int len) {
        List<int[]> ranges = new ArrayList<>();
        URLSpan[] urls = sp.getSpans(0, len, URLSpan.class);
        if (urls != null) {
            for (URLSpan u : urls) {
                int s = sp.getSpanStart(u);
                int e = sp.getSpanEnd(u);
                if (s >= 0 && e > s) {
                    ranges.add(new int[]{s, e});
                }
            }
        }
        TextStyleSpan[] styles = sp.getSpans(0, len, TextStyleSpan.class);
        if (styles != null) {
            for (TextStyleSpan st : styles) {
                if (st.isMono() || st.isSpoiler()) {
                    int s = sp.getSpanStart(st);
                    int e = sp.getSpanEnd(st);
                    if (s >= 0 && e > s) {
                        ranges.add(new int[]{s, e});
                    }
                }
            }
        }
        return ranges;
    }

    private static boolean overlaps(List<int[]> occupied, int start, int end) {
        for (int[] r : occupied) {
            if (start < r[1] && end > r[0]) {
                return true;
            }
        }
        return false;
    }

    private static void addSpan(Spannable sp, List<int[]> occupied, int start, int end, Match match) {
        sp.setSpan(new FGInlineSpan(match), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        occupied.add(new int[]{start, end});
    }

    private static double parseNumber(String raw) {
        if (raw == null) return Double.NaN;
        String clean = raw.replaceAll("[\\s\\u00A0\\u202F]", "");
        int lastComma = clean.lastIndexOf(',');
        int lastDot = clean.lastIndexOf('.');
        if (lastComma > lastDot && clean.length() - lastComma <= 3) {
            clean = clean.replace(".", "").replace(',', '.');
        } else {
            clean = clean.replace(",", "");
        }
        try {
            return Double.parseDouble(clean);
        } catch (Throwable e) {
            return Double.NaN;
        }
    }

    private static int parseIntSafe(String s) {
        try {
            return Integer.parseInt(s);
        } catch (Throwable e) {
            return -1;
        }
    }

    private static int parseSignedOffsetMinutes(String s) {
        int sign = s.charAt(0) == '-' ? -1 : 1;
        String body = s.substring(1);
        int colon = body.indexOf(':');
        if (colon > 0) {
            int h = parseIntSafe(body.substring(0, colon));
            int m = parseIntSafe(body.substring(colon + 1));
            return sign * (Math.max(0, h) * 60 + Math.max(0, m));
        }
        int h = parseIntSafe(body);
        return sign * Math.max(0, h) * 60;
    }

    private static String mapCurrency(String raw) {
        if (raw == null) return null;
        String k = raw.trim().toLowerCase(Locale.ROOT);
        if (k.endsWith(".")) k = k.substring(0, k.length() - 1);
        return switch (k) {
            case "$", "usd", "долл" -> "USD";
            case "usdt" -> "USDT";
            case "€", "eur", "евро" -> "EUR";
            case "₽", "rub", "руб" -> "RUB";
            case "£", "gbp" -> "GBP";
            case "₴", "uah" -> "UAH";
            case "₸", "kzt" -> "KZT";
            case "byn" -> "BYN";
            case "try" -> "TRY";
            case "¥", "jpy" -> "JPY";
            case "cny" -> "CNY";
            case "pln" -> "PLN";
            case "aed" -> "AED";
            case "chf" -> "CHF";
            case "cad" -> "CAD";
            case "aud" -> "AUD";
            default -> null;
        };
    }

    private static String normalizeUnit(String raw) {
        if (raw == null) return null;
        String k = raw.trim().toLowerCase(Locale.ROOT).replace(" ", "");
        if (k.startsWith("дюйм")) return "in";
        if (k.startsWith("фут")) return "ft";
        if (k.startsWith("мил")) return "mi";
        if (k.startsWith("фунт")) return "lb";
        return switch (k) {
            case "mm", "мм" -> "mm";
            case "cm", "см" -> "cm";
            case "km", "км" -> "km";
            case "in" -> "in";
            case "ft" -> "ft";
            case "yd" -> "yd";
            case "mi" -> "mi";
            case "mg" -> "mg";
            case "kg", "кг" -> "kg";
            case "oz" -> "oz";
            case "lb", "lbs" -> "lb";
            case "ml", "мл" -> "ml";
            case "gal" -> "gal";
            case "floz" -> "floz";
            case "°c" -> "C";
            case "°f" -> "F";
            case "°k" -> "K";
            case "km/h", "км/ч" -> "kmh";
            case "mph" -> "mph";
            case "m/s", "м/с" -> "ms";
            case "kb", "кб" -> "KB";
            case "mb", "мб" -> "MB";
            case "gb", "гб" -> "GB";
            case "tb", "тб" -> "TB";
            default -> null;
        };
    }
}
