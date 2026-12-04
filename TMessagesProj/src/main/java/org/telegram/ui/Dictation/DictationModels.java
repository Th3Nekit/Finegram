

package org.telegram.ui.Dictation;

import android.content.SharedPreferences;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Base64;
import android.util.Log;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.DownloadController;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.Vector;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;

final class DictationModels {

    private static final String TAG = "Dictation";
    static final String LID = "tinylid";
    static final String VAD = "silero-vad";
    private static final long CHECK_PERIOD = 24 * 60 * 60 * 1000L;
    private static final long EMPTY_CHECK_PERIOD = 60 * 60 * 1000L;
    private static final long MIN_FETCH_PERIOD = 60 * 1000L;
    private static final long FETCH_WAIT_MS = 20000;
    private static final long STALL_MS = 120000;
    private static final String PREFS_LIST = "speech_models", PREFS_CHECKED = "speech_models_checked",
        PREFS_BUILD = "speech_models_build", PREFS_DOC = "speech_doc_";

    public interface Progress {

        void on(long read, long total);
    }

    private static ArrayList<TLRPC.TL_transcriptionModel> list;
    private static long lastFetch;
    private static CountDownLatch fetching;

    private DictationModels() {}

    private static SharedPreferences prefs() {
        return MessagesController.getGlobalMainSettings();
    }


    private static int account() {
        return UserConfig.getProductionAccount();
    }


    private static synchronized ArrayList<TLRPC.TL_transcriptionModel> cached() {
        if (list == null) {
            final String s = prefs().getString(PREFS_LIST, null);
            if (s == null) return null;
            try {
                final SerializedData data = new SerializedData(Base64.decode(s, Base64.DEFAULT));
                final int n = data.readInt32(true);
                final ArrayList<TLRPC.TL_transcriptionModel> l = new ArrayList<>(n);
                for (int i = 0; i < n; i++) l.add(TLRPC.TL_transcriptionModel.TLdeserialize(data, data.readInt32(true), true));
                data.cleanup();
                list = l;
            } catch (Throwable e) {
                Log.d(TAG, "speech models: cached list unreadable: " + e);
                prefs().edit().remove(PREFS_LIST).apply();
            }
        }
        return list;
    }

    private static void store(ArrayList<TLRPC.TL_transcriptionModel> l) {
        final SerializedData data = new SerializedData();
        data.writeInt32(l.size());
        for (TLRPC.TL_transcriptionModel m : l) m.serializeToStream(data);
        prefs().edit()
            .putString(PREFS_LIST, Base64.encodeToString(data.toByteArray(), Base64.NO_WRAP))
            .putLong(PREFS_CHECKED, System.currentTimeMillis())
            .putString(PREFS_BUILD, BuildVars.BUILD_VERSION_STRING + "/" + DictationAsr.version())
            .apply();
        data.cleanup();
    }

    private static long lastDueCheck;


    static boolean hasModels() {
        final long now = SystemClock.elapsedRealtime();
        if (lastDueCheck == 0 || now - lastDueCheck > MIN_FETCH_PERIOD) {
            lastDueCheck = now;
            if (due()) fetch();
        }
        final ArrayList<TLRPC.TL_transcriptionModel> l = cached();
        if (l == null) return false;
        for (TLRPC.TL_transcriptionModel m : l) {
            if (!m.languages.isEmpty() && !m.languages.contains(LID) && !m.languages.contains(VAD)) return true;
        }
        return false;
    }


    static ArrayList<TLRPC.TL_transcriptionModel> cachedList() {
        return cached();
    }


    private static boolean due() {
        final ArrayList<TLRPC.TL_transcriptionModel> l = cached();
        final long age = System.currentTimeMillis() - prefs().getLong(PREFS_CHECKED, 0);
        return l == null
            || age > (l.isEmpty() ? EMPTY_CHECK_PERIOD : CHECK_PERIOD)
            || l.isEmpty() && lastFetch == 0
            || !(BuildVars.BUILD_VERSION_STRING + "/" + DictationAsr.version()).equals(prefs().getString(PREFS_BUILD, null));
    }


    static void refresh() {
        final CountDownLatch l = fetch();
        if (l != null) new Thread(() -> await(l), "DictationModels").start();
    }


