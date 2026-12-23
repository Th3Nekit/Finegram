/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.chats;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.formatString;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;

import com.th3nekit.finegram.core.configs.FinegramChatsConfig;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class FGOwedReplyTracker {

    private static final String PREFS_NAME = "fg_owed_replies";
    private static final String KEY_IGNORED = "ignored_dialogs";
    private static final String PREFIX_DISMISSED = "dismissed_";

    private static final long MIN_WAIT_SECONDS = 0L;
    private static final long TIER_AMBER_SECONDS = 2L * 3600L;
    private static final long TIER_RED_SECONDS = 12L * 3600L;
    private static final long TIER_CRIMSON_SECONDS = 48L * 3600L;

    private static final int COLOR_GREEN = 0xFF38C172;
    private static final int COLOR_AMBER = 0xFFF5A623;
    private static final int COLOR_RED = 0xFFEF5350;
    private static final int COLOR_CRIMSON = 0xFFB71C1C;

    private static volatile SharedPreferences prefs;
    private static volatile boolean loaded;
    private static final Set<Long> ignoredDialogs = ConcurrentHashMap.newKeySet();
    private static final ConcurrentHashMap<Long, Integer> dismissedMessages = new ConcurrentHashMap<>();

    private static final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint pillBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final TextPaint labelPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF ringRect = new RectF();
    private static final RectF pillRect = new RectF();

    static {
        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeCap(Paint.Cap.ROUND);
        pillPaint.setStyle(Paint.Style.FILL);
        pillBorderPaint.setStyle(Paint.Style.STROKE);
        labelPaint.setColor(Color.WHITE);
        labelPaint.setTypeface(AndroidUtilities.bold());
        labelPaint.setTextAlign(Paint.Align.CENTER);
    }

    public static final class State {
        public final int color;
        public final String label;
        public final float sweepAngle;
        public final int messageId;
        float cachedPillW = -1f;

        State(int color, String label, float sweepAngle, int messageId) {
            this.color = color;
            this.label = label;
            this.sweepAngle = sweepAngle;
            this.messageId = messageId;
        }
    }

    private FGOwedReplyTracker() {
    }

    private static boolean containsQuestionMark(CharSequence text) {
        if (text == null) {
            return false;
        }
        if (text instanceof String) {
            return ((String) text).indexOf('?') >= 0;
        }
        int len = text.length();
        for (int i = 0; i < len; i++) {
            if (text.charAt(i) == '?') {
                return true;
            }
        }
        return false;
    }

    private static final Paint.FontMetrics LABEL_FONT_METRICS = new Paint.FontMetrics();

    private static void ensureLoaded() {
        if (loaded) return;
        synchronized (FGOwedReplyTracker.class) {
            if (loaded) return;
            Context ctx = ApplicationLoader.applicationContext;
            if (ctx == null) return;
            prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            Set<String> rawIgnored = prefs.getStringSet(KEY_IGNORED, null);
            if (rawIgnored != null) {
                for (String s : rawIgnored) {
                    try {
                        ignoredDialogs.add(Long.parseLong(s));
                    } catch (Throwable ignored) {
                    }
                }
            }
            for (java.util.Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
                String k = entry.getKey();
                if (k != null && k.startsWith(PREFIX_DISMISSED) && entry.getValue() instanceof Integer) {
                    try {
                        long did = Long.parseLong(k.substring(PREFIX_DISMISSED.length()));
                        dismissedMessages.put(did, (Integer) entry.getValue());
                    } catch (Throwable ignored) {
                    }
                }
            }
            loaded = true;
        }
    }

    public static boolean isEnabled() {
        return FinegramChatsConfig.INSTANCE.getShowOwedReplyIndicator();
    }

    public static boolean isIgnored(long dialogId) {
        ensureLoaded();
        return ignoredDialogs.contains(dialogId);
    }

    public static void toggleIgnored(long dialogId) {
        ensureLoaded();
        if (ignoredDialogs.contains(dialogId)) {
            ignoredDialogs.remove(dialogId);
        } else {
            ignoredDialogs.add(dialogId);
        }
        if (prefs != null) {
            HashSet<String> out = new HashSet<>(ignoredDialogs.size());
            for (Long id : ignoredDialogs) out.add(String.valueOf(id));
            prefs.edit().putStringSet(KEY_IGNORED, out).apply();
        }
    }

    public static void dismissCurrent(long dialogId, int topMessageId) {
        if (dialogId <= 0 || topMessageId <= 0) return;
        ensureLoaded();
        dismissedMessages.put(dialogId, topMessageId);
        if (prefs != null) {
            prefs.edit().putInt(PREFIX_DISMISSED + dialogId, topMessageId).apply();
        }
    }

    public static State evaluate(int account, long dialogId, MessageObject fallbackMessage) {
        if (!isEnabled() || dialogId <= 0 || !DialogObject.isUserDialog(dialogId)) return null;
        MessagesController mc = MessagesController.getInstance(account);
        TLRPC.Dialog dialog = mc.dialogs_dict.get(dialogId);
        TLRPC.User user = mc.getUser(dialogId);
        if (dialog == null || user == null) return null;
        MessageObject latest = fallbackMessage != null && fallbackMessage.messageOwner != null && fallbackMessage.messageOwner.action == null ? fallbackMessage : null;
        java.util.ArrayList<MessageObject> recent = mc.dialogMessage != null ? mc.dialogMessage.get(dialogId) : null;
        if (recent != null && !recent.isEmpty()) {
            for (int i = 0; i < recent.size(); i++) {
                MessageObject m = recent.get(i);
                if (m == null || m.messageOwner == null || m.messageOwner.action != null) continue;
                if (latest == null || isNewerMessage(m, latest)) {
                    latest = m;
                }
            }
        }
        return evaluate(account, dialog, latest, user);
    }

    private static boolean isNewerMessage(MessageObject candidate, MessageObject current) {
        if (candidate.messageOwner.date != current.messageOwner.date) {
            return candidate.messageOwner.date > current.messageOwner.date;
        }
        int cid = candidate.getId();
        int curId = current.getId();
        if (cid < 0 && curId > 0) return true;
        if (curId < 0 && cid > 0) return false;
        return cid > curId;
    }

    public static State evaluate(int account, TLRPC.Dialog dialog, MessageObject topMessage, TLRPC.User user) {
        if (!isEnabled() || dialog == null || topMessage == null || user == null) return null;
        long dialogId = dialog.id;
        if (dialogId <= 0 || !DialogObject.isUserDialog(dialogId)) return null;
        if (user.bot || user.self || UserObject.isDeleted(user) || UserObject.isReplyUser(user) || UserObject.isUserSelf(user)) {
            return null;
        }
        if (user.id == 777000L || user.id == 42777L) return null;
        ensureLoaded();
        if (ignoredDialogs.contains(dialogId)) return null;
        if (dialog.unread_count <= 0 && !dialog.unread_mark) return null;
        if (topMessage.isOutOwner() || topMessage.messageOwner == null || topMessage.messageOwner.action != null) {
            return null;
        }
        MessagesController mc = MessagesController.getInstance(account);

        MessageObject target = topMessage;
        java.util.ArrayList<MessageObject> recent = mc.dialogMessage != null ? mc.dialogMessage.get(dialogId) : null;
        if (recent != null && !recent.isEmpty()) {
            for (int i = 0; i < recent.size(); i++) {
                MessageObject m = recent.get(i);
                if (m == null || m.messageOwner == null || m.messageOwner.action != null) continue;
                if (!m.isOutOwner() && m.getId() > target.getId()) {
                    target = m;
                }
            }
        }

        if (!dialog.unread_mark && dialog.read_inbox_max_id > 0 && target.getId() > 0 && target.getId() <= dialog.read_inbox_max_id) {
            return null;
        }
        if (dialog.read_outbox_max_id > 0 && target.getId() > 0 && dialog.read_outbox_max_id > target.getId()) {
            return null;
        }
        if (recent != null && !recent.isEmpty()) {
            int targetId = target.getId();
            int targetDate = target.messageOwner.date;
            for (int i = 0; i < recent.size(); i++) {
                MessageObject m = recent.get(i);
                if (m == null || m.messageOwner == null || m.messageOwner.action != null) continue;
                if (m.isOutOwner()) {
                    if (m.getId() > targetId || (m.getId() < 0 && m.messageOwner.date >= targetDate) || m.messageOwner.date > targetDate) {
                        return null;
                    }
                    if (m.messageOwner.reply_to != null && m.messageOwner.reply_to.reply_to_msg_id == targetId) {
                        return null;
                    }
                }
            }
        }

        Integer dismissed = dismissedMessages.get(dialogId);
        if (dismissed != null && dismissed == target.getId()) return null;

        long nowSec = ConnectionsManager.getInstance(account).getCurrentTime();
        if (nowSec <= 0) nowSec = System.currentTimeMillis() / 1000L;
        long waitSec = Math.max(0L, nowSec - target.messageOwner.date);
        if (waitSec < MIN_WAIT_SECONDS) return null;

        long weightedSec = waitSec;
        CharSequence text = target.messageText;
        if (containsQuestionMark(text)) {
            weightedSec = (long) (waitSec * 1.5);
        }

        int color;
        float progress;
        if (weightedSec < TIER_AMBER_SECONDS) {
            color = COLOR_GREEN;
            progress = 0.25f + 0.25f * ((float) weightedSec / TIER_AMBER_SECONDS);
        } else if (weightedSec < TIER_RED_SECONDS) {
            color = COLOR_AMBER;
            progress = 0.50f + 0.25f * ((float) (weightedSec - TIER_AMBER_SECONDS) / (TIER_RED_SECONDS - TIER_AMBER_SECONDS));
        } else if (weightedSec < TIER_CRIMSON_SECONDS) {
            color = COLOR_RED;
            progress = 0.75f + 0.20f * ((float) (weightedSec - TIER_RED_SECONDS) / (TIER_CRIMSON_SECONDS - TIER_RED_SECONDS));
        } else {
            color = COLOR_CRIMSON;
            progress = 1.0f;
        }
        return new State(color, formatWait(waitSec), 360f * Math.min(1f, progress), target.getId());
    }

    private static String formatWait(long seconds) {
        long minutes = Math.max(1L, seconds / 60L);
        if (minutes < 60L) {
            return formatString(R.string.FG_OwedReply_Min, (int) minutes);
        }
        long hours = minutes / 60L;
        if (hours < 24L) {
            return formatString(R.string.FG_OwedReply_Hour, (int) hours);
        }
        long days = hours / 24L;
        if (days < 7L) {
            return formatString(R.string.FG_OwedReply_Day, (int) days);
        }
        if (days < 30L) {
            return formatString(R.string.FG_OwedReply_Week, (int) (days / 7L));
        }
        return formatString(R.string.FG_OwedReply_Month, (int) Math.max(1L, days / 30L));
    }

    public static void drawOnAvatar(Canvas canvas, RectF avatarRect, State state, int bgColor) {
        if (canvas == null || avatarRect == null || state == null) return;
        float stroke = dp(2.3f);
        ringPaint.setStrokeWidth(stroke);
        ringPaint.setColor(state.color);
        float pad = dp(2.2f);
        ringRect.set(avatarRect.left - pad, avatarRect.top - pad, avatarRect.right + pad, avatarRect.bottom + pad);
        canvas.drawArc(ringRect, -90f, state.sweepAngle, false, ringPaint);

        labelPaint.setTextSize(dp(9.5f));
        float pillW = state.cachedPillW;
        if (pillW < 0f) {
            float textW = labelPaint.measureText(state.label);
            pillW = Math.max(dp(22f), textW + dp(8f));
            state.cachedPillW = pillW;
        }
        float pillH = dp(14f);
        float cx = avatarRect.centerX();
        float cy = avatarRect.bottom + dp(0.5f);
        pillRect.set(cx - pillW / 2f, cy - pillH / 2f, cx + pillW / 2f, cy + pillH / 2f);

        pillPaint.setColor(state.color);
        canvas.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, pillPaint);
        pillBorderPaint.setStrokeWidth(dp(1.4f));
        pillBorderPaint.setColor(bgColor);
        canvas.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, pillBorderPaint);

        labelPaint.getFontMetrics(LABEL_FONT_METRICS);
        float baseline = pillRect.centerY() - (LABEL_FONT_METRICS.ascent + LABEL_FONT_METRICS.descent) / 2f;
        canvas.drawText(state.label, cx, baseline, labelPaint);
    }
}
