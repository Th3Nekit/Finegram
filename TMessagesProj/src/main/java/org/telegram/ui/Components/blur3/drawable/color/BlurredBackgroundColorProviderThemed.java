/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package org.telegram.ui.Components.blur3.drawable.color;

import androidx.core.graphics.ColorUtils;

import com.th3nekit.finegram.core.configs.FinegramAppearanceConfig;
import com.th3nekit.finegram.core.configs.FinegramChatsConfig;

import org.telegram.messenger.AndroidUtilities;
import android.graphics.Color;

import org.telegram.messenger.LiteMode;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;

public class BlurredBackgroundColorProviderThemed implements BlurredBackgroundColorProvider {

    private final Theme.ResourcesProvider resourcesProvider;
    private final int backgroundColorId;
    private float alpha;

    public BlurredBackgroundColorProviderThemed(Theme.ResourcesProvider resourcesProvider, int backgroundColorId) {
        this(resourcesProvider, backgroundColorId, LiteMode.isEnabled(LiteMode.FLAG_LIQUID_GLASS) ? 0.85f : 0.76f);
    }

    public BlurredBackgroundColorProviderThemed(Theme.ResourcesProvider resourcesProvider, int backgroundColorId, float alpha) {
        this.resourcesProvider = resourcesProvider;
        this.backgroundColorId = backgroundColorId;
        this.alpha = alpha;

        updateColors();
    }

    public void setAlpha(float alpha) {
        this.alpha = alpha;
        updateColors();
    }

    private int backgroundColor, shadowColor, strokeColorTop, strokeColorBottom;
    private boolean cachedDark;
    private int cachedOutlineColor;
    private int cachedCompactShadowColor;
    private int cachedCompactOutlineShadowColor;
    private boolean cachedCompactGlass;
    private boolean cachedHasCompactOutline;


    private int compactOutlineKey = -1;

    public BlurredBackgroundColorProviderThemed setCompactOutlineKey(int key) {
        compactOutlineKey = key;
        updateColors();
        return this;
    }

    private boolean isCompactGlass() {
        return compactOutlineKey >= 0 && Theme.isCompactMode(resourcesProvider);
    }

    @Override
    public int getOutlineColor() {
        checkThemeGeneration();
        return cachedOutlineColor;
    }

    @Override
    public float getOutlineWidth() {
        return AndroidUtilities.dpf2(0.6f);
    }

    @Override
    public int getOutlineShadowColor() {
        checkThemeGeneration();
        return cachedCompactOutlineShadowColor;
    }

    @Override
    public float getShadowRadiusOverride() {
        checkThemeGeneration();
        return cachedCompactGlass ? AndroidUtilities.dpf2(2.25f) : -1;
    }

    @Override
    public float getShadowDyOverride() {
        checkThemeGeneration();
        return cachedCompactGlass ? AndroidUtilities.dpf2(1) : -1;
    }

    public boolean isDark() {
        checkThemeGeneration();
        return cachedDark;
    }

    private static final int DEFAULT_GLASS_OPACITY = 85;

    private static int effectiveGlassOpacity() {
        return FinegramAppearanceConfig.INSTANCE.getClassicAppearance()
            ? DEFAULT_GLASS_OPACITY : FinegramChatsConfig.INSTANCE.getGlassOpacity();
    }

    private int themeGeneration = ThemeBind.generation();
    private int lastGlassOpacity = effectiveGlassOpacity();
    private boolean lastGlassLightOutline = com.th3nekit.finegram.core.configs.FinegramChatsConfig.INSTANCE.getGlassLightOutline();


    private void checkThemeGeneration() {
        final int generation = ThemeBind.generation();
        final int opacity = effectiveGlassOpacity();
        final boolean lightOutline = com.th3nekit.finegram.core.configs.FinegramChatsConfig.INSTANCE.getGlassLightOutline();
        final boolean compactGlass = isCompactGlass();
        if (themeGeneration != generation || lastGlassOpacity != opacity || lastGlassLightOutline != lightOutline || cachedCompactGlass != compactGlass) {
            lastGlassOpacity = opacity;
            lastGlassLightOutline = lightOutline;
            updateColors();
        }
    }

    public void updateColors() {
        themeGeneration = ThemeBind.generation();
        final int color = Theme.getColor(backgroundColorId, resourcesProvider);
        final int customOpacity = effectiveGlassOpacity();
        final float effectiveAlpha = customOpacity == DEFAULT_GLASS_OPACITY ? alpha : Math.max(0.25f, Math.min(1f, alpha * (customOpacity / (float) DEFAULT_GLASS_OPACITY)));
        backgroundColor = Theme.multAlpha(color, effectiveAlpha);

        cachedDark = AndroidUtilities.computePerceivedBrightness(color) < .721f;
        cachedCompactGlass = isCompactGlass();
        if (cachedCompactGlass) {
            cachedOutlineColor = Theme.getColor(compactOutlineKey, resourcesProvider);
            cachedHasCompactOutline = Color.alpha(cachedOutlineColor) != 0;
            cachedCompactOutlineShadowColor = Theme.getColor(Theme.key_chat_compact_glassHairline, resourcesProvider);
            cachedCompactShadowColor = Theme.getColor(Theme.key_chat_compact_glassShadow, resourcesProvider);
        } else {
            cachedHasCompactOutline = false;
            cachedCompactOutlineShadowColor = 0;
            cachedCompactShadowColor = 0;
            cachedOutlineColor = (!cachedDark && lastGlassLightOutline) ? 0x1E000000 : 0;
        }

        if (cachedDark) {
            strokeColorTop = 0x28FFFFFF;
            strokeColorBottom = 0x14FFFFFF;
            shadowColor = 0;
        } else if (com.th3nekit.finegram.core.configs.FinegramChatsConfig.INSTANCE.getGlassLightOutline()) {
            strokeColorTop = 0x26000000;
            strokeColorBottom = 0x18000000;
            shadowColor = 0x22000000;
        } else {
            strokeColorTop = 0xFFFFFFFF;
            strokeColorBottom = 0xFFFFFFFF;
            shadowColor = 0x20000000;
        }
    }

    @Override
    public int getShadowColor() {
        checkThemeGeneration();
        if (cachedCompactGlass) {
            return cachedCompactShadowColor;
        }
        return shadowColor;
    }

    @Override
    public int getBackgroundColor() {
        checkThemeGeneration();
        return backgroundColor;
    }

    @Override
    public int getStrokeColorTop() {
        checkThemeGeneration();
        if (cachedHasCompactOutline) return 0;
        return strokeColorTop;
    }

    @Override
    public int getStrokeColorBottom() {
        checkThemeGeneration();
        if (cachedHasCompactOutline) return 0;
        return strokeColorBottom;
    }
}

