/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.preferences;

import static org.telegram.messenger.LocaleController.getString;

import android.view.View;

import com.th3nekit.finegram.core.configs.FinegramNewYearConfig;
import com.th3nekit.finegram.core.helpers.DeeplinkHelper;
import com.th3nekit.finegram.newyear.FGFireworksView;
import com.th3nekit.finegram.newyear.NewYear;
import com.th3nekit.finegram.preferences.helpers.SettingsHelper;

import org.telegram.messenger.R;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;

public class NewYearPreferencesEntry extends BaseCGPreferencesEntry {

    private final int enabledRow = 1;
    private final int seasonRow = 2;
    private final int garlandRow = 3;
    private final int countdownRow = 4;
    private final int frostRow = 5;
    private final int starRow = 6;
    private final int tiltRow = 8;
    private final int greetingRow = 9;
    private final int giftRow = 10;
    private final int lettersRow = 11;
    private final int fireworksRow = 12;
    private final int snowHeaderRow = 13;
    private final int snowChatsRow = 14;
    private final int eventTypeRow = 15;

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.FG_NY_Title);
    }

    @Override
    protected String getKey() {
        return DeeplinkHelper.DeepLinksRepo.FG_NewYear;
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        FinegramNewYearConfig config = FinegramNewYearConfig.INSTANCE;
        items.add(UItem.asTopViewStatic(getString(R.string.FG_NY_Desc), R.drawable.msg_gift_premium));
        items.add(SettingsHelper.asSwitchCG(enabledRow, getString(R.string.FG_NY_Enabled), getString(R.string.FG_NY_Enabled_Desc))
                .setChecked(NewYear.active()).slug("newyear"));
        items.add(SettingsHelper.asSwitchCG(seasonRow, getString(R.string.FG_NY_Season), getString(R.string.FG_NY_Season_Desc))
                .setChecked(config.getSeasonOnly()).slug("season"));
        items.add(UItem.asButton(eventTypeRow, getString(R.string.FG_EventType), getEventTypeLabel()).slug("eventType"));
        items.add(UItem.asShadow(NewYear.active() ? null : getString(R.string.FG_NY_Inactive)));

        items.add(UItem.asHeader(getString(R.string.FG_NY_Header_Main)));
        items.add(SettingsHelper.asSwitchCG(snowHeaderRow, getString(R.string.FG_NY_SnowHeader), getString(R.string.FG_NY_SnowHeader_Desc))
                .setChecked(com.th3nekit.finegram.core.configs.FinegramAppearanceConfig.INSTANCE.getDrawSnowInActionBar()).slug("snowHeader"));
        items.add(SettingsHelper.asSwitchCG(garlandRow, getString(R.string.FG_NY_Garland), getString(R.string.FG_NY_Garland_Desc))
                .setChecked(config.getGarland()).slug("garland"));
        items.add(SettingsHelper.asSwitchCG(countdownRow, getString(R.string.FG_NY_Countdown), getString(R.string.FG_NY_Countdown_Desc))
                .setChecked(config.getCountdown()).slug("countdown"));
        items.add(SettingsHelper.asSwitchCG(frostRow, getString(R.string.FG_NY_Frost), getString(R.string.FG_NY_Frost_Desc))
                .setChecked(config.getFrost()).slug("frost"));
        items.add(SettingsHelper.asSwitchCG(starRow, getString(R.string.FG_NY_Star), getString(R.string.FG_NY_Star_Desc))
                .setChecked(config.getOnlineStar()).slug("star"));
        items.add(UItem.asShadow(null));

        items.add(UItem.asHeader(getString(R.string.FG_NY_Header_Chats)));
        items.add(SettingsHelper.asSwitchCG(snowChatsRow, getString(R.string.FG_NY_SnowChats), getString(R.string.FG_NY_SnowChats_Desc))
                .setChecked(com.th3nekit.finegram.core.configs.FinegramChatsConfig.INSTANCE.getDrawSnowInChat()).slug("snowChats"));
        items.add(SettingsHelper.asSwitchCG(tiltRow, getString(R.string.FG_NY_Tilt), getString(R.string.FG_NY_Tilt_Desc))
                .setChecked(config.getTiltSnow()).slug("tilt"));
        items.add(SettingsHelper.asSwitchCG(greetingRow, getString(R.string.FG_NY_Greeting), getString(R.string.FG_NY_Greeting_Desc))
                .setChecked(config.getGreeting()).slug("greeting"));
        items.add(SettingsHelper.asSwitchCG(giftRow, getString(R.string.FG_NY_Gift), getString(R.string.FG_NY_Gift_Desc))
                .setChecked(config.getGiftBox()).slug("gift"));
        items.add(SettingsHelper.asSwitchCG(lettersRow, getString(R.string.FG_NY_Letters), getString(R.string.FG_NY_Letters_Desc))
                .setChecked(config.getFrostLetters()).slug("letters"));
        items.add(UItem.asShadow(null));

        items.add(UItem.asButton(fireworksRow, getString(R.string.FG_NY_Fireworks)).slug("fireworks"));
        items.add(UItem.asShadow(getString(R.string.FG_NY_Fireworks_Hint)));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        FinegramNewYearConfig config = FinegramNewYearConfig.INSTANCE;
        boolean value;
        if (item.id == eventTypeRow) {
            ArrayList<String> titles = new ArrayList<>();
            titles.add(getString(R.string.QualityAuto));
            titles.add(getString(R.string.FG_Event_NewYear));
            titles.add(getString(R.string.FG_Event_Valentine));
            titles.add(getString(R.string.FG_Event_Halloween));
            titles.add(getString(R.string.FG_CustomFontOff));
            com.th3nekit.finegram.helpers.ui.PopupHelper.show(titles, getString(R.string.FG_EventType),
                    config.getEventType(), getContext(), i -> {
                config.setEventType(i);
                NewYear.changed();
                updateRows(true);
                if (getParentLayout() != null) getParentLayout().rebuildAllFragmentViews(false, false);
            });
            return;
        }
        if (item.id == snowHeaderRow) {
            com.th3nekit.finegram.core.configs.FinegramAppearanceConfig appearance = com.th3nekit.finegram.core.configs.FinegramAppearanceConfig.INSTANCE;
            appearance.setDrawSnowInActionBar(!appearance.getDrawSnowInActionBar());
            SettingsHelper.updateCheckState(view, appearance.getDrawSnowInActionBar());
            showRestartBulletin();
            return;
        }
        if (item.id == snowChatsRow) {
            com.th3nekit.finegram.core.configs.FinegramChatsConfig chats = com.th3nekit.finegram.core.configs.FinegramChatsConfig.INSTANCE;
            chats.setDrawSnowInChat(!chats.getDrawSnowInChat());
            SettingsHelper.updateCheckState(view, chats.getDrawSnowInChat());
            if (getParentLayout() != null) getParentLayout().rebuildAllFragmentViews(false, false);
            return;
        }
        if (item.id == enabledRow) {
            if (NewYear.active()) {
                config.setEnabled(value = false);
            } else {
                config.setEnabled(value = true);
                if (config.getSeasonOnly() && !NewYear.inSeason()) config.setSeasonOnly(false);
            }
        } else if (item.id == seasonRow) {
            config.setSeasonOnly(value = !config.getSeasonOnly());
        } else if (item.id == garlandRow) {
            config.setGarland(value = !config.getGarland());
        } else if (item.id == countdownRow) {
            config.setCountdown(value = !config.getCountdown());
        } else if (item.id == frostRow) {
            config.setFrost(value = !config.getFrost());
        } else if (item.id == starRow) {
            config.setOnlineStar(value = !config.getOnlineStar());
        } else if (item.id == tiltRow) {
            config.setTiltSnow(value = !config.getTiltSnow());
        } else if (item.id == greetingRow) {
            config.setGreeting(value = !config.getGreeting());
        } else if (item.id == giftRow) {
            config.setGiftBox(value = !config.getGiftBox());
        } else if (item.id == lettersRow) {
            config.setFrostLetters(value = !config.getFrostLetters());
        } else {
            if (item.id == fireworksRow && getParentActivity() != null) FGFireworksView.show(getParentActivity());
            return;
        }
        SettingsHelper.updateCheckState(view, value);
        NewYear.changed();
        if (item.id == enabledRow || item.id == seasonRow) updateRows(true);
    }

    private String getEventTypeLabel() {
        return switch (FinegramNewYearConfig.INSTANCE.getEventType()) {
            case FinegramNewYearConfig.EVENT_NEW_YEAR -> getString(R.string.FG_Event_NewYear);
            case FinegramNewYearConfig.EVENT_VALENTINE -> getString(R.string.FG_Event_Valentine);
            case FinegramNewYearConfig.EVENT_HALLOWEEN -> getString(R.string.FG_Event_Halloween);
            case FinegramNewYearConfig.EVENT_NONE -> getString(R.string.FG_CustomFontOff);
            default -> getString(R.string.QualityAuto);
        };
    }
}
