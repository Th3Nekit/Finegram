/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.badges.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.text.InputType;
import android.util.TypedValue;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class FGBadgeAssign {

    private static final Pattern NAME = Pattern.compile("^(?:https?://)?(?:t\\.me/|telegram\\.me/|@)?([A-Za-z][A-Za-z0-9_]{3,31})/?$");
    private static final Pattern NUMBER = Pattern.compile("^-?\\d{4,16}$");
    private static final String CHANNEL_PREFIX = "-100";

    private FGBadgeAssign() {
    }

    static void ask(BaseFragment fragment) {
        final Context context = fragment.getContext();
        if (context == null) return;
        final EditTextBoldCursor input = new EditTextBoldCursor(context);
        input.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
        input.setTextColor(fragment.getThemedColor(Theme.key_dialogTextBlack));
        input.setHintTextColor(fragment.getThemedColor(Theme.key_dialogTextHint));
        input.setHint(getString(R.string.FG_Badges_Assign_Hint));
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setCursorColor(fragment.getThemedColor(Theme.key_windowBackgroundWhiteInputFieldActivated));
        input.setBackground(Theme.createEditTextDrawable(context, true));
        input.setPadding(0, dp(8), 0, dp(8));
        final FrameLayout box = new FrameLayout(context);
        box.addView(input, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 24, 4, 24, 8));

        final AlertDialog dialog = new AlertDialog.Builder(context, fragment.getResourceProvider())
                .setTitle(getString(R.string.FG_Badges_Assign))
                .setView(box)
                .setPositiveButton(getString(R.string.OK), (d, which) -> open(fragment, input.getText().toString().trim()))
                .setNegativeButton(getString(R.string.Cancel), null)
                .create();
        input.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            dialog.dismiss();
            open(fragment, input.getText().toString().trim());
            return true;
        });
        dialog.setOnShowListener(d -> AndroidUtilities.runOnUIThread(() -> {
            input.requestFocus();
            AndroidUtilities.showKeyboard(input);
        }, 150));
        fragment.showDialog(dialog);
    }

    private static void open(BaseFragment fragment, String text) {
        if (NUMBER.matcher(text).matches()) {
            final String digits = text.startsWith(CHANNEL_PREFIX) && text.length() > 12 ? "-" + text.substring(CHANNEL_PREFIX.length()) : text;
            fragment.presentFragment(new FGBadgeEditActivity(Utilities.parseLong(digits), null, null));
            return;
        }
        final Matcher matcher = NAME.matcher(text);
        if (!matcher.matches()) {
            fail(fragment);
            return;
        }
        final String username = matcher.group(1);
        fragment.getMessagesController().getUserNameResolver().resolve(username, id -> {
            if (fragment.getParentActivity() == null) return;
            if (id == null || id == 0 || id == Long.MAX_VALUE) {
                fail(fragment);
            } else {
                fragment.presentFragment(new FGBadgeEditActivity(id, null, username));
            }
        });
    }

    private static void fail(BaseFragment fragment) {
        BulletinFactory.of(fragment).createErrorBulletin(getString(R.string.FG_Badges_NotFound)).show();
    }
}
