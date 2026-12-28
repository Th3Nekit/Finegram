/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.drawer;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Shader;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import com.th3nekit.finegram.badges.FGBadges;
import com.th3nekit.finegram.core.configs.FinegramAppearanceConfig;
import com.th3nekit.finegram.plugins.FGPluginsMenu;
import com.th3nekit.finegram.preferences.helpers.FGM3Expressive;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.SimpleTextView;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

public class FGDrawerView extends LinearLayout {

    private static final int SIDE_PADDING_DP = 22;
    private static final int TEXT_LEFT_DP = 64;

    private static final long ROW_STAGGER = 22;
    private static final long ROW_APPEAR = 260;
    private static final int MAX_STAGGERED_ROWS = 12;
    private static final long PLUGIN_ACTION_DELAY = 200;

    public interface Listener {
        void onItemClick(int item);

        void onProfileClick();

        void onThemeToggle(View anchor);

        void onAccountClick(int account);

        void onAddAccount();

        void onBotClick(TLRPC.TL_attachMenuBot bot);
    }

    private final Theme.ResourcesProvider resourcesProvider;

    private final HeaderView header;
    private final BackupImageView avatarView;
    private final FrameLayout topRow;
    private final FrameLayout nameRow;
    private final LinearLayout profileText;
    private final SimpleTextView nameView;
    private final TextView phoneView;
    private final ImageView themeView;
    private final ImageView chevronView;
    private final LinearLayout accountsLayout;
    private final ScrollView scroll;
    private final LinearLayout itemsLayout;

    private Listener listener;
    private boolean accountsExpanded;

    public FGDrawerView(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        setOrientation(VERTICAL);
        setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);

        header = new HeaderView(context);
        header.setOrientation(VERTICAL);
        header.setOnClickListener(v -> {
            if (listener != null) {
                listener.onProfileClick();
            }
        });

        topRow = new FrameLayout(context);
        avatarView = new BackupImageView(context);
        topRow.addView(avatarView, LayoutHelper.createFrame(62, 62,
                (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.TOP));

        themeView = new ImageView(context);
        themeView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        themeView.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(12),
                AndroidUtilities.dp(12), AndroidUtilities.dp(12));
        themeView.setOnClickListener(v -> {
            if (listener != null) {
                listener.onThemeToggle(v);
            }
        });
        topRow.addView(themeView, LayoutHelper.createFrame(48, 48,
                (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT) | Gravity.TOP));
        header.addView(topRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        nameRow = new FrameLayout(context);
        profileText = new LinearLayout(context);
        profileText.setOrientation(VERTICAL);
        nameView = new SimpleTextView(context);
        nameView.setTypeface(AndroidUtilities.bold());
        nameView.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        profileText.addView(nameView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        phoneView = new TextView(context);
        phoneView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        phoneView.setMaxLines(1);
        phoneView.setEllipsize(TextUtils.TruncateAt.END);
        phoneView.setGravity(LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT);
        profileText.addView(phoneView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                0, 4, 0, 0));
        nameRow.addView(profileText, LayoutHelper.createFrameRelatively(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                Gravity.START | Gravity.CENTER_VERTICAL, 0, 0, 56, 0));

        chevronView = new ImageView(context);
        chevronView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        chevronView.setPadding(AndroidUtilities.dp(12), AndroidUtilities.dp(12),
                AndroidUtilities.dp(12), AndroidUtilities.dp(12));
        chevronView.setImageResource(R.drawable.arrow_more);
        chevronView.setContentDescription(LocaleController.getString(R.string.AccountSwitch));
        chevronView.setOnClickListener(v -> setAccountsExpanded(!accountsExpanded, true));
        header.addView(nameRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 14, 0, 0));

