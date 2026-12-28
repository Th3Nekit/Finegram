/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package org.telegram.ui.ActionBar;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.AndroidUtilities.find;
import static org.telegram.messenger.AndroidUtilities.lerp;
import static org.telegram.messenger.LocaleController.getString;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.VectorDrawable;
import android.text.SpannableString;
import android.text.TextPaint;
import android.text.TextUtils;
import android.transition.ChangeBounds;
import android.transition.Fade;
import android.transition.TransitionManager;
import android.transition.TransitionSet;
import android.transition.TransitionValues;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewPropertyAnimator;
import android.view.animation.Interpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.Adapters.FiltersView;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.AnimatedTextView;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.ChatAvatarContainer;
import org.telegram.ui.Components.CounterView;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.EllipsizeSpanAnimator;
import org.telegram.ui.Components.FireworksEffect;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.SectionsScrollView;
import org.telegram.ui.Components.SnowflakesEffect;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.utils.glass.source.GlassSourceCrossfade;
import org.telegram.ui.MainTabsLayout;

import java.util.ArrayList;

import com.th3nekit.finegram.badges.FGBadgeSpan;
import com.th3nekit.finegram.core.configs.FinegramAppearanceConfig;
import com.th3nekit.finegram.core.ui.glass.FGGlassPress;
import com.th3nekit.finegram.core.ui.glass.FGHeaderSelector;
import com.th3nekit.finegram.core.configs.FinegramChatsConfig;

import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.FactorAnimator;
import me.vkryl.android.animator.ReplaceAnimator;
import com.th3nekit.finegram.core.configs.FinegramCoreConfig;
import com.th3nekit.finegram.helpers.ui.FontHelper;
import java.util.HashSet;

public class ActionBar extends FrameLayout implements FactorAnimator.Target, Theme.Colorable, MenuOverlayHost {

    public static class ActionBarMenuOnItemClick {
        public void onItemClick(int id) {

        }

        public boolean canOpenMenu() {
            return true;
        }
    }

    private BlurredBackgroundDrawable glassDrawable;
    private BlurredBackgroundDrawable glassDrawableBack;
    private BlurredBackgroundDrawable glassDrawableMenu;
    private INavigationLayout.BackButtonState backButtonState = INavigationLayout.BackButtonState.BACK;
    public UnreadImageView backButtonImageView;
    private BackupImageView avatarSearchImageView;
    private Drawable backButtonDrawable;
    private final SimpleTextView[] titleTextView = new SimpleTextView[2];
    private SimpleTextView subtitleTextView;
    private SimpleTextView additionalSubtitleTextView;
    private View actionModeTop;
    private int actionModeColor;
    private int actionBarColor;
    private boolean isMenuOffsetSuppressed;
    public ActionBarMenu menu;
    private ActionBarMenu actionMode;
    private String actionModeTag;
    private boolean ignoreLayoutRequest;
    protected boolean occupyStatusBar = true;
    protected boolean actionModeVisible;
    private boolean addToContainer = true;
    private boolean clipContent;
    private boolean interceptTouches = true;
    private boolean forceSkipTouches;
    private int extraHeight;
    private AnimatorSet actionModeAnimation;
    private View actionModeExtraView;
    private View actionModeTranslationView;
    private View actionModeShowingView;
    private View[] actionModeHidingViews;

    private boolean supportsHolidayImage;
    private SnowflakesEffect snowflakesEffect;
    private FireworksEffect fireworksEffect;
    private Paint.FontMetricsInt fontMetricsInt;
    private boolean manualStart;
    private Rect rect;

    private int titleRightMargin;

    private boolean allowOverlayTitle;
    private CharSequence lastTitle;
    private Drawable lastRightDrawable;
    private OnClickListener rightDrawableOnClickListener;
    private CharSequence lastOverlayTitle;
    private Object[] overlayTitleToSet = new Object[3];
    private Runnable lastRunnable;
    private boolean titleOverlayShown;
    private Runnable titleActionRunnable;
    private boolean castShadows = true;
    private int shadowAlpha = 0xFF;

    public boolean menuOccupyBack;
    protected boolean isSearchFieldVisible;
    public float searchFieldVisibleAlpha;
    public int itemsBackgroundColor;
    protected int itemsActionModeBackgroundColor;
    protected int itemsColor;
    protected int itemsActionModeColor;
    private boolean isBackOverlayVisible;
    protected BaseFragment parentFragment;
    public ActionBarMenuOnItemClick actionBarMenuOnItemClick;
    private int titleColorToSet = 0;
    private boolean overlayTitleAnimation;
    private boolean titleAnimationRunning;
    private boolean fromBottom;
    private boolean centerScale;
    private CharSequence subtitle;
    private boolean drawBackButton;
    private boolean attached;
    private boolean resumed;
    private boolean attachState;
    private FrameLayout titlesContainer;
    private boolean useContainerForTitles;
    private boolean centerTitleAndGlass;
    private boolean drawSectionsBackground;

    private View.OnTouchListener interceptTouchEventListener;
    private final Theme.ResourcesProvider resourcesProvider;


    public interface BlurredBackgroundDrawer {
        void drawBlurRect(Canvas canvas, float y, Rect rect, Paint scrimPaint);
    }

    private BlurredBackgroundDrawer blurredBackgroundDrawer;
    boolean blurredBackground;
    public Paint blurScrimPaint = new Paint();
    Rect rectTmp = new Rect();

    EllipsizeSpanAnimator ellipsizeSpanAnimator = new EllipsizeSpanAnimator(this);

    public ActionBar(Context context) {
        this(context, null);
    }

    public ActionBar(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        setOnClickListener(v -> {
            if (isSearchFieldVisible()) {
                return;
            }
            if (titleActionRunnable != null) {
                titleActionRunnable.run();
            }
        });
    }

    private boolean glassMode;
    private boolean glassOnlyBack;
    private boolean glassModeIsForum;

    private ChatAvatarContainer chatAvatarContainer;
    private boolean chatHeaderStyle;
    private int chatHeaderRadius = FinegramChatsConfig.CHAT_HEADER_RADIUS_DEFAULT;
    public boolean doNotDrawCenterGlass;

    public void setGlassOnlyBack() {
        glassOnlyBack = true;
    }

    public void setChatAvatarContainer(ChatAvatarContainer chatAvatarContainer) {
        this.chatAvatarContainer = chatAvatarContainer;
    }

    private static final long HEADER_COLLAPSE_DURATION = 360;
    private static final int TILE_HEIGHT_DP = 40;
    private static final int TILE_AVATAR_DP = 30;
    private static final int TILE_PADDING_LEFT_DP = 16;
    private static final int TILE_PADDING_RIGHT_DP = 5;
    private static final int TILE_GAP_DP = 9;
    private static final int TILE_SIDE_MARGIN_DP = 32;
    private static final int TILE_EDGE_DP = 6;

    private boolean headerCollapsed;
    private float headerCollapse;
    private ValueAnimator headerCollapseAnimator;
    private boolean collapsedTap;
    private Runnable onHeaderCollapseChanged;
    private boolean tileRadiusApplied;
    private boolean tileHasAvatar;
    private final RectF tileRect = new RectF();
    private final RectF pillRect = new RectF();
    private final TextPaint tileTitlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tileSubtitlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private CharSequence tileTitle;
    private CharSequence tileSubtitle;
    private float tileTitleWidth, tileSubtitleWidth, tileBadgesWidth;
    private CharSequence tileSourceTitle, tileSourceSubtitle;
    private float tileTextLimit;
    private final boolean lowPerformanceHeader = SharedConfig.getDevicePerformanceClass() == SharedConfig.PERFORMANCE_CLASS_LOW;

    public void setHeaderCollapsed(boolean collapsed, boolean animated) {
        if (headerCollapsed == collapsed) {
            return;
        }
        headerCollapsed = collapsed;
        if (headerCollapseAnimator != null) {
            headerCollapseAnimator.cancel();
            headerCollapseAnimator = null;
        }
        final float target = collapsed ? 1f : 0f;
        if (!animated) {
            headerCollapse = target;
            onHeaderCollapseStep();
            return;
        }
        headerCollapseAnimator = ValueAnimator.ofFloat(headerCollapse, target);
        headerCollapseAnimator.addUpdateListener(animation -> {
            headerCollapse = (float) animation.getAnimatedValue();
            onHeaderCollapseStep();
        });
        headerCollapseAnimator.setDuration(lowPerformanceHeader ? HEADER_COLLAPSE_DURATION * 2 / 3 : HEADER_COLLAPSE_DURATION);
        headerCollapseAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        headerCollapseAnimator.start();
    }

    private void onHeaderCollapseStep() {
        invalidate();
        if (onHeaderCollapseChanged != null) {
            onHeaderCollapseChanged.run();
        }
    }

    public void setOnHeaderCollapseChanged(Runnable listener) {
        onHeaderCollapseChanged = listener;
    }

    public boolean isHeaderCollapsed() {
        return headerCollapsed;
    }

    public float getHeaderTileCenterX() {
        if (collapseContainer() == null || getWidth() == 0) {
            return getWidth() / 2f;
        }
        layoutTile(tileRect.isEmpty() ? getHeight() / 2f : tileRect.centerY());
        return tileRect.centerX();
    }

    public float getHeaderCollapseProgress() {
        return getHeaderCollapse();
    }

    private float getHeaderCollapse() {
        if (!chatHeaderStyle || headerCollapse <= 0f || collapseContainer() == null || glassDrawable == null || glassOnlyBack || !drawGlassTitle) {
            return 0f;
        }
        return headerCollapse * (1f - Math.max(getActionModeFactor(), Math.max(searchFactor, searchFieldVisibleAlpha)));
    }

    private ChatAvatarContainer collapseContainer() {
        return chatAvatarContainer != null ? chatAvatarContainer : chatAvatarContainer2;
    }

