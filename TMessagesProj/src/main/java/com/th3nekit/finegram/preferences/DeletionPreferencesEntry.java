/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.preferences;

import static org.telegram.messenger.LocaleController.getString;

import android.view.View;

import org.telegram.messenger.R;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;

import com.th3nekit.finegram.core.configs.FinegramMessagesConfig;
import com.th3nekit.finegram.core.configs.FinegramPrivacyConfig;
import com.th3nekit.finegram.preferences.helpers.SettingsHelper;

public class DeletionPreferencesEntry extends BaseCGPreferencesEntry {

    private final int forAllRow = 1, keepCopyRow = 2;
    private final int chatForBothRow = 3, historyForBothRow = 4, blockBotRow = 5;
    private final int reportSpamRow = 6, allFromAuthorRow = 7, banAuthorRow = 8;

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.FG_Deletion);
    }

    @Override
    protected String getKey() {
        return "cg_deletion";
    }

    @Override
    public void onResume() {
        super.onResume();
        updateRows(false);
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        final FinegramMessagesConfig config = FinegramMessagesConfig.INSTANCE;
        final boolean canKeepCopy = FinegramPrivacyConfig.INSTANCE.getSaveDeleted();

        items.add(UItem.asHeader(getString(R.string.FG_Deletion_Messages)));
        items.add(SettingsHelper.asSwitchCG(forAllRow, getString(R.string.FG_Deletion_ForAll))
                .setChecked(config.getDeleteForAll()).slug("deleteForAll"));
        items.add(SettingsHelper.asSwitchCG(keepCopyRow, getString(R.string.FG_SaveLocally))
                .setChecked(canKeepCopy && FinegramPrivacyConfig.INSTANCE.getKeepCopyChecked())
                .setEnabled(canKeepCopy).slug("keepCopyChecked"));
        items.add(UItem.asShadow(getString(canKeepCopy ? R.string.FG_Deletion_Messages_Info : R.string.FG_Deletion_Messages_InfoNoCopy)));

        items.add(UItem.asHeader(getString(R.string.FG_Deletion_Chats)));
        items.add(SettingsHelper.asSwitchCG(chatForBothRow, getString(R.string.FG_Deletion_ChatForBoth))
                .setChecked(config.getDeleteChatForBoth()).slug("deleteChatForBoth"));
        items.add(SettingsHelper.asSwitchCG(historyForBothRow, getString(R.string.FG_Deletion_HistoryForBoth))
                .setChecked(config.getClearHistoryForBoth()).slug("clearHistoryForBoth"));
        items.add(SettingsHelper.asSwitchCG(blockBotRow, getString(R.string.FG_Deletion_BlockBot))
                .setChecked(config.getDeleteBlockBot()).slug("deleteBlockBot"));
        items.add(UItem.asShadow(getString(R.string.FG_Deletion_Chats_Info)));

        items.add(UItem.asHeader(getString(R.string.FG_Deletion_Admin)));
        items.add(SettingsHelper.asSwitchCG(reportSpamRow, getString(R.string.DeleteReportSpam))
                .setChecked(config.getDeleteReportSpam()).slug("deleteReportSpam"));
        items.add(SettingsHelper.asSwitchCG(allFromAuthorRow, getString(R.string.FG_Deletion_AllFromAuthor))
                .setChecked(config.getDeleteAllFromAuthor()).slug("deleteAllFromAuthor"));
        items.add(SettingsHelper.asSwitchCG(banAuthorRow, getString(R.string.FG_Deletion_BanAuthor))
                .setChecked(config.getDeleteBanAuthor()).slug("deleteBanAuthor"));
        items.add(UItem.asShadow(getString(R.string.FG_Deletion_Admin_Info)));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        final FinegramMessagesConfig config = FinegramMessagesConfig.INSTANCE;
        if (item.id == forAllRow) {
            config.setDeleteForAll(!config.getDeleteForAll());
            SettingsHelper.updateCheckState(view, config.getDeleteForAll());
        } else if (item.id == keepCopyRow) {
            final FinegramPrivacyConfig privacy = FinegramPrivacyConfig.INSTANCE;
            if (!privacy.getSaveDeleted()) return;
            privacy.setKeepCopyChecked(!privacy.getKeepCopyChecked());
            SettingsHelper.updateCheckState(view, privacy.getKeepCopyChecked());
        } else if (item.id == chatForBothRow) {
            config.setDeleteChatForBoth(!config.getDeleteChatForBoth());
            SettingsHelper.updateCheckState(view, config.getDeleteChatForBoth());
        } else if (item.id == historyForBothRow) {
            config.setClearHistoryForBoth(!config.getClearHistoryForBoth());
            SettingsHelper.updateCheckState(view, config.getClearHistoryForBoth());
        } else if (item.id == blockBotRow) {
            config.setDeleteBlockBot(!config.getDeleteBlockBot());
            SettingsHelper.updateCheckState(view, config.getDeleteBlockBot());
        } else if (item.id == reportSpamRow) {
            config.setDeleteReportSpam(!config.getDeleteReportSpam());
            SettingsHelper.updateCheckState(view, config.getDeleteReportSpam());
        } else if (item.id == allFromAuthorRow) {
            config.setDeleteAllFromAuthor(!config.getDeleteAllFromAuthor());
            SettingsHelper.updateCheckState(view, config.getDeleteAllFromAuthor());
        } else if (item.id == banAuthorRow) {
            config.setDeleteBanAuthor(!config.getDeleteBanAuthor());
            SettingsHelper.updateCheckState(view, config.getDeleteBanAuthor());
        }
    }
}
