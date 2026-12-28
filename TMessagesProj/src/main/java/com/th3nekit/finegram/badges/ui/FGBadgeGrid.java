/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.badges.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;

import com.th3nekit.finegram.badges.FGBadgeIcons;
import com.th3nekit.finegram.preferences.helpers.FGM3Expressive;

import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;

@SuppressLint("ViewConstructor")
final class FGBadgeGrid extends View {

    private static final int CELL = 64;

    private final int from;
    private final int count;
    private final Utilities.Callback<Integer> chosen;
    private final Theme.ResourcesProvider resourcesProvider;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect visible = new Rect();
    private int columns = 1;
    private int selected;
    private int pressed = -1;

    FGBadgeGrid(Context context, int from, int to, int selected, Theme.ResourcesProvider resourcesProvider, Utilities.Callback<Integer> chosen) {
        super(context);
        this.from = from;
        this.count = to - from + 1;
        this.selected = selected;
        this.resourcesProvider = resourcesProvider;
        this.chosen = chosen;
    }

    void select(int icon) {
        selected = icon;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        final int width = MeasureSpec.getSize(widthMeasureSpec);
        columns = Math.max(1, (width - dp(16)) / dp(CELL));
        setMeasuredDimension(width, (count + columns - 1) / columns * dp(CELL) + dp(16));
    }

    private int position(MotionEvent event) {
        final float cell = (getWidth() - dp(16)) / (float) columns;
        final int column = (int) Math.floor((event.getX() - dp(8)) / cell);
        final int row = (int) Math.floor((event.getY() - dp(8)) / dp(CELL));
        final int index = row * columns + column;
        return column < 0 || column >= columns || row < 0 || index >= count ? -1 : index;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pressed = position(event);
                invalidate();
                return pressed >= 0;
            case MotionEvent.ACTION_MOVE:
                if (pressed >= 0 && position(event) != pressed) {
                    pressed = -1;
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (pressed >= 0) {
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    chosen.run(from + pressed);
                }
                pressed = -1;
                invalidate();
                return true;
            case MotionEvent.ACTION_CANCEL:
                pressed = -1;
                invalidate();
                return true;
        }
        return super.onTouchEvent(event);
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (!getLocalVisibleRect(visible)) return;
        final float cell = (getWidth() - dp(16)) / (float) columns;
        final int accent = FGM3Expressive.primaryContainer(resourcesProvider);
        final int onAccent = FGM3Expressive.onPrimaryContainer(resourcesProvider);
        final int text = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);
        for (int i = 0; i < count; i++) {
            final float centerX = dp(8) + (i % columns + .5f) * cell;
            final float centerY = dp(8) + (i / columns + .5f) * dp(CELL);
            if (centerY + dp(CELL) < visible.top || centerY - dp(CELL) > visible.bottom) continue;
            final boolean current = from + i == selected;
            if (current || i == pressed) {
                paint.setColor(current ? accent : Theme.multAlpha(text, .08f));
                final float half = Math.min(cell, dp(CELL)) / 2 - dp(3);
                canvas.drawRoundRect(centerX - half, centerY - half, centerX + half, centerY + half, dp(18), dp(18), paint);
            }
            FGBadgeIcons.draw(canvas, from + i, current ? onAccent : text, centerX, centerY, Math.min(dp(34), cell - dp(16)));
        }
        if (FGBadgeIcons.animated() && isAttachedToWindow()) postInvalidateOnAnimation();
    }
}
