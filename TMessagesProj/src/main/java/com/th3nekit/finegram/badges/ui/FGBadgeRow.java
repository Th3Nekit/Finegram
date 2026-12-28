/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.badges.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.th3nekit.finegram.badges.FGBadge;
import com.th3nekit.finegram.badges.FGBadgeDrawable;
import com.th3nekit.finegram.preferences.helpers.FGM3Expressive;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.Switch;

@SuppressLint("ViewConstructor")
final class FGBadgeRow extends FrameLayout {

    static final int HEIGHT = 72;

    private final Theme.ResourcesProvider resourcesProvider;
    private final FGBadgeDrawable icon;
    private final ImageView iconView;
    private final TextView title;
    private final TextView description;
    private final Switch toggle;

    FGBadgeRow(Context context, FGBadge.Role role, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        final boolean rtl = LocaleController.isRTL;
        final int start = rtl ? Gravity.RIGHT : Gravity.LEFT;

        icon = new FGBadgeDrawable(role.icon, dp(28), FGM3Expressive.onPrimaryContainer(resourcesProvider));
        iconView = new ImageView(context);
        iconView.setScaleType(ImageView.ScaleType.CENTER);
        iconView.setImageDrawable(icon);
        addView(iconView, LayoutHelper.createFrame(48, 48, start | Gravity.CENTER_VERTICAL, rtl ? 0 : 16, 0, rtl ? 16 : 0, 0));

        final LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        title = new TextView(context);
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        title.setTypeface(AndroidUtilities.bold());
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setGravity(start);
        title.setText(role.title());
        texts.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        description = new TextView(context);
        description.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        description.setMaxLines(2);
        description.setEllipsize(TextUtils.TruncateAt.END);
        description.setGravity(start);
        description.setText(role.description());
        texts.addView(description, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 1, 0, 0));
        addView(texts, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL, rtl ? 74 : 78, 0, rtl ? 78 : 74, 0));

        toggle = new Switch(context, resourcesProvider);
        toggle.setColors(Theme.key_switchTrack, Theme.key_switchTrackChecked, Theme.key_windowBackgroundWhite, Theme.key_windowBackgroundWhite);
        toggle.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(toggle, LayoutHelper.createFrame(37, 20, (rtl ? Gravity.LEFT : Gravity.RIGHT) | Gravity.CENTER_VERTICAL, 21, 0, 21, 0));
        updateColors();
    }

    void updateColors() {
        icon.setColor(FGM3Expressive.onPrimaryContainer(resourcesProvider));
        final int container = FGM3Expressive.primaryContainer(resourcesProvider);
        iconView.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(16), container,
                Theme.multAlpha(FGM3Expressive.onPrimaryContainer(resourcesProvider), .16f)));
        setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector, resourcesProvider), Theme.RIPPLE_MASK_ALL));
        title.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
        description.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, resourcesProvider));
    }

    void bind(int icon, boolean checked, boolean animated, Runnable toggle, Runnable choose) {
        updateColors();
        this.icon.setIcon(icon);
        this.toggle.setChecked(checked, animated);
        setOnClickListener(v -> toggle.run());
        setMovable(false);
        if (choose != null) {
            iconView.setOnClickListener(v -> choose.run());
            iconView.setContentDescription(LocaleController.getString(R.string.FG_Badge_Icon));
        } else {
            iconView.setOnClickListener(null);
            iconView.setClickable(false);
            iconView.setContentDescription(null);
        }
    }

    void setMovable(boolean movable) {
        final OnLongClickListener hold = movable ? v -> true : null;
        setOnLongClickListener(hold);
        setLongClickable(movable);
        iconView.setOnLongClickListener(hold);
        iconView.setLongClickable(movable);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.Switch");
        info.setCheckable(true);
        info.setChecked(toggle.isChecked());
        info.setContentDescription(title.getText() + ", " + description.getText());
    }
}
