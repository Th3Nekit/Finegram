/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.profile;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;

import java.util.function.BooleanSupplier;

public final class ProfileOpenTransition {
    private final View view;
    private final View photo;
    private final AnimatorSet animation = new AnimatorSet();
    private final BooleanSupplier owner;
    private final Runnable completion;
    private final float alpha, translationX, photoScaleX, photoScaleY;
    private final Runnable firstFrame = this::startAnimation;
    private boolean scheduled, finished, cancelled;

    public ProfileOpenTransition(View view, View photo, float distance, boolean reducedMotion,
                                 TimeInterpolator interpolator, TimeInterpolator photoInterpolator,
                                 BooleanSupplier owner, Runnable completion) {
        this.view = view;
        this.photo = photo;
        this.owner = owner;
        this.completion = completion;
        alpha = view.getAlpha();
        translationX = view.getTranslationX();
        photoScaleX = photo == null ? 1f : photo.getScaleX();
        photoScaleY = photo == null ? 1f : photo.getScaleY();
        ValueAnimator progress = ValueAnimator.ofFloat(0f, 1f);
        progress.setDuration(reducedMotion ? 0 : 300);
        progress.setInterpolator(interpolator);
        progress.addUpdateListener(value -> {
            if (finished) return;
            if (!owner.getAsBoolean()) {
                cancel();
                return;
            }
            float fraction = (float) value.getAnimatedValue();
            view.setAlpha(reducedMotion ? alpha : alpha * fraction);
            view.setTranslationX(reducedMotion ? translationX : translationX + distance * (1f - fraction));
        });
        if (photo != null && !reducedMotion) {
            ValueAnimator bloom = ValueAnimator.ofFloat(0f, 1f);
            bloom.setDuration(460);
            bloom.setInterpolator(photoInterpolator);
            bloom.addUpdateListener(value -> {
                if (finished) return;
                float scale = 1.06f - .06f * (float) value.getAnimatedValue();
                photo.setPivotX(photo.getWidth() / 2f);
                photo.setPivotY(0);
                photo.setScaleX(photoScaleX * scale);
                photo.setScaleY(photoScaleY * scale);
            });
            photo.setPivotX(photo.getWidth() / 2f);
            photo.setPivotY(0);
            photo.setScaleX(photoScaleX * 1.06f);
            photo.setScaleY(photoScaleY * 1.06f);
            animation.playTogether(progress, bloom);
        } else {
            animation.playTogether(progress);
        }
        animation.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animator) { finish(); }
            @Override public void onAnimationCancel(Animator animator) { cancelled = true; finish(); }
        });
        if (!reducedMotion) {
            view.setAlpha(0f);
            view.setTranslationX(translationX + distance);
        }
    }

    public static boolean isReducedMotion(View view, boolean requested) {
        if (requested) return true;
        PowerManager power = (PowerManager) view.getContext().getSystemService(Context.POWER_SERVICE);
        return power != null && power.isPowerSaveMode()
                || Settings.Global.getFloat(view.getContext().getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
                || Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled();
    }

    public AnimatorSet getAnimation() { return animation; }

    public boolean isCancelled() { return cancelled; }

    public void start() {
        if (scheduled || finished) return;
        scheduled = true;
        animation.start();
        if (finished) return;
        animation.pause();
        view.postOnAnimation(firstFrame);
    }

    private void startAnimation() {
        if (finished) return;
        if (!owner.getAsBoolean()) {
            cancel();
            return;
        }
        animation.resume();
    }

    public void cancel() {
        if (finished) return;
        cancelled = true;
        view.removeCallbacks(firstFrame);
        if (animation.isStarted()) animation.cancel();
        else finish();
    }

    private void finish() {
        if (finished) return;
        finished = true;
        view.removeCallbacks(firstFrame);
        view.setAlpha(alpha);
        view.setTranslationX(translationX);
        if (photo != null) {
            photo.setScaleX(photoScaleX);
            photo.setScaleY(photoScaleY);
        }
        completion.run();
    }
}
