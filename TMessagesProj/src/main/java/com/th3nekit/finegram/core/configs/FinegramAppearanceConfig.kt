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
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.SharedConfig
import com.th3nekit.finegram.core.icons.icon_replaces.BaseIconReplace
import com.th3nekit.finegram.core.icons.icon_replaces.NoIconReplace
import com.th3nekit.finegram.core.icons.icon_replaces.SolarIconReplace
import com.th3nekit.finegram.preferences.boolean
import com.th3nekit.finegram.preferences.float
import com.th3nekit.finegram.preferences.int
import com.th3nekit.finegram.preferences.string

object FinegramAppearanceConfig {

    private val sharedPreferences: SharedPreferences = ApplicationLoader.applicationContext.getSharedPreferences("mainconfig", Activity.MODE_PRIVATE)

    var classicAppearance by sharedPreferences.boolean("FG_ClassicAppearance", false)
    var expressiveStyle by sharedPreferences.boolean("FG_M3Expressive", true)

    var centerTitle by sharedPreferences.boolean("AP_CenterTitle", true)
    var headerTitleMarquee by sharedPreferences.boolean("FG_HeaderTitleMarquee", true)
    var dialogIdentityAnimation by sharedPreferences.boolean("FG_DialogIdentityAnimation", true)
    var hideSearchFiled by sharedPreferences.boolean("AP_HideSearchField", false)
    var iosSearchBar by sharedPreferences.boolean("FG_IosSearchBar", true) { !classicAppearance }

    var sideDrawer by sharedPreferences.boolean("FG_NavigationDrawer", true)

    var bottomTabsWithDrawer by sharedPreferences.boolean("FG_BottomTabsWithDrawer", bottomTabsByDefault())

    private fun bottomTabsByDefault(): Boolean {
        val key = "bottomTabsByDefault"
        if (!sharedPreferences.contains(key)) {
            val context = ApplicationLoader.applicationContext
            val fresh = runCatching {
                val info = context.packageManager.getPackageInfo(context.packageName, 0)
                info.firstInstallTime == info.lastUpdateTime
            }.getOrDefault(false)
            sharedPreferences.edit().putBoolean(key, fresh).apply()
            return fresh
        }
        return sharedPreferences.getBoolean(key, false)
    }

    fun bottomTabsVisible(): Boolean = showMainTabs && (!sideDrawer || bottomTabsWithDrawer)

    var sideDrawerRounded by sharedPreferences.boolean("FG_SideDrawerRounded", true)

    var drawerColorful by sharedPreferences.boolean("FG_DrawerColorful", true) { !classicAppearance }

    var sideDrawerPhone by sharedPreferences.boolean("FG_SideDrawerPhone", true)

    var whatsNewSection by sharedPreferences.boolean("FG_WhatsNewSection", true)
    var badges by sharedPreferences.boolean("FG_Badges", true)
    var badgeAnimation by sharedPreferences.boolean("FG_BadgeAnimation", true)
    var badgeUnderName by sharedPreferences.boolean("FG_BadgeUnderName", true)

    var drawSnowInActionBar by sharedPreferences.boolean("AP_DrawSnowInActionBar", false)

    const val ICON_REPLACE_NONE = 0
    const val ICON_REPLACE_SOLAR = 1

    var iconReplacement by sharedPreferences.int("AP_Icon_Replacements1", ICON_REPLACE_SOLAR)
    private val solarIconReplace: BaseIconReplace by lazy(LazyThreadSafetyMode.PUBLICATION) { SolarIconReplace() }
    private val noIconReplace: BaseIconReplace by lazy(LazyThreadSafetyMode.PUBLICATION) { NoIconReplace() }

    fun getCurrentIconPack(): BaseIconReplace {
        return when (iconReplacement) {
            ICON_REPLACE_SOLAR -> solarIconReplace
            else -> noIconReplace
        }
    }

    var activeIconPackId by sharedPreferences.string("FG_ActiveIconPack", "")

    var composerEffects by sharedPreferences.boolean("FG_ComposerEffects", false)
    var composerCursorGlide by sharedPreferences.boolean("FG_ComposerCursorGlide", false)
    var composerAppear by sharedPreferences.boolean("FG_ComposerAppear", false)

    var composerAppearDuration by sharedPreferences.int("FG_ComposerAppearDuration", 300)

    var composerAppearSlide by sharedPreferences.int("FG_ComposerAppearSlide", 20)

    var composerAppearBlur by sharedPreferences.int("FG_ComposerAppearBlur", 10)

    var composerParticleCount by sharedPreferences.int("FG_ComposerParticles", 5)

    var composerParticleSpeed by sharedPreferences.int("FG_ComposerParticleSpeed", 100)

    var composerParticleSize by sharedPreferences.int("FG_ComposerParticleSize", 100)

    var composerCursorSpeed by sharedPreferences.int("FG_ComposerCursorSpeed", 25)

    var groupOnlineIndicator by sharedPreferences.boolean("FG_GroupOnlineIndicator", false)

    var mediaGlow by sharedPreferences.boolean("FG_MediaGlow", false)

    var strongerBlur by sharedPreferences.boolean("FG_StrongerBlur", false)

    var customTitleEnabled by sharedPreferences.boolean("FG_CustomTitleEnabled", false)
    var customTitleText by sharedPreferences.string("FG_CustomTitleText", "")

    var forumAvatarsLikeChats by sharedPreferences.boolean("FG_ForumAvatarsLikeChats", false)

    var avatarCorners by sharedPreferences.float("FG_AvatarCorners", 30f)

    const val SWITCH_TELEGRAM = 0
    const val SWITCH_ONE_UI = 1
    const val SWITCH_MATERIAL3 = 2
    const val SWITCH_IOS = 3

