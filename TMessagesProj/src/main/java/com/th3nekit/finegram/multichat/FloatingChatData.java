/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.multichat;

import org.telegram.messenger.FileLog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.R;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.LaunchActivity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.UUID;

final class FloatingChatData implements NotificationCenter.NotificationCenterDelegate {
    interface Listener {
        void changed();
        void stopped();
        void queued();
        void sendFinished(boolean success, String text);
        void openMain(int messageId);
    }

    static final class Target {
        final int account;
        final long owner, dialogId, topicId;

        Target(int account, long owner, long dialogId, long topicId) {
            this.account = account;
            this.owner = owner;
            this.dialogId = dialogId;
            this.topicId = topicId;
        }

        static Target from(Intent intent) {
            return new Target(intent.getIntExtra("account", -1), intent.getLongExtra("owner", 0),
                    intent.getLongExtra("dialog", 0), intent.getLongExtra("topic", 0));
        }

        Intent put(Intent intent) {
            return intent.putExtra("account", account).putExtra("owner", owner)
                    .putExtra("dialog", dialogId).putExtra("topic", topicId);
        }

        long currentOwner() {
            return account >= 0 && account < UserConfig.MAX_ACCOUNT_COUNT
                    ? UserConfig.getInstance(account).getClientUserId() : 0;
        }

        boolean valid() {
            if (owner == 0 || currentOwner() != owner || !UserConfig.getInstance(account).isClientActivated()
                    || dialogId == 0 || DialogObject.isEncryptedDialog(dialogId) || topicId < 0
                    || topicId > Integer.MAX_VALUE) {
                return false;
            }
            MessagesController mc = MessagesController.getInstance(account);
            if (dialogId > 0) {
                TLGen_User user = mc.getUser(dialogId);
                TLGen_UserFull full = mc.getUserFull(dialogId);
                return topicId == 0 && user != null && !UserObject.isDeleted(user)
                        && !user.bot_forum_view
                        && TextUtils.isEmpty(mc.getRestrictionReason(user.restriction_reason))
                        && (dialogId == owner || full != null)
                        && (full == null || !full.noforwards_peer_enabled && !full.noforwards_my_enabled);
            }
            TLGen_Chat chat = mc.getChat(-dialogId);
            if (chat == null || ChatObject.isNotInChat(chat) || chat.deactivated || chat.noforwards
                    || chat.migrated_to != null || ChatObject.isMonoForum(chat)
                    || !TextUtils.isEmpty(mc.getRestrictionReason(chat.restriction_reason))) {
                return false;
            }
            if (chat.forum) {
                TLRPC.TL_forumTopic topic = mc.getTopicsController().findTopic(-dialogId, topicId);
                return topicId > 0 && topic != null && !(topic instanceof TLRPC.TL_forumTopicDeleted);
            }
            return topicId == 0;
        }

        int unavailableReason() {
            if (owner == 0 || currentOwner() != owner || dialogId == 0) return R.string.FG_ChatMode_Unavailable;
            if (DialogObject.isEncryptedDialog(dialogId)) return R.string.FG_Floating_SecretChat;
            MessagesController mc = MessagesController.getInstance(account);
            if (dialogId > 0) {
                TLGen_UserFull full = mc.getUserFull(dialogId);
                if (full != null && (full.noforwards_peer_enabled || full.noforwards_my_enabled)) return R.string.FG_Floating_ProtectedChat;
                if (dialogId != owner && full == null) return R.string.FG_Floating_DataUnavailable;
            } else {
                TLGen_Chat chat = mc.getChat(-dialogId);
                if (chat != null && chat.noforwards) return R.string.FG_Floating_ProtectedChat;
                if (chat != null && chat.forum && (topicId == 0 || mc.getTopicsController().findTopic(-dialogId, topicId) == null)) return R.string.FG_Floating_TopicUnavailable;
            }
            return R.string.FG_Floating_Unsupported;
        }

