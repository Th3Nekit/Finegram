/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.preferences.helpers;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.View;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CubicBezierInterpolator;

public final class FGM3Expressive {

    public static final float SECTION_INSET_DP = 14f;
    public static final float CARD_OUTER_RADIUS_DP = 24f;
    public static final float CARD_INNER_RADIUS_DP = 4f;
    public static final float HERO_RADIUS_DP = 28f;
    public static final float CHIP_RADIUS_DP = 20f;
    public static final float SEGMENT_GAP_DP = 2f;
    public static final float ROW_EDGE_INSET_DP = 0.75f;

    private static final int FALLBACK_DARK_PRIMARY = 0xFFB8A1FF;
    private static final int FALLBACK_LIGHT_PRIMARY = 0xFF6750A4;

    private FGM3Expressive() {
    }

    public static boolean isExpressiveListsEnabled() {
        return com.th3nekit.finegram.core.configs.FinegramAppearanceConfig.INSTANCE.getExpressiveStyle()
                && !com.th3nekit.finegram.core.configs.FinegramAppearanceConfig.INSTANCE.getClassicAppearance();
    }

    private static boolean isDark(Theme.ResourcesProvider provider) {
        int bg = Theme.getColor(Theme.key_windowBackgroundGray, provider);
        return ColorUtils.calculateLuminance(bg) < 0.25 || Theme.isCurrentThemeDark();
    }

    public static int canvas(Theme.ResourcesProvider provider) {
        int bg = Theme.getColor(Theme.key_windowBackgroundGray, provider);
        return ColorUtils.setAlphaComponent(bg, 255);
    }

