/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.badges;

import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Looper;
import android.os.SystemClock;

import androidx.core.graphics.ColorUtils;

import com.th3nekit.finegram.core.configs.FinegramAppearanceConfig;

import org.telegram.messenger.LiteMode;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.Theme;

final class FGBadgePainter {

    static final float BOX = 24f;
    private static final float LIGHT_TEXT = 0.55f;
    private static FGBadgeArt art;

    private FGBadgePainter() {
    }

    static float width(int icon, float size) {
        return FGBadgeArt.span(icon) / BOX * size;
    }

    static boolean animated() {
        return FinegramAppearanceConfig.INSTANCE.getBadgeAnimation() && SharedConfig.animationsEnabled() && !LiteMode.isPowerSaverApplied();
    }

    static int color(int text, boolean named) {
        final int solid = ColorUtils.setAlphaComponent(text, 255);
        if (ColorUtils.calculateLuminance(solid) > LIGHT_TEXT || named && Theme.isCurrentThemeDark()) return Color.WHITE;
        return named ? solid : ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_featuredStickers_addButton), 255);
    }

    static void draw(Canvas canvas, int icon, int color, int alpha, float left, float centerY, float size, boolean animated) {
        final boolean main = Looper.myLooper() == Looper.getMainLooper();
        if (art == null && main) art = new FGBadgeArt();
        final FGBadgeArt pen = main ? art : new FGBadgeArt();
        final float width = width(icon, size);
        canvas.saveLayerAlpha(left, centerY - size / 2, left + width, centerY + size / 2, alpha);
        canvas.translate(left + width / 2, centerY);
        canvas.scale(size / BOX, size / BOX);
        pen.draw(canvas, icon, color, animated ? SystemClock.uptimeMillis() / 1000.0 : 0);
        canvas.restore();
    }
}
