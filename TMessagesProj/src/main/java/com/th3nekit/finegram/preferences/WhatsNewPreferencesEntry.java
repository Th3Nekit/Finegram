/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.preferences;

import static org.telegram.messenger.LocaleController.getString;

import android.view.View;

import com.th3nekit.finegram.badges.ui.FGBadgesPreferencesEntry;
import com.th3nekit.finegram.preferences.anonymity.GhostPreferencesEntry;
import com.th3nekit.finegram.preferences.tabs.MainTabsPreferencesEntry;

import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;
import java.util.function.Supplier;

public class WhatsNewPreferencesEntry extends BaseCGPreferencesEntry {

    private static final class Feature {
        final int section;
        final int title;
        final Supplier<BaseFragment> screen;
        final String slug;

        Feature(int section, int title, Supplier<BaseFragment> screen, String slug) {
            this.section = section;
            this.title = title;
            this.screen = screen;
            this.slug = slug;
        }
    }

    private static final Feature[] FEATURES = {
            new Feature(R.string.FilterChats, R.string.FG_IosChatHeader, ChatsPreferencesEntry::new, "iosChatHeader"),
            new Feature(R.string.FilterChats, R.string.FG_HeaderTopBlur, ChatsPreferencesEntry::new, "headerTopBlur"),
            new Feature(R.string.FilterChats, R.string.FG_GlassContrast, ChatsPreferencesEntry::new, "glassContrast"),
            new Feature(R.string.FilterChats, R.string.FG_AiCapsule, ChatsPreferencesEntry::new, "aiCapsule"),
            new Feature(R.string.FilterChats, R.string.FG_GiftButtonInInput, ChatsPreferencesEntry::new, "giftButton"),
            new Feature(R.string.FilterChats, R.string.FG_SearchPills, ChatsPreferencesEntry::new, "searchPills"),
            new Feature(R.string.FilterChats, R.string.FG_CompactChannelPanel, ChatsPreferencesEntry::new, "compactChannelPanel"),
            new Feature(R.string.CP_Category_Camera, R.string.FG_RoundTelegramCamera, CameraPreferencesEntry::new, "telegramRoundCamera"),
            new Feature(R.string.FG_Menu_Messages, R.string.FG_Translator, MessagesPreferencesEntry::new, "translator"),
            new Feature(R.string.FG_Menu_Messages, R.string.FG_StickerCorners, MessagesPreferencesEntry::new, "stickerCorners"),
            new Feature(R.string.FG_Menu_Messages, R.string.FG_Deletion_Title, DeletionPreferencesEntry::new, "deleteForAll"),
            new Feature(R.string.AP_Header_Appearance, R.string.FG_SearchButton, AppearancePreferencesEntry::new, "hideSearchBar"),
            new Feature(R.string.AP_Header_Appearance, R.string.FG_IosSearchBar, AppearancePreferencesEntry::new, "iosSearchBar"),
            new Feature(R.string.AP_Header_Appearance, R.string.FG_DrawerColorful, AppearancePreferencesEntry::new, "drawerColorful"),
            new Feature(R.string.AP_Header_Appearance, R.string.FG_TabBarLens, MainTabsPreferencesEntry::new, "tabBarLens"),
            new Feature(R.string.AP_Header_Appearance, R.string.FG_SwitchStyle, AppearancePreferencesEntry::new, "oneUI_Switches"),
            new Feature(R.string.FG_Badges, R.string.FG_Badges_Show, FGBadgesPreferencesEntry::new, "show"),
            new Feature(R.string.FG_Badges, R.string.FG_Badges_UnderName, FGBadgesPreferencesEntry::new, "underName"),
            new Feature(R.string.FG_Menu_Profiles, R.string.FG_PhoneCountry, MessagesAndProfilesPreferencesEntry::new, "phoneCountry"),
            new Feature(R.string.FG_Menu_Profiles, R.string.FG_ProfileTintCards, MessagesAndProfilesPreferencesEntry::new, "profileTintCards"),
            new Feature(R.string.FG_Player_Title, R.string.FG_Player_MiniRing, MusicPlayerPreferencesEntry::new, "miniRing"),
            new Feature(R.string.FG_Player_Title, R.string.FG_Player_Material, MusicPlayerPreferencesEntry::new, "material"),
            new Feature(R.string.FG_Player_Title, R.string.FG_Player_MiniMaterial, MusicPlayerPreferencesEntry::new, "miniMaterial"),
            new Feature(R.string.FG_Player_Title, R.string.FG_Player_Dance, MusicPlayerPreferencesEntry::new, "dance"),
            new Feature(R.string.FG_Ghost, R.string.FG_Ghost_InMenu, GhostPreferencesEntry::new, "ghostInMenu"),
            new Feature(R.string.FG_Ghost, R.string.FG_Ghost_OwnLastSeen, GhostPreferencesEntry::new, "ownLastSeen"),
    };

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.FG_WhatsNew);
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        int section = 0;
        for (int i = 0; i < FEATURES.length; i++) {
            final Feature feature = FEATURES[i];
            if (feature.section != section) {
                if (section != 0) items.add(UItem.asShadow(null));
                section = feature.section;
                items.add(UItem.asHeader(getString(section)));
            }
            items.add(UItem.asButton(i + 1, getString(feature.title)));
        }
        items.add(UItem.asShadow(getString(R.string.FG_WhatsNew_Info)));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id < 1 || item.id > FEATURES.length) return;
        final Feature feature = FEATURES[item.id - 1];
        final BaseFragment screen = feature.screen.get();
        final String slug = feature.slug;
        if (screen instanceof BaseCGPreferencesEntry) {
            ((BaseCGPreferencesEntry) screen).scrollToRow(slug, null);
        } else if (screen instanceof MessagesAndProfilesPreferencesEntry) {
            ((MessagesAndProfilesPreferencesEntry) screen).scrollToRow(slug, null);
        }
        presentFragment(screen);
    }

    @Override
    protected String getKey() {
        return "cg_whats_new";
    }
}