        boolean canSend() {
            if (!valid()) {
                return false;
            }
            MessagesController mc = MessagesController.getInstance(account);
            if (mc.getSendPaidMessagesStars(dialogId) != 0 || mc.blockePeers.indexOfKey(dialogId) >= 0) {
                return false;
            }
            if (dialogId > 0) {
                TLGen_UserFull full = mc.getUserFull(dialogId);
                return dialogId == owner || full != null && !full.blocked
                        && mc.isUserContactBlocked(dialogId) == null;
            }
            TLGen_Chat chat = mc.getChat(-dialogId);
            TLGen_ChatFull full = mc.getChatFull(-dialogId);
            if (!ChatObject.canSendMessages(chat) || !ChatObject.canSendPlain(chat)
                    || !ChatObject.canWriteToChat(chat) || full == null
                    || full.slowmode_seconds != 0 || full.slowmode_next_send_date > ConnectionsManager.getInstance(account).getCurrentTime()
                    || full.default_send_as != null && DialogObject.getPeerDialogId(full.default_send_as) != owner) {
                return false;
            }
            TLRPC.TL_forumTopic topic = topicId == 0 ? null : mc.getTopicsController().findTopic(-dialogId, topicId);
            return topic == null || !topic.closed && !topic.hidden;
        }

        String title() {
            MessagesController mc = MessagesController.getInstance(account);
            if (topicId != 0) {
                TLRPC.TL_forumTopic topic = mc.getTopicsController().findTopic(-dialogId, topicId);
                return topic == null ? "" : topic.title;
            }
            if (dialogId < 0) {
                TLGen_Chat chat = mc.getChat(-dialogId);
                return chat == null ? "" : chat.title;
            }
            return UserObject.getUserName(mc.getUser(dialogId));
        }

        Intent mainIntent(Context context, int messageId) {
            Intent intent = new Intent(context, LaunchActivity.class)
                    .setAction("com.tmessages.openchat.floating")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra("currentAccount", account).putExtra("topicId", topicId)
                    .putExtra("message_id", messageId);
            return intent.putExtra(dialogId < 0 ? "chatId" : "userId", Math.abs(dialogId));
        }

        String draftKey() {
            return owner + ":" + account + ":" + dialogId + ":" + topicId;
        }
    }

    final Target target;
    final FloatingChatState state;
    final ArrayList<TLRPC.Message> messages = new ArrayList<>();
    int unread;
    int replyId;
    String draft;
    String status = "";
    int revision;
    boolean loggedOut;
    boolean loading;
    private boolean draftUnsupported;
    private String savedDraft = "";
    private int savedReplyId;
    private final Listener listener;
    private final SharedPreferences preferences;
    private final int guid = ConnectionsManager.generateClassGuid();
    private final HashSet<Integer> deleted = new HashSet<>();
    private final HashSet<Integer> touched = new HashSet<>();
    private final HashMap<Integer, Long> stableIds = new HashMap<>();
    private long nextStableId;
    private boolean closed;
    private int requestGeneration;
    private int requestId;
    private int pendingId;
    private String pendingToken;
    private String pendingText;
    private int pendingReplyId;
    private Runnable pendingCheck;
    private int readThrough;
    private final int[] events = { NotificationCenter.didReceiveNewMessages, NotificationCenter.replaceMessagesObjects,
            NotificationCenter.messagesDeleted, NotificationCenter.messageReceivedByServer,
            NotificationCenter.messageSendError, NotificationCenter.appDidLogout, NotificationCenter.chatInfoDidLoad,
            NotificationCenter.userInfoDidLoad, NotificationCenter.updateInterfaces, NotificationCenter.messagesRead };

