/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui;

import android.os.Bundle;

import com.th3nekit.finegram.multichat.ChatModes;
import com.th3nekit.finegram.preferences.BypassRoutePreferencesEntry;

import org.telegram.messenger.DialogObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.AudioPlayerAlert;
import org.telegram.ui.DialogsActivity;
import org.telegram.ui.ProfileActivity;

public final class FeatureNavigation {
    private FeatureNavigation() {}

    public static void open(BaseFragment host, String name) {
        switch (name) {
            case "split": ChatModes.openSplit(host); break;
            case "floating": ChatModes.openFloating(host); break;
            case "bypass": host.presentFragment(new BypassRoutePreferencesEntry()); break;
            case "profile":
                Bundle args = new Bundle();
                args.putLong("user_id", host.getUserConfig().getClientUserId());
                ProfileActivity profile = new ProfileActivity(args);
                profile.setCurrentAccount(host.getCurrentAccount());
                host.presentFragment(profile);
                break;
            case "lyrics":
                if (!AudioPlayerAlert.showLyrics(host)) {
                    host.showDialog(new AlertDialog.Builder(host.getParentActivity(), host.getResourceProvider())
                            .setTitle(LocaleController.getString(R.string.FG_Player_Lyrics))
                            .setMessage(LocaleController.getString(R.string.FG_Tools_LyricsStart))
                            .setPositiveButton(LocaleController.getString(R.string.FG_Tools_ChooseChat), (dialog, which) -> chooseMusicChat(host))
                            .setNegativeButton(LocaleController.getString(R.string.Cancel), null).create());
                }
                break;
        }
    }

    private static void chooseMusicChat(BaseFragment host) {
        if (host.isFinishing() || host.getParentActivity() == null) return;
        int account = host.getCurrentAccount();
        long owner = host.getUserConfig().getClientUserId();
        Bundle args = new Bundle();
        args.putBoolean("onlySelect", true);
        args.putInt("dialogsType", 0);
        args.putString("selectAlertString", LocaleController.getString(R.string.FG_Tools_MusicChoose));
        DialogsActivity picker = new DialogsActivity(args);
        picker.setCurrentAccount(account);
        picker.setDelegate((fragment, dialogs, message, param, notify, scheduleDate, repeat, topics) -> {
            if (UserConfig.selectedAccount != account || host.getUserConfig().getClientUserId() != owner
                    || host.isFinishing() || dialogs == null || dialogs.isEmpty()) return false;
            long id = dialogs.get(0).dialogId;
            Bundle chatArgs = new Bundle();
            if (DialogObject.isEncryptedDialog(id)) chatArgs.putInt("enc_id", DialogObject.getEncryptedChatId(id));
            else if (id > 0) chatArgs.putLong("user_id", id);
            else chatArgs.putLong("chat_id", -id);
            if (!host.getMessagesController().checkCanOpenChat(chatArgs, host)) return false;
            ChatActivity chat = new ChatActivity(chatArgs);
            chat.setCurrentAccount(account);
            fragment.presentFragment(chat, true);
            return true;
        });
        host.presentFragment(picker);
    }
}
