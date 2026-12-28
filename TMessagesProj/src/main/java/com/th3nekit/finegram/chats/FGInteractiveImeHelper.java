/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.chats;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Insets;
import android.os.Build;
import android.os.CancellationSignal;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.WindowInsetsAnimationControlListener;
import android.view.WindowInsetsAnimationController;
import android.view.WindowInsetsController;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;

import com.th3nekit.finegram.core.configs.FinegramChatsConfig;

import org.telegram.ui.Components.CubicBezierInterpolator;

public final class FGInteractiveImeHelper implements RecyclerView.OnItemTouchListener {

    private final View hostView;
    private final RecyclerView listView;
    private final int touchSlop;
    private Object controllerObj;
    private CancellationSignal pendingSignal;
    private VelocityTracker velocityTracker;
    private boolean requesting;
    private boolean tracking;
    private boolean draggingDown;
    private float startRawY;
    private float dragOriginRawY;
    private int currentImeBottom;
    private int maxImeBottom;
    private int minImeBottom;
    private float lastRawY;
    private ValueAnimator settleAnimator;

    public FGInteractiveImeHelper(View hostView, RecyclerView listView) {
        this.hostView = hostView;
        this.listView = listView;
        this.touchSlop = ViewConfiguration.get(hostView.getContext()).getScaledTouchSlop();
        if (listView != null) {
            listView.addOnItemTouchListener(this);
        }
    }

