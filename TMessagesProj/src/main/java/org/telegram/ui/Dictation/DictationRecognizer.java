

package org.telegram.ui.Dictation;

import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.util.ArrayList;
import java.util.Locale;

public class DictationRecognizer {

    private static final String TAG = "Dictation";

    public interface Listener {

        void onLevel(float level);

        void onText(String full);

        default void onText(String full, int stable) {
            onText(full);
        }

        default void onLanguage(String lang) {}

        default void onDetected(String[] langs, float[] probs, int speechMs) {}

        void onStopped(String full, String error);
    }

    private final Context context;
    private final int currentAccount;
    private final long dialogId;
    private final Listener listener;
    private final boolean simulated;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final DictationTranscript transcript = new DictationTranscript();

    private boolean stopRequested;
    private boolean finished;
    private int sessionSeq;

    private ArrayList<String> candidates = new ArrayList<>();


    private DictationAudio audio;


    private DictationAsr.Route route;
    private boolean asrRoute;
    private DictationAsr.Session asr;
    private String asrText = "";
    private int asrEpoch;
    private boolean asrLid;
    private boolean asrLidBusy, asrLidConfirmed, asrLidFinal;
    private int asrLidLastSize, asrLidStep;


    public DictationRecognizer(Context context, int currentAccount, long dialogId, boolean simulated, Listener listener) {
        this.context = context.getApplicationContext();
        this.currentAccount = currentAccount;
        this.dialogId = dialogId;
        this.simulated = simulated;
        this.listener = listener;
        transcript.setLog(m -> Log.d(TAG, m));
    }

    public boolean isSimulated() {
        return simulated;
    }


    private DictationAudio externalAudio;

    public void useExternalAudio(DictationAudio source) {
        externalAudio = source;
    }


    public int feedPosition() {
        final DictationAsr.Session a = asr;
        return a != null ? a.position() : -1;
    }


    public void prepareCapture() {
        if (simulated || audio != null || finished) return;
        if (externalAudio != null) {
            audio = externalAudio;
            audio.setLevelListener(level -> handler.post(() -> {
                if (!finished) listener.onLevel(level);
            }));

            route = DictationAsr.route(DictationLanguages.collect(context, currentAccount, dialogId));
            return;
        }
        route = DictationAsr.route(DictationLanguages.collect(context, currentAccount, dialogId));
        if (route != null) {
            audio = new DictationAudio();
            if (!audio.start(level -> handler.post(() -> {
                if (!finished) listener.onLevel(level);
            }))) {
                Log.d(TAG, "own audio capture unavailable");
                audio = null;
            }
        }
    }

    public void start() {
        Log.d(TAG, "start " + (simulated ? "SIMULATED" : "real") + " sdk=" + Build.VERSION.SDK_INT + " locale=" + Locale.getDefault()
            + (audio != null ? " (captured " + (audio.size() / (DictationAudio.SAMPLE_RATE * 2 / 1000)) + " ms already)" : ""));
        if (simulated) {
            startSimulation();
        } else {
            if (audio == null) prepareCapture();
            candidates = DictationLanguages.collect(context, currentAccount, dialogId);
            if (route == null) {
                finish("speech recognition unavailable");
                return;
            }
            if (audio == null) {
                finish("microphone error");
                return;
            }
            asrRoute = true;
            startAsr();
        }
    }


    public void stop() {
        if (finished) return;
        stopRequested = true;
        Log.d(TAG, "stop requested (session " + sessionSeq + ")");
        if (simulated) {
            simStop();
            return;
        }
        if (asrRoute) {
            stopAsr();
            return;
        }
        finish(null);
    }

    public void cancel() {
        finished = true;
        handler.removeCallbacksAndMessages(null);
        if (asr != null) asr.cancel();
        closeAudio();
    }

    private void finish(String error) {
        if (finished) return;
        finished = true;
        handler.removeCallbacksAndMessages(null);
        if (asr != null) asr.cancel();
        closeAudio();
        final String text = asrRoute ? asrText : transcript.text();
        Log.d(TAG, "finish error=" + error + " sessions=" + sessionSeq + " chars=" + text.length());
        listener.onStopped(text, error);
    }

