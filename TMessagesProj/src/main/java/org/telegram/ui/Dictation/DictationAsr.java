

package org.telegram.ui.Dictation;

import android.content.SharedPreferences;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.SharedConfig;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class DictationAsr {

    private static final String TAG = "Dictation";
    private static final String VAD_FILE = "silero_vad.onnx";
    private static final long VAD_BYTES = 2_300_000L;
    private static final long UPDATE_CHECK_PERIOD = 24 * 60 * 60 * 1000L;


    public static final class Model {
        public final String name;
        public final String[] langs;
        volatile String[] tags;
        private volatile String[] fileTags;
        public volatile long bytes;

        private volatile long handle;
        private int users;
        private final ArrayList<Long> retired = new ArrayList<>();
        private boolean loadStarted, downloading;
        private volatile float progress;
        private final ArrayList<Ready> waiting = new ArrayList<>();

        Model(String name, String[] langs, String[] tags, long bytes) {
            this.name = name;
            this.langs = langs;
            this.tags = tags;
            this.bytes = bytes;
        }


        public String[] variants(String lang) {
            final String[] all = fileTags != null ? fileTags : tags;
            final ArrayList<String> out = new ArrayList<>();
            for (String t : all) {
                if (base(t).equals(lang)) out.add(t);
            }
            final String u = usual(out);
            if (u != null) {
                out.remove(u);
                out.add(0, u);
            }
            return out.toArray(new String[0]);
        }


        String codes(String langs) {
            final StringBuilder b = new StringBuilder();
            for (String l : langs.split(",")) {
                if (b.length() > 0) b.append(',');
                b.append(variant(this, l));
            }
            return b.toString();
        }


        public String size() {
            return AndroidUtilities.formatFileSize(bytes);
        }

        String file() {
            return name + ".tzf";
        }

        public boolean has(String lang) {
            for (String l : langs) {
                if (l.equals(lang)) return true;
            }
            return false;
        }
    }

    private static volatile Model[] modelArray = new Model[0];
    private static volatile String[] languageArray = new String[0];
    private static boolean modelsBuilt;


    public static Model[] models() {
        if (!modelsBuilt) rebuildModels();
        return modelArray;
    }


    public static String[] languages() {
        if (!modelsBuilt) rebuildModels();
        return languageArray;
    }


    static synchronized void rebuildModels() {
        modelsBuilt = true;
        final Model[] old = modelArray;
        final ArrayList<Model> out = new ArrayList<>();
        final ArrayList<String[]> local = new ArrayList<>();
        final File[] files = dir().listFiles();
        if (files != null) {
            for (File f : files) {
                final String n = f.getName();
                if (n.endsWith(".tzf")) local.add(codesOfName(n.substring(0, n.length() - 4)));
            }
        }
        final ArrayList<TLRPC.TL_transcriptionModel> list = DictationModels.cachedList();
        if (list != null) {
            for (TLRPC.TL_transcriptionModel e : list) {
                if (e.languages.isEmpty() || e.languages.contains(DictationModels.LID) || e.languages.contains(DictationModels.VAD)) continue;
                final String[] tags = e.languages.toArray(new String[0]);
                String[] name = tags;
                for (String[] l : local) {
                    if (sameLangs(l, tags)) name = l;
                }
                addModel(out, old, name, tags, e.document.size);
            }
        }
        for (String[] l : local) {
            boolean listed = false;
            for (Model m : out) listed |= sameLangs(m.tags, l);
            if (!listed) addModel(out, old, l, l, new File(dir(), nameOf(l) + ".tzf").length());
        }


        for (boolean changed = true; changed; ) {
            changed = false;
            for (Model m : out) {
                boolean covered = true, worse = false;
                for (String l : m.langs) {
                    final int q = quality(m, l);
                    int best = 0;
                    for (Model o : out) {
                        if (o != m) best = Math.max(best, quality(o, l));
                    }
                    if (best < q || best == 0) {
                        covered = false;
                        break;
                    }
                    worse |= best > q;
                }

                for (Model o : out) {
                    if (worse || o == m || o.langs.length <= m.langs.length) continue;
                    boolean holds = true;
                    for (String l : m.langs) holds &= quality(o, l) >= quality(m, l);
                    if (holds) covered = worse = true;
                }
                if (covered && worse) {
                    out.remove(m);
                    changed = true;
                    break;
                }
            }
        }
        final java.util.LinkedHashSet<String> langs = new java.util.LinkedHashSet<>();
        for (Model m : out) java.util.Collections.addAll(langs, m.langs);
        modelArray = out.toArray(new Model[0]);
        languageArray = langs.toArray(new String[0]);
    }

    private static void addModel(ArrayList<Model> out, Model[] old, String[] nameCodes, String[] tags, long bytes) {
        final String name = nameOf(nameCodes);
        final String[] langs = bases(java.util.Arrays.asList(tags));
        for (Model m : out) {
            if (m.name.equals(name)) return;
        }
        for (Model m : old) {
            if (m.name.equals(name)) {
                if (bytes > 0) m.bytes = bytes;
                m.tags = tags;
                out.add(m);
                return;
            }
        }
        out.add(new Model(name, langs, tags, bytes));
    }


    private static int quality(Model m, String lang) {
        final String[] v = m.variants(lang);
        boolean concrete = false;
        for (String t : v) concrete |= t.indexOf('-') >= 0;
        return v.length * 2 + (concrete ? 1 : 0);
    }


    private static String nameOf(String[] codes) {
        for (String c : codes) {
            if (c.indexOf('-') >= 0) return TextUtils.join("+", codes);
        }
        return TextUtils.join("-", codes);
    }


    private static String[] codesOfName(String name) {
        if (name.indexOf('+') >= 0) return name.split("\\+");
        final String[] parts = name.split("-");
        for (String p : parts) {
            if (!p.matches("[a-z]{2,3}")) return new String[]{name};
        }
        return parts;
    }


    public static String base(String tag) {
        final int i = tag.indexOf('-');
        return (i < 0 ? tag : tag.substring(0, i)).toLowerCase(Locale.ROOT);
    }


    private static String[] bases(java.util.Collection<String> tags) {
        final java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        for (String t : tags) out.add(base(t));
        return out.toArray(new String[0]);
    }


    public static String variant(Model m, String lang) {
        final String[] v = m.variants(lang);
        if (v.length == 0) return lang;
        final String picked = prefs().getString("asr_variant_" + lang, null);
        for (String t : v) {
            if (t.equalsIgnoreCase(picked)) return t;
        }
        return v[0];
    }


    private static String usual(List<String> codes) {
        if (codes.size() < 2 || android.os.Build.VERSION.SDK_INT < 24) return null;
        final String script = android.icu.util.ULocale.addLikelySubtags(new android.icu.util.ULocale(base(codes.get(0)))).getScript();
        if (TextUtils.isEmpty(script)) return null;
        for (String c : codes) {
            final String[] p = c.split("-");
            if (p.length == 2 && p[1].equalsIgnoreCase(script)) return c;
        }
        return null;
    }


    public static void setVariant(String lang, String tag) {
        prefs().edit().putString("asr_variant_" + lang, tag).apply();
    }

    private static boolean sameLangs(String[] a, String[] b) {
        final String[] x = new String[a.length], y = new String[b.length];
        for (int i = 0; i < a.length; i++) x[i] = a[i].toLowerCase(Locale.ROOT);
        for (int i = 0; i < b.length; i++) y[i] = b[i].toLowerCase(Locale.ROOT);
        java.util.Arrays.sort(x);
        java.util.Arrays.sort(y);
        return java.util.Arrays.equals(x, y);
    }

    public interface Ready {

        void done(boolean ok);
    }

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final ExecutorService downloader = Executors.newSingleThreadExecutor();
    private static final ExecutorService vadDownloader = Executors.newSingleThreadExecutor();
    private static final ArrayList<Runnable> listeners = new ArrayList<>();

    private DictationAsr() {}


    private static SharedPreferences prefs() {
        return MessagesController.getGlobalMainSettings();
    }

    public static boolean isAutoDetect() {
        return prefs().getBoolean("asr_auto", true);
    }

    public static void setAutoDetect(boolean on) {
        prefs().edit().putBoolean("asr_auto", on).apply();
    }


    public static boolean isShowDetected() {
        return (org.telegram.messenger.BuildVars.DEBUG_VERSION || org.telegram.messenger.BuildVars.isBetaApp()) && prefs().getBoolean("asr_show_detected", false);
    }

    public static void setShowDetected(boolean on) {
        prefs().edit().putBoolean("asr_show_detected", on).apply();
    }


    public static boolean isSupported() {
        return isAllowed(org.telegram.messenger.UserConfig.selectedAccount) && DictationModels.hasModels();
    }


    public static boolean isAllowed(int account) {
        return org.telegram.messenger.UserConfig.isValidAccount(account)
            && org.telegram.messenger.MessagesController.getInstance(account).speechToTextAllowed();
    }


    public static boolean isUsable() {
        return isSupported() && (anyDownloaded() || DictationModels.canAutoDownload());
    }


    public static final long LOCAL_TRANSCRIPTION_MAX_BYTES = 300L * 1024 * 1024;


    public static boolean fitsLocalTranscription(double durationSeconds) {
        return durationSeconds * 16000 * 4 < LOCAL_TRANSCRIPTION_MAX_BYTES;
    }


    public static boolean isLocalTranscriptionAvailable(int account) {
        return isAllowed(account) && DictationModels.hasModels();
    }


    public static boolean isLocalTranscription(int account) {
        if (!org.telegram.messenger.UserConfig.getInstance(account).isPremium()) return true;
        return prefs().getBoolean("asr_local_premium", false);
    }

    public static void setLocalTranscription(int account, boolean on) {
        if (!org.telegram.messenger.UserConfig.getInstance(account).isPremium()) return;
        prefs().edit().putBoolean("asr_local_premium", on).apply();
    }


    public static boolean isLanguageEnabled(String lang) {
        final String set = prefs().getString("asr_langs", null);
        return set == null ? isLanguageDownloaded(lang) : ("," + set + ",").contains("," + lang + ",");
    }


    public static String singleLanguage() {
        if (isAutoDetect()) return null;
        String one = null;
        for (String l : languages()) {
            if (!isLanguageEnabled(l)) continue;
            if (one != null) return null;
            one = l;
        }
        return one;
    }


    public static void selectLanguage(String lang) {
        prefs().edit().putBoolean("asr_auto", false).putString("asr_langs", lang).apply();
    }

    public static void setLanguageEnabled(String lang, boolean on) {
        final StringBuilder b = new StringBuilder();
        for (String l : languages()) {
            if (l.equals(lang) ? on : isLanguageEnabled(l)) {
                if (b.length() > 0) b.append(',');
                b.append(l);
            }
        }

        final android.content.SharedPreferences.Editor e = prefs().edit().putString("asr_langs", b.toString());
        if (b.length() == 0) e.putBoolean("asr_auto", true);
        e.apply();
    }


    public static void addListener(Runnable r) {
        listeners.add(r);
    }

    public static void removeListener(Runnable r) {
        listeners.remove(r);
    }

    static void notifyChanged() {
        changed();
    }

    private static void changed() {
        AndroidUtilities.runOnUIThread(() -> {
            for (Runnable r : new ArrayList<>(listeners)) r.run();
        });
    }


    public static Model modelOf(String lang) {
        Model best = null;
        for (Model m : models()) {
            if (m.has(lang) && (best == null || quality(m, lang) > quality(best, lang))) best = m;
        }
        return best;
    }

    private static File dir() {
        return new File(ApplicationLoader.applicationContext.getFilesDir(), "tinyasr");
    }

    public static boolean isDownloaded(Model m) {
        return m != null && new File(dir(), m.file()).exists() && new File(dir(), VAD_FILE).exists();
    }

    public static boolean isDownloading(Model m) {
        return m != null && m.downloading;
    }


    public static float progress(Model m) {
        return m == null ? 0 : m.progress;
    }


    public static boolean isLanguageDownloaded(String lang) {
        for (Model m : models()) {
            if (m.has(lang) && isDownloaded(m)) return true;
        }
        return false;
    }


    public static boolean isLanguageDownloading(String lang) {
        for (Model m : models()) {
            if (m.has(lang) && isDownloading(m)) return true;
        }
        return false;
    }

    public static float languageProgress(String lang) {
        float p = 0;
        for (Model m : models()) {
            if (m.has(lang) && isDownloading(m)) p = Math.max(p, m.progress);
        }
        return p;
    }

    public static boolean anyDownloaded() {
        for (Model m : models()) {
            if (isDownloaded(m)) return true;
        }
        return false;
    }


    private static final java.util.concurrent.ConcurrentHashMap<String, long[]> missing = new java.util.concurrent.ConcurrentHashMap<>();

    static void missingStart(String file, long expected) {
        missing.putIfAbsent(file, new long[] {0, expected});
        changed();
    }

    static void missingProgress(String file, long read, long total) {
        final long[] t = missing.get(file);
        if (t == null) return;
        t[0] = read;
        if (total > 0) t[1] = total;
    }

    static void missingEnd(String file) {
        if (missing.remove(file) != null) changed();
    }


    public static boolean missingProgress(long[] out) {
        long read = 0, total = 0;
        for (long[] t : missing.values()) {
            read += t[0];
            total += Math.max(t[0], t[1]);
        }
        out[0] = read;
        out[1] = total;
        return !missing.isEmpty();
    }


    public static void download(Model m) {
        if (m == null || isDownloaded(m)) return;
        prefs().edit().putBoolean("tinyasr_manual_" + m.name, true).apply();
        download(m, false);
    }


    public static boolean isManual(Model m) {
        return m != null && prefs().getBoolean("tinyasr_manual_" + m.name, false);
    }


    public static boolean hasUpdate(Model m) {
        if (m == null || !isDownloaded(m)) return false;
        final ArrayList<TLRPC.TL_transcriptionModel> list = DictationModels.cachedList();
        return DictationModels.hasUpdate(DictationModels.find(list, m.tags), new File(dir(), m.file()))
            || DictationModels.hasUpdate(DictationModels.find(list, DictationModels.VAD), new File(dir(), VAD_FILE));
    }


    public static void update(Model m) {
        if (m == null || !isDownloaded(m)) return;
        download(m, true);
    }


    public static Model updatableModel(String lang) {
        for (Model m : models()) {
            if (m.has(lang) && hasUpdate(m)) return m;
        }
        return null;
    }


    public static void deleteAll() {
        for (Model m : models()) {
            synchronized (m) {
                if (m.handle != 0) {
                    if (m.users > 0) {
                        m.retired.add(m.handle);
                    } else {
                        nativeFree(m.handle);
                    }
                    m.handle = 0;
                }
                m.loadStarted = false;
            }
        }
        final File[] files = dir().listFiles();
        if (files != null) {
            for (File f : files) f.delete();
        }
        DictationLid.delete(ApplicationLoader.applicationContext);
        final SharedPreferences.Editor e = prefs().edit();
        for (String key : prefs().getAll().keySet()) {
            if (key.startsWith("tinyasr_etag_") || key.startsWith("tinyasr_checked_") || key.startsWith("tinyasr_manual_")) e.remove(key);
        }
        e.apply();
        DictationModels.forgetAll();
        rebuildModels();
        Log.d(TAG, "tinyasr: models, VAD and tinylid deleted");
        changed();
    }


    public static final class Route {
        public final Model model;
        public final String langs;
        final List<String> candidates;

        Route(Model model, String langs, List<String> candidates) {
            this.model = model;
            this.langs = langs;
            this.candidates = candidates;
        }

        public String first() {
            final int i = langs.indexOf(',');
            return i < 0 ? langs : langs.substring(0, i);
        }

        @Override
        public String toString() {
            return model.name + ":" + langs;
        }
    }

    private static boolean supported(String lang) {
        return modelOf(lang) != null;
    }


    public static Route route(List<String> candidates) {
        final ArrayList<String> cand = new ArrayList<>();
        if (candidates != null) {
            for (String c : candidates) {
                final String l = Locale.forLanguageTag(c).getLanguage();
                if (!TextUtils.isEmpty(l) && !cand.contains(l)) cand.add(l);
            }
        }
        if (!isAutoDetect()) {
            final ArrayList<String> enabled = new ArrayList<>();
            for (String l : languages()) {
                if (isLanguageEnabled(l)) enabled.add(l);
            }
            if (!enabled.isEmpty()) {
                String first = enabled.get(0);
                for (String c : cand) {
                    if (enabled.contains(c)) {
                        first = c;
                        break;
                    }
                }
                return route(first, enabled, cand);
            }
        }
        for (String c : cand) {
            if (supported(c)) return route(c, cand, cand);
        }
        final Model[] all = models();
        if (all.length == 0) {
            DictationModels.refresh();
            return null;
        }
        Model m = null;
        for (Model d : all) {
            if (isDownloaded(d) && isManual(d)) {
                m = d;
                break;
            }
        }
        for (Model d : all) {
            if (m == null && isDownloaded(d)) m = d;
        }
        if (m == null) m = all[0];
        return new Route(m, TextUtils.join(",", m.langs), cand);
    }


    private static Route route(String first, List<String> others, List<String> candidates) {
        Model m = modelOf(first);
        if (m != null) {
            int best = -1;
            for (Model c : models()) {
                if (!c.has(first)) continue;
                int score = quality(c, first) * 1000 + (isDownloaded(c) ? 1 : 0);
                for (String o : others) {
                    if (!first.equals(o) && c.has(o)) score += 10;
                }
                if (score > best) {
                    best = score;
                    m = c;
                }
            }
        }
        final StringBuilder b = new StringBuilder(first);
        for (String o : others) {
            if (!o.equals(first) && m.has(o)) b.append(',').append(o);
        }
        return new Route(m, b.toString(), candidates);
    }


    private static Model modelFor(String lang, Route base, boolean file, boolean fetch) {
        final List<String> cand = file ? null : base.candidates;
        if (base.model.has(lang) && allowed(lang, base.model, cand)) return base.model;
        final boolean dictation = !file && !fetch;
        final boolean asked = !dictation || cand != null && cand.contains(lang) || !isAutoDetect() && isLanguageEnabled(lang);
        for (Model c : models()) {
            if (c.has(lang) && isDownloaded(c) && (asked || isManual(c)) && allowed(lang, c, cand)) return c;
        }
        final Model m = modelOf(lang);
        if (m == null) return null;
        if (base.candidates != null && base.candidates.contains(lang)) return m;
        return fetch && allowed(lang, m, cand) ? m : null;
    }


    private static boolean allowed(String lang, Model m, List<String> candidates) {
        if (candidates == null || "en".equals(lang) || candidates.contains(lang)) return true;
        if (!isAutoDetect() && isLanguageEnabled(lang)) return true;
        for (String c : candidates) {
            if (!"en".equals(c) && m.has(c)) return false;
        }
        return true;
    }


    public static Route routeFor(String lang, Route base) {
        final Model m = modelFor(lang, base, false, false);
        return m == null ? null : new Route(m, lang, base.candidates);
    }


    public static Route routeForCaptions(String lang, Route base) {
        return routeFor(lang, base, false);
    }


    public static String lidLanguages(String[] lidLangs, Route base) {
        final java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        if (base.candidates != null) out.addAll(base.candidates);
        if (lidLangs != null) {
            for (String l : lidLangs) {
                if (!out.contains(l) && modelFor(l, base, false, false) != null) out.add(l);
            }
        }
        return TextUtils.join(",", out);
    }

    private static Route routeFor(String lang, Route base, boolean file) {
        final Model m = modelFor(lang, base, file, true);
        return m == null ? null : new Route(m, lang, base.candidates);
    }


    public static Route routeAmong(String[] lidLangs, float[] probs, Route base) {
        return routeAmong(lidLangs, probs, base, false);
    }

    private static Route routeAmong(String[] lidLangs, float[] probs, Route base, boolean file) {
        if (lidLangs == null || probs == null || lidLangs.length != probs.length) return null;
        final Model[] all = models();
        if (all.length == 0) return null;
        final Model[] models = new Model[probs.length];
        final float[] mass = new float[all.length];
        for (int i = 0; i < probs.length; i++) {
            if (probs[i] < .1f || (models[i] = modelFor(lidLangs[i], base, file, false)) == null) continue;
            for (int k = 0; k < all.length; k++) {
                if (all[k] == models[i]) mass[k] += probs[i];
            }
        }
        int best = 0;
        for (int k = 1; k < all.length; k++) if (mass[k] > mass[best]) best = k;
        if (mass[best] == 0) return null;
        final Model m = all[best];
        final StringBuilder b = new StringBuilder();
        final Integer[] order = new Integer[probs.length];
        for (int i = 0; i < order.length; i++) order[i] = i;
        java.util.Arrays.sort(order, (x, y) -> Float.compare(probs[y], probs[x]));
        for (int i : order) {
            if (probs[i] < .1f || models[i] != m) continue;
            if (b.length() > 0) b.append(',');
            b.append(lidLangs[i]);
        }
        final String current = base.first();
        if (m.has(current) && !("," + b + ",").contains("," + current + ",")) b.append(',').append(current);
        return new Route(m, b.toString(), base.candidates);
    }


    public static boolean isLoaded(Model m) {
        return m != null && m.handle != 0;
    }


    public static void ensure(Route route) {
        if (route == null) return;
        final Model m = route.model;
        final boolean due = System.currentTimeMillis() - prefs().getLong("tinyasr_checked_" + m.name, 0) > UPDATE_CHECK_PERIOD;
        final boolean have = isDownloaded(m);
        if (have) preload(m);
        if (!have && !DictationModels.canAutoDownload()) return;
        if (!have || due) download(m, false);
    }


    public static void whenReady(Model m, Ready ready) {
        whenReady(m, false, ready);
    }


    public static void whenReady(Model m, boolean force, Ready ready) {
        if (m.handle != 0) {
            ready.done(true);
            return;
        }
        if (!isDownloaded(m) && !force && !DictationModels.canAutoDownload()) {
            ready.done(false);
            return;
        }
        m.waiting.add(ready);
        if (isDownloaded(m)) {
            preload(m);
        } else {
            download(m, false);
        }
    }

    private static void notifyReady(Model m, boolean ok) {
        AndroidUtilities.runOnUIThread(() -> {
            if (ok != (m.handle != 0)) return;
            final ArrayList<Ready> list = new ArrayList<>(m.waiting);
            m.waiting.clear();
            for (Ready r : list) r.done(ok);
        });
    }

    private static void preload(Model m) {
        if (m.loadStarted) return;
        m.loadStarted = true;
        executor.execute(() -> load(m));
    }


    private static void load(Model m) {
        final long t0 = SystemClock.elapsedRealtime();
        final File asr = new File(dir(), m.file()), vad = new File(dir(), VAD_FILE);
        try {
            final long h = nativeLoad(asr.getAbsolutePath(), vad.getAbsolutePath());
            if (h == 0) {
                Log.e(TAG, "tinyasr: " + m.name + " rejected (" + asr.length() + " + " + vad.length() + " bytes)");

                asr.delete();
                DictationModels.forget(asr);
                prefs().edit().remove("tinyasr_checked_" + m.name).apply();
                m.loadStarted = false;
                if (m.handle == 0) notifyReady(m, false);
                changed();
                return;
            }
            final String[] fileTags = nativeLangs(h);
            if (fileTags != null && fileTags.length > 0) m.fileTags = fileTags;
            synchronized (m) {
                final long old = m.handle;
                m.handle = h;
                if (old != 0) {
                    if (m.users > 0) {
                        m.retired.add(old);
                    } else {
                        nativeFree(old);
                    }
                }
            }
            Log.d(TAG, "tinyasr: " + m.name + " loaded in " + (SystemClock.elapsedRealtime() - t0) + " ms");
            notifyReady(m, true);
        } catch (Throwable e) {
            Log.e(TAG, "tinyasr: load failed", e);
            m.loadStarted = false;
            notifyReady(m, false);
        }
    }


    private static void download(Model m, boolean update) {
        if (m.downloading) return;
        m.downloading = true;
        m.progress = 0;
        if (!new File(dir(), VAD_FILE).exists()) missingStart(VAD_FILE, DictationModels.size(DictationModels.VAD) > 0 ? DictationModels.size(DictationModels.VAD) : VAD_BYTES);
        if (!new File(dir(), m.file()).exists()) missingStart(m.file(), m.bytes);
        changed();
        downloader.execute(() -> {
            boolean ok = true, changed = false;
            dir().mkdirs();
            final ArrayList<TLRPC.TL_transcriptionModel> list = DictationModels.list();


            final java.util.concurrent.Future<Integer> vadF = vadDownloader.submit(() -> downloadFile(VAD_FILE, DictationModels.find(list, DictationModels.VAD), null, update));
            final int rm = downloadFile(m.file(), DictationModels.find(list, m.tags), m, update);
            int rv;
            try {
                rv = vadF.get();
            } catch (Exception e) {
                rv = -1;
            }
            for (int r : new int[] {rv, rm}) {
                if (r < 0) ok = false;
                if (r > 0) changed = true;
            }
            m.downloading = false;
            if (ok) prefs().edit().putLong("tinyasr_checked_" + m.name, System.currentTimeMillis()).apply();
            if (isDownloaded(m) && (changed || m.handle == 0)) {
                m.loadStarted = true;
                executor.execute(() -> load(m));
            } else if (!isDownloaded(m)) {
                notifyReady(m, false);
            }
            changed();
        });
    }


    private static int downloadFile(String file, TLRPC.TL_transcriptionModel entry, Model m, boolean update) {
        final File f = new File(dir(), file);
        if (entry == null && !f.exists()) Log.d(TAG, "tinyasr: " + file + " isn't on the server");
        final long[] lastNotify = {0};
        try {
            return DictationModels.download(entry, f, update, (read, total) -> {
                missingProgress(file, read, total);
                if (total <= 0) return;
                if (m != null) m.progress = Math.min(1f, read / (float) total);
                final long now = SystemClock.elapsedRealtime();
                if (now - lastNotify[0] > 100) {
                    lastNotify[0] = now;
                    changed();
                }
            });
        } finally {
            missingEnd(file);
        }
    }

    private static long acquire(Model m) {
        synchronized (m) {
            if (m.handle != 0) m.users++;
            return m.handle;
        }
    }

    private static void release(Model m) {
        synchronized (m) {
            if (--m.users > 0) return;
            for (long h : m.retired) nativeFree(h);
            m.retired.clear();
        }
    }


    public static final class Session {

        public interface Listener {

            void onText(String committed, String partial, boolean join, int openLen);
        }

        private static final int BYTES_PER_MS = DictationAudio.SAMPLE_RATE * 2 / 1000;
        private static final int MAX_PUSH = 320 * BYTES_PER_MS;

        private final DictationAudio audio;
        private final Model model;
        private final String langs;
        private final Listener listener;
        private final StringBuilder committed = new StringBuilder();

        private final ArrayList<Integer> commitTimes = new ArrayList<>();
        private volatile int[] uiTimes;
        private String partial = "";
        private int partialOpen;
        private boolean partialJoin;
        private volatile boolean stopping, cancelled;
        private volatile int readPos = -1;
        private volatile String heardLanguage;
        private Runnable finished;

        public Session(DictationAudio audio, Route route, Listener listener) {
            this.audio = audio;
            this.model = route.model;
            this.langs = route.langs;
            this.listener = listener;
        }

        public void start(int from) {
            new Thread(() -> run(from), "DictationAsr").start();
        }


        public void finish(Runnable done) {
            finished = done;
            stopping = true;
        }

        public void cancel() {
            cancelled = true;
        }


        public int position() {
            return readPos;
        }


        public String heardLanguage() {
            return heardLanguage;
        }


        public int[] committedTimings() {
            return uiTimes;
        }

        private void run(int from) {
            final long m = acquire(model);
            if (m == 0) {
                post(finished);
                return;
            }
            pinToFastCores();
            if (audio.isStopped()) {

                runFile(m, from);
                return;
            }
            final String codes = model.codes(langs);
            final String start = codes.split(",")[0];
            final long s = nativeSessionNew(m, codes, start, beam());
            Log.d(TAG, "tinyasr: session " + model.name + " in " + codes + " (from " + start + "), audio from " + (from / BYTES_PER_MS) + " ms");
            int pos = from;
            long busy = 0;
            final long t0 = SystemClock.elapsedRealtime();
            try {
                while (!cancelled) {
                    final boolean stop = stopping;
                    final int size = audio.size();
                    if (size - pos >= 2) {
                        final int n = Math.min(MAX_PUSH, (size - pos) & ~1);
                        final byte[] pcm = audio.copy(pos, pos + n);
                        final long p0 = SystemClock.elapsedRealtime();
                        handle(nativeSessionPush(s, pcm, 0, pcm.length));
                        busy += SystemClock.elapsedRealtime() - p0;
                        pos += n;
                        readPos = pos;
                        continue;
                    }
                    if (stop) {
                        handle(nativeSessionFinish(s));
                        Log.d(TAG, "tinyasr: finished, " + ((pos - from) / BYTES_PER_MS) + " ms of audio, " + busy + " ms busy, "
                            + (SystemClock.elapsedRealtime() - t0) + " ms in all");
                        break;
                    }
                    Thread.sleep(40);
                }
            } catch (InterruptedException ignore) {
            } finally {
                nativeSessionFree(s);
                release(model);
            }
            post(finished);
        }

        private void runFile(long m, int from) {
            final long t0 = SystemClock.elapsedRealtime();
            final byte[] pcm16 = audio.copy(from, audio.size());
            readPos = from + pcm16.length;
            final float[] pcm = new float[pcm16.length / 2];
            for (int i = 0; i < pcm.length; i++) pcm[i] = (short) ((pcm16[2 * i] & 0xff) | (pcm16[2 * i + 1] << 8)) / 32768f;
            final long f = nativeFileNew(m, pcm, model.codes(langs), beam());
            try {
                if (f == 0) return;
                String piece;
                while (!cancelled && (piece = nativeFileNext(f)) != null) {
                    try {
                        appendWords(committed, new JSONArray(piece), null);
                    } catch (Exception e) {
                        Log.e(TAG, "tinyasr: words " + piece, e);
                    }
                    post(null);
                }
                Log.d(TAG, "tinyasr: file pass in " + langs + ", " + (pcm.length / 16) + " ms of audio in " + (SystemClock.elapsedRealtime() - t0) + " ms");
            } finally {
                if (f != 0) nativeFileFree(f);
                release(model);
                try {
                    while (!stopping && !cancelled) Thread.sleep(10);
                } catch (InterruptedException ignore) {}
                post(finished);
            }
        }

        private void post(Runnable done) {
            final String c = committed.toString(), p = partial;
            final boolean j = partialJoin;
            final int o = partialOpen;
            final int[] tm = new int[commitTimes.size()];
            for (int k = 0; k < tm.length; k++) tm[k] = commitTimes.get(k);
            AndroidUtilities.runOnUIThread(() -> {
                if (cancelled) return;
                uiTimes = tm;
                listener.onText(c, p, j, o);
                if (done != null) done.run();
            });
        }

        private void handle(String json) {
            if (json == null || json.length() <= 2) return;
            boolean changed = false;
            try {
                final JSONArray events = new JSONArray(json);
                for (int i = 0; i < events.length(); i++) {
                    final JSONObject e = events.getJSONObject(i);
                    switch (e.optString("type")) {
                        case "commit":
                            appendWords(committed, e.optJSONArray("words"), commitTimes);
                            changed = true;
                            break;
                        case "partial": {
                            final StringBuilder b = new StringBuilder();
                            partialJoin = firstJoins(e.optJSONArray("open"), e.optJSONArray("tail"));
                            appendWords(b, e.optJSONArray("open"), null);
                            partialOpen = b.length();
                            appendWords(b, e.optJSONArray("tail"), null);
                            partial = b.toString();
                            changed = true;
                            break;
                        }
                        case "language": {
                            final String lang = e.optString("lang");
                            Log.d(TAG, "tinyasr: language → " + lang);
                            if (!TextUtils.isEmpty(lang)) heardLanguage = base(lang);
                            break;
                        }
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "tinyasr: unreadable events (" + (json != null ? json.length() : 0) + " chars)", e);
            }
            if (changed) post(null);
        }
    }


    public static final class Stream {

        public interface Listener {

            void onText(String committed, String partial, boolean join);

            void onEndOfTurn();
        }

        private final Route route;
        private final Model model;
        private final Listener listener;
        private final StringBuilder committed = new StringBuilder();
        private String partial = "";
        private boolean partialJoin;
        private boolean endPending;
        private long session;


        public static Stream open(Route route, Listener listener) {
            final long m = acquire(route.model);
            if (m == 0) return null;
            final Stream s = new Stream(route, listener);
            final String codes = route.model.codes(route.langs);
            s.session = nativeSessionNew(m, codes, codes.split(",")[0], beam());
            if (s.session == 0) {
                release(route.model);
                return null;
            }
            return s;
        }

        private Stream(Route route, Listener listener) {
            this.route = route;
            this.model = route.model;
            this.listener = listener;
        }

        public void push(byte[] pcm, int offset, int length) {
            if (session != 0) handle(nativeSessionPush(session, pcm, offset, length));
        }

        public Route route() {
            return route;
        }


        public void discard() {
            if (session == 0) return;
            nativeSessionFree(session);
            session = 0;
            release(model);
        }


        public void close() {
            if (session == 0) return;
            handle(nativeSessionFinish(session));
            nativeSessionFree(session);
            session = 0;
            release(model);
        }

        private void handle(String json) {
            if (json == null || json.length() <= 2) return;
            boolean changed = false, ended = endPending;
            try {
                final JSONArray events = new JSONArray(json);
                for (int i = 0; i < events.length(); i++) {
                    final JSONObject e = events.getJSONObject(i);
                    switch (e.optString("type")) {
                        case "commit":
                            appendWords(committed, e.optJSONArray("words"), null);
                            changed = true;
                            break;
                        case "partial": {
                            final StringBuilder b = new StringBuilder();
                            partialJoin = firstJoins(e.optJSONArray("open"), e.optJSONArray("tail"));
                            appendWords(b, e.optJSONArray("open"), null);
                            appendWords(b, e.optJSONArray("tail"), null);
                            partial = b.toString();
                            changed = true;
                            break;
                        }
                        case "eou":
                            if (e.optDouble("p") > .5) ended = true;
                            break;
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "tinyasr: unreadable events (" + (json != null ? json.length() : 0) + " chars)", e);
            }
            if (changed) listener.onText(committed.toString(), partial, partialJoin);
            endPending = ended && !partial.isEmpty();
            if (ended && partial.isEmpty() && committed.length() > 0) {
                committed.setLength(0);
                listener.onEndOfTurn();
            }
        }
    }


    public static String concat(String text, String more, boolean join) {
        return text.isEmpty() ? more : more.isEmpty() ? text : join ? text + more : text + " " + more;
    }


    private static boolean firstJoins(JSONArray a, JSONArray b) {
        final JSONArray w = a != null && a.length() > 0 ? a : b;
        final JSONObject first = w != null ? w.optJSONObject(0) : null;
        return first != null && first.optBoolean("join");
    }


    private static void appendWords(StringBuilder out, JSONArray words, ArrayList<Integer> timings) {
        if (words == null) return;
        for (int i = 0; i < words.length(); i++) {
            final JSONObject w = words.optJSONObject(i);
            final String text = w != null ? w.optString("text") : "";
            if (text.isEmpty()) continue;
            if (out.length() > 0 && !w.optBoolean("join")) out.append(' ');
            if (timings != null) {
                timings.add(out.length());
                timings.add(out.length() + text.length());
                timings.add(Math.round((float) w.optDouble("start") * 1000));
                timings.add(Math.round((float) w.optDouble("end") * 1000));
            }
            out.append(text);
        }
    }


    public interface FileListener {

        void onText(String text, int[] words, boolean done);


        default void onModelMissing() {
            onText(null, null, true);
        }


        default void onUnknownLanguage() {
            onText(null, null, true);
        }
    }


    public static boolean needsManualDownload(Model m) {
        return m != null && m.handle == 0 && !isDownloaded(m) && !DictationModels.canAutoDownload();
    }


    private static float[] decodeSafely(String path) {
        try {
            return nativeDecode(path);
        } catch (Throwable e) {
            Log.e(TAG, "tinyasr: decode failed", e);
            return null;
        }
    }

    public static Runnable transcribeFile(String path, Route route, FileListener listener) {
        final boolean[] cancelled = {false};
        DictationLid.ensureForFile(ApplicationLoader.applicationContext);
        new Thread(() -> {
            final float[] pcm = decodeSafely(path);
            if (pcm == null) {
                Log.d(TAG, "tinyasr: can't decode " + path);
                AndroidUtilities.runOnUIThread(() -> {
                    if (!cancelled[0]) listener.onText(null, null, true);
                });
                return;
            }
            final Route r = !cancelled[0] ? detectRoute(pcm, route) : route;
            AndroidUtilities.runOnUIThread(() -> {
                if (cancelled[0]) return;
                if (r == null) {
                    listener.onUnknownLanguage();
                    return;
                }
                whenReady(r.model, ok -> {
                    if (cancelled[0]) return;
                    if (!ok) {
                        if (needsManualDownload(r.model)) listener.onModelMissing();
                        else listener.onText(null, null, true);
                        return;
                    }
                    new Thread(() -> {
                        try {
                            transcribe(pcm, r, listener, cancelled);
                        } catch (Throwable e) {
                            Log.e(TAG, "tinyasr: transcription failed", e);
                            AndroidUtilities.runOnUIThread(() -> {
                                if (!cancelled[0]) listener.onText(null, null, true);
                            });
                        }
                    }, "DictationAsrFile").start();
                });
            });
        }, "DictationAsrFile").start();
        return () -> cancelled[0] = true;
    }


    public static Route detectRoute(float[] pcm) {
        DictationLid.ensureForFile(ApplicationLoader.applicationContext);
        final Route base = route(null);
        if (base == null || pcm == null || pcm.length == 0) return null;
        final Route r = detectRoute(pcm, base);
        return r == base ? null : r;
    }


    public static Runnable transcribe(float[] pcm, Route route, FileListener listener) {
        final boolean[] cancelled = {false};
        whenReady(route.model, true, ok -> {
            if (cancelled[0]) return;
            if (!ok) {
                listener.onText(null, null, true);
                return;
            }
            new Thread(() -> {
                try {
                    transcribe(pcm, route, listener, cancelled);
                } catch (Throwable e) {
                    Log.e(TAG, "tinyasr: transcription failed", e);
                    AndroidUtilities.runOnUIThread(() -> {
                        if (!cancelled[0]) listener.onText(null, null, true);
                    });
                }
            }, "DictationAsrFile").start();
        });
        return () -> cancelled[0] = true;
    }

    private static final int LID_FILE_SECONDS = 90;
    private static final long LID_WAIT_MS = 30000;


    private static Route detectRoute(float[] pcm, Route fallback) {
        final int n = Math.min(pcm.length, LID_FILE_SECONDS * 16000);
        final byte[] pcm16 = new byte[n * 2];
        for (int i = 0; i < n; i++) {
            final int v = Math.max(-32768, Math.min(32767, Math.round(pcm[i] * 32768f)));
            pcm16[i * 2] = (byte) v;
            pcm16[i * 2 + 1] = (byte) (v >> 8);
        }
        final int[] speechMs = {0};
        final long t0 = SystemClock.elapsedRealtime();
        DictationLid.awaitLoad(LID_WAIT_MS);
        final float[] probs = DictationLid.predictNow(pcm16, 500, speechMs);
        final DictationLid.Verdict v = DictationLid.verdict(probs, .6f);
        Route r = null;
        if (v != null && v.sure) {
            r = routeFor(v.lang, fallback, true);
        } else if (v != null && !("other".equals(v.lang) && v.p >= .6f)) {
            r = routeAmong(DictationLid.languages(), probs, fallback, true);
        }
        if (r == null && (v == null || "nospeech".equals(v.lang))) r = fallback;
        Log.d(TAG, "tinylid: file, " + speechMs[0] + " ms speech in " + (SystemClock.elapsedRealtime() - t0) + " ms: " + v
            + " → " + (r != null ? r : "unknown language"));
        return r;
    }

    private static void transcribe(float[] pcm, Route route, FileListener listener, boolean[] cancelled) {
        pinToFastCores();
        final Model model = route.model;
        final long m = acquire(model);
        final long t0 = SystemClock.elapsedRealtime();
        final long f = m == 0 ? 0 : nativeFileNew(m, pcm, model.codes(route.langs), beam());
        if (f == 0) {
            if (m != 0) release(model);
            Log.d(TAG, "tinyasr: can't transcribe");
            AndroidUtilities.runOnUIThread(() -> {
                if (!cancelled[0]) listener.onText(null, null, true);
            });
            return;
        }
        final StringBuilder text = new StringBuilder();
        final ArrayList<Integer> timings = new ArrayList<>();
        try {
            String piece;
            while (!cancelled[0] && (piece = nativeFileNext(f)) != null) {
                try {
                    appendWords(text, new JSONArray(piece), timings);
                } catch (Exception e) {
                    Log.e(TAG, "tinyasr: words " + piece, e);
                }
                post(listener, cancelled, text.toString(), timings, false);
            }
            Log.d(TAG, "tinyasr: file " + route + " in " + nativeFileLang(f) + ", " + text.length() + " chars in " + (SystemClock.elapsedRealtime() - t0) + " ms");
        } finally {
            nativeFileFree(f);
            release(model);
        }
        post(listener, cancelled, text.toString(), timings, true);
    }

    private static void post(FileListener listener, boolean[] cancelled, String text, ArrayList<Integer> timings, boolean done) {
        final int[] words = new int[timings.size()];
        for (int i = 0; i < words.length; i++) words[i] = timings.get(i);
        AndroidUtilities.runOnUIThread(() -> {
            if (!cancelled[0]) listener.onText(text, words, done);
        });
    }


    static int beam() {
        return SharedConfig.getDevicePerformanceClass() == SharedConfig.PERFORMANCE_CLASS_LOW ? 2 : 4;
    }

    private static int version;


    public static int version() {
        if (version == 0) {
            try {
                version = nativeVersion();
            } catch (Throwable e) {
                version = 1;
            }
        }
        return version;
    }


    static void pinToFastCores() {
        try {
            nativePinFast();
        } catch (Throwable ignore) {}
    }

    private static native void nativePinFast();
    private static native long nativeLoad(String asrPath, String vadPath);
    private static native void nativeFree(long models);
    private static native int nativeVersion();

    private static native String[] nativeLangs(long models);
    private static native long nativeSessionNew(long models, String langs, String startLang, int beam);
    private static native String nativeSessionPush(long session, byte[] pcm, int offset, int length);
    private static native String nativeSessionFinish(long session);
    private static native void nativeSessionFree(long session);
    private static native float[] nativeDecode(String oggPath);
    private static native long nativeFileNew(long models, float[] pcm, String langs, int beam);
    private static native String nativeFileNext(long file);
    private static native String nativeFileLang(long file);
    private static native void nativeFileFree(long file);
}