    FloatingChatData(Target target, Listener listener) {
        this.target = target;
        this.listener = listener;
        state = new FloatingChatState(target.account, target.owner, target.dialogId, target.topicId);
        preferences = ApplicationLoader.applicationContext.getSharedPreferences("floating_chat_drafts", Context.MODE_PRIVATE);
        String key = target.draftKey();
        if (!TextUtils.isEmpty(preferences.getString(key, ""))) {
            draft = preferences.getString(key, "");
            replyId = preferences.getInt(key + ":reply", 0);
            draftUnsupported = preferences.getBoolean(key + ":unsupported", false);
        } else {
            TLGen_DraftMessage source = MediaDataController.getInstance(target.account).getDraft(target.dialogId, target.topicId);
            draft = source == null ? "" : source.message;
            replyId = source == null || source.reply_to == null ? 0 : source.reply_to.reply_to_msg_id;
            draftUnsupported = source != null && (source.media != null || source.rich_message != null
                    || source.suggested_post != null || source.entities != null && !source.entities.isEmpty()
                    || source.reply_to != null && (!(source.reply_to instanceof TLGen_InputReplyTo_inputReplyToMessage)
                    || !TextUtils.isEmpty(source.reply_to.quote_text)
                    || source.reply_to.reply_to_peer_id != null
                    && DialogObject.getPeerDialogId(source.reply_to.reply_to_peer_id) != target.dialogId));
        }
        savedDraft = draft;
        savedReplyId = replyId;
        TLGen_Dialog dialog = MessagesController.getInstance(target.account).dialogs_dict.get(target.dialogId);
        TLRPC.TL_forumTopic topic = target.topicId == 0 ? null : MessagesController.getInstance(target.account)
                .getTopicsController().findTopic(-target.dialogId, target.topicId);
        unread = topic != null ? topic.unread_count : dialog == null ? 0 : dialog.unread_count;
        for (int event : events) {
            NotificationCenter.getInstance(target.account).addObserver(this, event);
        }
        loadHistory();
        if (target.dialogId < 0 && MessagesController.getInstance(target.account).getChatFull(-target.dialogId) == null) {
            MessagesController.getInstance(target.account).loadFullChat(-target.dialogId, guid, true);
        }
    }

    void loadHistory() {
        if (closed || !target.valid()) {
            return;
        }
        loading = true;
        final int generation = ++requestGeneration;
        MessagesController mc = MessagesController.getInstance(target.account);
        org.telegram.tgnet.TLMethod<?> request;
        if (target.topicId != 0) {
            TLMethod_messages_getReplies replies = new TLMethod_messages_getReplies();
            replies.peer = mc.getInputPeer(target.dialogId);
            replies.msg_id = (int) target.topicId;
            replies.limit = 40;
            request = replies;
        } else {
            TLMethod_messages_getHistory history = new TLMethod_messages_getHistory();
            history.peer = mc.getInputPeer(target.dialogId);
            history.limit = 40;
            request = history;
        }
        requestId = ConnectionsManager.getInstance(target.account).sendRequest(request, (response, error) -> {
            if (response instanceof TLGen_messages_Messages) {
                TLGen_messages_Messages result = (TLGen_messages_Messages) response;
                AndroidUtilities.runOnUIThread(() -> {
                    if (closed || generation != requestGeneration || !target.valid() || !FloatingChatService.unlocked()) {
                        return;
                    }
                    mc.putUsers(result.users, false);
                    mc.putChats(result.chats, false);
                    if (!target.valid()) {
                        listener.stopped();
                        return;
                    }
                    for (TLRPC.Message message : result.messages) {
                        if (!touched.contains(message.id) && !deleted.contains(message.id) && belongs(message)) {
                            put(message);
                        }
                    }
                    sort();
                    revision++;
                    loading = false;
                    status = "";
                    listener.changed();
                });
            } else {
                AndroidUtilities.runOnUIThread(() -> {
                    if (!closed && generation == requestGeneration) {
                        loading = false;
                        status = LocaleController.getString(R.string.FG_Floating_LoadError);
                        listener.changed();
                    }
                });
            }
        });
        ConnectionsManager.getInstance(target.account).bindRequestToGuid(requestId, guid);
    }

