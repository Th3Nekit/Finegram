/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import android.util.Log;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedLinearLayout;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.glass.GlassTabView;


import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.ListAnimator;

import com.th3nekit.finegram.core.configs.FinegramAppearanceConfig;
import com.th3nekit.finegram.core.ui.glass.FGLensMotion;
import com.th3nekit.finegram.core.ui.glass.FGLiquidLens;
import java.util.HashMap;

@SuppressLint("ViewConstructor")

public class MainTabsLayout extends AnimatedLinearLayout implements ItemOptions.ScrimOccluder {

    @Override
    public void getScrimOcclusions(Utilities.Callback<Path> shapes) {
        if (getBackground() instanceof BlurredBackgroundDrawable) shapes.run(((BlurredBackgroundDrawable) getBackground()).getPath());
    }


    private final Theme.ResourcesProvider resourcesProvider;

    public MainTabsLayout(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;
    }

    private static final float[] PASS_TEXT_SIZES_DP = {12f, 12f, 10f};
    private static final int[] PASS_PADDINGS_DP = {16, 8, 4};

    private int maxWidthPx;

    public void setMaxWidth(int maxWidthPx) {
        if (this.maxWidthPx != maxWidthPx) {
            this.maxWidthPx = maxWidthPx;
            requestLayout();
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        final int height = MeasureSpec.getSize(heightMeasureSpec);
        final int tabHeight = height - getPaddingTop() - getPaddingBottom();
        final int tabWidth = dp(FinegramAppearanceConfig.INSTANCE.getShowMainTabsTitle() ? 24 : 12);

        if (maxWidthPx > 0 && width > maxWidthPx) {
            width = maxWidthPx;
        }

        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        int searchOffset = dp(DialogsActivity.MAIN_TABS_HEIGHT_WITH_MARGINS);
        int absoluteMaxLimit = screenWidth - searchOffset - dp(DialogsActivity.MAIN_TABS_MARGIN * 2);

        final int maxTotalWidthForTabs = Math.max(width, absoluteMaxLimit) - getPaddingLeft() - getPaddingRight();
        final int minTotalWidthForTabs = Math.min(dp(320) / 2, maxTotalWidthForTabs);

        int chosenPass = PASS_TEXT_SIZES_DP.length - 1;
        float lastMeasuredTextSize = -1;
        for (int pass = 0; pass < PASS_TEXT_SIZES_DP.length; pass++) {
            if (PASS_TEXT_SIZES_DP[pass] != lastMeasuredTextSize) {
                measureTabTexts(PASS_TEXT_SIZES_DP[pass]);
                lastMeasuredTextSize = PASS_TEXT_SIZES_DP[pass];
            }
            final int padding = dp(PASS_PADDINGS_DP[pass]);
            float total = 0;
            for (int a = 0, N = getChildCount(); a < N; a++) {
                if (!isViewVisible(getChildAt(a))) continue;
                final float withMargin = tabsTextWidth[a] + padding * 2;
                total += withMargin;
            }
            final boolean fits = total <= maxTotalWidthForTabs;
            if (fits || pass == PASS_TEXT_SIZES_DP.length - 1) {
                chosenPass = pass;
                break;
            }
        }

        applyPassTextSize(chosenPass);

        final int tabPadding = dp(PASS_PADDINGS_DP[chosenPass]);
        final int maxTabTextWidthIfEq = (maxTotalWidthForTabs / Math.max(1, visibleChildCount)) - tabPadding * 2;

        float totalWidth = 0;
        int totalWeight = 0;
        for (int a = 0, N = getChildCount(); a < N; a++) {
            final View child = getChildAt(a);
            if (!isViewVisible(child)) {
                tabsTextWidth[a] = tabsTextWidthWithMargin[a] = 0;
                tabsWeight[a] = 0;
                continue;
            }

            float baseTabWidth = tabWidth + dp(12) * 2;
            final float w = Math.max(tabsTextWidth[a], baseTabWidth);

            if (w > maxTabTextWidthIfEq) {
                tabsTextWidthWithMargin[a] = w + dp(13) * 2;
            } else {
                tabsTextWidthWithMargin[a] = w + dp(16) * 2;
            }

            tabsWeight[a] = 1;
            totalWidth += tabsTextWidthWithMargin[a];
            totalWeight += tabsWeight[a];
        }

        if (totalWeight == 0) {
            for (int a = 0, N = getChildCount(); a < N; a++) {
                tabsWeight[a] = isViewVisible(getChildAt(a)) ? 1 : 0;
            }
            totalWeight = visibleChildCount;
        }

        if (totalWidth > maxTotalWidthForTabs) {
            final float m = maxTotalWidthForTabs / totalWidth;
            for (int a = 0, N = getChildCount(); a < N; a++) {
                tabsTextWidthWithMargin[a] *= m;
            }
        } else if (totalWidth < minTotalWidthForTabs) {

            float targetWidth;

            if (visibleChildCount == 1) {
                targetWidth = totalWidth + tabWidth;
                targetWidth = Math.min(targetWidth, maxTotalWidthForTabs * 0.5f);
            } else {
                targetWidth = minTotalWidthForTabs;
            }

            final float growW = targetWidth - totalWidth;
            final float growP = growW / totalWeight;

            for (int a = 0, N = getChildCount(); a < N; a++) {
                tabsTextWidthWithMargin[a] += growP * tabsWeight[a];
            }
        }

        int l = 0;
        for (int a = 0, N = getChildCount(); a < N; a++) {
            if (!isViewVisible(getChildAt(a))) {
                continue;
            }

            tabsWidth[a] = Math.round(tabsTextWidthWithMargin[a]);
            tabsLeftPos[a] = l;
            l += tabsWidth[a];
        }
        setMeasuredDimension(l + getPaddingLeft() + getPaddingRight(), height);
        for (int a = 0, N = getChildCount(); a < N; a++) {
            final View child = getChildAt(a);
            child.measure(
                MeasureSpec.makeMeasureSpec(tabsWidth[a], MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(tabHeight, MeasureSpec.EXACTLY));
        }

        calculateTotalSizesAfterMeasure();
    }

    public interface Tab {
        float measureTextWidth();
        default float measureTextWidth(float textSizeDp) { return measureTextWidth(); }
        default void setTextSizeDp(float textSizeDp) {}
    }


    private float[] tabsTextWidth;
    private float[] tabsTextWidthWithMargin;
    private int[] tabsWeight;
    private int[] tabsWidth;

    private int[] tabsLeftPos;


    private int visibleChildCount;
    private int biggestTabTextWidth;

    private void measureTabTexts(float textSizeDp) {
        final int childCount = getChildCount();
        if (tabsTextWidth == null || tabsTextWidth.length < childCount) {
            tabsTextWidth = new float[childCount];
            tabsTextWidthWithMargin = new float[childCount];
            tabsWeight = new int[childCount];
            tabsLeftPos = new int[childCount];
            tabsWidth = new int[childCount];
        }

        float maxTabWidthF = 0;
        int index = 0;

        for (int a = 0; a < childCount; a++) {
            final View child = getChildAt(a);
            if (!isViewVisible(child)) {
                tabsTextWidth[a] = -1;
                continue;
            }

            final float tabWidth;
            if (child instanceof MainTabsLayout.Tab) {
                tabWidth = ((MainTabsLayout.Tab) child).measureTextWidth(textSizeDp);
            } else {
                tabWidth = 0;
            }

            tabsTextWidth[a] = tabWidth;
            maxTabWidthF = Math.max(maxTabWidthF, tabWidth);
            index++;
        }

        biggestTabTextWidth = (int) Math.ceil(maxTabWidthF);
        visibleChildCount = index;
    }

    private void applyPassTextSize(int pass) {
        final float textSizeDp = PASS_TEXT_SIZES_DP[pass];
        for (int a = 0, N = getChildCount(); a < N; a++) {
            final View child = getChildAt(a);
            if (child instanceof MainTabsLayout.Tab) {
                ((MainTabsLayout.Tab) child).setTextSizeDp(textSizeDp);
            }
        }
    }

    @Override
    protected void setChildVisibilityFactor(View view, float factor) {
        final float s = lerp(0.7f, 1f, factor);
        view.setAlpha(factor);
        view.setScaleX(s);
        view.setScaleY(s);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        checkVisualWidth();
    }

    @Override
    protected void onItemsChanged() {
        super.onItemsChanged();
        checkVisualWidth();
    }

    private void checkVisualWidth() {
        for (int a = 0, N = getEntriesCount(); a < N; a++) {
            final ListAnimator.Entry<Holder> entry = getEntry(a);
            final float width = entry.getRectF().width();
            ((GlassTabView) entry.item.view).setVisualWidth(width);
        }
    }


    public void setTabSelected(View tab, boolean animated) {
        for (int a = 0, N = getChildCount(); a < N; a++) {
            final View child = getChildAt(a);
            if (child instanceof GlassTabView) {
                ((GlassTabView) child).setSelected(child == tab, animated);
            }
        }
    }

    private View findSelectedTab() {
        for (int a = 0, N = getChildCount(); a < N; a++) {
            final View child = getChildAt(a);
            if (child.getVisibility() != View.VISIBLE) {
                continue;
            }

            if (child instanceof GlassTabView) {
                if (((GlassTabView) child).isTabSelected()) {
                    return child;
                }
            }
        }
        return null;
    }

    private static final long OVERRIDE_HOLD = 320;
    private static final long FLAT_PILL_HOLD = 450;

    private final FGLiquidLens lens = new FGLiquidLens(this, new FGLiquidLens.Content() {
        @Override
        public void drawBackdrop(Canvas canvas) {
            final Drawable background = getBackground();
            if (background != null) {
                background.draw(canvas);
            }
        }

        @Override
        public void drawSelected(Canvas canvas, RectF area, float zoom) {
            for (int a = 0, N = getChildCount(); a < N; a++) {
                final View child = getChildAt(a);
                if (child.getVisibility() != View.VISIBLE || child.getAlpha() <= 0 || !(child instanceof GlassTabView)) continue;
                if (child.getX() + child.getWidth() <= area.left || child.getX() >= area.right) continue;
                canvas.save();
                canvas.translate(child.getX(), child.getY());
                canvas.scale(zoom * child.getScaleX(), zoom * child.getScaleY(), child.getWidth() / 2f, child.getHeight() / 2f);
                ((GlassTabView) child).drawUnderLens(canvas);
                canvas.restore();
            }
        }
    });

    private boolean lensEnabled = FinegramAppearanceConfig.INSTANCE.getTabBarLens();
    private boolean flatPill;
    private final Runnable hideFlatPill = () -> setFlatPill(false);

    private View lensTab;
    private View overrideTab;
    private final Runnable releaseOverride = () -> {
        overrideTab = null;
        invalidate();
    };

    @Override
    public void onViewAdded(View child) {
        super.onViewAdded(child);
        if (child instanceof GlassTabView) {
            ((GlassTabView) child).setLensHosted(lensEnabled);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        final boolean enabled = FinegramAppearanceConfig.INSTANCE.getTabBarLens();
        if (lensEnabled != enabled) {
            lensEnabled = enabled;
            for (int a = 0, N = getChildCount(); a < N; a++) {
                if (getChildAt(a) instanceof GlassTabView) ((GlassTabView) getChildAt(a)).setLensHosted(enabled);
            }
            invalidate();
        }
    }

    private void setFlatPill(boolean value) {
        AndroidUtilities.cancelRunOnUIThread(hideFlatPill);
        if (flatPill == value) return;
        flatPill = value;
        for (int a = 0, N = getChildCount(); a < N; a++) {
            if (getChildAt(a) instanceof GlassTabView) ((GlassTabView) getChildAt(a)).setSkipDrawSelector(value);
        }
        invalidate();
    }

    private void updateLensTarget() {
        final FGLensMotion motion = lens.motion();
        if (lensDragging && (lensEnabled || gestureMoved)) {
            lensTab = null;
            motion.follow(lensDragX, getInterpolatedWidthByX(lensDragX, this));
            return;
        }
        final View selected = findSelectedTab();
        if (overrideTab != null && (overrideTab == selected || overrideTab.getParent() != this)) {
            AndroidUtilities.cancelRunOnUIThread(releaseOverride);
            overrideTab = null;
        }
        View tab = overrideTab;
        if (tab == null) {
            float sum = 0, x = 0, width = 0;
            for (int a = 0, N = getChildCount(); a < N; a++) {
                final View child = getChildAt(a);
                if (child.getVisibility() != View.VISIBLE || !(child instanceof GlassTabView)) continue;
                final float factor = ((GlassTabView) child).getLensFactor();
                if (factor > 0) {
                    sum += factor;
                    x += factor * getCenterX(child);
                    width += factor * child.getWidth();
                }
            }
            if (sum > 0) {
                lensTab = null;
                motion.follow(x / sum, width / sum);
                return;
            }
            tab = selected;
        }
        if (tab == null || tab.getWidth() == 0) {
            return;
        }
        if (lensTab == tab) {
            motion.follow(getCenterX(tab), tab.getWidth());
        } else {
            lensTab = tab;
            moveLens(getCenterX(tab), tab.getWidth());
        }
    }

    private void moveLens(float x, float width) {
        if (SharedConfig.animationsEnabled() && isLaidOut()) lens.motion().animateTo(x, width);
        else lens.motion().place(x, width);
    }

    private boolean isDarkBar() {
        return ColorUtils.calculateLuminance(ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_glass_tabUnselected, resourcesProvider), 255)) > 0.4;
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        updateLensTarget();
        lens.update(getPaddingLeft(), getPaddingTop(), getWidth() - getPaddingRight(), getHeight() - getPaddingBottom());
        if (!lensEnabled) {
            if (flatPill) lens.drawFlat(canvas, Theme.multAlpha(Theme.getColor(Theme.key_glass_tabSelected, resourcesProvider), 0.09f));
            super.dispatchDraw(canvas);
            return;
        }
        final boolean dark = isDarkBar();
        final boolean resting = lens.isResting() && !lensDragging && overrideTab == null
                && lensTab != null && lensTab.getParent() == this && lensTab.getVisibility() == VISIBLE;
        for (int a = 0, N = getChildCount(); a < N; a++) {
            final View child = getChildAt(a);
            if (child instanceof GlassTabView) ((GlassTabView) child).setLensResting(resting, child == lensTab);
        }
        if (resting) {
            lens.drawFlat(canvas, dark ? 0x1FFFFFFF : 0x13000000);
            super.dispatchDraw(canvas);
            return;
        }
        canvas.save();
        lens.clipOut(canvas);
        super.dispatchDraw(canvas);
        canvas.restore();
        lens.draw(canvas, dark ? 0x1FFFFFFF : 0x13000000, dark);
    }

    public static View findChildUnder(ViewGroup parent, float x, float y) {
        for (int i = parent.getChildCount() - 1; i >= 0; i--) {
            View child = parent.getChildAt(i);

            if (child.getVisibility() != View.VISIBLE || !child.isEnabled()) continue;

            if (x >= child.getLeft() && x <= child.getRight()
                    && y >= child.getTop() && y <= child.getBottom()) {
                return child;
            }
        }
        return null;
    }

    public void addTabToIgnoreClick(View v) {
    }

    private final BoolAnimator animatorIsScaled = new BoolAnimator(0, (a, factor, c, g) -> {
        setScaleX(lerp(1, 1.019f, factor));
        setScaleY(lerp(1, 1.019f, factor));
    }, CubicBezierInterpolator.EASE_OUT_QUINT, 380);

    private static final int HELD_MENU_SLOP_DP = 10;

    private View grabbedTab;
    private View targetTab;
    private int gesturePointer;
    private float touchDownX;
    private float touchDownY;
    private float lensDragX;
    private boolean lensDragging;
    private boolean gestureMoved;
    private boolean consumeUntilUp;
    private final HashMap<View, View.OnLongClickListener> tabLongActions = new HashMap<>();
    private final Runnable openHeldMenu = () -> {
        final View tab = grabbedTab;
        final View.OnLongClickListener action = tabLongActions.get(tab);
        if (action == null || gestureMoved || !isUsable(tab)) return;
        if (!action.onLongClick(tab)) return;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        finishGesture(true);
        consumeUntilUp = true;
    };

    public void setTabLongClickListener(View tab, View.OnLongClickListener action) {
        if (action == null) tabLongActions.remove(tab);
        else tabLongActions.put(tab, action);
        tab.setOnLongClickListener(action);
        tab.setLongClickable(action != null);
    }

    @Override
    public void onViewRemoved(View child) {
        tabLongActions.remove(child);
        if (grabbedTab != null) cancelTabGesture();
        if (overrideTab == child) overrideTab = null;
        if (lensTab == child) lensTab = null;
        super.onViewRemoved(child);
    }

    private boolean isUsable(View tab) {
        return tab != null && tab.getParent() == this && tab.getVisibility() == View.VISIBLE && tab.isEnabled();
    }

    private View tabAt(float x, float y) {
        final int edge = dp(4);
        if (x < getPaddingLeft() - edge || x > getWidth() - getPaddingRight() + edge
                || y < getPaddingTop() - edge || y > getHeight() - getPaddingBottom() + edge) {
            return null;
        }
        return findNearestVisibleChildByX(x, this);
    }

    private void startGesture(View tab, MotionEvent event) {
        grabbedTab = targetTab = tab;
        gesturePointer = event.getPointerId(0);
        touchDownX = event.getX();
        touchDownY = event.getY();
        gestureMoved = false;
        lensDragging = true;
        lensDragX = getCenterX(tab);
        AndroidUtilities.cancelRunOnUIThread(releaseOverride);
        overrideTab = null;
        if (lensEnabled) {
            lens.motion().setLifted(SharedConfig.animationsEnabled());
            moveLens(lensDragX, tab.getWidth());
        }
        checkPivot(this, touchDownX, touchDownY);
        animatorIsScaled.setValue(true, true);
        if (tabLongActions.containsKey(tab)) {
            AndroidUtilities.runOnUIThread(openHeldMenu, ViewConfiguration.getLongPressTimeout());
        }
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        invalidate();
    }

    private void moveGesture(float x, float y) {
        if (!gestureMoved && Math.hypot(x - touchDownX, y - touchDownY) > dp(HELD_MENU_SLOP_DP)) {
            gestureMoved = true;
            AndroidUtilities.cancelRunOnUIThread(openHeldMenu);
            if (!lensEnabled) {
                setFlatPill(true);
                moveLens(lensDragX, grabbedTab.getWidth());
            }
        }
        lensDragX = clampXToChildrenCenters(getCenterX(grabbedTab) + x - touchDownX, this);
        final View nearest = findNearestVisibleChildByX(x, this);
        if (nearest != null) targetTab = nearest;
        checkPivot(this, x, y);
        invalidate();
    }

    private void finishGesture(boolean cancelled) {
        if (grabbedTab == null) return;
        final View tab = targetTab;
        final boolean returned = gestureMoved && tab == findSelectedTab();
        AndroidUtilities.cancelRunOnUIThread(openHeldMenu);
        grabbedTab = targetTab = null;
        lensDragging = false;
        lensTab = null;
        lens.motion().setLifted(false);
        if (flatPill) AndroidUtilities.runOnUIThread(hideFlatPill, FLAT_PILL_HOLD);
        animatorIsScaled.setValue(false, true);
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
        invalidate();
        if (!cancelled && !returned && isUsable(tab)) {
            overrideTab = tab;
            AndroidUtilities.runOnUIThread(releaseOverride, OVERRIDE_HOLD);
            tab.performClick();
        }
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        return true;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) return true;
        final int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            cancelTabGesture();
            final View tab = tabAt(event.getX(), event.getY());
            if (tab != null) {
                startGesture(tab, event);
                return true;
            }
        }
        if (consumeUntilUp) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) consumeUntilUp = false;
            return true;
        }
        if (grabbedTab == null) return super.onTouchEvent(event);
        final int pointer = event.findPointerIndex(gesturePointer);
        switch (action) {
            case MotionEvent.ACTION_MOVE:
                if (pointer >= 0) moveGesture(event.getX(pointer), event.getY(pointer));
                break;
            case MotionEvent.ACTION_POINTER_UP:
                if (event.getActionIndex() == pointer) {
                    moveGesture(event.getX(pointer), event.getY(pointer));
                    finishGesture(false);
                    consumeUntilUp = true;
                }
                break;
            case MotionEvent.ACTION_UP:
                if (pointer >= 0) moveGesture(event.getX(pointer), event.getY(pointer));
                finishGesture(false);
                break;
            case MotionEvent.ACTION_CANCEL:
                finishGesture(true);
                break;
        }
        return true;
    }

    @Override
    public void setScaleY(float scaleY) {
        super.setScaleY(scaleY);
        checkLayerType();
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelTabGesture();
        setFlatPill(false);
        AndroidUtilities.cancelRunOnUIThread(releaseOverride);
        overrideTab = null;
        lens.discard();
        super.onDetachedFromWindow();
    }

    public void cancelTabGesture() {
        finishGesture(true);
        consumeUntilUp = false;
        animatorIsScaled.setValue(false, false);
    }

    @Override
    public void setScaleX(float scaleX) {
        super.setScaleX(scaleX);
        checkLayerType();
    }

    private void checkLayerType() {
        final int layerType = Math.abs(getScaleX() - 1f) < 0.0001f && Math.abs(getScaleY() - 1f) < 0.0001f ?
            View.LAYER_TYPE_NONE : View.LAYER_TYPE_HARDWARE;

        if (getLayerType() != layerType) {
            setLayerType(layerType, null);
            invalidate();
        }
    }


    private void checkPivot(View view, float x, float y) {
        float w = view.getWidth();
        float h = view.getHeight();

        if (w <= 0f || h <= 0f) {
            return;
        }

        float cx = w * 0.5f;
        float cy = h * 0.5f;

        float dx = x - cx;
        float dy = y - cy;

        float halfW = w * 0.5f;
        float halfH = h * 0.5f;

        float nx = dx / halfW;
        float ny = dy / halfH;

        float r = (float) Math.sqrt(nx * nx + ny * ny);

        float pivotX;
        float pivotY;

        if (r > 1e-4f) {
            float mappedR = 1.5f * r / (r + 0.5f);

            float scale = mappedR / r;
            pivotX = cx + dx * scale;
            pivotY = cy + dy * scale;
        } else {
            pivotX = cx;
            pivotY = cy;
        }

        pivotX = lerp(cx, pivotX, 1f);
        pivotY = lerp(cy, pivotY, 3f);

        view.setPivotX(pivotX);
        view.setPivotY(pivotY);
    }

    private static float clampXToChildrenCenters(float x, ViewGroup parent) {
        if (parent == null || parent.getChildCount() == 0) {
            return x;
        }

        float min = Float.MAX_VALUE;
        float max = -Float.MAX_VALUE;
        boolean found = false;

        for (int i = 0; i < parent.getChildCount(); i++) {
            View view = parent.getChildAt(i);
            if (view == null || view.getVisibility() != View.VISIBLE || !view.isEnabled()) {
                continue;
            }

            float centerX = view.getX() + view.getWidth() * 0.5f;

            if (centerX < min) min = centerX;
            if (centerX > max) max = centerX;

            found = true;
        }

        if (!found) {
            return x;
        }

        if (x < min) return min;
        if (x > max) return max;
        return x;
    }

    @Nullable
    private static View findNearestVisibleChildByX(float x, ViewGroup parent) {
        if (parent == null || parent.getChildCount() == 0) {
            return null;
        }

        View nearest = null;
        float nearestDistance = Float.MAX_VALUE;

        for (int i = 0; i < parent.getChildCount(); i++) {
            View view = parent.getChildAt(i);
            if (view == null || view.getVisibility() != View.VISIBLE || !view.isEnabled()) {
                continue;
            }

            float centerX = view.getX() + view.getWidth() * 0.5f;
            float distance = Math.abs(centerX - x);

            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = view;
            }
        }

        return nearest;
    }

    private static float getInterpolatedWidthByX(float x, ViewGroup parent) {
        if (parent == null || parent.getChildCount() == 0) {
            return 0f;
        }

        View left = null;
        View right = null;

        for (int i = 0; i < parent.getChildCount(); i++) {
            View view = parent.getChildAt(i);
            if (view == null || view.getVisibility() != View.VISIBLE) {
                continue;
            }

            float centerX = view.getX() + view.getWidth() * 0.5f;

            if (centerX <= x && (left == null || centerX > getCenterX(left))) {
                left = view;
            }

            if (centerX >= x && (right == null || centerX < getCenterX(right))) {
                right = view;
            }
        }

        if (left == null && right == null) {
            return 0f;
        }

        if (left == null) {
            return right.getWidth();
        }

        if (right == null) {
            return left.getWidth();
        }

        float leftX = getCenterX(left);
        float rightX = getCenterX(right);

        if (left == right || leftX == rightX) {
            return left.getWidth();
        }

        float ratio = (x - leftX) / (rightX - leftX);
        return lerp(left.getWidth(), right.getWidth(), ratio);
    }

    private static float getCenterX(View v) {
        return v.getX() + v.getWidth() * 0.5f;
    }
}
