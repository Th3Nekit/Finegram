/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.helpers.ui;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.fonts.Font;
import android.graphics.fonts.FontFamily;
import android.graphics.fonts.FontStyle;
import android.net.Uri;
import android.os.Build;

import org.lsposed.hiddenapibypass.HiddenApiBypass;
import org.telegram.messenger.ApplicationLoader;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.th3nekit.finegram.core.FinegramLogger;

public final class FGCustomFont {

    public static final int RESULT_OK = 0;
    public static final int RESULT_INVALID = 1;
    public static final int RESULT_TOO_BIG = 2;

    private static final String KEY_ENABLED = "FG_CustomFont";
    private static final String KEY_NAME = "FG_CustomFontName";
    private static final String KEY_BOLD_NAME = "FG_CustomFontBoldName";
    private static final String KEY_REGULAR_WEIGHT = "FG_CustomFontRegularWeight";
    private static final String KEY_BOLD_WEIGHT = "FG_CustomFontBoldWeight";
    private static final String KEY_FALLBACK_NAME = "FG_CustomFontFallbackName";
    private static final long MAX_SIZE = 60L * 1024 * 1024;
    private static final int MAX_FILES = 24;

    private static Loaded active;

    private FGCustomFont() {
    }

    public static final class Loaded {
        private final Typeface base;
        private final Map<Integer, Typeface> cache = new java.util.concurrent.ConcurrentHashMap<>();
        private final Typeface[] fixed;
        private final int mediumWeight;
        public final String family;
        public final int faces;
        public final TreeSet<Integer> weights;
        public final boolean realItalic;

        private Loaded(Typeface base, Typeface[] fixed, String family, int faces, TreeSet<Integer> weights, boolean realItalic) {
            this.base = base;
            this.fixed = fixed;
            this.family = family;
            this.faces = faces;
            this.weights = weights;
            this.realItalic = realItalic;
            int medium = 700;
            for (int w : weights) {
                if (w >= 500 && w <= 650) {
                    medium = w;
                    break;
                }
            }
            this.mediumWeight = medium;
        }

        public Typeface get(int weight, boolean italic) {
            int w = weight <= 0 ? 400 : weight;
            int regOverride = getRegularWeight();
            int boldOverride = getBoldWeight();
            if (w <= 400 && regOverride > 0) {
                w = regOverride;
            } else if (w >= 600 && boldOverride > 0) {
                w = boldOverride;
            } else if (w > 400 && w < 600) {
                w = boldOverride > 0 ? Math.max(400, boldOverride - 100) : mediumWeight;
            }
            w = Math.max(100, Math.min(1000, w));
            final int key = w * 2 + (italic ? 1 : 0);
            Typeface cached = cache.get(key);
            if (cached != null) {
                return cached;
            }
            Typeface result;
            if (base != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                result = Typeface.create(base, w, italic);
            } else {
                final boolean heavy = w >= 500;
                result = fixed[(heavy ? 2 : 0) + (italic ? 1 : 0)];
            }
            cache.put(key, result);
            return result;
        }

        public String weightsLabel() {
            if (weights.isEmpty()) {
                return "";
            }
            if (weights.size() == 1) {
                return String.valueOf(weights.first());
            }
            return weights.first() + "–" + weights.last();
        }
    }

    private static final class Axis {
        float min;
        float def;
        float max;
    }

    private static final class Face {
        File file;
        int ttcIndex;
        int weight = 400;
        boolean italic;
        Axis wght;
        Axis ital;
        Axis slnt;
        String family;
    }

    private static final class Spec {
        final File file;
        final int ttcIndex;
        final int weight;
        final boolean italic;
        final String variation;

        Spec(File file, int ttcIndex, int weight, boolean italic, String variation) {
            this.file = file;
            this.ttcIndex = ttcIndex;
            this.weight = weight;
            this.italic = italic;
            this.variation = variation;
        }
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("mainconfig", Activity.MODE_PRIVATE);
    }

    private static File dir() {
        return new File(ApplicationLoader.applicationContext.getFilesDir(), "fg_fonts");
    }

