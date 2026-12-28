/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.privacy;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.text.TextUtils;
import android.util.TypedValue;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Emoji;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.util.List;

public final class FGEditHistorySheet {

    private FGEditHistorySheet() {
    }

    public static void show(BaseFragment fragment, MessageObject message) {
        if (fragment == null || message == null || message.messageOwner == null || fragment.getParentActivity() == null) {
            return;
        }
        final Context context = fragment.getParentActivity();
        final Theme.ResourcesProvider resourcesProvider = fragment.getResourceProvider();
        final List<FGEditHistory.Version> versions = FGEditHistory.of(message.currentAccount, message.getDialogId(), message.getId());

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(4), dp(16), dp(16));

        TextView title = new TextView(context);
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, resourcesProvider));
        title.setText(getString(R.string.FG_EditHistory));
        content.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 6, 12, 6, 8));

        if (versions.isEmpty()) {
            TextView empty = new TextView(context);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            empty.setTextColor(Theme.getColor(Theme.key_dialogTextGray3, resourcesProvider));
            empty.setText(getString(R.string.FG_EditHistoryEmpty));
            content.addView(empty, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 6, 4, 6, 8));
            if (!com.th3nekit.finegram.core.configs.FinegramPrivacyConfig.INSTANCE.getKeepEdits()) {
                TextView enable = new TextView(context);
                enable.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
                enable.setTypeface(AndroidUtilities.bold());
                enable.setTextColor(com.th3nekit.finegram.preferences.helpers.FGM3Expressive.onPrimaryContainer(resourcesProvider));
                enable.setBackground(com.th3nekit.finegram.preferences.helpers.FGM3Expressive.pillSelector(
                        com.th3nekit.finegram.preferences.helpers.FGM3Expressive.primaryContainer(resourcesProvider),
                        com.th3nekit.finegram.preferences.helpers.FGM3Expressive.ripple(resourcesProvider, false), 99f));
                enable.setGravity(android.view.Gravity.CENTER);
                enable.setText(getString(R.string.FG_EditHistoryEnable));
                enable.setPadding(dp(16), dp(10), dp(16), dp(10));
                enable.setOnClickListener(v -> {
                    com.th3nekit.finegram.core.configs.FinegramPrivacyConfig.INSTANCE.setKeepEdits(true);
                    enable.setText(getString(R.string.FG_EditHistoryEnabled));
                    enable.setTextColor(Theme.getColor(Theme.key_dialogTextGray3, resourcesProvider));
                    enable.setBackground(Theme.createRoundRectDrawable(dp(99),
                            com.th3nekit.finegram.preferences.helpers.FGM3Expressive.containerHigh(resourcesProvider)));
                    enable.setClickable(false);
                });
                content.addView(enable, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 10));
            }
        } else {
            for (int i = 0; i < versions.size(); i++) {
                FGEditHistory.Version version = versions.get(i);
                String label = getString(i == 0 ? R.string.FG_EditHistoryOriginal : R.string.FG_EditHistoryVersion);
                addEntry(context, content, resourcesProvider, label + " · " + LocaleController.formatDateAudio(version.at / 1000, true), version.text);
            }
        }
        final int editDate = message.messageOwner.edit_date;
        String current = getString(R.string.FG_EditHistoryCurrent);
        if (editDate != 0) {
            current += " · " + LocaleController.formatDateAudio(editDate, true);
        }
        addEntry(context, content, resourcesProvider, current, message.messageOwner.message);

        ScrollView scroll = new ScrollView(context);
        scroll.addView(content);

        BottomSheet.Builder builder = new BottomSheet.Builder(context, false, resourcesProvider);
        builder.setCustomView(scroll);
        fragment.showDialog(builder.create());
    }

    private static void addEntry(Context context, LinearLayout parent, Theme.ResourcesProvider resourcesProvider, String label, String text) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(12), dp(16), dp(14));
        card.setBackground(Theme.createRoundRectDrawable(dp(20),
                com.th3nekit.finegram.preferences.helpers.FGM3Expressive.containerHigh(resourcesProvider)));

        TextView header = new TextView(context);
        header.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        header.setTextColor(Theme.getColor(Theme.key_dialogTextGray3, resourcesProvider));
        header.setText(label);
        card.addView(header, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        TextView body = new TextView(context);
        body.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        body.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, resourcesProvider));
        body.setTextIsSelectable(true);
        CharSequence value = TextUtils.isEmpty(text) ? "—" : text;
        body.setText(Emoji.replaceEmoji(value, body.getPaint().getFontMetricsInt(), false));
        card.addView(body, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 0));

        parent.addView(card, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 0));
    }
}
