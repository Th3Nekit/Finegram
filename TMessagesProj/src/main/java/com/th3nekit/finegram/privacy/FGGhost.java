/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 *
 * Some ideas come from re:extera (GPL-3.0, Copyright the re:extera authors, https://github.com/fossSquad/re-extera).
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.privacy;

import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_account;
import org.telegram.tgnet.tl.TL_stories;

import com.th3nekit.finegram.core.configs.FinegramPrivacyConfig;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

public final class FGGhost {

    private static final Set<TLObject> attentionReads = Collections.synchronizedSet(
            Collections.newSetFromMap(new WeakHashMap<>()));
    private static final Set<TLObject> explicitReads = Collections.synchronizedSet(
            Collections.newSetFromMap(new WeakHashMap<>()));
    private static final ThreadLocal<Integer> explicitReadDepth = new ThreadLocal<>();

    public static void runExplicitRead(Runnable action) {
        if (action == null) return;
        Integer prev = explicitReadDepth.get();
        int next = (prev == null ? 0 : prev) + 1;
        explicitReadDepth.set(next);
        try {
            action.run();
        } finally {
            if (next <= 1) {
                explicitReadDepth.remove();
            } else {
                explicitReadDepth.set(next - 1);
            }
        }
    }

    public static boolean isExplicitReadActive() {
        Integer depth = explicitReadDepth.get();
        return depth != null && depth > 0;
    }

    public static void allowExplicitRead(TLObject request) {
        if (request != null) {
            explicitReads.add(request);
        }
    }

    private FGGhost() {
    }

    public static final String SHORTCUT_ID = "fg_ghost";
    public static final String SHORTCUT_ACTION = "com.th3nekit.finegram.GHOST_OPEN";

    public static androidx.core.content.pm.ShortcutInfoCompat launcherShortcut(android.content.Context context) {
        final android.content.Intent intent = new android.content.Intent(context, org.telegram.ui.LaunchActivity.class);
        intent.setAction(SHORTCUT_ACTION);
        final String label = org.telegram.messenger.LocaleController.getString(org.telegram.messenger.R.string.FG_GhostShortcut);
        return new androidx.core.content.pm.ShortcutInfoCompat.Builder(context, SHORTCUT_ID)
                .setShortLabel(label)
                .setLongLabel(org.telegram.messenger.LocaleController.getString(org.telegram.messenger.R.string.FG_GhostShortcut_Long))
                .setIcon(androidx.core.graphics.drawable.IconCompat.createWithResource(context, org.telegram.messenger.R.drawable.fg_shortcut_ghost))
                .setRank(1)
                .setIntent(intent)
                .build();
    }

    public static boolean onLaunchIntent(android.content.Intent intent) {
        if (intent == null || !SHORTCUT_ACTION.equals(intent.getAction())) return false;
        intent.setAction(android.content.Intent.ACTION_MAIN);
        if (on()) return true;
        FinegramPrivacyConfig.INSTANCE.setGhostMode(true);
        org.telegram.messenger.AndroidUtilities.runOnUIThread(() -> {
            try {
                org.telegram.ui.Components.BulletinFactory.global().createSimpleBulletin(
                        org.telegram.messenger.R.raw.chats_infotip,
                        org.telegram.messenger.LocaleController.getString(org.telegram.messenger.R.string.FG_GhostShortcut_Enabled)).show();
            } catch (Throwable ignored) {
            }
        }, 900);
        return true;
    }

    public static final int PASS = 0;
    public static final int DROP = 1;

    public static void toggle() {
        final boolean enable = !on();
        FinegramPrivacyConfig.INSTANCE.setGhostMode(enable);
        if (enable) hideDefaultsIfEmpty();
        org.telegram.messenger.NotificationCenter.getGlobalInstance().postNotificationName(
                org.telegram.messenger.NotificationCenter.mainUserInfoChanged);
        org.telegram.ui.Components.BulletinFactory.global().createSimpleBulletin(
                org.telegram.messenger.R.raw.chats_infotip,
                org.telegram.messenger.LocaleController.getString(enable
                        ? org.telegram.messenger.R.string.FG_GhostShortcut_Enabled
                        : org.telegram.messenger.R.string.FG_Ghost_Disabled)).show();
    }

    public static void hideDefaultsIfEmpty() {
        final FinegramPrivacyConfig config = FinegramPrivacyConfig.INSTANCE;
        if (config.getGhostHideOnline() || config.getGhostHideTyping() || config.getGhostHideReading()
                || config.getGhostHideStoryViews() || config.getGhostOfflineAfterSend()) return;
        config.setGhostHideOnline(true);
        config.setGhostHideTyping(true);
        config.setGhostHideReading(true);
    }

    public static int toggleTitle() {
        return on() ? org.telegram.messenger.R.string.FG_Ghost_TurnOff : org.telegram.messenger.R.string.FG_Ghost_TurnOn;
    }

    public static boolean showsOwnLastSeen() {
        return on() && FinegramPrivacyConfig.INSTANCE.getGhostHideOnline() && FinegramPrivacyConfig.INSTANCE.getOwnLastSeen();
    }

    public static boolean on() {
        return FinegramPrivacyConfig.INSTANCE.getGhostMode();
    }

    public static int decide(TLObject request) {
        if (attentionReads.remove(request)) return PASS;
        if (explicitReads.remove(request)) return PASS;
        if (request == null || !on()) return PASS;

        if (!FGGhostExceptions.empty() && FGGhostExceptions.excluded(peerOf(request))) {
            return PASS;
        }

        if (FinegramPrivacyConfig.INSTANCE.getGhostHideReading() && isReading(request)) {
            return DROP;
        }
        if (FinegramPrivacyConfig.INSTANCE.getGhostHideTyping() && isTyping(request)) {
            return DROP;
        }
        if (FinegramPrivacyConfig.INSTANCE.getGhostHideStoryViews() && isStoryView(request)) {
            return DROP;
        }
        return PASS;
    }

    public static void allowAttentionRead(TLObject request) {
        if (request instanceof TLRPC.TL_messages_readMessageContents
                || request instanceof TLRPC.TL_channels_readMessageContents) {
            attentionReads.add(request);
        }
    }

    public static void amend(TLObject request) {
        if (request == null || !on()) return;
        if (FinegramPrivacyConfig.INSTANCE.getGhostHideOnline()
                && request instanceof TL_account.updateStatus) {
            ((TL_account.updateStatus) request).offline = true;
        }
    }

    public static TLObject fakeAnswer(TLObject request) {
        if (isStoryView(request)) {
            return new TLRPC.TL_boolTrue();
        }
        return null;
    }

    public static void afterSend(int account, TLObject request) {
        if (request == null || !on()) return;
        if (!FinegramPrivacyConfig.INSTANCE.getGhostOfflineAfterSend()) return;
        if (!isSending(request)) return;
        Utilities.globalQueue.postRunnable(() -> {
            try {
                final TL_account.updateStatus offline = new TL_account.updateStatus();
                offline.offline = true;
                ConnectionsManager.getInstance(account).sendRequest(offline, (response, error) -> {});
            } catch (Throwable ignored) {
            }
        });
    }

    private static long peerOf(TLObject request) {
        try {
            if (request instanceof TLRPC.TL_messages_readHistory) {
                return peerId(((TLRPC.TL_messages_readHistory) request).peer);
            }
            if (request instanceof TLRPC.TL_messages_setTyping) {
                return peerId(((TLRPC.TL_messages_setTyping) request).peer);
            }
            if (request instanceof TLRPC.TL_messages_readMentions) {
                return peerId(((TLRPC.TL_messages_readMentions) request).peer);
            }
            if (request instanceof TLRPC.TL_messages_readReactions) {
                return peerId(((TLRPC.TL_messages_readReactions) request).peer);
            }
            if (request instanceof TLRPC.TL_channels_readHistory) {
                final TLRPC.TL_channels_readHistory typed = (TLRPC.TL_channels_readHistory) request;
                return typed.channel == null ? 0 : -typed.channel.channel_id;
            }
            if (request instanceof TLRPC.TL_messages_readDiscussion) {
                return peerId(((TLRPC.TL_messages_readDiscussion) request).peer);
            }
            if (request instanceof TLRPC.TL_messages_readSavedHistory) {
                return peerId(((TLRPC.TL_messages_readSavedHistory) request).parent_peer);
            }
            if (request instanceof TL_stories.TL_stories_readStories) {
                return peerId(((TL_stories.TL_stories_readStories) request).peer);
            }
            if (request instanceof TL_stories.TL_stories_incrementStoryViews) {
                return peerId(((TL_stories.TL_stories_incrementStoryViews) request).peer);
            }
            if (request instanceof TLRPC.TL_messages_setEncryptedTyping) {
                return secretId(((TLRPC.TL_messages_setEncryptedTyping) request).peer);
            }
            if (request instanceof TLRPC.TL_messages_readEncryptedHistory) {
                return secretId(((TLRPC.TL_messages_readEncryptedHistory) request).peer);
            }
            if (request instanceof TLRPC.TL_channels_readMessageContents) {
                final TLRPC.TL_channels_readMessageContents typed = (TLRPC.TL_channels_readMessageContents) request;
                return typed.channel == null ? 0 : -typed.channel.channel_id;
            }
        } catch (Throwable ignored) {
        }
        return 0;
    }

    private static long secretId(TLRPC.TL_inputEncryptedChat peer) {
        return peer == null ? 0 : org.telegram.messenger.DialogObject.makeEncryptedDialogId(peer.chat_id);
    }

    private static long peerId(TLRPC.InputPeer peer) {
        if (peer == null) {
            return 0;
        }
        if (peer.user_id != 0) {
            return peer.user_id;
        }
        if (peer.chat_id != 0) {
            return -peer.chat_id;
        }
        if (peer.channel_id != 0) {
            return -peer.channel_id;
        }
        return 0;
    }

    private static boolean isReading(TLObject request) {
        return request instanceof TLRPC.TL_messages_readHistory
                || request instanceof TLRPC.TL_channels_readHistory
                || request instanceof TLRPC.TL_messages_readDiscussion
                || request instanceof TLRPC.TL_messages_readEncryptedHistory
                || request instanceof TLRPC.TL_messages_readSavedHistory
                || request instanceof TLRPC.TL_channels_readMessageContents
                || request instanceof TLRPC.TL_messages_readMessageContents;
    }

    private static boolean isTyping(TLObject request) {
        return request instanceof TLRPC.TL_messages_setTyping
                || request instanceof TLRPC.TL_messages_setEncryptedTyping;
    }

    private static boolean isStoryView(TLObject request) {
        return request instanceof TL_stories.TL_stories_readStories
                || request instanceof TL_stories.TL_stories_incrementStoryViews;
    }

    private static boolean isSending(TLObject request) {
        return request instanceof TLRPC.TL_messages_sendMessage
                || request instanceof TLRPC.TL_messages_sendMedia
                || request instanceof TLRPC.TL_messages_sendMultiMedia
                || request instanceof TLRPC.TL_messages_sendEncrypted
                || request instanceof TLRPC.TL_messages_sendEncryptedFile
                || request instanceof TLRPC.TL_messages_sendEncryptedMultiMedia
                || request instanceof TLRPC.TL_messages_forwardMessages
                || request instanceof TLRPC.TL_messages_sendInlineBotResult
                || request instanceof TLRPC.TL_messages_editMessage
                || request instanceof TLRPC.TL_messages_sendReaction;
    }
}
