/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.preferences;

import static org.telegram.messenger.LocaleController.getString;

import android.view.View;

import org.telegram.messenger.R;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;
import java.util.Arrays;

import com.th3nekit.finegram.core.configs.FinegramAppearanceConfig;
import com.th3nekit.finegram.core.configs.FinegramPlayerConfig;
import com.th3nekit.finegram.helpers.ui.PopupHelper;
import com.th3nekit.finegram.preferences.cells.PlayerPreviewCell;
import com.th3nekit.finegram.preferences.helpers.SettingsHelper;

public class MusicPlayerPreferencesEntry extends BaseCGPreferencesEntry {

    private final int fullscreenRow = 1;
    private final int coverRow = 2;
    private final int breathRow = 3;
    private final int backgroundRow = 4;
    private final int accentRow = 5;
    private final int waveRow = 6;
    private final int miniGlassRow = 7;
    private final int miniTintRow = 8;
    private final int cardRow = 9;
    private final int roundCoverRow = 10;
    private final int progressRow = 11;
    private final int equalizerRow = 12;
    private final int miniCoverRow = 13;
    private final int miniNextRow = 14;
    private final int lyricsLookupRow = 15;
    private final int lyricsFillRow = 16;
    private final int lyricsFollowRow = 17;
    private final int materialRow = 18;
    private final int miniRingRow = 40;
    private final int miniMaterialRow = 19;
    private final int danceRow = 20;

