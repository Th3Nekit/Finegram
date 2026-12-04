package org.telegram.messenger.voip;

import android.content.SharedPreferences;
import android.os.SystemClock;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.Vector;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;


public final class OpusDred {


    private static final long WEIGHTS_SIZE = 1_998_208;
    private static final String WEIGHTS_SHA256 = "f4aed08a74ad36089194989e17514f0d9cd17ecde4d5c866470ea764387a84c8";

    private static final int VOIP_MODELS_VERSION = 1;


    private static final long GROUP_CALL_WAIT_MS = 2000;
    private static final long RETRY_AFTER_MS = 60_000;

    private static final long DOWNLOAD_TIMEOUT_MS = 120_000;

    private static final String PREFS_SIZE = "opus_dred_weights_size";
    private static final String PREFS_MODIFIED = "opus_dred_weights_modified";


    private static volatile String verifiedPath;
    private static boolean checkedOnDisk;
    private static boolean downloading;
    private static long lastFailureTime;
    private static boolean waitedInVain;

    private static final ArrayList<Runnable> waiters = new ArrayList<>();
    private static int downloadGeneration;
    private static Runnable downloadCleanup;

    private OpusDred() {
    }


    public static final class GroupSettings {
        public final String weightsPath;
        public final int fixedPacketLossPercent;
        public final boolean receiveEnabled;

        GroupSettings(String weightsPath, int fixedPacketLossPercent, boolean receiveEnabled) {
            this.weightsPath = weightsPath;
            this.fixedPacketLossPercent = fixedPacketLossPercent;
            this.receiveEnabled = receiveEnabled;
        }


        public static final GroupSettings NONE = new GroupSettings(null, 0, false);
    }


    private static boolean isKilled(int account) {
        return MessagesController.getInstance(account).config.callDredKillswitch.get();
    }

    private static boolean isGroupReceiveKilled(int account) {
        return MessagesController.getInstance(account).config.groupCallDredReceiveKillswitch.get();
    }

    private static int groupLossPercent(int account) {
        return MessagesController.getInstance(account).config.groupCallDredLoss.get();
    }


    private static boolean isLowEndDevice() {
        return SharedConfig.getDevicePerformanceClass() == SharedConfig.PERFORMANCE_CLASS_LOW;
    }


    public static String weightsForPrivateCall(int account) {
        if (isKilled(account)) {
            return null;
        }
        prefetch(account);
        return verifiedPath;
    }


    public static GroupSettings forGroupCall(int account) {
        if (isKilled(account)) {
            return GroupSettings.NONE;
        }
        prefetch(account);
        final String path = verifiedPath;
        if (path == null) {
            return GroupSettings.NONE;
        }
        return new GroupSettings(path, groupLossPercent(account), !isGroupReceiveKilled(account) && !isLowEndDevice());
    }


    public static void whenReadyForGroupCall(int account, Runnable start) {
        if (isKilled(account) || verifiedPath != null || waitedInVain) {
            start.run();
            return;
        }
        prefetch(account);

        AndroidUtilities.runOnUIThread(() -> {
            if (verifiedPath != null || !downloading) {
                start.run();
                return;
            }
            final boolean[] done = new boolean[1];
            final Runnable[] timeout = new Runnable[1];
            final Runnable[] finish = new Runnable[1];
            finish[0] = () -> {
                if (done[0]) {
                    return;
                }
                done[0] = true;
                waiters.remove(finish[0]);
                AndroidUtilities.cancelRunOnUIThread(timeout[0]);
                start.run();
            };
            timeout[0] = () -> {
                if (done[0]) {
                    return;
                }
                waitedInVain = true;
                FileLog.d("OpusDred: no weights after " + GROUP_CALL_WAIT_MS + " ms, the call starts without DRED");
                finish[0].run();
            };
            waiters.add(finish[0]);
            AndroidUtilities.runOnUIThread(timeout[0], GROUP_CALL_WAIT_MS);
        });
    }


    private static void downloadEnded() {
        downloading = false;
        downloadGeneration++;
        if (downloadCleanup != null) {
            downloadCleanup.run();
            downloadCleanup = null;
        }
        final ArrayList<Runnable> run = new ArrayList<>(waiters);
        waiters.clear();
        for (Runnable waiter : run) {
            waiter.run();
        }
    }


    public static void prefetch(int account) {
        if (verifiedPath != null || isKilled(account)) {
            return;
        }
        AndroidUtilities.runOnUIThread(() -> {
            if (verifiedPath != null || downloading) {
                return;
            }
            if (lastFailureTime != 0 && SystemClock.elapsedRealtime() - lastFailureTime < RETRY_AFTER_MS) {
                return;
            }
            downloading = true;
            final int generation = ++downloadGeneration;
            AndroidUtilities.runOnUIThread(() -> {
                if (downloading && downloadGeneration == generation) {
                    failed("timed out");
                }
            }, DOWNLOAD_TIMEOUT_MS);
            Utilities.globalQueue.postRunnable(() -> {
                if (!checkedOnDisk) {
                    checkedOnDisk = true;
                    final File file = weightsFile();
                    if (isSavedBlob(file) || (file.exists() && isTheBlob(file) && markSaved(file))) {
                        verifiedPath = file.getAbsolutePath();
                        AndroidUtilities.runOnUIThread(OpusDred::downloadEnded);
                        return;
                    }
                }
                AndroidUtilities.runOnUIThread(() -> download(account));
            });
        });
    }