    private static File fallbackDir() {
        return new File(ApplicationLoader.applicationContext.getFilesDir(), "fg_fonts_fallback");
    }

    private static List<File> fallbackFiles() {
        File[] list = fallbackDir().listFiles((d, name) -> name.endsWith(".font"));
        List<File> files = new ArrayList<>();
        if (list != null) {
            Arrays.sort(list, (a, b) -> a.getName().compareTo(b.getName()));
            for (File f : list) {
                if (f.isFile() && f.length() > 0) {
                    files.add(f);
                }
            }
        }
        return files;
    }

    public static int getRegularWeight() {
        return prefs().getInt(KEY_REGULAR_WEIGHT, 0);
    }

    public static void setRegularWeight(int weight) {
        prefs().edit().putInt(KEY_REGULAR_WEIGHT, weight).apply();
    }

    public static int getBoldWeight() {
        return prefs().getInt(KEY_BOLD_WEIGHT, 0);
    }

    public static void setBoldWeight(int weight) {
        prefs().edit().putInt(KEY_BOLD_WEIGHT, weight).apply();
    }

    public static String getFallbackName() {
        return fallbackFiles().isEmpty() ? null : prefs().getString(KEY_FALLBACK_NAME, null);
    }

    private static List<File> fontFiles() {
        File[] list = dir().listFiles((d, name) -> name.endsWith(".font"));
        List<File> files = new ArrayList<>();
        if (list != null) {
            Arrays.sort(list, (a, b) -> a.getName().compareTo(b.getName()));
            for (File f : list) {
                if (f.isFile() && f.length() > 0) {
                    files.add(f);
                }
            }
        }
        return files;
    }

    public static boolean isEnabled() {
        return prefs().getBoolean(KEY_ENABLED, false) && !fontFiles().isEmpty();
    }

    public static boolean isActive() {
        return active != null;
    }

    public static String getName() {
        return prefs().getString(KEY_NAME, null);
    }

    public static Typeface typeface(int weight, boolean italic) {
        final Loaded loaded = active;
        return loaded != null ? loaded.get(weight, italic) : null;
    }

    public static Loaded preview() {
        try {
            return load(fontFiles());
        } catch (Throwable e) {
            FinegramLogger.e(e);
            return null;
        }
    }

    public static void apply() {
        try {
            if (!isEnabled()) {
                return;
            }
            Loaded loaded = load(fontFiles());
            if (loaded == null) {
                return;
            }
            active = loaded;
            installDefaults(loaded);
        } catch (Throwable e) {
            active = null;
            FinegramLogger.e(e);
        }
    }

    private static Loaded load(List<File> files) {
        List<Face> parsed = new ArrayList<>();
        for (File file : files) {
            parsed.addAll(parse(file));
        }
        if (parsed.isEmpty()) {
            return null;
        }
        List<Spec> specs = specs(parsed);
        if (specs.isEmpty()) {
            return null;
        }
        String family = null;
        for (Face face : parsed) {
            if (face.family != null && !face.italic && (face.wght != null || face.weight == 400)) {
                family = face.family;
                break;
            }
        }
        if (family == null) {
            for (Face face : parsed) {
                if (face.family != null) {
                    family = face.family;
                    break;
                }
            }
        }
        TreeSet<Integer> weights = new TreeSet<>();
        boolean realItalic = false;
        for (Spec spec : specs) {
            if (spec.italic) {
                realItalic = true;
            } else {
                weights.add(spec.weight);
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Typeface base = buildFamily(specs);
            if (base != null && drawsText(base)) {
                return new Loaded(base, null, family, specs.size(), weights, realItalic);
            }
        }
        Typeface regular = buildSingle(best(specs, 400, false));
        if (regular == null) {
            return null;
        }
        Spec italicSpec = bestExact(specs, 400, true);
        Typeface italic = italicSpec != null ? buildSingle(italicSpec) : null;
        if (italic == null) {
            italic = Typeface.create(regular, Typeface.ITALIC);
        }
        Spec boldSpec = bestHeavy(specs, false);
        Typeface bold = boldSpec != null ? buildSingle(boldSpec) : null;
        if (bold == null) {
            bold = Typeface.create(regular, Typeface.BOLD);
        }
        Spec boldItalicSpec = bestHeavy(specs, true);
        Typeface boldItalic = boldItalicSpec != null ? buildSingle(boldItalicSpec) : null;
        if (boldItalic == null) {
            boldItalic = Typeface.create(bold, Typeface.ITALIC);
        }
        Typeface base = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && specs.size() == 1) {
            base = regular;
        }
        return new Loaded(base, new Typeface[]{regular, italic, bold, boldItalic}, family, specs.size(), weights, realItalic);
    }

