

package org.telegram.ui.VoiceLive;

import android.content.Context;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.VoiceLiveTap;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Dictation.DictationAudio;
import org.telegram.ui.Dictation.DictationRecognizer;
import org.telegram.ui.Components.LayoutHelper;

import java.nio.ByteBuffer;

public class VoiceLiveController implements DictationRecognizer.Listener, VoiceLiveTap.Sink, VoiceLiveOverlay.Delegate {

    public VoiceFieldOverlay getFieldOverlay() {
        return fieldOverlay;
    }

    public interface Host {
        ViewGroup getRoot();
        View getComposerChild();
        float getInputTopInRoot();
        boolean isRecordingVoice();
        boolean isRecordLocked();
        int getAccentColor();
        default int getCaretColor() { return getAccentColor(); }
        int getCurrentAccount();
        long getDialogId();
        Theme.ResourcesProvider getResourcesProvider();
        void applyEdit(String text, long delayMs);
        void applySend(String text, long delayMs);
        default void showSendPreview(String text, Runnable handOff, VoiceFieldOverlay field) {}
        default android.graphics.drawable.Drawable getEffectEmoji() { return null; }
        boolean getFieldTextRect(android.graphics.RectF out);
        float getFieldTextSize();
        void showAiStylesMenu(VoiceLiveOverlay overlay, org.telegram.messenger.Utilities.Callback<Object> onPick);
        void applyEditWithStyle(String text, long delayMs, Object style);
        void pauseRecording();
        default float getPauseCenterYInRoot() { return -1; }
        boolean hasVoiceDraft();
        default android.graphics.drawable.Drawable styleIcon(Object style) { return null; }
        default String styleTitle(Object style) { return null; }
        void runAiStyle(Object style, String src, org.telegram.messenger.Utilities.Callback<String> done);

        default boolean isVoicePaused() { return false; }
        default boolean getFieldFrame(android.graphics.RectF out, boolean paused) { return false; }
        default org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable createGlass(View owner) { return null; }
        default boolean isChatCovered() { return false; }
        default float getScrimDim() { return 0f; }
        default boolean getTrim(float[] out) { return false; }
        default Object enhanceStyle() { return null; }
        default boolean enhanceAllowed() { return true; }
        default boolean canSaveTranscription() { return true; }
        void showLanguageMenu(VoiceLiveOverlay overlay, java.util.List<CharSequence> names, int checked, java.util.List<LangVariants> variants, org.telegram.messenger.Utilities.Callback<Integer> onPick);
        void openSpeechSettings();
        default void showFieldLanguageMenu(VoiceFieldOverlay f, java.util.List<CharSequence> names, int checked, java.util.List<LangVariants> variants, org.telegram.messenger.Utilities.Callback<Integer> onPick, Runnable onSettings) {}
        default void setFieldMicLine(float centerYInRoot, float k) {}
        default void setFieldMicFade(float a) {}
        default int fieldIconColor() { return 0; }
        default boolean fieldIconPlus() { return false; }
        default void showFieldStylesMenu(VoiceFieldOverlay field, org.telegram.messenger.Utilities.Callback<Object> onPick) {}
    }

    private static final int IDLE = 0, BUFFERING = 1, LIVE = 2, REVIEW = 3, PAUSED = 4;
    private static boolean selfTested;

    private final Context context;
    private final Host host;
    private int state = IDLE;
    private DictationAudio audio;
    private VoiceLiveResampler resampler;
    private DictationRecognizer recognizer;
    private VoiceLiveOverlay overlay;
    private String text = "";
    private boolean recognizerDone;
    private long preparedAt, liveAt;

    private volatile long tapBytesIn, tapBytesOut;
    private volatile int tapChunks, tapRate, tapSource;
    private volatile boolean tapWarnedRate;

    public VoiceLiveController(Context context, Host host) {
        this.context = context;
        this.host = host;
    }

    public boolean isLive() {
        return (state == LIVE || state == REVIEW) && !field;
    }

    public boolean isFieldActive() {
        return field && (state == LIVE || state == PAUSED);
    }

    public boolean isReview() {
        return state == REVIEW;
    }

    public static final class Transcription {
        public final String text;
        public final int[] timestamps;
        Transcription(String text, int[] timestamps) {
            this.text = text;
            this.timestamps = timestamps;
        }
    }

    private static final int MAX_TRANSCRIPTION_LENGTH = 8192, MAX_TRANSCRIPTION_TIMESTAMPS = 2048;

    public Transcription fieldTranscription(long leftMs, long rightMs) {
        if (!field || state != PAUSED || !VoiceLive.isSaveText()) return null;
        final String full = editView != null && editView.getText() != null ? editView.getText().toString() : text;
        return makeTranscription(full, leftMs, rightMs);
    }

    private Transcription makeTranscription(String full, long leftMs, long rightMs) {
        final String t = full == null ? "" : full.trim();
        if (t.isEmpty() || t.length() > MAX_TRANSCRIPTION_LENGTH) return null;
        int[] stamps = null;
        try {
            stamps = transcriptionTimestamps(t, Math.max(0, leftMs), rightMs);
        } catch (Exception e) {
            FileLog.e(e);
        }
        FileLog.d("VoiceLive: field: the voice goes with its text (" + t.length() + " chars, " + (stamps == null ? 0 : stamps.length / 2) + " timestamps)");
        return new Transcription(t, stamps);
    }

    private static final long SEND_FINAL_WAIT_MS = 1200;
    private DictationRecognizer sendFinishing;
    private org.telegram.messenger.Utilities.Callback<Transcription> sendDone;
    private final Runnable sendTimeout = () -> deliverSendTranscription(true);

    public boolean liveTranscriptionForSend(org.telegram.messenger.Utilities.Callback<Transcription> done) {
        if (!field || state != LIVE) return false;
        if (sendDone != null) deliverSendTranscription(true);
        if (!VoiceLive.isSaveText()) {
            done.run(null);
            return true;
        }
        final boolean edited = editView != null || frozen != null;
        if (edited || recognizer == null) {
            final String full = editView != null && editView.getText() != null ? editView.getText().toString() : text;
            done.run(makeTranscription(full, 0, -1));
            return true;
        }
        final DictationRecognizer r = recognizer;
        recognizer = null;
        VoiceLiveTap.clearSink(this);
        if (audio != null) audio.stop();
        sendFinishing = r;
        sendDone = done;
        r.stop();
        AndroidUtilities.runOnUIThread(sendTimeout, SEND_FINAL_WAIT_MS);
        FileLog.d("VoiceLive: field: sent while listening, waiting for the last words");
        return true;
    }

    private void deliverSendTranscription(boolean timedOut) {
        AndroidUtilities.cancelRunOnUIThread(sendTimeout);
        final org.telegram.messenger.Utilities.Callback<Transcription> done = sendDone;
        final DictationRecognizer f = sendFinishing;
        sendDone = null;
        sendFinishing = null;
        if (done == null) return;
        if (timedOut && f != null) {
            FileLog.d("VoiceLive: field: the last words didn't come in time, sent with what was heard");
            f.cancel();
        }
        commitSession();
        final StringBuilder b = new StringBuilder();
        for (Word w : words) {
            if (b.length() > 0) b.append(' ');
            b.append(w.w);
        }
        done.run(makeTranscription(b.toString(), 0, -1));
    }

    private static String wordKey(String w) {
        final StringBuilder b = new StringBuilder(w.length());
        for (int i = 0; i < w.length(); ) {
            final int c = w.codePointAt(i);
            if (Character.isLetterOrDigit(c)) b.appendCodePoint(Character.toLowerCase(c));
            i += Character.charCount(c);
        }
        return b.length() == 0 ? w : b.toString();
    }

