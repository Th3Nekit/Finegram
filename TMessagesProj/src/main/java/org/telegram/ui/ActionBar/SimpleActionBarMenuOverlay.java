/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package org.telegram.ui.ActionBar;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Region;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.animation.AnimationUtils;
import android.widget.EditText;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.AnimationNotificationsLocker;
import org.telegram.messenger.Utilities;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.PopupSwipeBackLayout;
import org.telegram.ui.Components.chat.ViewPositionWatcher;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundProvider;

import java.util.ArrayList;

public class SimpleActionBarMenuOverlay extends FrameLayout {
    private static final float MENU_RADIUS = 22;

    private float glassColorsFactor = 1f;
    private PopupSwipeBackLayout swipeBackListening;
    private final BlurredBackgroundColorProvider glassColors = new BlurredBackgroundColorProvider() {
        @Nullable
        private BlurredBackgroundColorProvider base() {
            return bar != null ? bar.getMenuGlassColorProvider() : null;
        }

        @Override
        public int getShadowColor() {
            final BlurredBackgroundColorProvider base = base(), buttons = buttons();
            final int menu = base != null ? base.getShadowColor() : 0;
            return buttons != null ? blend(buttons.getShadowColor(), menu) : menu;
        }

        @Override
        public int getBackgroundColor() {
            final BlurredBackgroundColorProvider base = base();
            final int menuColor = base != null ? base.getBackgroundColor() : 0;
            if (glassColorsFactor >= 1f || bar == null) {
                return menuColor;
            }
            return ColorUtils.blendARGB(bar.getButtonsGlassBackgroundColor(), menuColor, glassColorsFactor);
        }

        @Override
        public int getStrokeColorTop() {
            final BlurredBackgroundColorProvider base = base();
            final int menu = base != null && bar.hasMenuGlassStroke() ? base.getStrokeColorTop() : 0;
            final BlurredBackgroundColorProvider buttons = buttons();
            return buttons != null ? blend(buttons.getStrokeColorTop(), menu) : menu;
        }

        @Override
        public int getStrokeColorBottom() {
            final BlurredBackgroundColorProvider base = base();
            final int menu = base != null && bar.hasMenuGlassStroke() ? base.getStrokeColorBottom() : 0;
            final BlurredBackgroundColorProvider buttons = buttons();
            return buttons != null ? blend(buttons.getStrokeColorBottom(), menu) : menu;
        }

        @Override
        public int getOutlineColor() {
            final BlurredBackgroundColorProvider base = base(), buttons = buttons();
            final int menu = base != null ? base.getOutlineColor() : 0;
            return buttons != null ? blend(buttons.getOutlineColor(), menu) : menu;
        }

        @Override
        public float getOutlineWidth() {
            final BlurredBackgroundColorProvider base = base(), buttons = buttons();
            final float menu = base != null ? base.getOutlineWidth() : 0;
            return buttons != null ? AndroidUtilities.lerp(buttons.getOutlineWidth(), menu, glassColorsFactor) : menu;
        }

        @Override
        public int getOutlineShadowColor() {
            final BlurredBackgroundColorProvider base = base(), buttons = buttons();
            final int menu = base != null ? base.getOutlineShadowColor() : 0;
            return buttons != null ? blend(buttons.getOutlineShadowColor(), menu) : menu;
        }

        @Override
        public float getShadowRadiusOverride() {
            final BlurredBackgroundColorProvider base = base(), buttons = buttons();
            final float menu = base != null ? base.getShadowRadiusOverride() : -1;
            final float from = buttons != null ? buttons.getShadowRadiusOverride() : menu;
            return from >= 0 && menu >= 0 ? AndroidUtilities.lerp(from, menu, glassColorsFactor) : glassColorsFactor < 0.5f ? from : menu;
        }

        @Override
        public float getShadowDyOverride() {
            final BlurredBackgroundColorProvider base = base(), buttons = buttons();
            final float menu = base != null ? base.getShadowDyOverride() : -1;
            final float from = buttons != null ? buttons.getShadowDyOverride() : menu;
            return from >= 0 && menu >= 0 ? AndroidUtilities.lerp(from, menu, glassColorsFactor) : glassColorsFactor < 0.5f ? from : menu;
        }

        @Nullable
        private BlurredBackgroundColorProvider buttons() {
            return glassColorsFactor < 1f && bar != null ? bar.getButtonsGlassColorProvider() : null;
        }

        private int blend(int from, int to) {
            return ColorUtils.blendARGB(from, to, glassColorsFactor);
        }
    };

