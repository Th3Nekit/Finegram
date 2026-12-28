/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui;

import android.graphics.Color;

import androidx.core.graphics.ColorUtils;

import com.google.android.material.color.utilities.Hct;
import com.google.android.material.color.utilities.TonalPalette;

public final class PlayerPalette {

    private final int seed;
    private final boolean dark;
    private final boolean black;

    public final int surface;
    public final int container;
    public final int containerHigh;
    public final int onSurface;
    public final int onSurfaceVariant;
    public final int primary;
    public final int onPrimary;
    public final int primaryContainer;
    public final int onPrimaryContainer;
    public final int secondaryContainer;
    public final int onSecondaryContainer;

    private PlayerPalette(int seed, boolean dark, boolean black) {
        this.seed = seed;
        this.dark = dark;
        this.black = black;
        Hct hct = Hct.fromInt(seed);
        double hue = hct.getHue();
        double chroma = hct.getChroma();
        boolean gray = chroma < 6;
        TonalPalette accent = TonalPalette.fromHueAndChroma(hue, gray ? chroma : Math.max(36, Math.min(56, chroma)));
        TonalPalette second = TonalPalette.fromHueAndChroma(hue, gray ? chroma : 18);
        TonalPalette neutral = TonalPalette.fromHueAndChroma(hue, gray ? chroma : 9);
        surface = black ? Color.BLACK : neutral.tone(dark ? 9 : 96);
        container = neutral.tone(black ? 10 : dark ? 14 : 92);
        containerHigh = neutral.tone(black ? 17 : dark ? 21 : 87);
        onSurface = neutral.tone(dark ? 92 : 10);
        onSurfaceVariant = neutral.tone(dark ? 78 : 32);
        primary = accent.tone(dark ? 80 : 40);
        onPrimary = accent.tone(dark ? 20 : 100);
        primaryContainer = accent.tone(dark ? 34 : 88);
        onPrimaryContainer = accent.tone(dark ? 92 : 12);
        secondaryContainer = second.tone(dark ? 30 : 86);
        onSecondaryContainer = second.tone(dark ? 90 : 12);
    }

    public static PlayerPalette of(PlayerPalette current, int seed, int background) {
        int color = ColorUtils.setAlphaComponent(seed, 255);
        int base = ColorUtils.setAlphaComponent(background, 255);
        boolean dark = ColorUtils.calculateLuminance(base) < .4;
        boolean black = base == Color.BLACK;
        return current != null && current.seed == color && current.dark == dark && current.black == black
                ? current : new PlayerPalette(color, dark, black);
    }
}
