/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package org.telegram.messenger;

import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.Components.Bulletin;
import org.telegram.ui.iv.RichMediaUploader;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;

final class ProtectedMediaLoader implements NotificationCenter.NotificationCenterDelegate {
    private static final int MAX_ATTEMPTS = 4;
    private static final long RETRY_DELAY = 1200;
    private static final long NOTICE_SIZE = 2 * 1024 * 1024;

    interface Done {
        void run(HashMap<MessageObject, TLGen_RichMessage> articles);
    }

    private static final class Item {
        final MessageObject message;
        final TLObject media;
        final String name;
        final long size;
        int attempts;

        Item(MessageObject message, TLObject media) {
            this.message = message;
            this.media = media;
            if (media instanceof TLRPC.Document) {
                name = FileLoader.getAttachFileName(media);
                size = ((TLRPC.Document) media).size;
            } else {
                final TLRPC.PhotoSize largest = ProtectedMessageCopyHelper.largestSize((TLRPC.Photo) media);
                name = largest == null ? null : FileLoader.getAttachFileName(largest);
                size = largest == null ? 0 : largest.size;
            }
        }

        void load(int account) {
            final FileLoader loader = FileLoader.getInstance(account);
            if (media instanceof TLRPC.Document) {
                loader.loadFile((TLRPC.Document) media, message, FileLoader.PRIORITY_HIGH, 0);
            } else {
                final TLRPC.Photo photo = (TLRPC.Photo) media;
                loader.loadFile(ImageLocation.getForPhoto(ProtectedMessageCopyHelper.largestSize(photo), photo), message, null, FileLoader.PRIORITY_HIGH, 0);
            }
        }
    }

    private static final class Article {
        final MessageObject message;
        final TLGen_RichMessage copy;
        final ArrayList<File> photos = new ArrayList<>();
        final ArrayList<File> documents = new ArrayList<>();
        final HashMap<Long, Long> ids = new HashMap<>();
        boolean failed;

        Article(MessageObject message, TLGen_RichMessage copy) {
            this.message = message;
            this.copy = copy;
        }
    }

    private final int account;
    private final ArrayList<MessageObject> messages;
    private final Done done;
    private final HashMap<MessageObject, TLGen_RichMessage> articles = new HashMap<>();
    private final HashMap<String, Item> waiting = new HashMap<>();
    private int pending;

    private ProtectedMediaLoader(int account, ArrayList<MessageObject> messages, Done done) {
        this.account = account;
        this.messages = messages;
        this.done = done;
    }

    static void load(int account, ArrayList<MessageObject> messages, Done done) {
        AndroidUtilities.runOnUIThread(new ProtectedMediaLoader(account, messages, done)::loadArticles);
    }

    private void step(Runnable next) {
        if (--pending == 0) next.run();
    }

    private void loadArticles() {
        pending = 1;
        for (MessageObject message : messages) {
            final TLGen_RichMessage article = message.messageOwner.rich_message;
            if (article == null) continue;
            if (!article.part) {
                articles.put(message, article);
                continue;
            }
            final TLMethod_messages_getRichMessage request = new TLMethod_messages_getRichMessage();
            request.peer = MessagesController.getInstance(account).getInputPeer(message.getDialogId());
            request.id = message.getId();
            if (request.peer == null) continue;
            pending++;
            ConnectionsManager.getInstance(account).sendRequestTyped(request, AndroidUtilities::runOnUIThread, (response, error) -> {
                if (response != null) {
                    MessagesController.getInstance(account).putUsers(response.users, false);
                    MessagesController.getInstance(account).putChats(response.chats, false);
                    for (TLRPC.Message loaded : response.messages) {
                        if (loaded != null && loaded.id == request.id && loaded.rich_message != null) {
                            articles.put(message, loaded.rich_message);
                        }
                    }
                }
                step(this::findMissing);
            });
        }
        step(this::findMissing);
    }

    private void findMissing() {
        Utilities.globalQueue.postRunnable(() -> {
            final ArrayList<Item> missing = new ArrayList<>();
            final HashSet<String> names = new HashSet<>();
            for (MessageObject message : messages) {
                for (TLObject media : ProtectedMessageCopyHelper.files(message, articles.get(message))) {
                    if (ProtectedMessageCopyHelper.localFile(message, media) != null) continue;
                    final Item item = new Item(message, media);
                    if (item.name != null && names.add(item.name)) missing.add(item);
                }
            }
            AndroidUtilities.runOnUIThread(() -> download(missing));
        });
    }