    private int[] transcriptionTimestamps(String t, long leftMs, long rightMs) {
        final java.util.ArrayList<Word> all = allWords();
        final boolean[] cut = cutFlags(all);
        final java.util.ArrayList<String> keys = new java.util.ArrayList<>();
        final java.util.ArrayList<Long> times = new java.util.ArrayList<>();
        long prevEnd = 0;
        for (int i = 0; i < all.size(); i++) {
            final Word w = all.get(i);
            final long start = w.st >= 0 ? w.st : Math.max(prevEnd, w.ms - 900);
            prevEnd = w.ms;
            if (cut[i]) continue;
            keys.add(wordKey(w.w));
            times.add(start);
        }
        final java.util.ArrayList<String> tok = new java.util.ArrayList<>();
        final java.util.ArrayList<Integer> offs = new java.util.ArrayList<>();
        for (int i = 0; i < t.length(); ) {
            while (i < t.length() && Character.isWhitespace(t.charAt(i))) i++;
            int j = i;
            while (j < t.length() && !Character.isWhitespace(t.charAt(j))) j++;
            if (j > i) {
                tok.add(wordKey(t.substring(i, j)));
                offs.add(i);
            }
            i = j;
        }
        final int n = tok.size(), m = keys.size();
        if (n == 0 || m == 0 || (long) n * m > 4_000_000L) return null;
        final int[] match = new int[n];
        java.util.Arrays.fill(match, -1);
        final short[][] lcs = new short[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--) {
            for (int j = m - 1; j >= 0; j--) {
                lcs[i][j] = tok.get(i).equals(keys.get(j)) ? (short) (lcs[i + 1][j + 1] + 1) : (short) Math.max(lcs[i + 1][j], lcs[i][j + 1]);
            }
        }
        for (int i = 0, j = 0; i < n && j < m; ) {
            if (tok.get(i).equals(keys.get(j))) match[i++] = j++;
            else if (lcs[i + 1][j] >= lcs[i][j + 1]) i++;
            else j++;
        }
        final java.util.ArrayList<Integer> out = new java.util.ArrayList<>();
        long lastTime = -1;
        for (int i = 0; i < n; i++) {
            if (match[i] < 0) continue;
            long time = times.get(match[i]) - leftMs;
            if (rightMs > leftMs) time = Math.min(time, rightMs - leftMs);
            time = Math.max(0, time);
            if (time < lastTime) continue;
            lastTime = time;
            out.add(offs.get(i));
            out.add((int) time);
        }
        if (out.isEmpty()) return null;
        final int count = out.size() / 2, step = (count + MAX_TRANSCRIPTION_TIMESTAMPS - 1) / MAX_TRANSCRIPTION_TIMESTAMPS;
        final int[] res = new int[((count + step - 1) / step) * 2];
        for (int i = 0, k = 0; i < count; i += step) {
            res[k++] = out.get(i * 2);
            res[k++] = out.get(i * 2 + 1);
        }
        return res;
    }

    private String beforeStyle;

    @Override
    public void onRevertClick() {
        if (state != REVIEW || overlay == null || beforeStyle == null) return;
        FileLog.d("VoiceLive: review: back to the text before the style");
        text = beforeStyle;
        beforeStyle = null;
        overlay.setStyleIcon(null);
        overlay.setStyleLabel(null);
        overlay.rebuildTo(text);
    }

    private void enterReview(Object style) {
        final String src = text.trim();
        if (src.isEmpty() || overlay == null) return;
        AndroidUtilities.cancelRunOnUIThread(watchdog);
        AndroidUtilities.cancelRunOnUIThread(tapCheck);
        stopAudio();
        state = REVIEW;
        FileLog.d("VoiceLive: review: voice paused, restyling " + src.length() + " chars");
        overlay.setListening(false);
        host.pauseRecording();
        if (beforeStyle == null) beforeStyle = src;
        overlay.setStyleLabel(host.styleTitle(style));
        overlay.setStyleIcon(host.styleIcon(style));
        overlay.setReview(true);
        overlay.setBusy(true);
        host.runAiStyle(style, beforeStyle, result -> {
            if (state != REVIEW || overlay == null) return;
            overlay.setBusy(false);
            if (result != null && !result.trim().isEmpty()) {
                text = result;
                overlay.rebuildTo(result);
            }
        });
        AndroidUtilities.runOnUIThread(reviewWatch, 400);
    }

    private final Runnable reviewWatch = new Runnable() {
        @Override
        public void run() {
            if (state != REVIEW) return;
            if (!host.hasVoiceDraft()) {
                dispose("draft gone");
                return;
            }
            AndroidUtilities.runOnUIThread(this, 300);
        }
    };

    public void sync() {
        if (state == REVIEW) return;
        if (state == IDLE && VoiceLive.isFieldMode() && !host.isRecordingVoice() && host.hasVoiceDraft()) {
            final Snap snap = SAVED.get(snapKey());
            if (snap != null) {
                restorePaused(snap);
                return;
            }
        }
        if (state == PAUSED) {
            if (host.isRecordingVoice()) resumeField();
            else if (!host.hasVoiceDraft()) dispose("draft gone");
            return;
        }
        if (!VoiceLive.isAvailable(host.getDialogId())) {
            if (state != IDLE) dispose("unavailable");
            return;
        }
        if (!host.isRecordingVoice()) {
            if (field && state == LIVE && host.isVoicePaused() && host.hasVoiceDraft()) {
                enterPaused();
                return;
            }
            if (state != IDLE) dispose("not recording");
            return;
        }
        if (state == IDLE) prepare();
        if (state == BUFFERING && host.isRecordLocked()) goLive();
    }

    private void prepare() {
        if (!selfTested) {
            selfTested = true;
            FileLog.d("VoiceLive: resampler self-test (expect 1000Hz≈0dB, 12000Hz<-50dB): " + VoiceLiveResampler.selfTest());
        }
        audio = DictationAudio.external();
        resampler = new VoiceLiveResampler();
        tapBytesIn = tapBytesOut = 0;
        tapChunks = 0;
        tapRate = 0;
        tapSource = 0;
        tapWarnedRate = false;
        text = "";
        recognizerDone = false;
        if (sendDone != null) deliverSendTranscription(true);
        field = VoiceLive.isFieldMode();
        words.clear();
        sess.clear();
        segBaseMs = 0;
        trimL = 0;
        trimR = 1;
        trimming = false;
        preparedAt = SystemClock.elapsedRealtime();
        state = BUFFERING;
        VoiceLiveTap.setSink(this);
        AndroidUtilities.cancelRunOnUIThread(watchdog);
        AndroidUtilities.runOnUIThread(watchdog, 250);
        FileLog.d("VoiceLive: buffering: recorder tap on");
    }

    private void goLive() {
        state = LIVE;
        fieldLanguage = null;
        liveAt = SystemClock.elapsedRealtime();
        FileLog.d("VoiceLive: locked → live: buffered " + (audio.size() * 1000L / (DictationAudio.SAMPLE_RATE * 2)) + " ms, chunks=" + tapChunks
            + " rate=" + tapRate + " source=" + sourceName(tapSource) + " (" + (liveAt - preparedAt) + " ms since start)");
        startRecognizer();
        if (field) showField(); else showOverlay();
        if (overlay != null) overlay.setDetected(detected);
        if (fieldOverlay != null) fieldOverlay.setDetected(detected);
        if (fieldOverlay != null && field && fieldLanguage != null) fieldOverlay.setLanguage(fieldLanguage);
        applySingleLanguage();
        org.telegram.ui.Dictation.DictationAsr.removeListener(downloadsChanged);
        org.telegram.ui.Dictation.DictationAsr.addListener(downloadsChanged);
        updatePlaceholder();
        AndroidUtilities.runOnUIThread(tapCheck, 1500);
    }

