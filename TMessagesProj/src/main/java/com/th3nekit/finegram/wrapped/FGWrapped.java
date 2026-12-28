/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.wrapped;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;

import java.lang.ref.WeakReference;
import java.text.SimpleDateFormat;
import java.util.Calendar;

public final class FGWrapped {

    private static WeakReference<Dialog> activeDialog;

    private FGWrapped() {
    }

    public static void open(Activity activity, int account) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        int[] previous = FGWrappedStats.previousMonth();
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(previous[0], previous[1], 1);
        SimpleDateFormat format = new SimpleDateFormat("LLLL", LocaleController.getInstance().getCurrentLocale());
        String previousName = capitalize(format.format(calendar.getTime()));
        String currentName = capitalize(format.format(Calendar.getInstance().getTime()));
        int year = FGWrappedStats.wrappedYear(Calendar.getInstance());
        int[] periods = {FGWrappedStats.PERIOD_PREVIOUS_MONTH, FGWrappedStats.PERIOD_CURRENT_MONTH, FGWrappedStats.PERIOD_YEAR};
        CharSequence[] items = {
                withProgress(previousName, account, periods[0]),
                withProgress(LocaleController.formatString(R.string.FG_Wrapped_ThisMonth, currentName), account, periods[1]),
                withProgress(LocaleController.formatString(R.string.FG_Wrapped_YearItem, year), account, periods[2])
        };
        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle(LocaleController.getString(R.string.FG_Wrapped_Pick));
        builder.setItems(items, (dialog, which) -> show(activity, account, periods[which]));
        builder.show();
    }

    private static CharSequence withProgress(String label, int account, int period) {
        FGWrappedStats.Progress active = FGWrappedStats.getActiveProgress(account, period);
        if (active == null) {
            return label;
        }
        return label + " · " + Math.max(0, Math.min(100, Math.round(active.progress * 100f))) + "%";
    }

    private static String capitalize(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        return value.substring(0, 1).toUpperCase(LocaleController.getInstance().getCurrentLocale()) + value.substring(1);
    }

    public static void show(Activity activity, int account, int period) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        Dialog prev = activeDialog == null ? null : activeDialog.get();
        if (prev != null && prev.isShowing()) {
            try {
                prev.dismiss();
            } catch (Throwable ignored) {
            }
        }
        Dialog dialog = new Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        activeDialog = new WeakReference<>(dialog);
        dialog.setOnDismissListener(d -> {
            if (activeDialog != null && activeDialog.get() == d) {
                activeDialog = null;
            }
        });
        FrameLayout root = new FrameLayout(activity);
        root.setBackgroundColor(Color.BLACK);
        FGWrappedView view = new FGWrappedView(activity, account, period, dialog::dismiss);
        root.addView(view, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        dialog.setContentView(root);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.BLACK));
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                WindowManager.LayoutParams params = window.getAttributes();
                params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                window.setAttributes(params);
            }
        }
    }
}
