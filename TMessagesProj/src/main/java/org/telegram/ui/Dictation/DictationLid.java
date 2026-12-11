

package org.telegram.ui.Dictation;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class DictationLid {

    private static final String FILE_NAME = "tinylid.bin";
    private static final long MODEL_BYTES = 4_400_000L;
    private static final long UPDATE_CHECK_PERIOD = 60 * 60 * 1000L;
    private static final int MAX_SPEECH_BYTES = 30_000 * 32;

    public interface Result {

        void done(float[] probs, long ms, int speechMs);
    }

    private static final ExecutorService executor = Executors.newSingleThreadExecutor(r -> new Thread(r, "DictationLid"));
    private static final ExecutorService downloader = Executors.newSingleThreadExecutor();
    private static volatile long model;
    private static volatile String[] languages;
    private static boolean loadStarted;
    private static volatile boolean downloading, loading;
    private static volatile boolean updating;
    private static final Object loadLock = new Object();

    private DictationLid() {}

    private static File file(Context context) {
        return new File(context.getFilesDir(), FILE_NAME);
    }


    public static void ensureForAsr(Context context) {
        if (DictationAsr.isAutoDetect()) ensure(context);
    }


    public static void ensureForFile(Context context) {
        ensure(context);
    }


    public static void ensureManual(Context context) {
        if (context == null) return;
        ensure(context, true, true);
    }


    public static void ensureOnStartup(Context context) {
        if (context == null || !DictationAsr.anyManualDownloaded()) return;
        ensure(context, true, false);
    }

    private static void ensure(Context context) {
        ensure(context, DictationAsr.anyManualDownloaded(), true);
    }

    private static void ensure(Context context, boolean force, boolean preload) {
        final Context app = context.getApplicationContext();
        final File f = file(app);
        final SharedPreferences prefs = MessagesController.getGlobalMainSettings();
        final boolean due = System.currentTimeMillis() - prefs.getLong("tinylid_checked", 0) > UPDATE_CHECK_PERIOD;
        if (preload && f.exists()) preload(app);
        if (!f.exists() && !force && !DictationModels.canAutoDownload()) return;


        final boolean updated = DictationModels.hasUpdate(DictationModels.find(DictationModels.cachedList(), DictationModels.LID), f);
        if (!f.exists() || due || updated) download(app, updated && org.telegram.messenger.ApplicationLoader.isNetworkOnline());
    }


    public static void preload(Context context) {
        if (loadStarted) return;
        final File f = file(context.getApplicationContext());
        if (!f.exists()) return;
        loadStarted = true;
        loading = true;
        executor.execute(() -> load(f));
    }


    private static void load(File f) {
        final long t0 = SystemClock.elapsedRealtime();
        try (InputStream in = new FileInputStream(f)) {
            final byte[] bytes = new byte[(int) f.length()];
            int o = 0, n;
            while (o < bytes.length && (n = in.read(bytes, o, bytes.length - o)) > 0) o += n;
            final long m = nativeLoad(bytes);
            if (m == 0) {
                FileLog.e("Dictation: tinylid: model rejected (" + f.length() + " bytes)");
                return;
            }
            final long old = model;
            languages = nativeLanguages(m);
            model = m;
            if (old != 0) nativeFree(old);
            FileLog.d("Dictation: tinylid: loaded " + languages.length + " classes in " + (SystemClock.elapsedRealtime() - t0) + " ms");
        } catch (Throwable e) {
            FileLog.e("Dictation: tinylid: load failed", e);
        } finally {
            loading = false;
            loaded();
        }
    }

    private static void loaded() {
        synchronized (loadLock) {
            loadLock.notifyAll();
        }
    }


    public static boolean awaitLoad(long timeoutMs) {
        final long end = SystemClock.elapsedRealtime() + timeoutMs;
        synchronized (loadLock) {
            long left;
            while ((model == 0 || updating) && (downloading || loading) && (left = end - SystemClock.elapsedRealtime()) > 0) {
                try {
                    loadLock.wait(left);
                } catch (InterruptedException e) {
                    break;
                }
            }
        }
        return model != 0;
    }


    private static void download(Context app, boolean known) {
        if (downloading) return;
        downloading = true;
        updating = known;
        final File f = file(app);
        if (!f.exists()) DictationAsr.missingStart(FILE_NAME, Math.max(DictationModels.size(DictationModels.LID), MODEL_BYTES));
        downloader.execute(() -> {
            final SharedPreferences prefs = MessagesController.getGlobalMainSettings();
            final long[] lastNotify = {0};
            boolean reloading = false;
            try {
                final TLRPC.TL_transcriptionModel entry = DictationModels.find(DictationModels.fresh(), DictationModels.LID);
                if (entry == null && !f.exists()) FileLog.d("Dictation: tinylid: not on the server");
                if (DictationModels.hasUpdate(entry, f)) FileLog.d("Dictation: tinylid: a newer model on the server, updating");
                final int r = DictationModels.download(entry, f, true, (read, total) -> {
                    DictationAsr.missingProgress(FILE_NAME, read, total);
                    final long now = SystemClock.elapsedRealtime();
                    if (now - lastNotify[0] > 100) {
                        lastNotify[0] = now;
                        DictationAsr.notifyChanged();
                    }
                });
                if (r >= 0) prefs.edit().putLong("tinylid_checked", System.currentTimeMillis()).apply();
                if (r > 0) {
                    loadStarted = true;
                    loading = true;
                    reloading = true;
                    executor.execute(() -> {
                        load(f);
                        updating = false;
                        loaded();
                    });
                }
            } catch (Throwable e) {
                FileLog.e("Dictation: tinylid: download failed", e);
            } finally {
                if (!reloading) updating = false;
                downloading = false;
                loaded();
                DictationAsr.missingEnd(FILE_NAME);
            }
        });
    }


    static void delete(Context context) {
        final File f = file(context.getApplicationContext());
        f.delete();
        DictationModels.forget(f);
        MessagesController.getGlobalMainSettings().edit().remove("tinylid_etag").remove("tinylid_checked").remove("tinylid_lang").apply();
        loadStarted = false;
        executor.execute(() -> {
            final long m = model;
            model = 0;
            if (m != 0) nativeFree(m);
        });
    }

    public static boolean isReady() {
        return model != 0;
    }

    public static String[] languages() {
        return languages;
    }


    public static void predict(byte[] pcm, int minSpeechMs, Result result) {
        predict(pcm, minSpeechMs, null, result);
    }


    public static void predict(byte[] pcm, int minSpeechMs, String allowed, Result result) {
        if (model == 0) return;
        executor.execute(() -> {
            final long m = model;
            if (m == 0) return;
            final long t0 = SystemClock.elapsedRealtime();
            final byte[] speech = speechOnly(pcm);
            final int len = Math.min(speech.length, MAX_SPEECH_BYTES);
            final int speechMs = len / 32;
            if (speechMs < minSpeechMs) {
                AndroidUtilities.runOnUIThread(() -> result.done(null, 0, speechMs));
                return;
            }
            final float[] probs = new float[languages.length];
            final boolean ok = nativePredict(m, speech, 0, len, false, probs);
            if (ok && allowed != null && !allowed.isEmpty()) nativeRestrict(m, probs, allowed);
            final long ms = SystemClock.elapsedRealtime() - t0;
            AndroidUtilities.runOnUIThread(() -> result.done(ok ? probs : null, ms, speechMs));
        });
    }


    public static float[] predictNow(byte[] pcm, int minSpeechMs, int[] speechMsOut) {
        if (model == 0) return null;
        final Future<float[]> f = executor.submit(() -> {
            final byte[] speech = speechOnly(pcm);
            final int len = Math.min(speech.length, MAX_SPEECH_BYTES);
            speechMsOut[0] = len / 32;
            final long m = model;
            if (speechMsOut[0] < minSpeechMs || m == 0) return null;
            final float[] probs = new float[languages.length];
            return nativePredict(m, speech, 0, len, false, probs) ? probs : null;
        });
        try {
            return f.get();
        } catch (Exception e) {
            return null;
        }
    }


    public static final class Verdict {
        public final String lang;
        public final float p;
        public final boolean sure;

        Verdict(String lang, float p, boolean sure) {
            this.lang = lang;
            this.p = p;
            this.sure = sure;
        }

        @Override
        public String toString() {
            return lang + String.format(Locale.US, " %.2f", p) + (sure ? " sure" : "");
        }
    }


    public static final int[] STEPS = {1000, 2000, 5000, 10000, 20000};


    public static int nextStep(int speechMs) {
        for (int i = 0; i < STEPS.length; i++) {
            if (STEPS[i] > speechMs) return i;
        }
        return -1;
    }


    public static final float SWITCH_CONFIRMED = .8f;


    public static float minConfidence(int speechMs) {
        if (speechMs < 1000) return 2;
        if (speechMs < 2000) return .85f;
        if (speechMs < 5000) return .75f;
        if (speechMs < 10000) return .6f;
        return .5f;
    }


    public static Verdict verdict(float[] probs, float minP) {
        final String[] langs = languages;
        if (probs == null || langs == null || langs.length != probs.length) return null;
        int top = 0;
        for (int i = 1; i < probs.length; i++) if (probs[i] > probs[top]) top = i;
        final String lang = langs[top];
        final boolean speech = !"other".equals(lang) && !"nospeech".equals(lang);
        return new Verdict(lang, probs[top], speech && probs[top] >= minP);
    }


    public static String lastLanguage() {
        return MessagesController.getGlobalMainSettings().getString("tinylid_lang", null);
    }


    public static void forgetLanguage() {
        MessagesController.getGlobalMainSettings().edit().remove("tinylid_lang").apply();
    }

    public static void saveLanguage(String lang) {
        if (lang != null && !lang.equals(lastLanguage())) {
            MessagesController.getGlobalMainSettings().edit().putString("tinylid_lang", lang).apply();
        }
    }


    public static void measureSpeech(byte[] pcm, Utilities.Callback<Integer> result) {
        executor.execute(() -> {
            final int ms = Math.min(speechOnly(pcm).length, MAX_SPEECH_BYTES) / 32;
            AndroidUtilities.runOnUIThread(() -> result.run(ms));
        });
    }


    static byte[] speechOnly(byte[] pcm) {
        final int hop = 480 * 2;
        final int nf = pcm.length / hop;
        if (nf == 0) return new byte[0];
        final float[] db = new float[nf];
        for (int f = 0; f < nf; f++) {
            double e = 0;
            for (int i = f * hop; i < (f + 1) * hop; i += 2) {
                final float v = (short) ((pcm[i] & 0xFF) | (pcm[i + 1] << 8)) / 32768f;
                e += v * v;
            }
            db[f] = (float) (10 * Math.log10(e / 480 + 1e-12));
        }
        final float[] sorted = db.clone();
        java.util.Arrays.sort(sorted);
        final float thr = Math.max(sorted[(int) (nf * .1f)] + 12, -55);
        final int pad = Math.round(.2f / .03f);
        final boolean[] keep = new boolean[nf];
        int kept = 0;
        for (int f = 0; f < nf; f++) {
            if (db[f] <= thr) continue;
            for (int g = Math.max(0, f - pad); g <= Math.min(nf - 1, f + pad); g++) keep[g] = true;
        }
        for (boolean k : keep) if (k) kept++;
        final byte[] out = new byte[kept * hop];
        int o = 0;
        for (int f = 0; f < nf; f++) {
            if (!keep[f]) continue;
            System.arraycopy(pcm, f * hop, out, o, hop);
            o += hop;
        }
        return out;
    }

    private static native long nativeLoad(byte[] model);
    private static native void nativeFree(long model);
    private static native String[] nativeLanguages(long model);
    private static native boolean nativePredict(long model, byte[] pcm, int offset, int length, boolean exact, float[] probs);
    private static native boolean nativeRestrict(long model, float[] probs, String langs);
}