    private boolean belongs(TLRPC.Message message) {
        if (message == null || message instanceof TLRPC.TL_messageEmpty
                || MessageObject.getDialogId(message) != target.dialogId) {
            return false;
        }
        if (target.topicId != 0) {
            return MessageObject.getTopicId(target.account, message, true) == target.topicId;
        }
        return true;
    }

    boolean protectedMessage(TLRPC.Message message) {
        return message.noforwards
                || message.media != null && message.media.ttl_seconds != 0
                || message.restriction_reason != null && !message.restriction_reason.isEmpty();
    }

    String text(TLRPC.Message message) {
        if (protectedMessage(message)) {
            return LocaleController.getString(R.string.FG_Floating_Protected);
        }
        String value = message.message == null ? "" : message.message;
        if (value.length() > 4096) {
            value = value.substring(0, 4096);
        }
        if (message.media != null && !(message.media instanceof TLRPC.TL_messageMediaEmpty)
                && !(message.media instanceof TLRPC.TL_messageMediaWebPage)) {
            return LocaleController.getString(R.string.FG_Floating_Attachment) + (value.isEmpty() ? "" : "\n" + value);
        }
        return value.isEmpty() ? LocaleController.getString(R.string.FG_Floating_ServiceMessage) : value;
    }

    String sender(TLRPC.Message message) {
        if (message.out) {
            return LocaleController.getString(R.string.FG_Floating_You);
        }
        long peer = DialogObject.getPeerDialogId(message.from_id);
        MessagesController mc = MessagesController.getInstance(target.account);
        if (peer < 0) {
            TLGen_Chat chat = mc.getChat(-peer);
            return chat == null ? "" : chat.title;
        }
        TLGen_User user = mc.getUser(peer);
        return user == null ? "" : UserObject.getUserName(user);
    }

    TLRPC.Message find(int id) {
        for (TLRPC.Message message : messages) {
            if (message.id == id) {
                return message;
            }
        }
        return null;
    }

    private void put(TLRPC.Message message) {
        stableId(message.id);
        TLRPC.Message old = find(message.id);
        if (old != null) {
            messages.set(messages.indexOf(old), message);
        } else {
            messages.add(message);
        }
    }

    long stableId(int messageId) {
        Long value = stableIds.get(messageId);
        if (value == null) {
            value = ++nextStableId;
            stableIds.put(messageId, value);
        }
        return value;
    }

    private void sort() {
        messages.sort(Comparator.comparingInt((TLRPC.Message message) -> message.date)
                .thenComparingLong(message -> message.id > 0 ? message.id : Integer.MAX_VALUE + (long) -message.id));
        while (messages.size() > 50) {
            messages.remove(0);
        }
    }

    void saveDraft(String text) {
        draft = text;
        if (draftUnsupported && text.isEmpty()) {
            draftUnsupported = false;
            replyId = 0;
        }
        if (!closed && target.currentOwner() == target.owner) {
            preferences.edit().putString(target.draftKey(), text).putInt(target.draftKey() + ":reply", replyId)
                    .putBoolean(target.draftKey() + ":unsupported", draftUnsupported).apply();
        }
    }

    private void handOverDraft() {
        if (draftUnsupported || target.currentOwner() != target.owner) return;
        String text = draft == null ? "" : draft;
        if (!text.equals(savedDraft) || replyId != savedReplyId) {
            TLRPC.Message reply = replyId == 0 ? null : find(replyId);
            if (replyId != 0 && reply == null) return;
            MediaDataController.getInstance(target.account).saveDraft(target.dialogId, target.topicId, text, null, reply, null, null, 0, false, false);
        }
        String key = target.draftKey();
        preferences.edit().remove(key).remove(key + ":reply").remove(key + ":unsupported").apply();
    }