    private void emit() {
        listener.onText(transcript.text());
    }


    private void startAsr() {
        asrLid = DictationAsr.isAutoDetect();
        if (asrLid) {
            DictationLid.ensureForAsr(context);
            final String last = DictationLid.lastLanguage();
            final DictationAsr.Route saved = last != null ? DictationAsr.routeFor(last, route) : null;
            if (saved != null) route = saved;
            handler.postDelayed(asrLidTick, LID_PERIOD);
        } else {
            shownLanguage(route.first());
        }
        Log.d(TAG, "tinyasr route: " + route + " (candidates " + candidates + ", last sure " + DictationLid.lastLanguage() + ")");
        runAsr(route);
    }


    private void runAsr(DictationAsr.Route r) {
        final int epoch = ++asrEpoch;
        route = r;
        DictationAsr.whenReady(r.model, ok -> {
            if (finished || epoch != asrEpoch) return;
            if (!ok) {
                finish("speech model download failed");
                return;
            }
            if (asr != null) asr.cancel();
            asr = new DictationAsr.Session(audio, r, (committed, partial, join, openLen) -> {
                if (finished || epoch != asrEpoch) return;
                asrText = DictationAsr.concat(committed, partial, join);
                if (!asrText.trim().isEmpty()) {
                    final String heard = asr != null ? asr.heardLanguage() : null;
                    shownLanguage(heard != null ? heard : r.first());
                }

                final int stable = openLen <= 0 ? committed.length() : DictationAsr.concat(committed, partial.substring(0, openLen), join).length();
                if (!stopRequested) listener.onText(asrText, stable);
            });
            asr.start(0);
            if (stopRequested) finishAsr();
        });
    }


    public void setLanguage(String lang) {
        if (finished || !asrRoute || audio == null) return;
        final DictationAsr.Model m = DictationAsr.modelOf(lang);
        if (m == null) return;
        asrLid = false;
        handler.removeCallbacks(asrLidTick);
        shownLanguage(lang);
        runAsr(new DictationAsr.Route(m, lang, candidates));
    }

    private String shownLanguage;


    private void shownLanguage(String lang) {
        if (lang == null || DictationLanguages.sameLanguage(lang, shownLanguage)) return;
        shownLanguage = lang;
        listener.onLanguage(lang);
    }

    private void stopAsr() {
        if (asrLid && !asrLidConfirmed && !asrLidFinal && DictationLid.isReady() && audio != null) {

            asrLidFinal = true;
            final int epoch = asrEpoch;
            audio.stop();
            DictationLid.predict(audio.copy(0, audio.size()), 500, asrLidLanguages(), (probs, ms, speechMs) -> {
                if (finished || epoch != asrEpoch) return;
                detected(probs, speechMs);
                final float minP = Math.min(.6f, DictationLid.minConfidence(speechMs));
                final DictationLid.Verdict v = DictationLid.verdict(probs, minP);
                DictationAsr.Route r = null;
                if (v != null && v.sure) {
                    r = DictationAsr.routeFor(v.lang, route);
                    if (r != null) {
                        DictationLid.saveLanguage(v.lang);
                        shownLanguage(v.lang);
                    }
                } else if (v != null) {
                    r = DictationAsr.routeAmong(DictationLid.languages(), probs, route);
                    if (r != null) shownLanguage(r.first());
                }
                Log.d(TAG, "tinyasr stop: tinylid " + speechMs + " ms speech in " + ms + " ms: " + v + " → " + (r != null ? r : "-"));
                if (r != null && !(r.model == route.model && r.langs.equals(route.langs))) {
                    runAsr(r);
                } else {
                    finishAsr();
                }
            });
            return;
        }
        finishAsr();
    }

    private void finishAsr() {
        if (asr == null) {

            if (audio != null) audio.stop();
            return;
        }
        asr.finish(() -> finish(null));
    }


    private static final int[] ASR_LID_STEPS = {1000, 2000, 5000, 10000};
    private static final int ASR_LID_PAUSE_GROWTH_MS = 100;
    private int asrLidPrevSpeechMs, asrLidAnsweredMs;

