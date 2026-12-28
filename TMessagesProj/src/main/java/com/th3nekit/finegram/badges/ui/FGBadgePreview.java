/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.badges.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.FrameLayout;

import com.th3nekit.finegram.badges.FGBadge;
import com.th3nekit.finegram.badges.FGBadges;
import com.th3nekit.finegram.core.configs.FinegramAppearanceConfig;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.SimpleTextView;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.LayoutHelper;

import java.util.Collections;
import java.util.List;

@SuppressLint("ViewConstructor")
final class FGBadgePreview extends FrameLayout {

    static final int HEIGHT = 164;

    private final BackupImageView avatar;
    private final AvatarDrawable placeholder = new AvatarDrawable();
    private final SimpleTextView name;
    private final SimpleTextView status;
    private final Theme.ResourcesProvider resourcesProvider;

    FGBadgePreview(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        avatar = new BackupImageView(context);
        avatar.setRoundRadius(dp(34));
        addView(avatar, LayoutHelper.createFrame(68, 68, Gravity.TOP | Gravity.CENTER_HORIZONTAL, 0, 18, 0, 0));
        name = new SimpleTextView(context);
        name.setTextSize(20);
        name.setTypeface(AndroidUtilities.bold());
        name.setGravity(Gravity.CENTER);
        addView(name, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 32, Gravity.TOP, 20, 94, 20, 0));
        status = new SimpleTextView(context);
        status.setTextSize(15);
        status.setGravity(Gravity.CENTER);
        addView(status, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 24, Gravity.TOP, 20, 126, 20, 0));
        updateColors();
    }

    void updateColors() {
        name.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
        status.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourcesProvider));
    }

    void bind(int account, TLObject peer, String title, List<FGBadge> badges, String nick) {
        updateColors();
        String text = title;
        if (peer instanceof TLRPC.User) {
            placeholder.setInfo(account, (TLRPC.User) peer);
            text = UserObject.getUserName((TLRPC.User) peer);
        } else if (peer instanceof TLRPC.Chat) {
            placeholder.setInfo(account, (TLRPC.Chat) peer);
            text = ((TLRPC.Chat) peer).title;
        } else {
            placeholder.setInfo(0, TextUtils.isEmpty(title) ? "?" : title, null);
        }
        if (peer != null) avatar.setForUserOrChat(peer, placeholder);
        else avatar.setImageDrawable(placeholder);
        final List<FGBadge> visible = FGBadges.visible(badges);
        final FGBadge inName = FGBadges.nickBadge(badges, nick);
        final List<FGBadge> named = inName == null ? Collections.emptyList() : Collections.singletonList(inName);
        name.setText(FGBadges.name(text, named, name), true);
        final CharSequence online = LocaleController.getString(R.string.Online);
        status.setText(!visible.equals(named) && FinegramAppearanceConfig.INSTANCE.getBadgeUnderName()
                ? FGBadges.name(online, visible, status) : online, true);
    }
}
