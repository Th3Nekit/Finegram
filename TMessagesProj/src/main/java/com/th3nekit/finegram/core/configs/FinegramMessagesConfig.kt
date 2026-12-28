/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 *
 * Based on Cherrygram (Copyright github.com/arsLan4k1390, 2022-2026),
 * itself based on Telegram for Android (github.com/DrKLO/Telegram).
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.configs

import org.telegram.messenger.SharedConfig
import android.app.Activity
import android.content.SharedPreferences
import android.os.Build
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.LocaleController
import org.telegram.messenger.UserConfig
import com.th3nekit.finegram.chats.MessageInfoDialog
import com.th3nekit.finegram.chats.gemini.GeminiButtonsLayout
import com.th3nekit.finegram.preferences.boolean
import com.th3nekit.finegram.preferences.int
import com.th3nekit.finegram.preferences.string

object FinegramMessagesConfig {

    private fun isFresh(at: Long) = at != 0L && android.os.SystemClock.elapsedRealtime() - at < 60_000L

    private val sharedPreferences: SharedPreferences = ApplicationLoader.applicationContext.getSharedPreferences("mainconfig", Activity.MODE_PRIVATE)

    var geminiApiKey by sharedPreferences.string("CP_GeminiApiKey", " ")
    var geminiModelName by sharedPreferences.string("CP_GeminiModelName", " ")
    var geminiSystemPrompt by sharedPreferences.string("CP_GeminiSystemPrompt", " ")
    var geminiTemperatureValue by sharedPreferences.int("CP_GeminiTemperature", 5)

    const val TRANSCRIPTION_PROVIDER_TELEGRAM = 0
    const val TRANSCRIPTION_PROVIDER_GEMINI = 1
    var voiceTranscriptionProvider by sharedPreferences.int("CP_VoiceTranscriptionProvider", TRANSCRIPTION_PROVIDER_TELEGRAM)

    var hideBubbleTail by sharedPreferences.boolean("FG_HideBubbleTail", false)