    private final class SessionListener implements DictationRecognizer.Listener {
        DictationRecognizer r;

        @Override public void onLevel(float level) { if (r == recognizer) VoiceLiveController.this.onLevel(level); }
        @Override public void onText(String full) { onSessionText(r, full, -1); }
        @Override public void onText(String full, int stable) { onSessionText(r, full, stable); }
        @Override public void onLanguage(String lang) { if (r == recognizer) VoiceLiveController.this.onLanguage(lang); }
        @Override public void onDetected(String[] langs, float[] probs, int speechMs) {
            if (r != recognizer) return;
            detected = org.telegram.ui.Dictation.DictationController.detectedLines(langs, probs, speechMs);
            if (overlay != null) overlay.setDetected(detected);
            if (fieldOverlay != null) fieldOverlay.setDetected(detected);
        }
        @Override public void onStopped(String full, String error) { onSessionStopped(r, full, error); }
    }

    private String[] detected;

    private void startRecognizer() {
        detected = org.telegram.ui.Dictation.DictationAsr.isShowDetected() ? org.telegram.ui.Dictation.DictationController.NO_VERDICT : null;
        if (overlay != null) overlay.setDetected(detected);
        if (fieldOverlay != null) fieldOverlay.setDetected(detected);
        final SessionListener l = new SessionListener();
        final DictationRecognizer r = new DictationRecognizer(context, host.getCurrentAccount(), host.getDialogId(), false, l);
        l.r = r;
        recognizer = r;
        r.useExternalAudio(audio);
        r.start();
    }

    private static final class Word {
        String w;
        long ms;
        long st = -1;
        Word(String w, long ms) { this.w = w; this.ms = ms; }
    }

    private static final long REC_DELAY_MS = 350;
    private static final int BYTES_PER_MS = DictationAudio.SAMPLE_RATE * 2 / 1000;

    private boolean field;
    private VoiceFieldOverlay fieldOverlay;
    private final java.util.ArrayList<Word> words = new java.util.ArrayList<>();
    private final java.util.ArrayList<Word> sess = new java.util.ArrayList<>();
    private long segBaseMs, totalMs;
    private float trimL = 0, trimR = 1;
    private float dragL0 = 0, dragR0 = 1;
    private boolean trimming;
    private DictationRecognizer finishing;

    private void onSessionText(DictationRecognizer from, String full, int stable) {
        if (from != null && from == sendFinishing) {
            updateSession(from, full);
            return;
        }
        if (from != recognizer && from != finishing) return;
        if (!field) {
            onText(full, stable);
            return;
        }
        if (state != LIVE && state != PAUSED) return;
        updateSession(from, full);
        pushWords();
    }

    private void onSessionStopped(DictationRecognizer from, String full, String error) {
        if (from != null && from == sendFinishing) {
            if (full != null && !full.isEmpty()) updateSession(from, full);
            FileLog.d("VoiceLive: field: sent voice's last words in" + (error != null ? " error=" + error : ""));
            deliverSendTranscription(false);
            return;
        }
        if (!field) {
            if (from == recognizer) onStopped(full, error);
            return;
        }
        if (from == finishing) {
            finishing = null;
            if (full != null && !full.isEmpty()) updateSession(from, full);
            commitSession();
            FileLog.d("VoiceLive: field: final words in (" + words.size() + " words)");
            pushWords();
            return;
        }
        if (from != recognizer) return;
        FileLog.d("VoiceLive: field: recogniser ended by itself error=" + error);
        if (full != null && !full.isEmpty()) updateSession(from, full);
        recognizer = null;
        VoiceLiveTap.clearSink(this);
        audio = null;
        resampler = null;
        commitSession();
        pushWords();
    }

    private void updateSession(DictationRecognizer from, String full) {
        final String[] tok = full == null ? new String[0] : full.trim().split("\\s+");
        int n = 0;
        for (String t : tok) if (!t.isEmpty()) n++;
        final int pos = from.feedPosition();
        final long readMs = pos >= 0 ? pos / BYTES_PER_MS : (audio != null ? audio.size() / BYTES_PER_MS : 0);
        final long nowMs = segBaseMs + Math.max(0, readMs - REC_DELAY_MS);
        final int kept = Math.min(sess.size(), n);
        final long prevMs = kept > 0 ? sess.get(kept - 1).ms : (words.isEmpty() ? segBaseMs : Math.max(segBaseMs, words.get(words.size() - 1).ms));
        final int fresh = n - kept;
        while (sess.size() > n) sess.remove(sess.size() - 1);
        int k = 0, idx = 0;
        for (String t : tok) {
            if (t.isEmpty()) continue;
            if (idx < kept) {
                sess.get(idx).w = t;
            } else {
                k++;
                final long ms = Math.max(prevMs, prevMs + (Math.max(nowMs, prevMs) - prevMs) * k / Math.max(1, fresh));
                sess.add(new Word(t, ms));
            }
            idx++;
        }
        final int[] tm = from.wordTimings();
        if (tm != null && tm.length >= 4 && full != null) {
            int p = 0, ti = 0;
            idx = 0;
            for (String t : tok) {
                if (t.isEmpty()) continue;
                final int a = full.indexOf(t, p);
                if (a < 0) break;
                final int b = a + t.length();
                p = b;
                long st = -1, en = -1;
                while (ti + 3 < tm.length && tm[ti + 1] <= b) {
                    if (tm[ti] >= a) {
                        if (st < 0) st = tm[ti + 2];
                        en = tm[ti + 3];
                    }
                    ti += 4;
                }
                if (en >= 0 && idx < sess.size()) {
                    final Word w = sess.get(idx);
                    w.ms = segBaseMs + en;
                    w.st = segBaseMs + Math.max(0, st);
                }
                idx++;
            }
        }
    }

    private void commitSession() {
        words.addAll(sess);
        sess.clear();
    }

    private boolean[] cutFlags(java.util.ArrayList<Word> all) {
        return cutFlags(all, trimL, trimR);
    }

    private boolean[] cutFlags(java.util.ArrayList<Word> all, float tl, float tr) {
        final boolean[] cut = new boolean[all.size()];
        if (state != PAUSED || totalMs <= 0 || tl <= .001f && tr >= .999f) return cut;
        final long l = (long) (tl * totalMs), r = (long) (tr * totalMs);
        long prevEnd = 0;
        for (int i = 0; i < all.size(); i++) {
            final long end = all.get(i).ms;
            final long start = all.get(i).st >= 0 ? all.get(i).st : Math.max(prevEnd, end - 900);
            final long mid = (start + end) / 2;
            cut[i] = mid < l || mid > r;
            prevEnd = end;
        }
        return cut;
    }

    private java.util.ArrayList<Word> allWords() {
        final java.util.ArrayList<Word> all = new java.util.ArrayList<>(words.size() + sess.size());
        all.addAll(words);
        all.addAll(sess);
        return all;
    }

