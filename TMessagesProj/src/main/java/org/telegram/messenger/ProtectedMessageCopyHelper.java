/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package org.telegram.messenger;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.provider.MediaStore;
import android.text.TextUtils;

import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_iv;
import org.telegram.ui.Components.poll.PollSendParams;

import java.io.File;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.function.LongSupplier;

final class ProtectedMessageCopyHelper {
    private ProtectedMessageCopyHelper() {
    }

    static boolean canCopy(MessageObject messageObject) {
        if (messageObject == null || messageObject.messageOwner == null) {
            return false;
        }
        TLRPC.Message source = messageObject.messageOwner;
        if (source.rich_message != null) {
            return true;
        }
        TLRPC.MessageMedia media = source.media;
        if (media == null || media instanceof TLRPC.TL_messageMediaEmpty || media instanceof TLRPC.TL_messageMediaWebPage) {
            return source.message != null && !source.message.isEmpty();
        }
        if (media.ttl_seconds != 0) {
            return false;
        }
        if (media instanceof TLRPC.TL_messageMediaPoll) {
            return canCopyPoll((TLRPC.TL_messageMediaPoll) media);
        }
        if (media instanceof TLRPC.TL_messageMediaToDo) {
            return ((TLRPC.TL_messageMediaToDo) media).todo != null && UserConfig.getInstance(messageObject.currentAccount).isPremium();
        }
        return media instanceof TLRPC.TL_messageMediaPhoto && media.photo instanceof TLRPC.TL_photo ||
                media instanceof TLRPC.TL_messageMediaDocument && media.document instanceof TLRPC.TL_document ||
                media instanceof TLRPC.TL_messageMediaContact && media.phone_number != null ||
                media instanceof TLRPC.TL_messageMediaGeo || media instanceof TLRPC.TL_messageMediaVenue;
    }

