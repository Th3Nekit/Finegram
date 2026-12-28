/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.preferences.helpers;

public final class LinkedRows {

    private LinkedRows() {
    }

    public static String parentOf(String page, String slug) {
        if (page == null || slug == null) return null;
        return switch (page) {
            case "cg_appearance" -> switch (slug) {
                case "drawerColorful", "sideDrawerPhone", "sideDrawerRounded", "bottomTabsWithDrawer", "sideDrawerItems" -> "sideDrawer";
                default -> null;
            };
            case "cg_tabs" -> switch (slug) {
                case "tabBarLens", "showTitles", "showTabTitle", "searchButton", "tabsPreview" -> "enableTabs";
                default -> null;
            };
            case "cg_badges" -> switch (slug) {
                case "animation", "underName" -> "show";
                default -> null;
            };
            case "cg_chats" -> switch (slug) {
                case "livingGlass" -> "glareEffects";
                case "adaptiveWidth", "centerTitleAdaptiveWidth" -> "centerTitle";
                case "unreadBadgeIOS", "iOSUnreadBadge" -> "unreadBadge";
                case "chatListSectionPinned", "chatListSectionUnread", "chatListSectionRadius", "chatListSectionMargins", "chatListSectionsInTopics" -> "chatListSections";
                case "recordInStereo" -> "multiMic";
                default -> null;
            };
            case "cg_messages" -> "deeplKey".equals(slug) ? "translator" : null;
            case "cg_message_menu" -> switch (slug) {
                case "menuOnHold", "messageMenuOnHold" -> "iosMsgMenu";
                default -> null;
            };
            case "cg_filters" -> "filterLogic".equals(slug) ? "useRegex" : null;
            case "cg_folders" -> switch (slug) {
                case "includeMutedInCounters", "includeMuted" -> "hideCounterInTabs";
                case "cornerBadges" -> "style";
                default -> null;
            };
            case "cg_player" -> switch (slug) {
                case "cover", "breath", "accent" -> "fullscreen";
                case "background" -> "material";
                case "miniGlass" -> "miniMaterial";
                case "progress", "roundCover", "equalizer" -> "card";
                default -> null;
            };
            case "cg_saved_messages" -> switch (slug) {
                case "log", "clearAll", "keepDeletedFor", "keepDays", "deletedDoubleTap", "doubleTap", "doubleTapConfirm", "deletion" -> "deleted";
                default -> null;
            };
            case "cg_text_animation" -> switch (slug) {
                case "appearDuration", "appearSlide", "appearBlur" -> "appear";
                case "cursorSpeed" -> "cursor";
                case "particleCount", "particleSpeed", "particleSize" -> "particles";
                default -> null;
            };
            case "cg_camera" -> switch (slug) {
                case "manualCameraFront", "manualCameraRear", "manualCameraUltraWide" -> "manualCamera";
                case "roundBlurStrength" -> "roundBlur";
                case "startFromUW" -> "startFromUltraWide";
                case "dualCamera" -> "cameraUseDualCamera";
                case "aspectRatio" -> "cameraAspectRatio";
                case "fps" -> "cameraXFpsRange";
                default -> null;
            };
            case "cg_general" -> switch (slug) {
                case "actionbarCrossfade" -> "navigation";
                case "notificationReactionEmoji" -> "notificationReactions";
                case "backgroundWork" -> "residentNotification";
                case "ignoreMentionsExclusions", "ignoreMentionsAutoRead" -> "ignoreMentions";
                default -> null;
            };
            default -> null;
        };
    }
}
