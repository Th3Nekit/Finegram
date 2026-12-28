/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 *
 * Based on Cherrygram (Copyright github.com/arsLan4k1390, 2022-2026),
 * itself based on Telegram for Android (github.com/DrKLO/Telegram).
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.chats.gemini;

import static org.telegram.messenger.LocaleController.getString;
import static com.th3nekit.finegram.chats.gemini.GeminiResultsBottomSheet.capitalFirst;
import static com.th3nekit.finegram.chats.gemini.GeminiResultsBottomSheet.languageName;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.google.ai.client.generativeai.GenerativeModel;
import com.google.ai.client.generativeai.java.GenerativeModelFutures;
import com.google.ai.client.generativeai.type.BlobPart;
import com.google.ai.client.generativeai.type.BlockThreshold;
import com.google.ai.client.generativeai.type.Content;
import com.google.ai.client.generativeai.type.GenerateContentResponse;
import com.google.ai.client.generativeai.type.GenerationConfig;
import com.google.ai.client.generativeai.type.GoogleGenerativeAIException;
import com.google.ai.client.generativeai.type.HarmCategory;
import com.google.ai.client.generativeai.type.Part;
import com.google.ai.client.generativeai.type.SafetySetting;
import com.google.common.util.concurrent.FutureCallback;
import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.Bulletin;
import org.telegram.ui.Components.BulletinFactory;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import com.th3nekit.finegram.core.FinegramLogger;
import com.th3nekit.finegram.core.configs.FinegramMessagesConfig;

public class GeminiSDKImplementation {

    public interface TranscriptionResult {
        void onText(String text);

        void onError(String message);
    }

    public static Runnable transcribe(File mediaFile, TranscriptionResult result) {
        final AtomicBoolean cancelled = new AtomicBoolean();
        final AtomicReference<ListenableFuture<GenerateContentResponse>> request = new AtomicReference<>();
        Utilities.globalQueue.postRunnable(() -> {
            if (cancelled.get()) return;
            try {
                GenerationConfig.Builder config = new GenerationConfig.Builder();
                config.temperature = 0f;
                config.maxOutputTokens = 8192;
                GenerativeModel gm = new GenerativeModel(
                        FinegramMessagesConfig.INSTANCE.getGeminiModelName(),
                        FinegramMessagesConfig.INSTANCE.getGeminiApiKey(),
                        config.build(),
                        safetySettings()
                );
                ListenableFuture<GenerateContentResponse> future = GenerativeModelFutures.from(gm)
                        .generateContent(buildContent("", mediaFile, false, false, true, false));
                request.set(future);
                if (cancelled.get()) {
                    future.cancel(true);
                    return;
                }
                Futures.addCallback(future, new FutureCallback<>() {
                    @Override
                    public void onSuccess(GenerateContentResponse response) {
                        if (cancelled.get()) return;
                        String text = null;
                        try {
                            text = response.getText();
                        } catch (Exception e) {
                            FinegramLogger.e(e);
                        }
                        if (TextUtils.isEmpty(text) || text.strip().isEmpty()) {
                            result.onError(getString(R.string.UnknownError));
                        } else {
                            result.onText(text.strip());
                        }
                    }

                    @Override
                    public void onFailure(@NonNull Throwable t) {
                        if (cancelled.get()) return;
                        FinegramLogger.e(t);
                        String message = GoogleGenerativeAIException.Companion.from(t).getMessage();
                        result.onError(TextUtils.isEmpty(message) ? getString(R.string.UnknownError) : message);
                    }
                }, AndroidUtilities::runOnUIThread);
            } catch (Exception e) {
                FinegramLogger.e(e);
                AndroidUtilities.runOnUIThread(() -> {
                    if (!cancelled.get()) result.onError(getString(R.string.UnknownError));
                });
            }
        });
        return () -> {
            cancelled.set(true);
            ListenableFuture<GenerateContentResponse> future = request.get();
            if (future != null) future.cancel(true);
        };
    }

    private static ArrayList<SafetySetting> safetySettings() {
        ArrayList<SafetySetting> settings = new ArrayList<>();
        settings.add(new SafetySetting(HarmCategory.HARASSMENT, BlockThreshold.NONE));
        settings.add(new SafetySetting(HarmCategory.HATE_SPEECH, BlockThreshold.NONE));
        settings.add(new SafetySetting(HarmCategory.SEXUALLY_EXPLICIT, BlockThreshold.NONE));
        settings.add(new SafetySetting(HarmCategory.DANGEROUS_CONTENT, BlockThreshold.NONE));
        return settings;
    }