    private static Typeface buildFamily(List<Spec> specs) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return null;
        }
        FontFamily.Builder builder = null;
        Set<Integer> keys = new HashSet<>();
        for (Spec spec : specs) {
            final int key = spec.weight * 2 + (spec.italic ? 1 : 0);
            if (keys.contains(key)) {
                continue;
            }
            try {
                Font.Builder fontBuilder = new Font.Builder(spec.file)
                        .setTtcIndex(spec.ttcIndex)
                        .setWeight(spec.weight)
                        .setSlant(spec.italic ? FontStyle.FONT_SLANT_ITALIC : FontStyle.FONT_SLANT_UPRIGHT);
                if (spec.variation != null) {
                    fontBuilder.setFontVariationSettings(spec.variation);
                }
                Font font = fontBuilder.build();
                if (builder == null) {
                    builder = new FontFamily.Builder(font);
                } else {
                    builder.addFont(font);
                }
                keys.add(key);
            } catch (Throwable e) {
                FinegramLogger.e(e);
            }
        }
        if (builder == null) {
            return null;
        }
        try {
            Typeface.CustomFallbackBuilder customBuilder = new Typeface.CustomFallbackBuilder(builder.build());
            FontFamily fallbackFamily = buildFallbackFamily();
            if (fallbackFamily != null) {
                customBuilder.addCustomFallback(fallbackFamily);
            }
            return customBuilder
                    .setSystemFallback("sans-serif")
                    .setStyle(new FontStyle(FontStyle.FONT_WEIGHT_NORMAL, FontStyle.FONT_SLANT_UPRIGHT))
                    .build();
        } catch (Throwable e) {
            FinegramLogger.e(e);
            return null;
        }
    }

    private static FontFamily buildFallbackFamily() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return null;
        }
        List<File> fbs = fallbackFiles();
        if (fbs.isEmpty()) {
            return null;
        }
        List<Face> parsed = new ArrayList<>();
        for (File file : fbs) {
            parsed.addAll(parse(file));
        }
        List<Spec> specs = specs(parsed);
        FontFamily.Builder builder = null;
        Set<Integer> keys = new HashSet<>();
        for (Spec spec : specs) {
            int key = spec.weight * 2 + (spec.italic ? 1 : 0);
            if (keys.contains(key)) continue;
            try {
                Font.Builder fb = new Font.Builder(spec.file)
                        .setTtcIndex(spec.ttcIndex)
                        .setWeight(spec.weight)
                        .setSlant(spec.italic ? FontStyle.FONT_SLANT_ITALIC : FontStyle.FONT_SLANT_UPRIGHT);
                if (spec.variation != null) {
                    fb.setFontVariationSettings(spec.variation);
                }
                Font font = fb.build();
                if (builder == null) builder = new FontFamily.Builder(font);
                else builder.addFont(font);
                keys.add(key);
            } catch (Throwable e) {
                FinegramLogger.e(e);
            }
        }
        return builder != null ? builder.build() : null;
    }

    private static Typeface buildSingle(Spec spec) {
        if (spec == null) {
            return null;
        }
        try {
            Typeface t;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Typeface.Builder builder = new Typeface.Builder(spec.file)
                        .setTtcIndex(spec.ttcIndex)
                        .setWeight(spec.weight)
                        .setItalic(spec.italic);
                if (spec.variation != null) {
                    builder.setFontVariationSettings(spec.variation);
                }
                t = builder.build();
            } else {
                t = Typeface.createFromFile(spec.file);
            }
            if (t == null || t == Typeface.DEFAULT || t == Typeface.defaultFromStyle(Typeface.NORMAL)
                    || t == Typeface.defaultFromStyle(Typeface.BOLD) || t == Typeface.defaultFromStyle(Typeface.ITALIC)) {
                return null;
            }
            return t;
        } catch (Throwable e) {
            return null;
        }
    }

    private static Spec best(List<Spec> specs, int weight, boolean italic) {
        Spec found = null;
        int score = Integer.MAX_VALUE;
        for (Spec spec : specs) {
            int s = Math.abs(spec.weight - weight) + (spec.italic == italic ? 0 : 10000);
            if (s < score) {
                score = s;
                found = spec;
            }
        }
        return found;
    }

    private static Spec bestExact(List<Spec> specs, int weight, boolean italic) {
        Spec found = best(specs, weight, italic);
        return found != null && found.italic == italic ? found : null;
    }

    private static Spec bestHeavy(List<Spec> specs, boolean italic) {
        Spec found = null;
        for (Spec spec : specs) {
            if (spec.italic != italic || spec.weight < 500) {
                continue;
            }
            if (found == null || Math.abs(spec.weight - 600) < Math.abs(found.weight - 600)) {
                found = spec;
            }
        }
        return found;
    }

    private static List<Spec> specs(List<Face> faces) {
        List<Spec> specs = new ArrayList<>();
        for (Face face : faces) {
            if (face.wght != null) {
                TreeSet<Integer> ws = new TreeSet<>();
                int lo = (int) Math.ceil(face.wght.min);
                int hi = (int) Math.floor(face.wght.max);
                for (int w = 100; w <= 900; w += 100) {
                    if (w >= lo && w <= hi) {
                        ws.add(w);
                    }
                }
                if (ws.isEmpty()) {
                    ws.add(Math.max(1, Math.min(1000, Math.round(face.wght.def))));
                }
                final boolean axisItalic = face.ital != null && face.ital.max >= 1f;
                final boolean axisSlant = face.slnt != null && face.slnt.min < 0f;
                for (int w : ws) {
                    String upright = "'wght' " + w + (axisItalic ? ", 'ital' 0" : "") + (axisSlant ? ", 'slnt' 0" : "");
                    specs.add(new Spec(face.file, face.ttcIndex, w, face.italic, upright));
                    if (!face.italic && (axisItalic || axisSlant)) {
                        String slanted = "'wght' " + w + (axisItalic ? ", 'ital' 1" : ", 'slnt' " + format(face.slnt.min));
                        specs.add(new Spec(face.file, face.ttcIndex, w, true, slanted));
                    }
                }
            } else if (face.ital != null && face.ital.max >= 1f || face.slnt != null && face.slnt.min < 0f) {
                final boolean axisItalic = face.ital != null && face.ital.max >= 1f;
                specs.add(new Spec(face.file, face.ttcIndex, face.weight, false, axisItalic ? "'ital' 0" : "'slnt' 0"));
                specs.add(new Spec(face.file, face.ttcIndex, face.weight, true, axisItalic ? "'ital' 1" : "'slnt' " + format(face.slnt.min)));
            } else {
                specs.add(new Spec(face.file, face.ttcIndex, face.weight, face.italic, null));
            }
        }
        return specs;
    }

    private static String format(float value) {
        return String.format(Locale.US, "%.2f", value);
    }

    private static List<Face> parse(File file) {
        List<Face> faces = new ArrayList<>();
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            final long length = raf.length();
            if (length < 12) {
                return faces;
            }
            final long tag = u32(raf, 0);
            if (tag == 0x74746366L) {
                final long count = u32(raf, 8);
                if (count < 1 || count > 64) {
                    return faces;
                }
                for (int i = 0; i < count; i++) {
                    long offset = u32(raf, 12 + 4L * i);
                    Face face = parseFace(raf, offset, length);
                    if (face != null) {
                        face.file = file;
                        face.ttcIndex = i;
                        faces.add(face);
                    }
                }
            } else if (tag == 0x00010000L || tag == 0x4F54544FL || tag == 0x74727565L) {
                Face face = parseFace(raf, 0, length);
                if (face != null) {
                    face.file = file;
                    faces.add(face);
                }
            }
        } catch (Throwable e) {
            FinegramLogger.e(e);
        }
        return faces;
    }

    private static Face parseFace(RandomAccessFile raf, long offset, long length) throws java.io.IOException {
        if (offset < 0 || offset + 12 > length) {
            return null;
        }
        final int numTables = u16(raf, offset + 4);
        if (numTables < 1 || numTables > 200 || offset + 12 + 16L * numTables > length) {
            return null;
        }
        long os2 = -1, os2Length = 0, head = -1, fvar = -1, name = -1, nameLength = 0;
        for (int i = 0; i < numTables; i++) {
            long record = offset + 12 + 16L * i;
            long tableTag = u32(raf, record);
            long tableOffset = u32(raf, record + 8);
            long tableLength = u32(raf, record + 12);
            if (tableOffset + tableLength > length) {
                continue;
            }
            if (tableTag == 0x4F532F32L) {
                os2 = tableOffset;
                os2Length = tableLength;
            } else if (tableTag == 0x68656164L) {
                head = tableOffset;
            } else if (tableTag == 0x66766172L) {
                fvar = tableOffset;
            } else if (tableTag == 0x6E616D65L) {
                name = tableOffset;
                nameLength = tableLength;
            }
        }
        Face face = new Face();
        boolean boldBit = false;
        if (os2 >= 0 && os2Length >= 6) {
            int weight = u16(raf, os2 + 4);
            if (weight > 0 && weight < 10) {
                weight *= 100;
            }
            if (weight >= 1 && weight <= 1000) {
                face.weight = weight;
            }
            if (os2Length >= 64) {
                int selection = u16(raf, os2 + 62);
                face.italic = (selection & 1) != 0 || (selection & (1 << 9)) != 0;
                boldBit = (selection & (1 << 5)) != 0;
            }
        }
        if (head >= 0) {
            int macStyle = u16(raf, head + 44);
            if ((macStyle & 2) != 0) {
                face.italic = true;
            }
            if ((macStyle & 1) != 0) {
                boldBit = true;
            }
        }
        if (os2 < 0 && boldBit) {
            face.weight = 700;
        }
        if (fvar >= 0) {
            int axesOffset = u16(raf, fvar + 4);
            int axisCount = u16(raf, fvar + 8);
            int axisSize = u16(raf, fvar + 10);
            if (axisCount <= 64 && axisSize >= 20) {
                for (int i = 0; i < axisCount; i++) {
                    long base = fvar + axesOffset + (long) axisSize * i;
                    if (base + 20 > length) {
                        break;
                    }
                    long axisTag = u32(raf, base);
                    Axis axis = new Axis();
                    axis.min = fixed(raf, base + 4);
                    axis.def = fixed(raf, base + 8);
                    axis.max = fixed(raf, base + 12);
                    if (axisTag == 0x77676874L) {
                        face.wght = axis;
                    } else if (axisTag == 0x6974616CL) {
                        face.ital = axis;
                    } else if (axisTag == 0x736C6E74L) {
                        face.slnt = axis;
                    }
                }
            }
        }
        if (name >= 0) {
            face.family = familyName(raf, name, nameLength);
        }
        return face;
    }

    private static String familyName(RandomAccessFile raf, long table, long tableLength) throws java.io.IOException {
        if (tableLength < 6) {
            return null;
        }
        final int count = u16(raf, table + 2);
        final int stringOffset = u16(raf, table + 4);
        String best = null;
        int bestScore = -1;
        for (int i = 0; i < count && 6 + 12L * (i + 1) <= tableLength; i++) {
            long record = table + 6 + 12L * i;
            int platform = u16(raf, record);
            int encoding = u16(raf, record + 2);
            int language = u16(raf, record + 4);
            int nameId = u16(raf, record + 6);
            int len = u16(raf, record + 8);
            int off = u16(raf, record + 10);
            if (nameId != 1 && nameId != 16 || len <= 0 || len > 512 || stringOffset + off + len > tableLength) {
                continue;
            }
            int score = (nameId == 16 ? 4 : 0) + (platform == 3 ? 2 : 0) + (language == 0x409 ? 1 : 0);
            if (score <= bestScore) {
                continue;
            }
            byte[] bytes = new byte[len];
            raf.seek(table + stringOffset + off);
            raf.readFully(bytes);
            String value;
            if (platform == 3 || platform == 0) {
                value = new String(bytes, StandardCharsets.UTF_16BE);
            } else if (platform == 1 && encoding == 0) {
                value = new String(bytes, StandardCharsets.ISO_8859_1);
            } else {
                continue;
            }
            value = value.trim();
            if (!value.isEmpty()) {
                best = value;
                bestScore = score;
            }
        }
        return best;
    }

    private static int u16(RandomAccessFile raf, long offset) throws java.io.IOException {
        raf.seek(offset);
        return raf.readUnsignedShort();
    }

    private static long u32(RandomAccessFile raf, long offset) throws java.io.IOException {
        raf.seek(offset);
        return raf.readInt() & 0xFFFFFFFFL;
    }

    private static float fixed(RandomAccessFile raf, long offset) throws java.io.IOException {
        raf.seek(offset);
        return raf.readInt() / 65536f;
    }

    private static boolean drawsText(Typeface t) {
        Paint paint = new Paint();
        paint.setTypeface(t);
        paint.setTextSize(40);
        return paint.measureText("Aa") > 0;
    }

    private static int weightOfFamily(String key) {
        if (key.contains("thin") || key.contains("hairline")) return 100;
        if (key.contains("extralight") || key.contains("ultralight")) return 200;
        if (key.contains("light")) return 300;
        if (key.contains("semibold") || key.contains("demibold")) return 600;
        if (key.contains("extrabold") || key.contains("ultrabold")) return 800;
        if (key.contains("black") || key.contains("heavy")) return 900;
        if (key.contains("medium")) return 500;
        if (key.contains("bold")) return 700;
        return 400;
    }

    private static boolean isSansFamily(String key) {
        if (key == null) return false;
        String k = key.toLowerCase(Locale.US);
        if (k.contains("mono") || k.contains("courier") || k.contains("cursive") || k.contains("casual")
                || k.contains("emoji") || k.contains("symbol") || k.contains("handwriting") || k.contains("smallcaps")) {
            return false;
        }
        if (k.contains("serif") && !k.contains("sans")) {
            return false;
        }
        return k.contains("sans") || k.startsWith("roboto") || k.contains("google-sans") || k.equals("system-ui")
                || k.startsWith("arial") || k.startsWith("helvetica") || k.startsWith("tahoma") || k.startsWith("verdana")
                || k.startsWith("sec-") || k.startsWith("miui") || k.startsWith("mipro") || k.startsWith("oplus")
                || k.startsWith("harmony") || k.startsWith("noto-sans");
    }

    private static void installDefaults(Loaded loaded) {
        final Typeface regular = loaded.get(400, false);
        final Typeface bold = loaded.get(700, false);
        final Typeface italic = loaded.get(400, true);
        final Typeface boldItalic = loaded.get(700, true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                HiddenApiBypass.addHiddenApiExemptions("Landroid/graphics/Typeface;");
            } catch (Throwable e) {
                FinegramLogger.e(e);
            }
        }
        try {
            Field mapField = Typeface.class.getDeclaredField("sSystemFontMap");
            mapField.setAccessible(true);
            Object value = mapField.get(null);
            if (value instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Typeface> map = (Map<String, Typeface>) value;
                Map<String, Typeface> replaced = new HashMap<>();
                for (String key : new ArrayList<>(map.keySet())) {
                    if (isSansFamily(key)) {
                        String k = key.toLowerCase(Locale.US);
                        replaced.put(key, loaded.get(weightOfFamily(k), k.contains("italic")));
                    }
                }
                replaced.put("sans-serif", regular);
                replaced.put("sans-serif-medium", loaded.get(500, false));
                try {
                    map.putAll(replaced);
                } catch (UnsupportedOperationException e) {
                    Map<String, Typeface> copy = new HashMap<>(map);
                    copy.putAll(replaced);
                    mapField.set(null, copy);
                }
            }
        } catch (Throwable e) {
            FinegramLogger.e(e);
        }
        try {
            Method setDefault = Typeface.class.getDeclaredMethod("setDefault", Typeface.class);
            setDefault.setAccessible(true);
            setDefault.invoke(null, regular);
        } catch (Throwable e) {
            FinegramLogger.e(e);
        }
        setStatic("DEFAULT", regular);
        setStatic("SANS_SERIF", regular);
        setStatic("DEFAULT_BOLD", bold);
        try {
            Field defaults = Typeface.class.getDeclaredField("sDefaults");
            defaults.setAccessible(true);
            defaults.set(null, new Typeface[]{regular, bold, italic, boldItalic});
        } catch (Throwable e) {
            FinegramLogger.e(e);
        }
    }

    private static void setStatic(String name, Typeface value) {
        try {
            Field field = Typeface.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(null, value);
        } catch (Throwable e) {
            FinegramLogger.e(e);
        }
    }

    public static int importFont(Context context, List<Uri> uris, boolean replace) {
        if (uris == null || uris.isEmpty()) {
            return RESULT_INVALID;
        }
        File d = dir();
        if (!d.isDirectory() && !d.mkdirs()) {
            return RESULT_INVALID;
        }
        List<File> staged = new ArrayList<>();
        try {
            long total = 0;
            int index = 0;
            for (Uri uri : uris) {
                File tmp = new File(d, "import_" + (index++) + ".tmp");
                staged.add(tmp);
                try (InputStream in = context.getContentResolver().openInputStream(uri);
                     FileOutputStream out = new FileOutputStream(tmp)) {
                    if (in == null) {
                        return RESULT_INVALID;
                    }
                    byte[] buffer = new byte[64 * 1024];
                    int read;
                    while ((read = in.read(buffer)) > 0) {
                        total += read;
                        if (total > MAX_SIZE) {
                            return RESULT_TOO_BIG;
                        }
                        out.write(buffer, 0, read);
                    }
                    out.getFD().sync();
                }
                if (parse(tmp).isEmpty()) {
                    return RESULT_INVALID;
                }
            }
            List<File> existing = replace ? new ArrayList<>() : fontFiles();
            if (existing.size() + staged.size() > MAX_FILES) {
                return RESULT_TOO_BIG;
            }
            List<File> candidate = new ArrayList<>(existing);
            candidate.addAll(staged);
            Loaded loaded = load(candidate);
            if (loaded == null) {
                return RESULT_INVALID;
            }
            if (replace) {
                for (File old : fontFiles()) {
                    old.delete();
                }
            }
            int next = 0;
            for (File tmp : staged) {
                File target;
                do {
                    target = new File(d, String.format(Locale.US, "face_%02d.font", next++));
                } while (target.exists());
                if (!tmp.renameTo(target)) {
                    return RESULT_INVALID;
                }
            }
            SharedPreferences.Editor editor = prefs().edit();
            editor.putBoolean(KEY_ENABLED, true);
            editor.remove(KEY_BOLD_NAME);
            if (loaded.family != null) {
                editor.putString(KEY_NAME, loaded.family);
            }
            editor.apply();
            return RESULT_OK;
        } catch (Throwable e) {
            FinegramLogger.e(e);
            return RESULT_INVALID;
        } finally {
            for (File tmp : staged) {
                if (tmp.exists()) {
                    tmp.delete();
                }
            }
        }
    }

    public static int importFiles(List<File> sourceFiles, String familyOverride, boolean replace) {
        if (sourceFiles == null || sourceFiles.isEmpty()) {
            return RESULT_INVALID;
        }
        File d = dir();
        if (!d.isDirectory() && !d.mkdirs()) {
            return RESULT_INVALID;
        }
        List<File> staged = new ArrayList<>();
        try {
            int index = 0;
            for (File src : sourceFiles) {
                if (src == null || !src.isFile() || parse(src).isEmpty()) {
                    continue;
                }
                File tmp = new File(d, "dl_" + (index++) + ".tmp");
                try (java.io.FileInputStream in = new java.io.FileInputStream(src);
                     FileOutputStream out = new FileOutputStream(tmp)) {
                    byte[] buffer = new byte[64 * 1024];
                    int read;
                    while ((read = in.read(buffer)) > 0) {
                        out.write(buffer, 0, read);
                    }
                    out.getFD().sync();
                }
                staged.add(tmp);
            }
            if (staged.isEmpty()) {
                return RESULT_INVALID;
            }
            List<File> existing = replace ? new ArrayList<>() : fontFiles();
            List<File> candidate = new ArrayList<>(existing);
            candidate.addAll(staged);
            Loaded loaded = load(candidate);
            if (loaded == null) {
                return RESULT_INVALID;
            }
            if (replace) {
                for (File old : fontFiles()) {
                    old.delete();
                }
            }
            int next = 0;
            for (File tmp : staged) {
                File target;
                do {
                    target = new File(d, String.format(Locale.US, "face_%02d.font", next++));
                } while (target.exists());
                if (!tmp.renameTo(target)) {
                    return RESULT_INVALID;
                }
            }
            SharedPreferences.Editor editor = prefs().edit();
            editor.putBoolean(KEY_ENABLED, true);
            editor.remove(KEY_BOLD_NAME);
            String finalName = familyOverride != null && !familyOverride.isEmpty() ? familyOverride : loaded.family;
            if (finalName != null) {
                editor.putString(KEY_NAME, finalName);
            }
            editor.apply();
            return RESULT_OK;
        } catch (Throwable e) {
            FinegramLogger.e(e);
            return RESULT_INVALID;
        } finally {
            for (File tmp : staged) {
                if (tmp.exists()) {
                    tmp.delete();
                }
            }
        }
    }

    public static int importFallback(Context context, List<Uri> uris) {
        if (uris == null || uris.isEmpty()) {
            return RESULT_INVALID;
        }
        File d = fallbackDir();
        if (!d.isDirectory() && !d.mkdirs()) {
            return RESULT_INVALID;
        }
        List<File> staged = new ArrayList<>();
        try {
            long total = 0;
            int idx = 0;
            for (Uri uri : uris) {
                File tmp = new File(d, "fb_" + (idx++) + ".tmp");
                staged.add(tmp);
                try (InputStream in = context.getContentResolver().openInputStream(uri);
                     FileOutputStream out = new FileOutputStream(tmp)) {
                    if (in == null) return RESULT_INVALID;
                    byte[] buf = new byte[64 * 1024];
                    int read;
                    while ((read = in.read(buf)) > 0) {
                        total += read;
                        if (total > MAX_SIZE) return RESULT_TOO_BIG;
                        out.write(buf, 0, read);
                    }
                    out.getFD().sync();
                }
                if (parse(tmp).isEmpty()) return RESULT_INVALID;
            }
            Loaded loaded = load(staged);
            if (loaded == null) return RESULT_INVALID;
            for (File old : fallbackFiles()) {
                old.delete();
            }
            int next = 0;
            for (File tmp : staged) {
                File target = new File(d, String.format(Locale.US, "fb_%02d.font", next++));
                if (!tmp.renameTo(target)) return RESULT_INVALID;
            }
            prefs().edit().putString(KEY_FALLBACK_NAME, loaded.family != null ? loaded.family : "Custom").apply();
            return RESULT_OK;
        } catch (Throwable e) {
            FinegramLogger.e(e);
            return RESULT_INVALID;
        } finally {
            for (File tmp : staged) {
                if (tmp.exists()) tmp.delete();
            }
        }
    }

    public static void clearFallback() {
        for (File f : fallbackFiles()) {
            f.delete();
        }
        prefs().edit().remove(KEY_FALLBACK_NAME).apply();
    }

    public static void reset() {
        for (File f : fontFiles()) {
            f.delete();
        }
        clearFallback();
        prefs().edit().remove(KEY_NAME).remove(KEY_BOLD_NAME)
                .remove(KEY_REGULAR_WEIGHT).remove(KEY_BOLD_WEIGHT)
                .putBoolean(KEY_ENABLED, false).apply();
    }
}