    var blurMessageMenuBackground by sharedPreferences.boolean("CP_BlurMessageMenuBackground", false) { !FinegramAppearanceConfig.classicAppearance }
    var messageMenuOnHold by sharedPreferences.boolean("FG_MessageMenuOnHold", false)
    var msgMenuUnifiedScroll by sharedPreferences.boolean("CP_MsgMenuUnifiedScrollForce", true)
    var msgMenuFixedHeight by sharedPreferences.boolean("CP_MsgMenuFixedHeightForce", true)
    var msgMenuNativeBlur by sharedPreferences.boolean("CP_MsgMenuNativeBlur", Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
    var showSaveForNotifications by sharedPreferences.boolean("CP_ShowSaveForNotifications", true)
    var showGemini by sharedPreferences.boolean("CP_ShowGemini", GeminiButtonsLayout.geminiButtonsVisible())
    var showReply by sharedPreferences.boolean("CP_ShowReply", true)
    var showSaveToGallery by sharedPreferences.boolean("CP_ShowSaveToGallery", true)
    var showCopyPhoto by sharedPreferences.boolean("CP_ShowCopyPhoto", true)
    var showCopyPhotoAsSticker by sharedPreferences.boolean("CP_ShowCopyPhotoAsSticker", false)
    var showSaveToDownloads by sharedPreferences.boolean("CP_ShowSaveToDownloads", true)
    var showShare by sharedPreferences.boolean("CP_ShowShare", true)
    var showClearFromCache by sharedPreferences.boolean("CP_ShowClearFromCache", false)
    var showForward by sharedPreferences.boolean("CP_ShowForward", false)
    var showForwardWoAuthorship by sharedPreferences.boolean("CP_ShowForward_WO_Authorship", false)
    var showViewHistory by sharedPreferences.boolean("CP_ShowViewHistory", true)
    var showSaveMessage by sharedPreferences.boolean("CP_ShowSaveMessage", false)
    var showReport by sharedPreferences.boolean("CP_ShowReport", true)
    var openInExternalApp by sharedPreferences.boolean("CP_OpenInExternalApp", true)

    var showJSON by sharedPreferences.boolean("CP_ShowJSON", false)
    var jacksonJSON_Provider by sharedPreferences.boolean("CP_JacksonJSON_Provider", Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)

    var msgMenuItemsCompactView by sharedPreferences.boolean("CP_MsgMenuItemsCompactView", false)

    @JvmStatic
    fun isCompactForChat(dialogId: Long): Boolean {
        if (compactOverride("On").contains(dialogId)) return true
        if (compactOverride("Off").contains(dialogId)) return false
        return msgMenuItemsCompactView
    }

    @JvmStatic
    @Synchronized
    fun cycleCompactForChat(dialogId: Long): Boolean {
        val on = compactOverride("On").toMutableSet()
        val off = compactOverride("Off").toMutableSet()
        when {
            on.contains(dialogId) -> {
                on.remove(dialogId)
                off.add(dialogId)
            }
            off.contains(dialogId) -> {
                off.remove(dialogId)
            }
            else -> {
                on.add(dialogId)
            }
        }
        sharedPreferences.edit()
            .putString("FG_ChatCompactOverrideOn", on.joinToString(","))
            .putString("FG_ChatCompactOverrideOff", off.joinToString(","))
            .apply()
        return isCompactForChat(dialogId)
    }

    private fun compactOverride(suffix: String): Set<Long> {
        val raw = sharedPreferences.getString("FG_ChatCompactOverride$suffix", "") ?: ""
        if (raw.isEmpty()) return emptySet()
        return raw.split(",").mapNotNull { it.trim().toLongOrNull() }.toSet()
    }

    var largerVoiceMessagesLayout by sharedPreferences.boolean("CP_LargerVoiceMessagesLayout", true)
    var largePhotos by sharedPreferences.boolean(
        "FG_LargePhotos",
        SharedConfig.getDevicePerformanceClass() >= SharedConfig.PERFORMANCE_CLASS_AVERAGE
    )
    var slider_mediaAmplifier by sharedPreferences.int("CP_Slider_MediaAmplifier", 100)
    var stickerCorners by sharedPreferences.int("FG_StickerCorners", 0)
    var slider_stickerAmplifier by sharedPreferences.int("CP_Slider_StickerAmplifier", 100)
    var slider_gifsAmplifier by sharedPreferences.int("CP_Slider_GifsAmplifier", 100)

    var shareDrawStoryButton by sharedPreferences.boolean("CP_ShareDrawStoryButton", true)
    var usersDrawShareButton by sharedPreferences.boolean("CP_UsersDrawShareButton", false)
    var supergroupsDrawShareButton by sharedPreferences.boolean("CP_SupergroupsDrawShareButton", false)
    var channelsDrawShareButton by sharedPreferences.boolean("CP_ChannelsDrawShareButton", true)
    var botsDrawShareButton by sharedPreferences.boolean("CP_BotsDrawShareButton", true)
    var stickersDrawShareButton by sharedPreferences.boolean("CP_StickersDrawShareButton", false)

    var wideMessagesLayout by sharedPreferences.boolean("CP_WideMessagesLayout", false)
    var hideStickerTime by sharedPreferences.boolean("CP_TimeOnStick", false)
    var msgForwardDate by sharedPreferences.boolean("CP_ForwardMsgDate", true)
    var showPencilIcon by sharedPreferences.boolean("AP_PencilIcon", true)

    var enableMsgFilters by sharedPreferences.boolean("CP_EnableMsgFilter", false)
    var msgFiltersElements by sharedPreferences.string("CP_MsgFiltersElements", "")
    var msgFiltersDetectTranslit by sharedPreferences.boolean("CP_MsgFiltersDetectTranslit", false)
    var msgFiltersMatchExactWord by sharedPreferences.boolean("CP_MsgFiltersMatchExactWord", false)
    var msgFiltersDetectEntities by sharedPreferences.boolean("CP_MsgFiltersDetectEntities", false)
    var msgFiltersHideFromBlocked by sharedPreferences.boolean("CP_MsgFiltersHideFromBlocked1", false)
    var msgFiltersHideAllUnderSpoiler by sharedPreferences.boolean("CP_MsgFiltersHideAll", false)
    var msgFiltersCollapseAutomatically by sharedPreferences.boolean("CP_MsgFiltersCollapseAutomatically", false)

    var msgFiltersUseRegex by sharedPreferences.boolean("FG_MsgFiltersUseRegex", false)
    var msgFiltersRegexPatterns by sharedPreferences.string("FG_MsgFiltersRegexPatterns", "")

    var msgFiltersLogic by sharedPreferences.int("FG_MsgFiltersLogic", MSG_FILTERS_LOGIC_OR)

    @JvmStatic
    fun msgFiltersChatList(key: String, account: Int): String =
        sharedPreferences.getString(chatListKey(key, account), "") ?: ""

    @JvmStatic
    fun setMsgFiltersChatList(key: String, account: Int, value: String?) {
        sharedPreferences.edit().putString(chatListKey(key, account), value ?: "").apply()
    }

    private fun chatListKey(key: String, account: Int): String {
        val owner = try {
            UserConfig.getInstance(account).clientUserId
        } catch (e: Throwable) {
            0L
        }
        return if (owner == 0L) "FG_$key" else "FG_${key}_$owner"
    }

    const val MSG_FILTERS_LOGIC_OR = 0
    const val MSG_FILTERS_LOGIC_AND = 1
    var msgFilterTransparentMsg by sharedPreferences.boolean("CP_MsgFilterTransparentMsg", false)

    const val LEFT_BUTTON_FORWARD_WO_AUTHORSHIP = 0
    const val LEFT_BUTTON_REPLY = 1
    const val LEFT_BUTTON_SAVE_MESSAGE= 2
    const val LEFT_BUTTON_DIRECT_SHARE = 3
    const val LEFT_BUTTON_FORWARD_WO_CAPTION = 4
    var leftBottomButton by sharedPreferences.int("CP_LeftBottomButtonAction", LEFT_BUTTON_FORWARD_WO_AUTHORSHIP)

    const val DOUBLE_TAP_ACTION_NONE = 0
    const val DOUBLE_TAP_ACTION_REACTION = 1
    const val DOUBLE_TAP_ACTION_REPLY = 2
    const val DOUBLE_TAP_ACTION_SAVE = 3
    const val DOUBLE_TAP_ACTION_EDIT = 4
    const val DOUBLE_TAP_ACTION_TRANSLATE = 5
    const val DOUBLE_TAP_ACTION_TRANSLATE_GEMINI = 6
    var doubleTapAction by sharedPreferences.int("CP_DoubleTapAction", DOUBLE_TAP_ACTION_REACTION)

    const val MESSAGE_SLIDE_ACTION_REPLY = 0
    const val MESSAGE_SLIDE_ACTION_SAVE = 1
    const val MESSAGE_SLIDE_ACTION_TRANSLATE = 2
    const val MESSAGE_SLIDE_ACTION_DIRECT_SHARE = 3
    const val MESSAGE_SLIDE_ACTION_TRANSLATE_GEMINI = 4
    var messageSlideAction by sharedPreferences.int("CP_MessageSlideAction", MESSAGE_SLIDE_ACTION_REPLY)

    var deleteForAll by sharedPreferences.boolean("CP_DeleteForAll", false)
    var deleteChatForBoth by sharedPreferences.boolean("FG_DeleteChatForBoth", false)
    var clearHistoryForBoth by sharedPreferences.boolean("FG_ClearHistoryForBoth", false)
    var deleteBlockBot by sharedPreferences.boolean("FG_DeleteBlockBot", true)
    var deleteReportSpam by sharedPreferences.boolean("FG_DeleteReportSpam", false)
    var deleteAllFromAuthor by sharedPreferences.boolean("FG_DeleteAllFromAuthor", false)
    var deleteBanAuthor by sharedPreferences.boolean("FG_DeleteBanAuthor", false)
    var confirmVoiceBeforeSend by sharedPreferences.boolean("FG_ConfirmVoiceBeforeSend", false)
    var confirmRoundBeforeSend by sharedPreferences.boolean("FG_ConfirmRoundBeforeSend", false)

    var disableReactionsOverlay by sharedPreferences.boolean("CP_DisableReactionsOverlay", false)
    var disableReactionAnim by sharedPreferences.boolean("CP_DisableReactionAnim", false)
    var disablePremStickAnim by sharedPreferences.boolean("CP_DisablePremStickAnim", false)
    var disablePremStickAutoPlay by sharedPreferences.boolean("CP_DisablePremStickAutoPlay", false)

    @Volatile
    private var gifSpoilersAt = 0L
    var gifSpoilers: Boolean
        get() = isFresh(gifSpoilersAt)
        set(value) {
            gifSpoilersAt = if (value) android.os.SystemClock.elapsedRealtime() else 0L
        }
    var roundGalleryEditor by sharedPreferences.boolean("FG_RoundGalleryEditor", true)
    @Volatile
    private var photoAsStickerAt = 0L
    var photoAsSticker: Boolean
        get() = isFresh(photoAsStickerAt)
        set(value) {
            photoAsStickerAt = if (value) android.os.SystemClock.elapsedRealtime() else 0L
        }
    var motionPhotosEnabled by sharedPreferences.boolean("FG_MotionPhotosEnabled", false)

    var translationKeyboardTarget by sharedPreferences.string("translationKeyboardTarget", "app")
    var translationTarget by sharedPreferences.string("translationTarget", "app")
    const val TRANSLATOR_TELEGRAM = 0
    const val TRANSLATOR_GOOGLE = 1
    const val TRANSLATOR_DEEPL = 2
    const val TRANSLATOR_GEMINI = 3
    var translator by sharedPreferences.int("FG_Translator", TRANSLATOR_TELEGRAM)
    var deeplApiKey by sharedPreferences.string("FG_DeeplApiKey", "")
    var translationTargetGemini by sharedPreferences.string("translationTargetGemini", LocaleController.getInstance().currentLocale.language)

    var createQuoteImage by sharedPreferences.boolean("FG_CreateQuoteImage", true)
    var quoteSticker by sharedPreferences.boolean("FG_QuoteSticker", false)
    var quoteTheme by sharedPreferences.int("FG_QuoteTheme", 0)
    var quoteBackground by sharedPreferences.int("FG_QuoteBackground", 0)
    var quoteAvatars by sharedPreferences.boolean("FG_QuoteAvatars", true)
    var quoteNames by sharedPreferences.boolean("FG_QuoteNames", true)
    var quoteTime by sharedPreferences.boolean("FG_QuoteTime", true)
    var quoteReplies by sharedPreferences.boolean("FG_QuoteReplies", true)
    var quoteRounded by sharedPreferences.boolean("FG_QuoteRounded", true)
    var quoteHeader by sharedPreferences.boolean("FG_QuoteHeader", false)
    var quoteReactions by sharedPreferences.boolean("FG_QuoteReactions", true)
    var quoteMarks by sharedPreferences.boolean("FG_QuoteMarks", true)

    var forwardWithoutCaption by sharedPreferences.boolean("FG_ForwardWoCaption", false)
    var editSideButton by sharedPreferences.boolean("FG_EditSideButton", false)

    var getCustomReactions by sharedPreferences.boolean("FG_GetCustomReactions", false)

    var messageMenuHaptic by sharedPreferences.boolean("FG_MessageMenuHaptic", true)

    @JvmStatic
    fun messageMenuOrder(): List<Int> {
        val raw = sharedPreferences.getString("FG_MessageMenuOrder", "") ?: ""
        if (raw.isEmpty()) return emptyList()
        return raw.split(",").mapNotNull { it.trim().toIntOrNull() }
    }

    @JvmStatic
    fun setMessageMenuOrder(order: List<Int>?) {
        if (order.isNullOrEmpty()) {
            resetMessageMenuOrder()
            return
        }
        sharedPreferences.edit()
            .putString("FG_MessageMenuOrder", order.joinToString(","))
            .apply()
    }

    @JvmStatic
    fun resetMessageMenuOrder() {
        sharedPreferences.edit().remove("FG_MessageMenuOrder").apply()
    }

    @JvmStatic
    fun hiddenMenuOptions(): Set<Int> {
        if (!sharedPreferences.contains("FG_HiddenMenuOptions")) {
            return setOf(MessageInfoDialog.OPTION_MESSAGE_INFO)
        }
        val raw = sharedPreferences.getString("FG_HiddenMenuOptions", "") ?: ""
        if (raw.isEmpty()) return emptySet()
        return raw.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
    }

    @JvmStatic
    fun isMenuOptionHidden(option: Int): Boolean = hiddenMenuOptions().contains(option)

    @JvmStatic
    @Synchronized
    fun setMenuOptionHidden(option: Int, hidden: Boolean) {
        val options = hiddenMenuOptions().toMutableSet()
        if (hidden) options.add(option) else options.remove(option)
        sharedPreferences.edit()
            .putString("FG_HiddenMenuOptions", options.sorted().joinToString(","))
            .apply()
    }

    var localPremiumEmojis by sharedPreferences.boolean("FG_LocalPremiumEmojis", false)
}