    public static void initGeminiConfig(
            BaseFragment baseFragment,
            ChatActivity chatActivity,
            CharSequence inputText, boolean translateText, boolean summarize,
            File mediaFile,
            boolean ocr, boolean transcribe
    ) {

        if (baseFragment == null || baseFragment.getParentActivity() == null || baseFragment.getContext() == null) return;

        GenerationConfig.Builder configBuilder = new GenerationConfig.Builder();
        configBuilder.temperature = (float) FinegramMessagesConfig.INSTANCE.getGeminiTemperatureValue() / 10;
        configBuilder.topK = 10;
        configBuilder.topP = 0.5f;
        configBuilder.maxOutputTokens = 4096;

        createGenerativeModel(
                configBuilder,
                safetySettings(),
                baseFragment,
                chatActivity,
                inputText, translateText, summarize,
                mediaFile,
                ocr, transcribe
        );

    }

    private static void createGenerativeModel(
            GenerationConfig.Builder configBuilder,
            ArrayList<SafetySetting> safetySettings,
            BaseFragment baseFragment,
            ChatActivity chatActivity,
            CharSequence inputText, boolean translateText, boolean summarize,
            File mediaFile,
            boolean ocr, boolean transcribe
    ) {

        GenerativeModel gm = new GenerativeModel(
                FinegramMessagesConfig.INSTANCE.getGeminiModelName(),
                FinegramMessagesConfig.INSTANCE.getGeminiApiKey(),
                configBuilder.build(),
                safetySettings
        );

        generateContent(
                gm,
                baseFragment,
                chatActivity,
                inputText, translateText, summarize,
                mediaFile,
                ocr, transcribe
        );

    }

    private static void generateContent(
            GenerativeModel gm,
            BaseFragment baseFragment,
            ChatActivity chatActivity,
            CharSequence inputText, boolean translateText, boolean summarize,
            File mediaFile,
            boolean ocr, boolean transcribe
    ) {

        AlertDialog progressDialog = new AlertDialog(
                baseFragment.getParentActivity(),
                AlertDialog.ALERT_TYPE_SPINNER,
                baseFragment.getResourceProvider()
        );

        AndroidUtilities.runOnUIThread(() -> {
            try {
                if (!baseFragment.getParentActivity().isFinishing()) progressDialog.show();
            } catch (Exception e) {
                FinegramLogger.e(e);
            }
        });

        final AtomicBoolean dismissed = new AtomicBoolean();
        final AtomicReference<ListenableFuture<GenerateContentResponse>> request = new AtomicReference<>();
        progressDialog.setOnDismissListener(dialogInterface -> {
            dismissed.set(true);
            shutdownGeminiSDK(request.get());
        });
        Executor executor = ContextCompat.getMainExecutor(baseFragment.getContext());
        Utilities.globalQueue.postRunnable(() -> {
            if (dismissed.get()) return;
            final boolean image = isImage(mediaFile);
            try {
                Content content = buildContent(inputText, mediaFile, ocr, translateText, transcribe, summarize);
                ListenableFuture<GenerateContentResponse> response = GenerativeModelFutures.from(gm).generateContent(content);
                request.set(response);
                if (dismissed.get()) {
                    shutdownGeminiSDK(response);
                    return;
                }
                receive(response, progressDialog, baseFragment, chatActivity, translateText, summarize, image, ocr, transcribe, executor);
            } catch (Throwable e) {
                FinegramLogger.e(e);
                AndroidUtilities.runOnUIThread(() -> {
                    dismissProgress(progressDialog);
                    BulletinFactory.global().createErrorBulletin(getString(R.string.UnknownError), baseFragment.getResourceProvider()).show();
                });
            }
        });
    }

    private static void dismissProgress(AlertDialog progressDialog) {
        try {
            if (progressDialog.isShowing()) progressDialog.dismiss();
        } catch (Exception e) {
            FinegramLogger.e(e);
        }
    }

    private static boolean isImage(File file) {
        if (file == null || !file.exists()) return false;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        return options.outWidth > 0 && options.outHeight > 0;
    }

