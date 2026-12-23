/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.helpers.ui;

import android.os.Build;
import android.view.View;
import android.window.BackEvent;
import android.window.OnBackAnimationCallback;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import androidx.annotation.NonNull;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.Components.CubicBezierInterpolator;

public final class FGPredictiveBackHelper {

    public static final class Handle {
        private final OnBackInvokedDispatcher dispatcher;
        private final OnBackInvokedCallback callback;

        Handle(OnBackInvokedDispatcher dispatcher, OnBackInvokedCallback callback) {
            this.dispatcher = dispatcher;
            this.callback = callback;
        }

        public void detach() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && dispatcher != null && callback != null) {
                try {
                    dispatcher.unregisterOnBackInvokedCallback(callback);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private FGPredictiveBackHelper() {
    }

    public static Handle attachSheet(OnBackInvokedDispatcher dispatcher, View sheetView, Runnable onCommit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || dispatcher == null || sheetView == null) {
            return null;
        }
        OnBackAnimationCallback cb = new OnBackAnimationCallback() {
            @Override
            public void onBackStarted(@NonNull BackEvent backEvent) {
                sheetView.animate().cancel();
                sheetView.setPivotX(sheetView.getWidth() * 0.5f);
                sheetView.setPivotY(sheetView.getHeight());
            }

            @Override
            public void onBackProgressed(@NonNull BackEvent backEvent) {
                float p = Math.max(0f, Math.min(1f, backEvent.getProgress()));
                float eased = CubicBezierInterpolator.EASE_OUT_QUINT.getInterpolation(p);
                float scale = 1f - 0.08f * eased;
                sheetView.setScaleX(scale);
                sheetView.setScaleY(scale);
                sheetView.setTranslationY(AndroidUtilities.dp(32) * eased);
            }

            @Override
            public void onBackCancelled() {
                sheetView.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .translationY(0f)
                        .setDuration(220)
                        .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
                        .start();
            }

            @Override
            public void onBackInvoked() {
                sheetView.setScaleX(1f);
                sheetView.setScaleY(1f);
                sheetView.setTranslationY(0f);
                if (onCommit != null) {
                    onCommit.run();
                }
            }
        };
        try {
            dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb);
            return new Handle(dispatcher, cb);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static Handle attachCard(OnBackInvokedDispatcher dispatcher, View cardView, Runnable onCommit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || dispatcher == null || cardView == null) {
            return null;
        }
        OnBackAnimationCallback cb = new OnBackAnimationCallback() {
            @Override
            public void onBackStarted(@NonNull BackEvent backEvent) {
                cardView.animate().cancel();
                cardView.setPivotX(cardView.getWidth() * 0.5f);
                cardView.setPivotY(cardView.getHeight() * 0.5f);
            }

            @Override
            public void onBackProgressed(@NonNull BackEvent backEvent) {
                float p = Math.max(0f, Math.min(1f, backEvent.getProgress()));
                float eased = CubicBezierInterpolator.EASE_OUT_QUINT.getInterpolation(p);
                float scale = 1f - 0.12f * eased;
                float dir = backEvent.getSwipeEdge() == BackEvent.EDGE_LEFT ? 1f : -1f;
                cardView.setScaleX(scale);
                cardView.setScaleY(scale);
                cardView.setTranslationX(dir * AndroidUtilities.dp(24) * eased);
            }

            @Override
            public void onBackCancelled() {
                cardView.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .translationX(0f)
                        .setDuration(220)
                        .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
                        .start();
            }

            @Override
            public void onBackInvoked() {
                cardView.setScaleX(1f);
                cardView.setScaleY(1f);
                cardView.setTranslationX(0f);
                if (onCommit != null) {
                    onCommit.run();
                }
            }
        };
        try {
            dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb);
            return new Handle(dispatcher, cb);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