    var switchStyle by sharedPreferences.int("AP_SwitchStyle", SWITCH_MATERIAL3)

    var iosChatList by sharedPreferences.boolean("FG_IosChatList", false) { !classicAppearance }

    var disableDividers by sharedPreferences.boolean("AP_DisableDividers", true)

    var tabsHideAllChats by sharedPreferences.boolean("CP_NewTabs_RemoveAllChats", false)
    var tabsNoUnread by sharedPreferences.boolean("CP_NewTabs_NoCounter", false)
    var tabsIncludeMutedInCounter by sharedPreferences.boolean("CP_TabsIncludeMutedInCounter", true)
    var folderCornerBadges by sharedPreferences.boolean("FG_FolderCornerBadges", false)

    const val TAB_TYPE_MIX = 0
    const val TAB_TYPE_TEXT = 1
    const val TAB_TYPE_ICON = 2
    var tabMode by sharedPreferences.int("AP_TabMode", TAB_TYPE_MIX)

    var tabStyleStroke by sharedPreferences.boolean("AP_TabStyleAddStroke", false)
    var folderNameInHeader by sharedPreferences.boolean("AP_FolderNameInHeader", true)
    var folderCovers by sharedPreferences.boolean("FG_FolderCovers", true)
    var foldersAtBottom by sharedPreferences.boolean("AP_FoldersAtBottom", false)

    var showMainTabs by sharedPreferences.boolean("AP_ShowMainTabs", true)
    var openSettingsBySwipe by sharedPreferences.boolean("AP_OpenSettingsBySwipe", false)

    const val MAIN_TABS_ORDER_BEFORE = "SETTINGS,CHATS,!PROFILE,!CONTACTS,!CALLS,SEARCH"

    const val MAIN_TABS_ORDER_DEFAULT = "PROFILE,CHATS,SETTINGS,!CONTACTS,!CALLS,!SEARCH"

    var mainTabsOrder by sharedPreferences.string("AP_MainTabsPosition_New", MAIN_TABS_ORDER_DEFAULT)
    private var showSearchInTabsSetting by sharedPreferences.boolean("AP_ShowSearchInTabs_New", true)

    var showSearchInTabs: Boolean
        get() = if (sharedPreferences.contains("FG_SearchInTabs")) {
            sharedPreferences.getBoolean("FG_SearchInTabs", false)
        } else {
            showSearchInTabsSetting && hideSearchFiled
        }
        set(value) {
            sharedPreferences.edit().putBoolean("FG_SearchInTabs", value).apply()
        }
    var showMainTabsTitle by sharedPreferences.boolean("AP_ShowMainTabsTitle", true)
    var tabBarLens by sharedPreferences.boolean("FG_TabBarLens", true) { !classicAppearance }
    var mainTabsForceOpenChats by sharedPreferences.boolean("AP_MainTabsForceOpenChats", false)

    var showSeconds by sharedPreferences.boolean("CP_ShowSeconds", false)
    var disablePremiumStatuses by sharedPreferences.boolean("CP_DisablePremiumStatuses", SharedConfig.getDevicePerformanceClass() == SharedConfig.PERFORMANCE_CLASS_LOW)
    var replyBackground by sharedPreferences.boolean("CP_ReplyBackground", SharedConfig.getDevicePerformanceClass() >= SharedConfig.PERFORMANCE_CLASS_AVERAGE)
    var replyCustomColors by sharedPreferences.boolean("CP_ReplyCustomColors", SharedConfig.getDevicePerformanceClass() >= SharedConfig.PERFORMANCE_CLASS_AVERAGE)
    var replyBackgroundEmoji by sharedPreferences.boolean("CP_ReplyBackgroundEmoji", SharedConfig.getDevicePerformanceClass() >= SharedConfig.PERFORMANCE_CLASS_AVERAGE)
    var profileHidePhoneNumber by sharedPreferences.boolean("CP_ProfileHidePhoneNumber", true)
    var phoneCountry by sharedPreferences.boolean("FG_PhoneCountry", true)
    var profileChannelPreview by sharedPreferences.boolean("CP_ProfileChannelPreview", true)

    const val ID_DC_NONE = 0
    const val ID_DC = 1

    var showIDDC_old by sharedPreferences.int("AP_ShowID_DC", ID_DC_NONE)
    var showIDDC by sharedPreferences.boolean("AP_ShowID_DC_new", false)

    var profileBirthDatePreview by sharedPreferences.boolean("CP_ProfileBirthDatePreview", true)
    var profileBusinessPreview by sharedPreferences.boolean("CP_ProfileBusinessPreview", true)
    var profileBackgroundColor by sharedPreferences.boolean("CP_ProfileBackgroundColor", SharedConfig.getDevicePerformanceClass() >= SharedConfig.PERFORMANCE_CLASS_AVERAGE)
    var profileBackgroundEmoji by sharedPreferences.boolean("CP_ProfileBackgroundEmoji", SharedConfig.getDevicePerformanceClass() >= SharedConfig.PERFORMANCE_CLASS_AVERAGE)
    var profileColorFade by sharedPreferences.boolean("FG_ProfileColorFade", true)
    var profileAccentPage by sharedPreferences.boolean("FG_ProfileAccentPage", true)
    var profileTintCards by sharedPreferences.boolean("FG_ProfileTintCards", true)
    var profileModern by sharedPreferences.boolean("FG_ProfileModern", true) { !classicAppearance }
    var profileButtonLabels by sharedPreferences.boolean("FG_ProfileButtonLabels", false)

    var showAccounts by sharedPreferences.boolean("AP_ShowAccounts", true)
    var marketPlaceDrawerButton by sharedPreferences.boolean("AP_MarketplaceDrawerButton", true)

}
