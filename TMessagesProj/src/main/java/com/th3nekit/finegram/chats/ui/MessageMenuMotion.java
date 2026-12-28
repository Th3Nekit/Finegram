/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.chats.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.os.Build;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.Cells.ChatMessageCell;
import org.telegram.ui.Components.CubicBezierInterpolator;

import java.util.ArrayList;
import java.util.WeakHashMap;

public final class MessageMenuMotion {
    private static final long HOLD_COMPRESS_MS = 90;
    private static final long HOLD_MIN_MS = 200;

    public static boolean isEnabled() {
        return SharedConfig.animationsEnabled()
                && !AndroidUtilities.isAccessibilityTouchExplorationEnabled()
                && (Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled());
    }

    public static void prepare(View menu, View reactions, boolean outgoing) {
        cancel(menu);
        menu.setPivotX(outgoing ? menu.getMeasuredWidth() : menu.getMeasuredWidth() * 0.5f);
        menu.setPivotY(0);
        if (reactions != null) {
            cancel(reactions);
            reactions.setPivotX(outgoing ? reactions.getMeasuredWidth() : 0);
            reactions.setPivotY(reactions.getMeasuredHeight());
        }
        apply(menu, reactions, isEnabled() ? 0 : 1);
    }

    public static void apply(View menu, View reactions, float progress) {
        apply(menu, reactions, progress, 0f);
    }

    public static void apply(View menu, View reactions, float progress, float reactionsScrollY) {
        float p = Float.isNaN(progress) ? 0 : Math.max(0, Math.min(1, progress));
        menu.setAlpha(Math.min(1, p * 8.4f));
        menu.setScaleX(0.01f + 0.99f * p);
        menu.setScaleY(0.01f + 0.99f * p);
        menu.setTranslationY(0);
        if (reactions != null) {
            reactions.setAlpha(p);
            reactions.setScaleX(0.98f + 0.02f * p);
            reactions.setScaleY(0.98f + 0.02f * p);
            reactions.setTranslationY(reactionsScrollY * p + AndroidUtilities.dp(4) * (1 - p));
        }
    }

    public static long duration(float from, float to) {
        return Math.round((to > from ? 340 : 180) * Math.min(1, Math.abs(to - from)));
    }

    public static float spring(float fraction) {
        float t = Math.max(0, Math.min(1, fraction));
        double end = 1 - 11 * Math.exp(-10);
        return (float) ((1 - (1 + 10 * t) * Math.exp(-10 * t)) / end);
    }

    public static float liftScale(float progress, float from, int viewHeight, int viewportHeight) {
        if (!isEnabled()) return 1f;
        final float to = viewHeight <= 0 || viewportHeight <= 0 || viewHeight > viewportHeight * 0.55f ? 1f : 1.024f;
        float p = Float.isNaN(progress) ? 0f : Math.max(0f, Math.min(1f, progress));
        return from + (to - from) * spring(p);
    }

    public static float heldScale(View cell) {
        final Hold hold = holds.get(cell);
        return hold == null ? 1f : hold.scale;
    }

    public static void cancel(View menu) {
        menu.animate().cancel();
    }

    private static final class Hold {
        final ArrayList<View> cells = new ArrayList<>();
        Runnable pending;
        ValueAnimator animator;
        float scale = 1f;
        float height;

        void apply(float value) {
            scale = value;
            for (int i = 0; i < cells.size(); i++) {
                View cell = cells.get(i);
                cell.setScaleX(value);
                cell.setScaleY(value);
                if (cell.getParent() instanceof View) {
                    ((View) cell.getParent()).invalidate();
                }
            }
        }
    }

    private static final WeakHashMap<View, Hold> holds = new WeakHashMap<>();