    private static float clamp01(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    private void layoutTile(float centerY) {
        final SimpleTextView titleView = collapseContainer().getTitleTextView();
        final View subtitleView = collapseContainer().getSubtitleTextView();
        CharSequence subtitle = null;
        if (subtitleView instanceof SimpleTextView) {
            subtitle = ((SimpleTextView) subtitleView).getText();
        } else if (subtitleView instanceof org.telegram.ui.Components.AnimatedTextView) {
            subtitle = ((org.telegram.ui.Components.AnimatedTextView) subtitleView).getText();
        }
        final int titleColor = titleView != null ? titleView.getTextPaint().getColor() : itemsColor;
        tileTitlePaint.setTypeface(AndroidUtilities.bold());
        tileTitlePaint.setTextSize(dp(15));
        tileTitlePaint.setColor(titleColor);
        tileSubtitlePaint.setTextSize(dp(12.5f));
        tileSubtitlePaint.setColor(Theme.multAlpha(titleColor, 0.6f));

        final BackupImageView avatar = collapseContainer().getAvatarImageView();
        tileHasAvatar = avatar != null && avatar.getVisibility() == VISIBLE && avatar.getWidth() > 0 && avatar.getHeight() > 0;
        final float avatarPart = tileHasAvatar ? dp(TILE_GAP_DP + TILE_AVATAR_DP + TILE_PADDING_RIGHT_DP) : dp(TILE_PADDING_LEFT_DP);
        final float maxText = Math.max(dp(40), getWidth() - dp(TILE_SIDE_MARGIN_DP) * 2 - dp(TILE_PADDING_LEFT_DP) - avatarPart);
        final CharSequence title = titleView != null ? titleView.getText() : null;
        if (tileTitle == null || title != tileSourceTitle || subtitle != tileSourceSubtitle || maxText != tileTextLimit) {
            tileSourceTitle = title;
            tileSourceSubtitle = subtitle;
            tileTextLimit = maxText;
            tileBadgesWidth = FGBadgeSpan.badgesWidth(title, tileTitlePaint);
            tileTitle = TextUtils.isEmpty(title) ? "" : TextUtils.ellipsize(FGBadgeSpan.strip(title).toString(), tileTitlePaint, Math.max(0, maxText - tileBadgesWidth), TextUtils.TruncateAt.END);
            tileSubtitle = TextUtils.isEmpty(subtitle) ? null : TextUtils.ellipsize(subtitle.toString(), tileSubtitlePaint, maxText, TextUtils.TruncateAt.END);
            tileTitleWidth = tileTitlePaint.measureText(tileTitle, 0, tileTitle.length()) + tileBadgesWidth;
            tileSubtitleWidth = tileSubtitle == null ? 0 : tileSubtitlePaint.measureText(tileSubtitle, 0, tileSubtitle.length());
        }
        final float width = dp(TILE_PADDING_LEFT_DP) + Math.max(tileTitleWidth, tileSubtitleWidth) + avatarPart;
        final float height = dp(TILE_HEIGHT_DP);
        final float tileRight = getWidth() - dp(TILE_EDGE_DP);
        tileRect.set(tileRight - width, centerY - height / 2f, tileRight, centerY + height / 2f);
    }

    private void drawTileContent(Canvas canvas, float collapse) {
        final float alpha = lowPerformanceHeader ? (collapse >= 0.5f ? 1f : 0f) : clamp01((collapse - 0.4f) / 0.6f);
        if (alpha <= 0f || tileTitle == null) {
            return;
        }
        canvas.save();
        canvas.translate(0, (1f - alpha) * dp(4));
        final float textRight = tileRect.right - (tileHasAvatar ? dp(TILE_GAP_DP + TILE_AVATAR_DP + TILE_PADDING_RIGHT_DP) : dp(TILE_PADDING_LEFT_DP));
        final Paint.FontMetrics titleMetrics = tileTitlePaint.getFontMetrics();
        final Paint.FontMetrics subtitleMetrics = tileSubtitlePaint.getFontMetrics();
        final float titleHeight = titleMetrics.descent - titleMetrics.ascent;
        final float subtitleHeight = tileSubtitle == null ? 0 : subtitleMetrics.descent - subtitleMetrics.ascent;
        final float top = tileRect.centerY() - (titleHeight + subtitleHeight) / 2f;
        final int titleColor = tileTitlePaint.getColor();
        final int subtitleColor = tileSubtitlePaint.getColor();
        tileTitlePaint.setColor(Theme.multAlpha(titleColor, alpha));
        canvas.drawText(tileTitle, 0, tileTitle.length(), textRight - tileTitleWidth, top - titleMetrics.ascent, tileTitlePaint);
        if (tileBadgesWidth > 0) {
            FGBadgeSpan.drawBadges(canvas, tileSourceTitle, tileTitlePaint, textRight - tileBadgesWidth, top - titleMetrics.ascent);
        }
        tileTitlePaint.setColor(titleColor);
        if (tileSubtitle != null) {
            tileSubtitlePaint.setColor(Theme.multAlpha(subtitleColor, alpha));
            canvas.drawText(tileSubtitle, 0, tileSubtitle.length(), textRight - tileSubtitleWidth, top + titleHeight - subtitleMetrics.ascent, tileSubtitlePaint);
            tileSubtitlePaint.setColor(subtitleColor);
        }
        if (tileHasAvatar) {
            final BackupImageView avatar = collapseContainer().getAvatarImageView();
            final float size = dp(TILE_AVATAR_DP);
            canvas.translate(tileRect.right - dp(TILE_PADDING_RIGHT_DP) - size, tileRect.centerY() - size / 2f);
            canvas.scale(size / avatar.getWidth(), size / avatar.getHeight());
            if (alpha < 1f) {
                canvas.saveLayerAlpha(0, 0, avatar.getWidth(), avatar.getHeight(), (int) (255 * alpha));
                avatar.draw(canvas);
                canvas.restore();
            } else {
                avatar.draw(canvas);
            }
        }
        canvas.restore();
    }

    private int chatPillWidth(int textWidth) {
        final boolean ios = FinegramChatsConfig.INSTANCE.getIosChatHeader();
        return Math.max(dp(ios ? 190 : 100), textWidth + dp(ios ? 44 : 56));
    }

    private final FGGlassPress glassPress = new FGGlassPress();

    private int glassPressTarget(float x, float y) {
        if (!chatHeaderStyle || !glassMode || !FinegramChatsConfig.INSTANCE.getIosChatHeader() || !SharedConfig.animationsEnabled() || getActionModeFactor() > 0 || searchFactor > 0 || getHeaderCollapse() > 0f) {
            return FGGlassPress.NONE;
        }
        final int px = (int) x, py = (int) y;
        if (glassDrawableBack != null && backButtonImageView != null && backButtonImageView.getVisibility() == VISIBLE && glassDrawableBack.getBounds().contains(px, py)) {
            return FGGlassPress.BACK;
        }
        if (glassDrawableMenu != null && !glassOnlyBack && glassDrawableMenu.getBounds().contains(px, py)) {
            return FGGlassPress.MENU;
        }
        if (glassDrawable != null && !glassOnlyBack && glassDrawable.getBounds().contains(px, py)) {
            return FGGlassPress.CENTER;
        }
        return FGGlassPress.NONE;
    }

    private void trackGlassPress(MotionEvent ev, boolean handled) {
        final int action = ev.getActionMasked();
        boolean changed = false;
        if (action == MotionEvent.ACTION_DOWN) {
            final int which = handled ? glassPressTarget(ev.getX(), ev.getY()) : FGGlassPress.NONE;
            if (which != FGGlassPress.NONE) {
                glassPress.down(which, ev.getX(), ev.getY());
                changed = true;
            }
        } else if (action == MotionEvent.ACTION_MOVE) {
            changed = glassPress.move(ev.getX(), ev.getY());
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            changed = glassPress.up();
        }
        if (changed) {
            invalidate();
        }
    }

    private void drawPressedGlass(Canvas canvas, BlurredBackgroundDrawable drawable, int which, float radius) {
        if (!glassPress.isActive(which)) {
            drawable.draw(canvas);
            return;
        }
        canvas.save();
        glassPress.apply(canvas, 0, 0);
        drawable.draw(canvas);
        glassPress.drawHighlight(canvas, radius);
        canvas.restore();
    }

    private boolean drawPressedChild(Canvas canvas, View child, long drawingTime) {
        final int which = child == backButtonImageView || child == countLayout ? FGGlassPress.BACK : child == menu ? FGGlassPress.MENU : FGGlassPress.NONE;
        if (!glassPress.isActive(which)) {
            return super.drawChild(canvas, child, drawingTime);
        }
        canvas.save();
        glassPress.apply(canvas, 0, 0);
        final boolean result = super.drawChild(canvas, child, drawingTime);
        canvas.restore();
        return result;
    }

    private void applySideCollapse(Canvas canvas, float collapse, float cx, float cy) {
        final float scale = 1f - 0.35f * collapse;
        canvas.translate((tileRect.centerX() - cx) * 0.3f * collapse, (tileRect.centerY() - cy) * collapse);
        canvas.scale(scale, scale, cx, cy);
    }

    private void drawCollapsingSidePill(Canvas canvas, BlurredBackgroundDrawable drawable, int alpha) {
        final float collapse = getHeaderCollapse();
        final float visible = lowPerformanceHeader ? (collapse < 0.35f ? 1f : 0f) : clamp01(1f - collapse / 0.6f);
        if (visible <= 0f) {
            return;
        }
        drawable.setAlpha((int) (alpha * visible));
        if (collapse <= 0f) {
            drawPressedGlass(canvas, drawable, drawable == glassDrawableBack ? FGGlassPress.BACK : FGGlassPress.MENU, dp(chatSideRadius));
            return;
        }
        final Rect bounds = drawable.getBounds();
        canvas.save();
        applySideCollapse(canvas, collapse, bounds.exactCenterX(), bounds.exactCenterY());
        drawable.draw(canvas);
        canvas.restore();
    }

    private boolean drawCollapsedChild(Canvas canvas, View child, long drawingTime) {
        final float collapse = getHeaderCollapse();
        final float x = child.getX(), y = child.getY();
        if (child == collapseContainer()) {
            final float visible = lowPerformanceHeader ? (collapse < 0.5f ? 1f : 0f) : clamp01(1f - collapse / 0.45f);
            if (visible <= 0f) {
                return false;
            }
            final float scale = 1f - 0.1f * collapse;
            canvas.save();
            canvas.translate((tileRect.centerX() - pillRect.centerX()) * collapse, (tileRect.centerY() - pillRect.centerY()) * collapse);
            canvas.scale(scale, scale, pillRect.centerX(), pillRect.centerY());
            final boolean result = drawChildWithAlpha(canvas, child, drawingTime, visible);
            canvas.restore();
            return result;
        }
        final float visible = lowPerformanceHeader ? (collapse < 0.35f ? 1f : 0f) : clamp01(1f - collapse / 0.6f);
        if (visible <= 0f) {
            return false;
        }
        canvas.save();
        applySideCollapse(canvas, collapse, x + child.getWidth() / 2f, y + child.getHeight() / 2f);
        final boolean result = drawChildWithAlpha(canvas, child, drawingTime, visible);
        canvas.restore();
        return result;
    }

    private boolean drawChildWithAlpha(Canvas canvas, View child, long drawingTime, float alpha) {
        if (alpha >= 1f) {
            return super.drawChild(canvas, child, drawingTime);
        }
        final float x = child.getX(), y = child.getY();
        canvas.saveLayerAlpha(x, y, x + child.getWidth(), y + child.getHeight(), (int) (255 * alpha));
        final boolean result = super.drawChild(canvas, child, drawingTime);
        canvas.restore();
        return result;
    }

    public void setChatHeaderStyle() {
        chatHeaderStyle = true;
        applyChatHeaderRadius(FinegramChatsConfig.INSTANCE.getChatHeaderRadius());
        if (backButtonImageView != null) {
            backButtonImageView.setBackgroundDrawable(createBackSelector(actionModeVisible ? itemsActionModeBackgroundColor : itemsBackgroundColor));
        }
        if (menu != null) menu.applyHeaderSelectors();
        if (actionMode != null) actionMode.applyHeaderSelectors();
    }

    private float chatSideRadius = FinegramChatsConfig.CHAT_HEADER_RADIUS_MAX;

    private Drawable createBackSelector(int color) {
        final Drawable selector = createItemSelector(color);
        if (selector instanceof FGHeaderSelector) ((FGHeaderSelector) selector).setGrowth(getBackPillGrowth());
        return selector;
    }

    Drawable createItemSelector(int color) {
        return chatHeaderStyle ? new FGHeaderSelector(color, chatSideRadius) : Theme.createSelectorDrawable(color);
    }

    boolean isChatHeaderStyle() {
        return chatHeaderStyle;
    }

    public void applyChatHeaderRadius(int radius) {
        chatHeaderRadius = radius;
        final float buttonRadius = FinegramChatsConfig.scaleChatHeaderRadius(radius, FinegramChatsConfig.CHAT_HEADER_RADIUS_MAX);
        if (glassDrawable != null) {
            glassDrawable.setRadius(dp(radius));
        }
        if (glassDrawableBack != null) {
            glassDrawableBack.setRadius(dp(buttonRadius));
        }
        if (glassDrawableMenu != null) {
            glassDrawableMenu.setRadius(dp(buttonRadius));
        }
        chatSideRadius = buttonRadius;
        if (backButtonImageView != null && backButtonImageView.getBackground() instanceof FGHeaderSelector) {
            ((FGHeaderSelector) backButtonImageView.getBackground()).setCornerRadius(buttonRadius);
        }
        if (menu != null) menu.setSelectorsRadius(buttonRadius);
        if (actionMode != null) actionMode.setSelectorsRadius(buttonRadius);
        invalidate();
    }

    public void setupGlass(BlurredBackgroundDrawableViewFactory factory, BlurredBackgroundColorProvider colorProvider) {
        setupGlass(factory, colorProvider, false);
    }

    public void setupGlass(BlurredBackgroundDrawableViewFactory factory,
                           BlurredBackgroundColorProvider colorProvider,
                           boolean isForum) {
        setBackground(null);
        setClipChildren(false);
        glassMode = true;
        glassModeIsForum = isForum && !isTitleCentered();
        glassFactory = factory;
        glassColorProvider = colorProvider;

        glassDrawable = factory.create(this)
            .setColorProvider(colorProvider)
            .setPadding(dp(6));
        if (isForum && !isTitleCentered()) {
            glassDrawable.setRadius(dp(18.33f), dp(23), dp(23), dp(18.33f));
        } else {
            glassDrawable.setRadius(dp(23));
        }

        glassDrawableBack = factory.create(this)
                .setColorProvider(colorProvider)
                .setRadius(dp(23))
                .setPadding(dp(6));

        glassDrawableMenu = factory.create(this)
                .setColorProvider(colorProvider)
                .setRadius(dp(23))
                .setPadding(dp(6));

        if (menu != null) {
            menu.setTranslationX(-dp(10));
            menu.setGlassMode(true);
        }
        if (actionMode != null) {
            actionMode.setTranslationX(-dp(10));
            actionMode.setGlassMode(true);
        }
        if (backButtonImageView != null) {
            backButtonImageView.setTranslationX(dp(2));
        }
    }

    private BlurredBackgroundDrawableViewFactory glassFactory;
    private BlurredBackgroundColorProvider glassColorProvider;
    private BlurredBackgroundDrawableViewFactory menuGlassFactory;
    private GlassSourceCrossfade menuGlassSource;
    private int menuRise;
    private SimpleActionBarMenuOverlay openMenuOverlay;
    private ActionBarMenuItem openMenuItem;
    private final RectF menuItemRect = new RectF();

    public void setMenuGlass(BlurredBackgroundDrawableViewFactory factory, GlassSourceCrossfade source) {
        menuGlassFactory = factory;
        menuGlassSource = source;
    }

    public void setMenuRise(int rise) {
        menuRise = rise;
    }

    @Override
    public int getMenuRise() {
        return menuRise;
    }

    @Override
    public BlurredBackgroundDrawable createMenuGlass(View owner) {
        final BlurredBackgroundDrawableViewFactory factory = menuGlassFactory != null ? menuGlassFactory : glassFactory;
        if (factory == null) {
            return null;
        }
        return factory.create(owner).setColorProvider(glassColorProvider).setRadius(dp(23)).setPadding(dp(6));
    }

    @Override
    public BlurredBackgroundColorProvider getMenuGlassColorProvider() {
        return glassColorProvider;
    }

    @Override
    public int getButtonsGlassBackgroundColor() {
        return glassColorProvider != null ? glassColorProvider.getBackgroundColor() : 0;
    }

    @Override
    public BlurredBackgroundColorProvider getButtonsGlassColorProvider() {
        return glassColorProvider;
    }

    @Override
    public boolean hasMenuGlassStroke() {
        return true;
    }

    @Override
    public void setMenuGlassFrostedProgress(float progress) {
        if (menuGlassSource != null) {
            menuGlassSource.setProgress(progress);
        }
    }

    @Override
    public boolean getMenuItemGlassRect(ActionBarMenuItem item, RectF out) {
        final int p = dp(6);
        if (item.getParent() == menu && glassDrawableMenu != null && !skipMenuGlass() && !glassOnlyBack
                && searchFactor == 0 && getActionModeFactor() == 0 && !glassDrawableMenu.getBounds().isEmpty()) {
            out.set(glassDrawableMenu.getBounds());
            out.inset(p, p);
            return true;
        }
        final int s = dp(46);
        final float half = s / 2f;
        final View itemMenu = (View) item.getParent();
        final float cx = (itemMenu != null ? itemMenu.getX() : 0) + item.getX() + item.getWidth() / 2f;
        final float cy = getHeight() - extraHeight - (getCurrentActionBarHeight() + s) / 2f + half;
        out.set(cx - half, cy - half, cx + half, cy + half);
        return false;
    }

    @Override
    public View getMenuView() {
        final ChatAvatarContainer container = collapseContainer();
        if (container != null && container.isAvatarOptionsMenuItem(openMenuItem) && container.hasVisibleAvatar()) {
            return container.getAvatarImageView();
        }
        return menu;
    }

    @Override
    public void setMenuOverlay(SimpleActionBarMenuOverlay overlay, ActionBarMenuItem item) {
        openMenuOverlay = overlay;
        openMenuItem = item;
        invalidate();
    }

    @Override
    public SimpleActionBarMenuOverlay getOpenMenuOverlay() {
        return openMenuOverlay;
    }

    @Override
    public Theme.ResourcesProvider getMenuResourcesProvider() {
        return resourcesProvider;
    }

    private boolean isMenuPillInOverlay() {
        return openMenuItem != null && openMenuItem.getParent() == menu && getMenuItemGlassRect(openMenuItem, menuItemRect);
    }

    public boolean isMenuOverlayOpened() {
        return openMenuOverlay != null && openMenuOverlay.isOpened();
    }

    public void closeMenuOverlay(boolean animated) {
        if (openMenuOverlay != null) {
            openMenuOverlay.close(animated);
        }
    }

    public INavigationLayout.BackButtonState getBackButtonState() {
        if (backButtonDrawable instanceof INavigationLayout.IBackButtonDrawable) {
            return ((INavigationLayout.IBackButtonDrawable) backButtonDrawable).getBackButtonState();
        }
        return backButtonState;
    }

    private void createBackButtonImage() {
        if (backButtonImageView != null) {
            return;
        }
        backButtonImageView = new UnreadImageView(getContext());
        backButtonImageView.setScaleType(ImageView.ScaleType.CENTER);
        backButtonImageView.setBackgroundDrawable(createBackSelector(itemsBackgroundColor));
        backButtonImageView.setPadding(dp(1), 0, 0, 0);
        addView(backButtonImageView, LayoutHelper.createFrame(54, 54, Gravity.LEFT | Gravity.TOP));

        backButtonImageView.setOnClickListener(v -> {
            if (!actionModeVisible && isSearchFieldVisible) {
                closeSearchField();
                return;
            }
            if (actionBarMenuOnItemClick != null) {
                actionBarMenuOnItemClick.onItemClick(-1);
            }
        });
        backButtonImageView.setContentDescription(LocaleController.getString(R.string.AccDescrGoBack));
    }

    public Drawable getBackButtonDrawable() {
        return backButtonDrawable;
    }

    public void setBackButtonDrawable(Drawable drawable) {
        if (backButtonImageView == null) {
            createBackButtonImage();
        }
        backButtonImageView.setVisibility(drawable == null ? GONE : VISIBLE);
        backButtonImageView.setImageDrawable(backButtonDrawable = drawable);
        if (drawable instanceof BackDrawable) {
            BackDrawable backDrawable = (BackDrawable) drawable;
            backDrawable.setRotation(isActionModeShowed() ? 1 : 0, false);
            backDrawable.setRotatedColor(itemsActionModeColor);
            backDrawable.setColor(itemsColor);
        } else if (drawable instanceof MenuDrawable) {
            MenuDrawable menuDrawable = (MenuDrawable) drawable;
            menuDrawable.setBackColor(actionBarColor);
            menuDrawable.setIconColor(itemsColor);
        } else if (drawable instanceof BitmapDrawable || drawable instanceof VectorDrawable) {
            backButtonImageView.setColorFilter(new PorterDuffColorFilter(itemsColor, PorterDuff.Mode.SRC_IN));
        }
        if (mAlwaysApplyColorFilterToBackButton) {
            backButtonImageView.setColorFilter(new PorterDuffColorFilter(itemsColor, PorterDuff.Mode.SRC_IN));
        }

        checkBackButtonLayerType();
    }

    private void checkBackButtonLayerType() {
        if (backButtonImageView == null) {
            return;
        }

        final Drawable drawable = backButtonImageView.getDrawable();
        final int layerToSet = (drawable instanceof BackDrawable || drawable instanceof MenuDrawable) ?
                View.LAYER_TYPE_HARDWARE :
                View.LAYER_TYPE_NONE;

        if (backButtonImageView.getLayerType() != layerToSet) {
            backButtonImageView.setLayerType(layerToSet, null);
            backButtonImageView.invalidate();
        }
    }

    public void setBackButtonContentDescription(CharSequence description) {
        if (backButtonImageView != null) {
            backButtonImageView.setContentDescription(description);
        }
    }

    public void setSupportsHolidayImage(boolean value) {
        supportsHolidayImage = value;
        if (supportsHolidayImage) {
            fontMetricsInt = new Paint.FontMetricsInt();
            rect = new Rect();
        }
        invalidate();
    }

    public BackupImageView getSearchAvatarImageView() {
        return avatarSearchImageView;
    }

    public void setSearchAvatarImageView(BackupImageView backupImageView) {
        if (avatarSearchImageView == backupImageView) {
            return;
        }
        if (avatarSearchImageView != null) {
            removeView(avatarSearchImageView);
        }
        avatarSearchImageView = backupImageView;
        if (avatarSearchImageView != null) {
            addView(avatarSearchImageView);
        }
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (supportsHolidayImage && !titleOverlayShown && !LocaleController.isRTL && ev.getAction() == MotionEvent.ACTION_DOWN) {
            Drawable drawable = Theme.getCurrentHolidayDrawable();
            if (drawable != null && drawable.getBounds().contains((int) ev.getX(), (int) ev.getY())) {
                manualStart = true;
                if (snowflakesEffect == null) {
                    fireworksEffect = null;
                    snowflakesEffect = new SnowflakesEffect(0);
                    titleTextView[0].invalidate();
                    invalidate();
                } else {
                    snowflakesEffect = null;
                    fireworksEffect = new FireworksEffect();
                    titleTextView[0].invalidate();
                    invalidate();
                }
            }
        }
        return interceptTouchEventListener != null && interceptTouchEventListener.onTouch(this, ev) || super.onInterceptTouchEvent(ev);
    }

    protected boolean shouldClipChild(View child) {
        return clipContent && (child == titleTextView[0] || child == titleTextView[1] || child == subtitleTextView || child == menu || child == backButtonImageView || child == additionalSubtitleTextView || child == titlesContainer);
    }

    @Override
    protected boolean drawChild(Canvas canvas, View child, long drawingTime) {
        if (parentFragment != null && parentFragment.getParentLayout() != null && parentFragment.getParentLayout().isActionBarInCrossfade()) {
            return false;
        }
        if (drawBackButton && child == backButtonImageView) {
            return true;
        }
        if (child == menu && openMenuItem != null && isMenuPillInOverlay()) {
            return true;
        }
        if (getHeaderCollapse() > 0f && (child == backButtonImageView || child == countLayout || child == menu || child == collapseContainer())) {
            return drawCollapsedChild(canvas, child, drawingTime);
        }

        boolean clip = shouldClipChild(child);
        if (clip) {
            canvas.save();
            canvas.clipRect(0, -getTranslationY() + (occupyStatusBar ? getStatusBarInset() : 0), getMeasuredWidth(), getMeasuredHeight());
        }
        boolean result = drawPressedChild(canvas, child, drawingTime);
        if (supportsHolidayImage && (child == titleTextView[0] || child == titleTextView[1] || child == titlesContainer && useContainerForTitles)) {
            if (!titleOverlayShown && !LocaleController.isRTL) {
                Drawable drawable = Theme.getCurrentHolidayDrawable();
                if (drawable != null) {
                    SimpleTextView titleView = child == titlesContainer ? titleTextView[0] : (SimpleTextView) child;
                    if (titleView != null && titleView.getVisibility() == View.VISIBLE && titleView.getText() instanceof String) {
                        TextPaint textPaint = titleView.getTextPaint();
                        textPaint.getFontMetricsInt(fontMetricsInt);
                        textPaint.getTextBounds((String) titleView.getText(), 0, 1, rect);
                        int x = titleView.getTextStartX() + Theme.getCurrentHolidayDrawableXOffset() + (rect.width() - (drawable.getIntrinsicWidth() + Theme.getCurrentHolidayDrawableXOffset())) / 2;
                        int y = titleView.getTextStartY() + Theme.getCurrentHolidayDrawableYOffset() + (int) Math.ceil((titleView.getTextHeight() - rect.height()) / 2.0f) + (int) (dp(8) * (1f - titlesContainer.getScaleY()));
                        drawable.setBounds(x, y - drawable.getIntrinsicHeight(), x + drawable.getIntrinsicWidth(), y);
                        drawable.setAlpha((int) (255 * titlesContainer.getAlpha() * titleView.getAlpha()));
                        drawable.draw(canvas);
                        if (overlayTitleAnimationInProgress) {
                            child.invalidate();
                            invalidate();
                        }
                    }
                }
            }
            if (FinegramAppearanceConfig.INSTANCE.getDrawSnowInActionBar()) {
                if (snowflakesEffect == null) {
                    snowflakesEffect = new SnowflakesEffect(0);
                }
            } else if (!manualStart) {
                if (snowflakesEffect != null) {
                    snowflakesEffect = null;
                }
            }
            if (snowflakesEffect != null) {
                snowflakesEffect.onDraw(this, canvas);
            } else if (fireworksEffect != null) {
                fireworksEffect.onDraw(this, canvas);
            }
        }
        if (clip) {
            canvas.restore();
        }
        return result;
    }

    @Override
    public void setTranslationY(float translationY) {
        super.setTranslationY(translationY);
        if (clipContent) {
            invalidate();
        }
    }

    public void setBackButtonImage(int resource) {
        if (resource == R.drawable.ic_ab_back) {
            BackDrawable backDrawable = new BackDrawable(false);
            backDrawable.setShowStick(!FinegramAppearanceConfig.INSTANCE.getCenterTitle());
            setBackButtonDrawable(backDrawable);
            return;
        }
        if (backButtonImageView == null) {
            createBackButtonImage();
        }
        backButtonImageView.setVisibility(resource == 0 ? GONE : VISIBLE);
        backButtonImageView.setImageResource(resource);
        backButtonImageView.setColorFilter(new PorterDuffColorFilter(itemsColor, PorterDuff.Mode.SRC_IN));
        checkBackButtonLayerType();
    }

    private boolean mAlwaysApplyColorFilterToBackButton;

    public void alwaysApplyColorFilterToBackButton() {
        mAlwaysApplyColorFilterToBackButton = true;
    }

    private void createSubtitleTextView() {
        if (subtitleTextView != null) {
            return;
        }
        subtitleTextView = new SimpleTextView(getContext());
        subtitleTextView.setGravity(isTitleCentered() ? Gravity.CENTER : Gravity.LEFT);
        subtitleTextView.setVisibility(GONE);
        ThemeBind.textColor(subtitleTextView, Theme.key_actionBarDefaultSubtitle, resourcesProvider);
        addView(subtitleTextView, 0, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.TOP));
    }

