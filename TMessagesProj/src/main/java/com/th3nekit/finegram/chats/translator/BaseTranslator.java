/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 *
 * Based on Cherrygram (Copyright github.com/arsLan4k1390, 2022-2026),
 * itself based on Telegram for Android (github.com/DrKLO/Telegram).
 */

package com.th3nekit.finegram.chats.translator;

import android.os.SystemClock;
import android.util.LruCache;

import androidx.annotation.Nullable;
import androidx.core.util.Pair;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.tgnet.TLRPC;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.th3nekit.finegram.core.FinegramLogger;
import com.th3nekit.finegram.core.configs.FinegramMessagesConfig;

abstract public class BaseTranslator {

    protected final LruCache<Pair<Object, String>, Result> cache = new LruCache<>(200);

    protected static final ThreadPoolExecutor executor = new ThreadPoolExecutor(8, 8, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>());

    static {
        executor.allowCoreThreadTimeOut(true);
    }

    private static final int MAX_ATTEMPTS = 4;
    private static final long RETRY_DELAY_MS = 400;

    protected volatile String token;

    abstract protected Result singleTranslate(Object query, String tl) throws Exception;

    protected ArrayList<Result> multiTranslate(ArrayList<Object> translations, String tl) throws Exception {
        int count = translations.size();
        final CountDownLatch semaphore = new CountDownLatch(count);
        final ArrayList<Result> results = new ArrayList<>(Collections.nCopies(count, null));
        AtomicReference<Exception> exception = new AtomicReference<>();
        for (int i = 0; i < count; i++) {
            final int j = i;
            executor.execute(() -> {
                try {
                    for (int attempt = 1; exception.get() == null; attempt++) {
                        try {
                            results.set(j, preProcessTranslation(translations.get(j), tl));
                            break;
                        } catch (Http429Exception | UnsupportedOperationException e) {
                            exception.set(e);
                        } catch (Exception e) {
                            if (attempt >= MAX_ATTEMPTS) {
                                exception.set(e);
                            } else {
                                SystemClock.sleep(RETRY_DELAY_MS << (attempt - 1));
                            }
                        }
                    }
                } catch (Throwable e) {
                    exception.set(new Exception(e));
                } finally {
                    semaphore.countDown();
                }
            });
        }
        semaphore.await();
        if (exception.get() != null) {
            throw exception.get();
        }
        return results;
    }

    abstract public List<String> getTargetLanguages();

    public String convertLanguageCode(String language, String country) {
        return language;
    }

    public static String stringFromTranslation(Object translation) throws UnsupportedOperationException {
        if (translation instanceof TLRPC.TL_textWithEntities) {
            return ((TLRPC.TL_textWithEntities) translation).text;
        } else if (translation instanceof CharSequence) {
            return translation.toString();
        }
        throw new UnsupportedOperationException("Unsupported translation result type");
    }

    protected String getTopLanguage(ArrayList<Result> results) {
        Map<String, Long> topLanguages = results.stream()
                .map(result -> result.sourceLanguage)
                .filter(Objects::nonNull)
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
        Map.Entry<String, Long> mostUsedLanguage = topLanguages.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .orElse(null);
        if (mostUsedLanguage != null) {
            return mostUsedLanguage.getKey();
        } else {
            return null;
        }
    }

    protected Result preProcessTranslation(Object query, String toLang) throws Exception {
        Pair<Object, String> key = new Pair<>(query, toLang);
        Result cacheRes = cache.get(key);
        if (cacheRes != null) {
            return cacheRes;
        }
        Result resTranslation = null;
        if (query instanceof CharSequence || query instanceof TLRPC.TL_textWithEntities) {
            resTranslation = singleTranslate(query, toLang);
        }
        if (resTranslation != null) {
            cache.put(key, resTranslation);
            return resTranslation;
        }
        throw new UnsupportedOperationException("Unsupported translation query: " + query.getClass().getSimpleName());
    }

    public void startTask(ArrayList<Object> translations, String toLang, Translator.MultiTranslateCallBack translateCallBack, String token) {
        new Thread() {
            @Override
            public void run() {
                try {
                    BaseTranslator.this.token = token;
                    ArrayList<Result> results = multiTranslate(translations, toLang);
                    AndroidUtilities.runOnUIThread(() -> translateCallBack.onSuccess(null, results));
                } catch (Exception e) {
                    FinegramLogger.e(e);
                    AndroidUtilities.runOnUIThread(() -> translateCallBack.onSuccess(e, null));
                }
            }
        }.start();
    }

    public boolean supportLanguage(String language) {
        return getTargetLanguages().contains(language);
    }

    public String getCurrentAppLanguage() {
        String toLang;
        Locale locale = LocaleController.getInstance().getCurrentLocale();
        toLang = convertLanguageCode(locale.getLanguage(), locale.getCountry());
        if (!supportLanguage(toLang)) {
            toLang = convertLanguageCode("en", null);
        }
        return toLang;
    }

    public String getTargetLanguage(String language) {
        String toLang;
        if (language.equals("app")) {
            toLang = getCurrentAppLanguage();
        } else {
            toLang = language;
        }
        return toLang;
    }

    public String getCurrentTargetLanguage() {
        return getTargetLanguage(FinegramMessagesConfig.INSTANCE.getTranslationTarget());
    }

    public String getCurrentTargetKeyboardLanguage() {
        return getTargetLanguage(FinegramMessagesConfig.INSTANCE.getTranslationKeyboardTarget());
    }

    public static class Http429Exception extends IOException {
    }

    public static class Result {
        public Object translation;
        @Nullable
        public Object additionalInfo;
        @Nullable
        public String sourceLanguage;

        public Result(Object translation, @Nullable String sourceLanguage) {
            this(translation, null, sourceLanguage);
        }

        public Result(Object translation, @Nullable Object additionalInfo, @Nullable String sourceLanguage) {
            this.translation = translation;
            this.additionalInfo = additionalInfo;
            this.sourceLanguage = sourceLanguage;
        }
    }

    public static class AdditionalObjectTranslation {
        public Object translation;
        public Object additionalInfo;
        public int messagesCount;
    }
}
