/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.helpers.network;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

public final class FGStickerOutput {
    private FGStickerOutput() {
    }

    @FunctionalInterface
    public interface Encoder {
        boolean encode(OutputStream output) throws IOException;
    }

    public static int sampleSize(int width, int height, int maxEdge) {
        if (width <= 0 || height <= 0 || maxEdge <= 0) {
            return 0;
        }
        final long edge = Math.max(width, height);
        int sample = 1;
        while ((edge + sample - 1L) / sample > maxEdge) {
            if (sample >= (1 << 30)) {
                return 0;
            }
            sample <<= 1;
        }
        return sample;
    }

    public static File write(File cache, Encoder encoder) throws IOException {
        if (cache == null || !cache.isDirectory() || encoder == null) {
            return null;
        }
        final File candidate = File.createTempFile("fg-sticker-", ".webp", cache);
        boolean published = false;
        try {
            final boolean encoded;
            try (FileOutputStream out = new FileOutputStream(candidate)) {
                encoded = encoder.encode(out);
            }
            if (!encoded || !candidate.isFile() || candidate.length() <= 0) {
                return null;
            }
            published = true;
            return candidate;
        } finally {
            if (!published) {
                candidate.delete();
            }
        }
    }
}