    void clearDraft() {
        savedDraft = "";
        savedReplyId = 0;
        draft = "";
        replyId = 0;
        draftUnsupported = false;
        preferences.edit().putString(target.draftKey(), "").remove(target.draftKey() + ":reply")
                .remove(target.draftKey() + ":unsupported").apply();
    }

    private MessageObject replyObject(int id, boolean topic) {
        TLRPC.TL_message message = new TLRPC.TL_message();
        message.id = id;
        message.dialog_id = target.dialogId;
        message.peer_id = MessagesController.getInstance(target.account).getPeer(target.dialogId);
        message.from_id = MessagesController.getInstance(target.account).getPeer(target.owner);
        message.message = "";
        MessageObject object = new MessageObject(target.account, message, false, false);
        object.isTopicMainMessage = topic;
        return object;
    }

    void send(String value) {
        String text = value.trim();
        if (closed || state.sending() || text.isEmpty()) {
            return;
        }
        TLRPC.Message reply = replyId == 0 ? null : find(replyId);
        boolean allowed = FloatingChatService.unlocked() && target.canSend() && !draftUnsupported && text.length() <= 4096
                && (replyId == 0 || reply != null && replyId > 0 && !protectedMessage(reply) && belongs(reply));
        if (!allowed) {
            saveDraft(value);
            listener.openMain(replyId);
            return;
        }
        if (!state.beginSend(target.account, target.currentOwner(), target.dialogId, target.topicId,
                target.account, target.dialogId, target.topicId, true)) {
            return;
        }
        pendingToken = UUID.randomUUID().toString();
        pendingText = value;
        pendingReplyId = replyId;
        pendingId = 0;
        status = LocaleController.getString(R.string.FG_Floating_Sending);
        SendMessagesHelper.SendMessageParams params = SendMessagesHelper.SendMessageParams.of(text, target.dialogId);
        params.notify = true;
        params.searchLinks = false;
        params.replyToMsg = replyId == 0 ? null : replyObject(replyId, replyId == target.topicId);
        params.replyToTopMsg = target.topicId == 0 ? null : replyObject((int) target.topicId, true);
        if (params.replyToMsg == null) {
            params.replyToMsg = params.replyToTopMsg;
        }
        params.params = new HashMap<>();
        params.params.put("floating_reply", pendingToken);
        listener.changed();
        try {
            SendMessagesHelper.getInstance(target.account).sendMessage(params);
            pendingCheck = () -> {
                pendingCheck = null;
                if (!closed && state.sending() && pendingId == 0) {
                    status = LocaleController.getString(R.string.FG_Floating_Unconfirmed);
                    listener.changed();
                }
            };
            AndroidUtilities.runOnUIThread(pendingCheck, 1500);
        } catch (RuntimeException e) {
            status = LocaleController.getString(R.string.FG_Floating_SendError);
            listener.changed();
            listener.openMain(replyId);
        }
    }