    private final Runnable asrLidTick = new Runnable() {
        @Override
        public void run() {
            if (finished || stopRequested) return;
            handler.postDelayed(this, LID_PERIOD);
            if (asrLidBusy || !DictationLid.isReady()) return;
            final int size = audio.size();
            if (size - asrLidLastSize < LID_MIN_NEW_BYTES) return;
            asrLidLastSize = size;
            asrLidBusy = true;
            final byte[] pcm = audio.copy(0, size);
            DictationLid.measureSpeech(pcm, speechMs -> {
                if (finished || stopRequested) {
                    asrLidBusy = false;
                    return;
                }
                final boolean step = asrLidStep >= 0 && asrLidStep < ASR_LID_STEPS.length && speechMs >= ASR_LID_STEPS[asrLidStep];
                final boolean pause = speechMs >= ASR_LID_STEPS[0] && speechMs - asrLidPrevSpeechMs < ASR_LID_PAUSE_GROWTH_MS
                    && speechMs - asrLidAnsweredMs >= ASR_LID_PAUSE_GROWTH_MS;
                asrLidPrevSpeechMs = speechMs;
                if (!step && !pause) {
                    asrLidBusy = false;
                    return;
                }
                DictationLid.predict(pcm, 0, asrLidLanguages(), (probs, ms, heardMs) -> {
                    asrLidBusy = false;
                    if (probs == null) return;
                    asrLidAnsweredMs = heardMs;
                    asrLidStep = nextAsrLidStep(heardMs);
                    Log.d(TAG, "tinyasr: tinylid " + (pause && !step ? "after a pause" : "at a step"));
                    onAsrLid(probs, ms, heardMs);
                });
            });
        }
    };


    private String asrLidLanguages() {
        return DictationAsr.lidLanguages(DictationLid.languages(), route);
    }

    private static int nextAsrLidStep(int speechMs) {
        for (int i = 0; i < ASR_LID_STEPS.length; i++) {
            if (ASR_LID_STEPS[i] > speechMs) return i;
        }
        return ASR_LID_STEPS.length;
    }

    private void detected(float[] probs, int speechMs) {
        if (probs != null && DictationAsr.isShowDetected()) listener.onDetected(DictationLid.languages(), probs, speechMs);
    }

    private void onAsrLid(float[] probs, long ms, int speechMs) {
        if (finished || stopRequested) return;
        detected(probs, speechMs);
        final DictationLid.Verdict v = DictationLid.verdict(probs, DictationLid.minConfidence(speechMs));
        Log.d(TAG, "tinyasr: tinylid " + speechMs + " ms speech in " + ms + " ms: " + v + " (route " + route + ")");
        if (v == null || !v.sure) return;
        final DictationAsr.Route r = DictationAsr.routeFor(v.lang, route);
        if (r == null) return;
        if (r.model == route.model && r.langs.equals(route.langs)) {
            asrLidConfirmed = true;
            DictationLid.saveLanguage(v.lang);
            shownLanguage(v.lang);
            return;
        }
        if (asrLidConfirmed && v.p < DictationLid.SWITCH_CONFIRMED) return;
        asrLidConfirmed = true;
        DictationLid.saveLanguage(v.lang);
        shownLanguage(v.lang);
        Log.d(TAG, "tinyasr: switching to " + r);
        runAsr(r);
    }


    private void handlePartial(int id, String text) {
        if (finished) return;


        if (transcript.onPartial(id, text) && !stopRequested) emit();
    }

    private void handleFinal(int id, String text) {
        if (finished) return;
        final boolean current = transcript.isOpen(id);
        Log.d(TAG, "session " + id + " final " + DictationTranscript.clip(text) + (current ? "" : " (stale)"));
        if (!current) return;
        if (transcript.onFinal(id, text)) emit();
        if (stopRequested) finish(null);
    }


    private void handleNoMatch(int id) {
        if (finished) return;
        final boolean current = transcript.isOpen(id) || id == sessionSeq;
        Log.d(TAG, "session " + id + " no match" + (current ? "" : " (stale, ignored)"));
        if (!current) return;
        transcript.endSession(id, "no match");
        emit();
        if (stopRequested) finish(null);
    }


    private static final long LID_PERIOD = 700;
    private static final int LID_MIN_NEW_BYTES = DictationAudio.SAMPLE_RATE * 2 / 2;

