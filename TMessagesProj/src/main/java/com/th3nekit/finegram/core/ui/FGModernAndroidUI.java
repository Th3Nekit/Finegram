/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui;

import android.app.Notification;
import android.content.Context;
import android.os.Build;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.th3nekit.finegram.core.configs.FinegramChatsConfig;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.Theme;

public final class FGModernAndroidUI {

    public static final int SEMANTIC_INFO = 0;
    public static final int SEMANTIC_POSITIVE = 1;
    public static final int SEMANTIC_WARNING = 2;

    private FGModernAndroidUI() {
    }

    public static int getNotificationAccentColor() {
        try {
            int color = Theme.getColor(Theme.key_featuredStickers_addButton);
            if ((color & 0x00FFFFFF) != 0) {
                return 0xFF000000 | (color & 0x00FFFFFF);
            }
        } catch (Throwable ignored) {
        }
        return 0xFF3390EC;
    }

    public static void applyPromotedOngoing(@Nullable Notification.Builder builder, @Nullable String shortCriticalText) {
        if (Build.VERSION.SDK_INT < 36 || builder == null) {
            return;
        }
        try {
            builder.getExtras().putBoolean(NotificationCompat.EXTRA_REQUEST_PROMOTED_ONGOING, true);
            if (!TextUtils.isEmpty(shortCriticalText)) {
                builder.setShortCriticalText(shortCriticalText);
            } else {
                builder.setShortCriticalText(null);
            }
        } catch (Throwable ignored) {
        }
    }

    public static void applyLiveUpdateProgress(
            @Nullable Notification.Builder builder,
            int max,
            int progress,
            boolean indeterminate,
            @Nullable String shortCriticalText,
            int semanticKind
    ) {
        if (Build.VERSION.SDK_INT < 36 || builder == null) {
            return;
        }
        try {
            applyPromotedOngoing(builder, indeterminate ? null : shortCriticalText);
            int safeMax = Math.max(1, max);
            int safeProgress = Math.max(0, Math.min(safeMax, progress));
            Notification.ProgressStyle.Segment segment = new Notification.ProgressStyle.Segment(safeMax);
            if (Build.VERSION.SDK_INT >= 37) {
                String fieldName = semanticKind == SEMANTIC_POSITIVE
                        ? "SEMANTIC_STYLE_POSITIVE"
                        : (semanticKind == SEMANTIC_WARNING ? "SEMANTIC_STYLE_WARNING" : "SEMANTIC_STYLE_INFO");
                try {
                    int semanticValue = Notification.class.getField(fieldName).getInt(null);
                    segment.getClass().getMethod("setSemanticStyle", int.class).invoke(segment, semanticValue);
                } catch (ReflectiveOperationException | LinkageError ignored) {
                }
            }
            builder.setStyle(new Notification.ProgressStyle()
                    .addProgressSegment(segment)
                    .setProgress(safeProgress)
                    .setProgressIndeterminate(indeterminate)
                    .setStyledByProgress(true));
        } catch (Throwable ignored) {
        }
    }

    public static boolean isCrossWindowBlurSupported(@Nullable Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || context == null || !SharedConfig.chatBlurEnabled()) {
            return false;
        }
        try {
            WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
            return wm != null && wm.isCrossWindowBlurEnabled();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void applyWindowBlurBehind(@Nullable Window window, int radiusPx) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || window == null) {
            return;
        }
        try {
            WindowManager.LayoutParams params = window.getAttributes();
            if (params == null) {
                return;
            }
            int clamped = Math.max(0, radiusPx);
            boolean hadFlag = (params.flags & WindowManager.LayoutParams.FLAG_BLUR_BEHIND) != 0;
            if (clamped == 0 && !hadFlag) {
                return;
            }
            if (clamped > 0) {
                if (!hadFlag) {
                    params.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
                }
                params.setBlurBehindRadius(clamped);
            } else {
                params.flags &= ~WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
                params.setBlurBehindRadius(0);
            }
            window.setAttributes(params);
        } catch (Throwable ignored) {
        }
    }

    public static void hapticToggle(@Nullable View view, boolean checked) {
        if (view == null || FinegramChatsConfig.INSTANCE.getDisableVibration()) {
            return;
        }
        try {
            int constant = Build.VERSION.SDK_INT >= 34
                    ? (checked ? HapticFeedbackConstants.TOGGLE_ON : HapticFeedbackConstants.TOGGLE_OFF)
                    : HapticFeedbackConstants.KEYBOARD_TAP;
            view.performHapticFeedback(constant, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
        } catch (Throwable ignored) {
        }
    }

    public static void hapticSegmentTick(@Nullable View view, boolean frequent) {
        if (view == null || FinegramChatsConfig.INSTANCE.getDisableVibration()) {
            return;
        }
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                int constant = frequent
                        ? HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
                        : HapticFeedbackConstants.SEGMENT_TICK;
                view.performHapticFeedback(constant, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
            } else if (!frequent) {
                AndroidUtilities.vibrateCursor(view);
            }
        } catch (Throwable ignored) {
        }
    }
}
