/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui;

import static org.telegram.ui.ActionBar.Theme.*;

import android.util.SparseIntArray;

import org.telegram.messenger.AndroidUtilities;

public final class FGPlainChatColors {

    private static final int WHITE = 0xFFFFFFFF;
    private static final int INK = 0xFF1A1D21;
    private static final int SURFACE = 0x1AFFFFFF;
    private static final int SECONDARY = 0x80FFFFFF;

    private FGPlainChatColors() {
    }

    public static void complete(SparseIntArray colors) {
        if (colors.indexOfKey(key_windowBackgroundWhite) < 0) return;
        final int background = colors.get(key_windowBackgroundWhite) | 0xFF000000;
        put(colors, background, key_chat_compact_fadeEdge);
        put(colors, background & 0x00FFFFFF | 0xA3000000, key_chat_compact_fadeMiddle);
        if (AndroidUtilities.computePerceivedBrightness(background) >= 0.5f) return;

        put(colors, 0, key_chat_compact_backgroundGradient, key_chat_compact_glassOutline, key_chat_compact_glassShadow,
                key_chat_compact_glassHairline, key_chat_compact_inputGlassOutline, key_chat_compact_buttonGlassOutline);
        put(colors, WHITE, key_chat_compact_topicSeparatorText, key_chat_compact_actionText, key_chat_compact_actionIcon,
                key_chat_compact_botButtonText, key_chat_compact_pullingDownText, key_chat_compact_topicEmptyText,
                key_chat_compact_progress, key_chat_compact_outCheck, key_chat_compact_outReplyLine, key_chat_compact_outReplyText,
                key_chat_compact_sideButtonIcon, key_chat_compact_inAudioDuration, key_chat_compact_inWaveform,
                key_chat_compact_inTranscribeButton, key_chat_compact_outTranscribeButton, key_chat_compact_spokenWord,
                key_chat_compact_outAccent, key_chat_compact_outAccentFill, key_chat_compact_reactionText,
                key_chat_compact_reactionBackgroundSelected);
        put(colors, SURFACE, key_chat_compact_actionBackground, key_chat_compact_outBackground, key_chat_compact_reactionBackground);
        put(colors, SECONDARY, key_chat_compact_outTimeText, key_chat_compact_replyText, key_chat_compact_outSecondaryText);
        put(colors, INK, key_chat_compact_outAccentIcon, key_chat_compact_reactionTextSelected);
        put(colors, 0x807D7F81, key_chat_compact_inTimeText);
        put(colors, 0x0DFFFFFF, key_chat_compact_outReplyBackground);
        put(colors, 0x4DFFFFFF, key_chat_compact_inWaveformBackground);
        put(colors, 0x1FFFFFFF, key_chat_compact_outAccentLight);
        put(colors, 0x33FFFFFF, key_chat_compact_outAccentBorder);
    }

    private static void put(SparseIntArray colors, int value, int... keys) {
        for (int key : keys) {
            if (colors.indexOfKey(key) < 0) colors.put(key, value);
        }
    }
}