    private PlayerPreviewCell preview;

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.FG_Player_Title);
    }

    private static String[] coverNames() {
        return new String[]{getString(R.string.FG_Player_Cover_Flat), getString(R.string.FG_Player_Cover_Tilt), getString(R.string.FG_Player_Cover_Vinyl), getString(R.string.FG_Player_Cover_Cookie)};
    }

    private static String[] backgroundNames() {
        return new String[]{getString(R.string.FG_Player_Background_Artwork), getString(R.string.FG_Player_Background_Live), getString(R.string.FG_Player_Background_Theme)};
    }

    private static String[] accentNames() {
        return new String[]{getString(R.string.FG_Player_Accent_Artwork), getString(R.string.FG_Player_Accent_Theme), getString(R.string.FG_Player_Accent_ArtworkAll)};
    }

    private static String[] materialAccentNames() {
        return new String[]{getString(R.string.FG_Player_Accent_Artwork), getString(R.string.FG_Player_Accent_Theme)};
    }

    private static String[] cardNames() {
        return new String[]{getString(R.string.FG_Player_Card_Artwork), getString(R.string.FG_Player_Card_Vivid), getString(R.string.FG_Player_Card_Glass), getString(R.string.FG_Player_Card_Plain), getString(R.string.FG_Player_Card_Stock), getString(R.string.FG_Player_Card_Capsule)};
    }

    private static String[] progressNames() {
        return new String[]{getString(R.string.FG_Player_Progress_Line), getString(R.string.FG_Player_Progress_Wave), getString(R.string.FG_Player_Progress_None)};
    }

    private static String pick(String[] names, int index) {
        return names[Math.max(0, Math.min(names.length - 1, index))];
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        if (preview == null) {
            preview = new PlayerPreviewCell(getContext(), getResourceProvider());
        }
        items.add(UItem.asCustom(preview));
        items.add(UItem.asShadow(null));

        FinegramPlayerConfig config = FinegramPlayerConfig.INSTANCE;
        items.add(UItem.asHeader(getString(R.string.FG_Player_Screen)));
        items.add(SettingsHelper.asSwitchCG(materialRow, getString(R.string.FG_Player_Material),
                getString(R.string.FG_Player_Material_Desc)).setChecked(config.getMaterialPlayer()));
        items.add(SettingsHelper.asSwitchCG(fullscreenRow, getString(R.string.FG_Player_Fullscreen),
                getString(R.string.FG_Player_Fullscreen_Desc)).setChecked(config.getFullscreenPlayer()));
        if (config.getFullscreenPlayer()) {
            items.add(UItem.asButton(coverRow, getString(R.string.FG_Player_Cover), pick(coverNames(), config.getCoverStyle())));
            if (!config.getMaterialPlayer()) {
                items.add(UItem.asButton(backgroundRow, getString(R.string.FG_Player_Background), pick(backgroundNames(), config.getBackground())));
            }
            items.add(SettingsHelper.asSwitchCG(breathRow, getString(R.string.FG_Player_CoverBreath),
                    getString(R.string.FG_Player_CoverBreath_Desc)).setChecked(config.getCoverBreath()));
        }
        if (config.getMaterialPlayer()) {
            items.add(UItem.asButton(accentRow, getString(R.string.FG_Player_Accent), materialAccentNames()[FinegramPlayerConfig.artworkAccent() ? 0 : 1]));
        } else if (config.getFullscreenPlayer()) {
            items.add(UItem.asButton(accentRow, getString(R.string.FG_Player_Accent), pick(accentNames(), config.getAccent())));
        }
        items.add(SettingsHelper.asSwitchCG(waveRow, getString(R.string.FG_Player_Wave),
                getString(R.string.FG_Player_Wave_Desc)).setChecked(config.getWavyProgress()));
        items.add(UItem.asShadow(null));

        items.add(UItem.asHeader(getString(R.string.FG_Player_Lyrics)));
        items.add(SettingsHelper.asSwitchCG(lyricsLookupRow, getString(R.string.FG_Player_LyricsLookup),
                getString(R.string.FG_Player_LyricsLookupHint)).setChecked(config.getLyricsLookup()));
        items.add(SettingsHelper.asSwitchCG(lyricsFillRow, getString(R.string.FG_Player_LyricsFill),
                getString(R.string.FG_Player_LyricsFillHint)).setChecked(config.getLyricsWordFill()));
        items.add(SettingsHelper.asSwitchCG(lyricsFollowRow, getString(R.string.FG_Player_LyricsAutoFollow),
                getString(R.string.FG_Player_LyricsFollowHint)).setChecked(config.getLyricsFollow()));
        items.add(UItem.asShadow(null));

        items.add(UItem.asHeader(getString(R.string.FG_Player_Mini)));
        items.add(SettingsHelper.asSwitchCG(miniMaterialRow, getString(R.string.FG_Player_MiniMaterial),
                getString(R.string.FG_Player_MiniMaterial_Desc)).setChecked(config.getMiniPlayerMaterial())
                .setEnabled(!FinegramAppearanceConfig.INSTANCE.getClassicAppearance()));
        items.add(SettingsHelper.asSwitchCG(miniCoverRow, getString(R.string.FG_Player_MiniCover),
                getString(R.string.FG_Player_MiniCover_Desc)).setChecked(config.getMiniPlayerShowCover()));
        items.add(SettingsHelper.asSwitchCG(miniNextRow, getString(R.string.FG_Player_MiniNext),
                getString(R.string.FG_Player_MiniNext_Desc)).setChecked(config.getMiniPlayerNextTrack()));
        items.add(SettingsHelper.asSwitchCG(miniRingRow, getString(R.string.FG_Player_MiniRing),
                getString(R.string.FG_Player_MiniRing_Desc)).setChecked(config.getMiniPlayerRing()).slug("miniRing"));
        if (!config.getMiniPlayerMaterial()) {
            items.add(SettingsHelper.asSwitchCG(miniGlassRow, getString(R.string.FG_Player_MiniGlass),
                    getString(R.string.FG_Player_MiniGlass_Desc)).setChecked(config.getMiniPlayerGlass())
                    .setEnabled(!FinegramAppearanceConfig.INSTANCE.getClassicAppearance()));
        }
        items.add(SettingsHelper.asSwitchCG(miniTintRow, getString(R.string.FG_Player_MiniTint),
                getString(R.string.FG_Player_MiniTint_Desc)).setChecked(config.getMiniPlayerArtworkTint()));
        items.add(UItem.asShadow(null));

        items.add(UItem.asHeader(getString(R.string.FG_Player_Profile)));
        items.add(UItem.asButton(cardRow, getString(R.string.FG_Player_ProfileCard), pick(cardNames(), config.getProfileCardStyle()))
                .setEnabled(!FinegramAppearanceConfig.INSTANCE.getClassicAppearance()));
        if (!FinegramPlayerConfig.stockProfileCard()) {
            items.add(UItem.asButton(progressRow, getString(R.string.FG_Player_ProfileProgress), pick(progressNames(), config.getProfileProgress())));
            if (!FinegramPlayerConfig.capsuleProfileCard()) {
                items.add(SettingsHelper.asSwitchCG(roundCoverRow, getString(R.string.FG_Player_ProfileRound),
                        getString(R.string.FG_Player_ProfileRound_Desc)).setChecked(config.getProfileRoundCover()));
                items.add(SettingsHelper.asSwitchCG(equalizerRow, getString(R.string.FG_Player_Equalizer),
                        getString(R.string.FG_Player_Equalizer_Desc)).setChecked(config.getProfileEqualizer()));
            }
        }
        items.add(SettingsHelper.asSwitchCG(danceRow, getString(R.string.FG_Player_Dance),
                getString(R.string.FG_Player_Dance_Desc)).setChecked(config.getProfileDance()));
        items.add(UItem.asShadow(getString(R.string.FG_Player_Profile_Hint)));
    }

    private void choose(View view, String title, String[] names, int current, java.util.function.IntConsumer apply) {
        PopupHelper.show(new ArrayList<>(Arrays.asList(names)), title, current, getContext(), index -> {
            apply.accept(index);
            SettingsHelper.updateButtonValue(view, pick(names, index));
            if (preview != null) preview.refresh();
        });
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id < fullscreenRow || item.id > danceRow) return;
        FinegramPlayerConfig config = FinegramPlayerConfig.INSTANCE;
        if (item.id >= lyricsLookupRow && item.id <= lyricsFollowRow) {
            if (item.id == lyricsLookupRow) { config.setLyricsLookup(!config.getLyricsLookup()); SettingsHelper.updateCheckState(view, config.getLyricsLookup()); }
            else if (item.id == lyricsFillRow) { config.setLyricsWordFill(!config.getLyricsWordFill()); SettingsHelper.updateCheckState(view, config.getLyricsWordFill()); }
            else if (item.id == lyricsFollowRow) { config.setLyricsFollow(!config.getLyricsFollow()); SettingsHelper.updateCheckState(view, config.getLyricsFollow()); }
            return;
        }
        if (preview != null) preview.showMode(item.id >= cardRow && item.id <= equalizerRow || item.id == danceRow ? PlayerPreviewCell.PROFILE
                : item.id == miniMaterialRow || item.id == miniGlassRow || item.id == miniTintRow || item.id == miniCoverRow || item.id == miniNextRow
                ? PlayerPreviewCell.MINI : PlayerPreviewCell.FULL);
        if (item.id == materialRow) {
            config.setMaterialPlayer(!config.getMaterialPlayer());
            SettingsHelper.updateCheckState(view, config.getMaterialPlayer());
            updateRows(true);
        } else if (item.id == miniMaterialRow) {
            if (FinegramAppearanceConfig.INSTANCE.getClassicAppearance()) return;
            config.setMiniPlayerMaterial(!config.getMiniPlayerMaterial());
            SettingsHelper.updateCheckState(view, config.getMiniPlayerMaterial());
            updateRows(true);
        } else if (item.id == fullscreenRow) {
            config.setFullscreenPlayer(!config.getFullscreenPlayer());
            SettingsHelper.updateCheckState(view, config.getFullscreenPlayer());
            updateRows(true);
        } else if (item.id == coverRow) {
            choose(view, getString(R.string.FG_Player_Cover), coverNames(), config.getCoverStyle(), config::setCoverStyle);
        } else if (item.id == backgroundRow) {
            choose(view, getString(R.string.FG_Player_Background), backgroundNames(), config.getBackground(), config::setBackground);
        } else if (item.id == accentRow) {
            if (config.getMaterialPlayer()) {
                choose(view, getString(R.string.FG_Player_Accent), materialAccentNames(), FinegramPlayerConfig.artworkAccent() ? 0 : 1, config::setAccent);
            } else {
                choose(view, getString(R.string.FG_Player_Accent), accentNames(), config.getAccent(), config::setAccent);
            }
        } else if (item.id == cardRow) {
            choose(view, getString(R.string.FG_Player_ProfileCard), cardNames(), config.getProfileCardStyle(), index -> {
                config.setProfileCardStyle(index);
                updateRows(true);
            });
        } else if (item.id == progressRow) {
            choose(view, getString(R.string.FG_Player_ProfileProgress), progressNames(), config.getProfileProgress(), config::setProfileProgress);
        } else if (item.id == breathRow) {
            config.setCoverBreath(!config.getCoverBreath());
            SettingsHelper.updateCheckState(view, config.getCoverBreath());
        } else if (item.id == waveRow) {
            config.setWavyProgress(!config.getWavyProgress());
            SettingsHelper.updateCheckState(view, config.getWavyProgress());
        } else if (item.id == miniCoverRow) {
            config.setMiniPlayerShowCover(!config.getMiniPlayerShowCover());
            SettingsHelper.updateCheckState(view, config.getMiniPlayerShowCover());
        } else if (item.id == miniNextRow) {
            config.setMiniPlayerNextTrack(!config.getMiniPlayerNextTrack());
            SettingsHelper.updateCheckState(view, config.getMiniPlayerNextTrack());
        } else if (item.id == miniRingRow) {
            config.setMiniPlayerRing(!config.getMiniPlayerRing());
            SettingsHelper.updateCheckState(view, config.getMiniPlayerRing());
        } else if (item.id == miniGlassRow) {
            config.setMiniPlayerGlass(!config.getMiniPlayerGlass());
            SettingsHelper.updateCheckState(view, config.getMiniPlayerGlass());
        } else if (item.id == miniTintRow) {
            config.setMiniPlayerArtworkTint(!config.getMiniPlayerArtworkTint());
            SettingsHelper.updateCheckState(view, config.getMiniPlayerArtworkTint());
        } else if (item.id == roundCoverRow) {
            config.setProfileRoundCover(!config.getProfileRoundCover());
            SettingsHelper.updateCheckState(view, config.getProfileRoundCover());
        } else if (item.id == equalizerRow) {
            config.setProfileEqualizer(!config.getProfileEqualizer());
            SettingsHelper.updateCheckState(view, config.getProfileEqualizer());
        } else if (item.id == danceRow) {
            config.setProfileDance(!config.getProfileDance());
            SettingsHelper.updateCheckState(view, config.getProfileDance());
        }
        if (preview != null) preview.refresh();
    }

    @Override
    protected String getKey() {
        return "cg_player";
    }
}