    private MenuOverlayHost bar;
    private ActionBarMenuItem item;
    private ActionBarPopupWindow.ActionBarPopupWindowLayout content;
    private BlurredBackgroundDrawable glass;
    private MenuOverlayHost glassBar;
    private final java.util.WeakHashMap<MenuOverlayHost, BlurredBackgroundDrawable> glasses = new java.util.WeakHashMap<>();
    private boolean pillBelow;
    private boolean centered;
    private boolean menuPlaced;
    private int menuLeft, menuTop;
    private final Paint fallbackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint anchorTintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dimPaint = new Paint();

    private boolean opened;
    private boolean startFromPill;
    private boolean pillGlass;
    private float glassAlpha;
    private boolean trackingOutside;
    private long openedAt;
    private Runnable onClosed;
    @Nullable private Utilities.Callback<Boolean> onShownChanged;
    private boolean reportedShown;

    private long animStart;
    private float animFrom, menuW, menuH, wobble;
    private boolean animating;
    private final AnimationNotificationsLocker notificationsLocker = new AnimationNotificationsLocker();

    private final RectF startRect = new RectF(), endRect = new RectF(), shapeRect = new RectF(), tmpRect = new RectF();
    private final RectF bulgedRect = new RectF();
    private final float[] shapeRadii = new float[8];
    private final Path clipPath = new Path(), liftedClipPath = new Path();

    public SimpleActionBarMenuOverlay(Context context) {
        super(context);
        setWillNotDraw(false);
        setClipChildren(false);
        setVisibility(GONE);
        setOutlineProvider(null);
        setTranslationZ(dp(64));
        dimPaint.setColor(0xFF000000);
    }

    public boolean isOpened() {
        return opened;
    }

    public boolean isShown(ActionBarMenuItem item) {
        return this.item == item && (opened || animating);
    }

    public boolean isShown(MenuOverlayHost host) {
        return bar == host && item == null && (opened || animating);
    }

    public void open(MenuOverlayHost host, ActionBarPopupWindow.ActionBarPopupWindowLayout content) {
        open(host, null, content);
    }

    public float getGlassAlpha() {
        return glass == null ? 1f : glassAlpha;
    }