    static SendMessagesHelper.SendMessageParams create(MessageObject messageObject, long peer, boolean hideCaption,
            boolean notify, int scheduleDate, int scheduleRepeatPeriod, MessageObject replyToTopMsg, long payStars,
            long monoForumPeerId, MessageSuggestionParams suggestionParams, boolean canSendPreview, TL_iv.RichMessage article) {
        if (!canCopy(messageObject) || !messageObject.canForwardMessage()) {
            return null;
        }
        TLRPC.Message source = messageObject.messageOwner;
        TLRPC.MessageMedia media = source.media;
        SendMessagesHelper.SendMessageParams params = new SendMessagesHelper.SendMessageParams();
        params.peer = peer;
        params.notify = notify;
        params.scheduleDate = scheduleDate;
        params.scheduleRepeatPeriod = scheduleRepeatPeriod;
        params.replyToMsg = replyToTopMsg;
        params.replyToTopMsg = replyToTopMsg;
        params.payStars = payStars;
        params.monoForumPeer = monoForumPeerId;
        params.suggestionParams = suggestionParams;
        params.invert_media = source.invert_media;
        params.searchLinks = false;
        if (source.rich_message != null) {
            if (article == null) {
                return null;
            }
            params.richMessage = article;
            return params;
        }
        boolean text = media == null || media instanceof TLRPC.TL_messageMediaEmpty || media instanceof TLRPC.TL_messageMediaWebPage;
        if (text) {
            params.message = source.message;
            if (canSendPreview && media instanceof TLRPC.TL_messageMediaWebPage && media.webpage != null && !TextUtils.isEmpty(media.webpage.url)) {
                params.mediaWebPage = new TLRPC.TL_messageMediaWebPage();
                params.mediaWebPage.flags = media.flags;
                params.mediaWebPage.force_large_media = media.force_large_media;
                params.mediaWebPage.force_small_media = media.force_small_media;
                params.mediaWebPage.manual = media.manual;
                params.mediaWebPage.safe = media.safe;
                params.webPage = params.mediaWebPage.webpage = media.webpage;
            }
        } else if (media instanceof TLRPC.TL_messageMediaPhoto && media.live_photo && media.document instanceof TLRPC.TL_document) {
            File image = localFile(messageObject, media.photo);
            File video = localFile(messageObject, media.document);
            TLRPC.TL_photo cover = image == null || video == null ? null : createPhoto(messageObject.currentAccount, image);
            if (cover == null) {
                return null;
            }
            params.document = createUpload(messageObject, media.document, video);
            params.path = copyForUpload(video);
            params.cover = cover.sizes.get(cover.sizes.size() - 1);
            params.isLivePhoto = true;
        } else if (media instanceof TLRPC.TL_messageMediaPhoto) {
            File local = localFile(messageObject, media.photo);
            params.photo = local == null ? null : createPhoto(messageObject.currentAccount, local);
            if (params.photo == null) {
                return null;
            }
        } else if (media instanceof TLRPC.TL_messageMediaDocument) {
            if (needsUpload(messageObject)) {
                File local = localFile(messageObject, media.document);
                if (local == null) {
                    return null;
                }
                params.document = createUpload(messageObject, media.document, local);
                params.path = copyForUpload(local);
                File coverFile = media.video_cover instanceof TLRPC.TL_photo ? localFile(messageObject, media.video_cover) : null;
                TLRPC.TL_photo cover = coverFile == null ? null : createPhoto(messageObject.currentAccount, coverFile);
                if (cover != null) {
                    params.cover = cover.sizes.get(cover.sizes.size() - 1);
                }
            } else {
                params.document = (TLRPC.TL_document) copyObject(media.document);
                params.path = source.attachPath;
            }
        } else if (media instanceof TLRPC.TL_messageMediaPoll) {
            params.poll = createPoll((TLRPC.TL_messageMediaPoll) media);
            params.invert_media = true;
        } else if (media instanceof TLRPC.TL_messageMediaToDo) {
            params.todo = new TLRPC.TL_messageMediaToDo();
            params.todo.todo = copyObject(((TLRPC.TL_messageMediaToDo) media).todo);
        } else if (media instanceof TLRPC.TL_messageMediaContact) {
            params.user = new TLRPC.TL_userContact_old2();
            params.user.phone = media.phone_number;
            params.user.first_name = media.first_name;
            params.user.last_name = media.last_name;
            params.user.id = media.user_id;
            if (media.vcard != null && !media.vcard.isEmpty()) {
                TLRPC.TL_reastrictionReason reason = new TLRPC.TL_reastrictionReason();
                reason.platform = "";
                reason.reason = "";
                reason.text = media.vcard;
                params.user.restriction_reason.add(reason);
            }
        } else {
            params.location = copyObject(media);
            if (params.location == null) {
                return null;
            }
        }
        boolean captioned = params.photo != null || params.document != null || params.poll != null;
        if (captioned) {
            params.caption = hideCaption ? "" : source.message;
            params.hasMediaSpoilers = media.spoiler;
            params.parentObject = "sent_" + (source.peer_id == null ? 0 : source.peer_id.channel_id) + "_" + messageObject.getId();
        }
        if ((text || !hideCaption && captioned) && source.entities != null && !source.entities.isEmpty()) {
            params.entities = new ArrayList<>();
            for (TLRPC.MessageEntity entity : source.entities) {
                TLRPC.MessageEntity copy = copyObject(entity);
                if (copy == null) {
                    return null;
                }
                params.entities.add(copy);
            }
        }
        if (params.poll != null) {
            params.pollSendParams = new PollSendParams(null, params.poll, 0, params.caption, params.entities, correctAnswers((TLRPC.TL_messageMediaPoll) media));
        }
        return params;
    }

    private static boolean canCopyPoll(TLRPC.TL_messageMediaPoll media) {
        if (media.poll == null || media.attached_media != null || media.poll.quiz && correctAnswers(media).isEmpty()) {
            return false;
        }
        for (TLRPC.PollAnswer answer : media.poll.answers) {
            if (answer.media != null) {
                return false;
            }
        }
        return !media.poll.answers.isEmpty();
    }

    private static ArrayList<Integer> correctAnswers(TLRPC.TL_messageMediaPoll media) {
        ArrayList<Integer> correct = new ArrayList<>();
        if (!media.poll.quiz || media.results == null || media.results.results == null) {
            return correct;
        }
        for (TLRPC.PollAnswerVoters voters : media.results.results) {
            for (int a = 0; voters.correct && a < media.poll.answers.size(); a++) {
                if (Arrays.equals(media.poll.answers.get(a).option, voters.option)) {
                    correct.add(a);
                }
            }
        }
        return correct;
    }

