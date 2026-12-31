/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package org.telegram.messenger;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import androidx.core.app.NotificationManagerCompat;

import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;

public class NotificationReactReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) {
            return;
        }
        long dialogId = intent.getLongExtra("dialog_id", 0);
        int maxId = intent.getIntExtra("max_id", 0);
        int currentAccount = intent.getIntExtra("currentAccount", 0);
        String reaction = intent.getStringExtra("reaction");
        int notificationId = intent.getIntExtra("notification_id", 0);
        if (dialogId == 0 || maxId == 0 || reaction == null || reaction.isEmpty()
                || !UserConfig.isValidAccount(currentAccount)) {
            return;
        }

        final AccountInstance account = AccountInstance.getInstance(currentAccount);

        TLMethod_messages_sendReaction req = new TLMethod_messages_sendReaction();
        req.peer = account.getMessagesController().getInputPeer(dialogId);
        req.msg_id = maxId;
        if (reaction.startsWith("animated_")) {
            try {
                TLRPC.TL_reactionCustomEmoji custom = new TLRPC.TL_reactionCustomEmoji();
                custom.document_id = Long.parseLong(reaction.substring("animated_".length()));
                req.reaction.add(custom);
                req.flags |= 1;
            } catch (Exception e) {
                return;
            }
        } else {
            TLRPC.TL_reactionEmoji plain = new TLRPC.TL_reactionEmoji();
            plain.emoticon = reaction;
            req.reaction.add(plain);
            req.flags |= 1;
        }

        account.getConnectionsManager().sendRequest(req, (response, error) -> {
            if (response instanceof TLGen_Updates) {
                account.getMessagesController().processUpdates((TLGen_Updates) response, false);
            }
        });

        try {
            account.getMessagesController().markDialogAsRead(dialogId, maxId, maxId, 0, false, 0, 0, true, 0);
        } catch (Throwable ignore) {
        }

        try {
            NotificationManagerCompat.from(context).cancel(notificationId);
        } catch (Throwable ignore) {
        }
    }
}