    void open(MenuOverlayHost bar, @Nullable ActionBarMenuItem item, ActionBarPopupWindow.ActionBarPopupWindowLayout content) {
        if (opened && this.bar == bar && this.item == item) {
            return;
        }
        if (this.bar != null && (this.bar != bar || this.item != item)) {
            finish();
        }
        this.bar = bar;
        this.item = item;
        pillBelow = bar.isMenuFromPillBelow();
        centered = bar.isMenuCentered() || bar.isMenuCentered(item);
        menuPlaced = false;
        if (this.content != content) {
            if (this.content != null) {
                AndroidUtilities.removeFromParent(this.content);
            }
            this.content = content;
        }
        prepareContent(content);
        if (content.getParent() != this) {
            AndroidUtilities.removeFromParent(content);
            addView(content, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        }
        if (glass == null || glassBar != bar) {
            if (glass != null) {
                glass.clearReservedBounds();
                glass.setBounds(0, 0, 0, 0);
            }
            glass = glasses.get(bar);
            if (glass == null) {
                glass = bar.createMenuGlass(this);
                if (glass != null) {
                    glass.setColorProvider(glassColors);
                    glasses.put(bar, glass);
                }
            }
            glassBar = bar;
        }
        final ViewParent parent = getParent();
        if (parent instanceof ViewGroup) {
            ((ViewGroup) parent).bringChildToFront(this);
        }
        setVisibility(VISIBLE);
        opened = true;
        openedAt = SystemClock.uptimeMillis();
        reportShown(true);
        startAnimation();
        bar.setMenuOverlay(this, item);
        computeStartRect();
        if (!startFromPill && item != null) {
            item.getIconView().setAlpha(0f);
        }
        final View focused = getRootView() != null ? getRootView().findFocus() : null;
        if (!(focused instanceof EditText) || !focused.isShown()) {
            setFocusableInTouchMode(true);
            requestFocus();
        }
    }

    public void close(boolean animated) {
        if (!opened && !animating) {
            return;
        }
        if (opened) {
            opened = false;
            if (animated && isAttachedToWindow() && isLaidOut()) {
                startAnimation();
                return;
            }
        }
        finish();
    }

    public void updateMenuPosition() {
        if (bar == null || content == null || content.getParent() != this || getWidth() == 0) {
            return;
        }
        onMeasure(MeasureSpec.makeMeasureSpec(getWidth(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(getHeight(), MeasureSpec.EXACTLY));
        onLayout(false, getLeft(), getTop(), getRight(), getBottom());
        invalidate();
    }

    public void setOnShownChanged(@Nullable Utilities.Callback<Boolean> onShownChanged) {
        this.onShownChanged = onShownChanged;
    }

    private void reportShown(boolean shown) {
        if (reportedShown != shown) {
            reportedShown = shown;
            if (onShownChanged != null) {
                onShownChanged.run(shown);
            }
        }
    }

    public void setOnClosed(Runnable onClosed) {
        this.onClosed = onClosed;
    }

    private void finish() {
        if (glass != null) {
            glass.clearReservedBounds();
        }
        setAnimating(false);
        opened = false;
        menuPlaced = false;
        menuW = menuH = wobble = 0;
        clearFocus();
        setVisibility(GONE);
        restorePopupLook();
        final ActionBarMenuItem wasItem = item;
        final MenuOverlayHost wasBar = bar;
        item = null;
        bar = null;
        if (wasBar != null) {
            wasBar.setMenuOverlay(null, null);
        }
        if (wasItem != null) {
            wasItem.getIconView().setAlpha(1f);
            wasItem.onOverlayMenuClosed();
        }
        reportShown(false);
        if (onClosed != null) {
            final Runnable r = onClosed;
            onClosed = null;
            r.run();
        }
    }

    private final ArrayList<PopupState> popupStates = new ArrayList<>();

    private static final class PopupState {
        final ActionBarPopupWindow.ActionBarPopupWindowLayout layout;
        final Drawable background;
        final Drawable backgroundDrawable;
        final int backgroundColor;
        final int paddingLeft, paddingTop, paddingRight, paddingBottom;

        PopupState(ActionBarPopupWindow.ActionBarPopupWindowLayout layout) {
            this.layout = layout;
            background = layout.getBackground();
            backgroundDrawable = layout.getBackgroundDrawable();
            backgroundColor = layout.getBackgroundColor();
            paddingLeft = layout.getPaddingLeft();
            paddingTop = layout.getPaddingTop();
            paddingRight = layout.getPaddingRight();
            paddingBottom = layout.getPaddingBottom();
        }

        void restore() {
            layout.setBackground(background);
            layout.setBackgroundDrawable(backgroundDrawable);
            if (backgroundDrawable != null) {
                layout.setBackgroundColor(backgroundColor);
            }
            layout.setPadding(paddingLeft, paddingTop, paddingRight, paddingBottom);
            layout.setEdgeRowsInset(0);
        }
    }

    private void takeOffPopupLook(ActionBarPopupWindow.ActionBarPopupWindowLayout layout, int edgeInset) {
        boolean saved = false;
        for (int i = 0; i < popupStates.size(); i++) {
            if (popupStates.get(i).layout == layout) {
                saved = true;
                break;
            }
        }
        if (!saved) {
            popupStates.add(new PopupState(layout));
        }
        layout.setBackground(null);
        layout.setBackgroundDrawable(null);
        layout.setPadding(0, 0, 0, 0);
        layout.setEdgeRowsInset(edgeInset);
    }

    private void restorePopupLook() {
        for (int i = 0; i < popupStates.size(); i++) {
            popupStates.get(i).restore();
        }
        popupStates.clear();
        if (content != null && content.getSwipeBack() != null) {
            content.getSwipeBack().setForegroundOnGlass(false);
        }
    }

    private void prepareContent(ActionBarPopupWindow.ActionBarPopupWindowLayout content) {
        takeOffPopupLook(content, dp(5));
        content.setTranslationX(0);
        content.setTranslationY(0);
        content.setAlpha(1f);
        ThemeBind.updateTree(content, false);
        ItemOptions.setGapBackgroundColor(content, Theme.multAlpha(Theme.getColor(Theme.key_actionBarDefaultSubmenuItem, bar.getMenuResourcesProvider()), 0.06f));
        content.updateRadialSelectors();
        final PopupSwipeBackLayout swipeBack = content.getSwipeBack();
        if (swipeBack != null) {
            swipeBack.closeForeground(false);
            swipeBack.setForegroundOnGlass(true);
            if (swipeBackListening != swipeBack) {
                swipeBackListening = swipeBack;
                swipeBack.addOnSwipeBackProgressListener((layout, toProgress, progress) -> invalidate());
            }
            for (int i = 1; i < swipeBack.getChildCount(); i++) {
                if (swipeBack.getChildAt(i) instanceof ActionBarPopupWindow.ActionBarPopupWindowLayout) {
                    final ActionBarPopupWindow.ActionBarPopupWindowLayout page = (ActionBarPopupWindow.ActionBarPopupWindowLayout) swipeBack.getChildAt(i);
                    takeOffPopupLook(page, dp(5));
                    ThemeBind.updateTree(page, false);
                    ItemOptions.setGapBackgroundColor(page, Theme.multAlpha(Theme.getColor(Theme.key_actionBarDefaultSubmenuItem, bar.getMenuResourcesProvider()), 0.06f));
                }
            }
        }
        content.scrollToTop();
    }

    private void computeContentRect(RectF rect) {
        final float w = content.getMeasuredWidth() * content.getBackScaleX();
        final float h = content.getMeasuredHeight() * content.getBackScaleY();
        final PopupSwipeBackLayout swipeBack = content.getSwipeBack();
        if (swipeBack != null && (swipeBack.stickToRight || content.swipeBackGravityRight)) {
            rect.set(content.getRight() - w, content.getTop(), content.getRight(), content.getTop() + h);
        } else {
            rect.set(content.getLeft(), content.getTop(), content.getLeft() + w, content.getTop() + h);
        }
    }

    private static double springStep(double t, double z, double period) {
        if (t <= 0) return 0;
        final double w0 = 2 * Math.PI / period, wd = w0 * Math.sqrt(1 - z * z);
        return 1 - Math.exp(-z * w0 * t) * (Math.cos(wd * t) + z / Math.sqrt(1 - z * z) * Math.sin(wd * t));
    }

    private void startAnimation() {
        animFrom = Math.max(menuW, menuH);
        lastMenuH = menuH;
        lastStepTime = 0;
        animStart = 0;
        setAnimating(true);
        invalidate();
    }

    private void setAnimating(boolean animating) {
        if (this.animating == animating) {
            return;
        }
        this.animating = animating;
        if (animating) {
            notificationsLocker.lock();
        } else {
            notificationsLocker.unlock();
        }
    }

    private float getAnimatorDurationScale() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ValueAnimator.getDurationScale();
        }
        try {
            return Settings.Global.getFloat(getContext().getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        } catch (Exception e) {
            return 1f;
        }
    }

    private float animationTime() {
        final long now = AnimationUtils.currentAnimationTimeMillis();
        if (animStart == 0) {
            animStart = now;
        }
        final float scale = getAnimatorDurationScale();
        return scale <= 0 ? 10f : (now - animStart) / 1000f / scale;
    }

    private void stepAnimation() {
        if (!animating) {
            return;
        }
        final float t = animationTime();
        final float f = animFrom;
        if (opened) {
            wobble = 0;
            menuW = t > 0.7f ? 1f : f + (1f - f) * (float) springStep(t, 0.78, 0.30);
            menuH = t > 0.7f ? 1f : f + (1f - f) * (float) springStep(t - 0.02, 0.80, 0.34);
            if (t > 0.7f) {
                setAnimating(false);
            }
        } else {
            final float u = Utilities.clamp01(t / 0.2f), uw = Utilities.clamp01(t / 0.17f);
            menuW = f * (1f - uw * uw * (3f - 2f * uw));
            menuH = f * (1f - u * u * (3f - 2f * u));
            final float tw = t - 0.2f;
            wobble = tw > 0 && pillGlass ? 0.07f * f * (float) Math.exp(-tw / 0.11f) * (float) Math.sin(2 * Math.PI * tw / 0.17f) : 0f;
            if (pillGlass ? tw > 0.45f : tw >= 0) {
                wobble = 0;
                post(() -> {
                    if (!opened && animating) {
                        finish();
                    }
                });
            }
        }
        final float dt = lastStepTime == 0 ? 0 : t - lastStepTime;
        if (dt > 0.001f) {
            menuHVel = (menuH - lastMenuH) / dt;
        } else if (lastStepTime == 0) {
            menuHVel = 0;
        }
        lastMenuH = menuH;
        lastStepTime = Math.max(t, 0.0001f);
    }

    private float lastMenuH, menuHVel, lastStepTime;

    private float contentProgress(float pw, float ph, float m) {
        if (!startFromPill || bar == null || !bar.isMenuContentFadeByShape()) {
            return m;
        }
        final float dw = Math.abs(endRect.width() - startRect.width()), dh = Math.abs(endRect.height() - startRect.height());
        if (dw + dh < 1f) {
            return m;
        }
        return Utilities.clamp01((dw * pw + dh * ph) / (dw + dh));
    }

    private static float smooth(float from, float to, float x) {
        final float u = Utilities.clamp01((x - from) / (to - from));
        return u * u * (3f - 2f * u);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        final int width = MeasureSpec.getSize(widthMeasureSpec), height = MeasureSpec.getSize(heightMeasureSpec);
        setMeasuredDimension(width, height);
        if (bar != null && content != null && content.getParent() == this) {
            computeStartRect();
            computeRoom(height);
            final int maxHeight = pillBelow
                ? Math.max(roomBottom, getRawContentBottom()) - roomTop
                : roomBottom - Math.min(getRawContentTop(), roomTop);
            final int cap = bar.getMenuMaxHeight();
            content.measure(MeasureSpec.makeMeasureSpec(width - dp(16), MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(Math.max(dp(48), cap > 0 ? Math.min(cap, maxHeight) : maxHeight), MeasureSpec.AT_MOST));
        }
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        if (bar != null && content != null && content.getParent() == this) {
            computeStartRect();
            final int w = content.getMeasuredWidth(), h = content.getMeasuredHeight();
            if (pillBelow) {
                final float x = !bar.isMenuAlignedStart() ? startRect.centerX() - w / 2f
                    : LocaleController.isRTL ? startRect.right + dp(6) - w : startRect.left - dp(6);
                final int l = (int) Math.max(dp(8), Math.min(getWidth() - dp(8) - w, x));
                final int b = getContentBottom(h);
                content.layout(l, b - h, l + w, b);
            } else if (centered) {
                if (!menuPlaced) {
                    menuPlaced = true;
                    menuTop = getContentTop(h);
                    menuLeft = (int) Math.max(dp(8), Math.min(getWidth() - dp(8) - w, startRect.centerX() - w / 2f));
                }
                content.layout(menuLeft, menuTop, menuLeft + w, menuTop + h);
            } else {
                final int r = (int) startRect.right + bar.getMenuShiftX(), t = getContentTop(h);
                final int l = Math.max(dp(8), r - w);
                content.layout(l, t, l + w, t + h);
            }
        }
    }

    private int getRawContentTop() {
        final int top = (int) startRect.top + bar.getMenuShiftY();
        return Math.max(Math.min(top, 0), top - bar.getMenuRise());
    }

    private int getRawContentBottom() {
        return (int) startRect.bottom + (bar.isMenuAlignedStart() ? dp(6) : 0) + bar.getMenuExtraBelow();
    }

    private int getContentBottom(int h) {
        final int bottom = getRawContentBottom();
        if (bottom - h >= roomTop) {
            return bottom;
        }
        return Math.min(Math.max(bottom, roomBottom), roomTop + h);
    }

    private int getContentTop(int h) {
        final int top = getRawContentTop();
        if (top + h <= roomBottom) {
            return top;
        }
        return Math.max(Math.min(top, roomTop), roomBottom - h);
    }

    private int roomTop, roomBottom;
    private final int[] windowLocation = new int[2];

    private void computeRoom(int height) {
        final View root = getRootView();
        final WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(this);
        if (root == null || insets == null) {
            roomTop = dp(8);
            roomBottom = height - dp(16) - AndroidUtilities.navigationBarHeight;
            return;
        }
        getLocationInWindow(windowLocation);
        final int topInset = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top;
        final int bottomInset = insets.getInsets(WindowInsetsCompat.Type.ime() | WindowInsetsCompat.Type.navigationBars()).bottom;
        roomTop = Math.max(0, topInset - windowLocation[1]) + dp(8);
        roomBottom = Math.min(height, root.getHeight() - bottomInset - windowLocation[1]) - dp(16);
    }

    boolean isMenuBetterAbove(View cell, int height) {
        computeRoom(((View) getParent()).getHeight());
        computeOffset(cell);
        final float below = roomBottom - (offset[1] + cell.getHeight()), above = offset[1] - roomTop;
        return below < height && above > below;
    }

    private void computeStartRect() {
        if (bar == null) {
            return;
        }
        startFromPill = bar.getMenuItemGlassRect(item, startRect);
        pillGlass = startFromPill && bar.hasGlassUnderMenu(item);
        computeOffset(bar.getMenuHostView());
        startRect.offset(offset[0], offset[1]);
    }

    private final float[] offset = new float[2];
    private final RectF offsetRect = new RectF();

    private void computeOffset(View view) {
        if (ViewPositionWatcher.computeRectInParent(view, this, offsetRect)) {
            offset[0] = offsetRect.left;
            offset[1] = offsetRect.top;
        } else {
            offset[0] = offset[1] = 0;
        }
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        if (bar == null || content == null) {
            return;
        }
        stepAnimation();
        computeStartRect();
        computeContentRect(endRect);

        final float pw = menuW, ph = menuH, m = Utilities.clamp01(Math.max(pw, ph));
        shapeRect.set(
            lerp(startRect.left, endRect.left, pw),
            lerp(startRect.top, endRect.top, ph),
            lerp(startRect.right, endRect.right, pw),
            lerp(startRect.bottom, endRect.bottom, ph)
        );
        if (wobble != 0) {
            final float cx = shapeRect.centerX(), cy = shapeRect.centerY();
            final float hw = shapeRect.width() / 2f * (1f + wobble * 0.5f), hh = shapeRect.height() / 2f * (1f - wobble);
            shapeRect.set(cx - hw, cy - hh, cx + hw, cy + hh);
        }
        final float radius = Math.min(Math.min(shapeRect.height(), shapeRect.width()) / 2f, lerp(startRect.height() / 2f, dp(MENU_RADIUS), Utilities.clamp01(ph)));
        final float bulge = pillBelow ? 0.75f * dp(5) * Utilities.clamp01(menuHVel / 9f) : 0f;
        final float topRadius = radius + bulge;
        shapeRadii[0] = shapeRadii[1] = shapeRadii[2] = shapeRadii[3] = topRadius;
        shapeRadii[4] = shapeRadii[5] = shapeRadii[6] = shapeRadii[7] = radius;
        bulgedRect.set(shapeRect.left, shapeRect.top - bulge, shapeRect.right, shapeRect.bottom);

        dimPaint.setAlpha((int) ((bar != null && bar.getMenuDimAlpha() >= 0 ? bar.getMenuDimAlpha() : 0x1A) * m));
        final View lifted = bar.getMenuLiftedView();
        if (lifted != null && lifted.isAttachedToWindow() && m > 0.004f) {
            drawDimAround(canvas, lifted, m);
        } else {
            canvas.drawRect(0, 0, getWidth(), getHeight(), dimPaint);
        }

        final int p = dp(6);
        final boolean keepsUnder = pillGlass && bar.hasButtonGlass() && bar.keepsButtonGlassUnderMenu();
        float glassAlpha = pillGlass && bar.hasButtonGlass() && !keepsUnder ? 1f : Utilities.clamp01(m / 0.25f);
        final float wasGlassAlpha = this.glassAlpha;
        final boolean waitsForGlass = keepsUnder && glass != null && !glass.hasDisplayList();
        if (waitsForGlass) {
            glassAlpha = glassAlpha > 0 ? 1.5f / 255f : 0f;
            this.glassAlpha = 0f;
        } else {
            this.glassAlpha = glassAlpha;
        }
        if (this.glassAlpha != wasGlassAlpha) {
            bar.getMenuHostView().invalidate();
        }
        if (glass != null) {
            glassColorsFactor = pillGlass ? Utilities.clamp01(m) : 1f;
            bar.setMenuGlassFrostedProgress(glassColorsFactor);
            glass.updateColors();
            glass.setStrokeWidth(
                lerp(strokeWidth(bar.getButtonsGlassColorProvider(), true), strokeWidth(glassColors, true), glassColorsFactor),
                lerp(strokeWidth(bar.getButtonsGlassColorProvider(), false), strokeWidth(glassColors, false), glassColorsFactor));
            if (bulge > 0) {
                glass.setRadius(topRadius, topRadius, radius, radius, false);
            } else {
                glass.setRadius(radius);
            }
            glass.setBounds(Math.round(bulgedRect.left) - p, Math.round(bulgedRect.top) - p, Math.round(bulgedRect.right) + p, Math.round(bulgedRect.bottom) + p);
            reserveGlass();
            glass.setAlpha((int) (255 * glassAlpha));
            glass.draw(canvas);
        } else {
            fallbackPaint.setColor(Theme.getColor(Theme.key_actionBarDefaultSubmenuBackground, bar.getMenuResourcesProvider()));
            fallbackPaint.setAlpha((int) (fallbackPaint.getAlpha() * glassAlpha));
            clipPath.rewind();
            clipPath.addRoundRect(bulgedRect, shapeRadii, Path.Direction.CW);
            canvas.drawPath(clipPath, fallbackPaint);
        }

        final int anchorTint = startFromPill ? bar.getMenuAnchorTint() : 0;
        if (anchorTint != 0 && m < 1f) {
            anchorTintPaint.setColor(anchorTint);
            anchorTintPaint.setAlpha((int) (Color.alpha(anchorTint) * (1f - m)));
            clipPath.rewind();
            clipPath.addRoundRect(bulgedRect, shapeRadii, Path.Direction.CW);
            canvas.drawPath(clipPath, anchorTintPaint);
        }

        canvas.save();
        clipPath.rewind();
        clipPath.addRoundRect(bulgedRect, shapeRadii, Path.Direction.CW);
        canvas.clipPath(clipPath);

        final float cm = contentProgress(pw, ph, m);
        final boolean textPill = startFromPill && bar.isMenuContentFadeByShape();
        final float fadeEnd = textPill ? 0.5f : 0.3f;
        final float ia = 1f - Utilities.clamp01(cm / (opened ? fadeEnd : textPill ? 0.45f : 0.7f));
        final View icon = startFromPill ? bar.getMenuView() : item.getIconView();
        if (ia > 0.004f && icon != null) {
            computeViewRect(icon, tmpRect);
            final float s = 1f - 0.15f * Utilities.clamp01(cm / fadeEnd);
            saveFaded(canvas, tmpRect.left, tmpRect.top, tmpRect.right, tmpRect.bottom, ia);
            canvas.scale(s * (1f + wobble * 0.5f), s * (1f - wobble), tmpRect.centerX(), tmpRect.centerY());
            canvas.translate(tmpRect.left, tmpRect.top);
            icon.draw(canvas);
            canvas.restore();
        }

        final float ca = pillBelow
            ? (opened ? smooth(0.15f, 0.6f, m) : smooth(0.6f, 1f, m))
            : (opened ? (textPill ? smooth(0.4f, 0.85f, cm) : smooth(0.25f, 0.75f, cm)) : smooth(0.5f, 0.95f, cm));
        if (ca > 0.004f && pillBelow) {
            float tx = shapeRect.centerX() - endRect.centerX(), ty = shapeRect.top - endRect.top;
            if (Math.abs(menuHVel) < 0.6f) {
                tx = Math.round(tx);
                ty = Math.round(ty);
            }
            saveFaded(canvas, bulgedRect.left, bulgedRect.top, bulgedRect.right, bulgedRect.bottom, ca);
            canvas.translate(tx, ty);
            super.dispatchDraw(canvas);
            canvas.restore();
        } else if (ca > 0.004f) {
            final float cs = Math.max(0.3f, shapeRect.width() / Math.max(1f, endRect.width()));
            saveFaded(canvas, shapeRect.left, shapeRect.top, shapeRect.right, shapeRect.bottom, ca);
            if (centered) {
                canvas.translate(shapeRect.centerX() - endRect.centerX(), shapeRect.top - endRect.top);
                canvas.scale(cs, cs, endRect.centerX(), endRect.top);
            } else {
                canvas.translate(shapeRect.right - endRect.right, shapeRect.top - endRect.top);
                canvas.scale(cs, cs, endRect.right, endRect.top);
            }
            super.dispatchDraw(canvas);
            canvas.restore();
        }
        canvas.restore();

        if (animating || waitsForGlass && opened) {
            invalidate();
        }
    }

    private void drawDimAround(Canvas canvas, View cell, float progress) {
        final int clipTop = bar.getMenuLiftedClipTop();
        final float radius = bar.getMenuLiftedShape(tmpRect);
        computeOffset(cell);
        final float x = offset[0], y = offset[1];
        tmpRect.offset(x, y);
        clipPath.rewind();
        clipPath.addRoundRect(tmpRect, radius, radius, Path.Direction.CW);
        if (tmpRect.top < clipTop) {
            liftedClipPath.rewind();
            liftedClipPath.addRect(0, clipTop, getWidth(), getHeight(), Path.Direction.CW);
            clipPath.op(liftedClipPath, Path.Op.INTERSECT);
        }
        canvas.save();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            canvas.clipOutPath(clipPath);
        } else {
            canvas.clipPath(clipPath, Region.Op.DIFFERENCE);
        }
        canvas.drawRect(0, 0, getWidth(), getHeight(), dimPaint);
        canvas.clipRect(0, clipTop, getWidth(), getHeight());
        final int out = dp(8);
        saveFaded(canvas, x - out, y - out, x + cell.getWidth() + out, y + cell.getHeight() + out, progress);
        canvas.translate(x, y);
        cell.draw(canvas);
        canvas.restore();
        canvas.restore();
    }

    private static void saveFaded(Canvas canvas, float left, float top, float right, float bottom, float alpha) {
        if (alpha >= 1f) {
            canvas.save();
        } else {
            canvas.saveLayerAlpha(left, top, right, bottom, (int) (255 * alpha));
        }
    }

    private float strokeWidth(@Nullable BlurredBackgroundColorProvider colors, boolean top) {
        if (colors == glassColors) {
            colors = bar != null ? bar.getMenuGlassColorProvider() : null;
        }
        if (colors instanceof BlurredBackgroundProvider) {
            final BlurredBackgroundProvider provider = (BlurredBackgroundProvider) colors;
            return top ? provider.getStrokeWidthTop() : provider.getStrokeWidthBottom();
        }
        return top ? AndroidUtilities.dpf2(1) : AndroidUtilities.dpf2(2 / 3f);
    }

    private void reserveGlass() {
        tmpRect.set(content.getLeft(), content.getTop(), content.getRight(), content.getBottom());
        tmpRect.union(startRect);
        final float over = dp(4) + 0.04f * Math.max(tmpRect.width(), tmpRect.height());
        glass.setReservedBounds(
            (int) Math.floor(tmpRect.left - over), (int) Math.floor(tmpRect.top - over),
            (int) Math.ceil(tmpRect.right + over), (int) Math.ceil(tmpRect.bottom + over));
    }

    private void computeViewRect(View view, RectF out) {
        computeOffset(view);
        out.set(offset[0], offset[1], offset[0] + view.getWidth(), offset[1] + view.getHeight());
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (!opened) {
            return false;
        }
        final int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            final ViewParent parent = getParent();
            if (parent != null) {
                parent.requestDisallowInterceptTouchEvent(true);
            }
            final boolean repeatedTap = SystemClock.uptimeMillis() - openedAt < 300 && startRect.contains(ev.getX(), ev.getY());
            trackingOutside = repeatedTap || !endRect.contains(ev.getX(), ev.getY());
            if (trackingOutside) {
                close(true);
                return true;
            }
        }
        if (trackingOutside) {
            return true;
        }
        super.dispatchTouchEvent(ev);
        return true;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (opened && event.getAction() == KeyEvent.ACTION_UP && event.getRepeatCount() == 0
                && (event.getKeyCode() == KeyEvent.KEYCODE_MENU || event.getKeyCode() == KeyEvent.KEYCODE_BACK)) {
            close(true);
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (opened || animating) {
            finish();
        }
    }

    @Nullable
    public ActionBarMenuItem getItem() {
        return item;
    }
}