    private void closeAudio() {
        if (audio != null) {
            audio.stop();
            audio = null;
        }
    }


    private static final String[][] SCRIPT = {
        {"hey guys how are you", "Hey guys, how are you?"},
        {"what do you think about this new feature | I recorded it this morning on my way to the office", "!I recorded it this morning on my way to the office."},
        {"~", ""},
        {"I think dictation looks really nice now and the text keeps every word even when I pause for a while", "I think dictation looks really nice now, and the text keeps every word even when I pause for a while."},
        {"let's test it a bit more | then ship it to everyone this week if nobody finds a problem", "!Then ship it to everyone this week if nobody finds a problem."},
    };

    private int simSession;
    private long simTalkUntil;
    private final Runnable simLevel = new Runnable() {
        @Override
        public void run() {
            if (finished) return;
            final long now = SystemClock.elapsedRealtime();
            final long t = now - simStart;
            float level = 0.04f + 0.03f * (float) Math.sin(t / 90.0);
            if (now < simTalkUntil) {

                level = 0.45f + 0.28f * (float) Math.sin(t / 61.0) * (float) Math.sin(t / 173.0 + 1.3) + 0.12f * (float) Math.random();
            }
            listener.onLevel(Math.max(0f, Math.min(1f, level)));
            handler.postDelayed(this, 50);
        }
    };
    private long simStart;
    private long simClock;

    private void at(long delay, Runnable r) {
        simClock += delay;
        handler.postAtTime(() -> {
            if (!finished) r.run();
        }, SystemClock.uptimeMillis() + simClock);
    }

    private void startSimulation() {
        simStart = SystemClock.elapsedRealtime();
        simClock = 0;
        handler.post(simLevel);
        at(500, () -> {});
        for (int s = 0; s < SCRIPT.length; s++) {
            final int id = s + 1;
            final String body = SCRIPT[s][0];
            final String fin = SCRIPT[s][1];
            at(s == 0 ? 0 : 140, () -> {
                sessionSeq = id;
                transcript.beginSession(id);
                Log.d(TAG, "session " + id + " start (simulated)");
            });
            if (s == 2) {

                at(60, () -> handleFinal(2, "I recorded it this morning on my way to the office."));
            }
            if (body.equals("~")) {
                at(5000, () -> handleNoMatch(id));
                continue;
            }
            for (String phrase : body.split(" \\| ")) {
                final String[] w = phrase.split(" ");
                final StringBuilder sb = new StringBuilder();
                for (int i = 0; i < w.length; i++) {
                    if (i > 0) sb.append(' ');
                    sb.append(w[i]);
                    final String text = sb.toString();

                    final long pause = s == 3 ? (w[i].equals("now") ? 300 : w[i].equals("text") ? 800 : w[i].equals("word") ? 1100 : w[i].equals("pause") ? 1500 : 0) : 0;
                    final long d = pause + 170 + w[i].length() * 24L + (long) (Math.random() * 60);
                    final boolean revise = w[i].equals("feature") || w[i].equals("office");
                    if (revise) {

                        final String wrong = text.substring(0, text.length() - w[i].length()) + (w[i].equals("feature") ? "feet" : "offers");
                        at(d, () -> {
                            simTalkUntil = SystemClock.elapsedRealtime() + 400;
                            handlePartial(id, wrong);
                        });
                        at(180, () -> handlePartial(id, text));
                    } else {
                        at(d, () -> {
                            simTalkUntil = SystemClock.elapsedRealtime() + 400;
                            handlePartial(id, text);
                        });
                    }
                }
                at(650, () -> {});
            }
            final String f = fin.startsWith("!") ? fin.substring(1) : fin;
            at(900, () -> {
                handleFinal(id, f);
            });
        }

        at(1300, () -> {
            stopRequested = true;
            finish(null);
        });
    }

    private void simStop() {

        handler.removeCallbacksAndMessages(null);
        transcript.endSession(sessionSeq, "stop");
        emit();
        handler.postDelayed(() -> finish(null), 350);
    }


    public int[] wordTimings() {
        final DictationAsr.Session a = asr;
        return a != null ? a.committedTimings() : null;
    }
}