    private void download(ArrayList<Item> missing) {
        if (missing.isEmpty()) {
            uploadArticles();
            return;
        }
        long total = 0;
        for (Item item : missing) {
            waiting.put(item.name, item);
            total += item.size;
        }
        final NotificationCenter center = NotificationCenter.getInstance(account);
        center.addObserver(this, NotificationCenter.fileLoaded);
        center.addObserver(this, NotificationCenter.fileLoadFailed);
        for (Item item : missing) item.load(account);
        if (total >= NOTICE_SIZE) {
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.showBulletin,
                    Bulletin.TYPE_SUCCESS, LocaleController.getString(R.string.FG_PseudoForward_Loading));
        }
    }

    @Override
    public void didReceivedNotification(int id, int notificationAccount, Object... args) {
        final Item item = waiting.get((String) args[0]);
        if (item == null) return;
        if (id == NotificationCenter.fileLoadFailed && ++item.attempts < MAX_ATTEMPTS) {
            AndroidUtilities.runOnUIThread(() -> {
                if (waiting.containsValue(item)) item.load(account);
            }, RETRY_DELAY * item.attempts);
            return;
        }
        waiting.remove(item.name);
        if (!waiting.isEmpty()) return;
        final NotificationCenter center = NotificationCenter.getInstance(account);
        center.removeObserver(this, NotificationCenter.fileLoaded);
        center.removeObserver(this, NotificationCenter.fileLoadFailed);
        uploadArticles();
    }

    private void uploadArticles() {
        if (articles.isEmpty()) {
            done.run(articles);
            return;
        }
        final HashMap<MessageObject, TLGen_RichMessage> sources = new HashMap<>(articles);
        Utilities.globalQueue.postRunnable(() -> {
            final ArrayList<Article> uploads = new ArrayList<>();
            for (MessageObject message : messages) {
                final TLGen_RichMessage source = sources.get(message);
                if (source == null || source.photos.isEmpty() && source.documents.isEmpty()) continue;
                TLGen_RichMessage copy = null;
                try {
                    copy = ProtectedMessageCopyHelper.copyObject(source);
                } catch (RuntimeException e) {
                    FileLog.e(e);
                }
                final Article article = new Article(message, copy);
                article.failed = copy == null;
                for (TLRPC.Photo photo : source.photos) article.photos.add(ProtectedMessageCopyHelper.localFile(message, photo));
                for (TLRPC.Document document : source.documents) article.documents.add(ProtectedMessageCopyHelper.localFile(message, document));
                uploads.add(article);
            }
            AndroidUtilities.runOnUIThread(() -> upload(uploads));
        });
    }

    private void upload(ArrayList<Article> uploads) {
        final Runnable finish = () -> {
            for (Article article : uploads) {
                if (article.failed || !ProtectedMessageCopyHelper.replaceIds(article.copy.blocks, article.ids)) {
                    articles.remove(article.message);
                } else {
                    articles.put(article.message, article.copy);
                }
            }
            done.run(articles);
        };
        pending = 1;
        for (Article article : uploads) {
            if (article.failed || article.photos.contains(null) || article.documents.contains(null)) {
                article.failed = true;
                continue;
            }
            for (int a = 0; a < article.photos.size(); a++) {
                final int index = a;
                pending++;
                new RichMediaUploader(account, article.photos.get(a).getAbsolutePath(), new RichMediaUploader.Listener() {
                    @Override
                    public void onPhotoUploaded(TLRPC.Photo photo) {
                        article.ids.put(article.copy.photos.get(index).id, photo.id);
                        article.copy.photos.set(index, photo);
                        step(finish);
                    }

                    @Override
                    public void onError() {
                        article.failed = true;
                        step(finish);
                    }
                }).start();
            }
            for (int a = 0; a < article.documents.size(); a++) {
                final int index = a;
                final TLRPC.Document source = article.copy.documents.get(a);
                final String path = article.documents.get(a).getAbsolutePath();
                final RichMediaUploader.Listener listener = new RichMediaUploader.Listener() {
                    private void uploaded(TLRPC.Document document) {
                        article.ids.put(source.id, document.id);
                        article.copy.documents.set(index, document);
                        step(finish);
                    }

                    @Override
                    public void onAudioUploaded(TLRPC.Document document) {
                        uploaded(document);
                    }

                    @Override
                    public void onDocumentUploaded(TLRPC.Document document) {
                        uploaded(document);
                    }

                    @Override
                    public void onError() {
                        article.failed = true;
                        step(finish);
                    }
                };
                pending++;
                if (ProtectedMessageCopyHelper.isPlainFile(source)) {
                    RichMediaUploader.forDocument(account, path, source, listener).start();
                } else {
                    RichMediaUploader.forAudio(account, path, source, listener).start();
                }
            }
        }
        step(finish);
    }
}