    private static void receive(
            ListenableFuture<GenerateContentResponse> response, AlertDialog progressDialog,
            BaseFragment baseFragment, ChatActivity chatActivity,
            boolean translateText, boolean summarize, boolean image, boolean ocr, boolean transcribe,
            Executor executor
    ) {
        Futures.addCallback(response, new FutureCallback<>() {
            @Override
            public void onSuccess(GenerateContentResponse result) {
                dismissProgress(progressDialog);
                String answer = null;
                try {
                    answer = result.getText();
                } catch (Exception e) {
                    FinegramLogger.e(e);
                }
                if (answer == null || answer.strip().isEmpty()) {
                    BulletinFactory.global().createErrorBulletin(getString(R.string.UnknownError), baseFragment.getResourceProvider()).show();
                } else {
                    String resultText = answer.strip();
                    FinegramLogger.i(() -> "успешный ответ: " + resultText);
                    if (translateText || transcribe || summarize || image || ocr) {
                        int subtitle = getBottomSheetSubtitle(translateText, transcribe, summarize, image, ocr);
                        GeminiResultsBottomSheet.showAlert(baseFragment, chatActivity, resultText, subtitle);
                    } else {
                        BulletinFactory.global()
                                .createSuccessBulletin(getString(R.string.YourPasswordSuccess), baseFragment.getResourceProvider())
                                .setDuration(Bulletin.DURATION_SHORT)
                                .show();

                        if (chatActivity != null && chatActivity.getChatActivityEnterView() != null && chatActivity.getChatActivityEnterView().getEditField() != null) {
                            chatActivity.getChatActivityEnterView().getEditField().setText(resultText);
                        }
                    }
                }
            }

            @Override
            public void onFailure(@NonNull Throwable t) {
                FinegramLogger.e(t);

                if (response.isCancelled()) return;
                GoogleGenerativeAIException ex = GoogleGenerativeAIException.Companion.from(t);
                dismissProgress(progressDialog);
                if (ex.getMessage() != null && ex.getMessage().contains("Unexpected")) {
                    AndroidUtilities.runOnUIThread(() -> {
                        if (baseFragment.getParentActivity() != null && !baseFragment.getParentActivity().isFinishing()) {
                            new AlertDialog.Builder(baseFragment.getContext(), AlertDialog.ALERT_TYPE_MESSAGE, baseFragment.getResourceProvider())
                                    .setTitle(getString(R.string.CP_GeminiAI_Header))
                                    .setMessage(ex.getMessage())
                                    .setPositiveButton(getString(R.string.OK), null)
                                    .create()
                                    .show();
                        }
                    });
                } else {
                    BulletinFactory.global()
                            .createErrorBulletin(TextUtils.isEmpty(ex.getMessage()) ? getString(R.string.UnknownError) : ex.getMessage(), baseFragment.getResourceProvider())
                            .setDuration(Bulletin.DURATION_SHORT)
                            .show();

                }

            }
        }, executor);

    }

    private static Content buildContent(
            CharSequence inputText,
            File mediaFile,
            boolean ocr,
            boolean translateText,
            boolean transcribe,
            boolean summarize) {

        Content.Builder content = new Content.Builder();

        Bitmap inputBitmap = getBitmapFromFile(mediaFile);

        if (inputBitmap != null || ocr) {
            String imagePrompt;

            if (ocr) {
                imagePrompt = "You are an OCR assistant. Extract and return only the exact text written in the image. " +
                        "Preserve the original language and formatting as much as possible. " +
                        "Do not translate, interpret, or explain the text. Output only the plain extracted text, without any introductions or extra words.";
                content.addText(imagePrompt);
            } else {
                String lang = LocaleController.getInstance().getCurrentLocale().getLanguage();
                imagePrompt = "Describe the content of the image clearly and concisely in the " + lang + " language. " +
                        "Focus on the main objects, people, or scene. Do not add any explanations or introductions. " +
                        "Output only the description.";
                content.addText(imagePrompt);
            }

            if (inputBitmap == null) throw new IllegalStateException("image");
            content.addImage(inputBitmap);

            FinegramLogger.d(() -> "промпт: " + imagePrompt);
        } else if (translateText) {
            String lang = capitalFirst(languageName(FinegramMessagesConfig.INSTANCE.getTranslationTargetGemini()));
            String translationPrompt = "You are a professional translator. Translate all input text into " +
                    lang + " accurately and naturally, preserving the original meaning, tone, and context. " +
                    "Do not add explanations or comments. Just return the translated text without any introduction or closing phrases. " +
                    "Here is the text to translate into " + lang + ": " + inputText;
            content.addText(translationPrompt);

            FinegramLogger.d(() -> "промпт: " + translationPrompt);
        } else if (transcribe) {
            byte[] audioBytes = readBytesCompat(mediaFile);
            boolean video = mediaFile.getName().toLowerCase(Locale.ROOT).endsWith(".mp4");
            Part audioPart = new BlobPart(video ? "video/mp4" : "audio/ogg", audioBytes);

            String voiceToTextPrompt;

            if (summarize) {
                voiceToTextPrompt = "You are an assistant that transcribes and then summarizes spoken content. " +
                        "First, accurately and fully transcribe the voice message, keeping the original language. " +
                        "Then, briefly summarize the transcribed text in the same language. " +
                        "Output only the final summary. Do not include the full transcription, " +
                        "and do not add any extra words like 'Summary' or 'Transcription'. " +
                        "Do not explain or comment. The output must be plain and concise.";
            } else {
                voiceToTextPrompt = "You are a speech-to-text transcriber. Accurately transcribe the spoken content from the provided audio without translating it. " +
                        "Keep the original language of the speaker. Do not explain or comment on the content. " +
                        "Return only the plain transcribed text, without any headers, summaries, or formatting.";
            }

            content.addText(voiceToTextPrompt);
            content.addPart(audioPart);

            FinegramLogger.d(() -> "промпт: " + voiceToTextPrompt);
        } else {
            String textPrompt;
            if (summarize) {
                String summarizeString = "Summarize the following text briefly and clearly in the same language it is written in. " +
                        "Do not include any introductions, labels, or closing remarks. " +
                        "Return only the summary as plain text. The text to summarize:";
                textPrompt = summarizeString + inputText.toString();
            } else {
                String systemPrompt = FinegramMessagesConfig.INSTANCE.getGeminiSystemPrompt();
                textPrompt = systemPrompt + " " + inputText;
            }

            content.addText(textPrompt);

            FinegramLogger.d(() -> "промпт: " + textPrompt);
        }

        return content.build();
    }