    private static File weightsDir() {
        return new File(ApplicationLoader.getFilesDirFixed(), "opus_dred");
    }


    private static File weightsFile() {
        return new File(weightsDir(), "weights-" + WEIGHTS_SHA256.substring(0, 16) + ".bin");
    }

    private static SharedPreferences prefs() {
        return MessagesController.getGlobalMainSettings();
    }


    private static boolean isSavedBlob(File file) {
        return file.exists() && file.length() == WEIGHTS_SIZE
            && prefs().getLong(PREFS_SIZE, -1) == file.length()
            && prefs().getLong(PREFS_MODIFIED, -1) == file.lastModified();
    }

    private static boolean markSaved(File file) {
        prefs().edit().putLong(PREFS_SIZE, file.length()).putLong(PREFS_MODIFIED, file.lastModified()).apply();
        return true;
    }

    private static boolean isTheBlob(File file) {
        if (file == null || file.length() != WEIGHTS_SIZE) {
            return false;
        }
        try (InputStream in = new FileInputStream(file)) {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            final byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) {
                digest.update(buffer, 0, read);
            }
            return WEIGHTS_SHA256.equalsIgnoreCase(Utilities.bytesToHex(digest.digest()));
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
    }

    private static void failed(String reason) {
        FileLog.e("OpusDred: no weights: " + reason);
        lastFailureTime = SystemClock.elapsedRealtime();
        downloadEnded();
    }


    private static void download(int account) {
        if (!UserConfig.getInstance(account).isClientActivated()) {
            failed("account " + account + " is not logged in");
            return;
        }
        final TLRPC.TL_messages_getVoipModels request = new TLRPC.TL_messages_getVoipModels();
        request.version = VOIP_MODELS_VERSION;
        ConnectionsManager.getInstance(account).sendRequest(request, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            TLRPC.Document document = null;
            if (response instanceof Vector) {
                final Vector<?> models = (Vector<?>) response;
                if (!models.objects.isEmpty() && models.objects.get(0) instanceof TLRPC.TL_voipModel) {
                    document = ((TLRPC.TL_voipModel) models.objects.get(0)).document;
                }
            }
            if (document == null || document.size != WEIGHTS_SIZE) {
                failed("messages.getVoipModels gave no blob of " + WEIGHTS_SIZE + " bytes" + (error != null ? ": " + error.text : ""));
                return;
            }
            loadDocument(account, document);
        }));
    }

    private static void loadDocument(int account, TLRPC.Document document) {
        final String name = FileLoader.getAttachFileName(document);
        final NotificationCenter center = NotificationCenter.getInstance(account);
        final NotificationCenter.NotificationCenterDelegate[] observer = new NotificationCenter.NotificationCenterDelegate[1];
        observer[0] = (id, acc, args) -> {
            if (args.length < 1 || !name.equals(args[0])) {
                return;
            }
            center.removeObserver(observer[0], NotificationCenter.fileLoaded);
            center.removeObserver(observer[0], NotificationCenter.fileLoadFailed);
            if (id == NotificationCenter.fileLoadFailed) {
                failed("download failed");
                return;
            }
            final File loaded = args.length > 1 && args[1] instanceof File ? (File) args[1] : FileLoader.getInstance(account).getPathToAttach(document, true);
            Utilities.globalQueue.postRunnable(() -> {
                final boolean saved = save(loaded);
                AndroidUtilities.runOnUIThread(() -> {
                    if (saved) {
                        verifiedPath = weightsFile().getAbsolutePath();
                        FileLog.d("OpusDred: weights saved");
                        downloadEnded();
                    } else {
                        failed("the downloaded file is not the blob");
                    }
                });
            });
        };
        center.addObserver(observer[0], NotificationCenter.fileLoaded);
        center.addObserver(observer[0], NotificationCenter.fileLoadFailed);
        downloadCleanup = () -> {
            center.removeObserver(observer[0], NotificationCenter.fileLoaded);
            center.removeObserver(observer[0], NotificationCenter.fileLoadFailed);
        };

        FileLoader.getInstance(account).loadFile(document, null, FileLoader.PRIORITY_HIGH, 1);
    }


    private static boolean save(File loaded) {
        if (!isTheBlob(loaded)) {
            return false;
        }
        final File dir = weightsDir();
        if (!dir.isDirectory() && !dir.mkdirs()) {
            return false;
        }
        final File target = weightsFile();
        final File temp = new File(dir, target.getName() + ".tmp");
        try (InputStream in = new FileInputStream(loaded); FileOutputStream out = new FileOutputStream(temp)) {
            final byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            out.getFD().sync();
        } catch (Exception e) {
            FileLog.e(e);
            temp.delete();
            return false;
        }
        if (!isTheBlob(temp) || !temp.renameTo(target)) {
            temp.delete();
            return false;
        }
        markSaved(target);
        loaded.delete();
        return true;
    }
}