    private static void collect(Hold hold, View cell) {
        hold.cells.add(cell);
        float left = 0, top = 0, right = cell.getMeasuredWidth(), bottom = cell.getMeasuredHeight();
        if (cell instanceof ChatMessageCell) {
            MessageObject.GroupedMessages group = ((ChatMessageCell) cell).getCurrentMessagesGroup();
            if (group != null && cell.getParent() instanceof ViewGroup) {
                ViewGroup list = (ViewGroup) cell.getParent();
                for (int i = 0; i < list.getChildCount(); i++) {
                    View child = list.getChildAt(i);
                    if (child != cell && child instanceof ChatMessageCell
                            && ((ChatMessageCell) child).getCurrentMessagesGroup() == group) {
                        hold.cells.add(child);
                    }
                }
            }
            left = top = Float.MAX_VALUE;
            right = bottom = -Float.MAX_VALUE;
            for (int i = 0; i < hold.cells.size(); i++) {
                ChatMessageCell item = (ChatMessageCell) hold.cells.get(i);
                float x = item.getLeft() - cell.getLeft();
                float y = item.getTop() - cell.getTop() + item.getPaddingTop();
                left = Math.min(left, x + item.getBackgroundDrawableLeft());
                top = Math.min(top, y + item.getBackgroundDrawableTop());
                right = Math.max(right, x + item.getBackgroundDrawableRight());
                bottom = Math.max(bottom, y + item.getBackgroundDrawableBottom());
            }
            if (right <= left) {
                left = 0;
                right = cell.getMeasuredWidth();
            }
            if (bottom <= top) {
                top = 0;
                bottom = cell.getMeasuredHeight();
            }
        }
        hold.height = bottom - top;
        for (int i = 0; i < hold.cells.size(); i++) {
            View item = hold.cells.get(i);
            item.setPivotX((left + right) * 0.5f + cell.getLeft() - item.getLeft());
            item.setPivotY((top + bottom) * 0.5f + cell.getTop() - item.getTop());
        }
    }

    public static void scaleHeld(Canvas canvas, View cell) {
        if (holds.isEmpty() || cell.getScaleX() == 1f) return;
        for (Hold hold : holds.values()) {
            if (hold.cells.contains(cell)) {
                canvas.scale(cell.getScaleX(), cell.getScaleY(), cell.getPivotX(), cell.getPivotY() - cell.getPaddingTop());
                return;
            }
        }
    }

    public static void beginHoldCompress(View cell) {
        if (cell == null || !isEnabled()) return;
        releaseHoldCompress(cell, true);
        Hold hold = new Hold();
        holds.put(cell, hold);
        hold.pending = () -> {
            hold.pending = null;
            if (holds.get(cell) != hold) return;
            if (!cell.isAttachedToWindow()) {
                holds.remove(cell);
                return;
            }
            collect(hold, cell);
            for (int i = 0; i < hold.cells.size(); i++) {
                hold.cells.get(i).animate().cancel();
            }
            animate(cell, hold, Math.max(0.968f, 1f - AndroidUtilities.dp(16) / Math.max(1f, hold.height)), HOLD_COMPRESS_MS);
        };
        AndroidUtilities.runOnUIThread(hold.pending, Math.max(HOLD_MIN_MS, ViewConfiguration.getLongPressTimeout() - HOLD_COMPRESS_MS));
    }

    public static void releaseHoldCompress(View cell, boolean immediate) {
        if (cell == null) return;
        Hold hold = holds.get(cell);
        if (hold == null) return;
        if (hold.pending != null) {
            AndroidUtilities.cancelRunOnUIThread(hold.pending);
            hold.pending = null;
        }
        if (hold.animator != null) {
            hold.animator.cancel();
            hold.animator = null;
        }
        if (immediate || !isEnabled() || Math.abs(hold.scale - 1f) < 0.001f) {
            hold.apply(1f);
            holds.remove(cell);
            return;
        }
        animate(cell, hold, 1f, 160);
    }

    private static void animate(View cell, Hold hold, float target, long duration) {
        ValueAnimator anim = ValueAnimator.ofFloat(hold.scale, target);
        hold.animator = anim;
        anim.setDuration(duration);
        anim.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        anim.addUpdateListener(a -> {
            if (hold.animator == a) {
                hold.apply((float) a.getAnimatedValue());
            }
        });
        anim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (hold.animator != animation) return;
                hold.animator = null;
                hold.apply(target);
                if (target == 1f && holds.get(cell) == hold) {
                    holds.remove(cell);
                }
            }
        });
        anim.start();
    }
}
