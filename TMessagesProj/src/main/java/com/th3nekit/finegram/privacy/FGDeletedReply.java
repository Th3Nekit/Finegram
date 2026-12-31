/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.privacy;

import android.text.TextUtils;

import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;

import java.util.ArrayList;

public final class FGDeletedReply {

    private static final int MAX_QUOTE = 300;

    public static final class Rewrite {
        public String message;
        public String caption;
        public ArrayList<TLRPC.MessageEntity> entities;
        public MessageObject replyToMsg;
    }

    private FGDeletedReply() {
    }

    public static boolean targetsDeleted(int account, MessageObject reply) {
        return reply != null && reply.messageOwner != null && reply.getId() > 0 && !reply.scheduled
                && FGDeletedStore.isDeleted(account, reply.getDialogId(), reply.getId());
    }

    public static Rewrite rewrite(int account, SendMessagesHelper.SendMessageParams params) {
        if (params == null || params.retryMessageObject != null || !targetsDeleted(account, params.replyToMsg)) {
            return null;
        }
        final MessageObject reply = params.replyToMsg;
        final MessageObject top = params.replyToTopMsg;
        final Rewrite result = new Rewrite();
        result.message = params.message;
        result.caption = params.caption;
        result.entities = params.entities;
        result.replyToMsg = top != null && top != reply && top.getId() != reply.getId() && !targetsDeleted(account, top) ? top : null;

        final boolean text = params.message != null;
        final String target = text ? params.message : params.caption;
        if (TextUtils.isEmpty(target)) {
            return result;
        }
        final String author = authorName(account, reply);
        final String body = bodyOf(reply);
        final String quote;
        if (TextUtils.isEmpty(author)) {
            quote = body;
        } else if (body.isEmpty()) {
            quote = author;
        } else {
            quote = author + "\n" + body;
        }
        if (quote.isEmpty()) {
            return result;
        }
        final MessagesController controller = MessagesController.getInstance(account);
        final int limit = text ? controller.maxMessageLength : controller.maxCaptionLength;
        final String combined = quote + "\n" + target;
        if (limit > 0 && combined.length() > limit) {
            return result;
        }
        final ArrayList<TLRPC.MessageEntity> entities = new ArrayList<>();
        final TLRPC.TL_messageEntityBlockquote blockquote = new TLRPC.TL_messageEntityBlockquote();
        blockquote.offset = 0;
        blockquote.length = quote.length();
        entities.add(blockquote);
        if (!TextUtils.isEmpty(author)) {
            final TLRPC.TL_messageEntityBold bold = new TLRPC.TL_messageEntityBold();
            bold.offset = 0;
            bold.length = author.length();
            entities.add(bold);
        }
        final int shift = quote.length() + 1;
        if (params.entities != null) {
            for (TLRPC.MessageEntity entity : params.entities) {
                if (entity != null) {
                    entity.offset += shift;
                    entities.add(entity);
                }
            }
        }
        result.entities = entities;
        if (text) {
            result.message = combined;
        } else {
            result.caption = combined;
        }
        return result;
    }

    private static String authorName(int account, MessageObject reply) {
        final long fromId = reply.getFromChatId();
        final MessagesController controller = MessagesController.getInstance(account);
        if (fromId > 0) {
            final TLGen_User user = controller.getUser(fromId);
            return user == null ? "" : UserObject.getUserName(user);
        }
        if (fromId < 0) {
            final TLGen_Chat chat = controller.getChat(-fromId);
            return chat == null || chat.title == null ? "" : chat.title;
        }
        return "";
    }

    private static String bodyOf(MessageObject reply) {
        String body = reply.messageOwner.message;
        if (TextUtils.isEmpty(body) && reply.messageText != null) {
            body = reply.messageText.toString();
        }
        body = body == null ? "" : body.trim();
        if (body.length() > MAX_QUOTE) {
            int end = MAX_QUOTE;
            if (Character.isHighSurrogate(body.charAt(end - 1))) {
                end--;
            }
            body = body.substring(0, end).trim() + "…";
        }
        return body;
    }
}
