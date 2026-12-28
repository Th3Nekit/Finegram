/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.privacy.ui;

import android.text.TextUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.HashSet;

final class FGDialogNames {

    private final HashSet<Long> requested = new HashSet<>();

    CharSequence title(int account, long dialogId) {
        final MessagesController controller = MessagesController.getInstance(account);
        String name = null;
        if (dialogId > 0) {
            final TLRPC.User user = controller.getUser(dialogId);
            if (user != null) name = UserObject.getUserName(user);
        } else {
            final TLRPC.Chat chat = controller.getChat(-dialogId);
            if (chat != null) name = chat.title;
        }
        return TextUtils.isEmpty(name) ? String.valueOf(dialogId) : name;
    }

    void load(int account, ArrayList<Long> dialogs, Runnable loaded) {
        final MessagesController controller = MessagesController.getInstance(account);
        final long ownerId = UserConfig.getInstance(account).getClientUserId();
        final ArrayList<Long> missing = new ArrayList<>();
        for (long dialogId : dialogs) {
            if (dialogId == 0 || !requested.add(dialogId)) continue;
            if (dialogId > 0 ? controller.getUser(dialogId) == null : controller.getChat(-dialogId) == null) {
                missing.add(dialogId);
            }
        }
        if (missing.isEmpty()) return;
        final MessagesStorage storage = MessagesStorage.getInstance(account);
        storage.getStorageQueue().postRunnable(() -> {
            final ArrayList<TLRPC.User> users = new ArrayList<>();
            final ArrayList<TLRPC.Chat> chats = new ArrayList<>();
            for (long dialogId : missing) {
                if (dialogId > 0) {
                    final TLRPC.User user = storage.getUser(dialogId);
                    if (user != null) users.add(user);
                } else {
                    final TLRPC.Chat chat = storage.getChat(-dialogId);
                    if (chat != null) chats.add(chat);
                }
            }
            if (users.isEmpty() && chats.isEmpty()) return;
            AndroidUtilities.runOnUIThread(() -> {
                if (UserConfig.getInstance(account).getClientUserId() != ownerId) return;
                controller.putUsers(users, true);
                controller.putChats(chats, true);
                loaded.run();
            });
        });
    }
}
