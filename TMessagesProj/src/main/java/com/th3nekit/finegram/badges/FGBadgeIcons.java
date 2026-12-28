/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.badges;

import android.graphics.Canvas;

public final class FGBadgeIcons {

    private FGBadgeIcons() {
    }

    public static int groups() {
        return FGBadgeArt.GROUPS.length;
    }

    public static int first(int group) {
        return FGBadgeArt.GROUPS[group];
    }

    public static int last(int group) {
        return group + 1 < FGBadgeArt.GROUPS.length ? FGBadgeArt.GROUPS[group + 1] - 1 : FGBadgeArt.COUNT;
    }

    public static boolean animated() {
        return FGBadgePainter.animated();
    }

    public static void draw(Canvas canvas, int icon, int color, float centerX, float centerY, float size) {
        final float height = Math.min(size, size * 1.35f * FGBadgePainter.BOX / FGBadgeArt.span(icon));
        FGBadgePainter.draw(canvas, icon, color, 255, centerX - FGBadgePainter.width(icon, height) / 2, centerY, height, FGBadgePainter.animated());
    }
}
