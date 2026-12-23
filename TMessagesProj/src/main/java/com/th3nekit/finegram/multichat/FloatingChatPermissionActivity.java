/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.multichat;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;

public final class FloatingChatPermissionActivity extends Activity {
    private boolean returned, waiting, resumed, started;
    private AlertDialog explanation;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (FloatingChatService.ACTION_OPEN.equals(getIntent().getAction())) {
            FloatingChatData.Target target = FloatingChatData.Target.from(getIntent());
            if (target.currentOwner() == target.owner && target.owner != 0 && FloatingChatService.unlocked()) {
                try { startActivity(target.mainIntent(this, 0)); }
                catch (RuntimeException e) { showExplanation(R.string.FG_Floating_StartError); return; }
            }
            stopService(new Intent(this, FloatingChatService.class));
            finish(); return;
        }
        if (savedInstanceState != null) {
            waiting = savedInstanceState.getBoolean("waiting");
            returned = savedInstanceState.getBoolean("returned") || waiting;
        }
        showExplanation(FloatingChatService.permissionValid(getIntent()) ? R.string.FG_Floating_Permission : R.string.FG_Floating_Expired);
    }

    private void showExplanation(int message) {
        if (isFinishing() || isDestroyed()) return;
        if (explanation != null) explanation.dismiss();
        boolean valid = FloatingChatService.permissionValid(getIntent());
        FloatingChatData.Target target = FloatingChatData.Target.from(getIntent());
        String title = valid ? target.title() : LocaleController.getString(R.string.FG_Floating_Title);
        AlertDialog.Builder builder = new AlertDialog.Builder(this).setTitle(title)
                .setMessage(LocaleController.getString(message))
                .setNegativeButton(LocaleController.getString(R.string.Cancel), (dialog, which) -> cancel());
        if (valid) {
            builder.setPositiveButton(LocaleController.getString(R.string.FG_Floating_Settings), (dialog, which) -> {
                if (!FloatingChatService.permissionValid(getIntent())) { showExplanation(R.string.FG_Floating_Expired); return; }
                waiting = true; returned = false;
                try {
                    startActivityForResult(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + getPackageName())), 1);
                } catch (RuntimeException e) {
                    waiting = false; showExplanation(R.string.FG_Floating_SettingsUnavailable);
                }
            });
            builder.setNeutralButton(LocaleController.getString(R.string.FG_Floating_Open), (dialog, which) -> {
                if (target.owner != 0 && target.currentOwner() == target.owner && FloatingChatService.unlocked()) {
                    try { startActivity(target.mainIntent(this, 0)); }
                    catch (RuntimeException e) { showExplanation(R.string.FG_Floating_StartError); return; }
                }
                cancel();
            });
        }
        explanation = builder.setOnCancelListener(dialog -> cancel()).create();
        explanation.show();
    }

    private void cancel() { FloatingChatService.cancelPermission(getIntent()); finish(); }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putBoolean("waiting", waiting); out.putBoolean("returned", returned);
        super.onSaveInstanceState(out);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 1 && waiting) { returned = true; complete(); }
    }

    @Override protected void onResume() { super.onResume(); resumed = true; complete(); }
    @Override protected void onPause() { resumed = false; super.onPause(); }
    @Override public void onWindowFocusChanged(boolean hasFocus) { super.onWindowFocusChanged(hasFocus); if (hasFocus) complete(); }

    private void complete() {
        if (!resumed || !returned || !hasWindowFocus()) return;
        returned = false; waiting = false;
        if (!FloatingChatService.permissionValid(getIntent())) { showExplanation(R.string.FG_Floating_Expired); return; }
        if (!Settings.canDrawOverlays(this)) { showExplanation(R.string.FG_Floating_Denied); return; }
        if (FloatingChatService.permissionGranted(this, getIntent())) {
            started = true; finish();
        } else showExplanation(R.string.FG_Floating_StartError);
    }

    @Override public void onBackPressed() { cancel(); }
    @Override protected void onDestroy() {
        if (isFinishing() && !started) FloatingChatService.cancelPermission(getIntent());
        if (explanation != null) { explanation.setOnCancelListener(null); explanation.dismiss(); explanation = null; }
        super.onDestroy();
    }
}
