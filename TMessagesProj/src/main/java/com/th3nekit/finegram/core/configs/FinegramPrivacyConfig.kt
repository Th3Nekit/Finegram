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
import org.telegram.messenger.ApplicationLoader
import com.th3nekit.finegram.preferences.boolean
import com.th3nekit.finegram.preferences.int
import com.th3nekit.finegram.preferences.string

object FinegramPrivacyConfig: CoroutineScope by CoroutineScope(
    context = SupervisorJob() + Dispatchers.Default
) {

    private val sharedPreferences: SharedPreferences = ApplicationLoader.applicationContext.getSharedPreferences("mainconfig", Activity.MODE_PRIVATE)

    var peekOnline by sharedPreferences.boolean("FG_PeekOnline", false)
    var peekOnlineAutoRefresh by sharedPreferences.boolean("FG_PeekOnlineAutoRefresh", false)
    var botWidgets by sharedPreferences.boolean("FG_BotWidgets", false)

    var ghostInMenu by sharedPreferences.boolean("FG_GhostInMenu", true)
    var ownLastSeen by sharedPreferences.boolean("FG_OwnLastSeen", true)
    var ghostMode by sharedPreferences.boolean("FG_GhostMode", false)

    var ghostHideOnline by sharedPreferences.boolean("FG_GhostHideOnline", true)

    var ghostHideTyping by sharedPreferences.boolean("FG_GhostHideTyping", true)

    var ghostHideReading by sharedPreferences.boolean("FG_GhostHideReading", true)

    var ghostHideStoryViews by sharedPreferences.boolean("FG_GhostHideStoryViews", true)

    var ghostOfflineAfterSend by sharedPreferences.boolean("FG_GhostOfflineAfterSend", false)

    var saveDeleted by sharedPreferences.boolean("FG_SaveDeleted", false)

    var savedDeletedDays by sharedPreferences.int("FG_SavedDeletedDays", 0)

    var deletedDoubleTap by sharedPreferences.boolean("FG_DeletedDoubleTap", false)

    var deletedDoubleTapConfirm by sharedPreferences.boolean("FG_DeletedDoubleTapConfirm", true)

    var keepCopyChecked by sharedPreferences.boolean("FG_KeepCopyChecked", true)

    var saveDeletedFromBots by sharedPreferences.boolean("FG_SaveDeletedFromBots", false)

    var saveDeletedFromChannels by sharedPreferences.boolean("FG_SaveDeletedFromChannels", false)

    var hideProxySponsor by sharedPreferences.boolean("SP_NoProxySponsor", true)

    var lockedChatsRememberSeconds by sharedPreferences.int("FG_LockedChatsRemember", 0)

    var hideArchiveFromChatsList by sharedPreferences.boolean("SP_HideArchiveFromChatsList", false)
    var askBiometricsToOpenArchive by sharedPreferences.boolean("SP_AskBiometricsToOpenArchive", false)
    var askBiometricsToOpenEncrypted by sharedPreferences.boolean("SP_AskBiometricsToOpenEncrypted", false)
    var askBiometricsToOpenChat by sharedPreferences.boolean("SP_AskBiometricsToOpenChat", false)
    var askPasscodeBeforeDelete by sharedPreferences.boolean("SP_AskPinBeforeDelete", false)
    var allowSystemPasscode by sharedPreferences.boolean("SP_AllowSystemPasscode", false)

    var hideArchivedStories by sharedPreferences.boolean("CP_HideArchivedStories", false)

    var localPremium by sharedPreferences.boolean("FG_LocalPremium", false)

    var allowScreenshots by sharedPreferences.boolean("FG_AllowScreenshots", false)

    var dimDeleted by sharedPreferences.boolean("FG_DimDeleted", false)
    var customDeletedMark by sharedPreferences.boolean("FG_CustomDeletedMark", false)
    var deletedMarkText by sharedPreferences.string("FG_DeletedMarkText", "")
    var deletedMarkColor by sharedPreferences.int("FG_DeletedMarkColor", 0)

    var pseudoForward by sharedPreferences.boolean("FG_PseudoForward", false)

    var keepEdits by sharedPreferences.boolean("FG_KeepEdits", false)

    var saveSelfDestruct by sharedPreferences.boolean("FG_SaveSelfDestruct", true)

}