    private static TLRPC.TL_messageMediaPoll createPoll(TLRPC.TL_messageMediaPoll source) {
        TLRPC.TL_messageMediaPoll copy = new TLRPC.TL_messageMediaPoll();
        copy.poll = new TLRPC.TL_poll();
        copy.poll.public_voters = source.poll.public_voters;
        copy.poll.multiple_choice = source.poll.multiple_choice;
        copy.poll.open_answers = source.poll.open_answers;
        copy.poll.revoting_disabled = source.poll.revoting_disabled;
        copy.poll.shuffle_answers = source.poll.shuffle_answers;
        copy.poll.quiz = source.poll.quiz;
        copy.poll.creator = true;
        copy.poll.question = copyObject(source.poll.question);
        for (TLRPC.PollAnswer answer : source.poll.answers) {
            TLRPC.TL_pollAnswer added = new TLRPC.TL_pollAnswer();
            added.text = copyObject(answer.text);
            added.option = new byte[]{(byte) (48 + copy.poll.answers.size())};
            copy.poll.answers.add(added);
        }
        copy.results = new TLRPC.TL_pollResults();
        if (source.results != null && !TextUtils.isEmpty(source.results.solution)) {
            copy.results.solution = source.results.solution;
            copy.results.solution_entities = new ArrayList<>(source.results.solution_entities);
            copy.results.flags |= 16;
        }
        return copy;
    }

