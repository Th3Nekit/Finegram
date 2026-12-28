/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 *
 * Based on Cherrygram (Copyright github.com/arsLan4k1390, 2022-2026),
 * itself based on Telegram for Android (github.com/DrKLO/Telegram).
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.helpers;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.widget.TextView;

import com.google.gson.Gson;

import org.telegram.PhoneFormat.PhoneFormat;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BaseController;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.browser.Browser;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_account;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.EmojiPacksAlert;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.TypefaceSpan;
import org.telegram.ui.PeerColorActivity;
import org.telegram.ui.Stories.ChannelBoostUtilities;

import java.util.ArrayList;

import com.th3nekit.finegram.core.FinegramLogger;
import com.th3nekit.finegram.core.configs.FinegramAppearanceConfig;
import com.th3nekit.finegram.core.helpers.FGResourcesHelper;

public class ProfileActivityHelper extends BaseController {

    private static final ProfileActivityHelper[] Instance = new ProfileActivityHelper[UserConfig.MAX_ACCOUNT_COUNT];

    public ProfileActivityHelper(int num) {
        super(num);
    }

    public static ProfileActivityHelper getInstance(int num) {
        ProfileActivityHelper localInstance = Instance[num];
        if (localInstance == null) {
            synchronized (ProfileActivityHelper.class) {
                localInstance = Instance[num];
                if (localInstance == null) {
                    Instance[num] = localInstance = new ProfileActivityHelper(num);
                }
            }
        }
        return localInstance;
    }

    public final static int OPTION_RESTART = 1000;
    public final static int OPTION_BOOST_CHANNEL = 1001;
    public final static int OPTION_GET_PROFILE_BACKGROUND = 1002;
    public final static int OPTION_APPLY_PROFILE_BACKGROUND = 1003;
    public final static int OPTION_USER_INFO = 1004;

    public void injectFinegramFeats(ActionBarMenuItem otherItem, TLRPC.User user, TLRPC.EncryptedChat currentEncryptedChat, boolean isBot) {
        long emojiDocumentId = UserObject.getProfileEmojiId(user);
        if (!UserObject.isUserSelf(user) && currentEncryptedChat == null && !isBot && MessagesController.PeerColor.fromCollectible(user.emoji_status) == null) {
            otherItem.addColoredGap();

            if (emojiDocumentId != 0
                    && FinegramAppearanceConfig.INSTANCE.getProfileBackgroundEmoji()
            ) {
                otherItem.addSubItem(ProfileActivityHelper.OPTION_GET_PROFILE_BACKGROUND, R.drawable.msg_emoji_stickers, getString(R.string.FG_GetEmojiPack));
            }
            if (getUserConfig().isPremium() && MessagesController.PeerColor.fromCollectible(getUserConfig().getCurrentUser().emoji_status) == null &&
                    UserObject.getProfileEmojiId(getUserConfig().getCurrentUser()) != emojiDocumentId
                    && FinegramAppearanceConfig.INSTANCE.getProfileBackgroundEmoji()
            ) {
                otherItem.addSubItem(ProfileActivityHelper.OPTION_APPLY_PROFILE_BACKGROUND, R.drawable.msg_emoji_stickers, getString(R.string.FG_ProfileBackground));
            }
        }
    }

    public void injectFinegramInfo(ActionBarMenuItem otherItem) {
        otherItem.addColoredGap();
        otherItem.addSubItem(ProfileActivityHelper.OPTION_USER_INFO, R.drawable.icon_json_solar, getString(R.string.Info));
    }