    public static int container(Theme.ResourcesProvider provider) {
        int base = ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_windowBackgroundWhite, provider), 255);
        int bg = canvas(provider);
        boolean dark = isDark(provider);
        if (dark) {
            if (ColorUtils.calculateLuminance(base) < ColorUtils.calculateLuminance(bg) || ColorUtils.calculateContrast(base, bg) < 1.08) {
                return ColorUtils.blendARGB(bg, Color.WHITE, 0.07f);
            }
            return base;
        }
        if (ColorUtils.calculateLuminance(base) > 0.96 && ColorUtils.calculateContrast(base, bg) < 1.08) {
            return 0xFFFFFFFF;
        }
        return base;
    }

    public static int containerHigh(Theme.ResourcesProvider provider) {
        int base = container(provider);
        boolean dark = isDark(provider);
        if (dark) {
            return ColorUtils.blendARGB(ColorUtils.blendARGB(base, Color.WHITE, 0.10f), primary(provider), 0.07f);
        }
        return ColorUtils.blendARGB(ColorUtils.blendARGB(base, Color.BLACK, 0.06f), primary(provider), 0.05f);
    }

    public static int primary(Theme.ResourcesProvider provider) {
        int[] keys = {
                Theme.key_windowBackgroundWhiteBlueText6,
                Theme.key_windowBackgroundWhiteBlueText4,
                Theme.key_chats_actionBackground,
                Theme.key_featuredStickers_addButton
        };
        float[] hsl = new float[3];
        boolean dark = isDark(provider);
        for (int key : keys) {
            int c = ColorUtils.setAlphaComponent(Theme.getColor(key, provider), 255);
            ColorUtils.colorToHSL(c, hsl);
            if (hsl[1] >= 0.22f && hsl[2] >= 0.20f && hsl[2] <= 0.88f) {
                if (dark && hsl[2] < 0.58f) {
                    hsl[2] = 0.68f;
                    return ColorUtils.HSLToColor(hsl);
                }
                if (!dark && hsl[2] > 0.55f) {
                    hsl[2] = 0.45f;
                    return ColorUtils.HSLToColor(hsl);
                }
                return c;
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && Theme.getActiveTheme() != null && Theme.getActiveTheme().isMonet()) {
            try {
                int sys = ApplicationLoader.applicationContext.getColor(
                        dark ? android.R.color.system_accent1_200 : android.R.color.system_accent1_600);
                ColorUtils.colorToHSL(sys, hsl);
                if (hsl[1] >= 0.18f) {
                    return sys;
                }
            } catch (Throwable ignored) {
            }
        }
        int bg = canvas(provider);
        for (int key : keys) {
            int c = ColorUtils.setAlphaComponent(Theme.getColor(key, provider), 255);
            if (ColorUtils.calculateContrast(c, bg) >= 4.5) {
                return c;
            }
        }
        return dark ? FALLBACK_DARK_PRIMARY : FALLBACK_LIGHT_PRIMARY;
    }

    public static int onPrimary(Theme.ResourcesProvider provider) {
        int p = primary(provider);
        return ColorUtils.calculateLuminance(p) >= 0.40 ? 0xFF1A1426 : Color.WHITE;
    }

    public static int primaryContainer(Theme.ResourcesProvider provider) {
        int base = container(provider);
        int accent = primary(provider);
        boolean dark = isDark(provider);
        return ColorUtils.blendARGB(base, accent, dark ? 0.26f : 0.15f);
    }

    public static int onPrimaryContainer(Theme.ResourcesProvider provider) {
        int accent = primary(provider);
        int bg = primaryContainer(provider);
        boolean dark = isDark(provider);
        int candidate = ColorUtils.blendARGB(accent, dark ? Color.WHITE : Color.BLACK, dark ? 0.36f : 0.28f);
        if (ColorUtils.calculateContrast(candidate, bg) >= 4.5) {
            return candidate;
        }
        return dark ? 0xFFF3EEFF : 0xFF1D1530;
    }

    public static int outline(Theme.ResourcesProvider provider) {
        int text = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, provider);
        return ColorUtils.setAlphaComponent(text, isDark(provider) ? 32 : 22);
    }

    public static int ripple(Theme.ResourcesProvider provider, boolean filled) {
        int color = filled ? onPrimary(provider) : primary(provider);
        return ColorUtils.setAlphaComponent(color, filled ? 52 : 38);
    }

    public static float[] segmentRadii(boolean first, boolean last) {
        float outer = AndroidUtilities.dpf2(CARD_OUTER_RADIUS_DP);
        float inner = isExpressiveListsEnabled() ? AndroidUtilities.dpf2(CARD_INNER_RADIUS_DP) : 0f;
        float top = first ? outer : inner;
        float bottom = last ? outer : inner;
        return new float[]{top, top, top, top, bottom, bottom, bottom, bottom};
    }

    public static int segmentGap() {
        return isExpressiveListsEnabled() ? AndroidUtilities.dp(SEGMENT_GAP_DP) : 0;
    }

    public static int accentContainer(Theme.ResourcesProvider provider) {
        return isExpressiveListsEnabled() ? primaryContainer(provider) : container(provider);
    }

    public static int tileColor(Theme.ResourcesProvider provider) {
        return isExpressiveListsEnabled() ? containerHigh(provider)
                : ColorUtils.blendARGB(container(provider), Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, provider), 0.06f);
    }

    public static float tileRadius() {
        return isExpressiveListsEnabled() ? CHIP_RADIUS_DP : 12f;
    }

    public static Drawable roundedSelector(float[] radii, int fill, int rippleColor) {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setColor(fill);
        bg.setCornerRadii(radii);

        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.RECTANGLE);
        mask.setColor(Color.WHITE);
        mask.setCornerRadii(radii);

        return new RippleDrawable(ColorStateList.valueOf(rippleColor), bg, mask);
    }

    public static Drawable rippleMask(float[] radii, int rippleColor) {
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.RECTANGLE);
        mask.setColor(Color.WHITE);
        mask.setCornerRadii(radii);
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), null, mask);
    }

    public static Drawable pillSelector(int fill, int rippleColor, float radiusDp) {
        float r = AndroidUtilities.dpf2(radiusDp);
        return roundedSelector(new float[]{r, r, r, r, r, r, r, r}, fill, rippleColor);
    }

    public static void animatePress(View view, boolean pressed, float targetScale) {
        view.animate().cancel();
        view.animate()
                .scaleX(pressed ? targetScale : 1f)
                .scaleY(pressed ? targetScale : 1f)
                .setDuration(pressed ? 95 : 170)
                .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
                .start();
    }

    public static Drawable outlinedPill(Context context, int fill, int strokeColor, float radiusDp) {
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setColor(fill);
        bg.setCornerRadius(AndroidUtilities.dpf2(radiusDp));
        bg.setStroke(Math.max(1, AndroidUtilities.dp(1)), strokeColor);
        return bg;
    }
}