    public void createAdditionalSubtitleTextView() {
        if (additionalSubtitleTextView != null) {
            return;
        }
        additionalSubtitleTextView = new SimpleTextView(getContext());
        additionalSubtitleTextView.setGravity(isTitleCentered() ? Gravity.CENTER : Gravity.LEFT);
        additionalSubtitleTextView.setVisibility(GONE);
        ThemeBind.textColor(additionalSubtitleTextView, Theme.key_actionBarDefaultSubtitle, resourcesProvider);
        addView(additionalSubtitleTextView, 0, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.TOP));
    }

    public SimpleTextView getAdditionalSubtitleTextView() {
        return additionalSubtitleTextView;
    }

    public void setAddToContainer(boolean value) {
        addToContainer = value;
    }

    public boolean shouldAddToContainer() {
        return addToContainer;
    }

    public void setClipContent(boolean value) {
        clipContent = value;
    }

    public void setSubtitle(CharSequence value) {
        if (value != null && subtitleTextView == null) {
            createSubtitleTextView();
        }
        if (subtitleTextView != null) {
            boolean isEmpty = TextUtils.isEmpty(value);
            subtitleTextView.setVisibility(!isEmpty && !isSearchFieldVisible ? VISIBLE : GONE);
            subtitleTextView.setAlpha(1f);
            if (!isEmpty) {
                subtitleTextView.setText(value);
            }
            subtitle = value;
        }
    }

    private void createTitleTextView(int i, boolean gilroy) {
        if (titleTextView[i] != null) {
            return;
        }
        titleTextView[i] = new SimpleTextView(getContext());
        titleTextView[i].setScrollNonFitText(isTitleCentered() && FinegramAppearanceConfig.INSTANCE.getHeaderTitleMarquee());
        titleTextView[i].setGravity(isTitleCentered() || centerTitleAndGlass ? Gravity.CENTER : Gravity.LEFT | Gravity.CENTER_VERTICAL);
        if (titleColorToSet != 0) {
            titleTextView[i].setTextColor(titleColorToSet);
        } else {
            ThemeBind.textColor(titleTextView[i], Theme.key_actionBarDefaultTitle, resourcesProvider);
        }
        titleTextView[i].setEmojiColor(titleTextView[i].getTextColor());
        if (gilroy) {
            titleTextView[i].setTypeface(FontHelper.createTypeface2(FontHelper.TYPEFACE_GILROY_EXTRABOLD));
        } else {
            titleTextView[i].setTypeface(AndroidUtilities.bold());
        }
        titleTextView[i].setDrawablePadding(dp(4));
        titleTextView[i].setPadding(0, dp(8), 0, dp(8));
        titleTextView[i].setRightDrawableTopPadding(-dp(1));
        if (useContainerForTitles) {
            titlesContainer.addView(titleTextView[i], 0, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.TOP));
        } else {
            addView(titleTextView[i], 0, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.LEFT | Gravity.TOP));
        }
    }

    private boolean isCenterTitle = false;

    public void centerTitle() {
        isCenterTitle = true;
        if (titleTextView != null) {
            for (int a = 0; a < titleTextView.length; a++) {
                if (titleTextView[a] != null) {
                    titleTextView[a].setGravity(Gravity.CENTER);
                }
            }
        }
    }

    public void setSectionsBackground() {
        this.drawSectionsBackground = true;
    }

    public void setCenterTitleAndGlass(boolean value) {
        if (centerTitleAndGlass == value) {
            return;
        }
        centerTitleAndGlass = value;
        for (SimpleTextView title : titleTextView) {
            if (title != null) {
                title.setGravity(isCenterTitle || value ? Gravity.CENTER : Gravity.LEFT | Gravity.CENTER_VERTICAL);
            }
        }
        if (subtitleTextView != null) {
            subtitleTextView.setGravity(isCenterTitle || value ? Gravity.CENTER : Gravity.LEFT | Gravity.CENTER_VERTICAL);
        }
        requestLayout();
        invalidate();
    }

    public void setTitleRightMargin(int value) {
        titleRightMargin = value;
    }

    public void setTitle(CharSequence value) {
        setTitle(value, null);
    }

    public void setTitle(CharSequence value, Drawable rightDrawable) {
        setTitle(value, rightDrawable, false);
    }

    public void setTitle(CharSequence value, Drawable rightDrawable, boolean gilroy) {
        if (value != null && titleTextView[0] == null) {
            createTitleTextView(0, gilroy);
        }
        if (titleTextView[0] != null) {
            titleTextView[0].animate().setListener(null).cancel();
            titleTextView[0].setVisibility(value != null && !isSearchFieldVisible ? VISIBLE : INVISIBLE);
            titleTextView[0].setAlpha(adaptiveBackgroundHideTitle ? 1.0f - onTopAnimated : 1.0f);
            titleTextView[0].setTranslationX(0);
            titleTextView[0].setTranslationY(0);
            titleTextView[0].setScaleX(1f);
            titleTextView[0].setScaleY(1f);
            titleTextView[0].setText(lastTitle = value);
            if (attached && lastRightDrawable instanceof AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) {
                ((AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) lastRightDrawable).setParentView(null);
            }
            titleTextView[0].setRightDrawable(lastRightDrawable = rightDrawable);
            if (attached && lastRightDrawable instanceof AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) {
                ((AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) lastRightDrawable).setParentView(titleTextView[0]);
            }
            titleTextView[0].setRightDrawableOnClick(rightDrawableOnClickListener);
        }
        fromBottom = false;
    }

    public void setRightDrawableOnClick(OnClickListener onClickListener) {
        rightDrawableOnClickListener = onClickListener;
        if (titleTextView[0] != null) {
            titleTextView[0].setRightDrawableOnClick(rightDrawableOnClickListener);
        }
        if (titleTextView[1] != null) {
            titleTextView[1].setRightDrawableOnClick(rightDrawableOnClickListener);
        }
    }

    public void setTitleColor(int color) {
        setTitleColor(color, false);
    }

    public void setTitleColor(int color, boolean gilroy) {
        color = getAdaptiveForegroundColor(color, false);
        if (titleTextView[0] == null) {
            createTitleTextView(0, gilroy);
        }
        titleColorToSet = color;
        ThemeBind.clear(titleTextView[0]);
        titleTextView[0].setTextColor(color);
        titleTextView[0].setEmojiColor(color);
        if (titleTextView[1] != null) {
            ThemeBind.clear(titleTextView[1]);
            titleTextView[1].setTextColor(color);
            titleTextView[1].setEmojiColor(color);
        }
    }

    int getTitleColorToSet() {
        return titleColorToSet;
    }

    int getSubtitleColorInternal() {
        return subtitleTextView != null ? subtitleTextView.getTextColor() : 0;
    }

    public void setSubtitleColor(int color) {
        color = getAdaptiveForegroundColor(color, true);
        if (subtitleTextView == null) {
            createSubtitleTextView();
        }
        ThemeBind.clear(subtitleTextView);
        subtitleTextView.setTextColor(color);
    }

    public void setTitleScrollNonFitText(boolean b) {
        titleTextView[0].setScrollNonFitText(b);
    }

    public void setPopupItemsColor(int color, boolean icon, boolean forActionMode) {
        if (forActionMode && actionMode != null) {
            actionMode.setPopupItemsColor(color, icon);
        } else if (!forActionMode && menu != null) {
            menu.setPopupItemsColor(color, icon);
        }
    }

    public void setPopupItemsSelectorColor(int color, boolean forActionMode) {
        if (forActionMode && actionMode != null) {
            actionMode.setPopupItemsSelectorColor(color);
        } else if (!forActionMode && menu != null) {
            menu.setPopupItemsSelectorColor(color);
        }
    }

    public void setPopupBackgroundColor(int color, boolean forActionMode) {
        if (forActionMode && actionMode != null) {
            actionMode.redrawPopup(color);
        } else if (!forActionMode && menu != null) {
            menu.redrawPopup(color);
        }
    }

    public SimpleTextView getSubtitleTextView() {
        return subtitleTextView;
    }

    public SimpleTextView getTitleTextView() {
        return titleTextView[0];
    }

    public Paint.FontMetricsInt getTitleFontMetricsInt() {
        if (titleTextView[0] == null) {
            TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            paint.setTextSize(dp(!AndroidUtilities.isTablet() && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE ? 18 : 20));
            return paint.getFontMetricsInt();
        }
        return titleTextView[0].getPaint().getFontMetricsInt();
    }

    public SimpleTextView getTitleTextView2() {
        return titleTextView[1];
    }

    public String getTitle() {
        if (titleTextView[0] == null) {
            return null;
        }
        return titleTextView[0].getText().toString();
    }

    public String getSubtitle() {
        if (subtitleTextView == null || subtitle == null) {
            return null;
        }
        return subtitle.toString();
    }

    public ActionBarMenu createMenu() {
        if (menu != null) {
            return menu;
        }
        menu = new ActionBarMenu(getContext(), this);
        addView(menu, 0, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT, Gravity.RIGHT));
        return menu;
    }

    public void setActionBarMenuOnItemClick(ActionBarMenuOnItemClick listener) {
        actionBarMenuOnItemClick = listener;
    }

    public ActionBarMenuOnItemClick getActionBarMenuOnItemClick() {
        return actionBarMenuOnItemClick;
    }

    public ImageView getBackButton() {
        return backButtonImageView;
    }

    public ActionBarMenu createActionMode() {
        return createActionMode(true, null);
    }

    public boolean actionModeIsExist(String tag) {
        if (actionMode != null && ((actionModeTag == null && tag == null) || (actionModeTag != null && actionModeTag.equals(tag)))) {
            return true;
        }
        return false;
    }

    private Runnable doOnActionModeFactorChanged;

    public void setOnActionModeFactorChangeListener(Runnable listener) {
        doOnActionModeFactorChanged = listener;
    }

    public float getActionModeFactor() {
        return actionMode != null ? actionMode.getAlpha() : 0;
    }

    public ActionBarMenu createActionMode(boolean needTop, String tag) {
        if (actionModeIsExist(tag)) {
            return actionMode;
        }
        if (actionMode != null) {
            removeView(actionMode);
            actionMode = null;
        }
        actionModeTag = tag;
        actionMode = new ActionBarMenu(getContext(), this) {
            @Override
            public void setBackgroundColor(int color) {
                actionModeColor = color;
                if (!blurredBackground) {
                    super.setBackgroundColor(actionModeColor);
                }
            }

            @Override
            protected void dispatchDraw(Canvas canvas) {
                if (blurredBackground && drawBlur && actionModeColor != 0) {
                    rectTmp.set(0, 0, getMeasuredWidth(), getMeasuredHeight());
                    blurScrimPaint.setColor(actionModeColor);
                    blurredBackgroundDrawer.drawBlurRect(canvas, 0, rectTmp, blurScrimPaint);
                }
                super.dispatchDraw(canvas);
            }

            @Override
            public void setAlpha(float alpha) {
                super.setAlpha(alpha);
                ActionBar.this.invalidate();
                if (doOnActionModeFactorChanged != null) {
                    doOnActionModeFactorChanged.run();
                }
            }
        };
        actionMode.setTranslationX(glassMode ? -dp(10) : 0);
        actionMode.setGlassMode(glassMode);
        actionMode.isActionMode = true;
        actionMode.setClickable(true);
        if (!glassMode) {
            ThemeBind.backgroundColor(actionMode, Theme.key_actionBarActionModeDefault, resourcesProvider);
        }
        addView(actionMode, indexOfChild(backButtonImageView));
        actionMode.setPadding(0, occupyStatusBar ? getStatusBarInset() : 0, 0, 0);
        FrameLayout.LayoutParams layoutParams = (FrameLayout.LayoutParams) actionMode.getLayoutParams();
        layoutParams.height = LayoutHelper.MATCH_PARENT;
        layoutParams.width = LayoutHelper.MATCH_PARENT;
        layoutParams.bottomMargin = extraHeight;
        layoutParams.gravity = Gravity.RIGHT;
        actionMode.setLayoutParams(layoutParams);
        actionMode.setVisibility(INVISIBLE);

        return actionMode;
    }

    public void onDrawCrossfadeContent(Canvas canvas, boolean front, boolean hideBackDrawable, float progress) {
        for (int i = 0; i < getChildCount(); i++) {
            View ch = getChildAt(i);
            if ((!hideBackDrawable || ch != backButtonImageView) && ch.getVisibility() == View.VISIBLE && ch instanceof ActionBarMenu) {
                canvas.save();
                canvas.translate(ch.getX(), ch.getY());
                ch.draw(canvas);
                canvas.restore();
            }
        }

        canvas.save();
        canvas.translate(front ? getWidth() * progress * 0.5f : -getWidth() * 0.4f * (1f - progress), 0);
        for (int i = 0; i < getChildCount(); i++) {
            View ch = getChildAt(i);
            if ((!hideBackDrawable || ch != backButtonImageView) && ch.getVisibility() == View.VISIBLE && ch.getAlpha() != 0 && !(ch instanceof ActionBarMenu)) {
                canvas.save();
                canvas.translate(ch.getX(), ch.getY());
                ch.draw(canvas);
                canvas.restore();
            }
        }
        canvas.restore();
    }

    public void showActionMode() {
        showActionMode(true, null, null, null, null, null, 0);
    }

    public void showActionMode(boolean animated) {
        showActionMode(animated, null, null, null, null, null, 0);
    }

    public void showActionMode(boolean animated, View extraView, View showingView, View[] hidingViews, boolean[] hideView, View translationView, int translation) {
        if (actionMode == null || actionModeVisible) {
            return;
        }
        actionModeVisible = true;
        checkMenuItemsWidth();
        updateBackPillWidth(true);
        if (animated) {
            ArrayList<Animator> animators = new ArrayList<>();
            animators.add(ObjectAnimator.ofFloat(actionMode, View.ALPHA, 0.0f, 1.0f));
            if (hidingViews != null) {
                for (int a = 0; a < hidingViews.length; a++) {
                    if (hidingViews[a] != null) {
                        animators.add(ObjectAnimator.ofFloat(hidingViews[a], View.ALPHA, 1.0f, 0.0f));
                    }
                }
            }
            if (showingView != null) {
                animators.add(ObjectAnimator.ofFloat(showingView, View.ALPHA, 0.0f, 1.0f));
            }
            if (translationView != null) {
                animators.add(ObjectAnimator.ofFloat(translationView, View.TRANSLATION_Y, translation));
                actionModeTranslationView = translationView;
            }
            actionModeExtraView = extraView;
            actionModeShowingView = showingView;
            actionModeHidingViews = hidingViews;
            if (actionModeExtraView != null) {
                animators.add(ObjectAnimator.ofFloat(actionModeExtraView, View.TRANSLATION_Y, 0));
            }
            if (actionModeColor == 0) {
                if (!isSearchFieldVisible) {
                    if (titleTextView[0] != null) {
                        animators.add(ObjectAnimator.ofFloat(titleTextView[0], View.ALPHA, 0));
                    }
                    if (subtitleTextView != null && !TextUtils.isEmpty(subtitle)) {
                        animators.add(ObjectAnimator.ofFloat(subtitleTextView, View.ALPHA, 0));
                    }
                }
                if (menu != null) {
                    animators.add(ObjectAnimator.ofFloat(menu, View.ALPHA, 0));
                }
            }
            final int color = actionModeColor == 0 ? actionBarColor : actionModeColor;
            if (color == 0 || glassMode) {
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.needCheckSystemBarColors);
            } else if (ColorUtils.calculateLuminance(color) < 0.7f) {
                AndroidUtilities.setLightStatusBar((Activity) getContext(), false);
            } else {
                AndroidUtilities.setLightStatusBar((Activity) getContext(), true);
            }
            if (actionModeAnimation != null) {
                actionModeAnimation.cancel();
            }
            actionModeAnimation = new AnimatorSet();
            actionModeAnimation.playTogether(animators);
            if (backgroundUpdateListener != null) {
                ValueAnimator alphaUpdate = ValueAnimator.ofFloat(0, 1);
                alphaUpdate.addUpdateListener(anm -> {
                    if (backgroundUpdateListener != null) {
                        backgroundUpdateListener.run();
                    }
                });
                actionModeAnimation.playTogether(alphaUpdate);
            }
            actionModeAnimation.setDuration(200);
            actionModeAnimation.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationStart(Animator animation) {
                    actionMode.setVisibility(VISIBLE);
                }

                @Override
                public void onAnimationEnd(Animator animation) {
                    if (actionModeAnimation != null && actionModeAnimation.equals(animation)) {
                        actionModeAnimation = null;
                        if (titleTextView[0] != null) {
                            titleTextView[0].setVisibility(INVISIBLE);
                        }
                        if (subtitleTextView != null && !TextUtils.isEmpty(subtitle)) {
                            subtitleTextView.setVisibility(INVISIBLE);
                        }
                        if (menu != null) {
                            menu.setVisibility(INVISIBLE);
                        }
                        if (actionModeHidingViews != null) {
                            for (int a = 0; a < actionModeHidingViews.length; a++) {
                                if (actionModeHidingViews[a] != null) {
                                    if (hideView == null || a >= hideView.length || hideView[a]) {
                                        actionModeHidingViews[a].setVisibility(INVISIBLE);
                                    }
                                }
                            }
                        }
                    }
                }

                @Override
                public void onAnimationCancel(Animator animation) {
                    if (actionModeAnimation != null && actionModeAnimation.equals(animation)) {
                        actionModeAnimation = null;
                    }
                }
            });
            actionModeAnimation.start();
            if (backButtonImageView != null) {
                Drawable drawable = backButtonImageView.getDrawable();
                if (drawable instanceof BackDrawable) {
                    ((BackDrawable) drawable).setRotation(1, true);
                }
                backButtonImageView.setBackgroundDrawable(createBackSelector(itemsActionModeBackgroundColor));
            }
        } else {
            actionMode.setAlpha(1.0f);
            if (hidingViews != null) {
                for (int a = 0; a < hidingViews.length; a++) {
                    if (hidingViews[a] != null) {
                        hidingViews[a].setAlpha(0.0f);
                    }
                }
            }
            if (showingView != null) {
                showingView.setAlpha(1.0f);
            }
            if (translationView != null) {
                translationView.setTranslationY(translation);
                actionModeTranslationView = translationView;
            }
            actionModeExtraView = extraView;
            if (actionModeExtraView != null) {
                actionModeExtraView.setTranslationY(0);
            }
            actionModeShowingView = showingView;
            actionModeHidingViews = hidingViews;
            final int color = actionModeColor == 0 ? actionBarColor : actionModeColor;
            if (color == 0 || glassMode) {
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.needCheckSystemBarColors);
            } else if (ColorUtils.calculateLuminance(color) < 0.7f) {
                AndroidUtilities.setLightStatusBar((Activity) getContext(), false);
            } else {
                AndroidUtilities.setLightStatusBar((Activity) getContext(), true);
            }
            actionMode.setVisibility(VISIBLE);
            if (titleTextView[0] != null) {
                titleTextView[0].setVisibility(INVISIBLE);
            }
            if (subtitleTextView != null && !TextUtils.isEmpty(subtitle)) {
                subtitleTextView.setVisibility(INVISIBLE);
            }
            if (menu != null) {
                menu.setVisibility(INVISIBLE);
            }
            if (actionModeHidingViews != null) {
                for (int a = 0; a < actionModeHidingViews.length; a++) {
                    if (actionModeHidingViews[a] != null) {
                        if (hideView == null || a >= hideView.length || hideView[a]) {
                            actionModeHidingViews[a].setVisibility(INVISIBLE);
                        }
                    }
                }
            }
            if (backButtonImageView != null) {
                Drawable drawable = backButtonImageView.getDrawable();
                if (drawable instanceof BackDrawable) {
                    ((BackDrawable) drawable).setRotation(1, false);
                }
                backButtonImageView.setBackgroundDrawable(createBackSelector(itemsActionModeBackgroundColor));
            }
        }
    }

    public void hideActionMode() {
        if (actionMode == null || !actionModeVisible) {
            return;
        }
        actionMode.hideAllPopupMenus();
        actionModeVisible = false;
        checkMenuItemsWidth();
        updateBackPillWidth(true);
        ArrayList<Animator> animators = new ArrayList<>();
        animators.add(ObjectAnimator.ofFloat(actionMode, View.ALPHA, 0.0f));
        if (actionModeHidingViews != null) {
            for (int a = 0; a < actionModeHidingViews.length; a++) {
                if (actionModeHidingViews[a] != null) {
                    actionModeHidingViews[a].setVisibility(VISIBLE);
                    animators.add(ObjectAnimator.ofFloat(actionModeHidingViews[a], View.ALPHA, 1.0f));
                }
            }
        }
        if (actionModeTranslationView != null) {
            animators.add(ObjectAnimator.ofFloat(actionModeTranslationView, View.TRANSLATION_Y, 0.0f));
            actionModeTranslationView = null;
        }
        if (actionModeShowingView != null) {
            animators.add(ObjectAnimator.ofFloat(actionModeShowingView, View.ALPHA, 0.0f));
        }
        if (actionModeExtraView != null) {
            animators.add(ObjectAnimator.ofFloat(actionModeExtraView, View.TRANSLATION_Y, actionModeExtraView.getMeasuredHeight()));
        }
        if (!isSearchFieldVisible) {
            if (titleTextView[0] != null) {
                animators.add(ObjectAnimator.ofFloat(titleTextView[0], View.ALPHA, 1));
            }
            if (subtitleTextView != null && !TextUtils.isEmpty(subtitle)) {
                animators.add(ObjectAnimator.ofFloat(subtitleTextView, View.ALPHA, 1));
            }
        }
        if (menu != null) {
            animators.add(ObjectAnimator.ofFloat(menu, View.ALPHA, 1));
        }
        if (actionBarColor == 0 || glassMode) {
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.needCheckSystemBarColors);
        } else if (ColorUtils.calculateLuminance(actionBarColor) < 0.7f) {
            AndroidUtilities.setLightStatusBar((Activity) getContext(), false);
        } else {
            AndroidUtilities.setLightStatusBar((Activity) getContext(), true);
        }
        if (actionModeAnimation != null) {
            actionModeAnimation.cancel();
        }
        actionModeAnimation = new AnimatorSet();
        actionModeAnimation.playTogether(animators);
        if (backgroundUpdateListener != null) {
            ValueAnimator alphaUpdate = ValueAnimator.ofFloat(0, 1);
            alphaUpdate.addUpdateListener(anm -> {
                if (backgroundUpdateListener != null) {
                    backgroundUpdateListener.run();
                }
            });
            actionModeAnimation.playTogether(alphaUpdate);
        }
        actionModeAnimation.setDuration(200);
        actionModeAnimation.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (actionModeAnimation != null && actionModeAnimation.equals(animation)) {
                    actionModeAnimation = null;
                    actionMode.setVisibility(INVISIBLE);
                    if (actionModeExtraView != null) {
                        actionModeExtraView.setVisibility(INVISIBLE);
                    }
                }
            }

            @Override
            public void onAnimationCancel(Animator animation) {
                if (actionModeAnimation != null && actionModeAnimation.equals(animation)) {
                    actionModeAnimation = null;
                }
            }
        });
        actionModeAnimation.start();
        if (!isSearchFieldVisible) {
            if (titleTextView[0] != null) {
                titleTextView[0].setVisibility(VISIBLE);
            }
            if (subtitleTextView != null && !TextUtils.isEmpty(subtitle)) {
                subtitleTextView.setVisibility(VISIBLE);
            }
        }
        if (menu != null) {
            menu.setVisibility(VISIBLE);
        }
        if (backButtonImageView != null) {
            Drawable drawable = backButtonImageView.getDrawable();
            if (drawable instanceof BackDrawable) {
                ((BackDrawable) drawable).setRotation(0, true);
            }
            backButtonImageView.setBackgroundDrawable(createBackSelector(itemsBackgroundColor));
        }
    }

    public void showActionModeTop() {
        if (occupyStatusBar && actionModeTop == null) {
            actionModeTop = new View(getContext());
            ThemeBind.backgroundColor(actionModeTop, Theme.key_actionBarActionModeDefaultTop, resourcesProvider);
            addView(actionModeTop);
            FrameLayout.LayoutParams layoutParams = (FrameLayout.LayoutParams) actionModeTop.getLayoutParams();
            layoutParams.height = getStatusBarInset();
            layoutParams.width = LayoutHelper.MATCH_PARENT;
            layoutParams.gravity = Gravity.TOP | Gravity.LEFT;
            actionModeTop.setLayoutParams(layoutParams);
        }
    }

    public void setActionModeTopColor(int color) {
        if (actionModeTop != null) {
            ThemeBind.clear(actionModeTop);
            actionModeTop.setBackgroundColor(color);
        }
    }

    public void setSearchTextColor(int color, boolean placeholder) {
        color = getAdaptiveForegroundColor(color, placeholder);
        if (menu != null) {
            menu.setSearchTextColor(color, placeholder);
        }
    }

    public void setSearchCursorColor(int color) {
        if (menu != null) {
            menu.setSearchCursorColor(color);
        }
    }

    public void setActionModeColor(int color) {
        if (actionMode != null) {
            ThemeBind.clear(actionMode);
            actionMode.setBackgroundColor(color);
        }
    }

    public void setActionModeOverrideColor(int color) {
        actionModeColor = color;
    }

    @Override
    public void setBackgroundColor(int color) {
        actionBarColor = color;
        if (!blurredBackground) {
            super.setBackgroundColor(actionBarColor);
        }
        if (backButtonImageView != null) {
            Drawable drawable = backButtonImageView.getDrawable();
            if (drawable instanceof MenuDrawable) {
                ((MenuDrawable) drawable).setBackColor(color);
            }
        }
    }

    public int getBackgroundColor() {
        return actionBarColor;
    }

    int getActionModeColorFor(View view) {
        return actionMode != null && actionMode == view ? actionModeColor : 0;
    }

    boolean isActionModeView(View view) {
        return actionMode != null && actionMode == view;
    }

    public boolean isActionModeShowed() {
        return actionMode != null && actionModeVisible;
    }

    public boolean isActionModeShowed(String tag) {
        return actionMode != null && actionModeVisible && ((actionModeTag == null && tag == null) || (actionModeTag != null && actionModeTag.equals(tag)));
    }

    Runnable backgroundUpdateListener;
    AnimatorSet searchVisibleAnimator;

    public void listenToBackgroundUpdate(Runnable invalidate) {
        backgroundUpdateListener = invalidate;
    }

    protected boolean onSearchChangedIgnoreTitles() {
        return false;
    }

    public void onSearchFieldVisibilityChanged(boolean visible) {
        isSearchFieldVisible = visible;
        checkMenuItemsWidth();
        updateBackPillWidth(true);
        if (searchVisibleAnimator != null) {
            searchVisibleAnimator.cancel();
        }
        searchVisibleAnimator = new AnimatorSet();
        final ArrayList<View> viewsToHide = new ArrayList<>();

        final boolean ignoreTitles = onSearchChangedIgnoreTitles();
        if (!ignoreTitles) {
            if (titleTextView[0] != null) {
                viewsToHide.add(titleTextView[0]);
            }

            if (subtitleTextView != null && !TextUtils.isEmpty(subtitle)) {
                viewsToHide.add(subtitleTextView);
                subtitleTextView.setVisibility(visible ? INVISIBLE : VISIBLE);
            }
        }

        ValueAnimator alphaUpdate = ValueAnimator.ofFloat(searchFieldVisibleAlpha, visible ? 1f : 0f);
        alphaUpdate.addUpdateListener(anm -> {
            searchFieldVisibleAlpha = (float) anm.getAnimatedValue();

            if (glassDrawable != null && glassModeIsForum) {
                final float r1 = dp(chatHeaderStyle ? chatHeaderRadius : 23);
                final float r2 = chatHeaderStyle ? r1 : lerp(dp(18.33f), dp(23), searchFieldVisibleAlpha);
                glassDrawable.setRadius(r2, r1, r1, r2);
                invalidate();
            }

            if (glassMode && menu != null) {
                menu.setTranslationX(-lerp((float) dp(10), dp(5), searchFieldVisibleAlpha));
            }
            if (backgroundUpdateListener != null) {
                backgroundUpdateListener.run();
            }
        });
        searchVisibleAnimator.playTogether(alphaUpdate);

        for (int i = 0; i < viewsToHide.size(); i++) {
            View view = viewsToHide.get(i);
            if (!visible) {
                view.setVisibility(View.VISIBLE);
                view.setAlpha(0);
                view.setScaleX(0.95f);
                view.setScaleY(0.95f);
            }
            searchVisibleAnimator.playTogether(ObjectAnimator.ofFloat(view, View.ALPHA, visible ? 0f : 1f));
            searchVisibleAnimator.playTogether(ObjectAnimator.ofFloat(view, View.SCALE_Y, visible ? 0.95f : 1f));
            searchVisibleAnimator.playTogether(ObjectAnimator.ofFloat(view, View.SCALE_X, visible ? 0.95f : 1f));
        }
        if (avatarSearchImageView != null) {
            avatarSearchImageView.setVisibility(View.VISIBLE);
            searchVisibleAnimator.playTogether(ObjectAnimator.ofFloat(avatarSearchImageView, View.ALPHA, visible ? 1f : 0f));
        }
        centerScale = true;
        requestLayout();
        searchVisibleAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                for (int i = 0; i < viewsToHide.size(); i++) {
                    View view = viewsToHide.get(i);
                    if (visible) {
                        view.setVisibility(View.INVISIBLE);
                        view.setAlpha(0);
                    } else {
                        view.setAlpha(1f);
                    }
                }

                if (visible && !ignoreTitles) {
                    if (titleTextView[0] != null) {
                        titleTextView[0].setVisibility(View.GONE);
                    }
                    if (titleTextView[1] != null) {
                        titleTextView[1].setVisibility(View.GONE);
                    }
                }

                if (avatarSearchImageView != null) {
                    if (!visible) {
                        avatarSearchImageView.setVisibility(View.GONE);
                    }
                }
            }
        });

        searchVisibleAnimator.setDuration(150).start();

        if (backButtonImageView != null) {
            Drawable drawable = backButtonImageView.getDrawable();
            if (drawable instanceof MenuDrawable) {
                MenuDrawable menuDrawable = (MenuDrawable) drawable;
                menuDrawable.setRotateToBack(true);
                menuDrawable.setRotation(visible ? 1 : 0, true);
            }
        }
    }

    public void setInterceptTouches(boolean value) {
        interceptTouches = value;
    }

    public void setInterceptTouchEventListener(View.OnTouchListener listener) {
        interceptTouchEventListener = listener;
    }

    public void setExtraHeight(int value) {
        extraHeight = value;
        if (actionMode != null) {
            FrameLayout.LayoutParams layoutParams = (FrameLayout.LayoutParams) actionMode.getLayoutParams();
            layoutParams.bottomMargin = extraHeight;
            actionMode.setLayoutParams(layoutParams);
        }
    }

    public int getExtraHeight() {
        return extraHeight;
    }

    public int getMeasuredHeightNoExtra() {
        return getMeasuredHeight() - extraHeight;
    }

    public void closeSearchField() {
        closeSearchField(true);
    }

    public void closeSearchField(boolean closeKeyboard) {
        if (!isSearchFieldVisible || menu == null) {
            return;
        }
        menu.closeSearchField(closeKeyboard);
    }

    public void openSearchField(String text, boolean animated) {
        if (menu == null || text == null) {
            return;
        }
        menu.openSearchField(!isSearchFieldVisible, !isSearchFieldVisible, text, animated);
    }

    public void openSearchField(boolean animated) {
        if (menu == null) {
            return;
        }
        menu.openSearchField(!isSearchFieldVisible, false, "", animated);
    }

    public void setSearchFilter(FiltersView.MediaFilterData filter) {
        if (menu != null) {
            menu.setFilter(filter);
        }
    }

    public void clearSearchFilters() {
        if (menu != null) {
            menu.clearSearchFilters();
        }
    }

    public void setSearchFieldText(String text) {
        menu.setSearchFieldText(text);
    }

    public void onSearchPressed() {
        menu.onSearchPressed();
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        if (backButtonImageView != null) {
            backButtonImageView.setEnabled(enabled);
        }
        if (menu != null) {
            menu.setEnabled(enabled);
        }
        if (actionMode != null) {
            actionMode.setEnabled(enabled);
        }
    }

    @Override
    public void requestLayout() {
        if (ignoreLayoutRequest) {
            return;
        }
        super.requestLayout();
    }

    @Override
    public void onViewAdded(View child) {
        super.onViewAdded(child);
    }

    private int additionalTextLeft;

    public void setAdditionalTextLeft(int x) {
        additionalTextLeft = x;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = MeasureSpec.getSize(heightMeasureSpec);
        int actionBarHeight = getCurrentActionBarHeight();
        int actionBarHeightSpec = MeasureSpec.makeMeasureSpec(actionBarHeight, MeasureSpec.EXACTLY);

        ignoreLayoutRequest = true;
        if (actionModeTop != null) {
            FrameLayout.LayoutParams layoutParams = (FrameLayout.LayoutParams) actionModeTop.getLayoutParams();
            layoutParams.height = getStatusBarInset();
        }
        if (actionMode != null) {
            actionMode.setPadding(0, occupyStatusBar ? getStatusBarInset() : 0, 0, 0);
        }
        ignoreLayoutRequest = false;

        setMeasuredDimension(width, actionBarHeight + (occupyStatusBar ? getStatusBarInset() : 0) + extraHeight);

        int textLeft;
        if (backButtonImageView != null && backButtonImageView.getVisibility() != GONE) {
            backButtonImageView.measure(MeasureSpec.makeMeasureSpec(dp(54), MeasureSpec.EXACTLY), actionBarHeightSpec);
            textLeft = dp(AndroidUtilities.isTablet() ? 80 : 72);

            if (countLayout != null && countLayout.getVisibility() != GONE) {
                countLayout.measure(MeasureSpec.makeMeasureSpec(dp(100), MeasureSpec.EXACTLY), actionBarHeightSpec);
                updateBackPillWidth(true);
            }
        } else {
            textLeft = dp(AndroidUtilities.isTablet() ? 26 : 18);
        }

        if (menu != null && menu.getVisibility() != GONE) {
            int menuWidth;
            boolean searchFieldIsVisible = menu.searchFieldVisible();
            if (searchFieldIsVisible && !this.isSearchFieldVisible) {
                menuWidth = MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST);
                menu.measure(menuWidth, actionBarHeightSpec);
                int itemsWidth = menu.getItemsMeasuredWidth(true);
                menuWidth = MeasureSpec.makeMeasureSpec(width - dp(menuOccupyBack ? 0 : AndroidUtilities.isTablet() ? 74 : 66) + menu.getItemsMeasuredWidth(true), MeasureSpec.EXACTLY);
                if (!isMenuOffsetSuppressed) {
                    menu.translateXItems(-itemsWidth);
                }
            } else if (isSearchFieldVisible) {
                menuWidth = MeasureSpec.makeMeasureSpec(width - dp(menuOccupyBack ? 0 : AndroidUtilities.isTablet() ? 74 : 66), MeasureSpec.EXACTLY);
                if (!isMenuOffsetSuppressed) {
                    menu.translateXItems(0);
                }
            } else {
                menuWidth = MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST);
                if (!isMenuOffsetSuppressed) {
                    menu.translateXItems(0);
                }
            }
            menu.measure(menuWidth, actionBarHeightSpec);

        }

        for (int i = 0; i < 2; i++) {
            if (titleTextView[0] != null && titleTextView[0].getVisibility() != GONE || subtitleTextView != null && subtitleTextView.getVisibility() != GONE) {
                int menuWidth = menu != null ? menu.getMeasuredWidth() : 0;
                int availableWidth;
                if (centerTitleAndGlass) {
                    int sideInset = Math.max(textLeft, menuWidth + dp(16) + titleRightMargin);
                    availableWidth = isTitleCentered() ? (width - dp(120)) : width - sideInset * 2;
                } else {
                    availableWidth = width - menuWidth - dp(16) - textLeft - titleRightMargin;
                }
                availableWidth = Math.max(availableWidth, 0);

                if (((fromBottom && i == 0) || (!fromBottom && i == 1)) && overlayTitleAnimation && titleAnimationRunning) {
                    titleTextView[i].setTextSize(glassMode ? 17 : !AndroidUtilities.isTablet() && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE ? 18 : 20);
                } else {
                    if (titleTextView[0] != null && titleTextView[0].getVisibility() != GONE && subtitleTextView != null && subtitleTextView.getVisibility() != GONE) {
                        if (titleTextView[i] != null) {
                            titleTextView[i].setTextSize(glassMode ? 17 : AndroidUtilities.isTablet() ? 20 : 18);
                        }
                        subtitleTextView.setTextSize(AndroidUtilities.isTablet() ? 16 : 14);
                        if (additionalSubtitleTextView != null) {
                            additionalSubtitleTextView.setTextSize(AndroidUtilities.isTablet() ? 16 : 14);
                        }
                    } else {
                        if (titleTextView[i] != null && titleTextView[i].getVisibility() != GONE) {
                            titleTextView[i].setTextSize(glassMode ? 17 : !AndroidUtilities.isTablet() && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE ? 18 : 20);
                        }
                        if (subtitleTextView != null && subtitleTextView.getVisibility() != GONE) {
                            subtitleTextView.setTextSize(!AndroidUtilities.isTablet() && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE ? 14 : 16);
                        }
                        if (additionalSubtitleTextView != null) {
                            additionalSubtitleTextView.setTextSize(!AndroidUtilities.isTablet() && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE ? 14 : 16);
                        }
                    }
                }

                if (titleTextView[i] != null && titleTextView[i].getVisibility() != GONE) {
                    titleTextView[i].measure(MeasureSpec.makeMeasureSpec(availableWidth, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(dp(24) + titleTextView[i].getPaddingTop() + titleTextView[i].getPaddingBottom(), MeasureSpec.AT_MOST));
                    if (centerScale) {
                        CharSequence text = titleTextView[i].getText();
                        titleTextView[i].setPivotX(titleTextView[i].getTextPaint().measureText(text, 0, text.length()) / 2f);
                        titleTextView[i].setPivotY((dp(24) >> 1));
                    } else {
                        titleTextView[i].setPivotX(0);
                        titleTextView[i].setPivotY(0);
                    }
                }
                if (subtitleTextView != null && subtitleTextView.getVisibility() != GONE) {
                    subtitleTextView.measure(MeasureSpec.makeMeasureSpec(availableWidth, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(dp(20), MeasureSpec.AT_MOST));
                }
                if (additionalSubTitleOverlayContainer != null) {
                    additionalSubTitleOverlayContainer.measure(MeasureSpec.makeMeasureSpec(availableWidth, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(height, MeasureSpec.AT_MOST));
                }
                if (additionalSubtitleTextView != null && additionalSubtitleTextView.getVisibility() != GONE) {
                    additionalSubtitleTextView.measure(MeasureSpec.makeMeasureSpec(availableWidth, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(dp(20), MeasureSpec.AT_MOST));
                }
            }
        }

        if (avatarSearchImageView != null) {
            avatarSearchImageView.measure(
                    MeasureSpec.makeMeasureSpec(dp(42), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(dp(42), MeasureSpec.EXACTLY)
            );
        }

        int childCount = getChildCount();
        for (int i = 0; i < childCount; i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE || child == titleTextView[0] || child == titleTextView[1] || child == additionalSubTitleOverlayContainer || child == subtitleTextView || child == menu || child == backButtonImageView || countLayout != null && child == countLayout || child == additionalSubtitleTextView || child == avatarSearchImageView) {
                continue;
            }
            measureChildWithMargins(child, widthMeasureSpec, 0, MeasureSpec.makeMeasureSpec(getMeasuredHeight(), MeasureSpec.EXACTLY), 0);
        }
    }

    public void setMenuOffsetSuppressed(boolean menuOffsetSuppressed) {
        isMenuOffsetSuppressed = menuOffsetSuppressed;
    }

    int prevWidth;

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int additionalTop = occupyStatusBar ? getStatusBarInset() : 0;
        if (prevWidth != getMeasuredWidth() || (getMeasuredWidth() > 0 && isAdaptiveWidthSupported() && animatorAdaptiveWidth.getToFactor() <= 0)) {
            prevWidth = getMeasuredWidth();
            checkAvatarContainerWidth(animatorAvatarContainerWidth.isAnimating() || animatorAdaptiveWidth.isAnimating());
        }

        int textLeft;
        if (backButtonImageView != null && backButtonImageView.getVisibility() != GONE) {
            backButtonImageView.layout(0, additionalTop, backButtonImageView.getMeasuredWidth(), additionalTop + backButtonImageView.getMeasuredHeight());
            textLeft = glassMode ? dp(76) : dp(AndroidUtilities.isTablet() ? 80 : 72);

            if (countLayout != null) {
                if (iOSUnreadBadgeAvailable()) {
                    int cw = countLayout.getMeasuredWidth();
                    int ch = countLayout.getMeasuredHeight();
                    int cl = dp(BACK_COUNTER_LEFT_OFFSET_DP);
                    int ct = additionalTop + (backButtonImageView.getMeasuredHeight() - ch) / 2;
                    countLayout.layout(cl, ct, cl + cw, ct + ch);
                } else {
                    countLayout.layout(dp(30), additionalTop - dp(15), countLayout.getMeasuredWidth(), additionalTop + countLayout.getMeasuredHeight());
                }
            }
        } else {
            textLeft = glassMode ? dp(24) : dp(AndroidUtilities.isTablet() ? 26 : 18);
        }
        textLeft += additionalTextLeft;

        if (menu != null && menu.getVisibility() != GONE) {
            int menuLeft = menu.searchFieldVisible() ? dp(menuOccupyBack ? 0 : AndroidUtilities.isTablet() ? 74 : 66) : (getMeasuredWidth()) - menu.getMeasuredWidth();
            menu.layout(menuLeft, additionalTop, menuLeft + menu.getMeasuredWidth(), additionalTop + menu.getMeasuredHeight());
        }

        for (int i = 0; i < 2; i++) {
            if (titleTextView[i] != null && titleTextView[i].getVisibility() != GONE) {
                int textTop;
                if (((fromBottom && i == 0) || (!fromBottom && i == 1)) && overlayTitleAnimation && titleAnimationRunning) {
                    textTop = (getCurrentActionBarHeight() - titleTextView[i].getTextHeight()) / 2;
                } else {
                    if ((subtitleTextView != null && subtitleTextView.getVisibility() != GONE)) {
                        textTop = (getCurrentActionBarHeight() / 2 - titleTextView[i].getTextHeight()) / 2 + dp(2) + dp(!AndroidUtilities.isTablet() && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE ? 2 : 3);
                    } else {
                        textTop = (getCurrentActionBarHeight() - titleTextView[i].getTextHeight()) / 2;
                    }
                }
                int titleLeft = (centerTitleAndGlass || isTitleCentered()) ? (getMeasuredWidth() - titleTextView[i].getMeasuredWidth()) / 2 : textLeft;
                titleTextView[i].layout(titleLeft, additionalTop + textTop - titleTextView[i].getPaddingTop(), titleLeft + titleTextView[i].getMeasuredWidth(), additionalTop + textTop + titleTextView[i].getTextHeight() - titleTextView[i].getPaddingTop() + titleTextView[i].getPaddingBottom());
            }
        }
        if (additionalSubTitleOverlayContainer != null) {
            int textTop = getCurrentActionBarHeight() / 2 + (getCurrentActionBarHeight() / 2 - additionalSubTitleOverlayContainer.getMeasuredHeight()) / 2 - dp(2);
            if (isTitleCentered()) {
                additionalSubTitleOverlayContainer.layout(getMeasuredWidth() / 2 - additionalSubTitleOverlayContainer.getMeasuredWidth() / 2, additionalTop + textTop, getMeasuredWidth() / 2 + additionalSubTitleOverlayContainer.getMeasuredWidth() / 2, additionalTop + textTop + additionalSubTitleOverlayContainer.getMeasuredHeight());
            } else {
                additionalSubTitleOverlayContainer.layout(textLeft, additionalTop + textTop, textLeft + additionalSubTitleOverlayContainer.getMeasuredWidth(), additionalTop + textTop + additionalSubTitleOverlayContainer.getMeasuredHeight());
            }
        }
        if (subtitleTextView != null && subtitleTextView.getVisibility() != GONE) {
            int textTop = getCurrentActionBarHeight() / 2 + (getCurrentActionBarHeight() / 2 - subtitleTextView.getTextHeight()) / 2 - dp(2);
            int titleLeft = (centerTitleAndGlass || isTitleCentered()) ? (getMeasuredWidth() - subtitleTextView.getMeasuredWidth()) / 2 : textLeft;
            subtitleTextView.layout(titleLeft, additionalTop + textTop, titleLeft + subtitleTextView.getMeasuredWidth(), additionalTop + textTop + subtitleTextView.getTextHeight());
        }

        if (additionalSubtitleTextView != null && additionalSubtitleTextView.getVisibility() != GONE) {
            int textTop = getCurrentActionBarHeight() / 2 + (getCurrentActionBarHeight() / 2 - additionalSubtitleTextView.getTextHeight()) / 2 - dp(!AndroidUtilities.isTablet() && getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE ? 1 : 1);
            if (isTitleCentered()) {
                additionalSubtitleTextView.layout(getMeasuredWidth() / 2 - additionalSubtitleTextView.getMeasuredWidth() / 2, additionalTop + textTop, getMeasuredWidth() / 2 + additionalSubtitleTextView.getMeasuredWidth() / 2, additionalTop + textTop + additionalSubtitleTextView.getTextHeight());
            } else {
                additionalSubtitleTextView.layout(textLeft, additionalTop + textTop, textLeft + additionalSubtitleTextView.getMeasuredWidth(), additionalTop + textTop + additionalSubtitleTextView.getTextHeight());
            }
        }

        if (avatarSearchImageView != null) {
            avatarSearchImageView.layout(
                    dp(56 + 8),
                    additionalTop + (getCurrentActionBarHeight() - avatarSearchImageView.getMeasuredHeight()) / 2,
                    dp(56 + 8) + avatarSearchImageView.getMeasuredWidth(),
                    additionalTop + (getCurrentActionBarHeight() + avatarSearchImageView.getMeasuredHeight()) / 2
            );
        }

        int childCount = getChildCount();
        for (int i = 0; i < childCount; i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE || child == titleTextView[0] || child == titleTextView[1] || child == additionalSubTitleOverlayContainer || child == subtitleTextView || child == menu || child == backButtonImageView || countLayout != null && child == countLayout || child == additionalSubtitleTextView || child == avatarSearchImageView) {
                continue;
            }

            LayoutParams lp = (LayoutParams) child.getLayoutParams();

            int width = child.getMeasuredWidth();
            int height = child.getMeasuredHeight();
            int childLeft;
            int childTop;

            int gravity = lp.gravity;
            if (gravity == -1) {
                gravity = Gravity.TOP | Gravity.LEFT;
            }

            final int absoluteGravity = gravity & Gravity.HORIZONTAL_GRAVITY_MASK;
            final int verticalGravity = gravity & Gravity.VERTICAL_GRAVITY_MASK;

            switch (absoluteGravity & Gravity.HORIZONTAL_GRAVITY_MASK) {
                case Gravity.CENTER_HORIZONTAL:
                    childLeft = (getMeasuredWidth() - width) / 2 + lp.leftMargin - lp.rightMargin;
                    break;
                case Gravity.RIGHT:
                    childLeft = getMeasuredWidth() - width - lp.rightMargin;
                    break;
                case Gravity.LEFT:
                default:
                    childLeft = lp.leftMargin;
            }

            switch (verticalGravity) {
                case Gravity.CENTER_VERTICAL:
                    childTop = (bottom - top - height) / 2 + lp.topMargin - lp.bottomMargin;
                    break;
                case Gravity.BOTTOM:
                    childTop = (bottom - top) - height - lp.bottomMargin;
                    break;
                default:
                    childTop = lp.topMargin;
            }
            child.layout(childLeft, childTop, childLeft + width, childTop + height);
        }
    }

    public void onMenuButtonPressed() {
        if (isActionModeShowed()) {
            return;
        }
        if (menu != null) {
            menu.onMenuButtonPressed();
        }
    }

    public void onResume() {
        resumed = true;
        updateAttachState();
    }

    protected void onPause() {
        resumed = false;
        updateAttachState();
        if (menu != null) {
            menu.hideAllPopupMenus();
        }
    }

    public void setAllowOverlayTitle(boolean value) {
        allowOverlayTitle = value;
    }

    public void setTitleActionRunnable(Runnable action) {
        lastRunnable = titleActionRunnable = action;
    }

    boolean overlayTitleAnimationInProgress;

    public void setTitleOverlayText(String title, int titleId, boolean gilroy, Runnable action) {
        if (!allowOverlayTitle || parentFragment.parentLayout == null) {
            return;
        }
        overlayTitleToSet[0] = title;
        overlayTitleToSet[1] = titleId;
        overlayTitleToSet[2] = action;
        if (overlayTitleAnimationInProgress) {
            return;
        }
        if (lastOverlayTitle == null && title == null || (lastOverlayTitle != null && lastOverlayTitle.equals(title))) {
            return;
        }
        lastOverlayTitle = title;

        if (additionalSubTitleOverlayContainer != null) {
            final CharSequence textToSet;
            if (titleId == R.string.ConnectingToProxyWithDots) {
                textToSet = AndroidUtilities.replaceArrows(getString(R.string.TitleSetupProxy), true, dp(8f / 3f), dp(2));
            } else {
                textToSet = null;
            }
            additionalSubTitleOverlayContainer.setText(textToSet, true);
        }

        CharSequence textToSet = title != null ? LocaleController.getString(title, titleId) : lastTitle;
        Drawable rightDrawableToSet = title != null ? null : lastRightDrawable;
        boolean ellipsize = false;
        if (title != null) {
            int index = TextUtils.indexOf(textToSet, "...");
            if (index >= 0) {
                SpannableString spannableString = SpannableString.valueOf(textToSet);
                ellipsizeSpanAnimator.wrap(spannableString, index);
                textToSet = spannableString;
                ellipsize = true;
            }
        }
        titleOverlayShown = title != null;
        final float targetAlpha = adaptiveBackgroundHideTitle ? 1.0f - onTopAnimated : 1.0f;
        if ((textToSet != null && titleTextView[0] == null) || getMeasuredWidth() == 0 || !isAttachedToWindow() || (titleTextView[0] != null && titleTextView[0].getVisibility() != View.VISIBLE)) {
            if (titleTextView[0] != null) {
                titleTextView[0].animate().setListener(null).cancel();
            }
            if (titleTextView[1] != null) {
                titleTextView[1].animate().setListener(null).cancel();
                if (titleTextView[1].getParent() instanceof ViewGroup) {
                    ((ViewGroup) titleTextView[1].getParent()).removeView(titleTextView[1]);
                }
                ellipsizeSpanAnimator.removeView(titleTextView[1]);
                titleTextView[1] = null;
            }
            overlayTitleAnimationInProgress = false;
            titleAnimationRunning = false;
            createTitleTextView(0, gilroy);
            if (supportsHolidayImage) {
                titleTextView[0].invalidate();
                invalidate();
            }
            titleTextView[0].setAlpha(targetAlpha);
            titleTextView[0].setTranslationX(0);
            titleTextView[0].setTranslationY(0);
            titleTextView[0].setScaleX(1f);
            titleTextView[0].setScaleY(1f);
            titleTextView[0].setVisibility(textToSet != null && !isSearchFieldVisible ? VISIBLE : INVISIBLE);
            titleTextView[0].setText(textToSet);
            titleTextView[0].setDrawablePadding(dp(4));
            titleTextView[0].setRightDrawable(rightDrawableToSet);
            titleTextView[0].setRightDrawableOnClick(rightDrawableOnClickListener);
            if (rightDrawableToSet instanceof AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) {
                ((AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) rightDrawableToSet).setParentView(titleTextView[0]);
            }
            if (ellipsize) {
                ellipsizeSpanAnimator.addView(titleTextView[0]);
            } else {
                ellipsizeSpanAnimator.removeView(titleTextView[0]);
            }
        } else if (titleTextView[0] != null) {
            titleTextView[0].animate().setListener(null).cancel();
            if (titleTextView[1] != null) {
                titleTextView[1].animate().setListener(null).cancel();
            }
            if (titleTextView[1] == null) {
                createTitleTextView(1, gilroy);
            }
            titleTextView[1].setText(textToSet);
            titleTextView[1].setDrawablePadding(dp(4));
            titleTextView[1].setRightDrawable(rightDrawableToSet);
            titleTextView[1].setRightDrawableOnClick(rightDrawableOnClickListener);
            if (rightDrawableToSet instanceof AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) {
                ((AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) rightDrawableToSet).setParentView(titleTextView[1]);
            }
            if (ellipsize) {
                ellipsizeSpanAnimator.addView(titleTextView[1]);
            } else {
                ellipsizeSpanAnimator.removeView(titleTextView[1]);
            }
            overlayTitleAnimationInProgress = true;
            titleAnimationRunning = false;

            SimpleTextView tmp = titleTextView[1];
            titleTextView[1] = titleTextView[0];
            titleTextView[0] = tmp;
            final SimpleTextView incoming = titleTextView[0];
            final SimpleTextView outgoing = titleTextView[1];

            incoming.setVisibility(textToSet != null && !isSearchFieldVisible ? VISIBLE : INVISIBLE);
            incoming.setScaleX(1f);
            incoming.setScaleY(1f);
            incoming.setTranslationX(0);
            incoming.setAlpha(0);
            incoming.setTranslationY(-dp(20));
            incoming.animate()
                    .setListener(null)
                    .alpha(targetAlpha)
                    .translationY(0)
                    .setDuration(220).start();
            ViewPropertyAnimator animator = outgoing.animate()
                    .alpha(0);
            if (subtitleTextView == null) {
                animator.translationY(dp(20));
            } else {
                animator.scaleY(0.7f).scaleX(0.7f);
            }
            requestLayout();
            centerScale = true;
            animator.setDuration(220).setListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (outgoing.getParent() instanceof ViewGroup) {
                        ((ViewGroup) outgoing.getParent()).removeView(outgoing);
                    }
                    ellipsizeSpanAnimator.removeView(outgoing);
                    if (titleTextView[1] != outgoing) {
                        return;
                    }
                    titleTextView[1] = null;
                    overlayTitleAnimationInProgress = false;
                    if (titleTextView[0] == incoming) {
                        incoming.setAlpha(adaptiveBackgroundHideTitle ? 1.0f - onTopAnimated : 1.0f);
                        incoming.setTranslationY(0);
                    }
                    setTitleOverlayText((String) overlayTitleToSet[0], (int) overlayTitleToSet[1], gilroy, (Runnable) overlayTitleToSet[2]);
                }
            }).start();
        }
        titleActionRunnable = action != null ? action : lastRunnable;
    }

    public boolean isSearchFieldVisible() {
        return isSearchFieldVisible;
    }


    private int statusBarInsetOverride = -1;

    public void setStatusBarInsetOverride(int inset) {
        if (statusBarInsetOverride != inset) {
            statusBarInsetOverride = inset;
            if (actionMode != null) {
                actionMode.setPadding(0, occupyStatusBar ? getStatusBarInset() : 0, 0, 0);
            }
            requestLayout();
        }
    }

    protected int getStatusBarInset() {
        return statusBarInsetOverride >= 0 ? statusBarInsetOverride : AndroidUtilities.statusBarHeight;
    }

    public void setOccupyStatusBar(boolean value) {
        occupyStatusBar = value;
        if (actionMode != null) {
            actionMode.setPadding(0, occupyStatusBar ? getStatusBarInset() : 0, 0, 0);
        }
    }

    public boolean getOccupyStatusBar() {
        return occupyStatusBar;
    }

    public void setItemsBackgroundColor(int color, boolean isActionMode) {
        if (isActionMode) {
            itemsActionModeBackgroundColor = color;
            if (actionModeVisible) {
                if (backButtonImageView != null) {
                    backButtonImageView.setBackgroundDrawable(createBackSelector(itemsActionModeBackgroundColor));
                }
            }
            if (actionMode != null) {
                actionMode.updateItemsBackgroundColor();
            }
        } else {
            itemsBackgroundColor = color;
            if (backButtonImageView != null) {
                backButtonImageView.setBackgroundDrawable(createBackSelector(itemsBackgroundColor));
            }
            if (menu != null) {
                menu.updateItemsBackgroundColor();
            }
        }
    }

    public void setItemsColor(int color, boolean isActionMode) {
        if (!isActionMode) {
            color = getAdaptiveForegroundColor(color, false);
        }
        if (isActionMode) {
            itemsActionModeColor = color;
            if (actionMode != null) {
                actionMode.updateItemsColor();
            }
            if (backButtonImageView != null) {
                Drawable drawable = backButtonImageView.getDrawable();
                if (drawable instanceof BackDrawable) {
                    ((BackDrawable) drawable).setRotatedColor(color);
                } else if (drawable instanceof BitmapDrawable || drawable instanceof VectorDrawable) {
                    backButtonImageView.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
                }
            }
        } else {
            itemsColor = color;
            if (backButtonImageView != null) {
                if (itemsColor != 0) {
                    Drawable drawable = backButtonImageView.getDrawable();
                    if (drawable instanceof BackDrawable) {
                        ((BackDrawable) drawable).setColor(color);
                    } else if (drawable instanceof MenuDrawable) {
                        ((MenuDrawable) drawable).setIconColor(color);
                    } else if (drawable instanceof BitmapDrawable || drawable instanceof VectorDrawable) {
                        backButtonImageView.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
                    }
                }
            }
            if (menu != null) {
                menu.updateItemsColor();
            }
        }

        if (backButtonImageView != null && mAlwaysApplyColorFilterToBackButton) {
            backButtonImageView.setColorFilter(new PorterDuffColorFilter(itemsColor, PorterDuff.Mode.SRC_IN));
        }
    }

    public void setCastShadows(boolean value) {
        if (castShadows != value && getParent() instanceof View) {
            ((View) getParent()).invalidate();
            invalidate();
        }
        castShadows = value;
    }

    public void setShadowAlpha(int alpha) {
        if (this.shadowAlpha == alpha) return;
        if (getParent() instanceof View) {
            ((View) getParent()).invalidate();
            invalidate();
        }
        this.shadowAlpha = alpha;
    }

    public int getShadowAlpha() {
        return shadowAlpha;
    }

    public boolean getCastShadows() {
        return castShadows;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (getHeaderCollapse() > 0.5f || collapsedTap) {
            final int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                collapsedTap = ev.getY() >= getHeight() - getCurrentActionBarHeight();
                return collapsedTap;
            }
            if (collapsedTap) {
                if (action == MotionEvent.ACTION_UP) {
                    setHeaderCollapsed(false, true);
                }
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    collapsedTap = false;
                }
                return true;
            }
            return false;
        }
        if (chatAvatarContainer != null && glassMode) {
            if (ev.getAction() == MotionEvent.ACTION_DOWN) {
                final int x = (int) ev.getX();
                final int y = (int) ev.getY();
                View child = findChildUnder(this, x, y, chatAvatarContainer);
                if (child == null) {
                    child = findChildUnder(this, x, y, null);
                }

                boolean contains = false;
                contains |= glassDrawable != null && glassDrawable.getBounds().contains(x, y);
                if (child != null && child != chatAvatarContainer) {
                    contains |= glassDrawableBack != null && glassDrawableBack.getBounds().contains(x, y);
                    contains |= glassDrawableMenu != null && glassDrawableMenu.getBounds().contains(x, y);
                }

                if (!contains) {
                    return false;
                }
            }
        }

        final boolean handled = super.dispatchTouchEvent(ev);
        trackGlassPress(ev, handled);
        return handled;
    }

    public static View findChildUnder(ViewGroup parent, float x, float y, View exclude) {
        for (int i = parent.getChildCount() - 1; i >= 0; i--) {
            View child = parent.getChildAt(i);

            if (child.getVisibility() != View.VISIBLE || child == exclude) continue;

            if (x >= child.getX() && x <= (child.getX() + child.getWidth())
                    && y >= child.getTop() && y <= child.getBottom()) {
                return child;
            }
        }
        return null;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (forceSkipTouches) {
            return false;
        }
        return super.onTouchEvent(event) || interceptTouches;
    }

    public static int getCurrentActionBarHeight() {
        if (AndroidUtilities.isTablet()) {
            return dp(46 + 6 * 2);
        } else if (AndroidUtilities.displaySize.x > AndroidUtilities.displaySize.y) {
            return dp(48);
        } else {
            return dp(56);
        }
    }

    public void setTitleAnimated(CharSequence title, boolean fromBottom, long duration) {
        setTitleAnimated(title, fromBottom, duration, null);
    }

    public void setTitleAnimated(CharSequence title, boolean fromBottom, long duration, Interpolator interpolator) {
        if (titleTextView[0] == null || title == null) {
            setTitle(title);
            return;
        }
        boolean crossfade = overlayTitleAnimation && !TextUtils.isEmpty(subtitle);
        if (crossfade) {
            if (subtitleTextView.getVisibility() != View.VISIBLE) {
                subtitleTextView.setVisibility(View.VISIBLE);
                subtitleTextView.setAlpha(0);
            }
            subtitleTextView.animate().alpha(fromBottom ? 0 : 1f).setDuration(220).start();
        }
        if (titleTextView[1] != null) {
            titleTextView[1].animate().setListener(null).cancel();
            if (titleTextView[1].getParent() != null) {
                ViewGroup viewGroup = (ViewGroup) titleTextView[1].getParent();
                viewGroup.removeView(titleTextView[1]);
            }
            ellipsizeSpanAnimator.removeView(titleTextView[1]);
            titleTextView[1] = null;
        }
        overlayTitleAnimationInProgress = false;
        titleTextView[0].animate().setListener(null).cancel();
        titleTextView[1] = titleTextView[0];
        final SimpleTextView outgoingTitle = titleTextView[1];
        titleTextView[0] = null;
        setTitle(title);
        this.fromBottom = fromBottom;
        final float targetAlpha = adaptiveBackgroundHideTitle ? 1.0f - onTopAnimated : 1.0f;
        titleTextView[0].setAlpha(0);
        if (!crossfade) {
            titleTextView[0].setTranslationY(fromBottom ? dp(20) : -dp(20));
        }
        ViewPropertyAnimator a1 = titleTextView[0].animate().setListener(null).alpha(targetAlpha).translationY(0).setDuration(duration);
        if (interpolator != null) {
            a1.setInterpolator(interpolator);
        }
        a1.start();

        titleAnimationRunning = true;
        ViewPropertyAnimator a = outgoingTitle.animate().alpha(0);
        if (!crossfade) {
            a.translationY(fromBottom ? -dp(20) : dp(20));
        }
        if (interpolator != null) {
            a.setInterpolator(interpolator);
        }
        a.setDuration(duration).setListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (outgoingTitle.getParent() != null) {
                    ViewGroup viewGroup = (ViewGroup) outgoingTitle.getParent();
                    viewGroup.removeView(outgoingTitle);
                }
                if (titleTextView[1] != outgoingTitle) {
                    return;
                }
                titleTextView[1] = null;
                titleAnimationRunning = false;

                if (crossfade && fromBottom) {
                    subtitleTextView.setVisibility(View.GONE);
                }

                requestLayout();
            }
        }).start();
        requestLayout();
    }

    public void setTitleAnimatedX(CharSequence title, Drawable rightDrawable, boolean forward, long duration, boolean gilroy) {
        if (titleTextView[0] == null || title == null) {
            setTitle(title, rightDrawable, gilroy);
            return;
        }
        if (titleTextView[1] != null) {
            titleTextView[1].animate().setListener(null).cancel();
            if (titleTextView[1].getParent() != null) {
                ViewGroup viewGroup = (ViewGroup) titleTextView[1].getParent();
                viewGroup.removeView(titleTextView[1]);
            }
            titleTextView[1] = null;
        }
        overlayTitleAnimationInProgress = false;
        titleTextView[0].animate().setListener(null).cancel();
        final float targetAlpha = adaptiveBackgroundHideTitle ? 1.0f - onTopAnimated : 1.0f;
        titleTextView[0].setAlpha(targetAlpha);
        titleTextView[0].setTranslationX(0);
        titleTextView[0].setTranslationY(0);
        titleTextView[0].setScaleX(1f);
        titleTextView[0].setScaleY(1f);
        titleTextView[1] = titleTextView[0];
        final SimpleTextView outgoingTitle = titleTextView[1];
        titleTextView[0] = null;
        setTitle(title, rightDrawable, gilroy);
        titleTextView[0].setAlpha(0);
        titleTextView[0].setTranslationX(forward ? AndroidUtilities.dp(20) : -AndroidUtilities.dp(20));
        titleTextView[0].animate().setListener(null).alpha(targetAlpha).translationX(0).setDuration(duration).start();

        titleAnimationRunning = true;
        ViewPropertyAnimator a = titleTextView[1].animate().alpha(0);
        a.translationX(forward ? -AndroidUtilities.dp(20) : AndroidUtilities.dp(20));
        a.setDuration(duration).setListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (outgoingTitle.getParent() != null) {
                    ViewGroup viewGroup = (ViewGroup) outgoingTitle.getParent();
                    viewGroup.removeView(outgoingTitle);
                }
                if (titleTextView[1] != outgoingTitle) {
                    return;
                }
                titleTextView[1] = null;
                titleAnimationRunning = false;

                requestLayout();
            }
        }).start();
        requestLayout();
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        updateAttachState();
        if (chatHeaderStyle && chatHeaderRadius != FinegramChatsConfig.INSTANCE.getChatHeaderRadius()) {
            applyChatHeaderRadius(FinegramChatsConfig.INSTANCE.getChatHeaderRadius());
        }
        if (actionModeVisible) {
            final int color = actionModeColor == 0 ? actionBarColor : actionModeColor;
            if (color == 0 || glassMode) {
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.needCheckSystemBarColors);
            } else if (ColorUtils.calculateLuminance(color) < 0.7f) {
                AndroidUtilities.setLightStatusBar((Activity) getContext(), false);
            } else {
                AndroidUtilities.setLightStatusBar((Activity) getContext(), true);
            }
        }
        if (lastRightDrawable instanceof AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) {
            ((AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) lastRightDrawable).setParentView(titleTextView[0]);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        attached = false;
        updateAttachState();
        if (actionModeVisible) {
            if (actionBarColor == 0 || actionModeColor == 0 || glassMode) {
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.needCheckSystemBarColors);
            } else {
                if (ColorUtils.calculateLuminance(actionBarColor) < 0.7f) {
                    AndroidUtilities.setLightStatusBar((Activity) getContext(), false);
                } else {
                    AndroidUtilities.setLightStatusBar((Activity) getContext(), true);
                }
            }
        }
        if (lastRightDrawable instanceof AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) {
            ((AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) lastRightDrawable).setParentView(null);
        }
        if (titleTextView[1] != null) {
            titleTextView[1].animate().setListener(null).cancel();
            if (titleTextView[1].getParent() instanceof ViewGroup) {
                ((ViewGroup) titleTextView[1].getParent()).removeView(titleTextView[1]);
            }
            ellipsizeSpanAnimator.removeView(titleTextView[1]);
            titleTextView[1] = null;
        }
        if (titleTextView[0] != null) {
            titleTextView[0].animate().setListener(null).cancel();
            titleTextView[0].setAlpha(adaptiveBackgroundHideTitle ? 1.0f - onTopAnimated : 1.0f);
            titleTextView[0].setTranslationX(0);
            titleTextView[0].setTranslationY(0);
            titleTextView[0].setScaleX(1f);
            titleTextView[0].setScaleY(1f);
        }
        overlayTitleAnimationInProgress = false;
        titleAnimationRunning = false;
    }

    private void updateAttachState() {
        boolean attachState = attached && resumed;
        if (this.attachState != attachState) {
            this.attachState = attachState;
            if (attachState) {
                ellipsizeSpanAnimator.onAttachedToWindow();
            } else {
                ellipsizeSpanAnimator.onDetachedFromWindow();
            }
        }
    }

    public ActionBarMenu getActionMode() {
        return actionMode;
    }

    public void setOverlayTitleAnimation(boolean ovelayTitleAnimation) {
        this.overlayTitleAnimation = ovelayTitleAnimation;
    }

    public void beginDelayedTransition() {
        if (!LocaleController.isRTL) {
            TransitionSet transitionSet = new TransitionSet();
            transitionSet.setOrdering(TransitionSet.ORDERING_TOGETHER);
            transitionSet.addTransition(new Fade());
            transitionSet.addTransition(new ChangeBounds() {

                public void captureStartValues(TransitionValues transitionValues) {
                    super.captureStartValues(transitionValues);
                    if (transitionValues.view instanceof SimpleTextView) {
                        float textSize = ((SimpleTextView) transitionValues.view).getTextPaint().getTextSize();
                        transitionValues.values.put("text_size", textSize);
                    }
                }

                public void captureEndValues(TransitionValues transitionValues) {
                    super.captureEndValues(transitionValues);
                    if (transitionValues.view instanceof SimpleTextView) {
                        float textSize= ((SimpleTextView) transitionValues.view).getTextPaint().getTextSize();
                        transitionValues.values.put("text_size", textSize);
                    }
                }

                @Override
                public Animator createAnimator(ViewGroup sceneRoot, TransitionValues startValues, TransitionValues endValues) {
                    if (startValues != null && startValues.view instanceof SimpleTextView) {
                        AnimatorSet animatorSet = new AnimatorSet();
                        if (startValues != null && endValues != null) {
                            Animator animator = super.createAnimator(sceneRoot, startValues, endValues);
                            float s = (float) startValues.values.get("text_size") / (float) endValues.values.get("text_size");
                            startValues.view.setScaleX(s);
                            startValues.view.setScaleY(s);
                            if (animator != null) {
                                animatorSet.playTogether(animator);
                            }
                        }
                        animatorSet.playTogether(ObjectAnimator.ofFloat(startValues.view, SCALE_X, 1f));
                        animatorSet.playTogether(ObjectAnimator.ofFloat(startValues.view, SCALE_Y, 1f));
                        animatorSet.addListener(new AnimatorListenerAdapter() {

                            @Override
                            public void onAnimationStart(Animator animation) {
                                super.onAnimationStart(animation);
                                startValues.view.setLayerType(LAYER_TYPE_HARDWARE, null);
                            }

                            @Override
                            public void onAnimationEnd(Animator animation) {
                                super.onAnimationEnd(animation);
                                startValues.view.setLayerType(LAYER_TYPE_NONE, null);
                            }
                        });
                        return animatorSet;
                    } else {
                        return super.createAnimator(sceneRoot, startValues, endValues);
                    }
                }
            });
            centerScale = false;
            transitionSet.setDuration(220);
            transitionSet.setInterpolator(CubicBezierInterpolator.DEFAULT);
            TransitionManager.beginDelayedTransition(this, transitionSet);
        }
    }

    private int getThemedColor(int key) {
        return Theme.getColor(key, resourcesProvider);
    }

    public void setDrawBlurBackground(BlurredBackgroundDrawer drawer) {
        blurredBackground = true;
        blurredBackgroundDrawer = drawer;
        setBackground(null);
    }

    private boolean doNotDrawChild;


    public boolean getCenterGlassRect(Rect out) {
        if (glassDrawable == null || glassOnlyBack || !drawGlassTitle) {
            return false;
        }
        glassDrawable.getBoundsWithPaddingInset(out);
        return out.width() > 0 && out.height() > 0;
    }

    public void setSkipDrawChild(boolean skip) {
        if (doNotDrawChild != skip) {
            doNotDrawChild = skip;
            invalidate();
        }
    }

    private float searchFactor;

    public void setSearchFactor(float factor) {
        if (searchFactor != factor) {
            searchFactor = factor;
            if (factor == 0f) {
                checkAvatarContainerWidth(false);
            }
            invalidate();
        }
    }

    public void checkAvatarContainerWidth(boolean animated) {
        final int barWidth = getWidth() > 0 ? getWidth() : getMeasuredWidth();
        if (barWidth <= 0) {
            return;
        }
        if (chatAvatarContainer != null) {
            final boolean hasAvatar = chatAvatarContainer.hasVisibleAvatar();
            int visualWidth = chatAvatarContainer.getVisualWidth();
            if (hasAvatar) {

            }

            final int width = Math.min(barWidth - dp(6 + 46 + 6 + 6 + 46 + 6), visualWidth);
            if (animated) {
                if (animatorAvatarContainerWidth.getToFactor() != width) {
                    animatorAvatarContainerWidth.animateTo(width);
                }
            } else {
                animatorAvatarContainerWidth.forceFactor(width);
            }
            animatorAvatarContainerHasAvatar.setValue(hasAvatar, animated);

        }

        if (isAdaptiveWidthSupported()) {
            int titleWidth = (int) Math.ceil(chatAvatarContainer2.getTitleTextView().getExactWidthIncludeDrawables());
            int subtitleWidth = 0;
            View subtitleView = chatAvatarContainer2.getSubtitleTextView();
            if (subtitleView != null && subtitleView.getVisibility() == View.VISIBLE) {
                if (subtitleView instanceof SimpleTextView simpleTextView) {
                    subtitleWidth = (int) Math.ceil(simpleTextView.getExactWidthIncludeDrawables());
                } else if (subtitleView instanceof AnimatedTextView animatedTextView) {
                    subtitleWidth = (int) Math.ceil(animatedTextView.getDrawable().getCurrentWidth());
                }
            }
            int textWidth = Math.max(titleWidth, subtitleWidth);

            int targetWidth = chatPillWidth(textWidth);

            final int p = dp(6);
            final int s = dp(46);
            final boolean hasBackButton = backButtonImageView != null && backButtonImageView.getVisibility() == View.VISIBLE;
            int defaultMenuWidth = Math.max(0, menu != null ? menu.getItemsWidth() - dp(1) - dp(1) : 0);
            if (menu != null && menu.isCenteredTitle()) {
                defaultMenuWidth = lerp(Math.max(defaultMenuWidth, s), defaultMenuWidth, searchFactor);
            }
            final int actionMenuWidth = Math.max(0, actionMode != null ? actionMode.getItemsWidth() - dp(1) - dp(1) : 0);
            final int menuWidth = hasForcedMenuWidth ? forcedMenuWidth : lerp(defaultMenuWidth, actionMenuWidth, getActionModeFactor());
            final int menuWidthWithPadding = menuWidth > 0 ? (menuWidth + p) : 0;
            final int rightOffset = lerp(menuWidthWithPadding, Math.max(menuWidthWithPadding, p + s), 0f);
            final int leftDefault = lerp(hasBackButton ? getBackPillWidth() - p : 0, s + p, 0f);
            final int rightDefault = barWidth - rightOffset;
            final int widthDefault = rightDefault - leftDefault;

            targetWidth = Math.max(0, Math.min(widthDefault, targetWidth));

            if (animated) {
                if (animatorAdaptiveWidth.getToFactor() != targetWidth) {
                    animatorAdaptiveWidth.animateTo(targetWidth);
                }
            } else {
                animatorAdaptiveWidth.forceFactor(targetWidth);
            }
            invalidate();
        }
    }

    private final FactorAnimator animatorAvatarContainerWidth = new FactorAnimator(0, this, CubicBezierInterpolator.EASE_OUT_QUINT, 380);
    private final BoolAnimator animatorAvatarContainerHasAvatar = new BoolAnimator(0, this, CubicBezierInterpolator.EASE_OUT_QUINT, 380);

    private final FactorAnimator animatorMenuItemsWidth = new FactorAnimator(0, this, CubicBezierInterpolator.EASE_OUT_QUINT, 320);
    private final BoolAnimator animatorHasMenuItems = new BoolAnimator(0, this, CubicBezierInterpolator.EASE_OUT_QUINT, 320);

    @Override
    public void onFactorChanged(int id, float factor, float fraction, FactorAnimator callee) {
        invalidate();
    }

    private int forcedMenuWidth;
    private int forcedMenuMinWidth;
    private boolean hasForcedMenuWidth;
    private boolean hasForcedMenuMinWidth;

    public void setForcedMenuWidth(int width) {
        hasForcedMenuWidth = true;
        if (forcedMenuWidth != width) {
            forcedMenuWidth = width;
            invalidate();
        }
    }

    public void setForcedMenuMinWidth(int width) {
        hasForcedMenuMinWidth = true;
        if (forcedMenuMinWidth != width) {
            forcedMenuMinWidth = width;
            invalidate();
        }
    }

    private boolean isAnimationsAllowed;

    public void checkMenuItemsWidth() {
        final int defaultMenuWidth = Math.max(0, menu != null ? (int) menu.getItemsWidth() - dp(1) - dp(1) : 0);
        final int actionMenuWidth = Math.max(0, actionMode != null ? actionMode.getItemsWidth() - dp(1) - dp(1) : 0);
        final int searchMenuWidth = dp(46);
        final int width = (actionModeVisible ? actionMenuWidth : defaultMenuWidth);

        animatorHasMenuItems.setValue(width > 0, isAnimationsAllowed);
        if (animatorMenuItemsWidth.getToFactor() != width) {
            if (isAnimationsAllowed) {
                animatorMenuItemsWidth.animateTo(width);
            } else {
                animatorMenuItemsWidth.forceFactor(width);
            }
        }
    }

    public boolean doNotDrawGlassMenu;
    public boolean doNotDrawGlassMenuIdleOnly;

    private boolean skipMenuGlass() {
        if (!doNotDrawGlassMenu) {
            return false;
        }
        return !doNotDrawGlassMenuIdleOnly || getActionModeFactor() == 0 && searchFactor == 0;
    }
    private boolean drawGlassTitle = true;

    public void setDrawGlassTitle(boolean draw) {
        if (drawGlassTitle != draw) {
            drawGlassTitle = draw;
            invalidate();
        }
    }

    private Path sectionsPath;

    @Override
    public void draw(@NonNull Canvas canvas) {


        super.draw(canvas);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        if (drawSectionsBackground) {
            final int color = Theme.multAlpha(getThemedColor(Theme.key_windowBackgroundGray), customHeaderAlpha / 255f);

            final int t = getHeight() - extraHeight;
            final int s = dp(12) + dp(16);

            if (sectionsPath == null) {
                sectionsPath = new Path();
                sectionsPath.addRect(-s, -s, s, s, Path.Direction.CW);
                sectionsPath.addCircle(0, 0, dp(16), Path.Direction.CCW);
            }

            canvas.drawRect(0, 0, getWidth(), t, Theme.fillingPaint(color));
            canvas.save();
            canvas.translate(0, t);

            canvas.save();
            canvas.clipRect(0, 0, s, dp(16));
            canvas.translate(s, dp(16));
            canvas.drawPath(sectionsPath, Theme.fillingPaint(color));
            canvas.restore();

            canvas.save();
            canvas.clipRect(getWidth() - s, 0, getWidth(), dp(16));
            canvas.translate(getWidth() - s, dp(16));
            canvas.drawPath(sectionsPath, Theme.fillingPaint(color));
            canvas.restore();

            canvas.restore();
        }

        final int p = dp(6);
        final int s = dp(46);

        if (glassPress.getTarget() != FGGlassPress.NONE) {
            if (glassDrawable != null) glassPress.setBounds(FGGlassPress.CENTER, glassDrawable.getBounds(), p);
            if (glassDrawableBack != null) glassPress.setBounds(FGGlassPress.BACK, glassDrawableBack.getBounds(), p);
            if (glassDrawableMenu != null) glassPress.setBounds(FGGlassPress.MENU, glassDrawableMenu.getBounds(), p);
            if (glassPress.advance()) {
                postInvalidateOnAnimation();
            }
            if (collapseContainer() != null) {
                collapseContainer().setGlassPress(glassPress);
            }
        }

        final float actionModeFactor = getActionModeFactor();
        int defaultMenuWidth = Math.max(0, menu != null ? menu.getItemsWidth() - dp(1) - dp(1) : 0);
        if (chatAvatarContainer == null && menu != null && menu.isCenteredTitle()) {
            defaultMenuWidth = lerp(Math.max(defaultMenuWidth, s), defaultMenuWidth, searchFactor);
        }
        final int actionMenuWidth = Math.max(0, actionMode != null ? actionMode.getItemsWidth() - dp(1) - dp(1) : 0);
        final int menuWidthA = hasForcedMenuWidth ? forcedMenuWidth : lerp(defaultMenuWidth, actionMenuWidth, getActionModeFactor());
        final int menuWidth = hasForcedMenuMinWidth ? Math.max((int) (forcedMenuMinWidth * (1f - searchFactor)), menuWidthA) : menuWidthA;

        final boolean hasBackButton = backButtonImageView != null && backButtonImageView.getVisibility() == View.VISIBLE;

        final int t = getHeight() - extraHeight - (getCurrentActionBarHeight() + s) / 2 - p;
        final int b = t + s + p * 2;
        int headerContentOffset = 0;

        if (glassDrawable != null && !glassOnlyBack && drawGlassTitle) {
            if (centerTitleAndGlass && titleTextView[0] != null && titleTextView[0].getVisibility() == View.VISIBLE) {
                int titleWidth = (int) Math.ceil(titleTextView[0].getTextWidth()) + p * 2 + dp(48);
                int titleLeft = (getWidth() - titleWidth) / 2 + Math.round(titleTextView[0].getTranslationX());
                glassDrawable.setBounds(titleLeft, t, titleLeft + titleWidth, b);
                if (!doNotDrawCenterGlass) {
                    glassDrawable.draw(canvas);
                }
            } else {
            int menuWidthWithPadding = menuWidth + ((hasForcedMenuWidth || hasForcedMenuMinWidth) ? (menuWidth > 0 ? p : 0) : (int) (p * animatorHasMenuItems.getFloatValue()));
            if (isTitleCentered()) {
                menuWidthWithPadding = menuWidth > 0 ? (menuWidth + p) : 0;
            }
            final int rightOffset = lerp(menuWidthWithPadding, Math.max(menuWidthWithPadding, p + s), chatAvatarContainer == null ? 0f : 1f - animatorAvatarContainerHasAvatar.getFloatValue());

            final int leftDefault = lerp(hasBackButton ? getBackPillWidth() - p : 0, s + p, chatAvatarContainer == null? 0f : 1f - animatorAvatarContainerHasAvatar.getFloatValue());
            final int rightDefault = getWidth() - rightOffset;
            final int widthDefault = rightDefault - leftDefault;
            final int left, right;
            if (chatAvatarContainer != null) {
                final int width = lerp(Math.min(widthDefault, (int) animatorAvatarContainerWidth.getFactor() + p * 2), widthDefault, Math.max(searchFactor, actionModeFactor));
                left = (rightDefault + leftDefault - width) / 2;
                right = left + width;

                final float translationX = left
                    - ((MarginLayoutParams)(chatAvatarContainer.getLayoutParams())).leftMargin
                    - chatAvatarContainer.getLeftPadding()
                    + p + dp(3);
                chatAvatarContainer.setTranslationX(translationX);
                chatAvatarContainer.setPivotX((chatAvatarContainer.getMeasuredWidth()) / 2f - translationX );
            } else {
                final int baseLeftDefault = hasBackButton ? (s + p * 2) - p : 0;
                final int baseLeft;

                if (isAdaptiveWidthSupported()) {
                    int width = (int) animatorAdaptiveWidth.getFactor();

                    if (width <= 0) {
                        int titleWidth = (int) Math.ceil(chatAvatarContainer2.getTitleTextView().getExactWidthIncludeDrawables());
                        int subtitleWidth = 0;
                        View subtitleView = chatAvatarContainer2.getSubtitleTextView();
                        if (subtitleView != null && subtitleView.getVisibility() == View.VISIBLE) {
                            if (subtitleView instanceof SimpleTextView simpleTextView) {
                                subtitleWidth = (int) Math.ceil(simpleTextView.getExactWidthIncludeDrawables());
                            } else if (subtitleView instanceof AnimatedTextView animatedTextView) {
                                subtitleWidth = (int) Math.ceil(animatedTextView.getDrawable().getCurrentWidth());
                            }
                        }
                        width = chatPillWidth(Math.max(titleWidth, subtitleWidth));
                        width = Math.min(widthDefault, width);
                        animatorAdaptiveWidth.forceFactor(width);
                    }

                    width = Math.min(width, widthDefault);

                    final int baseCenter = (baseLeftDefault + rightDefault) / 2;
                    baseLeft = baseCenter - width / 2;

                    left = Math.max(baseLeft, leftDefault);
                    right = left + width;

                    final int space = baseLeft - leftDefault;
                    if (space < 5 && iOSUnreadBadgeAvailable() && !isActionModeShowed()) {
                        headerContentOffset = getBackPillGrowth();
                    }
                } else {
                    final int width = widthDefault;
                    final int baseCenter = (baseLeftDefault + rightDefault) / 2;
                    baseLeft = baseCenter - width / 2;

                    left = leftDefault;
                    right = rightDefault;

                    if (chatAvatarContainer2 != null && iOSUnreadBadgeAvailable() && !isActionModeShowed() && hasBackButton) {
                        headerContentOffset = getBackPillGrowth();
                    }
                }
            }

            final float collapse = getHeaderCollapse();
            if (collapse > 0f) {
                pillRect.set(left + p, t + p, right - p, b - p);
                layoutTile(pillRect.centerY());
                glassDrawable.setBounds(
                    (int) lerp(left, tileRect.left - p, collapse),
                    (int) lerp(t, tileRect.top - p, collapse),
                    (int) lerp(right, tileRect.right + p, collapse),
                    (int) lerp(b, tileRect.bottom + p, collapse)
                );
                final float radius = dp(chatHeaderRadius);
                final float rightRadius = lerp(radius, tileRect.height() / 2f, collapse);
                glassDrawable.setRadius(radius, rightRadius, rightRadius, radius);
                tileRadiusApplied = true;
            } else {
                glassDrawable.setBounds(left, t, right, b);
                if (tileRadiusApplied) {
                    tileRadiusApplied = false;
                    glassDrawable.setRadius(dp(chatHeaderRadius));
                }
            }
            if (!doNotDrawCenterGlass) drawPressedGlass(canvas, glassDrawable, FGGlassPress.CENTER, dp(chatHeaderRadius));
            }
        }
        if (chatAvatarContainer2 != null) {
            chatAvatarContainer2.setBackButtonContentOffset(headerContentOffset);
        }
        if (glassDrawableBack != null && hasBackButton) {
            if (iOSUnreadBadgeAvailable() && countLayout != null && countLayout.getVisibility() == VISIBLE) {
                int extra = getBackPillCounterExtraWidth();
                int fullWidth = Math.max(1, getBackPillCounterTargetWidth());
                countLayout.setAlpha(Math.min(1f, extra / (float) fullWidth));
            }
            glassDrawableBack.setBounds(0, t, getBackPillWidth(), b);
            if (backButtonImageView.getBackground() instanceof FGHeaderSelector) {
                ((FGHeaderSelector) backButtonImageView.getBackground()).setGrowth(getBackPillGrowth());
            }
            drawCollapsingSidePill(canvas, glassDrawableBack, 255);
        }
        if (glassDrawableMenu != null && menuWidth > 0 && !glassOnlyBack && !skipMenuGlass() && !isMenuPillInOverlay()) {
            glassDrawableMenu.setBounds(getWidth() - Math.max(s, menuWidth) - p * 2, t, getWidth(), b);
            final float avatarPillAlpha = hasForcedMenuMinWidth && !hasForcedMenuWidth && menuWidthA < dp(12) ? Math.max(0f, 1f - searchFactor * 2.5f) : 1f;
            drawCollapsingSidePill(canvas, glassDrawableMenu, hasForcedMenuWidth || isTitleCentered() ? (int) (255 * avatarPillAlpha) : (int) (255 * Math.max(animatorHasMenuItems.getFloatValue(), actionModeFactor)));
        }

        if (blurredBackground && actionBarColor != Color.TRANSPARENT) {
            rectTmp.set(0, 0, getMeasuredWidth(), getMeasuredHeight());
            blurScrimPaint.setColor(actionBarColor);
            blurredBackgroundDrawer.drawBlurRect(canvas, getY(), rectTmp, blurScrimPaint);
        }

        isAnimationsAllowed = true;
        if (doNotDrawChild) {

            if (backButtonImageView != null && backButtonImageView.getVisibility() == VISIBLE) {
                drawChild(canvas, backButtonImageView, getDrawingTime());
            }
            return;
        }

        super.dispatchDraw(canvas);
        final float tileCollapse = getHeaderCollapse();
        if (tileCollapse > 0f) {
            drawTileContent(canvas, tileCollapse);
        }
    }

    private int customHeaderAlpha = 255;

    public void setGlassCenterAlpha(int alpha) {
        if (customHeaderAlpha != alpha) {
            customHeaderAlpha = alpha;
            invalidate();
        }

        if (glassDrawable != null && glassDrawable.getAlpha() != alpha) {
            glassDrawable.setAlpha(alpha);
            invalidate();
        }
    }

    public void setForceSkipTouches(boolean forceSkipTouches) {
        this.forceSkipTouches = forceSkipTouches;
    }

    public void setDrawBackButton(boolean b) {
        this.drawBackButton = b;
        if (backButtonImageView != null) {
            backButtonImageView.invalidate();
        }
    }

    public void setUseContainerForTitles() {
        this.useContainerForTitles = true;
        if (titlesContainer == null) {
            titlesContainer = new FrameLayout(getContext()) {
                @Override
                protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                    setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec));
                }

                @Override
                protected void onLayout(boolean changed, int left, int top, int right, int bottom) {

                }
            };
            addView(titlesContainer);
        }
    }

    public FrameLayout getTitlesContainer() {
        return titlesContainer;
    }

    @Override
    public void updateColors() {
        adaptive_updateColor();
        updateAdaptiveForegroundColors();
        if (glassDrawable != null) {
            glassDrawable.updateColors();
        }
        if (glassDrawableMenu != null) {
            glassDrawableMenu.updateColors();
        }
        if (glassDrawableBack != null) {
            glassDrawableBack.updateColors();
        }
        if (additionalSubTitleOverlayContainer != null) {
            additionalSubTitleOverlayContainer.updateColors();
        }
    }
    @Override
    public void addColorKeys(HashSet<Integer> colors) {
        colors.add(adaptive_lowerColorKey);
        colors.add(adaptive_topColorKey);
    }

    private ActionBarAnimatedSubtitleOverlayContainer additionalSubTitleOverlayContainer;
    public FrameLayout createAdditionalSubTitleOverlayContainer() {
        if (additionalSubTitleOverlayContainer == null) {
            additionalSubTitleOverlayContainer = new ActionBarAnimatedSubtitleOverlayContainer(getContext(), resourcesProvider, ellipsizeSpanAnimator) {
                @Override
                public void onItemChanged(ReplaceAnimator<?> animator) {
                    super.onItemChanged(animator);
                    final float overlayVisibility = getTotalVisibility();
                    if (titlesContainer != null) {
                        titlesContainer.setTranslationY(overlayVisibility * dp(-11));
                    }
                }
            };
            additionalSubTitleOverlayContainer.setClipChildren(false);
            addView(additionalSubTitleOverlayContainer);
        }
        return additionalSubTitleOverlayContainer;
    }
    public FrameLayout getAdditionalSubTitleOverlayContainer() {
        return additionalSubTitleOverlayContainer;
    }

    private boolean adaptiveBackground, adaptiveBackgroundHideTitle;
    private boolean adaptiveBackgroundStatic;
    private float adaptive_backgroundFactor() {
        return adaptiveBackgroundStatic ? 1.0f : onTopAnimated;
    }
    private int adaptive_topColorKey;
    private int adaptive_lowerColorKey;
    private boolean onTop = true;
    private float onTopAnimated = 1.0f;
    private ValueAnimator adaptive_animator;
    public void setAdaptiveBackground(RecyclerView list) {
        setAdaptiveBackground(list, false, Theme.key_windowBackgroundGray, Theme.key_windowBackgroundWhite);
    }
    public void setAdaptiveBackground(RecyclerView list, boolean hideTitle) {
        setAdaptiveBackground(list, hideTitle, Theme.key_windowBackgroundGray, Theme.key_windowBackgroundWhite);
    }
    public void setAdaptiveBackground(RecyclerView list, boolean hideTitle, final int topColorKey, final int lowerColorKey) {
        if (list == null) return;
        this.adaptive_topColorKey = topColorKey;
        this.adaptive_lowerColorKey = lowerColorKey;
        this.adaptiveBackgroundStatic = AndroidUtilities.isTablet();
        final Runnable checkScroll = () -> {
            final boolean onTop = !list.canScrollVertically(-1);
            if (ActionBar.this.onTop == onTop) return;
            if (adaptive_animator != null)
                adaptive_animator.cancel();
            adaptive_animator = ValueAnimator.ofFloat(onTopAnimated, (ActionBar.this.onTop = onTop) ? 1.0f : 0.0f);
            adaptive_animator.addUpdateListener(anm -> {
                onTopAnimated = (float) anm.getAnimatedValue();
                adaptive_updateColor();
            });
            adaptive_animator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    onTopAnimated = onTop ? 1.0f : 0.0f;
                    adaptive_updateColor();
                }
            });
            adaptive_animator.setDuration(320);
            adaptive_animator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
            adaptive_animator.start();
        };
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                checkScroll.run();
            }
        });
        this.adaptiveBackgroundHideTitle = hideTitle;
        if (this.adaptiveBackground) {
            checkScroll.run();
        } else {
            this.adaptiveBackground = true;
            this.onTopAnimated = (this.onTop = !list.canScrollVertically(-1)) ? 1 : 0;
            adaptive_updateColor();
        }
        updateAdaptiveForegroundColors();
    }

    public void setAdaptiveBackground(SectionsScrollView list) {
        setAdaptiveBackground(list, Theme.key_windowBackgroundGray, Theme.key_windowBackgroundWhite);
    }
    private void setAdaptiveBackground(SectionsScrollView list, final int topColorKey, final int lowerColorKey) {
        this.adaptive_topColorKey = topColorKey;
        this.adaptive_lowerColorKey = lowerColorKey;
        this.adaptiveBackgroundStatic = AndroidUtilities.isTablet();
        adaptive_updateColor();
        final Runnable checkScroll = () -> {
            final boolean onTop = !list.canScrollVertically(-1);
            if (ActionBar.this.onTop == onTop) return;
            if (adaptive_animator != null)
                adaptive_animator.cancel();
            adaptive_animator = ValueAnimator.ofFloat(onTopAnimated, (ActionBar.this.onTop = onTop) ? 1.0f : 0.0f);
            adaptive_animator.addUpdateListener(anm -> {
                onTopAnimated = (float) anm.getAnimatedValue();
                adaptive_updateColor();
            });
            adaptive_animator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    onTopAnimated = onTop ? 1.0f : 0.0f;
                    adaptive_updateColor();
                }
            });
            adaptive_animator.setDuration(320);
            adaptive_animator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
            adaptive_animator.start();
        };
        list.onScroll(checkScroll);
        if (this.adaptiveBackground) {
            checkScroll.run();
        } else {
            this.adaptiveBackground = true;
            this.onTopAnimated = (this.onTop = !list.canScrollVertically(-1)) ? 1 : 0;
            adaptive_updateColor();
        }
        updateAdaptiveForegroundColors();
    }

    private int getAdaptiveForegroundColor(int color, boolean secondary) {
        if (isAdaptiveSettingsBackground()) {
            return Theme.getColor(secondary ? Theme.key_windowBackgroundWhiteGrayText : Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);
        }
        return color;
    }

    private void updateAdaptiveForegroundColors() {
        if (!isAdaptiveSettingsBackground()) return;
        setItemsColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider), false);
        if (titleTextView[0] != null) {
            setTitleColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
        }
        if (subtitleTextView != null) {
            setSubtitleColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourcesProvider));
        }
        setSearchTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider), false);
        setSearchTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourcesProvider), true);
    }

    public boolean isAdaptiveSettingsBackground() {
        return adaptiveBackground && adaptive_lowerColorKey == Theme.key_windowBackgroundWhite;
    }

    private void adaptive_updateColor() {
        if (!adaptiveBackground) return;
        if (adaptiveBackgroundHideTitle) {
            if (titlesContainer != null) {
                titlesContainer.setAlpha(1.0f - onTopAnimated);
            } else if (titleTextView[0] != null) {
                titleTextView[0].setAlpha(1.0f - onTopAnimated);
            }
        }

        final float factor = adaptive_backgroundFactor();
        int lowerColor = adaptive_lowerColorKey == -1 ? 0 : Theme.getColor(adaptive_lowerColorKey, resourcesProvider);
        int topColor = adaptive_topColorKey == -1 ? 0 : Theme.getColor(adaptive_topColorKey, resourcesProvider);

        if (topColor == 0) {
            topColor = ColorUtils.setAlphaComponent(lowerColor, 0);
        }
        if (lowerColor == 0) {
            lowerColor = ColorUtils.setAlphaComponent(topColor, 0);
        }

        setBackgroundColor(ColorUtils.blendARGB(lowerColor, topColor, factor));
        setShadowAlpha((int) ((1.0f - factor) * 0xFF));
        if (blurredBackground) {
            invalidate();
        }
    }
    private boolean countLayoutIsVisible;
    private boolean isIOSUnreadBadgeAvailable;
    private boolean forceAdaptiveWidth;

    public CounterView countLayout;
    private ChatAvatarContainer chatAvatarContainer2;

    private AnimatorSet countLayoutAnimator;

    private final FactorAnimator animatorAdaptiveWidth = new FactorAnimator(0, this, CubicBezierInterpolator.EASE_OUT_QUINT, 380);

    private final FactorAnimator animatorBackPillWidth = new FactorAnimator(0, this, CubicBezierInterpolator.EASE_OUT_QUINT, 380);
    private static final int BACK_COUNTER_LEFT_OFFSET_DP = 30;
    private static final int BACK_COUNTER_MAX_EXTRA_DP = 35;

    public void setChatAvatarContainer2(ChatAvatarContainer chatAvatarContainer) {
        this.chatAvatarContainer2 = chatAvatarContainer;
        checkAvatarContainerWidth(false);
    }

    public void setForceAdaptiveWidth(boolean forceAdaptiveWidth) {
        this.forceAdaptiveWidth = forceAdaptiveWidth;
    }

    private boolean isAdaptiveWidthSupported() {
        return forceAdaptiveWidth || (FinegramChatsConfig.INSTANCE.getCenterChatTitle_AdaptiveWidth()
                && chatAvatarContainer2 != null && chatAvatarContainer2.isCentered()
                && chatAvatarContainer2.getChatActivity() != null
                && !chatAvatarContainer2.getChatActivity().hasSelectedMessages()
                && !chatAvatarContainer2.getChatActivity().isInSearchMode()

                && !chatAvatarContainer2.getChatActivity().isInBubbleMode());
    }

    public void onDrawCrossfadeBackground(Canvas canvas) {
        if (blurredBackground && actionBarColor != Color.TRANSPARENT) {
            rectTmp.set(0, 0, getMeasuredWidth(), getMeasuredHeight());
            blurScrimPaint.setColor(actionBarColor);
            if (blurredBackgroundDrawer != null) {
                blurredBackgroundDrawer.drawBlurRect(canvas, getY(), rectTmp, blurScrimPaint);
            }
        } else {
            Drawable drawable = getBackground();
            if (drawable != null) {
                drawable.setBounds(0, 0, getWidth(), getHeight());
                drawable.draw(canvas);
            }
        }
    }

    private boolean isTitleCentered() {
        return FinegramAppearanceConfig.INSTANCE.getCenterTitle() || chatAvatarContainer2 != null && chatAvatarContainer2.isCentered();
    }

    private int getBackPillCounterTargetWidth() {
        if (countLayout == null) {
            return 0;
        }
        return Math.min(dp(BACK_COUNTER_MAX_EXTRA_DP), Math.max(0, countLayout.getMeasuredWidth()));
    }

    public void updateBackPillWidth(boolean animated) {
        boolean isCloseButton = backButtonImageView != null
                && backButtonImageView.getDrawable() instanceof BackDrawable
                && ((BackDrawable) backButtonImageView.getDrawable()).isAlwaysClose();
        boolean hasUnread = backButtonImageView != null && backButtonImageView.getUnreadCount() > 0;
        boolean canShowBadge = !isCloseButton
                && countLayout != null
                && hasUnread
                && !isActionModeShowed()
                && !isSearchFieldVisible;
        boolean iosMode = iOSUnreadBadgeAvailable();
        boolean show = canShowBadge && iosMode;

        int target = show ? getBackPillCounterTargetWidth() : 0;

        if (countLayout != null) {
            if (!iosMode) {
                if (countLayoutAnimator != null) {
                    countLayoutAnimator.cancel();
                }
                countLayoutIsVisible = false;
                countLayout.setVisibility(canShowBadge ? VISIBLE : GONE);
                if (canShowBadge) {
                    countLayout.setScaleX(1.0f);
                    countLayout.setScaleY(1.0f);
                    countLayout.setAlpha(1.0f);
                }
                updateMoveBackIconState(false);
            } else if (countLayoutIsVisible != show) {
                countLayoutIsVisible = show;

                if (countLayoutAnimator != null) {
                    countLayoutAnimator.cancel();
                }

                if (show && countLayout.getVisibility() != VISIBLE) {
                    countLayout.setVisibility(VISIBLE);
                }

                if (animated) {
                    countLayoutAnimator = new AnimatorSet();
                    ArrayList<Animator> animators = new ArrayList<>();

                    ValueAnimator progressAnimator = ValueAnimator.ofFloat(show ? 0.0f : 1.0f, show ? 1.0f : 0.0f);

                    final boolean[] iconTriggered = {false};

                    progressAnimator.addUpdateListener(animation -> {
                        float progress = (float) animation.getAnimatedValue();

                        countLayout.setScaleX(progress);
                        countLayout.setScaleY(progress);
                        countLayout.setAlpha(progress);

                        float fraction = animation.getAnimatedFraction();

                        if (show && fraction >= 0.5f && !iconTriggered[0]) {
                            iconTriggered[0] = true;
                            updateMoveBackIconState(true);
                        }
                    });

                    animators.add(progressAnimator);

                    countLayoutAnimator.playTogether(animators);
                    countLayoutAnimator.setInterpolator(CubicBezierInterpolator.DEFAULT);
                    countLayoutAnimator.setDuration(380);

                    countLayoutAnimator.addListener(new AnimatorListenerAdapter() {
                        @Override
                        public void onAnimationStart(Animator animation) {
                            if (!show) {
                                updateMoveBackIconState(false);
                            }
                        }

                        @Override
                        public void onAnimationEnd(Animator animation) {
                            if (!countLayoutIsVisible && countLayout != null) {
                                countLayout.setVisibility(GONE);
                            }
                        }
                    });

                    countLayoutAnimator.start();
                } else {
                    countLayout.setScaleX(show ? 1.0f : 0.0f);
                    countLayout.setScaleY(show ? 1.0f : 0.0f);
                    countLayout.setAlpha(show ? 1.0f : 0.0f);
                    countLayout.setVisibility(show ? VISIBLE : GONE);
                    updateMoveBackIconState(show);
                }
            } else if (!show && (countLayoutAnimator == null || !countLayoutAnimator.isRunning())) {
                countLayout.setScaleX(0.0f);
                countLayout.setScaleY(0.0f);
                countLayout.setAlpha(0.0f);
                if (countLayout.getVisibility() != GONE) {
                    countLayout.setVisibility(GONE);
                }
                updateMoveBackIconState(false);
            }
        }

        if (animated) {
            if (animatorBackPillWidth.getToFactor() != target) {
                animatorBackPillWidth.animateTo(target);
            }
        } else {
            animatorBackPillWidth.forceFactor(target);
        }
    }

    private void updateMoveBackIconState(boolean show) {
        if (backButtonImageView != null) {
            Drawable drawable = backButtonImageView.getDrawable();
            if (drawable instanceof BackDrawable backDrawable) {
                backDrawable.setMoveBackIcon(show && !isSearchFieldVisible);
            }
        }
    }

    private int getBackPillCounterExtraWidth() {
        if (!iOSUnreadBadgeAvailable() || countLayout == null) {
            return 0;
        }
        return Math.max(0, (int) animatorBackPillWidth.getFactor());
    }

    private int getBackPillWidth() {
        final int p = dp(6);
        final int s = dp(46);
        int width = s + p * 2;
        int extra = getBackPillCounterExtraWidth();
        if (extra > 0) {
            width = Math.max(width, dp(BACK_COUNTER_LEFT_OFFSET_DP) + extra + getBackPillCounterRightPadding());
        }
        return width;
    }

    public int getBackPillCounterRightPadding() {
        int count = (countLayout != null) ? backButtonImageView.getUnreadCount() : 0;

        if (count <= 0) {
            return 0;
        }

        String countStr = String.valueOf(Math.min(999, count));
        int length = countStr.length();

        if (length == 1) {
            return dp(3.5F);
        } else if (length == 2) {
            return dp(7.5F);
        } else {
            return dp(13.5F);
        }
    }

    public int getBackPillGrowth() {
        return Math.max(0, getBackPillWidth() - (dp(46) + dp(6) * 2));
    }

    public void setIOSUnreadBadgeAvailable(boolean available) {
        this.isIOSUnreadBadgeAvailable = available;
        if (countLayout != null) countLayout.setIOSUnreadBadgeAvailable(available);

    }

    public boolean iOSUnreadBadgeAvailable() {
        return FinegramChatsConfig.INSTANCE.getUnreadBadgeOnBackButton_iOS() && isIOSUnreadBadgeAvailable;
    }

    public class UnreadImageView extends ImageView {
        private int unreadCount = -1;

        public UnreadImageView(Context context) {
            super(context);
        }

        public void createUnreadView(int count) {
            if (countLayout != null) {
                return;
            }
            countLayout = new CounterView(getContext(), resourcesProvider) {
                @Override
                public void invalidate() {
                    super.invalidate();
                    if (iOSUnreadBadgeAvailable()) {
                        updateBackPillWidth(true);
                    }
                }
            };

            countLayout.setReverse(!iOSUnreadBadgeAvailable());
            countLayout.setGravity(Gravity.LEFT);

            if (iOSUnreadBadgeAvailable()) {
                countLayout.setColors(Theme.key_actionBarActionModeDefault, Theme.key_actionBarActionModeDefaultIcon);
                countLayout.setTextSize(12f);
            }

            addView(countLayout, LayoutHelper.createFrame(
                    iOSUnreadBadgeAvailable() ? LayoutHelper.WRAP_CONTENT : 54,
                    iOSUnreadBadgeAvailable() ? 24 : 54,
                    Gravity.LEFT | Gravity.TOP
            ));

            setUnread(count);
        }

        public void checkUnreadView(int count) {
            if ((getDrawable() instanceof BackDrawable && ((BackDrawable) getDrawable()).isAlwaysClose()) || count <= 0) {
                if (countLayout != null) {
                    setUnread(0);
                    countLayout.setVisibility(GONE);
                }
                return;
            }
            if (!FinegramChatsConfig.INSTANCE.getUnreadBadgeOnBackButton() || (parentFragment != null && parentFragment.isInPreviewMode())) return;
            if (countLayout == null) {
                createUnreadView(count);
            } else {
                setUnread(count);
            }
            updateBackPillWidth(true);
        }

        public int getUnreadCount() {
            return unreadCount;
        }

        public void setUnread(int count) {
            count = Math.max(0, count);

            if (count > 999) {
                count = 999;
            }

            if (countLayout == null) return;

            if (count != unreadCount) {
                unreadCount = count;
                if (iOSUnreadBadgeAvailable()) {
                    countLayout.setColors(Theme.key_actionBarActionModeDefault, Theme.key_actionBarActionModeDefaultIcon);
                    countLayout.setTextSize(12f);

                    String countStr = String.valueOf(count);

                    float badgeWidthDp;
                    if (countStr.length() == 1) {
                        badgeWidthDp = 18f;
                    } else if (countStr.length() == 2) {
                        badgeWidthDp = 24f;
                    } else {
                        badgeWidthDp = 30f;
                    }
                    countLayout.setBackgroundSize(badgeWidthDp, 16f);

                    countLayout.setCount(count, true);
                } else {
                    countLayout.setCount(count, true);
                }
            }

            if (count <= 0) {
                countLayout.setVisibility(GONE);
            }
            updateBackPillWidth(true);
        }
    }

}
