/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2. or later.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.updater;

import android.content.pm.PackageInfo;
import android.content.pm.Signature;
import android.os.Build;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class FGUpdateSignatures {
    enum Result { MATCH, MISMATCH, UNREADABLE }

    private FGUpdateSignatures() {
    }

    static Result compare(PackageInfo installed, PackageInfo archive, File file) {
        final String source = installed.applicationInfo == null ? null : installed.applicationInfo.sourceDir;
        final Set<String> current = signers(installed, source == null ? null : new File(source));
        final Set<String> next = signers(archive, file);
        if (current.isEmpty() || next.isEmpty()) return Result.UNREADABLE;
        return current.equals(next) ? Result.MATCH : Result.MISMATCH;
    }

    private static Set<String> signers(PackageInfo info, File file) {
        Set<String> result = new HashSet<>();
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                if (info.signingInfo != null) result = hashes(info.signingInfo.getApkContentsSigners());
            } catch (RuntimeException ignored) {
            }
        }
        if (result.isEmpty()) result = hashes(info.signatures);
        if (result.isEmpty() && file != null) {
            try {
                result = encode(FGApkSigners.read(file));
            } catch (IOException ignored) {
            }
        }
        return result;
    }

    private static Set<String> hashes(Signature[] signatures) {
        final List<byte[]> values = new ArrayList<>();
        if (signatures != null) {
            for (Signature signature : signatures) values.add(signature == null ? null : signature.toByteArray());
        }
        return encode(values);
    }

    private static Set<String> encode(List<byte[]> values) {
        final Set<String> result = new HashSet<>();
        for (byte[] value : values) {
            if (value == null || value.length == 0) return new HashSet<>();
            result.add(FGUpdateTransfer.hex(value));
        }
        return result;
    }
}
