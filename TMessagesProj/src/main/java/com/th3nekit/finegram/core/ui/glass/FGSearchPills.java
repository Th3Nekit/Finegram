/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui.glass;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;

import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.AnimatedTextView;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;

public final class FGSearchPills {
    public static final int ICON_STEP = 38;
    private static final int HEIGHT = 38;

    private final ViewGroup parent;
    private final AnimatedTextView counter;
    private final AnimatedTextView action;
    private final BlurredBackgroundDrawable left;
    private final BlurredBackgroundDrawable right;
    private final AnimatedFloat leftWidth;

    public FGSearchPills(ViewGroup parent, AnimatedTextView counter, AnimatedTextView action, BlurredBackgroundDrawableViewFactory factory, BlurredBackgroundColorProvider provider) {
        this.parent = parent;
        this.counter = counter;
        this.action = action;
        left = factory.create(parent, provider).setRadius(dp(HEIGHT / 2f));
        right = factory.create(parent, provider).setRadius(dp(HEIGHT / 2f));
        leftWidth = new AnimatedFloat(parent, 0, 280, CubicBezierInterpolator.EASE_OUT_QUINT);
        counter.getDrawable().setOnWidthUpdatedListener(parent::invalidate);
        action.getDrawable().setOnWidthUpdatedListener(parent::invalidate);
    }

    public static int counterMargin(int icons) {
        return icons == 0 ? 16 : 6 + ICON_STEP * icons;
    }

    public void draw(Canvas canvas, View... icons) {
        final int top = (parent.getHeight() - dp(HEIGHT)) / 2, bottom = top + dp(HEIGHT);
        float end = 0;
        for (View icon : icons) {
            if (icon != null && icon.getVisibility() == View.VISIBLE) end = Math.max(end, icon.getRight() - dp(3));
        }
        final float text = counter.getDrawable().getAnimateToWidth();
        if (text > 0) end = Math.max(end, counter.getLeft() + text + dp(15));
        final int width = Math.round(leftWidth.set(end));
        if (width >= dp(HEIGHT) / 2) {
            left.setBounds(0, top, Math.max(width, dp(HEIGHT)), bottom);
            left.draw(canvas);
        }

        final float label = action.getDrawable().getCurrentWidth();
        if (label > 0 && action.getVisibility() == View.VISIBLE) {
            right.setBounds(Math.round(action.getRight() - label - action.getPaddingLeft() - action.getPaddingRight()), top, action.getRight(), bottom);
            right.draw(canvas);
        }
    }
}