    public void injectPhoneNumber(
            BaseFragment fragment,
            ItemOptions itemOptions,
            String phone
    ) {
        itemOptions.addGap();

        TextView phoneInfoView = new TextView(fragment.getContext());
        phoneInfoView.setPadding(AndroidUtilities.dp(13), AndroidUtilities.dp(8), AndroidUtilities.dp(13), AndroidUtilities.dp(8));
        phoneInfoView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        phoneInfoView.setTextColor(Theme.getColor(Theme.key_actionBarDefaultSubmenuItem, fragment.getResourceProvider()));
        phoneInfoView.setLinkTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteValueText, fragment.getResourceProvider()));
        phoneInfoView.setBackground(Theme.createRadSelectorDrawable(Theme.getColor(Theme.key_dialogButtonSelector, fragment.getResourceProvider()), 0,6));

        boolean isFragmentPhoneNumber = phone != null && phone.matches("888\\d{8}");

        String phoneInfoString = LocaleController.getString(isFragmentPhoneNumber ? R.string.AnonymousNumber : R.string.PhoneMobile) +
                ": " +
                "*" +
                PhoneFormat.getInstance().format("+" + phone) +
                "*";

        SpannableStringBuilder spanned = new SpannableStringBuilder(AndroidUtilities.replaceTags(phoneInfoString));

        int startIndex = TextUtils.indexOf(spanned, '*');
        int lastIndex = TextUtils.lastIndexOf(spanned, '*');
        if (startIndex != -1 && lastIndex != -1 && startIndex != lastIndex) {
            spanned.replace(lastIndex, lastIndex + 1, "");
            spanned.replace(startIndex, startIndex + 1, "");
            spanned.setSpan(new TypefaceSpan(AndroidUtilities.bold()), startIndex, lastIndex - 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            spanned.setSpan(new ForegroundColorSpan(phoneInfoView.getLinkTextColors().getDefaultColor()), startIndex, lastIndex - 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        phoneInfoView.setText(spanned);
        phoneInfoView.setOnClickListener(v -> {
            try {
                Intent intent = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:+" + phone));
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                fragment.getParentActivity().startActivityForResult(intent, 500);
            } catch (Exception e) {
                FinegramLogger.e(e);
            }
            itemOptions.dismiss();
        });

        itemOptions.addView(phoneInfoView);
    }

    public void boostChannel(Context context, long dialogID) {
        Browser.openUrl(context, ChannelBoostUtilities.createLink(currentAccount, dialogID));
    }

    public void getProfileBackground(BaseFragment fragment, long dialogID) {
        if (fragment == null || fragment.getContext() == null) {
            return;
        }

        long emojiDocumentId = UserObject.getProfileEmojiId(getMessagesController().getUser(dialogID));

        AnimatedEmojiDrawable.getDocumentFetcher(currentAccount).fetchDocument(emojiDocumentId, document -> AndroidUtilities.runOnUIThread(() -> {
            if (fragment.getContext() == null || fragment.getParentActivity() == null) {
                return;
            }

            TLRPC.InputStickerSet stickerSet = document == null ? null : MessageObject.getInputStickerSet(document);
            if (stickerSet == null) return;
            ArrayList<TLRPC.InputStickerSet> inputSets = new ArrayList<>(1);
            inputSets.add(stickerSet);

            EmojiPacksAlert alert = new EmojiPacksAlert(fragment, fragment.getContext(), null, inputSets);
            alert.show();
        }));
    }

    public void applyProfileBackground(BaseFragment fragment, long dialogID) {
        long emojiDocumentId = UserObject.getProfileEmojiId(getMessagesController().getUser(dialogID));
        int colorId = UserObject.getProfileColorId(getMessagesController().getUser(dialogID));
        TLRPC.User me = getUserConfig().getCurrentUser();

        if (me.profile_color == null) {
            me.profile_color = new TLRPC.PeerColor();
        }
        TL_account.updateColor req = new TL_account.updateColor();
        req.for_profile = true;
        me.flags2 |= 512;

        if (colorId >= 0) {
            me.profile_color.flags |= 1;
            if (req.color == null) {
                req.flags |= 4;
                req.color = new TLRPC.TL_peerColor();
            }
            req.color.flags |= 1;
            req.color.color = me.profile_color.color = colorId;
        } else {
            me.profile_color.flags &= ~1;
        }

        if (emojiDocumentId != 0) {
            me.profile_color.flags |= 2;
            if (req.color == null) {
                req.flags |= 4;
                req.color = new TLRPC.TL_peerColor();
            }
            req.color.flags |= 2;
            req.color.background_emoji_id = me.profile_color.background_emoji_id = emojiDocumentId;
        } else {
            me.profile_color.flags &= ~2;
            me.profile_color.background_emoji_id = 0;
            if (req.color != null) {
                req.color.flags &= ~2;
                req.color.background_emoji_id = 0;
            }
        }

        getConnectionsManager().sendRequest(req, (res, err) -> AndroidUtilities.runOnUIThread(() -> {
            if (!BulletinFactory.canShowBulletin(fragment)) return;
            if (res == null) {
                if (err != null) BulletinFactory.of(fragment).showForError(err);
                return;
            }
            BulletinFactory.of(fragment).createSimpleBulletin(R.raw.contact_check, getString(R.string.UserProfileColorApplied),
                    getString(R.string.Edit), () -> fragment.presentFragment(new PeerColorActivity(0).startOnProfile().setOnApplied(fragment))).show();
        }));
    }

    public void showUserInfo(BaseFragment fragment, TLRPC.User user) {
        if (fragment == null || fragment.getParentActivity() == null || user == null) return;
        StringBuilder text = new StringBuilder("ID: ").append(user.id);
        ArrayList<String> names = new ArrayList<>();
        if (!TextUtils.isEmpty(user.username)) names.add("@" + user.username);
        for (TLRPC.TL_username name : user.usernames) {
            String value = "@" + name.username;
            if (name.active && !names.contains(value)) names.add(value);
        }
        if (!names.isEmpty()) text.append('\n').append(getString(R.string.Username)).append(": ").append(TextUtils.join(", ", names));
        int dc = user.photo != null ? user.photo.dc_id : 0;
        if (dc > 0) {
            text.append("\nDC").append(dc).append(": ").append(FGResourcesHelper.INSTANCE.getDCName(dc))
                    .append(", ").append(FGResourcesHelper.INSTANCE.getDCGeo(dc));
        }
        ArrayList<String> marks = new ArrayList<>();
        if (user.premium) marks.add(getString(R.string.TelegramPremium));
        if (user.verified) marks.add(getString(R.string.FG_UserInfo_Verified));
        if (user.scam) marks.add("SCAM");
        if (user.fake) marks.add("FAKE");
        if (user.mutual_contact) marks.add(getString(R.string.FG_UserInfo_Mutual));
        else if (user.contact) marks.add(getString(R.string.FG_UserInfo_Contact));
        if (!marks.isEmpty()) text.append('\n').append(TextUtils.join(", ", marks));
        String restrictions = getRestrictionReasons(user.restriction_reason);
        text.append("\n\n").append(TextUtils.isEmpty(restrictions) ? getString(R.string.FG_NoRestrictions) : restrictions.trim());

        AlertDialog.Builder builder = new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider());
        builder.setTitle(getString(R.string.Info));
        builder.setMessage(text);
        builder.setPositiveButton(getString(R.string.OK), null);
        builder.setNeutralButton(getString(R.string.FG_CopyID), (dialog, which) -> {
            if (AndroidUtilities.addToClipboard(String.valueOf(user.id))) BulletinFactory.of(fragment).createCopyBulletin(getString(R.string.TextCopied)).show();
        });
        fragment.showDialog(builder.create());
    }

    public void showRestrictionReason(BaseFragment baseFragment, TLRPC.Chat chat) {
        AlertDialog.Builder builder = new AlertDialog.Builder(
                baseFragment.getParentActivity(),
                baseFragment.getResourceProvider()
        );
        builder.setTitle(getString(R.string.Info));

        if (getRestrictionReasons(chat.restriction_reason) != null && getRestrictionReasons(chat.restriction_reason).length() > 0) {
            builder.setMessage(getRestrictionReasons(chat.restriction_reason));
        } else {
            builder.setMessage(getString(R.string.FG_NoRestrictions));
        }

        builder.setPositiveButton(getString(R.string.OK), null);

        baseFragment.showDialog(builder.create());
    }

    public static String getRestrictionReasons(ArrayList<TLRPC.RestrictionReason> reasons) {
        if (reasons == null || reasons.isEmpty()) {
            return null;
        }
        FinegramLogger.i(() -> "причины: " + new Gson().toJson(reasons));

        StringBuilder sb = new StringBuilder();

        for (TLRPC.RestrictionReason reason : reasons) {
            sb.append("Platform: ").append(reason.platform)
                    .append("\nReason: ").append(reason.reason)
                    .append("\nText: ").append(reason.text)
                    .append("\n\n");
        }

        return sb.toString().trim();
    }

}
