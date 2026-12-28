/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.profile;

import android.view.View;
import android.view.animation.AnimationUtils;

import com.th3nekit.finegram.core.configs.FinegramPlayerConfig;

import org.telegram.messenger.LiteMode;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.Utilities;

public final class FGAvatarDance implements Runnable {

    private static final float AMOUNT = 0.1f;
    private static final float FALL_MS = 260f;
    private static final float SPEED = 24f;

    private final View host;
    private final Utilities.CallbackReturn<Void, Boolean> playing;
    private final Utilities.Callback<Float> scale;
    private boolean running;
    private long last;
    private float held, level, velocity;

    public FGAvatarDance(View host, Utilities.CallbackReturn<Void, Boolean> playing, Utilities.Callback<Float> scale) {
        this.host = host;
        this.playing = playing;
        this.scale = scale;
    }

    public void start() {
        if (running || !allowed()) return;
        running = true;
        last = 0;
        host.postOnAnimation(this);
    }

    private boolean allowed() {
        return FinegramPlayerConfig.INSTANCE.getProfileDance() && host.isAttachedToWindow()
                && host.getWindowVisibility() == View.VISIBLE && playing.run(null)
                && SharedConfig.animationsEnabled() && !LiteMode.isPowerSaverApplied();
    }

    @Override
    public void run() {
        final long now = AnimationUtils.currentAnimationTimeMillis();
        final float passed = last == 0 ? 16f : Math.max(0, Math.min(50, now - last));
        last = now;
        final boolean dancing = allowed();
        final float target = dancing ? MediaController.getInstance().getMusicBeat() : 0f;
        held = Math.max(target, held * (float) Math.exp(-passed / FALL_MS));
        final float seconds = passed / 1000f, decay = (float) Math.exp(-SPEED * seconds);
        final float distance = level - held, push = (velocity + SPEED * distance) * seconds;
        level = Math.max(0f, held + (distance + push) * decay);
        velocity = (velocity - SPEED * push) * decay;
        if (!dancing && level < 0.004f || !host.isAttachedToWindow()) {
            held = level = velocity = 0f;
            running = false;
        }
        scale.run(level * AMOUNT);
        if (running) host.postOnAnimation(this);
    }
}
