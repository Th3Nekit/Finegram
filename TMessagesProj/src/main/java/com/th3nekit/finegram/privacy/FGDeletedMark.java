/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.privacy;

import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;

import com.th3nekit.finegram.core.configs.FinegramPrivacyConfig;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;

public final class FGDeletedMark {

    private FGDeletedMark() {
    }

    public static String normalizeText(String text) {
        if (text == null) return "";
        String value = text.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ').trim();
        int count = value.codePointCount(0, value.length());
        return count > 12 ? value.substring(0, value.offsetByCodePoints(0, 12)) : value;
    }

    public static String text(MessageObject message) {
        if (message == null || message.messageOwner == null) return "";
        if (!FGDeletedStore.isDeleted(message.currentAccount, message.getDialogId(), message.getId())) return "";
        final String mark = FinegramPrivacyConfig.INSTANCE.getCustomDeletedMark()
                ? normalizeText(FinegramPrivacyConfig.INSTANCE.getDeletedMarkText()) : "";
        return TextUtils.isEmpty(mark) ? LocaleController.getString(R.string.FG_Saved_Mark) : mark;
    }

    public static int color() {
        return FinegramPrivacyConfig.INSTANCE.getCustomDeletedMark() ? FinegramPrivacyConfig.INSTANCE.getDeletedMarkColor() : 0;
    }

    public static CharSequence decorate(MessageObject message, CharSequence time) {
        try {
            final String mark = text(message);
            if (mark.isEmpty()) return time;
            SpannableStringBuilder result = new SpannableStringBuilder(mark);
            final int color = color();
            if (color != 0) result.setSpan(new ForegroundColorSpan(color), 0, result.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (!TextUtils.isEmpty(time)) result.append(", ").append(time);
            return result;
        } catch (Throwable t) {
            return time;
        }
    }
}