    private void pushWords() {
        final java.util.ArrayList<Word> all = allWords();
        if (editView != null) {
            pushToEdit(all);
            return;
        }
        if (frozen != null) {
            if (frozenBase > all.size()) frozenBase = all.size();
            final java.util.ArrayList<String> list = new java.util.ArrayList<>();
            list.add(frozen);
            final StringBuilder b = new StringBuilder(frozen);
            for (int i = frozenBase; i < all.size(); i++) {
                list.add(all.get(i).w);
                b.append(' ').append(all.get(i).w);
            }
            text = b.toString();
            if (fieldOverlay != null) fieldOverlay.setWords(list, null, false);
            return;
        }
        final boolean[] cut = cutFlags(all);
        final boolean[] cut0 = trimming ? cutFlags(all, dragL0, dragR0) : null;
        final StringBuilder b = new StringBuilder();
        final java.util.ArrayList<String> list = new java.util.ArrayList<>(all.size());
        final boolean[] shownCut = new boolean[all.size()];
        int n = 0;
        for (int i = 0; i < all.size(); i++) {
            if (cut0 != null && cut0[i] && cut[i]) continue;
            list.add(all.get(i).w);
            shownCut[n++] = cut[i];
            if (cut[i]) continue;
            if (b.length() > 0) b.append(' ');
            b.append(all.get(i).w);
        }
        text = b.toString();
        if (fieldOverlay != null) fieldOverlay.setWords(list, java.util.Arrays.copyOf(shownCut, n), trimming);
    }