    private static TLRPC.TL_photo createPhoto(int account, File file) {
        TLRPC.TL_photo photo = SendMessagesHelper.getInstance(account).generatePhotoSizes(null, file.getAbsolutePath(), null, false);
        if (photo == null || photo.sizes.isEmpty()) {
            return null;
        }
        TLRPC.PhotoSize large = photo.sizes.get(photo.sizes.size() - 1);
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        if (photo.sizes.size() > 1 && "image/jpeg".equals(options.outMimeType) && options.outWidth >= large.w && options.outHeight >= large.h) {
            File target = new File(FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE), large.location.volume_id + "_" + large.location.local_id + ".jpg");
            if (!AndroidUtilities.copyFileSafe(file, target)) {
                return null;
            }
            large.w = options.outWidth;
            large.h = options.outHeight;
            large.size = (int) target.length();
            int side = Math.max(large.w, large.h);
            large.type = side <= 320 ? "m" : side <= 800 ? "x" : side <= 1280 ? "y" : "w";
        }
        return photo;
    }

    private static TLRPC.TL_document createUpload(MessageObject messageObject, TLRPC.Document source, File file) {
        TLRPC.TL_document document = (TLRPC.TL_document) copyObject(source);
        document.id = 0;
        document.access_hash = 0;
        document.dc_id = 0;
        document.file_reference = new byte[0];
        document.localPath = null;
        document.thumbs.clear();
        document.video_thumbs.clear();
        document.flags &= ~3;
        Bitmap bitmap = createThumb(messageObject, source, file);
        if (bitmap != null) {
            TLRPC.PhotoSize thumb = ImageLoader.scaleAndSaveImage(bitmap, 320, 320, 80, false);
            bitmap.recycle();
            if (thumb != null) {
                document.thumbs.add(thumb);
                document.flags |= 1;
            }
        }
        return document;
    }

    private static Bitmap createThumb(MessageObject messageObject, TLRPC.Document source, File file) {
        try {
            TLRPC.PhotoSize size = FileLoader.getClosestPhotoSizeWithSize(source.thumbs, 320, false, null, true);
            File thumb = size == null || size.location == null ? null : existingFile(messageObject.currentAccount, size);
            Bitmap bitmap = thumb == null ? null : BitmapFactory.decodeFile(thumb.getAbsolutePath());
            if (bitmap == null && source.mime_type != null && source.mime_type.startsWith("video/")) {
                bitmap = SendMessagesHelper.createVideoThumbnail(file.getAbsolutePath(), MediaStore.Video.Thumbnails.MINI_KIND);
            } else if (bitmap == null && source.mime_type != null && source.mime_type.startsWith("image/")) {
                bitmap = ImageLoader.loadBitmap(file.getAbsolutePath(), null, 320, 320, true);
            }
            return bitmap;
        } catch (Throwable e) {
            FileLog.e(e);
            return null;
        }
    }

    private static String copyForUpload(File file) {
        File directory = FileLoader.getDirectory(FileLoader.MEDIA_DIR_CACHE);
        String name = file.getName();
        int dot = name.lastIndexOf('.');
        File copy = new File(directory, "copy_" + Math.abs(Utilities.random.nextInt()) + "_" + file.length() + (dot < 0 ? "" : name.substring(dot)));
        if (directory.getUsableSpace() > file.length() * 2 && AndroidUtilities.copyFileSafe(file, copy)) {
            return copy.getAbsolutePath();
        }
        copy.delete();
        return file.getAbsolutePath();
    }

    static boolean isPlainFile(TLRPC.Document document) {
        for (TLRPC.DocumentAttribute attribute : document.attributes) {
            if (attribute instanceof TLRPC.TL_documentAttributeVideo || attribute instanceof TLRPC.TL_documentAttributeAudio
                    || attribute instanceof TLRPC.TL_documentAttributeAnimated) {
                return false;
            }
        }
        return true;
    }

    static ArrayList<TLObject> files(MessageObject messageObject, TL_iv.RichMessage article) {
        ArrayList<TLObject> files = new ArrayList<>();
        TLRPC.MessageMedia media = messageObject.messageOwner.media;
        if (messageObject.messageOwner.rich_message != null) {
            if (article != null) {
                files.addAll(article.photos);
                files.addAll(article.documents);
            }
        } else if (media instanceof TLRPC.TL_messageMediaPhoto) {
            files.add(media.photo);
            if (media.live_photo && media.document instanceof TLRPC.TL_document) {
                files.add(media.document);
            }
        } else if (needsUpload(messageObject)) {
            files.add(media.document);
            if (media.video_cover instanceof TLRPC.TL_photo) {
                files.add(media.video_cover);
            }
        }
        return files;
    }

    static TLRPC.PhotoSize largestSize(TLRPC.Photo photo) {
        return photo == null ? null : FileLoader.getClosestPhotoSizeWithSize(photo.sizes, AndroidUtilities.getPhotoSize(true), false, null, true);
    }

    private static File existingFile(int account, TLObject attach) {
        FileLoader loader = FileLoader.getInstance(account);
        for (int a = 0; a < 2; a++) {
            File file = loader.getPathToAttach(attach, null, a == 1, true);
            if (file != null && file.isFile() && file.length() > 0) {
                return file;
            }
        }
        return null;
    }

    static File localFile(MessageObject messageObject, TLObject media) {
        if (media instanceof TLRPC.Photo) {
            TLRPC.PhotoSize size = largestSize((TLRPC.Photo) media);
            return size == null || size.location == null ? null : existingFile(messageObject.currentAccount, size);
        }
        String attachPath = messageObject.messageOwner.attachPath;
        if (!TextUtils.isEmpty(attachPath) && media == messageObject.messageOwner.media.document) {
            File file = new File(attachPath);
            if (file.isFile() && file.length() > 0) {
                return file;
            }
        }
        return existingFile(messageObject.currentAccount, media);
    }

    static boolean replaceIds(Object target, HashMap<Long, Long> ids) {
        try {
            replaceIds(target, ids, new IdentityHashMap<>());
            return true;
        } catch (IllegalAccessException e) {
            FileLog.e(e);
            return false;
        }
    }

    private static void replaceIds(Object target, HashMap<Long, Long> ids, IdentityHashMap<Object, Boolean> seen) throws IllegalAccessException {
        if (target instanceof ArrayList) {
            for (Object value : (ArrayList<?>) target) {
                replaceIds(value, ids, seen);
            }
            return;
        }
        if (!(target instanceof TLObject) || seen.put(target, Boolean.TRUE) != null) {
            return;
        }
        for (Field field : target.getClass().getFields()) {
            if (Modifier.isStatic(field.getModifiers())) {
                continue;
            }
            if (field.getType() == long.class) {
                Long id = field.getName().endsWith("_id") ? ids.get(field.getLong(target)) : null;
                if (id != null) {
                    field.setLong(target, id);
                }
            } else if (!field.getType().isPrimitive()) {
                replaceIds(field.get(target), ids, seen);
            }
        }
    }

    static boolean needsUpload(MessageObject messageObject) {
        TLRPC.MessageMedia media = messageObject.messageOwner.media;
        if (media instanceof TLRPC.TL_messageMediaPhoto) {
            return true;
        }
        if (!(media instanceof TLRPC.TL_messageMediaDocument)) {
            return false;
        }
        TLRPC.Document document = media.document;
        return !MessageObject.isStickerDocument(document) && !MessageObject.isAnimatedStickerDocument(document, true)
                && !MessageObject.isVideoStickerDocument(document);
    }

    @SuppressWarnings("unchecked")
    static <T extends TLObject> T copyObject(T source) {
        try {
            return (T) copyValue(source, new IdentityHashMap<>());
        } catch (ReflectiveOperationException e) {
            throw new IllegalArgumentException("Cannot copy protected message content", e);
        }
    }

    private static Object copyValue(Object source, IdentityHashMap<Object, Object> copies) throws ReflectiveOperationException {
        if (source == null) {
            return null;
        }
        Object existing = copies.get(source);
        if (existing != null) {
            return existing;
        }
        if (source instanceof TLObject) {
            Object copy = source.getClass().getDeclaredConstructor().newInstance();
            copies.put(source, copy);
            for (Field field : source.getClass().getFields()) {
                if (!Modifier.isStatic(field.getModifiers())) {
                    field.set(copy, copyValue(field.get(source), copies));
                }
            }
            return copy;
        }
        if (source instanceof ArrayList) {
            ArrayList<?> list = (ArrayList<?>) source;
            ArrayList<Object> copy = new ArrayList<>(list.size());
            copies.put(source, copy);
            for (Object value : list) {
                copy.add(copyValue(value, copies));
            }
            return copy;
        }
        if (source.getClass().isArray()) {
            int length = Array.getLength(source);
            Object copy = Array.newInstance(source.getClass().getComponentType(), length);
            copies.put(source, copy);
            if (source.getClass().getComponentType().isPrimitive()) {
                System.arraycopy(source, 0, copy, 0, length);
            } else {
                for (int i = 0; i < length; i++) {
                    Array.set(copy, i, copyValue(Array.get(source, i), copies));
                }
            }
            return copy;
        }
        return source;
    }

    static SendMessagesHelper.SendMessageParams takeLongCaption(SendMessagesHelper.SendMessageParams params, int limit) {
        if (params.caption == null || params.poll != null || params.caption.length() <= limit) {
            return null;
        }
        SendMessagesHelper.SendMessageParams text = new SendMessagesHelper.SendMessageParams();
        text.message = params.caption;
        text.entities = params.entities;
        text.peer = params.peer;
        text.notify = params.notify;
        text.scheduleDate = params.scheduleDate;
        text.scheduleRepeatPeriod = params.scheduleRepeatPeriod;
        text.replyToMsg = params.replyToMsg;
        text.replyToTopMsg = params.replyToTopMsg;
        text.payStars = params.payStars;
        text.monoForumPeer = params.monoForumPeer;
        text.suggestionParams = params.suggestionParams;
        text.searchLinks = false;
        params.caption = "";
        params.entities = null;
        return text;
    }

    static void assignGroups(ArrayList<MessageObject> sources, ArrayList<SendMessagesHelper.SendMessageParams> copies, LongSupplier nextGroupId) {
        for (int start = 0; start < sources.size();) {
            MessageObject source = sources.get(start);
            long originalGroupId = source.getGroupId();
            int end = start + 1;
            if (originalGroupId != 0 && canGroup(source, copies.get(start))) {
                while (end < sources.size() && end - start < 10 && sources.get(end).getGroupId() == originalGroupId &&
                        sourceDialogId(sources.get(end)) == sourceDialogId(source) && canGroup(sources.get(end), copies.get(end))) {
                    end++;
                }
                if (end - start > 1) {
                    long groupId;
                    do {
                        groupId = nextGroupId.getAsLong();
                    } while (groupId == 0);
                    for (int i = start; i < end; i++) {
                        SendMessagesHelper.SendMessageParams params = copies.get(i);
                        params.params = new HashMap<>();
                        params.params.put("groupId", Long.toString(groupId));
                        if (i == end - 1) {
                            params.params.put("final", "1");
                        }
                    }
                }
            }
            start = end;
        }
    }

    private static boolean canGroup(MessageObject source, SendMessagesHelper.SendMessageParams params) {
        return (params.photo != null || params.document != null) && !source.isVoice() && !source.isRoundVideo() &&
                !source.isSticker() && !source.isAnimatedSticker() && !source.isGif();
    }

    private static long sourceDialogId(MessageObject source) {
        return source.messageOwner.peer_id == null ? source.messageOwner.dialog_id : DialogObject.getPeerDialogId(source.messageOwner.peer_id);
    }
}
