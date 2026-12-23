/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.helpers.ui;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;

public final class FGMediaGridPinch {

    private static final String KEY_EMOJI_DP = "FG_PinchEmojiDp";
    private static final String KEY_STICKER_DP = "FG_PinchStickerDp";
    private static final String KEY_GIF_DP = "FG_PinchGifDp";

    private static final int EMOJI_MIN_DP = 34;
    private static final int EMOJI_MAX_DP = 68;
    private static final int STICKER_MIN_DP = 52;
    private static final int STICKER_MAX_DP = 116;
    private static final int GIF_MIN_DP = 68;
    private static final int GIF_MAX_DP = 152;

    private final ScaleGestureDetector detector;
    private final String key;
    private final int minDp;
    private final int maxDp;
    private final int defaultDp;
    private final View targetView;
    private final Runnable onChanged;
    private float currentDp;
    private int lastAppliedDp;
    private boolean scaling;

    public FGMediaGridPinch(Context context, View targetView, String key, int defaultDp, int minDp, int maxDp, Runnable onChanged) {
        this.targetView = targetView;
        this.key = key;
        this.defaultDp = defaultDp;
        this.minDp = minDp;
        this.maxDp = maxDp;
        this.onChanged = onChanged;
        this.lastAppliedDp = readDp(key, defaultDp, minDp, maxDp);
        this.currentDp = lastAppliedDp;
        this.detector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScaleBegin(ScaleGestureDetector d) {
                scaling = true;
                currentDp = readDp(key, defaultDp, minDp, maxDp);
                lastAppliedDp = Math.round(currentDp);
                return true;
            }

            @Override
            public boolean onScale(ScaleGestureDetector d) {
                float factor = d.getScaleFactor();
                if (!Float.isFinite(factor) || factor <= 0.1f) {
                    return false;
                }
                currentDp = Math.max(minDp, Math.min(maxDp, currentDp * factor));
                int rounded = Math.round(currentDp);
                if (Math.abs(rounded - lastAppliedDp) >= 3) {
                    lastAppliedDp = rounded;
                    saveDp(key, rounded);
                    if (targetView != null) {
                        targetView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
                    }
                    if (onChanged != null) {
                        onChanged.run();
                    }
                }
                return true;
            }

            @Override
            public void onScaleEnd(ScaleGestureDetector d) {
                scaling = false;
                int rounded = Math.max(minDp, Math.min(maxDp, Math.round(currentDp)));
                if (rounded != lastAppliedDp) {
                    lastAppliedDp = rounded;
                    saveDp(key, rounded);
                    if (onChanged != null) {
                        onChanged.run();
                    }
                }
            }
        });
    }

    public boolean onTouch(MotionEvent event) {
        if (event == null) {
            return false;
        }
        if (event.getPointerCount() >= 2 || scaling) {
            detector.onTouchEvent(event);
            if (event.getActionMasked() == MotionEvent.ACTION_UP || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                scaling = false;
            }
            return scaling || event.getPointerCount() >= 2;
        }
        return false;
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("mainconfig", Activity.MODE_PRIVATE);
    }

    private static int readDp(String key, int def, int min, int max) {
        int val = prefs().getInt(key, def);
        return Math.max(min, Math.min(max, val));
    }

    private static void saveDp(String key, int val) {
        prefs().edit().putInt(key, val).apply();
    }

    public static int emojiCellDp() {
        return readDp(KEY_EMOJI_DP, AndroidUtilities.isTablet() ? 60 : 45, EMOJI_MIN_DP, EMOJI_MAX_DP);
    }

    public static int stickerCellDp() {
        return readDp(KEY_STICKER_DP, 72, STICKER_MIN_DP, STICKER_MAX_DP);
    }

    public static int gifRowDp() {
        return readDp(KEY_GIF_DP, 100, GIF_MIN_DP, GIF_MAX_DP);
    }

    public static FGMediaGridPinch forEmoji(Context context, View view, Runnable onChanged) {
        return new FGMediaGridPinch(context, view, KEY_EMOJI_DP, AndroidUtilities.isTablet() ? 60 : 45, EMOJI_MIN_DP, EMOJI_MAX_DP, onChanged);
    }

    public static FGMediaGridPinch forStickers(Context context, View view, Runnable onChanged) {
        return new FGMediaGridPinch(context, view, KEY_STICKER_DP, 72, STICKER_MIN_DP, STICKER_MAX_DP, onChanged);
    }

    public static FGMediaGridPinch forGifs(Context context, View view, Runnable onChanged) {
        return new FGMediaGridPinch(context, view, KEY_GIF_DP, 100, GIF_MIN_DP, GIF_MAX_DP, onChanged);
    }
}