    void markRead() {
        if (closed || !state.canRead() || !target.valid() || !FloatingChatService.unlocked()) {
            return;
        }
        int maxId = 0, maxDate = 0;
        for (TLRPC.Message message : messages) {
            if (message.id > 0 && !message.out && !protectedMessage(message)) {
                maxId = Math.max(maxId, message.id);
                maxDate = Math.max(maxDate, message.date);
            }
        }
        if (maxId > readThrough) {
            readThrough = maxId;
            MessagesController.getInstance(target.account).markDialogAsRead(target.dialogId, maxId, 0,
                    maxDate, false, target.topicId, 0, true, 0);
            unread = 0;
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (closed || account != target.account) {
            return;
        }
        if (id == NotificationCenter.appDidLogout || !target.valid() || !FloatingChatService.unlocked()) {
            loggedOut = id == NotificationCenter.appDidLogout;
            listener.stopped();
            return;
        }
        if (id == NotificationCenter.didReceiveNewMessages || id == NotificationCenter.replaceMessagesObjects) {
            if ((long) args[0] != target.dialogId || args.length > 2 && args[2] instanceof Boolean && (boolean) args[2]
                    || id == NotificationCenter.didReceiveNewMessages && args.length > 3 && (int) args[3] != 0) {
                return;
            }
            for (MessageObject object : (ArrayList<MessageObject>) args[1]) {
                TLRPC.Message message = object.messageOwner;
                if (!belongs(message)) {
                    continue;
                }
                if (id == NotificationCenter.didReceiveNewMessages && find(message.id) == null && !message.out && message.unread) {
                    unread++;
                }
                touched.add(message.id);
                put(message);
                if (pendingToken != null && message.params != null && pendingToken.equals(message.params.get("floating_reply"))) {
                    pendingId = message.id;
                    clearDraft();
                    listener.queued();
                }
            }
            sort();
            revision++;
        } else if (id == NotificationCenter.messagesDeleted) {
            long channel = (long) args[1];
            TLGen_Chat chat = target.dialogId < 0 ? MessagesController.getInstance(account).getChat(-target.dialogId) : null;
            long expected = ChatObject.isChannel(chat) ? -target.dialogId : 0;
            if (channel != expected || args.length > 2 && (boolean) args[2]) {
                return;
            }
            for (int messageId : (ArrayList<Integer>) args[0]) {
                deleted.add(messageId);
                TLRPC.Message message = find(messageId);
                if (message != null) {
                    messages.remove(message);
                }
                if (replyId == messageId) {
                    status = LocaleController.getString(R.string.FG_Floating_FullApp);
                    saveDraft(draft);
                }
            }
            revision++;
        } else if (id == NotificationCenter.messageReceivedByServer) {
            if ((long) args[3] != target.dialogId || args.length > 6 && (boolean) args[6]) {
                return;
            }
            int oldId = (int) args[0], newId = (int) args[1];
            Long stable = stableIds.get(oldId);
            if (stable != null) {
                stableIds.put(newId, stable);
            }
            TLRPC.Message message = find(oldId);
            if (message != null) {
                messages.remove(message);
                if (args[2] instanceof TLRPC.Message && belongs((TLRPC.Message) args[2])) {
                    put((TLRPC.Message) args[2]);
                } else {
                    message.id = newId;
                    put(message);
                }
            }
            deleted.add(oldId);
            touched.add(newId);
            if (state.sending() && pendingId == oldId) {
                state.finishSend();
                pendingToken = null;
                status = LocaleController.getString(R.string.FG_Floating_Sent);
                listener.sendFinished(true, pendingText);
            }
            sort();
            revision++;
        } else if (id == NotificationCenter.messageSendError) {
            if (state.sending() && pendingId != 0 && pendingId == (int) args[0]) {
                state.finishSend();
                pendingToken = null;
                status = LocaleController.getString(R.string.FG_Floating_SendError);
                replyId = pendingReplyId;
                listener.sendFinished(false, pendingText);
            }
        }
        listener.changed();
    }

    void close(boolean logout) {
        if (closed) {
            return;
        }
        if (!logout) {
            try {
                handOverDraft();
            } catch (RuntimeException e) {
                FileLog.e(e);
            }
        }
        closed = true;
        state.close();
        requestGeneration++;
        ConnectionsManager.getInstance(target.account).cancelRequestsForGuid(guid);
        if (pendingCheck != null) {
            AndroidUtilities.cancelRunOnUIThread(pendingCheck);
            pendingCheck = null;
        }
        for (int event : events) {
            NotificationCenter.getInstance(target.account).removeObserver(this, event);
        }
        if (logout) {
            SharedPreferences.Editor editor = preferences.edit();
            String prefix = target.owner + ":" + target.account + ":";
            for (String key : preferences.getAll().keySet()) {
                if (key.startsWith(prefix)) {
                    editor.remove(key);
                }
            }
            editor.apply();
        }
        messages.clear();
        deleted.clear();
        touched.clear();
        stableIds.clear();
        draft = "";
        pendingText = null;
        pendingToken = null;
    }
}
