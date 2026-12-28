/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui.glass;

import android.graphics.Color;

import androidx.core.graphics.ColorUtils;

import com.th3nekit.finegram.core.configs.FinegramChatsConfig;
import com.th3nekit.finegram.preferences.helpers.FGM3Expressive;

import org.telegram.ui.ActionBar.Theme;

public final class FGGlassContrast {
    private static final double READABLE = 3.0;
    private static final float MIN_ALPHA = 0.72f;
    private static final float MAX_ALPHA = 0.94f;

    private FGGlassContrast() {
    }

    public static int selectedTab(int selected, int unselected, Theme.ResourcesProvider resourcesProvider) {
        if (!FinegramChatsConfig.INSTANCE.getGlassContrast()) return selected;
        final int background = opaque(Theme.getColor(Theme.key_glass_targetMainTabs, resourcesProvider));
        final double contrast = ColorUtils.calculateContrast(opaque(selected), background);
        final double plain = ColorUtils.calculateContrast(opaque(unselected), background);
        final float[] hsl = new float[3];
        ColorUtils.colorToHSL(opaque(selected), hsl);
        if (Color.alpha(selected) > 200 && contrast >= READABLE && (hsl[1] >= 0.2f || contrast >= plain * 0.6)) {
            return selected;
        }
        final int accent = FGM3Expressive.primary(resourcesProvider);
        return ColorUtils.calculateContrast(accent, background) >= READABLE ? accent : opaque(unselected);
    }

    public static int panel(int color, float alpha, int textColor) {
        if (!FinegramChatsConfig.INSTANCE.getGlassContrast()) return Theme.multAlpha(color, alpha);
        final int base = opaque(color);
        final int text = opaque(textColor);
        final int backdrop = ColorUtils.calculateLuminance(text) > 0.4 ? Color.WHITE : Color.BLACK;
        float result = Math.max(MIN_ALPHA, Color.alpha(color) / 255f * alpha);
        while (result < MAX_ALPHA && ColorUtils.calculateContrast(text, ColorUtils.blendARGB(backdrop, base, result)) < 4.5) {
            result += 0.02f;
        }
        return ColorUtils.setAlphaComponent(base, Math.round(255 * Math.min(1f, result)));
    }

    private static int opaque(int color) {
        return ColorUtils.setAlphaComponent(color, 255);
    }
}
