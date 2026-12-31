/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.preferences.cells;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.View;

import com.th3nekit.finegram.core.configs.FinegramAppearanceConfig;
import com.th3nekit.finegram.misc.Constants;

import org.telegram.messenger.MessageObject;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Cells.ThemePreviewMessagesCell;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.Premium.PremiumGradient;

@SuppressLint("ViewConstructor")
public final class MessageStylePreview extends ThemePreviewMessagesCell {

    public MessageStylePreview(Context context, BaseFragment fragment) {
        super(context, fragment.getParentLayout(), TYPE_PEER_COLOR_FINEGRAM);
        this.fragment = fragment;
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        refresh();
    }

    public static int nameColor(TLGen_User user) {
        if (!FinegramAppearanceConfig.INSTANCE.getReplyCustomColors()) return -1;
        return user != null && user.premium && UserObject.getColorId(user) != -1 ? UserObject.getColorId(user) : Constants.REPLY_BACKGROUND_COLOR_ID;
    }

    private static long patternEmoji(TLGen_User user) {
        if (!FinegramAppearanceConfig.INSTANCE.getReplyBackgroundEmoji()) return 0;
        return user != null && user.premium && UserObject.getEmojiId(user) != 0 ? UserObject.getEmojiId(user) : Constants.FG_EMOJI_ID;
    }

    public void rebind() {
        for (ChatMessageCell cell : getCells()) {
            final MessageObject message = cell == null ? null : cell.getMessageObject();
            if (message == null) continue;
            message.forceUpdate = true;
            cell.setMessageObject(message, null, false, false, false);
            message.forceUpdate = false;
            cell.requestLayout();
        }
        refresh();
    }

    public void refresh() {
        final TLGen_User user = UserConfig.getInstance(UserConfig.selectedAccount).getCurrentUser();
        for (ChatMessageCell cell : getCells()) {
            final MessageObject message = cell == null ? null : cell.getMessageObject();
            if (message == null) continue;
            message.overrideLinkColor = nameColor(user);
            message.overrideLinkPeerColor = FinegramAppearanceConfig.INSTANCE.getProfileBackgroundColor() && user != null
                    && user.color instanceof TLRPC.TL_peerColorCollectible ? (TLRPC.TL_peerColorCollectible) user.color : null;
            message.overrideLinkEmoji = patternEmoji(user);
            cell.setAvatar(message);

            if (cell.currentNameStatusDrawable == null) {
                cell.currentNameStatusDrawable = new AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable(this, dp(26));
            }
            final Long status = user == null ? null : UserObject.getEmojiStatusDocumentId(user.emoji_status);
            if (FinegramAppearanceConfig.INSTANCE.getDisablePremiumStatuses()) {
                cell.currentNameStatusDrawable.set((Drawable) null, false);
            } else if (status != null) {
                cell.currentNameStatusDrawable.set(status, false);
                cell.currentNameStatusDrawable.play();
            } else {
                cell.currentNameStatusDrawable.set(PremiumGradient.getInstance().premiumStarDrawableMini, false);
            }
            cell.invalidate();
        }
    }
}
