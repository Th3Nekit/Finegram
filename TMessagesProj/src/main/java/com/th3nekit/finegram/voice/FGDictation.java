/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.voice;

import android.content.Context;
import android.content.Intent;
import android.media.AudioFormat;
import android.os.Build;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import com.th3nekit.finegram.core.configs.FinegramChatsConfig;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;

import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.util.function.BooleanSupplier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;

public final class FGDictation {

    public interface Target {
        void onText(String text, boolean done);
        void onFailed();
    }

    private static final int RATE = 16000;
    private static final int MAX_SAMPLES = RATE * 120;
    private static final Object LOCK = new Object();
    private static short[] pcm = new short[RATE * 8];
    private static int count;
    private static int accSum, accCount;
    private static SpeechRecognizer live;

    private FGDictation() {
    }

    public static boolean enabled() {
        return FinegramChatsConfig.INSTANCE.getSwipeDictation();
    }

    public static void capture(ByteBuffer buffer, int length, boolean first, int sampleRate) {
        if (!enabled() || buffer == null || length <= 0) return;
        synchronized (LOCK) {
            if (first) {
                count = 0;
                accSum = 0;
                accCount = 0;
            }
            int factor = Math.max(1, Math.round(sampleRate / (float) RATE));
            int samples = Math.min(length, buffer.limit()) / 2;
            for (int i = 0; i < samples; i++) {
                accSum += buffer.getShort(i * 2);
                if (++accCount < factor) continue;
                if (count >= MAX_SAMPLES) return;
                if (count >= pcm.length) pcm = Arrays.copyOf(pcm, Math.min(MAX_SAMPLES, pcm.length * 2));
                pcm[count++] = (short) (accSum / accCount);
                accSum = 0;
                accCount = 0;
            }
        }
    }

    public static short[] take() {
        synchronized (LOCK) {
            short[] out = Arrays.copyOf(pcm, count);
            count = 0;
            return out;
        }
    }

    private static Intent intent() {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        Locale locale = LocaleController.getInstance().getCurrentLocale();
        if (locale == null) locale = Locale.getDefault();
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale.toLanguageTag());
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        return intent;
    }

    private static boolean hasLocal(Context context) {
        return Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context);
    }

    private static SpeechRecognizer create(Context context, boolean local) {
        if (local && Build.VERSION.SDK_INT >= 31) {
            return SpeechRecognizer.createOnDeviceSpeechRecognizer(context);
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) return null;
        return SpeechRecognizer.createSpeechRecognizer(context);
    }

    private static String first(Bundle bundle) {
        if (bundle == null) return null;
        ArrayList<String> list = bundle.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return list == null || list.isEmpty() ? null : list.get(0);
    }

    private static RecognitionListener listener(SpeechRecognizer recognizer, Target target, Runnable finish, BooleanSupplier retry) {
        return new RecognitionListener() {
            private boolean gotText, closed;

            private void close() {
                if (closed) return;
                closed = true;
                try {
                    recognizer.destroy();
                } catch (Throwable ignored) {
                }
                if (live == recognizer) live = null;
                if (finish != null) finish.run();
            }

            @Override public void onReadyForSpeech(Bundle params) { }
            @Override public void onBeginningOfSpeech() { }
            @Override public void onRmsChanged(float rmsdB) { }
            @Override public void onBufferReceived(byte[] buffer) { }
            @Override public void onEndOfSpeech() { }
            @Override public void onEvent(int eventType, Bundle params) { }

            @Override
            public void onPartialResults(Bundle partialResults) {
                String text = first(partialResults);
                if (text != null && !text.isEmpty()) {
                    gotText = true;
                    target.onText(text, false);
                }
            }

            @Override
            public void onResults(Bundle results) {
                String text = first(results);
                if (text != null && !text.isEmpty()) target.onText(text, true);
                else if (!gotText) target.onFailed();
                else target.onText(null, true);
                close();
            }

            @Override
            public void onError(int error) {
                if (closed) return;
                if (!gotText && retry != null && error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                    close();
                    if (!retry.getAsBoolean()) target.onFailed();
                    return;
                }
                if (!gotText) target.onFailed();
                else target.onText(null, true);
                close();
            }
        };
    }

    public static boolean recognize(Context context, short[] samples, Target target) {
        if (context == null || samples == null || samples.length < RATE / 4) return false;
        if (Build.VERSION.SDK_INT < 33) return listen(context, target);
        return recognize(context, samples, target, hasLocal(context));
    }

    private static boolean recognize(Context context, short[] samples, Target target, boolean local) {
        try {
            SpeechRecognizer recognizer = create(context, local);
            if (recognizer == null) return false;
            ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
            Intent intent = intent();
            intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, pipe[0]);
            intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1);
            intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT);
            intent.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, RATE);
            recognizer.setRecognitionListener(listener(recognizer, target, () -> {
                try {
                    pipe[0].close();
                } catch (Throwable ignored) {
                }
            }, local ? () -> recognize(context, samples, target, false) : null));
            recognizer.startListening(intent);
            new Thread(() -> {
                try (OutputStream out = new ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])) {
                    byte[] chunk = new byte[4096];
                    int filled = 0;
                    int total = samples.length + RATE * 6 / 10;
                    for (int i = 0; i < total; i++) {
                        short value = i < samples.length ? samples[i] : 0;
                        chunk[filled++] = (byte) (value & 0xff);
                        chunk[filled++] = (byte) ((value >> 8) & 0xff);
                        if (filled == chunk.length) {
                            out.write(chunk, 0, filled);
                            filled = 0;
                        }
                    }
                    if (filled > 0) out.write(chunk, 0, filled);
                } catch (Throwable e) {
                    FileLog.e(e);
                }
            }, "fg-dictation").start();
            AndroidUtilities.runOnUIThread(() -> {
                try {
                    recognizer.stopListening();
                } catch (Throwable ignored) {
                }
            }, Math.min(130_000L, samples.length * 1000L / RATE + 15_000L));
            return true;
        } catch (Throwable e) {
            FileLog.e(e);
            return false;
        }
    }

    public static boolean listen(Context context, Target target) {
        return listen(context, target, context != null && hasLocal(context));
    }

    private static boolean listen(Context context, Target target, boolean local) {
        if (context == null) return false;
        try {
            stopListening();
            SpeechRecognizer recognizer = create(context, local);
            if (recognizer == null) return false;
            live = recognizer;
            recognizer.setRecognitionListener(listener(recognizer, target, null, local ? () -> listen(context, target, false) : null));
            recognizer.startListening(intent());
            return true;
        } catch (Throwable e) {
            FileLog.e(e);
            return false;
        }
    }

    public static void stopListening() {
        SpeechRecognizer recognizer = live;
        if (recognizer == null) return;
        try {
            recognizer.stopListening();
        } catch (Throwable ignored) {
        }
    }
}
