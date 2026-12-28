/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.privacy;

import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;

import java.io.File;

import com.th3nekit.finegram.core.configs.FinegramPrivacyConfig;

public final class FGSecretMediaSaver implements NotificationCenter.NotificationCenterDelegate {

    private final int account;
    private final String fileName;
    private final MessageObject message;
    private final Activity activity;
    private final BaseFragment fragment;

    private FGSecretMediaSaver(int account, String fileName, MessageObject message, Activity activity, BaseFragment fragment) {
        this.account = account;
        this.fileName = fileName;
        this.message = message;
        this.activity = activity;
        this.fragment = fragment;
    }

    public static boolean canSave(MessageObject message) {
        if (message == null || message.messageOwner == null || !FinegramPrivacyConfig.INSTANCE.getSaveSelfDestruct()) {
            return false;
        }
        if (!message.needDrawBluredPreview() || DialogObject.isEncryptedDialog(message.getDialogId())) {
            return false;
        }
        return message.isPhoto() || message.isVideo() || message.isGif() || message.isRoundVideo();
    }

    public static void save(BaseFragment fragment, Activity activity, MessageObject message) {
        if (activity == null || !canSave(message)) {
            return;
        }
        final int account = message.currentAccount;
        final File file = FileLoader.getInstance(account).getPathToMessage(message.messageOwner);
        if (file != null && file.exists() && file.length() > 0) {
            saveFile(fragment, activity, message, file);
            return;
        }
        String name = null;
        if (message.isPhoto()) {
            TLRPC.PhotoSize size = FileLoader.getClosestPhotoSizeWithSize(message.photoThumbs, AndroidUtilities.getPhotoSize(true), false, null, true);
            if (size != null) {
                name = FileLoader.getAttachFileName(size);
                FileLoader.getInstance(account).loadFile(ImageLocation.getForObject(size, message.photoThumbsObject), message, "jpg", FileLoader.PRIORITY_HIGH, 1);
            }
        } else {
            TLRPC.Document document = message.getDocument();
            if (document != null) {
                name = FileLoader.getAttachFileName(document);
                FileLoader.getInstance(account).loadFile(document, message, FileLoader.PRIORITY_HIGH, 1);
            }
        }
        if (name == null) {
            showError(fragment);
            return;
        }
        FGSecretMediaSaver saver = new FGSecretMediaSaver(account, name, message, activity, fragment);
        NotificationCenter.getInstance(account).addObserver(saver, NotificationCenter.fileLoaded);
        NotificationCenter.getInstance(account).addObserver(saver, NotificationCenter.fileLoadFailed);
        if (fragment != null) {
            BulletinFactory.of(fragment).createSimpleBulletin(R.raw.ic_download, getString(R.string.FG_SaveSelfDestructLoading)).show();
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (args.length == 0 || !fileName.equals(args[0])) {
            return;
        }
        NotificationCenter.getInstance(this.account).removeObserver(this, NotificationCenter.fileLoaded);
        NotificationCenter.getInstance(this.account).removeObserver(this, NotificationCenter.fileLoadFailed);
        if (id == NotificationCenter.fileLoaded) {
            File file = args.length > 1 && args[1] instanceof File ? (File) args[1] : FileLoader.getInstance(this.account).getPathToMessage(message.messageOwner);
            if (file != null && file.exists()) {
                saveFile(fragment, activity, message, file);
                return;
            }
        }
        showError(fragment);
    }

    private static void saveFile(BaseFragment fragment, Activity activity, MessageObject message, File file) {
        final boolean video = !message.isPhoto();
        MediaController.saveFile(file.toString(), activity, video ? 1 : 0, null, null, uri -> {
            if (fragment != null && fragment.getParentActivity() != null) {
                BulletinFactory.of(fragment).createDownloadBulletin(video ? BulletinFactory.FileType.VIDEO : BulletinFactory.FileType.PHOTO, fragment.getResourceProvider()).show();
            } else {
                android.widget.Toast.makeText(activity, getString(video ? R.string.VideoSavedHint : R.string.PhotoSavedHint), android.widget.Toast.LENGTH_SHORT).show();
            }
        });
    }

    private static void showError(BaseFragment fragment) {
        if (fragment != null && fragment.getParentActivity() != null) {
            BulletinFactory.of(fragment).createErrorBulletin(getString(R.string.FG_SaveSelfDestructFailed)).show();
        } else {
            android.widget.Toast.makeText(org.telegram.messenger.ApplicationLoader.applicationContext, getString(R.string.FG_SaveSelfDestructFailed), android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    public static void saveFromViewer(Activity activity, MessageObject message) {
        if (activity == null || !canSave(message)) {
            return;
        }
        final File file = FileLoader.getInstance(message.currentAccount).getPathToMessage(message.messageOwner);
        if (file != null && file.exists() && file.length() > 0) {
            saveFile(null, activity, message, file);
        } else {
            android.widget.Toast.makeText(activity, getString(R.string.FG_SaveSelfDestructLoading), android.widget.Toast.LENGTH_SHORT).show();
            save(null, activity, message);
        }
    }
}
