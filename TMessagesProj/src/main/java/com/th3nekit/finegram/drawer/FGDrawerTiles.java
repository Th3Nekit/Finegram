/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.drawer;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.th3nekit.finegram.preferences.helpers.FGM3Expressive;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.util.List;

@SuppressLint("ViewConstructor")
final class FGDrawerTiles extends LinearLayout {

    static final int LIMIT = 4;

    private static final int HEIGHT = 76;
    private static final float LABEL_SIZE = 12f;
    private static final float LABEL_MIN_SIZE = 9f;

    private final Theme.ResourcesProvider resourcesProvider;
    private final TextPaint measure = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);

    FGDrawerTiles(Context context, List<Integer> items, Theme.ResourcesProvider resourcesProvider, Utilities.Callback<Integer> clicked) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        setOrientation(HORIZONTAL);
        setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
        setPadding(dp(12), dp(6), dp(12), dp(8));
        for (int item : items) {
            final Tile tile = new Tile(context, item);
            tile.setOnClickListener(v -> clicked.run(item));
            final LayoutParams params = new LayoutParams(0, dp(HEIGHT), 1f);
            if (getChildCount() > 0) params.setMarginStart(dp(4));
            addView(tile, params);
        }
        updateColors();
    }

    void updateColors() {
        for (int i = 0, count = getChildCount(); i < count; i++) {
            final boolean first = i == 0, last = i == count - 1;
            final Tile tile = (Tile) getChildAt(i);
            tile.setBackground(FGDrawerStyle.tile(LocaleController.isRTL ? last : first, LocaleController.isRTL ? first : last, resourcesProvider));
            tile.icon.setColorFilter(new PorterDuffColorFilter(FGM3Expressive.primary(resourcesProvider), PorterDuff.Mode.SRC_IN));
            tile.label.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        final int count = getChildCount();
        final float space = (MeasureSpec.getSize(widthMeasureSpec) - getPaddingLeft() - getPaddingRight() - dp(4) * (count - 1)) / (float) count - dp(8);
        measure.setTypeface(AndroidUtilities.bold());
        measure.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, LABEL_SIZE, getResources().getDisplayMetrics()));
        float widest = 1;
        for (int i = 0; i < count; i++) {
            for (String word : ((Tile) getChildAt(i)).label.getText().toString().split(" ")) {
                widest = Math.max(widest, measure.measureText(word));
            }
        }
        final float size = Math.max(dp(LABEL_MIN_SIZE), measure.getTextSize() * Math.min(1f, space / widest));
        for (int i = 0; i < count; i++) {
            final TextView label = ((Tile) getChildAt(i)).label;
            if (Math.abs(label.getTextSize() - size) > .5f) label.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }

    private static final class Tile extends LinearLayout {

        private final ImageView icon;
        private final TextView label;

        Tile(Context context, int item) {
            super(context);
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER);
            icon = new ImageView(context);
            icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            icon.setImageResource(FGDrawerItems.iconOf(item));
            addView(icon, LayoutHelper.createLinear(24, 24, Gravity.CENTER_HORIZONTAL));
            label = new TextView(context);
            label.setTypeface(AndroidUtilities.bold());
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, LABEL_SIZE);
            label.setIncludeFontPadding(false);
            label.setMaxLines(2);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setGravity(Gravity.CENTER);
            label.setText(LocaleController.getString(item == FGDrawerItems.ITEM_PROFILE ? R.string.MainTabsProfile : FGDrawerItems.actionTitleOf(item)));
            addView(label, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 3, 6, 3, 0));
        }
    }
}
