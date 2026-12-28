/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.badges.ui;

import static org.telegram.messenger.LocaleController.getString;

import com.th3nekit.finegram.badges.FGBadge;
import com.th3nekit.finegram.badges.FGBadgeIcons;
import com.th3nekit.finegram.preferences.BaseCGPreferencesEntry;
import com.th3nekit.finegram.preferences.helpers.SettingsHelper;

import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;

public class FGBadgeIconsActivity extends BaseCGPreferencesEntry {

    private static final int GROUP = 100;

    private final int selected;
    private final Utilities.Callback<Integer> chosen;
    private final ArrayList<FGBadgeGrid> grids = new ArrayList<>();

    public FGBadgeIconsActivity(int selected, Utilities.Callback<Integer> chosen) {
        this.selected = selected;
        this.chosen = chosen;
    }

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.FG_Badge_Icon);
    }

    private static String title(int group) {
        switch (group) {
            case 0:
                return FGBadge.Role.DEVELOPER.title();
            case 1:
                return FGBadge.Role.OFFICIAL.title();
            case 2:
                return FGBadge.Role.SUPPORTER.title();
            case 3:
                return FGBadge.Role.TESTER.title();
            case 4:
                return FGBadge.Role.PLUGINS.title();
            case 5:
                return FGBadge.Role.HELPER.title();
            case 6:
                return getString(R.string.FG_Badge_Icons_Shapes);
            case 7:
                return getString(R.string.FG_Badge_Icons_Faces);
            case 8:
                return getString(R.string.FG_Badge_Icons_Labels);
            default:
                return FGBadge.Role.HUNTER.title();
        }
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        if (grids.isEmpty()) {
            for (int i = 0; i < FGBadgeIcons.groups(); i++) {
                grids.add(new FGBadgeGrid(getContext(), FGBadgeIcons.first(i), FGBadgeIcons.last(i), selected, getResourceProvider(), this::choose));
            }
        }
        for (int i = 0; i < grids.size(); i++) {
            items.add(UItem.asHeader(title(i)));
            items.add(SettingsHelper.asCustomWithBackground(GROUP + i, grids.get(i), LayoutHelper.WRAP_CONTENT));
            items.add(UItem.asShadow(null));
        }
    }

    private void choose(int icon) {
        for (FGBadgeGrid grid : grids) grid.select(icon);
        chosen.run(icon);
        finishFragment();
    }

    @Override
    public void clearViews() {
        super.clearViews();
        grids.clear();
    }
}
