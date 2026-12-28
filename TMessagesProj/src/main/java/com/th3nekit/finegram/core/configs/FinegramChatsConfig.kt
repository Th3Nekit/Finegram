/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 *
 * Based on Cherrygram (Copyright github.com/arsLan4k1390, 2022-2026),
 * itself based on Telegram for Android (github.com/DrKLO/Telegram).
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.configs

import android.app.Activity
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.SharedConfig
import com.th3nekit.finegram.preferences.boolean
import com.th3nekit.finegram.preferences.int

object FinegramChatsConfig: CoroutineScope by CoroutineScope(
    context = SupervisorJob() + Dispatchers.Default
) {

    private val sharedPreferences: SharedPreferences = ApplicationLoader.applicationContext.getSharedPreferences("mainconfig", Activity.MODE_PRIVATE)

    var renderFormulas by sharedPreferences.boolean("FG_RenderFormulas", false)

    var disableSendHints by sharedPreferences.boolean("FG_DisableSendHints", false)

    var hideSponsoredMessages by sharedPreferences.boolean("FG_HideSponsoredMessages", false)
    var hideVideoAds by sharedPreferences.boolean("FG_HideVideoAds", false)

    var swipeDictation by sharedPreferences.boolean("FG_SwipeDictation", false)

    var hideActionBarStatus by sharedPreferences.boolean("FG_HideActionBarStatus", false)

    var hideMuteButton by sharedPreferences.boolean("FG_HideMuteButton", false)

    var weekdayNearDate by sharedPreferences.boolean("FG_WeekdayNearDate", false)

    var glareEffects by sharedPreferences.boolean("CP_GlareEffects", true) { !FinegramAppearanceConfig.classicAppearance }
    var glassPeerTint by sharedPreferences.boolean("FG_GlassPeerTint", false) { !FinegramAppearanceConfig.classicAppearance }
    var glassSolidStroke by sharedPreferences.boolean("FG_GlassSolidStroke", false)
    var centerChatTitle by sharedPreferences.boolean("AP_CenterChatTitle_v2", true)
    var centerChatTitle_AdaptiveWidth by sharedPreferences.boolean("AP_CenterChatTitle_AdaptiveWidth_v2", true)
    var unreadBadgeOnBackButton by sharedPreferences.boolean("CP_UnreadBadgeOnBackButton", centerChatTitle)
    var unreadBadgeOnBackButton_iOS by sharedPreferences.boolean("CP_UnreadBadgeOnBackButton_iOS", centerChatTitle) { !FinegramAppearanceConfig.classicAppearance }

    const val CHAT_HEADER_RADIUS_DEFAULT = 16
    const val CHAT_HEADER_RADIUS_MAX = 23
    var chatHeaderRadius by sharedPreferences.int("FG_ChatHeaderRadius", CHAT_HEADER_RADIUS_DEFAULT)
    var chatHeaderAutoHide by sharedPreferences.boolean("FG_ChatHeaderAutoHide", false)
    var timelineScrubber by sharedPreferences.boolean("FG_TimelineScrubber", true)
    var invisibleInk by sharedPreferences.boolean("FG_InvisibleInk", true)
    var pauseAnimationsOnScroll by sharedPreferences.boolean("FG_PauseAnimationsOnScroll", SharedConfig.getDevicePerformanceClass() <= SharedConfig.PERFORMANCE_CLASS_AVERAGE)
    var livingGlass by sharedPreferences.boolean("FG_LivingGlass", SharedConfig.getDevicePerformanceClass() >= SharedConfig.PERFORMANCE_CLASS_AVERAGE)

    @JvmStatic
    fun scaleChatHeaderRadius(radius: Int, full: Float): Float =
        minOf(full, radius * full / CHAT_HEADER_RADIUS_DEFAULT)

    var shortcut_JumpToBegin by sharedPreferences.boolean("CP_Shortcut_JumpToBegin", true)
    var shortcut_DeleteAll by sharedPreferences.boolean("CP_Shortcut_DeleteAll", true)
    var shortcut_SavedMessages by sharedPreferences.boolean("CP_Shortcut_SavedMessages", false)
    var shortcut_Browser by sharedPreferences.boolean("CP_Shortcut_Browser", false)
    var shortcut_SplitChat by sharedPreferences.boolean("FG_Shortcut_SplitChat", true)
    var shortcut_FloatingChat by sharedPreferences.boolean("FG_Shortcut_FloatingChat", true)
    var shortcut_Plugins by sharedPreferences.boolean("FG_Shortcut_Plugins", true)
    var shortcut_ClearDeleted by sharedPreferences.boolean("FG_Shortcut_ClearDeleted", true)

    var admins_Reactions by sharedPreferences.boolean("CP_Admins_Reactions", false)
    var admins_Permissions by sharedPreferences.boolean("CP_Admins_Permissions", false)
    var admins_Administrators by sharedPreferences.boolean("CP_Admins_Administrators", false)
    var admins_Members by sharedPreferences.boolean("CP_Admins_Members", false)
    var admins_Statistics by sharedPreferences.boolean("CP_Admins_Statistics", false)
    var admins_RecentActions by sharedPreferences.boolean("CP_Admins_RecentActions", false)

    var customWallpapers by sharedPreferences.boolean("CP_CustomWallpapers", true)
    var drawSnowInChat by sharedPreferences.boolean("AP_DrawSnowInChat", false)
    var discussInsteadOfMute by sharedPreferences.boolean("CP_DiscussInsteadOfMute", true)
    var iOSMessageInputField by sharedPreferences.boolean("CP_iOSMessageInputField", true) { !FinegramAppearanceConfig.classicAppearance }
    var joinedInputBubbles by sharedPreferences.boolean("FG_JoinedInputBubbles", false)
    var dynamicSendMerge by sharedPreferences.boolean("FG_DynamicSendMerge", true)
    var aiAttachCapsule by sharedPreferences.boolean("FG_AiAttachCapsule", true)
    var menuBeforeAttach by sharedPreferences.boolean("FG_MenuBeforeAttach", false)
    var iosChatHeader by sharedPreferences.boolean("FG_IosChatHeader", true) { !FinegramAppearanceConfig.classicAppearance }
    var headerTopBlur by sharedPreferences.boolean("FG_HeaderTopBlur", true) { !FinegramAppearanceConfig.classicAppearance }
    var glassContrast by sharedPreferences.boolean("FG_GlassContrast", true) { !FinegramAppearanceConfig.classicAppearance }
    var giftButtonInInput by sharedPreferences.boolean("FG_GiftButtonInInput", true) { !FinegramAppearanceConfig.classicAppearance }
    var searchPills by sharedPreferences.boolean("FG_SearchPills", true) { !FinegramAppearanceConfig.classicAppearance }
    var compactChannelPanel by sharedPreferences.boolean("FG_CompactChannelPanel", true) { !FinegramAppearanceConfig.classicAppearance }
    var hideSendAsChannel by sharedPreferences.boolean("CP_HideSendAsChannel", false)
    var hideMuteUnmuteButton by sharedPreferences.boolean("CP_HideMuteUnmuteButton", false)
    var slider_RecentEmojisAmplifier by sharedPreferences.int("CP_Slider_RecentEmojisAmplifier", 45)
    var slider_RecentStickersAmplifier by sharedPreferences.int("CP_Slider_RecentStickersAmplifier", 20)

    var customChatForSavedMessages by sharedPreferences.boolean("CP_CustomChatForSavedMessages", false)
    var hideKeyboardOnScrollIntensity by sharedPreferences.int("CP_HideKeyboardOnScrollIntensity", 5)
    var interactiveHideKeyboard by sharedPreferences.boolean("FG_InteractiveHideKeyboard", true)
    var inlineHighlights by sharedPreferences.boolean("FG_InlineHighlights", true)
    var hidePinnedInChannels by sharedPreferences.boolean("FG_HidePinnedInChannels", false)

    var autoQuoteReplies by sharedPreferences.boolean("CP_AutoQuoteReplies", false)
    var disableSwipeToNext by sharedPreferences.boolean("CP_DisableSwipeToNext", false)
    var disableVibration by sharedPreferences.boolean("CP_DisableVibration", false)
    var openLinksInIV by sharedPreferences.boolean("CP_OpenLinksInIV", false)

    var showIdSearch by sharedPreferences.boolean("FG_ShowIdSearch", true)

    var lastSeenExactTime by sharedPreferences.boolean("FG_LastSeenExactTime", false)

    var recordMultiMic by sharedPreferences.boolean("CP_RecordMultiMic", true)

    var recordInStereo by sharedPreferences.boolean("CP_RecordInStereo", false)

    var voiceMessagesAutoPlay by sharedPreferences.boolean("CP_VoiceMessagesAutoPlay", true)
    var playVideoOnVolume by sharedPreferences.boolean("CP_PlayVideo", false)
    var autoPauseVideo by sharedPreferences.boolean("CP_AutoPauseVideo", false)
    var videoSeekDuration by sharedPreferences.int("CP_VideoSeekDuration", 10)

    const val NOTIF_SOUND_DISABLE = 0
    const val NOTIF_SOUND_DEFAULT = 1
    const val NOTIF_SOUND_IOS = 2
    var notificationSound by sharedPreferences.int("CP_Notification_Sound", NOTIF_SOUND_IOS)

    const val VIBRATION_DISABLE = 0
    const val VIBRATION_CLICK = 1
    const val VIBRATION_WAVE_FORM = 2
    const val VIBRATION_KEYBOARD_TAP = 3
    const val VIBRATION_LONG = 4
    var vibrateInChats by sharedPreferences.int("CP_VibrationInChats", VIBRATION_DISABLE)

    var forwardAuthorship by sharedPreferences.boolean("FG_ForwardAuthorship", true)
    var forwardCaptions by sharedPreferences.boolean("FG_ForwardCaptions", true)
    var forwardNotify by sharedPreferences.boolean("FG_ForwardNotify", true)

    var noAuthorship by sharedPreferences.boolean("FG_NoAuthorship", false)
    var noCaptions by sharedPreferences.boolean("FG_NoCaptions", false)

    const val FILTER_NONE = 0
    const val FILTER_PHOTOS = 1
    const val FILTER_VIDEOS = 2
    const val FILTER_VOICE_MESSAGES = 3
    const val FILTER_VIDEO_MESSAGES = 4
    const val FILTER_FILES = 5
    const val FILTER_MUSIC = 6
    const val FILTER_GIFS = 7
    const val FILTER_GEO = 8
    const val FILTER_CONTACTS = 9
    const val FILTER_MENTIONS = 10
    var messagesSearchFilter by sharedPreferences.int("messagesSearchFilter", FILTER_NONE)

    var unarchiveOnSwipe by sharedPreferences.boolean("FG_UnarchiveOnSwipe", false)
    var sortByUnread by sharedPreferences.boolean("FG_SortByUnread", false)

    @Volatile
    private var owedReplyCached: Boolean = sharedPreferences.getBoolean("FG_OwedReplyIndicator_v2", true)

    var showOwedReplyIndicator: Boolean
        get() = owedReplyCached
        set(value) {
            owedReplyCached = value
            sharedPreferences.edit().putBoolean("FG_OwedReplyIndicator_v2", value).apply()
        }

    @Volatile
    private var glassLightOutlineCached: Boolean = sharedPreferences.getBoolean("FG_GlassLightOutline", true)

    var glassLightOutline: Boolean
        get() = glassLightOutlineCached
        set(value) {
            glassLightOutlineCached = value
            sharedPreferences.edit().putBoolean("FG_GlassLightOutline", value).apply()
        }

    @Volatile
    private var glassOpacityCached: Int = sharedPreferences.getInt("FG_GlassOpacity", 85).coerceIn(40, 100)

    var glassOpacity: Int
        get() = glassOpacityCached
        set(value) {
            val clamped = value.coerceIn(40, 100)
            glassOpacityCached = clamped
            sharedPreferences.edit().putInt("FG_GlassOpacity", clamped).apply()
        }

    @Volatile
    private var chatListSectionsCached: Boolean = sharedPreferences.getBoolean("FG_ChatListSections", false)

    var chatListSections: Boolean
        get() = chatListSectionsCached
        set(value) {
            chatListSectionsCached = value
            sharedPreferences.edit().putBoolean("FG_ChatListSections", value).apply()
        }

    @Volatile
    private var chatListSectionPinnedCached: Boolean = sharedPreferences.getBoolean("FG_ChatListSectionPinned", true)

    var chatListSectionPinned: Boolean
        get() = chatListSectionPinnedCached
        set(value) {
            chatListSectionPinnedCached = value
            sharedPreferences.edit().putBoolean("FG_ChatListSectionPinned", value).apply()
        }

    @Volatile
    private var chatListSectionUnreadCached: Boolean = sharedPreferences.getBoolean("FG_ChatListSectionUnread", false)

    var chatListSectionUnread: Boolean
        get() = chatListSectionUnreadCached
        set(value) {
            chatListSectionUnreadCached = value
            sharedPreferences.edit().putBoolean("FG_ChatListSectionUnread", value).apply()
        }

    @Volatile
    private var chatListSectionRadiusCached: Int = sharedPreferences.getInt("FG_ChatListSectionRadius", 16).coerceIn(8, 28)

    var chatListSectionRadius: Int
        get() = chatListSectionRadiusCached
        set(value) {
            val clamped = value.coerceIn(8, 28)
            chatListSectionRadiusCached = clamped
            sharedPreferences.edit().putInt("FG_ChatListSectionRadius", clamped).apply()
        }

    @Volatile
    private var chatListSectionMarginsCached: Int = sharedPreferences.getInt("FG_ChatListSectionMargins", 1).coerceIn(0, 2)

    var chatListSectionMargins: Int
        get() = chatListSectionMarginsCached
        set(value) {
            val clamped = value.coerceIn(0, 2)
            chatListSectionMarginsCached = clamped
            sharedPreferences.edit().putInt("FG_ChatListSectionMargins", clamped).apply()
        }

    @Volatile
    private var chatListSectionsInTopicsCached: Boolean = sharedPreferences.getBoolean("FG_ChatListSectionsInTopics", true)

    var chatListSectionsInTopics: Boolean
        get() = chatListSectionsInTopicsCached
        set(value) {
            chatListSectionsInTopicsCached = value
            sharedPreferences.edit().putBoolean("FG_ChatListSectionsInTopics", value).apply()
        }

}