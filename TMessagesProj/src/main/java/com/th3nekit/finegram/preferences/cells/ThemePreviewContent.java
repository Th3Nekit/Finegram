/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.preferences.cells;

import static org.telegram.messenger.LocaleController.getString;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.th3nekit.finegram.core.ui.FGAvatars;
import com.th3nekit.finegram.core.ui.FGTitles;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.Emoji;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.DialogCell;
import org.telegram.ui.Components.ForegroundColorSpanThemable;

import java.util.ArrayList;

public final class ThemePreviewContent {

    private static final int RED = 0, ORANGE = 1, VIOLET = 2, GREEN = 3, CYAN = 4, BLUE = 5, PINK = 6;

    private static final byte[] VOICE = {0, 4, 17, -50, -93, 86, -103, -45, -12, -26, 63, -25, -3, 109, -114, -54, -4, -1,
            -1, -1, -1, -29, -1, -1, -25, -1, -1, -97, -43, 57, -57, -108, 1, -91, -4, -47, 21, 99, 10, 97, 43,
            45, 115, -112, -77, 51, -63, 66, 40, 34, -122, -116, 48, -124, 16, 66, -120, 16, 68, 16, 33, 4, 1};

    private ThemePreviewContent() {
    }

    public static ArrayList<DialogCell.CustomDialog> dialogs() {
        final ArrayList<DialogCell.CustomDialog> list = new ArrayList<>();
        final int now = (int) (System.currentTimeMillis() / 1000);

        final DialogCell.CustomDialog channel = channel(getString(R.string.FG_ThemeDemo_Channel), now);
        channel.pinned = true;
        channel.unread_count = 2;
        list.add(channel);

        final DialogCell.CustomDialog alice = dialog(getString(R.string.FG_ThemeDemo_Alice), "\uD83C\uDF38", PINK, now - 60);
        alice.text = colored(Theme.key_chats_actionMessage, getString(R.string.Typing), "");
        alice.online = true;
        list.add(alice);

        final DialogCell.CustomDialog trip = dialog(getString(R.string.FG_ThemeDemo_Trip), "\u26F5", CYAN, now - 14 * 60);
        trip.text = colored(Theme.key_chats_nameMessage, getString(R.string.FG_ThemeDemo_TripSender) + ": ", getString(R.string.FG_ThemeDemo_TripText));
        trip.unread_count = 12;
        trip.mention = true;
        list.add(trip);

        final DialogCell.CustomDialog mother = dialog(getString(R.string.FG_ThemeDemo_Mother), "\uD83E\uDED6", ORANGE, now - 47 * 60);
        mother.text = colored(Theme.key_chats_draft, getString(R.string.Draft) + ": ", getString(R.string.FG_ThemeDemo_MotherText));
        list.add(mother);

        final DialogCell.CustomDialog guitar = dialog(getString(R.string.FG_ThemeDemo_Guitar), "\uD83C\uDFB8", VIOLET, now - 2 * 60 * 60);
        guitar.text = colored(Theme.key_chats_attachMessage, getString(R.string.AttachAudio), "");
        guitar.online = true;
        guitar.unread_count = 1;
        list.add(guitar);

        final DialogCell.CustomDialog friend = dialog(getString(R.string.FG_ThemeDemo_Friend), "\uD83E\uDD8A", RED, now - 3 * 60 * 60);
        friend.message = getString(R.string.FG_ThemeDemo_FriendText);
        friend.type = 1;
        friend.sent = DialogCell.SENT_STATE_READ;
        list.add(friend);

        final DialogCell.CustomDialog space = dialog(getString(R.string.FG_ThemeDemo_Space), "\uD83D\uDE80", BLUE, now - 5 * 60 * 60);
        space.message = getString(R.string.FG_ThemeDemo_SpaceText);
        space.muted = true;
        space.unread_count = 128;
        list.add(space);

        final DialogCell.CustomDialog secret = dialog(getString(R.string.FG_ThemeDemo_Secret), "\uD83E\uDD89", GREEN, now - 26 * 60 * 60);
        secret.text = colored(Theme.key_chats_attachMessage, getString(R.string.AttachPhoto), "");
        secret.type = 2;
        secret.sent = DialogCell.SENT_STATE_SENT;
        list.add(secret);

        final DialogCell.CustomDialog books = dialog(getString(R.string.FG_ThemeDemo_Books), "\uD83D\uDCDA", ORANGE, now - 30 * 60 * 60);
        books.text = colored(Theme.key_chats_nameMessage, getString(R.string.FG_ThemeDemo_BooksSender) + ": ", getString(R.string.FG_ThemeDemo_BooksText));
        list.add(books);
        return list;
    }

