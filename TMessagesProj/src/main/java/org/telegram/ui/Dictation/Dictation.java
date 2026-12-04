
package org.telegram.ui.Dictation;

import android.content.Context;

import org.telegram.messenger.MessagesController;

public final class Dictation {

    public static final String KEY = "design_dictation_mode";

    public static final int MODE_OFF = 0;
    public static final int MODE_ON = 1;
    public static final int MODE_SIMULATED = 2;

    private Dictation() {}

    public static int getMode() {
        return MessagesController.getGlobalMainSettings().getInt(KEY, MODE_ON) == MODE_SIMULATED ? MODE_SIMULATED : MODE_ON;
    }

    public static void setMode(int mode) {
        MessagesController.getGlobalMainSettings().edit().putInt(KEY, mode).apply();
    }


    public static boolean canReplaceVoice(Context context) {
        if (context == null || !DictationAsr.isSupported()) return false;
        final java.util.ArrayList<String> langs = new java.util.ArrayList<>();
        for (String tag : DictationLanguages.keyboard(context)) {
            final String l = java.util.Locale.forLanguageTag(tag).getLanguage();
            if (!android.text.TextUtils.isEmpty(l) && !langs.contains(l)) langs.add(l);
        }
        if (langs.size() > 1) langs.remove("en");
        for (String l : langs) {
            if (DictationAsr.modelOf(l) != null) return true;
        }
        return false;
    }


    public static void refreshModels() {
        if (!DictationModels.hasModels()) DictationModels.refresh();
    }

    public static boolean isEnabled() {
        return DictationAsr.isUsable();
    }

    public static boolean isSimulated() {
        return getMode() == MODE_SIMULATED;
    }

    public static String modeTitle() {
        switch (getMode()) {
            case MODE_SIMULATED: return "Simulated";
            default: return "On";
        }
    }
}
