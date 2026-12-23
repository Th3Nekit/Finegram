/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.multichat;

import android.content.Context;
import android.animation.ValueAnimator;
import android.view.Gravity;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.telegram.messenger.SharedConfig;
import android.graphics.Rect;
import android.os.Bundle;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.inset.WindowAnimatedInsetsProvider;

public final class SplitChatHostView extends ViewGroup implements WindowAnimatedInsetsProvider.Listener {
    private final SplitChatFragment host;
    private final Divider divider;
    private View top, bottom;
    private WindowInsetsCompat insets;
    private int ime, effectiveIme, left, right, systemTop, systemBottom, topInset;
    private final Rect visibleFrame = new Rect();
    private final int[] location = new int[2];
    private float ratio = .5f;
    private ValueAnimator resizeAnimation;
    private WindowAnimatedInsetsProvider provider;

    public SplitChatHostView(Context context, SplitChatFragment host) {
        super(context);
        this.host = host;
        setClipChildren(true);
        setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        divider = new Divider(context);
        addView(divider);
        ViewCompat.setOnApplyWindowInsetsListener(this, (view, value) -> {
            applyInsets(value);
            return WindowInsetsCompat.CONSUMED;
        });
    }

    private void applyInsets(WindowInsetsCompat value) {
        insets = value;
        Insets bars = value.getInsets(WindowInsetsCompat.Type.navigationBars() | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.statusBars());
        Insets cutout = value.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars() | WindowInsetsCompat.Type.displayCutout());
        left = bars.left; right = bars.right; systemBottom = bars.bottom;
        systemTop = Math.max(bars.top, cutout.top);
        int nextIme = Math.max(0, value.getInsets(WindowInsetsCompat.Type.ime()).bottom - systemBottom);
        if (ime != nextIme) { stopResize(); divider.cancelGesture(); }
        ime = nextIme;
        requestLayout();
    }

    public void setPanes(View first, View second) {
        top = first; bottom = second;
        for (View pane : new View[]{top, bottom}) {
            if (pane.getParent() == this) continue;
            if (pane.getParent() instanceof ViewGroup) ((ViewGroup)pane.getParent()).removeView(pane);
            addView(pane);
        }
        divider.bringToFront();
        requestLayout();
    }

    public float getRatio() { return ratio; }
    public void setRatio(float value) {
        ratio = Float.isNaN(value) ? .5f : Math.max(0, Math.min(1, value));
        requestLayout();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec), height = MeasureSpec.getSize(heightSpec);
        setMeasuredDimension(width, height);
        getWindowVisibleDisplayFrame(visibleFrame);
        getLocationOnScreen(location);
        topInset = Math.max(systemTop, Math.max(0, AndroidUtilities.statusBarHeight - location[1]));
        int contentHeight = Math.max(0, height - topInset - systemBottom);
        effectiveIme = visibleFrame.bottom > 0 ? SplitChatGeometry.imeOverlap(location[1] + topInset, contentHeight, visibleFrame.bottom, ime) : ime;
        int childWidth = Math.max(0, width - left - right);
        divider.measure(MeasureSpec.makeMeasureSpec(childWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(Math.max(0, contentHeight - effectiveIme), MeasureSpec.AT_MOST));
        int[] panes = SplitChatGeometry.layout(contentHeight, effectiveIme, host.activePane(), ratio, divider.getMeasuredHeight(), AndroidUtilities.dp(192), AndroidUtilities.dp(56));
        boolean topContent = panes[0] >= AndroidUtilities.dp(192);
        boolean bottomContent = Math.max(0, panes[2] - effectiveIme) >= AndroidUtilities.dp(192);
        host.setContentVisibility(topContent, bottomContent);
        if (top instanceof SplitChatPaneView) ((SplitChatPaneView)top).setViewport(0, !topContent && host.activePane() != 0);
        if (bottom instanceof SplitChatPaneView) ((SplitChatPaneView)bottom).setViewport(0, !bottomContent && host.activePane() != 1);
        if (top != null) top.measure(MeasureSpec.makeMeasureSpec(childWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(panes[0], MeasureSpec.EXACTLY));
        divider.measure(MeasureSpec.makeMeasureSpec(childWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(panes[1], MeasureSpec.EXACTLY));
        if (bottom != null) bottom.measure(MeasureSpec.makeMeasureSpec(childWidth, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(Math.max(0, panes[2] - effectiveIme), MeasureSpec.EXACTLY));

    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        if (top == null || bottom == null) return;
        int width = Math.max(left, getWidth() - right);
        int y = topInset;
        top.layout(left, y, width, y + top.getMeasuredHeight());
        y += top.getMeasuredHeight();
        divider.layout(left, y, width, y + divider.getMeasuredHeight());
        y += divider.getMeasuredHeight();
        bottom.layout(left, y, width, y + bottom.getMeasuredHeight());
        dispatchInsets();
    }

    private void dispatchInsets() {
        if (insets == null) return;
        for (View pane : new View[]{top, bottom}) {
            if (pane == null) continue;
            WindowInsetsCompat local = WindowAnimatedInsetsProvider.calculateWindowInsets(insets, pane, this);
            if (local == null) continue;
            local = new WindowInsetsCompat.Builder(local)
                    .setInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout(), Insets.NONE)
                    .setInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout(), Insets.NONE).build();
            ViewCompat.dispatchApplyWindowInsets(pane, local);
        }
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN && top != null && bottom != null) {
            if (event.getY() < divider.getTop()) {
                if (!host.activate(0)) return true;
            } else if (event.getY() >= divider.getBottom()) {
                if (!host.activate(1)) return true;
            }
        }
        return super.dispatchTouchEvent(event);
    }

    public void attachInsetsProvider(WindowAnimatedInsetsProvider value) {
        if (provider == value) return;
        if (provider != null) provider.unsubscribeFromWindowInsetsAnimation(this);
        provider = value;
        if (provider != null) provider.subscribeToWindowInsetsAnimation(this);
    }

    @Override public View getAnimatedInsetsTargetView() { return this; }
    @Override public void onAnimatedInsetsChanged(View view, WindowInsetsCompat value) {
        if (value == null) return;
        applyInsets(value);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (getContext() instanceof org.telegram.ui.LaunchActivity) attachInsetsProvider(((org.telegram.ui.LaunchActivity)getContext()).getRootAnimatedInsetsListener());
        ViewCompat.requestApplyInsets(this);
    }

    @Override protected void onDetachedFromWindow() {
        stopResize();
        divider.cancelGesture();
        attachInsetsProvider(null);
        super.onDetachedFromWindow();
    }

    public void updateControls(int active) { divider.update(active); }

    public void stopResize() {
        if (resizeAnimation != null) { resizeAnimation.cancel(); resizeAnimation = null; }
    }

    public void balance() { animateRatio(.5f); }

    private void animateRatio(float target) {
        stopResize();
        if (!SharedConfig.animationsEnabled() || LiteMode.isPowerSaverApplied()
                || Settings.Global.getFloat(getContext().getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f) {
            setRatio(target); return;
        }
        resizeAnimation = ValueAnimator.ofFloat(ratio, target);
        resizeAnimation.setDuration(200);
        resizeAnimation.setInterpolator(new android.view.animation.DecelerateInterpolator());
        resizeAnimation.addUpdateListener(animation -> setRatio((float)animation.getAnimatedValue()));
        resizeAnimation.start();
    }

    private void settle() {
        int content = Math.max(0, getHeight() - topInset - systemBottom - effectiveIme - divider.getHeight());
        float min = content == 0 ? .5f : Math.min(.5f, AndroidUtilities.dp(192) / (float) content);
        float target = Math.max(min, Math.min(1 - min, ratio));
        if (Math.abs(target - .5f) < .04f) target = .5f;
        animateRatio(target);
    }

    private final class Divider extends LinearLayout {
        private final TextView first, second, resize;
        private float startY, startRatio;
        private boolean dragged, cancelled;
        Divider(Context context) {
            super(context);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(AndroidUtilities.dp(48));
            setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
            first = control(R.string.FG_ChatMode_Top);
            second = control(R.string.FG_ChatMode_Bottom);
            resize = new TextView(context) {
                @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(info);
                    info.setClassName("android.widget.SeekBar");
                    info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_FLOAT, 0, 1, ratio));
                    info.addAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
                    info.addAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
                }
                @Override public boolean performAccessibilityAction(int action, Bundle args) {
                    if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD || action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
                        stopResize(); setRatio(ratio + (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? .05f : -.05f)); settle(); return true;
                    }
                    return super.performAccessibilityAction(action, args);
                }
            };
            style(resize);
            resize.setText(LocaleController.getString(R.string.FG_ChatMode_Controls));
            resize.setContentDescription(LocaleController.getString(R.string.FG_ChatMode_Divider));
            first.setOnClickListener(view -> host.activate(0));
            second.setOnClickListener(view -> host.activate(1));
            resize.setOnClickListener(view -> host.showPaneMenu());
            resize.setOnTouchListener((view,event) -> drag(event));
            addView(first, new LinearLayout.LayoutParams(0, -2, 1));
            addView(resize, new LinearLayout.LayoutParams(0, -2, 2));
            addView(second, new LinearLayout.LayoutParams(0, -2, 1));
            update(host.activePane());
        }
        private TextView control(int label) {
            TextView view = new TextView(getContext()); style(view);
            view.setText(LocaleController.getString(label)); return view;
        }
        private void style(TextView view) {
            view.setTextSize(13); view.setGravity(Gravity.CENTER);
            view.setPadding(AndroidUtilities.dp(4), AndroidUtilities.dp(6), AndroidUtilities.dp(4), AndroidUtilities.dp(6));
            view.setMinHeight(AndroidUtilities.dp(48)); view.setMinWidth(AndroidUtilities.dp(48));
            view.setFocusable(true); view.setMaxLines(2);
            view.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
            view.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector)));
        }
        void update(int active) {
            first.setSelected(active == 0); second.setSelected(active == 1);
            first.setTextColor(Theme.getColor(active == 0 ? Theme.key_windowBackgroundWhiteBlueText : Theme.key_windowBackgroundWhiteBlackText));
            second.setTextColor(Theme.getColor(active == 1 ? Theme.key_windowBackgroundWhiteBlueText : Theme.key_windowBackgroundWhiteBlackText));
        }
        void cancelGesture() { cancelled = true; dragged = false; }
        private boolean drag(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                stopResize();
                startY = event.getRawY(); startRatio = ratio; dragged = false; cancelled = false;
                getParent().requestDisallowInterceptTouchEvent(true); return true;
            }
            if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
                if (cancelled) return true;
                float y = event.getRawY();
                int content = Math.max(1, SplitChatHostView.this.getHeight() - topInset - systemBottom - effectiveIme - getHeight());
                if (Math.abs(y - startY) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) dragged = true;
                if (dragged) {
                    float limit = Math.min(.5f, AndroidUtilities.dp(192) / (float)content);
                    setRatio(Math.max(limit, Math.min(1 - limit, startRatio + (y - startY) / content)));
                }
                return true;
            }
            if (event.getActionMasked() == MotionEvent.ACTION_UP || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                getParent().requestDisallowInterceptTouchEvent(false);
                if (!cancelled) {
                    if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) { setRatio(startRatio); stopResize(); }
                    else if (dragged) settle();
                    else resize.performClick();
                }
                cancelGesture(); return true;
            }
            return true;
        }
    }
}