    public static DialogCell.CustomDialog channel(String message, int date) {
        final DialogCell.CustomDialog dialog = new DialogCell.CustomDialog();
        dialog.name = FGTitles.appName();
        dialog.message = message;
        dialog.date = date;
        dialog.verified = true;
        dialog.sent = DialogCell.SENT_STATE_NOTHING;
        dialog.avatar = new Avatar(null, VIOLET);
        return dialog;
    }

    private static DialogCell.CustomDialog dialog(String name, String emoji, int color, int date) {
        final DialogCell.CustomDialog dialog = new DialogCell.CustomDialog();
        dialog.name = name;
        dialog.date = date;
        dialog.message = "";
        dialog.sent = DialogCell.SENT_STATE_NOTHING;
        dialog.avatar = new Avatar(emoji, color);
        return dialog;
    }

    private static CharSequence colored(int key, String start, String rest) {
        final SpannableStringBuilder text = new SpannableStringBuilder(start).append(rest);
        text.setSpan(new ForegroundColorSpanThemable(key), 0, start.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    public static ArrayList<MessageObject> messages(int account) {
        final ArrayList<MessageObject> list = new ArrayList<>();
        final int start = (int) (System.currentTimeMillis() / 1000) - 40 * 60;

        final TLRPC.TL_message day = new TLRPC.TL_message();
        day.message = LocaleController.formatDateChat(start);
        day.date = start;
        final MessageObject dayObject = new MessageObject(account, day, false, false);
        dayObject.type = MessageObject.TYPE_DATE;
        dayObject.contentType = org.telegram.ui.Cells.Messages.ChatItemType.ACTION;
        dayObject.isDateObject = true;
        list.add(0, dayObject);

        final TLRPC.TL_message photo = message(account, false, start);
        photo.media = new TLRPC.TL_messageMediaPhoto();
        photo.media.flags |= 3;
        photo.media.photo = new TLRPC.TL_photo();
        photo.media.photo.file_reference = new byte[0];
        photo.media.photo.id = 1;
        photo.media.photo.date = start;
        final TLRPC.TL_photoSize size = new TLRPC.TL_photoSize();
        size.w = 500;
        size.h = 302;
        size.type = "s";
        size.location = new TLRPC.TL_fileLocationUnavailable();
        photo.media.photo.sizes.add(size);
        markup(photo, getString(R.string.FG_ThemeDemo_Message1));
        react(photo, "\u2764", 2, true);
        final MessageObject photoObject = new MessageObject(account, photo, true, false);
        photoObject.useCustomPhoto = true;
        list.add(0, photoObject);

        final TLRPC.TL_message question = message(account, true, start + 90);
        markup(question, getString(R.string.FG_ThemeDemo_Message2));
        final MessageObject questionObject = new MessageObject(account, question, true, false);
        list.add(0, questionObject);

        final TLRPC.TL_message answer = message(account, false, start + 180);
        answer.flags |= 8;
        answer.reply_to = new TLRPC.TL_messageReplyHeader();
        answer.reply_to.flags |= 16;
        answer.reply_to.reply_to_msg_id = 5;
        markup(answer, getString(R.string.FG_ThemeDemo_Message3));
        final MessageObject answerObject = new MessageObject(account, answer, true, false);
        answerObject.customReplyName = getString(R.string.FromYou);
        answerObject.replyMessageObject = questionObject;
        list.add(0, answerObject);

        final TLRPC.TL_documentAttributeAudio voice = new TLRPC.TL_documentAttributeAudio();
        voice.flags = 1028;
        voice.duration = 7;
        voice.voice = true;
        voice.waveform = VOICE;
        final MessageObject voiceObject = new MessageObject(account, audio(account, true, start + 600, "audio/ogg", voice), true, false);
        voiceObject.audioProgressSec = 3;
        voiceObject.audioProgress = 0.4f;
        voiceObject.useCustomPhoto = true;
        list.add(0, voiceObject);

        final TLRPC.TL_documentAttributeAudio song = new TLRPC.TL_documentAttributeAudio();
        song.duration = 163;
        song.performer = getString(R.string.FG_ThemeDemo_SongPerformer);
        song.title = getString(R.string.FG_ThemeDemo_SongTitle);
        list.add(0, new MessageObject(account, audio(account, false, start + 1200, "audio/mp4", song), true, false));

        final TLRPC.TL_message end = message(account, true, start + 1290);
        markup(end, getString(R.string.FG_ThemeDemo_Message4));
        react(end, "\uD83D\uDD25", 1, false);
        list.add(0, new MessageObject(account, end, true, false));
        return list;
    }

    private static TLRPC.TL_message message(int account, boolean out, int date) {
        final long self = UserConfig.getInstance(account).getClientUserId();
        final TLRPC.TL_message message = new TLRPC.TL_message();
        message.id = 1;
        message.dialog_id = 1;
        message.date = date;
        message.out = out;
        message.flags = out ? 259 : 257;
        message.from_id = new TLGen_Peer_peerUser();
        message.from_id.user_id = out ? self : 0;
        message.peer_id = new TLGen_Peer_peerUser();
        message.peer_id.user_id = out ? 0 : self;
        message.media = new TLRPC.TL_messageMediaEmpty();
        message.message = "";
        return message;
    }

    private static TLRPC.TL_message audio(int account, boolean out, int date, String type, TLRPC.TL_documentAttributeAudio attribute) {
        final TLRPC.TL_message message = message(account, out, date);
        message.id = out ? 1 : 5;
        message.media = new TLRPC.TL_messageMediaDocument();
        message.media.flags |= 3;
        message.media.document = new TLRPC.TL_document();
        message.media.document.mime_type = type;
        message.media.document.file_reference = new byte[0];
        message.media.document.attributes.add(attribute);
        return message;
    }

    private static void react(TLRPC.TL_message message, String emoji, int count, boolean chosen) {
        final TLRPC.TL_reactionEmoji reaction = new TLRPC.TL_reactionEmoji();
        reaction.emoticon = emoji;
        final TLRPC.TL_reactionCount result = new TLRPC.TL_reactionCount();
        result.reaction = reaction;
        result.count = count;
        result.chosen = chosen;
        message.reactions = new TLGen_MessageReactions_messageReactions();
        message.reactions.results.add(result);
    }

    private static void markup(TLRPC.TL_message message, String source) {
        final StringBuilder text = new StringBuilder(source.length());
        TLRPC.MessageEntity open = null;
        for (int i = 0; i < source.length(); i++) {
            final char c = source.charAt(i);
            if (c != '*' && c != '`' && c != '|' && c != '[' && c != ']') {
                text.append(c);
            } else if (open != null) {
                open.length = text.length() - open.offset;
                message.entities.add(open);
                open = null;
            } else {
                open = c == '*' ? new TLRPC.TL_messageEntityBold() : c == '`' ? new TLRPC.TL_messageEntityCode()
                        : c == '|' ? new TLRPC.TL_messageEntitySpoiler() : new TLRPC.TL_messageEntityTextUrl();
                open.url = "https://telegram.org";
                open.offset = text.length();
            }
        }
        message.message = text.toString();
    }

    private static final class Avatar extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final String emoji;
        private final int color;
        private int top, bottom, height;
        private Drawable icon;

        Avatar(String emoji, int color) {
            this.emoji = emoji;
            this.color = color;
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            final Rect bounds = getBounds();
            if (bounds.isEmpty()) return;
            final int from = Theme.getColor(Theme.keys_avatar_background[color]);
            final int to = Theme.getColor(Theme.keys_avatar_background2[color]);
            if (from != top || to != bottom || height != bounds.height()) {
                top = from;
                bottom = to;
                height = bounds.height();
                paint.setShader(new LinearGradient(0, 0, 0, height, from, to, Shader.TileMode.CLAMP));
            }
            rect.set(0, 0, bounds.width(), bounds.height());
            final float radius = FGAvatars.corners(bounds.width(), true);
            canvas.save();
            canvas.translate(bounds.left, bounds.top);
            canvas.drawRoundRect(rect, radius, radius, paint);
            final Drawable icon = icon();
            if (icon != null) {
                final int side = Math.round(bounds.width() * (emoji == null ? .58f : .54f));
                final int x = (bounds.width() - side) / 2, y = (bounds.height() - side) / 2;
                icon.setBounds(x, y, x + side, y + side);
                icon.draw(canvas);
            }
            canvas.restore();
        }

        private Drawable icon() {
            if (icon == null) {
                icon = emoji != null ? Emoji.getEmojiBigDrawable(emoji)
                        : ApplicationLoader.applicationContext.getResources().getDrawable(R.drawable.fg_logo_notch_white, null).mutate();
            }
            return icon;
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter filter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