    static ArrayList<TLRPC.TL_transcriptionModel> list() {
        if (due()) {
            final CountDownLatch l = fetch();
            if (l != null) await(l);
        }
        return cached();
    }


    static ArrayList<TLRPC.TL_transcriptionModel> fresh() {
        final CountDownLatch l = fetch();
        if (l != null) await(l);
        return cached();
    }

    private static void await(CountDownLatch l) {
        try {
            l.await(FETCH_WAIT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignore) {}
    }


    private static synchronized CountDownLatch fetch() {
        if (fetching != null) return fetching;
        final long now = SystemClock.elapsedRealtime();
        if (lastFetch != 0 && now - lastFetch < MIN_FETCH_PERIOD) return null;
        final int account = account();
        if (!UserConfig.isValidAccount(account)) return null;
        lastFetch = now;
        final CountDownLatch latch = fetching = new CountDownLatch(1);
        final TLRPC.TL_messages_getTranscriptionModels req = new TLRPC.TL_messages_getTranscriptionModels();
        req.version = DictationAsr.version();
        ConnectionsManager.getInstance(account).sendRequest(req, (res, err) -> {
            if (res instanceof Vector) {
                final ArrayList<TLRPC.TL_transcriptionModel> l = new ArrayList<>();
                for (Object o : ((Vector<?>) res).objects) {
                    if (o instanceof TLRPC.TL_transcriptionModel && ((TLRPC.TL_transcriptionModel) o).document instanceof TLRPC.TL_document) {
                        l.add((TLRPC.TL_transcriptionModel) o);
                    }
                }
                synchronized (DictationModels.class) {
                    list = l;
                    store(l);
                }
                Log.d(TAG, "speech models: " + l.size() + " from the server");
                DictationAsr.rebuildModels();
                DictationAsr.notifyChanged();
            } else {
                Log.d(TAG, "speech models: list failed: " + (err != null ? err.text : null));
            }
            synchronized (DictationModels.class) {
                fetching = null;
            }
            latch.countDown();
        });
        return latch;
    }


    static TLRPC.TL_transcriptionModel find(ArrayList<TLRPC.TL_transcriptionModel> l, String... langs) {
        if (l == null) return null;
        final String[] want = langs.clone();
        Arrays.sort(want);
        for (TLRPC.TL_transcriptionModel m : l) {
            final String[] have = m.languages.toArray(new String[0]);
            Arrays.sort(have);
            if (Arrays.equals(want, have)) return m;
        }
        return null;
    }


    static long size(String... langs) {
        final TLRPC.TL_transcriptionModel m = find(cached(), langs);
        return m != null ? m.document.size : 0;
    }


    static void forget(File f) {
        prefs().edit().remove(PREFS_DOC + f.getName()).apply();
    }


    static void forgetAll() {
        final SharedPreferences.Editor e = prefs().edit();
        for (String key : prefs().getAll().keySet()) {
            if (key.startsWith(PREFS_DOC)) e.remove(key);
        }
        e.apply();
    }


    public static boolean canAutoDownload() {
        final DownloadController dc = DownloadController.getInstance(account());
        final int type = ApplicationLoader.getAutodownloadNetworkType();
        final DownloadController.Preset p = type == org.telegram.messenger.StatsController.TYPE_WIFI ? dc.getCurrentWiFiPreset()
            : type == org.telegram.messenger.StatsController.TYPE_ROAMING ? dc.getCurrentRoamingPreset() : dc.getCurrentMobilePreset();
        return p != null && p.enabled;
    }


    private static boolean canUpdate() {
        return ApplicationLoader.isConnectedToWiFi() && DownloadController.getInstance(account()).getCurrentWiFiPreset().enabled;
    }


    static boolean hasUpdate(TLRPC.TL_transcriptionModel m, File f) {
        return m != null && f.exists() && prefs().getLong(PREFS_DOC + f.getName(), 0) != m.document.id;
    }

    static int download(TLRPC.TL_transcriptionModel m, File f, Progress progress) {
        return download(m, f, false, progress);
    }


    static int download(TLRPC.TL_transcriptionModel m, File f, boolean update, Progress progress) {
        if (m == null) return f.exists() ? 0 : -1;
        final TLRPC.Document doc = m.document;
        final String key = PREFS_DOC + f.getName();
        if (f.exists()) {
            if (prefs().getLong(key, 0) == doc.id) return 0;
            if (!update && !canUpdate()) {
                Log.d(TAG, "speech models: " + f.getName() + " has an update, not on Wi-Fi / auto-download");
                return 0;
            }
        }
        final long t0 = SystemClock.elapsedRealtime();
        final File gz = load(doc, progress);
        if (gz == null) return -1;
        final File tmp = new File(f.getParentFile(), f.getName() + ".part");
        try {
            f.getParentFile().mkdirs();
            try (InputStream raw = new BufferedInputStream(new FileInputStream(gz)); OutputStream out = new FileOutputStream(tmp)) {
                raw.mark(2);
                final boolean gzipped = raw.read() == 0x1f && raw.read() == 0x8b;
                raw.reset();
                final InputStream in = gzipped ? new GZIPInputStream(raw, 1 << 16) : raw;
                final byte[] buf = new byte[1 << 16];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            if (!tmp.renameTo(f)) {
                Log.d(TAG, "speech models: couldn't store " + f.getName());
                return -1;
            }
            prefs().edit().putLong(key, doc.id).apply();
            Log.d(TAG, "speech models: " + f.getName() + " (" + TextUtils.join(",", m.languages) + " v" + m.version + "), "
                + gz.length() + " → " + f.length() + " bytes in " + (SystemClock.elapsedRealtime() - t0) + " ms");
            return 1;
        } catch (Throwable e) {
            Log.d(TAG, "speech models: " + f.getName() + " unzip failed: " + e);
            return -1;
        } finally {
            tmp.delete();
            gz.delete();
        }
    }


    private static File load(TLRPC.Document doc, Progress progress) {
        final int account = account();
        final FileLoader loader = FileLoader.getInstance(account);
        final File path = loader.getPathToAttach(doc, true);
        if (path.exists()) return path;
        final String name = FileLoader.getAttachFileName(doc);
        final CountDownLatch done = new CountDownLatch(1);
        final File[] result = new File[1];
        final long[] lastEvent = {SystemClock.elapsedRealtime()};
        final NotificationCenter.NotificationCenterDelegate observer = new NotificationCenter.NotificationCenterDelegate() {
            @Override
            public void didReceivedNotification(int id, int acc, Object... args) {
                if (args.length == 0 || !name.equals(args[0])) return;
                lastEvent[0] = SystemClock.elapsedRealtime();
                if (id == NotificationCenter.fileLoadProgressChanged) {
                    if (progress != null) progress.on((Long) args[1], (Long) args[2]);
                    return;
                }
                if (id == NotificationCenter.fileLoaded) {
                    result[0] = args.length > 1 && args[1] instanceof File ? (File) args[1] : path;
                } else if (id == NotificationCenter.fileLoadFailed) {
                    Log.d(TAG, "speech models: " + name + " download failed (" + (args.length > 1 ? args[1] : "") + ")");

                    prefs().edit().remove(PREFS_CHECKED).apply();
                } else {
                    return;
                }
                done.countDown();
            }
        };
        final int[] events = {NotificationCenter.fileLoadProgressChanged, NotificationCenter.fileLoaded, NotificationCenter.fileLoadFailed};
        AndroidUtilities.runOnUIThread(() -> {
            final NotificationCenter nc = NotificationCenter.getInstance(account);
            for (int e : events) nc.addObserver(observer, e);
            loader.loadFile(doc, "speech_model", FileLoader.PRIORITY_HIGH, 1);
        });
        try {

            while (!done.await(10, TimeUnit.SECONDS)) {
                if (SystemClock.elapsedRealtime() - lastEvent[0] > STALL_MS) {
                    Log.d(TAG, "speech models: " + name + " download stalled");
                    break;
                }
            }
        } catch (InterruptedException ignore) {
        } finally {
            AndroidUtilities.runOnUIThread(() -> {
                final NotificationCenter nc = NotificationCenter.getInstance(account);
                for (int e : events) nc.removeObserver(observer, e);
            });
        }
        return result[0] != null && result[0].exists() ? result[0] : null;
    }
}
