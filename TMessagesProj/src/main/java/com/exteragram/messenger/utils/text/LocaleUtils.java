/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.exteragram.messenger.utils.text;

import android.content.Context;
import android.text.SpannableStringBuilder;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.MessageObject;

public final class LocaleUtils {

    private LocaleUtils() {
    }

    public static String getAppName() {
        final Context context = ApplicationLoader.applicationContext;
        if (context != null) {
            final CharSequence label = context.getApplicationInfo().loadLabel(context.getPackageManager());
            if (label != null && label.length() > 0) {
                return label.toString();
            }
        }
        return "Finegram";
    }

    public static CharSequence fullyFormatText(CharSequence text) {
        if (text == null) {
            return null;
        }
        final SpannableStringBuilder builder = new SpannableStringBuilder(text);
        MessageObject.addLinks(false, builder, true, false);
        return builder;
    }

    public static CharSequence formatWithUsernames(CharSequence text) {
        if (text == null) {
            return null;
        }
        final SpannableStringBuilder builder = new SpannableStringBuilder(text);
        MessageObject.addUrlsByPattern(false, builder, false, 0, 0, false);
        return builder;
    }
}