    private void showField() {
        final ViewGroup root = host.getRoot();
        if (root == null) return;
        if (fieldOverlay == null) {
            fieldOverlay = new VoiceFieldOverlay(context, host.getResourcesProvider(), new VoiceFieldOverlay.Delegate() {
                private final int[] a = new int[2], b = new int[2];
                @Override public boolean getFieldFrame(android.graphics.RectF out, boolean paused) {
                    if (fieldOverlay == null || !host.getFieldFrame(out, paused)) return false;
                    fieldOverlay.getLocationInWindow(a);
                    root.getLocationInWindow(b);
                    out.offset(b[0] - a[0], b[1] - a[1]);
                    return true;
                }
                @Override public org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable createGlass(View owner) { return host.createGlass(owner); }
                @Override public boolean isCovered() { return host.isChatCovered(); }
                @Override public float getTextSize() { return host.getFieldTextSize(); }
                @Override public float getEditContentHeight() {
                    final org.telegram.ui.Components.EditTextBoldCursor et = editView;
                    if (et == null) return -1;
                    return et.getLayout() != null ? et.getLayout().getHeight() : 0;
                }
                @Override public void onTextArea(float l, float t, float r, float b) { placeEdit(l, t, r, b); }
                @Override public float getScrimDim() { return host.getScrimDim(); }
                @Override public void onTextDim(float d) {
                    if (editView == null || Math.abs(d - editDim) < .002f) return;
                    editDim = d;
                    if (d <= .002f) {
                        editView.setLayerType(android.view.View.LAYER_TYPE_NONE, null);
                        return;
                    }
                    final int k = Math.round(255 * (1f - d));
                    final android.graphics.Paint lp = new android.graphics.Paint();
                    lp.setColorFilter(new android.graphics.LightingColorFilter(android.graphics.Color.rgb(k, k, k), 0));
                    editView.setLayerType(android.view.View.LAYER_TYPE_HARDWARE, lp);
                }
                @Override public void onTextAlpha(float a) {
                    if (editView != null && Math.abs(editView.getAlpha() - a) > .002f) editView.setAlpha(a);
                }
                @Override public void onMicFade(float a) { host.setFieldMicFade(a); }
                @Override public void onMicLine(float cy, float k) {
                    final boolean leaving = fieldOverlay != null && !fieldOverlay.isShown2();
                    if (Float.isNaN(cy) || fieldOverlay == null || state == IDLE && !leaving) {
                        host.setFieldMicLine(Float.NaN, 0);
                        return;
                    }
                    fieldOverlay.getLocationInWindow(a);
                    root.getLocationInWindow(b);
                    host.setFieldMicLine(cy + a[1] - b[1], k);
                }
                @Override public void onRevert() { fieldRevert(); }
                @Override public int getIconColor() { return host.fieldIconColor(); }
                @Override public boolean hasLanguagePill() { return fieldHasLanguages(); }
                @Override public boolean hasEnhance() { return host.enhanceAllowed(); }
                @Override public void onLanguageClick() { fieldLanguageClick(); }
                @Override public void onSpeechSettingsClick() { fieldSpeechSettings(); }
                @Override public boolean isIconPlus() { return host.fieldIconPlus(); }
                @Override public void onStylesMenu() {
                    if (fieldOverlay == null || text.trim().isEmpty()) return;
                    host.showFieldStylesMenu(fieldOverlay, style -> fieldStyle(style));
                }
                @Override public void onSendText() { fieldSend(); }
                @Override public boolean isSaveText() { return VoiceLive.isSaveText(); }
                @Override public boolean canSaveText() { return host.canSaveTranscription(); }
                @Override public void onSaveTextToggle() {
                    VoiceLive.setSaveText(!VoiceLive.isSaveText());
                    if (fieldOverlay != null) fieldOverlay.invalidate();
                }
                @Override public void onSendLongPress() { fieldSendPreview(); }
                @Override public android.graphics.drawable.Drawable getEffectEmoji() { return host.getEffectEmoji(); }
                @Override public void onEnhance() { fieldEnhance(); }
                @Override public void onFieldTap() { fieldEdit(); }
                @Override public void onHidden() {
                    if (fieldOverlay != null) AndroidUtilities.removeFromParent(fieldOverlay);
                }
            });
        }
        final View composer = host.getComposerChild();
        if (fieldOverlay.getParent() != root) {
            AndroidUtilities.removeFromParent(fieldOverlay);
            final int index = composer != null && composer.getParent() == root ? root.indexOfChild(composer) : -1;
            if (index >= 0) root.addView(fieldOverlay, index, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
            else root.addView(fieldOverlay, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        }
        fieldOverlay.updateColors();
        fieldOverlay.setPaused(false);
        fieldOverlay.setListening(true);
        pushWords();
        fieldOverlay.show();
        FileLog.d("VoiceLive: field shown");
    }

    private void enterPaused() {
        state = PAUSED;
        AndroidUtilities.cancelRunOnUIThread(tapCheck);
        final long segMs = audio != null ? audio.size() / BYTES_PER_MS : 0;
        totalMs = segBaseMs + segMs;
        VoiceLiveTap.clearSink(this);
        if (recognizer != null) {
            finishing = recognizer;
            recognizer = null;
            if (audio != null) audio.stop();
            finishing.stop();
        } else {
            commitSession();
        }
        audio = null;
        resampler = null;
        trimL = 0;
        trimR = 1;
        trimming = false;
        FileLog.d("VoiceLive: field: paused at " + totalMs + " ms, " + (words.size() + sess.size()) + " words");
        if (fieldOverlay != null) {
            fieldOverlay.setListening(false);
            fieldOverlay.setPaused(true);
        }
        pushWords();
        AndroidUtilities.cancelRunOnUIThread(trimPoll);
        AndroidUtilities.runOnUIThread(trimPoll, 50);
    }

    private final float[] trimTmp = new float[3];

    private final Runnable trimPoll = new Runnable() {
        @Override
        public void run() {
            if (state != PAUSED) return;
            if (host.getTrim(trimTmp)) {
                final float l = trimTmp[0], r = trimTmp[1];
                final boolean t = trimTmp[2] > .5f;
                if (Math.abs(l - trimL) > .0005f || Math.abs(r - trimR) > .0005f || t != trimming) {
                    if (t && !trimming) {
                        dragL0 = trimL;
                        dragR0 = trimR;
                    }
                    if (t != trimming) FileLog.d("VoiceLive: field: trim " + (t ? "drag" : "release") + " l=" + l + " r=" + r + " total=" + totalMs + " frozen=" + (frozen != null));
                    trimL = l;
                    trimR = r;
                    trimming = t;
                    pushWords();
                    if (!t) {
                        int c = 0;
                        for (boolean b : cutFlags(allWords())) if (b) c++;
                        FileLog.d("VoiceLive: field: trim applied, " + c + " of " + allWords().size() + " words cut, text " + text.length() + " chars");
                    }
                }
            }
            AndroidUtilities.runOnUIThread(this, 50);
        }
    };

    private void resumeField() {
        AndroidUtilities.cancelRunOnUIThread(trimPoll);
        if (finishing != null) {
            final DictationRecognizer f = finishing;
            finishing = null;
            f.cancel();
            commitSession();
        }
        commitSession();
        final long l = (long) (trimL * totalMs), r = (long) (trimR * totalMs);
        if (totalMs > 0 && (trimL > .001f || trimR < .999f)) {
            final boolean[] cut = cutFlags(words);
            final java.util.ArrayList<Word> kept = new java.util.ArrayList<>();
            for (int i = 0; i < words.size(); i++) {
                if (cut[i]) continue;
                final Word w = words.get(i);
                w.ms = Math.max(0, w.ms - l);
                if (w.st >= 0) w.st = Math.max(0, w.st - l);
                kept.add(w);
            }
            words.clear();
            words.addAll(kept);
            segBaseMs = Math.max(0, r - l);
            FileLog.d("VoiceLive: field: resumed after a trim " + l + ".." + r + " ms, " + words.size() + " words kept");
        } else {
            segBaseMs = totalMs;
            FileLog.d("VoiceLive: field: resumed at " + segBaseMs + " ms");
        }
        trimL = 0;
        trimR = 1;
        trimming = false;
        if (frozen != null) frozenBase = words.size();
        if (editView != null) {
            editWordsBase = lastAllSize = words.size();
            tailStart = editView.length();
            lastTail = "";
        }
        audio = DictationAudio.external();
        resampler = new VoiceLiveResampler();
        VoiceLiveTap.setSink(this);
        state = LIVE;
        startRecognizer();
        if (fieldOverlay != null) {
            fieldOverlay.setPaused(false);
            fieldOverlay.setListening(true);
        }
        applySingleLanguage();
        org.telegram.ui.Dictation.DictationAsr.removeListener(downloadsChanged);
        org.telegram.ui.Dictation.DictationAsr.addListener(downloadsChanged);
        updatePlaceholder();
        pushWords();
        AndroidUtilities.cancelRunOnUIThread(watchdog);
        AndroidUtilities.runOnUIThread(watchdog, 250);
    }

    private void handOff(String reason) {
        final boolean fromPreview = state == PAUSED;
        dispose(reason, false);
        final VoiceFieldOverlay f = fieldOverlay;
        if (f == null) return;
        AndroidUtilities.runOnUIThread(() -> {
            if (state == IDLE && fieldOverlay == f) f.hide();
        }, fromPreview ? 470 : 60);
    }

    private void fieldSend() {
        final String t = text.trim();
        if (t.isEmpty()) return;
        FileLog.d("VoiceLive: field: send " + t.length() + " chars as text");
        dispose("field send", true);
        host.applySend(t, 0);
    }

    private void fieldSendPreview() {
        final String t = text.trim();
        if (t.isEmpty() || state != PAUSED) return;
        host.showSendPreview(t, () -> handOff("field send preview"), fieldOverlay);
    }

    private void fieldEdit() {
        startEditing();
    }

    private org.telegram.ui.Components.EditTextBoldCursor editView;
    private int editWordsBase;
    private int tailStart;
    private float editDim;
    private String lastTail = "";
    private int lastAllSize;

    private void startEditing() {
        if (fieldOverlay == null || state == IDLE) return;
        final ViewGroup root = host.getRoot();
        if (root == null) return;
        if (editView != null) {
            editView.requestFocus();
            AndroidUtilities.showKeyboard(editView);
            return;
        }
        final Theme.ResourcesProvider rp = host.getResourcesProvider();
        final org.telegram.ui.Components.EditTextBoldCursor et = new org.telegram.ui.Components.EditTextBoldCursor(context) {
            @Override
            public void scrollTo(int x, int y) {
                final android.text.Layout l = getLayout();
                final VoiceFieldOverlay f = fieldOverlay;
                if (y != 0 && l != null && f != null) {
                    final float m = f.getMaxTextHeight();
                    if (m > 0 && l.getHeight() <= m + 1) y = 0;
                }
                super.scrollTo(x, y);
            }
        };
        et.setBackground(null);
        et.setPadding(0, 0, 0, 0);
        et.setIncludeFontPadding(false);
        et.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, host.getFieldTextSize());
        et.setTextColor(Theme.getColor(Theme.key_chat_messagePanelText, rp));
        et.setCursorColor(host.getCaretColor());
        org.telegram.ui.ActionBar.ThemeBind.highlightColor(et, Theme.key_chat_inTextSelectionHighlight, rp);
        org.telegram.ui.ActionBar.ThemeBind.editHandlesColor(et, Theme.key_chat_TextSelectionCursor, rp);
        et.setCursorSize(AndroidUtilities.dp(20));
        et.setCursorWidth(2f);
        et.setGravity(android.view.Gravity.TOP | android.view.Gravity.LEFT);
        et.setVerticalFadingEdgeEnabled(true);
        et.setFadingEdgeLength(AndroidUtilities.dp(18));
        et.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        et.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        et.setText(text);
        et.setSelection(et.length());
        editWordsBase = lastAllSize = allWords().size();
        tailStart = et.length();
        lastTail = "";
        et.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                text = s.toString();
                if (fieldOverlay != null) fieldOverlay.invalidate();
            }
        });
        final int index = fieldOverlay.getParent() == root ? root.indexOfChild(fieldOverlay) + 1 : root.getChildCount();
        root.addView(et, index, new android.widget.FrameLayout.LayoutParams(1, 1, android.view.Gravity.TOP | android.view.Gravity.LEFT));
        editView = et;
        et.requestFocus();
        AndroidUtilities.runOnUIThread(() -> { if (editView == et) AndroidUtilities.showKeyboard(et); }, 50);
        FileLog.d("VoiceLive: field: editing in place (" + text.length() + " chars, recording " + (state == LIVE ? "on" : "paused") + ")");
        fieldOverlay.invalidate();
    }

    private void pushToEdit(java.util.ArrayList<Word> all) {
        final android.text.Editable e = editView.getText();
        if (e == null) return;
        final boolean tailIntact = tailStart >= 0 && tailStart + lastTail.length() == e.length()
            && e.toString().substring(tailStart).equals(lastTail);
        if (!tailIntact) {
            editWordsBase = Math.min(lastAllSize, all.size());
            tailStart = e.length();
            lastTail = "";
        }
        if (editWordsBase > all.size()) editWordsBase = all.size();
        lastAllSize = all.size();
        final StringBuilder b = new StringBuilder();
        for (int i = editWordsBase; i < all.size(); i++) {
            if (b.length() > 0) b.append(' ');
            b.append(all.get(i).w);
        }
        if (b.length() == 0 && lastTail.isEmpty()) return;
        final boolean needSpace = b.length() > 0 && tailStart > 0 && !Character.isWhitespace(e.charAt(tailStart - 1));
        final String tail = b.length() == 0 ? "" : (needSpace ? " " : "") + b;
        if (tail.equals(lastTail)) return;
        e.replace(tailStart, e.length(), tail);
        lastTail = tail;
    }

    private void placeEdit(float l, float t, float r, float bottom) {
        final android.view.View et = editView;
        if (et == null || fieldOverlay == null) return;
        final int w = Math.max(1, Math.round(r - l)), h = Math.max(1, Math.round(bottom - t));
        final android.view.ViewGroup.LayoutParams lp = et.getLayoutParams();
        if (lp != null && (lp.width != w || lp.height != h)) {
            lp.width = w;
            lp.height = h;
            et.setLayoutParams(lp);
        }
        final android.graphics.Rect cb = et.getClipBounds();
        if (cb == null || cb.width() != w || cb.height() != h || cb.left != 0 || cb.top != 0) et.setClipBounds(new android.graphics.Rect(0, 0, w, h));
        fieldOverlay.getLocationInWindow(locA);
        et.getLocationInWindow(locB);
        final float baseX = locB[0] - et.getTranslationX(), baseY = locB[1] - et.getTranslationY();
        et.setTranslationX(locA[0] + l - baseX);
        et.setTranslationY(locA[1] + t - baseY);
    }

    private final int[] locA = new int[2], locB = new int[2];

    private void endEditing(boolean keepTextInField) {
        final org.telegram.ui.Components.EditTextBoldCursor et = editView;
        if (et == null) return;
        editView = null;
        text = et.getText() == null ? text : et.getText().toString();
        frozen = text.trim();
        frozenBase = allWords().size();
        if (keepTextInField && fieldOverlay != null) {
            final java.util.ArrayList<String> one = new java.util.ArrayList<>();
            one.add(text);
            fieldOverlay.setWords(one, null, false);
        }
        if (et.hasFocus()) AndroidUtilities.hideKeyboard(et);
        AndroidUtilities.removeFromParent(et);
    }

    private void fieldStyle(Object style) {
        fieldRestyle(style);
    }

    private void fieldEnhance() {
        if (!host.enhanceAllowed()) return;
        fieldRestyle(host.enhanceStyle());
    }

    private String frozen;
    private int frozenBase;
    private String styleSrc;
    private boolean styleSrcFrozen;
    private boolean styling;

    private void fieldRestyle(Object style) {
        if (style == null || styling || fieldOverlay == null) return;
        if (editView != null) {
            endEditing(false);
        }
        if (styleSrc == null) {
            styleSrc = text.trim();
            styleSrcFrozen = frozen != null;
        }
        final String src = styleSrc;
        if (src.isEmpty()) return;
        styling = true;
        fieldOverlay.setBusy(true);
        FileLog.d("VoiceLive: field: style " + host.styleTitle(style) + " in place on " + src.length() + " chars");
        final long busyFrom = android.os.SystemClock.uptimeMillis();
        host.runAiStyle(style, src, result0 -> {
            final long wait = Math.max(0, busyFrom + 1200 - android.os.SystemClock.uptimeMillis());
            AndroidUtilities.runOnUIThread(() -> {
            final String result = result0;
            styling = false;
            if (state == IDLE) {
                if (fieldOverlay != null) fieldOverlay.setBusy(false);
                return;
            }
            if (result == null || result.trim().isEmpty()) {
                FileLog.d("VoiceLive: field: style failed");
                if (fieldOverlay != null) fieldOverlay.setBusy(false);
                return;
            }
            frozen = result.trim();
            frozenBase = allWords().size();
            if (fieldOverlay != null) {
                fieldOverlay.setRevertShown(true);
                fieldOverlay.setRebuildNext(true);
            }
            pushWords();
            if (fieldOverlay != null) {
                fieldOverlay.setRebuildNext(false);
                fieldOverlay.setBusy(false);
            }
            }, wait);
        });
    }

    private boolean fieldHasLanguages() {
        return org.telegram.ui.Dictation.DictationAsr.isUsable() && org.telegram.ui.Dictation.DictationAsr.languages().length > 0;
    }

    private void fieldLanguageClick() {
        if (fieldOverlay == null || state != LIVE && state != PAUSED) return;
        final String[] langs = org.telegram.ui.Dictation.DictationAsr.languages();
        final java.util.ArrayList<CharSequence> names = new java.util.ArrayList<>();
        names.add(org.telegram.messenger.LocaleController.getString(org.telegram.messenger.R.string.SpeechToTextAutoDetect));
        final boolean auto = org.telegram.ui.Dictation.DictationAsr.isAutoDetect();
        int checked = auto ? 0 : -1;
        for (int i = 0; i < langs.length; i++) {
            names.add(org.telegram.ui.Dictation.DictationController.languageName(langs[i]));
            if (!auto && checked < 0 && org.telegram.ui.Dictation.DictationAsr.isLanguageEnabled(langs[i])) checked = i + 1;
        }
        final org.telegram.messenger.Utilities.Callback<Integer> onPick = i -> {
            if (i == 0) {
                org.telegram.ui.Dictation.DictationAsr.setAutoDetect(true);
                return;
            }
            final String lang = langs[i - 1];
            final org.telegram.ui.Dictation.DictationAsr.Model m = org.telegram.ui.Dictation.DictationAsr.modelOf(lang);
            final boolean needsDownload = m != null && !org.telegram.ui.Dictation.DictationAsr.isDownloaded(m);
            org.telegram.ui.Dictation.DictationAsr.selectLanguage(lang);
            org.telegram.ui.Dictation.DictationAsr.download(m, lang);
            if (needsDownload && state == LIVE && editView == null && frozen == null) {
                sess.clear();
                pushWords();
            }
            fieldLanguage = org.telegram.ui.Dictation.DictationController.shownName(lang);
            if (fieldOverlay != null) fieldOverlay.setLanguage(fieldLanguage);
            if (state == LIVE && recognizer != null) recognizer.setLanguage(lang);
            updatePlaceholder();
        };
        host.showFieldLanguageMenu(fieldOverlay, names, checked, variants(langs, auto, onPick), onPick, this::fieldSpeechSettings);
    }

    private void fieldSpeechSettings() {
        if (state == PAUSED) {
            sync();
            host.openSpeechSettings();
            return;
        }
        if (state != LIVE) return;
        host.pauseRecording();
        AndroidUtilities.runOnUIThread(() -> {
            sync();
            host.openSpeechSettings();
        }, 300);
    }

    private void fieldRevert() {
        if (styleSrc == null || styling) return;
        FileLog.d("VoiceLive: field: back to the text before the style");
        if (styleSrcFrozen) {
            frozen = styleSrc;
            frozenBase = allWords().size();
        } else {
            frozen = null;
        }
        styleSrc = null;
        if (fieldOverlay != null) {
            fieldOverlay.setRevertShown(false);
            fieldOverlay.setRebuildNext(true);
        }
        pushWords();
        if (fieldOverlay != null) fieldOverlay.setRebuildNext(false);
    }

    private final Runnable tapCheck = () -> {
        if (state != LIVE) return;
        if (tapChunks == 0) {
            FileLog.w("VoiceLive: SELF-CHECK FAILED: no PCM from the recorder tap 1.5 s after lock (neither MediaController nor AudioCapture fed it)");
        } else {
            FileLog.d("VoiceLive: self-check ok: chunks=" + tapChunks + " in=" + tapBytesIn + "B out=" + tapBytesOut + "B (ratio "
                + (tapBytesOut > 0 ? String.format(java.util.Locale.US, "%.2f", (double) tapBytesIn / tapBytesOut) : "-") + ", expect 3.00 at 48 kHz)"
                + " source=" + sourceName(tapSource));
        }
    };

    private final Runnable watchdog = new Runnable() {
        @Override
        public void run() {
            if (state == IDLE) return;
            sync();
            if (state != IDLE) AndroidUtilities.runOnUIThread(this, 250);
        }
    };

    public void dispose(String reason) {
        dispose(reason, true);
    }

    private static final class Snap {
        final java.util.ArrayList<Word> words = new java.util.ArrayList<>();
        long totalMs;
        float trimL, trimR;
        String frozen, styleSrc;
        int frozenBase;
        boolean styleSrcFrozen;
        String language;
    }

    private static final java.util.HashMap<String, Snap> SAVED = new java.util.HashMap<>();

    private String snapKey() {
        return host.getCurrentAccount() + ":" + host.getDialogId();
    }

    private static Word copyWord(Word w) {
        final Word c = new Word(w.w, w.ms);
        c.st = w.st;
        return c;
    }

    private void saveSnap() {
        final Snap sn = new Snap();
        for (Word w : words) sn.words.add(copyWord(w));
        for (Word w : sess) sn.words.add(copyWord(w));
        sn.totalMs = totalMs;
        sn.trimL = trimL;
        sn.trimR = trimR;
        sn.frozen = frozen;
        sn.frozenBase = frozenBase;
        sn.styleSrc = styleSrc;
        sn.styleSrcFrozen = styleSrcFrozen;
        sn.language = fieldLanguage;
        SAVED.put(snapKey(), sn);
        FileLog.d("VoiceLive: field: kept for the chat (" + sn.words.size() + " words" + (frozen != null ? ", styled / edited" : "") + ")");
    }

    private void restorePaused(Snap sn) {
        field = true;
        words.clear();
        for (Word w : sn.words) words.add(copyWord(w));
        sess.clear();
        totalMs = sn.totalMs;
        frozen = sn.frozen;
        frozenBase = Math.min(sn.frozenBase, words.size());
        styleSrc = sn.styleSrc;
        styleSrcFrozen = sn.styleSrcFrozen;
        fieldLanguage = sn.language;
        state = PAUSED;
        trimL = 0;
        trimR = 1;
        trimming = false;
        final boolean hadTrim = sn.trimL > .001f || sn.trimR < .999f;
        final boolean showsTrim = host.getTrim(trimTmp) && (trimTmp[0] > .001f || trimTmp[1] < .999f);
        if (hadTrim && !showsTrim && totalMs > 0) {
            trimL = sn.trimL;
            trimR = sn.trimR;
            final boolean[] cut = cutFlags(words);
            final long l = (long) (trimL * totalMs), r = (long) (trimR * totalMs);
            final java.util.ArrayList<Word> kept = new java.util.ArrayList<>();
            for (int i = 0; i < words.size(); i++) {
                if (cut[i]) continue;
                final Word w = words.get(i);
                w.ms = Math.max(0, w.ms - l);
                if (w.st >= 0) w.st = Math.max(0, w.st - l);
                kept.add(w);
            }
            words.clear();
            words.addAll(kept);
            totalMs = Math.max(0, r - l);
            trimL = 0;
            trimR = 1;
        } else if (showsTrim) {
            trimL = trimTmp[0];
            trimR = trimTmp[1];
        }
        FileLog.d("VoiceLive: field: back with the chat (" + words.size() + " words, " + totalMs + " ms)");
        showField();
        if (fieldOverlay != null) {
            fieldOverlay.setListening(false);
            fieldOverlay.setPaused(true);
            fieldOverlay.setRevertShown(styleSrc != null);
            fieldOverlay.showNow();
            fieldOverlay.setLanguage(fieldLanguage);
            applySingleLanguage();
        }
        pushWords();
        AndroidUtilities.cancelRunOnUIThread(trimPoll);
        AndroidUtilities.runOnUIThread(trimPoll, 50);
        AndroidUtilities.cancelRunOnUIThread(watchdog);
        AndroidUtilities.runOnUIThread(watchdog, 250);
    }

    private void dispose(String reason, boolean hideOverlay) {
        if (state == IDLE && overlay == null && fieldOverlay == null) return;
        final boolean keep = field && state == PAUSED && host.hasVoiceDraft() && ("chat paused".equals(reason) || "destroy".equals(reason));
        if (field && state != IDLE && !keep) SAVED.remove(snapKey());
        if (state != IDLE) {
            FileLog.d("VoiceLive: dispose (" + reason + ") state=" + (state == LIVE ? "live" : state == REVIEW ? "review" : state == PAUSED ? "paused" : "buffering") + " chars=" + text.length()
                + " chunks=" + tapChunks);
        }
        state = IDLE;
        beforeStyle = null;
        AndroidUtilities.cancelRunOnUIThread(trimPoll);
        if (finishing != null) {
            finishing.cancel();
            finishing = null;
        }
        endEditing(true);
        if (keep) {
            if (finishing == null) commitSession();
            saveSnap();
        }
        frozen = null;
        styleSrc = null;
        styling = false;
        if (!(hideOverlay && fieldOverlay != null && fieldOverlay.isShown2())) host.setFieldMicLine(Float.NaN, 0);
        if (hideOverlay && fieldOverlay != null) fieldOverlay.hide();
        AndroidUtilities.cancelRunOnUIThread(reviewWatch);
        org.telegram.ui.Dictation.DictationAsr.removeListener(downloadsChanged);
        AndroidUtilities.cancelRunOnUIThread(watchdog);
        AndroidUtilities.cancelRunOnUIThread(tapCheck);
        stopAudio();
        if (hideOverlay && overlay != null) overlay.hide();
    }

    private void stopAudio() {
        VoiceLiveTap.clearSink(this);
        if (recognizer != null) {
            recognizer.cancel();
            recognizer = null;
        }
        if (audio != null) {
            audio.stop();
            audio = null;
        }
        resampler = null;
    }

    public void onDestroy() {
        dispose("destroy");
        if (overlay != null) {
            AndroidUtilities.removeFromParent(overlay);
            overlay = null;
        }
        if (fieldOverlay != null) {
            AndroidUtilities.removeFromParent(fieldOverlay);
            fieldOverlay = null;
        }
    }

    @Override
    public void onPcm(ByteBuffer buf, int len, int sampleRate, int source) {
        final DictationAudio a = audio;
        final VoiceLiveResampler r = resampler;
        if (a == null || r == null) return;
        tapRate = sampleRate;
        tapSource = source;
        tapChunks++;
        tapBytesIn += len;
        final int n = r.process(buf, len, sampleRate);
        if (r.factor() <= 0) {
            if (!tapWarnedRate) {
                tapWarnedRate = true;
                FileLog.w("VoiceLive: recorder rate " + sampleRate + " Hz isn't a multiple of 16 kHz: no transcript");
            }
            return;
        }
        if (n > 0) {
            tapBytesOut += n;
            a.push(r.output(), n);
        }
    }

    private static String sourceName(int s) {
        return s == VoiceLiveTap.SOURCE_V2 ? "AudioRecorderV2" : "none";
    }

    @Override
    public void onLevel(float level) {
        if (state != LIVE) return;
        if (field) {
            if (fieldOverlay != null) fieldOverlay.setLevel(level);
        } else if (overlay != null) overlay.setLevel(level);
    }

    @Override
    public void onText(String full) {
        onText(full, -1);
    }

    @Override
    public void onText(String full, int stable) {
        if (state != LIVE) return;
        text = full == null ? "" : full;
        if (overlay != null) overlay.setText(text, stable);
    }

    @Override
    public void onLanguage(String lang) {
        final String name = lang == null ? null : org.telegram.ui.Dictation.DictationController.shownName(lang);
        if (overlay != null && state == LIVE) overlay.setLanguage(name);
        if (fieldOverlay != null && field && state == LIVE) {
            fieldLanguage = name;
            fieldOverlay.setLanguage(name);
        }
    }

    private String fieldLanguage;

    private void applySingleLanguage() {
        final String single = org.telegram.ui.Dictation.DictationAsr.singleLanguage();
        if (single == null) return;
        final String name = org.telegram.ui.Dictation.DictationController.shownName(single);
        if (overlay != null) overlay.setLanguage(name);
        if (fieldOverlay != null && field) {
            fieldLanguage = name;
            fieldOverlay.setLanguage(name);
        }
    }

    private final Runnable downloadsChanged = () -> {
        if (state == LIVE) updatePlaceholder();
    };

    private void updatePlaceholder() {
        final long[] p = new long[2];
        final String ph = !org.telegram.ui.Dictation.DictationAsr.missingProgress(p) ? null
            : org.telegram.messenger.LocaleController.formatString(org.telegram.messenger.R.string.SpeechToTextDownloadingModels, Math.round(p[0] / 1048576.0), Math.max(1, Math.round(p[1] / 1048576.0)));
        if (overlay != null) overlay.setPlaceholder(ph);
        if (fieldOverlay != null && field) fieldOverlay.setPlaceholder(ph);
    }

    @Override
    public void onLanguageClick() {
        if (overlay == null || state != LIVE) return;
        final String[] langs = org.telegram.ui.Dictation.DictationAsr.languages();
        final java.util.ArrayList<CharSequence> names = new java.util.ArrayList<>();
        names.add(org.telegram.messenger.LocaleController.getString(org.telegram.messenger.R.string.SpeechToTextAutoDetect));
        final boolean auto = org.telegram.ui.Dictation.DictationAsr.isAutoDetect();
        int checked = auto ? 0 : -1;
        for (int i = 0; i < langs.length; i++) {
            names.add(org.telegram.ui.Dictation.DictationController.languageName(langs[i]));
            if (!auto && checked < 0 && org.telegram.ui.Dictation.DictationAsr.isLanguageEnabled(langs[i])) checked = i + 1;
        }
        final org.telegram.messenger.Utilities.Callback<Integer> onPick = i -> {
            if (i == 0) {
                org.telegram.ui.Dictation.DictationAsr.setAutoDetect(true);
                return;
            }
            final String lang = langs[i - 1];
            final org.telegram.ui.Dictation.DictationAsr.Model m = org.telegram.ui.Dictation.DictationAsr.modelOf(lang);
            final boolean needsDownload = m != null && !org.telegram.ui.Dictation.DictationAsr.isDownloaded(m);
            org.telegram.ui.Dictation.DictationAsr.selectLanguage(lang);
            org.telegram.ui.Dictation.DictationAsr.download(m, lang);
            if (needsDownload && state == LIVE && overlay != null) {
                text = "";
                overlay.restartText();
            }
            if (overlay != null) overlay.setLanguage(org.telegram.ui.Dictation.DictationController.shownName(lang));
            if (state == LIVE && recognizer != null) recognizer.setLanguage(lang);
            updatePlaceholder();
        };
        host.showLanguageMenu(overlay, names, checked, variants(langs, auto, onPick), onPick);
    }

    public static final class LangVariants {
        public final CharSequence subtitle;
        public final java.util.List<CharSequence> names;
        public final int checked;
        public final org.telegram.messenger.Utilities.Callback<Integer> onPick;

        LangVariants(CharSequence subtitle, java.util.List<CharSequence> names, int checked, org.telegram.messenger.Utilities.Callback<Integer> onPick) {
            this.subtitle = subtitle;
            this.names = names;
            this.checked = checked;
            this.onPick = onPick;
        }
    }

    private static java.util.List<LangVariants> variants(String[] langs, boolean auto, org.telegram.messenger.Utilities.Callback<Integer> onPick) {
        final java.util.ArrayList<LangVariants> out = new java.util.ArrayList<>();
        out.add(null);
        for (int i = 0; i < langs.length; i++) {
            final String lang = langs[i];
            final int row = i + 1;
            final org.telegram.ui.Dictation.DictationAsr.Model m = org.telegram.ui.Dictation.DictationAsr.modelOf(lang);
            final String[] v = m != null ? m.variants(lang) : new String[0];
            if (v.length < 2) {
                out.add(null);
                continue;
            }
            final String current = org.telegram.ui.Dictation.DictationAsr.variant(m, lang);
            final java.util.ArrayList<CharSequence> names = new java.util.ArrayList<>();
            int checked = -1;
            for (int j = 0; j < v.length; j++) {
                names.add(org.telegram.ui.Dictation.DictationController.variantFullName(v[j]));
                if (!auto && org.telegram.ui.Dictation.DictationAsr.isLanguageEnabled(lang) && v[j].equals(current)) checked = j;
            }
            out.add(new LangVariants(org.telegram.ui.Dictation.DictationController.variantName(current), names, checked, j -> {
                org.telegram.ui.Dictation.DictationAsr.setVariant(lang, v[j]);
                onPick.run(row);
            }));
        }
        return out;
    }

    @Override
    public void onSettingsClick() {
        if (state != LIVE) return;
        host.pauseRecording();
        host.openSpeechSettings();
    }

    @Override
    public void onStopped(String full, String error) {
        if (state != LIVE) return;
        if (full != null && !full.isEmpty()) text = full;
        recognizerDone = true;
        FileLog.d("VoiceLive: recogniser ended error=" + error + " chars=" + text.length() + " (the voice recording goes on)");
        recognizer = null;
        VoiceLiveTap.clearSink(this);
        audio = null;
        resampler = null;
        if (TextUtils.isEmpty(text.trim())) {
            if (overlay != null) overlay.hide();
        } else if (overlay != null) {
            overlay.setText(text);
            overlay.setListening(false);
        }
    }

    private void showOverlay() {
        final ViewGroup root = host.getRoot();
        if (root == null) return;
        if (overlay == null) {
            overlay = new VoiceLiveOverlay(context, host.getResourcesProvider(), this);
        }
        final View composer = host.getComposerChild();
        int index = composer != null && composer.getParent() == root ? root.indexOfChild(composer) : -1;
        if (overlay.getParent() != root || index >= 0 && root.indexOfChild(overlay) != index - 1) {
            AndroidUtilities.removeFromParent(overlay);
            index = composer != null && composer.getParent() == root ? root.indexOfChild(composer) : -1;
            if (index >= 0) {
                root.addView(overlay, index, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, android.view.Gravity.BOTTOM));
            } else {
                root.addView(overlay, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, android.view.Gravity.BOTTOM));
                FileLog.w("VoiceLive: composer isn't a direct child of the root: overlay on top");
            }
        }
        overlay.setAccent(host.getAccentColor());
        overlay.show();
        FileLog.d("VoiceLive: overlay shown at index " + root.indexOfChild(overlay) + "/" + root.getChildCount());
    }

    @Override
    public void onEditClick() {
        final String t = text.trim();
        if (t.isEmpty()) return;
        FileLog.d("VoiceLive: Edit: " + t.length() + " chars → field");
        host.applyEdit(t, flyToField("edit"));
    }

    @Override
    public void onSendClick() {
        final String t = text.trim();
        if (t.isEmpty()) return;
        FileLog.d("VoiceLive: Send: " + t.length() + " chars as text");
        host.applySend(t, flyToField("send"));
    }

    @Override
    public void onEditMenuClick(android.graphics.RectF anchor) {
        if (text.trim().isEmpty() || overlay == null) return;
        host.showAiStylesMenu(overlay, style -> {
            if (text.trim().isEmpty()) return;
            enterReview(style);
        });
    }

    private static final boolean FLY = false;

    private long flyToField(String reason) {
        if (!FLY) {
            dispose(reason, true);
            return 0;
        }
        final android.graphics.RectF field = new android.graphics.RectF();
        final boolean can = overlay != null && host.getFieldTextRect(field);
        dispose(reason, !can);
        if (!can) return 0;
        return overlay.flyTo(field, host.getFieldTextSize());
    }

    @Override
    public float getInputTop() {
        return host.getInputTopInRoot();
    }

    @Override
    public float getPauseCenterY() {
        return host.getPauseCenterYInRoot();
    }

    @Override
    public void onHidden() {
        if (overlay != null) {
            AndroidUtilities.removeFromParent(overlay);
            FileLog.d("VoiceLive: overlay removed");
        }
    }
}
