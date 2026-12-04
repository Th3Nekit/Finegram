package org.telegram.utils.twidget;

import android.os.Binder;
import android.os.Build;
import android.os.Parcel;
import android.os.ParcelFileDescriptor;
import android.os.Parcelable;
import android.system.OsConstants;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;


final class WidgetFileGate extends Binder {
    static final String DESCRIPTOR = "org.telegram.utils.twidget.WidgetFileGate";

    private static final int OPEN = FIRST_CALL_TRANSACTION, STAT = FIRST_CALL_TRANSACTION + 1;
    private static final int PATH_MAX = 4096;

    private static final String[] FONT_DIRECTORIES = {"/system/fonts", "/product/fonts", "/system_ext/fonts", "/vendor/fonts",
            "/odm/fonts", "/data/fonts/files"};


    private static final String[] FILES = {"/data/misc/zoneinfo/current/tzdata", "/apex/com.android.tzdata/etc/tz/tzdata",
            "/system/usr/share/zoneinfo/tzdata"};

    private static WidgetFileGate instance;
    private volatile String[] roots;

    static synchronized WidgetFileGate instance() {
        if (instance == null) instance = new WidgetFileGate();
        return instance;
    }

    private WidgetFileGate() {
        attachInterface(null, DESCRIPTOR);
    }

    @Override
    protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws android.os.RemoteException {
        if (code != OPEN && code != STAT) return super.onTransact(code, data, reply, flags);
        data.enforceInterface(DESCRIPTOR);
        byte[] raw = data.createByteArray();
        int openFlags = data.readInt();
        String path = raw == null || raw.length >= PATH_MAX ? null : new String(raw, StandardCharsets.UTF_8);
        String file = allowed(path);
        if (code == OPEN) {
            int error = file == null ? denyOrMissing(path) : openError(openFlags);
            ParcelFileDescriptor descriptor = null;
            if (error == 0) {
                try {
                    descriptor = ParcelFileDescriptor.open(new File(file), ParcelFileDescriptor.MODE_READ_ONLY);
                } catch (IOException missing) {
                    error = OsConstants.ENOENT;
                }
            }
            log("open", path, error);
            reply.writeInt(error);
            if (descriptor != null) {

                reply.writeInt(1);
                descriptor.writeToParcel(reply, Parcelable.PARCELABLE_WRITE_RETURN_VALUE);
            }
        } else {
            int kind = data.readInt(), mask = data.readInt();
            int[] error = {file == null ? denyOrMissing(path) : 0};
            byte[] status = error[0] == 0 ? WidgetClientNative.statPath(file, kind, openFlags, mask, error) : null;
            if (status == null && error[0] == 0) error[0] = OsConstants.EIO;
            log("stat", path, error[0]);
            reply.writeInt(error[0]);
            if (status != null) reply.writeByteArray(status);
        }
        return true;
    }


    private static int openError(int flags) {
        int refused = OsConstants.O_CREAT | OsConstants.O_TRUNC | OsConstants.O_APPEND | 0x00200000
                | 0x00400000 ;
        if ((flags & OsConstants.O_ACCMODE) != OsConstants.O_RDONLY || (flags & refused) != 0) return OsConstants.EACCES;
        if ((flags & 0x4000 ) != 0) return OsConstants.ENOTDIR;
        return 0;
    }


    private int denyOrMissing(String path) {
        if (path == null) return OsConstants.EACCES;
        String canonical = canonical(path);
        return canonical != null && under(canonical) ? OsConstants.ENOENT : OsConstants.EACCES;
    }


    private String allowed(String path) {
        if (path == null || !path.startsWith("/") || path.indexOf('\0') >= 0) return null;
        String canonical = canonical(path);
        if (canonical == null || !(under(canonical) || listed(canonical)) || !new File(canonical).isFile()) return null;
        return canonical;
    }

    private static boolean listed(String canonical) {
        for (String file : FILES) {
            if (canonical.equals(canonical(file))) return true;
        }
        return false;
    }

    private static String canonical(String path) {
        try {
            return new File(path).getCanonicalPath();
        } catch (IOException error) {
            return null;
        }
    }

    private boolean under(String canonical) {
        for (String root : roots()) {
            if (canonical.startsWith(root) && canonical.length() > root.length() && canonical.charAt(root.length()) == '/') return true;
        }
        return false;
    }

    private String[] roots() {
        String[] known = roots;
        if (known != null) return known;
        Set<String> directories = new LinkedHashSet<>();
        for (String directory : FONT_DIRECTORIES) directories.add(directory);
        if (Build.VERSION.SDK_INT >= 29) {

            try {
                for (android.graphics.fonts.Font font : android.graphics.fonts.SystemFonts.getAvailableFonts()) {
                    File file = font.getFile();
                    if (file != null && file.getParent() != null) directories.add(file.getParent());
                }
            } catch (RuntimeException ignored) {
            }
        }
        List<String> resolved = new ArrayList<>();
        for (String directory : directories) {
            String canonical = canonical(directory);

            if (canonical == null || canonical.equals("/") || canonical.split("/").length < 3 || resolved.contains(canonical)) continue;
            resolved.add(canonical);
        }
        known = resolved.toArray(new String[0]);
        roots = known;
        if (org.telegram.messenger.BuildConfig.DEBUG_PRIVATE_VERSION) Log.i("WidgetFiles", "font directories: " + String.join(", ", known));
        return known;
    }

    private static void log(String call, String path, int error) {
        if (!org.telegram.messenger.BuildConfig.DEBUG_PRIVATE_VERSION) return;
        if (error == 0) Log.d("WidgetFiles", call + " " + path);
        else Log.i("WidgetFiles", call + " " + path + " -> " + android.system.Os.strerror(error));
    }
}
