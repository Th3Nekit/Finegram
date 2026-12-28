/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.drawer;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;

import com.th3nekit.finegram.core.configs.FinegramAppearanceConfig;
import com.th3nekit.finegram.preferences.helpers.FGM3Expressive;

import org.telegram.ui.ActionBar.Theme;

final class FGDrawerStyle {

    private static final float HEADER_RADIUS = 28f;
    private static final float TILE_OUTER_RADIUS = 22f;
    private static final float TILE_INNER_RADIUS = 8f;

    private FGDrawerStyle() {
    }

    static boolean isFlat() {
        return FinegramAppearanceConfig.INSTANCE.getDrawerColorful();
    }

    static Drawable header(Theme.ResourcesProvider provider) {
        final float radius = dpf2(HEADER_RADIUS);
        return FGM3Expressive.roundedSelector(new float[]{0, 0, 0, 0, radius, radius, radius, radius},
                FGM3Expressive.primaryContainer(provider), Theme.multAlpha(FGM3Expressive.onPrimaryContainer(provider), .1f));
    }

    static Drawable button(Theme.ResourcesProvider provider) {
        final int color = FGM3Expressive.onPrimaryContainer(provider);
        return FGM3Expressive.pillSelector(Theme.multAlpha(color, .12f), Theme.multAlpha(color, .2f), 16f);
    }

    static Drawable tile(boolean left, boolean right, Theme.ResourcesProvider provider) {
        final float start = dpf2(left ? TILE_OUTER_RADIUS : TILE_INNER_RADIUS);
        final float end = dpf2(right ? TILE_OUTER_RADIUS : TILE_INNER_RADIUS);
        return FGM3Expressive.roundedSelector(new float[]{start, start, end, end, end, end, start, start},
                FGM3Expressive.container(provider), FGM3Expressive.ripple(provider, false));
    }

    static Drawable row(Theme.ResourcesProvider provider) {
        return new InsetDrawable(Theme.createRadSelectorDrawable(Theme.getColor(Theme.key_listSelector, provider), 16, 16), dp(10), 0, dp(10), 0);
    }
}