        addView(header, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        itemsLayout = new LinearLayout(context);
        itemsLayout.setOrientation(VERTICAL);

        accountsLayout = new LinearLayout(context);
        accountsLayout.setOrientation(VERTICAL);
        accountsLayout.setVisibility(GONE);

        LinearLayout scrollContent = new LinearLayout(context);
        scrollContent.setOrientation(VERTICAL);
        scrollContent.addView(accountsLayout, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        scrollContent.addView(itemsLayout, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setClipToPadding(false);
        scroll.addView(scrollContent, new ScrollView.LayoutParams(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        addView(scroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));

        applySizes();
        updateColors();
    }

    private void applySizes() {
        final boolean flat = FGDrawerStyle.isFlat();
        final int avatar = AndroidUtilities.dp(flat ? 64 : 62);
        final ViewGroup.LayoutParams params = avatarView.getLayoutParams();
        if (params.width != avatar) {
            params.width = params.height = avatar;
            avatarView.setLayoutParams(params);
        }
        avatarView.setRoundRadius(avatar / 2);
        nameView.setTextSizePx(Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, flat ? 20 : 16, getResources().getDisplayMetrics())));
        phoneView.setTextSize(TypedValue.COMPLEX_UNIT_SP, flat ? 14 : 13);

        final int size = flat ? 44 : 48;
        final int end = LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT;
        final int padding = AndroidUtilities.dp(flat ? 10 : 12);
        themeView.setPadding(padding, padding, padding, padding);
        chevronView.setPadding(padding, padding, padding, padding);
        final int shift = flat ? size + 6 : 0;
        themeView.setLayoutParams(LayoutHelper.createFrame(size, size, end | Gravity.TOP,
                LocaleController.isRTL ? shift : 0, 0, LocaleController.isRTL ? 0 : shift, 0));
        final FrameLayout parent = flat ? topRow : nameRow;
        if (chevronView.getParent() != parent) {
            if (chevronView.getParent() != null) ((ViewGroup) chevronView.getParent()).removeView(chevronView);
            parent.addView(chevronView);
        }
        chevronView.setLayoutParams(LayoutHelper.createFrame(size, size, end | (flat ? Gravity.TOP : Gravity.CENTER_VERTICAL)));
        nameRow.setMinimumHeight(flat ? 0 : AndroidUtilities.dp(48));
        ((MarginLayoutParams) profileText.getLayoutParams()).setMarginEnd(flat ? 0 : AndroidUtilities.dp(56));
        header.applyPadding();
    }

    private static int rowHeight() {
        return AndroidUtilities.dp(FGDrawerStyle.isFlat() ? 48 : 50);
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void updateColors() {
        final boolean flat = FGDrawerStyle.isFlat();
        final boolean expressive = FGM3Expressive.isExpressiveListsEnabled();
        if (flat || expressive) {
            setBackgroundColor(FGM3Expressive.canvas(resourcesProvider));
        } else {
            final boolean dark = Theme.isCurrentThemeDark();
            setBackgroundColor(ColorUtils.blendARGB(Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider),
                    dark ? Color.WHITE : Color.BLACK, dark ? 0.055f : 0.02f));
        }
        nameView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
        phoneView.setTextColor(flat ? Theme.multAlpha(FGM3Expressive.onPrimaryContainer(resourcesProvider), .85f) : Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourcesProvider));
        final int iconColor = flat || expressive ? FGM3Expressive.onPrimaryContainer(resourcesProvider)
                : Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon, resourcesProvider);
        for (ImageView button : new ImageView[]{chevronView, themeView}) {
            button.setColorFilter(new PorterDuffColorFilter(iconColor, PorterDuff.Mode.SRC_IN));
            if (flat) {
                button.setBackground(FGDrawerStyle.button(resourcesProvider));
            } else if (expressive) {
                button.setBackground(FGM3Expressive.pillSelector(FGM3Expressive.containerHigh(resourcesProvider),
                        FGM3Expressive.ripple(resourcesProvider, false), 99f));
            } else {
                button.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector, resourcesProvider), Theme.RIPPLE_MASK_CIRCLE_20DP));
            }
        }
        themeView.setImageResource(Theme.isCurrentThemeDark() ? R.drawable.menu_day_mode_24 : R.drawable.menu_night_mode_24);
        themeView.setContentDescription(LocaleController.getString(Theme.isCurrentThemeDark()
                ? R.string.SwitchThemeToDay : R.string.SwitchThemeToNight));
        header.updateColors();
        for (LinearLayout layout : new LinearLayout[]{itemsLayout, accountsLayout}) {
            for (int i = 0; i < layout.getChildCount(); i++) {
                final View child = layout.getChildAt(i);
                if (child instanceof RowView) {
                    ((RowView) child).updateColors();
                } else if (child instanceof FGDrawerTiles) {
                    ((FGDrawerTiles) child).updateColors();
                } else if (child instanceof DividerView) {
                    child.invalidate();
                }
            }
        }
    }

    public void refresh() {
        final boolean withPhone = FinegramAppearanceConfig.INSTANCE.getSideDrawerPhone();
        final int account = UserConfig.selectedAccount;
        final TLRPC.User user = UserConfig.getInstance(account).getCurrentUser();
        if (user != null) {
            final AvatarDrawable avatarDrawable = new AvatarDrawable(user);
            avatarView.setForUserOrChat(user, avatarDrawable);
            nameView.setText(FGBadges.name(UserObject.getUserName(user), user, nameView));
            if (withPhone && user.phone != null && !user.phone.isEmpty()) {
                phoneView.setText(PhoneFormatter.format(user.phone));
            } else {
                final String username = UserObject.getPublicUsername(user);
                phoneView.setText(username == null ? "" : "@" + username);
            }
        }
        phoneView.setVisibility(phoneView.length() > 0 ? VISIBLE : GONE);
        applySizes();
        updateColors();

        buildAccounts();
        setAccountsExpanded(accountsExpanded, false);

        itemsLayout.removeAllViews();
        int row = 0;
        final List<Integer> items = FGDrawerItems.visible();
        int tiles = 0;
        while (FGDrawerStyle.isFlat() && tiles < Math.min(items.size(), FGDrawerTiles.LIMIT) && !FGDrawerItems.startsGroup(items.get(tiles))) {
            tiles++;
        }
        if (tiles < 2) {
            tiles = 0;
        } else {
            final FGDrawerTiles view = new FGDrawerTiles(getContext(), items.subList(0, tiles), resourcesProvider, item -> {
                if (listener != null) {
                    listener.onItemClick(item);
                }
            });
            itemsLayout.addView(view, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            appear(view, row++);
        }
        for (int i = tiles; i < items.size(); i++) {
            final int item = items.get(i);
            if (i > tiles && FGDrawerItems.startsGroup(item)) {
                addDivider();
            }
            final RowView view = addRow(FGDrawerItems.iconOf(item),
                    LocaleController.getString(FGDrawerItems.actionTitleOf(item)));
            view.setOnClickListener(v -> {
                if (listener != null) {
                    listener.onItemClick(item);
                }
            });
            appear(view, row++);
        }

        final List<TLRPC.TL_attachMenuBot> bots = sideMenuBots(account);
        if (!bots.isEmpty()) {
            addDivider();
            for (TLRPC.TL_attachMenuBot bot : bots) {
                final RowView view = addRow(R.drawable.msg_bot, bot.short_name);
                view.setOnClickListener(v -> {
                    if (listener != null) {
                        listener.onBotClick(bot);
                    }
                });
                appear(view, row++);
            }
        }

        final HashMap<String, Object> pluginContext = new HashMap<>();
        FGPluginsMenu.fillContext(pluginContext, account, org.telegram.ui.LaunchActivity.getLastFragmentIncludeMainTabs());
        final List<FGPluginsMenu.Row> pluginRows = new java.util.ArrayList<>(
                FGPluginsMenu.rows(FGPluginsMenu.DRAWER, getContext(), pluginContext));
        pluginRows.addAll(FGPluginsMenu.rows(FGPluginsMenu.MAIN, getContext(), pluginContext));
        if (!pluginRows.isEmpty()) {
            addDivider();
            for (FGPluginsMenu.Row pluginRow : pluginRows) {
                final RowView view = addRow(pluginRow.icon, pluginRow.text);
                view.setOnClickListener(v -> {
                    if (listener != null) {
                        listener.onItemClick(-1);
                    }
                    FGPluginsMenu.fillContext(pluginContext, account,
                            org.telegram.ui.LaunchActivity.getLastFragmentIncludeMainTabs());
                    AndroidUtilities.runOnUIThread(pluginRow.action, PLUGIN_ACTION_DELAY);
                });
                appear(view, row++);
            }
        }

        applyExpressiveGroupCards(accountsLayout);
        applyExpressiveGroupCards(itemsLayout);

        scroll.setPadding(0, AndroidUtilities.dp(6), 0,
                AndroidUtilities.navigationBarHeight + AndroidUtilities.dp(10));
        scroll.scrollTo(0, 0);
        appear(header, 0);
    }

    private void applyExpressiveGroupCards(LinearLayout container) {
        boolean expressive = FGM3Expressive.isExpressiveListsEnabled() && !FGDrawerStyle.isFlat();
        int n = container.getChildCount();
        for (int i = 0; i < n; i++) {
            View child = container.getChildAt(i);
            if (child instanceof RowView) {
                boolean first = i == 0 || !(container.getChildAt(i - 1) instanceof RowView);
                boolean last = i == n - 1 || !(container.getChildAt(i + 1) instanceof RowView);
                ((RowView) child).setExpressiveSegment(expressive, first, last);
            } else if (child instanceof DividerView) {
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) child.getLayoutParams();
                if (lp != null) {
                    lp.height = AndroidUtilities.dp(expressive ? 10 : 13);
                    child.setLayoutParams(lp);
                }
                child.invalidate();
            }
        }
    }

    private static List<TLRPC.TL_attachMenuBot> sideMenuBots(int account) {
        final ArrayList<TLRPC.TL_attachMenuBot> out = new ArrayList<>();
        final TLRPC.TL_attachMenuBots bots = MediaDataController.getInstance(account).getAttachMenuBots();
        if (bots != null && bots.bots != null) {
            for (TLRPC.TL_attachMenuBot bot : bots.bots) {
                if (bot.show_in_side_menu) {
                    out.add(bot);
                }
            }
        }
        return out;
    }

    private void buildAccounts() {
        accountsLayout.removeAllViews();
        final ArrayList<Integer> accounts = new ArrayList<>();
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (a != UserConfig.selectedAccount && UserConfig.getInstance(a).isClientActivated()) {
                accounts.add(a);
            }
        }
        accounts.sort((a1, a2) -> Long.compare(UserConfig.getInstance(a1).loginTime, UserConfig.getInstance(a2).loginTime));
        for (int acc : accounts) {
            final TLRPC.User user = UserConfig.getInstance(acc).getCurrentUser();
            if (user == null) {
                continue;
            }
            final RowView view = new RowView(getContext(), resourcesProvider);
            view.bindAccount(user, MessagesStorage.getInstance(acc).getMainUnreadCount());
            view.setOnClickListener(v -> {
                if (listener != null) {
                    listener.onAccountClick(acc);
                }
            });
            view.setMinimumHeight(rowHeight());
            accountsLayout.addView(view, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }
        if (UserConfig.getActivatedAccountsCount() < UserConfig.MAX_ACCOUNT_COUNT) {
            final RowView add = new RowView(getContext(), resourcesProvider);
            add.bind(R.drawable.msg_add, LocaleController.getString(R.string.AddAccount));
            add.setOnClickListener(v -> {
                if (listener != null) {
                    listener.onAddAccount();
                }
            });
            accountsLayout.addView(add, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }
        accountsLayout.addView(new DividerView(getContext()), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 13));
    }

    private void setAccountsExpanded(boolean expanded, boolean animated) {
        animated = animated && animationsEnabled();
        accountsExpanded = expanded;
        accountsLayout.setVisibility(expanded ? VISIBLE : GONE);
        final float rotation = expanded ? 180f : 0f;
        if (animated) {
            chevronView.animate().rotation(rotation).setDuration(220)
                    .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT).start();
            if (expanded) {
                for (int i = 0; i < accountsLayout.getChildCount(); i++) {
                    appear(accountsLayout.getChildAt(i), i);
                }
                scroll.smoothScrollTo(0, 0);
            }
        } else {
            chevronView.animate().cancel();
            chevronView.setRotation(rotation);
        }
    }

    private RowView addRow(int icon, CharSequence title) {
        final RowView view = new RowView(getContext(), resourcesProvider);
        view.bind(icon, title);
        itemsLayout.addView(view, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        return view;
    }

    private void addDivider() {
        itemsLayout.addView(new DividerView(getContext()), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 13));
    }

    private void appear(View view, int index) {
        view.animate().cancel();
        if (!animationsEnabled()) {
            view.setAlpha(1f);
            view.setTranslationX(0f);
            return;
        }
        view.setAlpha(0f);
        view.setTranslationX(AndroidUtilities.dp(LocaleController.isRTL ? 12 : -12));
        view.animate().alpha(1f).translationX(0)
                .setStartDelay(ROW_STAGGER * Math.min(index, MAX_STAGGERED_ROWS))
                .setDuration(ROW_APPEAR)
                .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
                .start();
    }

    private boolean animationsEnabled() {
        return SharedConfig.animationsEnabled() && !LiteMode.isPowerSaverApplied()
                && (Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled());
    }

    private class HeaderView extends LinearLayout {

        private final Paint shadePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private final Paint surfacePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint outlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF surfaceBounds = new RectF();

        HeaderView(Context context) {
            super(context);
            setWillNotDraw(false);
            outlinePaint.setStyle(Paint.Style.STROKE);
            outlinePaint.setStrokeWidth(AndroidUtilities.dpf2(0.8f));
            applyPadding();
        }

        void applyPadding() {
            final boolean flat = FGDrawerStyle.isFlat();
            setPadding(AndroidUtilities.dp(SIDE_PADDING_DP),
                    AndroidUtilities.statusBarHeight + AndroidUtilities.dp(flat ? 16 : 18),
                    AndroidUtilities.dp(SIDE_PADDING_DP),
                    AndroidUtilities.dp(flat ? 20 : 14));
        }

        void updateColors() {
            updateSurface();
            invalidate();
        }

        private void updateSurface() {
            final int w = getMeasuredWidth(), h = getMeasuredHeight();
            if (w == 0 || h == 0) return;
            final int side = AndroidUtilities.dp(10);
            final int top = AndroidUtilities.statusBarHeight + AndroidUtilities.dp(6);
            final int bottom = AndroidUtilities.dp(4);
            surfaceBounds.set(side, top, w - side, h - bottom);
            if (FGDrawerStyle.isFlat()) {
                setBackground(FGDrawerStyle.header(resourcesProvider));
                return;
            }
            setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector, resourcesProvider), Theme.RIPPLE_MASK_ALL));

            final boolean dark = Theme.isCurrentThemeDark();
            final boolean expressive = FGM3Expressive.isExpressiveListsEnabled();
            final int tone = expressive ? FGM3Expressive.primary(resourcesProvider) : Theme.getColor(Theme.key_windowBackgroundWhiteBlueText, resourcesProvider);
            surfacePaint.setColor(expressive ? FGM3Expressive.primaryContainer(resourcesProvider)
                    : ColorUtils.blendARGB(Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider), tone, dark ? 0.10f : 0.06f));
            shadePaint.setShader(new LinearGradient(0, surfaceBounds.top, w, surfaceBounds.bottom,
                    ColorUtils.setAlphaComponent(tone, expressive ? 44 : 28), Color.TRANSPARENT, Shader.TileMode.CLAMP));
            outlinePaint.setColor(ColorUtils.setAlphaComponent(tone, dark ? (expressive ? 56 : 40) : (expressive ? 38 : 26)));
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            updateSurface();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (surfaceBounds.isEmpty() || FGDrawerStyle.isFlat()) return;
            final float radius = AndroidUtilities.dp(24);
            canvas.drawRoundRect(surfaceBounds, radius, radius, surfacePaint);
            canvas.drawRoundRect(surfaceBounds, radius, radius, shadePaint);
            canvas.drawRoundRect(surfaceBounds, radius, radius, outlinePaint);
        }
    }

    private static class DividerView extends View {

        private final Paint paint = new Paint();

        DividerView(Context context) {
            super(context);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (FGM3Expressive.isExpressiveListsEnabled() && !FGDrawerStyle.isFlat()) {
                return;
            }
            paint.setColor(ColorUtils.setAlphaComponent(
                    Theme.isCurrentThemeDark() ? Color.WHITE : Color.BLACK, 24));
            final float y = getMeasuredHeight() / 2f;
            canvas.drawRect(AndroidUtilities.dp(SIDE_PADDING_DP), y,
                    getMeasuredWidth() - AndroidUtilities.dp(SIDE_PADDING_DP), y + Math.max(1, AndroidUtilities.dp(0.66f)), paint);
        }
    }

    private static class RowView extends FrameLayout {

        private final ImageView icon;
        private final BackupImageView avatar;
        private final TextView title;
        private final TextView badge;
        private final Theme.ResourcesProvider resourcesProvider;
        private boolean expressiveSegment;
        private boolean segFirst = true;
        private boolean segLast = true;

        void setExpressiveSegment(boolean expressive, boolean first, boolean last) {
            this.expressiveSegment = expressive;
            this.segFirst = first;
            this.segLast = last;
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) getLayoutParams();
            if (lp != null) {
                int side = expressive ? AndroidUtilities.dp(10) : 0;
                lp.leftMargin = side;
                lp.rightMargin = side;
                lp.bottomMargin = expressive && !last ? AndroidUtilities.dp(1.5f) : 0;
                setLayoutParams(lp);
            }
            updateColors();
        }

        RowView(Context context, Theme.ResourcesProvider resourcesProvider) {
            super(context);
            this.resourcesProvider = resourcesProvider;
            setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
            setMinimumHeight(rowHeight());

            final int avatarSize = 32;
            final int center = SIDE_PADDING_DP + 12;

            icon = new ImageView(context);
            icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            addView(icon, LayoutHelper.createFrameRelatively(24, 24,
                    Gravity.START | Gravity.CENTER_VERTICAL, center - 12, 0, 0, 0));

            avatar = new BackupImageView(context);
            avatar.setRoundRadius(AndroidUtilities.dp(avatarSize / 2f));
            avatar.setVisibility(GONE);
            addView(avatar, LayoutHelper.createFrameRelatively(avatarSize, avatarSize,
                    Gravity.START | Gravity.CENTER_VERTICAL, center - avatarSize / 2, 0, 0, 0));

            badge = new TextView(context);
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            badge.setTypeface(AndroidUtilities.bold());
            badge.setGravity(Gravity.CENTER);
            badge.setSingleLine(true);
            badge.setEllipsize(TextUtils.TruncateAt.END);
            badge.setPadding(AndroidUtilities.dp(7), AndroidUtilities.dp(2),
                    AndroidUtilities.dp(7), AndroidUtilities.dp(2));
            badge.setMinWidth(AndroidUtilities.dp(22));
            badge.setMinHeight(AndroidUtilities.dp(22));
            badge.setVisibility(GONE);
            addView(badge, LayoutHelper.createFrameRelatively(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT,
                    Gravity.END | Gravity.CENTER_VERTICAL, 0, 10, SIDE_PADDING_DP, 10));

            title = new TextView(context);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            title.setTypeface(AndroidUtilities.bold());
            title.setSingleLine(false);
            title.setLineSpacing(AndroidUtilities.dp(2), 1f);
            title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            addView(title, LayoutHelper.createFrameRelatively(LayoutHelper.MATCH_PARENT,
                    LayoutHelper.WRAP_CONTENT, Gravity.START | Gravity.CENTER_VERTICAL,
                    TEXT_LEFT_DP, 10, SIDE_PADDING_DP, 10));

            updateColors();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            final int available = Math.max(0, MeasureSpec.getSize(widthMeasureSpec)
                    - AndroidUtilities.dp(TEXT_LEFT_DP) - AndroidUtilities.dp(SIDE_PADDING_DP));
            int badgeSpace = 0;
            if (badge.getVisibility() != GONE) {
                final int gap = AndroidUtilities.dp(10);
                final int badgeWidth = Math.max(0, available - Math.min(AndroidUtilities.dp(48), available) - gap);
                badge.setMaxWidth(badgeWidth);
                badge.measure(MeasureSpec.makeMeasureSpec(badgeWidth, MeasureSpec.AT_MOST),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                badgeSpace = badge.getMeasuredWidth() + gap;
            }
            final FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) title.getLayoutParams();
            params.leftMargin = LocaleController.isRTL ? AndroidUtilities.dp(SIDE_PADDING_DP) + badgeSpace : AndroidUtilities.dp(TEXT_LEFT_DP);
            params.rightMargin = LocaleController.isRTL ? AndroidUtilities.dp(TEXT_LEFT_DP) : AndroidUtilities.dp(SIDE_PADDING_DP) + badgeSpace;
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }

        void bind(int iconRes, CharSequence text) {
            icon.setVisibility(VISIBLE);
            avatar.setVisibility(GONE);
            icon.setImageResource(iconRes);
            title.setText(text);
            badge.setVisibility(GONE);
            updateColors();
        }

        void bindAccount(TLRPC.User user, int unread) {
            icon.setVisibility(GONE);
            avatar.setVisibility(VISIBLE);
            avatar.setForUserOrChat(user, new AvatarDrawable(user));
            title.setText(UserObject.getUserName(user));
            if (unread > 0) {
                badge.setText(unread > 999 ? "999+" : String.valueOf(unread));
                badge.setVisibility(VISIBLE);
            } else {
                badge.setVisibility(GONE);
            }
        }

        void updateColors() {
            title.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
            boolean expressive = expressiveSegment && FGM3Expressive.isExpressiveListsEnabled();
            final boolean flat = FGDrawerStyle.isFlat();
            icon.setColorFilter(new PorterDuffColorFilter(
                    expressive ? FGM3Expressive.primary(resourcesProvider)
                            : Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon, resourcesProvider),
                    PorterDuff.Mode.SRC_IN));
            badge.setTextColor(expressive || flat
                    ? FGM3Expressive.onPrimary(resourcesProvider)
                    : Theme.getColor(Theme.key_chats_unreadCounterText, resourcesProvider));
            badge.setBackground(Theme.createRoundRectDrawable(AndroidUtilities.dp(11),
                    expressive || flat
                            ? FGM3Expressive.primary(resourcesProvider)
                            : Theme.getColor(Theme.key_chats_unreadCounter, resourcesProvider)));
            if (expressive) {
                float outer = AndroidUtilities.dpf2(20f);
                float inner = AndroidUtilities.dpf2(6f);
                float top = segFirst ? outer : inner;
                float bot = segLast ? outer : inner;
                float[] radii = new float[]{top, top, top, top, bot, bot, bot, bot};
                setBackground(FGM3Expressive.roundedSelector(
                        radii,
                        FGM3Expressive.container(resourcesProvider),
                        FGM3Expressive.ripple(resourcesProvider, false)));
            } else if (flat) {
                setBackground(FGDrawerStyle.row(resourcesProvider));
            } else {
                setBackground(Theme.createSelectorDrawable(
                        Theme.getColor(Theme.key_listSelector, resourcesProvider), Theme.RIPPLE_MASK_ALL));
            }
        }
    }

    private static final class PhoneFormatter {
        static String format(String phone) {
            try {
                return org.telegram.PhoneFormat.PhoneFormat.getInstance().format("+" + phone);
            } catch (Throwable ignore) {
                return "+" + phone;
            }
        }
    }
}