    public static boolean reachedKeyboard(View host, float rawY) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || host == null) return false;
        final WindowInsets insets = host.getRootWindowInsets();
        if (insets == null || !insets.isVisible(WindowInsets.Type.ime())) return false;
        final View root = host.getRootView();
        final int[] location = new int[2];
        root.getLocationOnScreen(location);
        final int keyboardTop = location[1] + root.getHeight() - insets.getInsets(WindowInsets.Type.ime()).bottom;
        return rawY >= keyboardTop - AndroidUtilities.dp(56);
    }

    @Override
    public boolean onInterceptTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || hostView == null) {
            return false;
        }
        if (!FinegramChatsConfig.INSTANCE.getInteractiveHideKeyboard()) {
            return false;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                WindowInsets insets = hostView.getRootWindowInsets();
                if (settleAnimator != null || insets == null || !insets.isVisible(WindowInsets.Type.ime())) {
                    resetTracking();
                    return false;
                }
                startRawY = e.getRawY();
                lastRawY = startRawY;
                dragOriginRawY = startRawY;
                draggingDown = false;
                if (velocityTracker == null) {
                    velocityTracker = VelocityTracker.obtain();
                } else {
                    velocityTracker.clear();
                }
                velocityTracker.addMovement(e);
                break;
            }
            case MotionEvent.ACTION_MOVE: {
                if (velocityTracker == null) {
                    return false;
                }
                velocityTracker.addMovement(e);
                float rawY = e.getRawY();
                lastRawY = rawY;
                float totalDown = rawY - startRawY;
                if (!draggingDown) {
                    if (totalDown > touchSlop * 1.5f && reachedKeyboard(hostView, rawY)) {
                        draggingDown = true;
                        dragOriginRawY = rawY;
                        beginControl();
                    }
                } else {
                    applyDrag(rawY - dragOriginRawY);
                }
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                float vy = 0f;
                if (velocityTracker != null) {
                    velocityTracker.addMovement(e);
                    velocityTracker.computeCurrentVelocity(1000);
                    vy = velocityTracker.getYVelocity();
                    velocityTracker.recycle();
                    velocityTracker = null;
                }
                if (draggingDown || tracking || requesting) {
                    endControl(e.getActionMasked() == MotionEvent.ACTION_UP && vy > 900f);
                }
                draggingDown = false;
                break;
            }
        }
        return false;
    }

    @Override
    public void onTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {
    }

    @Override
    public void onRequestDisallowInterceptTouchEvent(boolean disallowIntercept) {
    }

    private void beginControl() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || requesting || controllerObj != null) {
            return;
        }
        WindowInsetsController wic = hostView.getWindowInsetsController();
        if (wic == null) {
            return;
        }
        requesting = true;
        tracking = true;
        pendingSignal = new CancellationSignal();
        try {
            wic.controlWindowInsetsAnimation(
                    WindowInsets.Type.ime(),
                    -1L,
                    null,
                    pendingSignal,
                    new WindowInsetsAnimationControlListener() {
                        @Override
                        public void onReady(@NonNull WindowInsetsAnimationController controller, int types) {
                            requesting = false;
                            if (!tracking) {
                                try {
                                    controller.finish(true);
                                } catch (Throwable ignored) {
                                }
                                return;
                            }
                            controllerObj = controller;
                            minImeBottom = controller.getHiddenStateInsets().bottom;
                            maxImeBottom = controller.getShownStateInsets().bottom;
                            currentImeBottom = controller.getCurrentInsets().bottom;
                            dragOriginRawY = lastRawY;
                        }

                        @Override
                        public void onFinished(@NonNull WindowInsetsAnimationController controller) {
                            resetControllerState();
                        }

                        @Override
                        public void onCancelled(@Nullable WindowInsetsAnimationController controller) {
                            resetControllerState();
                        }
                    }
            );
        } catch (Throwable ignored) {
            resetControllerState();
        }
    }

    private void applyDrag(float downPx) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !tracking || controllerObj == null) {
            return;
        }
        if (maxImeBottom <= minImeBottom) {
            return;
        }
        WindowInsetsAnimationController controller = (WindowInsetsAnimationController) controllerObj;
        if (!controller.isReady() || controller.isFinished() || controller.isCancelled()) {
            resetControllerState();
            return;
        }
        int offset = Math.max(0, Math.round(downPx));
        int next = Math.max(minImeBottom, Math.min(maxImeBottom, maxImeBottom - offset));
        if (next == currentImeBottom) {
            return;
        }
        currentImeBottom = next;
        float shownFraction = (float) (currentImeBottom - minImeBottom) / (float) (maxImeBottom - minImeBottom);
        try {
            controller.setInsetsAndAlpha(Insets.of(0, 0, 0, currentImeBottom), 1f, shownFraction);
        } catch (Throwable ignored) {
            resetControllerState();
        }
    }

    private void endControl(boolean flingHide) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return;
        }
        tracking = false;
        if (requesting && pendingSignal != null) {
            try {
                pendingSignal.cancel();
            } catch (Throwable ignored) {
            }
            resetControllerState();
            return;
        }
        if (controllerObj != null) {
            WindowInsetsAnimationController controller = (WindowInsetsAnimationController) controllerObj;
            try {
                if (controller.isReady() && !controller.isFinished() && !controller.isCancelled()) {
                    float shownFraction = maxImeBottom > minImeBottom
                            ? (float) (currentImeBottom - minImeBottom) / (float) (maxImeBottom - minImeBottom)
                            : 1f;
                    boolean show = !flingHide && shownFraction > 0.72f;
                    settle(controller, show);
                    return;
                }
            } catch (Throwable ignored) {
            }
            resetControllerState();
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private void settle(WindowInsetsAnimationController controller, boolean show) {
        int target = show ? maxImeBottom : minImeBottom;
        int range = maxImeBottom - minImeBottom;
        if (range <= 0 || currentImeBottom == target) {
            finish(controller, show);
            return;
        }
        ValueAnimator animator = ValueAnimator.ofInt(currentImeBottom, target);
        settleAnimator = animator;
        animator.setDuration(90 + 130L * Math.abs(target - currentImeBottom) / range);
        animator.setInterpolator(CubicBezierInterpolator.EASE_OUT);
        animator.addUpdateListener(animation -> {
            if (controllerObj != controller) {
                return;
            }
            currentImeBottom = (int) animation.getAnimatedValue();
            try {
                if (controller.isReady() && !controller.isFinished() && !controller.isCancelled()) {
                    float fraction = (float) (currentImeBottom - minImeBottom) / range;
                    controller.setInsetsAndAlpha(Insets.of(0, 0, 0, currentImeBottom), 1f, fraction);
                }
            } catch (Throwable ignored) {
            }
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (settleAnimator == animation) {
                    settleAnimator = null;
                    finish(controller, show);
                }
            }
        });
        animator.start();
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private void finish(WindowInsetsAnimationController controller, boolean show) {
        try {
            if (controller.isReady() && !controller.isFinished() && !controller.isCancelled()) {
                controller.finish(show);
            }
        } catch (Throwable ignored) {
        }
        resetControllerState();
    }

    public void destroy() {
        if (settleAnimator != null) {
            ValueAnimator animator = settleAnimator;
            settleAnimator = null;
            animator.cancel();
        }
        if (listView != null) {
            listView.removeOnItemTouchListener(this);
        }
        resetTracking();
        if (pendingSignal != null) {
            try {
                pendingSignal.cancel();
            } catch (Throwable ignored) {
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && controllerObj != null) {
            try {
                WindowInsetsAnimationController c = (WindowInsetsAnimationController) controllerObj;
                if (c.isReady() && !c.isFinished() && !c.isCancelled()) {
                    c.finish(true);
                }
            } catch (Throwable ignored) {
            }
        }
        resetControllerState();
    }

    private void resetTracking() {
        tracking = false;
        draggingDown = false;
        if (velocityTracker != null) {
            velocityTracker.recycle();
            velocityTracker = null;
        }
    }

    private void resetControllerState() {
        controllerObj = null;
        pendingSignal = null;
        requesting = false;
        tracking = false;
        currentImeBottom = 0;
        maxImeBottom = 0;
        minImeBottom = 0;
    }
}
