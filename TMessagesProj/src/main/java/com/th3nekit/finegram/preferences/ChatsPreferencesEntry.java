/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 *
 * Based on Cherrygram (Copyright github.com/arsLan4k1390, 2022-2026),
 * itself based on Telegram for Android (github.com/DrKLO/Telegram).
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.preferences;

import static org.telegram.messenger.LocaleController.getString;

import static com.th3nekit.finegram.preferences.helpers.SettingsHelper.applyNewSpan;

import android.content.SharedPreferences;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Cells.UserCell;
import org.telegram.ui.Components.IconBackgroundColors;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.DialogsActivity;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.SettingsActivity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

import com.th3nekit.finegram.chats.helpers.ChatsHelper2;
import com.th3nekit.finegram.core.VibrateUtil;
import com.th3nekit.finegram.core.configs.FinegramAppearanceConfig;
import com.th3nekit.finegram.core.configs.FinegramChatsConfig;
import com.th3nekit.finegram.core.helpers.DeeplinkHelper;
import com.th3nekit.finegram.helpers.ui.PopupHelper;
import com.th3nekit.finegram.preferences.cells.ChatHeaderPreviewView;
import com.th3nekit.finegram.preferences.cells.ChatInputPreviewView;
import com.th3nekit.finegram.preferences.helpers.AlertDialogSwitchers;
import com.th3nekit.finegram.preferences.helpers.SettingsHelper;

public class ChatsPreferencesEntry extends BaseCGPreferencesEntry {

    private final int glareEffectsRow = 1, headerSettingsRow = 2, centerTitleRow = 3, centerTitleAdaptiveWidthRow = 4, unreadBadgeRow = 5, iOSUnreadBadgeRow = 6, chatMenuShortcutsRow = 7;

    private final int customBackgroundInChatsRow = 8, snowflakesRow = 9;

    private final int bottomBarSettingsRow = 10, iOSMessageInputField = 11, sendAsChannelButtonRow = 12, hideBottomBarRow = 13, recentEmojisStickersRow = 14;

    private final int messagesPreferencesRow = 15;

    private final int customChatRow = 16;

    private final int autoQuoteRow = 17, disableSwipeToNextRow = 18, disableVibrationRow = 19, openLinksInIV = 20;

    private final int hideKbdSliderRow = 21;

    private final int voiceMessagesAutoPlay = 22, playVideoOnVolumeBtnRow = 23, autoPauseVideoRow = 24;
    private final int multiMicRow = 33, recordInStereoRow = 34;
    private final int lastSeenExactTimeRow = 35, showIdSearchRow = 36;
    private final int glassPeerTintRow = 48;
    private final int aiCapsuleRow = 96;
    private final int glassSolidStrokeRow = 45, joinedInputRow = 46, menuBeforeAttachRow = 47;
    private final int swipeDictationRow = 49;
    private final int giftButtonRow = 90, searchPillsRow = 91, compactChannelPanelRow = 92;
    private final int iosChatHeaderRow = 93, headerTopBlurRow = 94, glassContrastRow = 95;
    private final int liquidGlassRow = 37;
    private final int headerRadiusRow = 38;
    private final int livingGlassRow = 39, headerAutoHideRow = 41, timelineScrubberRow = 42, pauseAnimationsRow = 43, invisibleInkRow = 44;

    private final int videoSeekSliderRow = 25;

    private final int notificationSoundRow = 26, vibrateInChatsRow = 27;

    private final int weekdayNearDateRow = 28, hideActionBarStatusRow = 29, hideMuteButtonRow = 30, disableSendHintsRow = 31;
    private final int hideSponsoredRow = 32;
    private final int hideVideoAdsRow = 50;
    private final int owedReplyRow = 51;
    private final int glassLightOutlineRow = 52, glassOpacityRow = 53;
    private final int chatListSectionsRow = 54, chatListSectionPinnedRow = 55, chatListSectionUnreadRow = 56, chatListSectionRadiusRow = 57, chatListSectionMarginsRow = 58, chatListSectionsInTopicsRow = 59;
    private final int inlineHighlightsRow = 60, interactiveHideKbdRow = 61, hidePinnedInChannelsRow = 62, dynamicSendMergeRow = 63;

    private boolean expandedHeaderSettingsSection = false;
    private boolean expandedBottomBarSettingsSection = false;
    private long bottomBarToggledAt;
    private long headerToggledAt;
    private ChatHeaderPreviewView headerPreviewView;