    public static void injectGeminiForMedia(
            BaseFragment baseFragment,
            ChatActivity chatActivity,
            MessageObject messageObject,
            boolean isOCR,
            boolean transcribe,
            boolean summarize
    ) {
        File mediaFile = getMediaFile(messageObject, baseFragment);
        if (mediaFile != null && mediaFile.exists()) {
            initGeminiConfig(
                    baseFragment,
                    chatActivity,
                    "", false, summarize,
                    mediaFile,
                    isOCR, transcribe
            );
            if ((transcribe || summarize) && !messageObject.isOut() && messageObject.isContentUnread()) baseFragment.getMessagesController().markMessageContentAsRead(messageObject);
        } else {
            showDownloadAlert(baseFragment);
        }
    }

    public static File getMediaFile(MessageObject messageObject, BaseFragment baseFragment) {
        File file = null;
        if (!TextUtils.isEmpty(messageObject.messageOwner.attachPath)) {
            file = new File(messageObject.messageOwner.attachPath);
            if (!file.exists()) {
                file = null;
            }
        }
        if (file == null) {
            file = FileLoader.getInstance(baseFragment.getCurrentAccount()).getPathToMessage(messageObject.messageOwner, false, true);
        }
        if (file != null && !file.exists()) {
            file = FileLoader.getInstance(baseFragment.getCurrentAccount()).getPathToMessage(messageObject.messageOwner, true, true);
        }
        return file;
    }

    private static int getBottomSheetSubtitle(boolean translateText, boolean transcribe, boolean summarize, boolean image, boolean ocr) {
        if (summarize) return GeminiResultsBottomSheet.GEMINI_TYPE_SUMMARIZE;
        if (translateText) return GeminiResultsBottomSheet.GEMINI_TYPE_TRANSLATE;
        if (transcribe) return GeminiResultsBottomSheet.GEMINI_TYPE_TRANSCRIBE;
        if (image && !ocr) return GeminiResultsBottomSheet.GEMINI_TYPE_EXPLANATION;
        if (ocr) return GeminiResultsBottomSheet.GEMINI_TYPE_OCR;
        return 0;
    }

    private static Bitmap getBitmapFromFile(File file) {
        if (file != null && file.exists()) {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), options);
            if (options.outWidth <= 0 || options.outHeight <= 0) return null;
            options.inJustDecodeBounds = false;
            options.inSampleSize = 1;
            while (Math.max(options.outWidth, options.outHeight) / (options.inSampleSize * 2) >= 1600) options.inSampleSize *= 2;
            return BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        } else {
            return null;
        }
    }

    private static byte[] readBytesCompat(File file) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (FileInputStream fis = new FileInputStream(file)) {
            byte[] data = new byte[4096];
            int nRead;
            while ((nRead = fis.read(data, 0, data.length)) != -1) {
                buffer.write(data, 0, nRead);
            }
        } catch (IOException e) {
            FinegramLogger.e(e);
            return null;
        }
        return buffer.toByteArray();
    }

    private static void shutdownGeminiSDK(ListenableFuture<GenerateContentResponse> response) {
        if (response != null && !response.isCancelled()) {
            response.cancel(true);
        }
    }

    private static void showDownloadAlert(BaseFragment baseFragment) {
        AlertDialog.Builder builder = new AlertDialog.Builder(baseFragment.getParentActivity(), baseFragment.getResourceProvider());
        builder.setTitle(getString(R.string.CP_GeminiAI_Header));
        builder.setPositiveButton(getString(R.string.OK), null);
        builder.setMessage(getString(R.string.PleaseDownload));
        baseFragment.showDialog(builder.create());
    }

}
