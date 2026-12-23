/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.chats.ui;

import android.animation.ValueAnimator;
import android.os.Build;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.SharedConfig;

public final class MessageMenuMotion {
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

    public static float liftScale(float progress, int viewHeight, int viewportHeight) {
        if (!isEnabled() || viewHeight <= 0 || viewportHeight <= 0 || viewHeight > viewportHeight * 0.55f) {
            return 1f;
        }
        float p = Float.isNaN(progress) ? 0f : Math.max(0f, Math.min(1f, progress));
        return 1f + 0.024f * spring(p);
    }

    public static void cancel(View menu) {
        menu.animate().cancel();
    }

    private static final java.util.WeakHashMap<View, ValueAnimator> holdAnimators = new java.util.WeakHashMap<>();

    private static void invalidateCellParent(View cell) {
        if (cell instanceof org.telegram.ui.Cells.ChatMessageCell
                && ((org.telegram.ui.Cells.ChatMessageCell) cell).drawBackgroundInParent()
                && cell.getParent() instanceof View) {
            ((View) cell.getParent()).invalidate();
        }
    }

    private static void applyBubblePivot(View cell) {
        float px = cell.getMeasuredWidth() * 0.5f;
        float py = cell.getMeasuredHeight() * 0.5f;
        if (cell instanceof org.telegram.ui.Cells.ChatMessageCell) {
            org.telegram.ui.Cells.ChatMessageCell msgCell = (org.telegram.ui.Cells.ChatMessageCell) cell;
            int left = msgCell.getBackgroundDrawableLeft();
            int right = msgCell.getBackgroundDrawableRight();
            int top = msgCell.getBackgroundDrawableTop();
            int bottom = msgCell.getBackgroundDrawableBottom();
            if (right > left) {
                px = (left + right) * 0.5f;
            }
            if (bottom > top) {
                py = cell.getPaddingTop() + (top + bottom) * 0.5f;
            }
        }
        cell.setPivotX(px);
        cell.setPivotY(py);
    }

    public static void beginHoldCompress(View cell) {
        if (cell == null || !isEnabled()) return;
        if (cell instanceof org.telegram.ui.Cells.ChatMessageCell
                && ((org.telegram.ui.Cells.ChatMessageCell) cell).getCurrentMessagesGroup() != null) {
            return;
        }
        ValueAnimator prev = holdAnimators.remove(cell);
        if (prev != null) prev.cancel();
        cell.animate().cancel();
        applyBubblePivot(cell);
        ValueAnimator anim = ValueAnimator.ofFloat(cell.getScaleX(), 0.968f);
        anim.setStartDelay(75);
        anim.setDuration(220);
        anim.setInterpolator(org.telegram.ui.Components.CubicBezierInterpolator.EASE_OUT_QUINT);
        anim.addUpdateListener(a -> {
            float s = (float) a.getAnimatedValue();
            cell.setScaleX(s);
            cell.setScaleY(s);
            invalidateCellParent(cell);
        });
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (holdAnimators.get(cell) == animation) {
                    holdAnimators.remove(cell);
                }
            }
        });
        holdAnimators.put(cell, anim);
        anim.start();
    }

    public static void releaseHoldCompress(View cell, boolean immediate) {
        if (cell == null) return;
        ValueAnimator prev = holdAnimators.remove(cell);
        if (prev != null) prev.cancel();
        cell.animate().cancel();
        if (immediate || !isEnabled() || Math.abs(cell.getScaleX() - 1f) < 0.001f) {
            cell.setScaleX(1f);
            cell.setScaleY(1f);
            invalidateCellParent(cell);
            return;
        }
        ValueAnimator anim = ValueAnimator.ofFloat(cell.getScaleX(), 1f);
        anim.setDuration(160);
        anim.setInterpolator(org.telegram.ui.Components.CubicBezierInterpolator.EASE_OUT_QUINT);
        anim.addUpdateListener(a -> {
            float s = (float) a.getAnimatedValue();
            cell.setScaleX(s);
            cell.setScaleY(s);
            invalidateCellParent(cell);
        });
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (holdAnimators.get(cell) == animation) {
                    holdAnimators.remove(cell);
                }
                cell.setScaleX(1f);
                cell.setScaleY(1f);
                invalidateCellParent(cell);
            }
        });
        holdAnimators.put(cell, anim);
        anim.start();
    }
}