    private void toggleHeaderSection(UItem item) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - headerToggledAt < 400) return;
        headerToggledAt = now;
        expandedHeaderSettingsSection = !expandedHeaderSettingsSection;
        if (item != null) item.collapsed = !expandedHeaderSettingsSection;
        updateRows(true);
    }

    private void toggleBottomBarSection(UItem item) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - bottomBarToggledAt < 400) return;
        bottomBarToggledAt = now;
        expandedBottomBarSettingsSection = !expandedBottomBarSettingsSection;
        if (item != null) item.collapsed = !expandedBottomBarSettingsSection;
        updateRows(true);
    }

    public ChatsPreferencesEntry openAdsSettings() {
        openAtSetting(hideSponsoredRow);
        return this;
    }

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.FilterChats);
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        items.add(UItem.asHeader(getString(R.string.AP_Header_Appearance)));
        items.add(SettingsHelper.asSwitchCG(glareEffectsRow, applyNewSpan(getString(R.string.CP_StrokeOnViews)))
                .setChecked(FinegramChatsConfig.INSTANCE.getGlareEffects())
                .setEnabled(!FinegramAppearanceConfig.INSTANCE.getClassicAppearance())
        .slug("glareEffects"));
        items.add(SettingsHelper.asSwitchCG(glassSolidStrokeRow, getString(R.string.FG_GlassSolidStroke), getString(R.string.FG_GlassSolidStroke_Desc))
                .setChecked(FinegramChatsConfig.INSTANCE.getGlassSolidStroke())
                .setEnabled(FinegramChatsConfig.INSTANCE.getGlareEffects()).slug("glassSolidStroke"));
        items.add(SettingsHelper.asSwitchCG(glassPeerTintRow, getString(R.string.FG_GlassPeerTint), getString(R.string.FG_GlassPeerTint_Desc))
                .setChecked(FinegramChatsConfig.INSTANCE.getGlassPeerTint())
                .setEnabled(!FinegramAppearanceConfig.INSTANCE.getClassicAppearance()).slug("glassPeerTint"));
        items.add(SettingsHelper.asSwitchCG(glassContrastRow, getString(R.string.FG_GlassContrast), getString(R.string.FG_GlassContrast_Desc))
                .setChecked(FinegramChatsConfig.INSTANCE.getGlassContrast())
                .setEnabled(!FinegramAppearanceConfig.INSTANCE.getClassicAppearance()).slug("glassContrast"));
        if (FinegramChatsConfig.INSTANCE.getGlareEffects()) {
            items.add(SettingsHelper.asSwitchCG(livingGlassRow,
                            applyNewSpan(getString(R.string.FG_LivingGlass)),
                            getString(R.string.FG_LivingGlass_Desc))
                    .setChecked(FinegramChatsConfig.INSTANCE.getLivingGlass())
                    .setEnabled(!FinegramChatsConfig.INSTANCE.getGlassSolidStroke())
            .slug("livingGlass"));
        }
        items.add(SettingsHelper.asSwitchCG(liquidGlassRow,
                        applyNewSpan(getString(R.string.FG_LiquidGlass)),
                        getString(R.string.FG_LiquidGlass_Desc))
                .setChecked(!FinegramAppearanceConfig.INSTANCE.getClassicAppearance() && isGlassBlurOn())
                .setEnabled(!FinegramAppearanceConfig.INSTANCE.getClassicAppearance())
                .slug("liquidGlass")
        );
        if (!FinegramAppearanceConfig.INSTANCE.getClassicAppearance() && isGlassBlurOn()) {
            items.add(SettingsHelper.asSwitchCG(glassLightOutlineRow,
                            getString(R.string.FG_GlassLightOutline),
                            getString(R.string.FG_GlassLightOutline_Desc))
                    .setChecked(FinegramChatsConfig.INSTANCE.getGlassLightOutline())
                    .slug("glassLightOutline"));
            items.add(UItem.asHeader(getString(R.string.FG_GlassOpacity)));
            items.add(
                    UItem.asIntSlideView(
                            glassOpacityRow,
                            40,
                            FinegramChatsConfig.INSTANCE.getGlassOpacity(),
                            100,
                            val -> val + "%",
                            val -> {
                                FinegramChatsConfig.INSTANCE.setGlassOpacity(val);
                                org.telegram.ui.ActionBar.ThemeBind.updateAll();
                                if (getParentLayout() != null) getParentLayout().rebuildAllFragmentViews(false, false);
                            }
                    ).setId(glassOpacityRow).slug("glassOpacity")
            );
        }
        items.add(
                SettingsHelper.asExpandableSwitch(
                        headerSettingsRow,
                        R.drawable.msg_photo_settings_solar,
                        applyNewSpan(getString(R.string.AP_Header)),
                        " "
                )
                .setCollapsed(!expandedHeaderSettingsSection)
                .setClickCallback(v -> toggleHeaderSection(null))
                .hideCheckbox(true)
        .slug("header"));
        if (expandedHeaderSettingsSection) {
            items.add(UItem.asShadow(null));
            if (adapter != null) {
                headerPreviewView = new ChatHeaderPreviewView(getContext(), this, getResourceProvider());
                headerPreviewView.setTitleCentered(FinegramChatsConfig.INSTANCE.getCenterChatTitle());
                headerPreviewView.updateIOSUnreadBadge();
                items.add(SettingsHelper.asCustomWithBackground(headerPreviewView, 70));
                items.add(UItem.asShadow(null));
            }

            items.add(SettingsHelper.asSwitchCG(centerTitleRow, getString(R.string.AP_CenterTitle))
                    .setChecked(FinegramChatsConfig.INSTANCE.getCenterChatTitle())
            .slug("centerTitle"));
            if (FinegramChatsConfig.INSTANCE.getCenterChatTitle()) {
                items.add(SettingsHelper.asSwitchCG(centerTitleAdaptiveWidthRow, applyNewSpan(getString(R.string.AP_CenterTitle_AdaptiveWidth)))
                        .setChecked(FinegramChatsConfig.INSTANCE.getCenterChatTitle_AdaptiveWidth())
                .slug("adaptiveWidth"));
            }
            items.add(SettingsHelper.asSwitchCG(unreadBadgeRow, getString(R.string.CP_UnreadBadgeOnBackButton), getString(R.string.CP_UnreadBadgeOnBackButton_Desc))
                    .setChecked(FinegramChatsConfig.INSTANCE.getUnreadBadgeOnBackButton())
            .slug("unreadBadge"));
            if (FinegramChatsConfig.INSTANCE.getUnreadBadgeOnBackButton()) {
                items.add(SettingsHelper.asSwitchCG(iOSUnreadBadgeRow, applyNewSpan(getString(R.string.CP_UnreadBadgeOnBackButton_IOS)))
                        .setChecked(FinegramChatsConfig.INSTANCE.getUnreadBadgeOnBackButton_iOS())
                        .setEnabled(!FinegramAppearanceConfig.INSTANCE.getClassicAppearance())
                .slug("unreadBadgeIOS"));
            }
            items.add(SettingsHelper.asSwitchCG(iosChatHeaderRow, getString(R.string.FG_IosChatHeader), getString(R.string.FG_IosChatHeader_Desc))
                    .setChecked(FinegramChatsConfig.INSTANCE.getIosChatHeader())
                    .setEnabled(!FinegramAppearanceConfig.INSTANCE.getClassicAppearance())
            .slug("iosChatHeader"));
            items.add(SettingsHelper.asSwitchCG(headerTopBlurRow, getString(R.string.FG_HeaderTopBlur), getString(R.string.FG_HeaderTopBlur_Desc))
                    .setChecked(FinegramChatsConfig.INSTANCE.getHeaderTopBlur())
                    .setEnabled(!FinegramAppearanceConfig.INSTANCE.getClassicAppearance())
            .slug("headerTopBlur"));
            items.add(SettingsHelper.asSwitchCG(headerAutoHideRow,
                            applyNewSpan(getString(R.string.FG_HeaderAutoHide)),
                            getString(R.string.FG_HeaderAutoHide_Desc))
                    .setChecked(FinegramChatsConfig.INSTANCE.getChatHeaderAutoHide())
            .slug("headerAutoHide"));
            items.add(SettingsHelper.asSwitchCG(hideActionBarStatusRow,
                            getString(R.string.FG_HideActionBarStatus),
                            getString(R.string.FG_HideActionBarStatus_Desc))
                    .setChecked(FinegramChatsConfig.INSTANCE.getHideActionBarStatus())
            .slug("hideActionBarStatus"));
            items.add(UItem.asShadow(null));
            items.add(UItem.asHeader(getString(R.string.FG_ChatHeaderRadius)));
            items.add(
                    UItem.asIntSlideView(
                            0,
                            0,
                            FinegramChatsConfig.INSTANCE.getChatHeaderRadius(),
                            FinegramChatsConfig.CHAT_HEADER_RADIUS_MAX,
                            (where, value) -> {
                                if (where < 0) return getString(R.string.FG_ChatHeaderRadius_Square);
                                if (where > 0) return getString(R.string.FG_ChatHeaderRadius_Pill);
                                return String.valueOf(value);
                            },
                            value -> {
                                FinegramChatsConfig.INSTANCE.setChatHeaderRadius(value);
                                if (headerPreviewView != null) headerPreviewView.updateHeaderRadius();
                            }
                    ).setId(headerRadiusRow)
            .slug("headerRadius"));
        }
        items.add(UItem.asShadow(null));

        items.add(UItem.asButton(chatMenuShortcutsRow, R.drawable.msg_list, getString(R.string.CP_ChatMenuShortcuts)).slug("chatMenuShortcuts"));
        items.add(UItem.asShadow(null));
        items.add(SettingsHelper.asSwitchCG(customBackgroundInChatsRow, getString(R.string.CP_CustomWallpapers), getString(R.string.CP_CustomWallpapers_Desc))
                .setChecked(FinegramChatsConfig.INSTANCE.getCustomWallpapers())
        .slug("customBackground"));
        items.add(UItem.asShadow(null));

        items.add(
                SettingsHelper.asExpandableSwitch(
                        bottomBarSettingsRow,
                        R.drawable.msg_photo_settings_solar,
                        applyNewSpan(getString(R.string.CP_BottomBar)),
                        " "
                )
                .setCollapsed(!expandedBottomBarSettingsSection)
                .setClickCallback(v -> toggleBottomBarSection(null))
                .hideCheckbox(true)
        .slug("bottomBar"));
        if (expandedBottomBarSettingsSection) {
            items.add(UItem.asShadow(null));
            if (adapter != null) {
                ChatInputPreviewView inputPreviewView = new ChatInputPreviewView(getContext(), this, getResourceProvider());
                items.add(SettingsHelper.asCustomWithBackground(inputPreviewView, 62));
                items.add(UItem.asShadow(null));
            }
            items.add(SettingsHelper.asSwitchCG(iOSMessageInputField, applyNewSpan(getString(R.string.CP_iOSMessageInputField)), getString(R.string.CP_iOSMessageInputField_Desc))
                    .setChecked(FinegramChatsConfig.INSTANCE.getIOSMessageInputField())
                    .setEnabled(!FinegramAppearanceConfig.INSTANCE.getClassicAppearance())
            .slug("iosInputField"));
            items.add(SettingsHelper.asSwitchCG(joinedInputRow, getString(R.string.FG_JoinedInput), getString(R.string.FG_JoinedInput_Desc))
                    .setChecked(FinegramChatsConfig.INSTANCE.getJoinedInputBubbles())
                    .setEnabled(FinegramChatsConfig.INSTANCE.getIOSMessageInputField()).slug("joinedInput"));
            items.add(SettingsHelper.asSwitchCG(dynamicSendMergeRow, getString(R.string.FG_DynamicSendMerge), getString(R.string.FG_DynamicSendMerge_Desc))
                    .setChecked(FinegramChatsConfig.INSTANCE.getDynamicSendMerge())
                    .setEnabled(FinegramChatsConfig.INSTANCE.getIOSMessageInputField() && !FinegramChatsConfig.INSTANCE.getJoinedInputBubbles()).slug("dynamicSendMerge"));
            items.add(SettingsHelper.asSwitchCG(aiCapsuleRow, getString(R.string.FG_AiCapsule), getString(R.string.FG_AiCapsule_Desc))
                    .setChecked(FinegramChatsConfig.INSTANCE.getAiAttachCapsule())
                    .setEnabled(FinegramChatsConfig.INSTANCE.getIOSMessageInputField() && !FinegramChatsConfig.INSTANCE.getJoinedInputBubbles()).slug("aiCapsule"));
            items.add(SettingsHelper.asSwitchCG(menuBeforeAttachRow, getString(R.string.FG_MenuBeforeAttach), getString(R.string.FG_MenuBeforeAttach_Desc))
                    .setChecked(FinegramChatsConfig.INSTANCE.getMenuBeforeAttach())
                    .setEnabled(FinegramChatsConfig.INSTANCE.getIOSMessageInputField()).slug("menuBeforeAttach"));
            items.add(SettingsHelper.asSwitchCG(swipeDictationRow, getString(R.string.FG_Dictation), getString(R.string.FG_Dictation_Desc))
                    .setChecked(FinegramChatsConfig.INSTANCE.getSwipeDictation()).slug("dictation"));
            items.add(SettingsHelper.asSwitchCG(giftButtonRow, getString(R.string.FG_GiftButtonInInput), getString(R.string.FG_GiftButtonInInput_Desc))
                    .setChecked(FinegramChatsConfig.INSTANCE.getGiftButtonInInput())
                    .setEnabled(!FinegramAppearanceConfig.INSTANCE.getClassicAppearance())
            .slug("giftButton"));
            items.add(SettingsHelper.asSwitchCG(searchPillsRow, getString(R.string.FG_SearchPills), getString(R.string.FG_SearchPills_Desc))
                    .setChecked(FinegramChatsConfig.INSTANCE.getSearchPills())
                    .setEnabled(!FinegramAppearanceConfig.INSTANCE.getClassicAppearance())
            .slug("searchPills"));
            items.add(SettingsHelper.asSwitchCG(compactChannelPanelRow, getString(R.string.FG_CompactChannelPanel), getString(R.string.FG_CompactChannelPanel_Desc))
                    .setChecked(FinegramChatsConfig.INSTANCE.getCompactChannelPanel())
                    .setEnabled(!FinegramAppearanceConfig.INSTANCE.getClassicAppearance())
            .slug("compactChannelPanel"));
            items.add(SettingsHelper.asSwitchCG(sendAsChannelButtonRow, getString(R.string.CP_HideSendAsChannel), getString(R.string.CP_HideSendAsChannelDesc))
                    .setChecked(FinegramChatsConfig.INSTANCE.getHideSendAsChannel())
            .slug("hideSendAs"));
            items.add(SettingsHelper.asSwitchCG(hideBottomBarRow, getString(R.string.CP_HideMuteUnmuteButton))
                    .setChecked(FinegramChatsConfig.INSTANCE.getHideMuteUnmuteButton())
            .slug("hideBottomBar"));
            items.add(UItem.asButton(recentEmojisStickersRow, 0, getString(R.string.CP_Slider_RecentEmojisAndStickers)).slug("recentsCounter"));
        }
        items.add(UItem.asShadow(null));

        items.add(
                SettingsActivity.SettingCell.Factory.of(
                        messagesPreferencesRow, IconBackgroundColors.ORANGE.top, IconBackgroundColors.ORANGE.bottom,
                        R.drawable.settings_messages_filled_solar,
                        getString(R.string.MessagesSettings),
                        getString(R.string.FGP_Messages_Desc),
                        true
                )
        .slug(DeeplinkHelper.DeepLinksRepo.FG_Messages));
        items.add(UItem.asShadow(null));

        items.add(SettingsHelper.asSwitchCG(customChatRow, getString(R.string.EP_CustomChat), getString(R.string.EP_CustomChat_Desc))
                .setChecked(FinegramChatsConfig.INSTANCE.getCustomChatForSavedMessages())
        .slug("customSaved"));
        if (FinegramChatsConfig.INSTANCE.getCustomChatForSavedMessages()) {
            items.add(SettingsHelper.asCustomWithBackground(createUserCell()));
        }
        items.add(UItem.asShadow(null));

        items.add(SettingsHelper.asSwitchCG(owedReplyRow,
                        applyNewSpan(getString(R.string.FG_OwedReply)),
                        getString(R.string.FG_OwedReply_Desc))
                .setChecked(FinegramChatsConfig.INSTANCE.getShowOwedReplyIndicator())
        .slug("owedReply"));
        items.add(SettingsHelper.asSwitchCG(chatListSectionsRow,
                        applyNewSpan(getString(R.string.FG_ChatListSections)),
                        getString(R.string.FG_ChatListSections_Desc))
                .setChecked(FinegramChatsConfig.INSTANCE.getChatListSections())
        .slug("chatListSections"));
        if (FinegramChatsConfig.INSTANCE.getChatListSections()) {
            items.add(SettingsHelper.asSwitchCG(chatListSectionPinnedRow,
                            getString(R.string.FG_ChatListSections_Pinned))
                    .setChecked(FinegramChatsConfig.INSTANCE.getChatListSectionPinned()));
            items.add(SettingsHelper.asSwitchCG(chatListSectionUnreadRow,
                            getString(R.string.FG_ChatListSections_Unread))
                    .setChecked(FinegramChatsConfig.INSTANCE.getChatListSectionUnread()));
            items.add(UItem.asButton(chatListSectionMarginsRow, getString(R.string.FG_ChatListSections_Margins), getChatListSectionMarginsValue()).slug("chatListSectionMargins"));
            items.add(SettingsHelper.asSwitchCG(chatListSectionsInTopicsRow,
                            getString(R.string.FG_ChatListSections_Topics))
                    .setChecked(FinegramChatsConfig.INSTANCE.getChatListSectionsInTopics())
                    .slug("chatListSectionsInTopics"));
            items.add(UItem.asHeader(getString(R.string.FG_ChatListSections_Radius)));
            items.add(
                    UItem.asIntSlideView(
                            chatListSectionRadiusRow,
                            8,
                            FinegramChatsConfig.INSTANCE.getChatListSectionRadius(),
                            28,
                            val -> val + " dp",
                            val -> {
                                FinegramChatsConfig.INSTANCE.setChatListSectionRadius(val);
                                if (getParentLayout() != null) getParentLayout().rebuildAllFragmentViews(false, false);
                            }
                    ).setId(chatListSectionRadiusRow)
            );
        }
        items.add(SettingsHelper.asSwitchCG(weekdayNearDateRow, getString(R.string.FG_WeekdayNearDate), getString(R.string.FG_WeekdayNearDate_Desc))
                .setChecked(FinegramChatsConfig.INSTANCE.getWeekdayNearDate())
        );
        items.add(SettingsHelper.asSwitchCG(hideMuteButtonRow, getString(R.string.FG_HideMuteButton), getString(R.string.FG_HideMuteButton_Desc))
                .setChecked(FinegramChatsConfig.INSTANCE.getHideMuteButton())
        );
        items.add(SettingsHelper.asSwitchCG(disableSendHintsRow, getString(R.string.FG_DisableSendHints), getString(R.string.FG_DisableSendHints_Desc))
                .setChecked(FinegramChatsConfig.INSTANCE.getDisableSendHints())
        );
        items.add(SettingsHelper.asSwitchCG(hideSponsoredRow, getString(R.string.FG_HideSponsored), getString(R.string.FG_HideSponsored_Desc))
                .setChecked(FinegramChatsConfig.INSTANCE.getHideSponsoredMessages())
        );
        items.add(SettingsHelper.asSwitchCG(hideVideoAdsRow, applyNewSpan(getString(R.string.FG_HideVideoAds)), getString(R.string.FG_HideVideoAds_Desc))
                .setChecked(FinegramChatsConfig.INSTANCE.getHideVideoAds())
        .slug("hideVideoAds"));
        items.add(UItem.asShadow(null));

        items.add(UItem.asHeader(getString(R.string.ActionsChartTitle)));
        items.add(SettingsHelper.asSwitchCG(autoQuoteRow, getString(R.string.CP_AutoQuoteReplies), getString(R.string.CP_AutoQuoteReplies_Desc))
                .setChecked(FinegramChatsConfig.INSTANCE.getAutoQuoteReplies())
        .slug("quoteReplies"));
        items.add(SettingsHelper.asSwitchCG(disableSwipeToNextRow, getString(R.string.CP_DisableSwipeToNext), getString(R.string.CP_DisableSwipeToNext_Desc))
                .setChecked(FinegramChatsConfig.INSTANCE.getDisableSwipeToNext())
        .slug("swipeToNext"));
        items.add(SettingsHelper.asSwitchCG(disableVibrationRow, getString(R.string.CP_DisableVibration))
                .setChecked(FinegramChatsConfig.INSTANCE.getDisableVibration())
        .slug("vibration"));
        items.add(SettingsHelper.asSwitchCG(openLinksInIV, getString(R.string.CP_OpenLinksInIV))
                .setChecked(FinegramChatsConfig.INSTANCE.getOpenLinksInIV())
        .slug("linksInIV"));
        items.add(SettingsHelper.asSwitchCG(timelineScrubberRow,
                        applyNewSpan(getString(R.string.FG_Timeline)),
                        getString(R.string.FG_Timeline_Desc))
                .setChecked(FinegramChatsConfig.INSTANCE.getTimelineScrubber())
        .slug("timelineScrubber"));
        items.add(SettingsHelper.asSwitchCG(pauseAnimationsRow,
                        applyNewSpan(getString(R.string.FG_PauseAnimationsOnScroll)),
                        getString(R.string.FG_PauseAnimationsOnScroll_Desc))
                .setChecked(FinegramChatsConfig.INSTANCE.getPauseAnimationsOnScroll())
        .slug("pauseAnimationsOnScroll"));
        items.add(SettingsHelper.asSwitchCG(invisibleInkRow,
                        applyNewSpan(getString(R.string.FG_Ink_Title)),
                        getString(R.string.FG_Ink_Setting_Desc))
                .setChecked(FinegramChatsConfig.INSTANCE.getInvisibleInk())
        .slug("invisibleInk"));
        items.add(SettingsHelper.asSwitchCG(inlineHighlightsRow,
                        getString(R.string.FG_InlineHighlights),
                        getString(R.string.FG_InlineHighlights_Desc))
                .setChecked(FinegramChatsConfig.INSTANCE.getInlineHighlights())
        .slug("inlineHighlights"));
        items.add(SettingsHelper.asSwitchCG(hidePinnedInChannelsRow,
                        getString(R.string.FG_HidePinnedInChannels),
                        getString(R.string.FG_HidePinnedInChannels_Desc))
                .setChecked(FinegramChatsConfig.INSTANCE.getHidePinnedInChannels())
        .slug("hidePinnedInChannels"));
        items.add(UItem.asShadow(null));

        items.add(UItem.asHeader(getString(R.string.CP_HideKbdOnScroll)));
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            items.add(SettingsHelper.asSwitchCG(interactiveHideKbdRow,
                            getString(R.string.FG_InteractiveHideKeyboard),
                            getString(R.string.FG_InteractiveHideKeyboard_Desc))
                    .setChecked(FinegramChatsConfig.INSTANCE.getInteractiveHideKeyboard())
            .slug("hideKeyboardOnScroll"));
        }
        items.add(
                UItem.asIntSlideView(
                        hideKbdSliderRow,
                        0,
                        FinegramChatsConfig.INSTANCE.getHideKeyboardOnScrollIntensity(),
                        10,
                        val -> val == 0 ? getString(R.string.VibrationDisabled) : String.valueOf(val),
                        FinegramChatsConfig.INSTANCE::setHideKeyboardOnScrollIntensity
                ).setId(hideKbdSliderRow)
        );
        items.add(UItem.asShadow(null));

        items.add(SettingsHelper.asSwitchCG(showIdSearchRow,
                        applyNewSpan(getString(R.string.FG_ShowIdSearch)),
                        getString(R.string.FG_ShowIdSearch_Desc))
                .setChecked(FinegramChatsConfig.INSTANCE.getShowIdSearch())
        );
        items.add(SettingsHelper.asSwitchCG(lastSeenExactTimeRow,
                        applyNewSpan(getString(R.string.FG_LastSeenExactTime)),
                        getString(R.string.FG_LastSeenExactTime_Desc))
                .setChecked(exactLastSeen())
                .slug("lastSeenExactTime")
        );
        items.add(UItem.asShadow(null));

        items.add(UItem.asHeader(getString(R.string.CP_Header_Record)));
        items.add(SettingsHelper.asSwitchCG(multiMicRow, applyNewSpan(getString(R.string.FG_RecordMultiMic)),
                        getString(R.string.FG_RecordMultiMic_Desc))
                .setChecked(FinegramChatsConfig.INSTANCE.getRecordMultiMic())
        .slug("multiMic"));
        if (FinegramChatsConfig.INSTANCE.getRecordMultiMic()) {
            items.add(SettingsHelper.asSwitchCG(recordInStereoRow,
                            applyNewSpan(getString(R.string.FG_RecordInStereo)),
                            getString(R.string.FG_RecordInStereo_Desc))
                    .setChecked(FinegramChatsConfig.INSTANCE.getRecordInStereo())
            .slug("recordInStereo"));
        }
        items.add(SettingsHelper.asSwitchCG(voiceMessagesAutoPlay, applyNewSpan(getString(R.string.CP_VoiceMessagesAutoPlay)))
                .setChecked(FinegramChatsConfig.INSTANCE.getVoiceMessagesAutoPlay())
        .slug("voiceAutoPlay"));
        items.add(SettingsHelper.asSwitchCG(playVideoOnVolumeBtnRow, getString(R.string.CP_PlayVideo), getString(R.string.CP_PlayVideo_Desc))
                .setChecked(FinegramChatsConfig.INSTANCE.getPlayVideoOnVolume())
        .slug("playVideoOnVolumeClick"));
        items.add(SettingsHelper.asSwitchCG(autoPauseVideoRow, getString(R.string.CP_AutoPauseVideo), getString(R.string.CP_AutoPauseVideo_Desc))
                .setChecked(FinegramChatsConfig.INSTANCE.getAutoPauseVideo())
        .slug("videoAutoPause"));
        items.add(UItem.asShadow(null));

        items.add(UItem.asHeader(getString(R.string.CP_VideoSeekDuration)));
        items.add(
                UItem.asIntSlideView(
                        videoSeekSliderRow,
                        0,
                        FinegramChatsConfig.INSTANCE.getVideoSeekDuration(),
                        25,
                        val -> val == 0 ? getString(R.string.VibrationDisabled) : String.valueOf(val),
                        FinegramChatsConfig.INSTANCE::setVideoSeekDuration
                ).setId(videoSeekSliderRow)
        );
        items.add(UItem.asShadow(null));

        items.add(UItem.asHeader(getString(R.string.SettingsNotifications)));
        items.add(UItem.asButton(notificationSoundRow, getString(R.string.NotificationsSound), getNotificationSoundValue()).slug("notificationSound"));
        items.add(UItem.asButton(vibrateInChatsRow, getString(R.string.CP_VibrateInChats), getVibrationValue()).slug("inChatVibration"));
        items.add(UItem.asShadow(getString(R.string.CP_VibrateInChats_Desc)));
        items.add(UItem.asShadow(null));
    }

    private static boolean isGlassBlurOn() {
        return org.telegram.messenger.LiteMode.isEnabledSetting(org.telegram.messenger.LiteMode.FLAG_LIQUID_GLASS)
                && org.telegram.messenger.LiteMode.isEnabledSetting(org.telegram.messenger.LiteMode.FLAG_CHAT_BLUR);
    }

    private static boolean exactLastSeen() {
        return FinegramChatsConfig.INSTANCE.getLastSeenExactTime()
                || com.th3nekit.finegram.core.configs.FinegramDebugConfig.INSTANCE.getOldTimeStyle();
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == glassPeerTintRow) {
            FinegramChatsConfig.INSTANCE.setGlassPeerTint(!FinegramChatsConfig.INSTANCE.getGlassPeerTint());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getGlassPeerTint());
            if (getParentLayout() != null) getParentLayout().rebuildAllFragmentViews(false, false);
        } else if (item.id == glassSolidStrokeRow) {
            FinegramChatsConfig.INSTANCE.setGlassSolidStroke(!FinegramChatsConfig.INSTANCE.getGlassSolidStroke());
            updateRows(true);
            if (getParentLayout() != null) getParentLayout().rebuildAllFragmentViews(false, false);
        } else if (item.id == joinedInputRow || item.id == dynamicSendMergeRow || item.id == menuBeforeAttachRow || item.id == aiCapsuleRow) {
            if (item.id == joinedInputRow) {
                FinegramChatsConfig.INSTANCE.setJoinedInputBubbles(!FinegramChatsConfig.INSTANCE.getJoinedInputBubbles());
            } else if (item.id == aiCapsuleRow) {
                FinegramChatsConfig.INSTANCE.setAiAttachCapsule(!FinegramChatsConfig.INSTANCE.getAiAttachCapsule());
            } else if (item.id == dynamicSendMergeRow) {
                FinegramChatsConfig.INSTANCE.setDynamicSendMerge(!FinegramChatsConfig.INSTANCE.getDynamicSendMerge());
            } else {
                FinegramChatsConfig.INSTANCE.setMenuBeforeAttach(!FinegramChatsConfig.INSTANCE.getMenuBeforeAttach());
            }
            updateRows(true);
            if (getParentLayout() != null) getParentLayout().rebuildAllFragmentViews(false, false);
        } else if (item.id == liquidGlassRow) {
            final boolean next = !isGlassBlurOn();
            org.telegram.messenger.LiteMode.toggleFlag(
                    org.telegram.messenger.LiteMode.FLAG_LIQUID_GLASS, next);
            if (next && !org.telegram.messenger.LiteMode.isEnabledSetting(org.telegram.messenger.LiteMode.FLAG_CHAT_BLUR)) {
                org.telegram.messenger.LiteMode.toggleFlag(org.telegram.messenger.LiteMode.FLAG_CHAT_BLUR, true);
            }
            SettingsHelper.updateCheckState(view, next);
            updateRows(true);
        } else if (item.id == glassLightOutlineRow) {
            FinegramChatsConfig.INSTANCE.setGlassLightOutline(!FinegramChatsConfig.INSTANCE.getGlassLightOutline());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getGlassLightOutline());
            org.telegram.ui.ActionBar.ThemeBind.updateAll();
            if (getParentLayout() != null) getParentLayout().rebuildAllFragmentViews(false, false);
        } else if (item.id == chatListSectionsRow) {
            FinegramChatsConfig.INSTANCE.setChatListSections(!FinegramChatsConfig.INSTANCE.getChatListSections());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getChatListSections());
            updateRows(true);
            if (getParentLayout() != null) getParentLayout().rebuildAllFragmentViews(false, false);
        } else if (item.id == chatListSectionPinnedRow) {
            FinegramChatsConfig.INSTANCE.setChatListSectionPinned(!FinegramChatsConfig.INSTANCE.getChatListSectionPinned());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getChatListSectionPinned());
            if (getParentLayout() != null) getParentLayout().rebuildAllFragmentViews(false, false);
        } else if (item.id == chatListSectionUnreadRow) {
            FinegramChatsConfig.INSTANCE.setChatListSectionUnread(!FinegramChatsConfig.INSTANCE.getChatListSectionUnread());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getChatListSectionUnread());
            if (getParentLayout() != null) getParentLayout().rebuildAllFragmentViews(false, false);
        } else if (item.id == chatListSectionMarginsRow) {
            showChatListSectionMarginsSelector(() -> {
                SettingsHelper.updateButtonValue(view, getChatListSectionMarginsValue());
                if (getParentLayout() != null) getParentLayout().rebuildAllFragmentViews(false, false);
            });
        } else if (item.id == chatListSectionsInTopicsRow) {
            FinegramChatsConfig.INSTANCE.setChatListSectionsInTopics(!FinegramChatsConfig.INSTANCE.getChatListSectionsInTopics());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getChatListSectionsInTopics());
            if (getParentLayout() != null) getParentLayout().rebuildAllFragmentViews(false, false);
        } else if (item.id == livingGlassRow) {
            if (FinegramChatsConfig.INSTANCE.getGlassSolidStroke()) {
                org.telegram.ui.Components.BulletinFactory.of(this)
                        .createSimpleBulletin(R.raw.info, getString(R.string.FG_LivingGlass_NeedsGlare))
                        .show();
                return;
            }
            FinegramChatsConfig.INSTANCE.setLivingGlass(!FinegramChatsConfig.INSTANCE.getLivingGlass());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getLivingGlass());
        } else if (item.id == invisibleInkRow) {
            FinegramChatsConfig.INSTANCE.setInvisibleInk(!FinegramChatsConfig.INSTANCE.getInvisibleInk());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getInvisibleInk());
        } else if (item.id == pauseAnimationsRow) {
            FinegramChatsConfig.INSTANCE.setPauseAnimationsOnScroll(!FinegramChatsConfig.INSTANCE.getPauseAnimationsOnScroll());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getPauseAnimationsOnScroll());
        } else if (item.id == timelineScrubberRow) {
            FinegramChatsConfig.INSTANCE.setTimelineScrubber(!FinegramChatsConfig.INSTANCE.getTimelineScrubber());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getTimelineScrubber());
        } else if (item.id == iosChatHeaderRow || item.id == headerTopBlurRow || item.id == glassContrastRow) {
            final boolean checked;
            if (item.id == iosChatHeaderRow) {
                FinegramChatsConfig.INSTANCE.setIosChatHeader(!FinegramChatsConfig.INSTANCE.getIosChatHeader());
                checked = FinegramChatsConfig.INSTANCE.getIosChatHeader();
            } else if (item.id == headerTopBlurRow) {
                FinegramChatsConfig.INSTANCE.setHeaderTopBlur(!FinegramChatsConfig.INSTANCE.getHeaderTopBlur());
                checked = FinegramChatsConfig.INSTANCE.getHeaderTopBlur();
            } else {
                FinegramChatsConfig.INSTANCE.setGlassContrast(!FinegramChatsConfig.INSTANCE.getGlassContrast());
                checked = FinegramChatsConfig.INSTANCE.getGlassContrast();
                org.telegram.ui.ActionBar.ThemeBind.updateAll();
            }
            SettingsHelper.updateCheckState(view, checked);
            if (getParentLayout() != null) getParentLayout().rebuildAllFragmentViews(false, false);
        } else if (item.id == headerAutoHideRow) {
            FinegramChatsConfig.INSTANCE.setChatHeaderAutoHide(!FinegramChatsConfig.INSTANCE.getChatHeaderAutoHide());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getChatHeaderAutoHide());
        } else if (item.id == glareEffectsRow) {
            FinegramChatsConfig.INSTANCE.setGlareEffects(!FinegramChatsConfig.INSTANCE.getGlareEffects());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getGlareEffects());

            updateRows(true);
        } else if (item.id == headerSettingsRow) {
            toggleHeaderSection(item);
        } else if (item.id == centerTitleRow) {
            FinegramChatsConfig.INSTANCE.setCenterChatTitle(!FinegramChatsConfig.INSTANCE.getCenterChatTitle());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getCenterChatTitle());

            updateRows(true);
        } else if (item.id == centerTitleAdaptiveWidthRow) {
            FinegramChatsConfig.INSTANCE.setCenterChatTitle_AdaptiveWidth(!FinegramChatsConfig.INSTANCE.getCenterChatTitle_AdaptiveWidth());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getCenterChatTitle_AdaptiveWidth());

            updateRows(true);
        } else if (item.id == unreadBadgeRow) {
            FinegramChatsConfig.INSTANCE.setUnreadBadgeOnBackButton(!FinegramChatsConfig.INSTANCE.getUnreadBadgeOnBackButton());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getUnreadBadgeOnBackButton());

            updateRows(true);
        } else if (item.id == iOSUnreadBadgeRow) {
            FinegramChatsConfig.INSTANCE.setUnreadBadgeOnBackButton_iOS(!FinegramChatsConfig.INSTANCE.getUnreadBadgeOnBackButton_iOS());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getUnreadBadgeOnBackButton_iOS());

            updateRows(true);
        } else if (item.id == chatMenuShortcutsRow) {
            showChatMenuItemsConfigurator(this);
        } else if (item.id == swipeDictationRow) {
            FinegramChatsConfig.INSTANCE.setSwipeDictation(!FinegramChatsConfig.INSTANCE.getSwipeDictation());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getSwipeDictation());
        } else if (item.id == giftButtonRow) {
            FinegramChatsConfig.INSTANCE.setGiftButtonInInput(!FinegramChatsConfig.INSTANCE.getGiftButtonInInput());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getGiftButtonInInput());
        } else if (item.id == searchPillsRow) {
            FinegramChatsConfig.INSTANCE.setSearchPills(!FinegramChatsConfig.INSTANCE.getSearchPills());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getSearchPills());
        } else if (item.id == compactChannelPanelRow) {
            FinegramChatsConfig.INSTANCE.setCompactChannelPanel(!FinegramChatsConfig.INSTANCE.getCompactChannelPanel());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getCompactChannelPanel());
        } else if (item.id == customBackgroundInChatsRow) {
            FinegramChatsConfig.INSTANCE.setCustomWallpapers(!FinegramChatsConfig.INSTANCE.getCustomWallpapers());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getCustomWallpapers());
        } else if (item.id == snowflakesRow) {
            FinegramChatsConfig.INSTANCE.setDrawSnowInChat(!FinegramChatsConfig.INSTANCE.getDrawSnowInChat());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getDrawSnowInChat());

            getParentLayout().rebuildAllFragmentViews(false, false);
        } else if (item.id == bottomBarSettingsRow) {
            toggleBottomBarSection(item);
        } else if (item.id == iOSMessageInputField) {
            FinegramChatsConfig.INSTANCE.setIOSMessageInputField(!FinegramChatsConfig.INSTANCE.getIOSMessageInputField());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getIOSMessageInputField());

            updateRows(true);
        } else if (item.id == sendAsChannelButtonRow) {
            FinegramChatsConfig.INSTANCE.setHideSendAsChannel(!FinegramChatsConfig.INSTANCE.getHideSendAsChannel());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getHideSendAsChannel());

            updateRows(true);
        } else if (item.id == hideBottomBarRow) {
            FinegramChatsConfig.INSTANCE.setHideMuteUnmuteButton(!FinegramChatsConfig.INSTANCE.getHideMuteUnmuteButton());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getHideMuteUnmuteButton());
        } else if (item.id == recentEmojisStickersRow) {
            AlertDialogSwitchers.showRecentEmojisAndStickers(this);
        } else if (item.id == messagesPreferencesRow) {
            FinegramPreferencesNavigator.INSTANCE.createMessages(this);
        } else if (item.id == customChatRow) {
            FinegramChatsConfig.INSTANCE.setCustomChatForSavedMessages(!FinegramChatsConfig.INSTANCE.getCustomChatForSavedMessages());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getCustomChatForSavedMessages());

            updateRows(true);
        } else if (item.id == autoQuoteRow) {
            FinegramChatsConfig.INSTANCE.setAutoQuoteReplies(!FinegramChatsConfig.INSTANCE.getAutoQuoteReplies());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getAutoQuoteReplies());
        } else if (item.id == disableSwipeToNextRow) {
            FinegramChatsConfig.INSTANCE.setDisableSwipeToNext(!FinegramChatsConfig.INSTANCE.getDisableSwipeToNext());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getDisableSwipeToNext());
        } else if (item.id == disableVibrationRow) {
            FinegramChatsConfig.INSTANCE.setDisableVibration(!FinegramChatsConfig.INSTANCE.getDisableVibration());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getDisableVibration());

            showRestartBulletin();
        } else if (item.id == openLinksInIV) {
            FinegramChatsConfig.INSTANCE.setOpenLinksInIV(!FinegramChatsConfig.INSTANCE.getOpenLinksInIV());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getOpenLinksInIV());
        } else if (item.id == showIdSearchRow) {
            FinegramChatsConfig.INSTANCE.setShowIdSearch(
                    !FinegramChatsConfig.INSTANCE.getShowIdSearch());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getShowIdSearch());
        } else if (item.id == lastSeenExactTimeRow) {
            boolean exact = !exactLastSeen();
            FinegramChatsConfig.INSTANCE.setLastSeenExactTime(exact);
            if (!exact) com.th3nekit.finegram.core.configs.FinegramDebugConfig.INSTANCE.setOldTimeStyle(false);
            SettingsHelper.updateCheckState(view, exactLastSeen());
        } else if (item.id == multiMicRow) {
            FinegramChatsConfig.INSTANCE.setRecordMultiMic(!FinegramChatsConfig.INSTANCE.getRecordMultiMic());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getRecordMultiMic());
            updateRows(true);
        } else if (item.id == recordInStereoRow) {
            FinegramChatsConfig.INSTANCE.setRecordInStereo(!FinegramChatsConfig.INSTANCE.getRecordInStereo());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getRecordInStereo());
        } else if (item.id == voiceMessagesAutoPlay) {
            FinegramChatsConfig.INSTANCE.setVoiceMessagesAutoPlay(!FinegramChatsConfig.INSTANCE.getVoiceMessagesAutoPlay());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getVoiceMessagesAutoPlay());
        } else if (item.id == playVideoOnVolumeBtnRow) {
            FinegramChatsConfig.INSTANCE.setPlayVideoOnVolume(!FinegramChatsConfig.INSTANCE.getPlayVideoOnVolume());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getPlayVideoOnVolume());
        } else if (item.id == autoPauseVideoRow) {
            FinegramChatsConfig.INSTANCE.setAutoPauseVideo(!FinegramChatsConfig.INSTANCE.getAutoPauseVideo());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getAutoPauseVideo());
        } else if (item.id == notificationSoundRow) {
            showNotificationSoundSelector(() -> {
                SettingsHelper.updateButtonValue(view, getNotificationSoundValue());

                final int sound = FinegramChatsConfig.INSTANCE.getNotificationSound();
                if (sound != FinegramChatsConfig.NOTIF_SOUND_DISABLE) {
                    try {
                        MediaPlayer mp = MediaPlayer.create(getContext(), sound == FinegramChatsConfig.NOTIF_SOUND_IOS ? R.raw.sound_in_ios : R.raw.sound_in);
                        mp.setOnCompletionListener(MediaPlayer::release);
                        mp.start();
                    } catch (Exception ignored) {}
                }

                showRestartBulletin();
            });
        } else if (item.id == hideActionBarStatusRow) {
            FinegramChatsConfig.INSTANCE.setHideActionBarStatus(!FinegramChatsConfig.INSTANCE.getHideActionBarStatus());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getHideActionBarStatus());
            updateRows(false);
            if (getParentLayout() != null) getParentLayout().rebuildAllFragmentViews(false, false);
        } else if (item.id == owedReplyRow) {
            FinegramChatsConfig.INSTANCE.setShowOwedReplyIndicator(!FinegramChatsConfig.INSTANCE.getShowOwedReplyIndicator());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getShowOwedReplyIndicator());
            getNotificationCenter().postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_ALL);
        } else if (item.id == disableSendHintsRow) {
            FinegramChatsConfig.INSTANCE.setDisableSendHints(!FinegramChatsConfig.INSTANCE.getDisableSendHints());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getDisableSendHints());
        } else if (item.id == hideSponsoredRow) {
            FinegramChatsConfig.INSTANCE.setHideSponsoredMessages(!FinegramChatsConfig.INSTANCE.getHideSponsoredMessages());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getHideSponsoredMessages());
        } else if (item.id == hideVideoAdsRow) {
            FinegramChatsConfig.INSTANCE.setHideVideoAds(!FinegramChatsConfig.INSTANCE.getHideVideoAds());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getHideVideoAds());
        } else if (item.id == hideMuteButtonRow) {
            FinegramChatsConfig.INSTANCE.setHideMuteButton(!FinegramChatsConfig.INSTANCE.getHideMuteButton());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getHideMuteButton());
        } else if (item.id == weekdayNearDateRow) {
            FinegramChatsConfig.INSTANCE.setWeekdayNearDate(!FinegramChatsConfig.INSTANCE.getWeekdayNearDate());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getWeekdayNearDate());
        } else if (item.id == inlineHighlightsRow) {
            FinegramChatsConfig.INSTANCE.setInlineHighlights(!FinegramChatsConfig.INSTANCE.getInlineHighlights());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getInlineHighlights());
            getParentLayout().rebuildAllFragmentViews(false, false);
        } else if (item.id == interactiveHideKbdRow) {
            FinegramChatsConfig.INSTANCE.setInteractiveHideKeyboard(!FinegramChatsConfig.INSTANCE.getInteractiveHideKeyboard());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getInteractiveHideKeyboard());
        } else if (item.id == hidePinnedInChannelsRow) {
            FinegramChatsConfig.INSTANCE.setHidePinnedInChannels(!FinegramChatsConfig.INSTANCE.getHidePinnedInChannels());
            SettingsHelper.updateCheckState(view, FinegramChatsConfig.INSTANCE.getHidePinnedInChannels());
            getParentLayout().rebuildAllFragmentViews(false, false);
        } else if (item.id == vibrateInChatsRow) {
            showVibrationSelector(() -> {
                try {
                    switch (FinegramChatsConfig.INSTANCE.getVibrateInChats()) {
                        case FinegramChatsConfig.VIBRATION_CLICK ->
                                VibrateUtil.INSTANCE.makeClickVibration();
                        case FinegramChatsConfig.VIBRATION_WAVE_FORM ->
                                VibrateUtil.INSTANCE.makeWaveVibration();
                        case FinegramChatsConfig.VIBRATION_KEYBOARD_TAP ->
                                VibrateUtil.INSTANCE.vibrate(HapticFeedbackConstants.KEYBOARD_TAP);
                        case FinegramChatsConfig.VIBRATION_LONG ->
                                VibrateUtil.INSTANCE.vibrate();
                    }
                } catch (Exception ignored) { }

                SettingsHelper.updateButtonValue(view, getVibrationValue());
            });
        }
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        if (item.id == messagesPreferencesRow) {
            AndroidUtilities.addToClipboard("tg://" + DeeplinkHelper.DeepLinksRepo.FG_Messages);
            return true;
        }
        return false;
    }

    @Override
    public ArrayList<UItem> collectItemsForSearch() {
        boolean header = expandedHeaderSettingsSection;
        boolean bottom = expandedBottomBarSettingsSection;
        expandedHeaderSettingsSection = true;
        expandedBottomBarSettingsSection = true;
        try {
            return super.collectItemsForSearch();
        } finally {
            expandedHeaderSettingsSection = header;
            expandedBottomBarSettingsSection = bottom;
        }
    }

    @Override
    public BaseCGPreferencesEntry openAtSetting(int itemId) {
        if (itemId == centerTitleRow || itemId == centerTitleAdaptiveWidthRow || itemId == unreadBadgeRow
                || itemId == iOSUnreadBadgeRow || itemId == headerAutoHideRow || itemId == hideActionBarStatusRow
                || itemId == headerRadiusRow || itemId == iosChatHeaderRow || itemId == headerTopBlurRow) {
            expandedHeaderSettingsSection = true;
        }
        if (itemId == joinedInputRow || itemId == dynamicSendMergeRow || itemId == menuBeforeAttachRow || itemId == aiCapsuleRow
                || itemId == iOSMessageInputField || itemId == swipeDictationRow || itemId == sendAsChannelButtonRow
                || itemId == hideBottomBarRow || itemId == recentEmojisStickersRow
                || itemId == giftButtonRow || itemId == searchPillsRow || itemId == compactChannelPanelRow) {
            expandedBottomBarSettingsSection = true;
        }
        return super.openAtSetting(itemId);
    }

    @Override
    public void scrollToRow(String slug, Runnable unknown) {
        if (java.util.Set.of("centerTitle", "adaptiveWidth", "centerTitleAdaptiveWidth", "unreadBadge", "unreadBadgeIOS", "iOSUnreadBadge", "headerAutoHide", "iosChatHeader", "headerTopBlur", "hideActionBarStatus", "headerRadius", "chatMenuShortcuts").contains(slug)) {
            expandedHeaderSettingsSection = true;
        }
        if (java.util.Set.of("iosInputField", "iOSMessageInputField", "joinedInput", "dynamicSendMerge", "aiCapsule", "menuBeforeAttach", "dictation", "swipeDictation", "hideSendAs", "sendAsChannelButton", "giftButton", "searchPills", "compactChannelPanel", "hideBottomBar", "recentsCounter", "recentEmojisStickers").contains(slug)) {
            expandedBottomBarSettingsSection = true;
        }
        if (("glassLightOutline".equals(slug) || "glassOpacity".equals(slug))
                && (FinegramAppearanceConfig.INSTANCE.getClassicAppearance() || !isGlassBlurOn())) {
            slug = "liquidGlass";
        }
        if (listView != null) updateRows(false);
        super.scrollToRow(slug, unknown);
    }

    private UserCell createUserCell() {
        UserCell userCell = new UserCell(getContext(), 14, 0, false, true, getResourceProvider(), false, false);

        userCell.addButton.setText(getString(R.string.Edit));
        userCell.addButton.setOnClickListener(view1 -> {
            if (getUserConfig().getCurrentUser() == null) {
                return;
            }
            Bundle args = new Bundle();
            args.putBoolean("onlySelect", true);
            args.putBoolean("cgPrefs", true);
            args.putBoolean("allowGlobalSearch", false);
            args.putInt("dialogsType", DialogsActivity.DIALOGS_TYPE_FORWARD);
            args.putBoolean("resetDelegate", false);
            args.putBoolean("closeFragment", true);
            DialogsActivity fragment = new DialogsActivity(args);
            fragment.setDelegate((fragment1, dids, message, param, notify, scheduleDate, scheduleRepeatPeriod, topicsFragment) -> {
                long did = dids.get(0).dialogId;

                String selectedChatId = String.valueOf(did);

                SharedPreferences.Editor editor = MessagesController.getMainSettings(currentAccount).edit();
                editor.putString("CP_CustomChatIDSM", selectedChatId).apply();

                fragment.finishFragment(true);

                updateRows(false);
                return true;
            });
            presentFragment(fragment);
        });

        long chatId = ChatsHelper2.INSTANCE.getCustomChatID();

        TLRPC.Chat chat = MessagesController.getInstance(currentAccount).getChat(-chatId);
        TLRPC.User user = MessagesController.getInstance(currentAccount).getUser(chatId);

        StringBuilder status = new StringBuilder();
        status.append(getString(R.string.EP_CustomChat_Selected_Title));
        status.append(' ');
        status.append("\"");
        status.append(getString(R.string.SavedMessages));
        status.append("\".");

        if (chatId == getUserConfig().clientUserId) {
            userCell.setData("saved_cg", getString(R.string.SavedMessages), "", 0);
        } else if (chat != null) {
            userCell.setData(chat, chat.title, status, 0);
        } else {
            userCell.setData(user, UserObject.getUserName(user), status, 0);
        }

        return userCell;
    }

    public static void showChatMenuItemsConfigurator(BaseFragment fragment) {
        List<MenuItemConfig> menuItems = Arrays.asList(
                new MenuItemConfig(
                        getString(R.string.FG_JumpToBeginning),
                        R.drawable.ic_upward,
                        FinegramChatsConfig.INSTANCE::getShortcut_JumpToBegin,
                        () -> FinegramChatsConfig.INSTANCE.setShortcut_JumpToBegin(!FinegramChatsConfig.INSTANCE.getShortcut_JumpToBegin()),
                        false,
                        false
                ),
                new MenuItemConfig(
                        getString(R.string.FG_DeleteAllFromSelf),
                        R.drawable.msg_delete,
                        FinegramChatsConfig.INSTANCE::getShortcut_DeleteAll,
                        () -> FinegramChatsConfig.INSTANCE.setShortcut_DeleteAll(!FinegramChatsConfig.INSTANCE.getShortcut_DeleteAll()),
                        false,
                        false
                ),
                new MenuItemConfig(
                        getString(R.string.SavedMessages),
                        R.drawable.msg_saved,
                        FinegramChatsConfig.INSTANCE::getShortcut_SavedMessages,
                        () -> FinegramChatsConfig.INSTANCE.setShortcut_SavedMessages(!FinegramChatsConfig.INSTANCE.getShortcut_SavedMessages()),
                        false,
                        false
                ),
                new MenuItemConfig(
                        getString(R.string.FG_ChatMode_Split),
                        R.drawable.menu_sidebar_right,
                        FinegramChatsConfig.INSTANCE::getShortcut_SplitChat,
                        () -> FinegramChatsConfig.INSTANCE.setShortcut_SplitChat(!FinegramChatsConfig.INSTANCE.getShortcut_SplitChat()),
                        false,
                        false
                ),
                new MenuItemConfig(
                        getString(R.string.FG_ChatMode_Floating),
                        R.drawable.msg_openin,
                        FinegramChatsConfig.INSTANCE::getShortcut_FloatingChat,
                        () -> FinegramChatsConfig.INSTANCE.setShortcut_FloatingChat(!FinegramChatsConfig.INSTANCE.getShortcut_FloatingChat()),
                        false,
                        false
                ),
                new MenuItemConfig(
                        getString(R.string.FG_Plugins),
                        R.drawable.msg_settings,
                        FinegramChatsConfig.INSTANCE::getShortcut_Plugins,
                        () -> FinegramChatsConfig.INSTANCE.setShortcut_Plugins(!FinegramChatsConfig.INSTANCE.getShortcut_Plugins()),
                        false,
                        false
                ),
                new MenuItemConfig(
                        getString(R.string.FG_ClearDeletedInChat),
                        R.drawable.msg_clear,
                        FinegramChatsConfig.INSTANCE::getShortcut_ClearDeleted,
                        () -> FinegramChatsConfig.INSTANCE.setShortcut_ClearDeleted(!FinegramChatsConfig.INSTANCE.getShortcut_ClearDeleted()),
                        false,
                        false
                ),
                new MenuItemConfig(
                        "Telegram Browser",
                        R.drawable.msg_language,
                        FinegramChatsConfig.INSTANCE::getShortcut_Browser,
                        () -> FinegramChatsConfig.INSTANCE.setShortcut_Browser(!FinegramChatsConfig.INSTANCE.getShortcut_Browser()),
                        true,
                        false
                ),
                new MenuItemConfig(
                        getString(R.string.CP_AdminActions),
                        R.drawable.msg_admins,
                        () -> false,
                        () -> showChatAdminItemsConfigurator(fragment),
                        false,
                        true
                )
        );

        handleMenuAlert(getString(R.string.CP_ChatMenuShortcuts), menuItems, fragment);
    }

    private static void showChatAdminItemsConfigurator(BaseFragment fragment) {
        List<MenuItemConfig> menuItems = Arrays.asList(
                new MenuItemConfig(
                        getString(R.string.Reactions),
                        R.drawable.msg_reactions2,
                        FinegramChatsConfig.INSTANCE::getAdmins_Reactions,
                        () -> FinegramChatsConfig.INSTANCE.setAdmins_Reactions(!FinegramChatsConfig.INSTANCE.getAdmins_Reactions()),
                        false,
                        false
                ),
                new MenuItemConfig(
                        getString(R.string.ChannelPermissions),
                        R.drawable.msg_permissions,
                        FinegramChatsConfig.INSTANCE::getAdmins_Permissions,
                        () -> FinegramChatsConfig.INSTANCE.setAdmins_Permissions(!FinegramChatsConfig.INSTANCE.getAdmins_Permissions()),
                        false,
                        false
                ),
                new MenuItemConfig(
                        getString(R.string.ChannelAdministrators),
                        R.drawable.msg_admins,
                        FinegramChatsConfig.INSTANCE::getAdmins_Administrators,
                        () -> FinegramChatsConfig.INSTANCE.setAdmins_Administrators(!FinegramChatsConfig.INSTANCE.getAdmins_Administrators()),
                        false,
                        false
                ),
                new MenuItemConfig(
                        getString(R.string.ChannelMembers),
                        R.drawable.msg_groups,
                        FinegramChatsConfig.INSTANCE::getAdmins_Members,
                        () -> FinegramChatsConfig.INSTANCE.setAdmins_Members(!FinegramChatsConfig.INSTANCE.getAdmins_Members()),
                        false,
                        false
                ),
                new MenuItemConfig(
                        getString(R.string.StatisticsAndBoosts),
                        R.drawable.msg_stats,
                        FinegramChatsConfig.INSTANCE::getAdmins_Statistics,
                        () -> FinegramChatsConfig.INSTANCE.setAdmins_Statistics(!FinegramChatsConfig.INSTANCE.getAdmins_Statistics()),
                        false,
                        false
                ),
                new MenuItemConfig(
                        getString(R.string.EventLog),
                        R.drawable.msg_log,
                        FinegramChatsConfig.INSTANCE::getAdmins_RecentActions,
                        () -> FinegramChatsConfig.INSTANCE.setAdmins_RecentActions(!FinegramChatsConfig.INSTANCE.getAdmins_RecentActions()),
                        false,
                        false
                )
        );

        handleMenuAlert(getString(R.string.CP_AdminActions), menuItems, fragment);
    }

    private String getChatListSectionMarginsValue() {
        return switch (FinegramChatsConfig.INSTANCE.getChatListSectionMargins()) {
            case 0 -> getString(R.string.FG_ChatListSections_Margins_None);
            case 2 -> getString(R.string.FG_ChatListSections_Margins_Wide);
            default -> getString(R.string.FG_ChatListSections_Margins_Small);
        };
    }

    private void showChatListSectionMarginsSelector(Runnable runnable) {
        ArrayList<String> configStringKeys = new ArrayList<>();
        ArrayList<Integer> configValues = new ArrayList<>();

        configStringKeys.add(getString(R.string.FG_ChatListSections_Margins_None));
        configValues.add(0);

        configStringKeys.add(getString(R.string.FG_ChatListSections_Margins_Small));
        configValues.add(1);

        configStringKeys.add(getString(R.string.FG_ChatListSections_Margins_Wide));
        configValues.add(2);

        PopupHelper.show(configStringKeys, getString(R.string.FG_ChatListSections_Margins), configValues.indexOf(FinegramChatsConfig.INSTANCE.getChatListSectionMargins()), getContext(), i -> {
            FinegramChatsConfig.INSTANCE.setChatListSectionMargins(configValues.get(i));
            if (runnable != null) runnable.run();
        });
    }

    private String getNotificationSoundValue() {
        return switch (FinegramChatsConfig.INSTANCE.getNotificationSound()) {
            case FinegramChatsConfig.NOTIF_SOUND_DEFAULT -> getString(R.string.Default);
            case FinegramChatsConfig.NOTIF_SOUND_IOS -> "iOS";
            default -> getString(R.string.PopupDisabled);
        };
    }

    private void showNotificationSoundSelector(Runnable runnable) {
        ArrayList<String> configStringKeys = new ArrayList<>();
        ArrayList<Integer> configValues = new ArrayList<>();

        configStringKeys.add(getString(R.string.PopupDisabled));
        configValues.add(FinegramChatsConfig.NOTIF_SOUND_DISABLE);

        configStringKeys.add(getString(R.string.Default));
        configValues.add(FinegramChatsConfig.NOTIF_SOUND_DEFAULT);

        configStringKeys.add("iOS");
        configValues.add(FinegramChatsConfig.NOTIF_SOUND_IOS);

        PopupHelper.show(configStringKeys, getString(R.string.NotificationsSound), configValues.indexOf(FinegramChatsConfig.INSTANCE.getNotificationSound()), getContext(), i -> {
            FinegramChatsConfig.INSTANCE.setNotificationSound(configValues.get(i));
            if (runnable != null) runnable.run();
        });
    }

    private String getVibrationValue() {
        return switch (FinegramChatsConfig.INSTANCE.getVibrateInChats()) {
            case FinegramChatsConfig.VIBRATION_CLICK -> "1";
            case FinegramChatsConfig.VIBRATION_WAVE_FORM -> "2";
            case FinegramChatsConfig.VIBRATION_KEYBOARD_TAP -> "3";
            case FinegramChatsConfig.VIBRATION_LONG -> "4";
            default -> getString(R.string.AutoLockDisabled);
        };
    }

    private void showVibrationSelector(Runnable runnable) {
        ArrayList<String> configStringKeys = new ArrayList<>();
        ArrayList<Integer> configValues = new ArrayList<>();

        configStringKeys.add(getString(R.string.AutoLockDisabled));
        configValues.add(FinegramChatsConfig.VIBRATION_DISABLE);

        configStringKeys.add("1");
        configValues.add(FinegramChatsConfig.VIBRATION_CLICK);

        configStringKeys.add("2");
        configValues.add(FinegramChatsConfig.VIBRATION_WAVE_FORM);

        configStringKeys.add("3");
        configValues.add(FinegramChatsConfig.VIBRATION_KEYBOARD_TAP);

        configStringKeys.add("4");
        configValues.add(FinegramChatsConfig.VIBRATION_LONG);

        PopupHelper.show(configStringKeys, getString(R.string.CP_VibrateInChats), configValues.indexOf(FinegramChatsConfig.INSTANCE.getVibrateInChats()), getContext(), i -> {
            FinegramChatsConfig.INSTANCE.setVibrateInChats(configValues.get(i));
            if (runnable != null) runnable.run();
        });
    }

    private static void handleMenuAlert(String title, List<MenuItemConfig> items, BaseFragment fragment) {
        ArrayList<String> prefTitle = new ArrayList<>();
        ArrayList<Integer> prefIcon = new ArrayList<>();
        ArrayList<Boolean> prefCheck = new ArrayList<>();
        ArrayList<Boolean> prefCheckInvisible = new ArrayList<>();
        ArrayList<Boolean> prefDivider = new ArrayList<>();
        ArrayList<Runnable> clickListener = new ArrayList<>();

        for (MenuItemConfig item : items) {
            prefTitle.add(item.title);
            prefIcon.add(item.iconRes);
            prefCheck.add(item.isChecked.get());
            prefCheckInvisible.add(item.isCheckInvisible);
            prefDivider.add(item.divider);
            clickListener.add(item.toggle);
        }

        PopupHelper.showSwitchAlert(
                title,
                fragment,
                prefTitle,
                prefIcon,
                prefCheck,
                prefCheckInvisible,
                prefDivider,
                clickListener,
                null
        );
    }

    public static class MenuItemConfig {
        String title;
        int iconRes;
        Supplier<Boolean> isChecked;
        Runnable toggle;
        boolean divider;
        boolean isCheckInvisible;

        MenuItemConfig(String title, int iconRes, Supplier<Boolean> isChecked, Runnable toggle, boolean divider, boolean isCheckInvisible) {
            this.title = title;
            this.iconRes = iconRes;
            this.isChecked = isChecked;
            this.toggle = toggle;
            this.divider = divider;
            this.isCheckInvisible = isCheckInvisible;
        }
    }

    @Override
    protected String getKey() {
        return DeeplinkHelper.DeepLinksRepo.FG_Chats;
    }
}
