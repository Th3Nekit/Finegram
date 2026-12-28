/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.updater;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

final class FGApkSigners {

    private static final int SCHEME_V2 = 0x7109871a;
    private static final int SCHEME_V3 = 0xf05368c0;
    private static final int END_RECORD = 0x06054b50;
    private static final int END_SIZE = 22;
    private static final int FOOTER_SIZE = 24;
    private static final int MAX_BLOCK = 16 * 1024 * 1024;
    private static final long MAGIC_LOW = 0x20676953204b5041L;
    private static final long MAGIC_HIGH = 0x3234206b636f6c42L;

    private FGApkSigners() {
    }

    static List<byte[]> read(File apk) throws IOException {
        try (RandomAccessFile file = new RandomAccessFile(apk, "r")) {
            final long directory = directoryOffset(file);
            if (directory < FOOTER_SIZE + 8) return new ArrayList<>();
            final ByteBuffer footer = bytes(file, directory - FOOTER_SIZE, FOOTER_SIZE);
            final long size = footer.getLong();
            if (footer.getLong() != MAGIC_LOW || footer.getLong() != MAGIC_HIGH) return new ArrayList<>();
            if (size < FOOTER_SIZE || size > MAX_BLOCK || size + 8 > directory) return new ArrayList<>();
            final ByteBuffer pairs = bytes(file, directory - size, (int) size - FOOTER_SIZE);
            ByteBuffer v2 = null, v3 = null;
            while (pairs.remaining() >= 12) {
                final long length = pairs.getLong();
                if (length < 4 || length > pairs.remaining()) break;
                final ByteBuffer value = cut(pairs, (int) length);
                final int id = value.getInt();
                if (id == SCHEME_V2) v2 = value;
                else if (id == SCHEME_V3) v3 = value;
            }
            final List<byte[]> result = v2 == null ? new ArrayList<>() : certificates(v2);
            return result.isEmpty() && v3 != null ? certificates(v3) : result;
        } catch (RuntimeException error) {
            throw new IOException(error);
        }
    }

    private static List<byte[]> certificates(ByteBuffer block) {
        final List<byte[]> result = new ArrayList<>();
        final ByteBuffer signers = next(block);
        while (signers.hasRemaining()) {
            final ByteBuffer signed = next(next(signers));
            next(signed);
            final ByteBuffer certificate = next(next(signed));
            final byte[] value = new byte[certificate.remaining()];
            certificate.get(value);
            if (value.length == 0) throw new IllegalArgumentException("Empty signing certificate");
            result.add(value);
        }
        return result;
    }

    private static ByteBuffer next(ByteBuffer source) {
        return cut(source, source.getInt());
    }

    private static ByteBuffer cut(ByteBuffer source, int length) {
        if (length < 0 || length > source.remaining()) throw new IllegalArgumentException("Broken signing block");
        final ByteBuffer part = source.slice().order(ByteOrder.LITTLE_ENDIAN);
        part.limit(length);
        source.position(source.position() + length);
        return part;
    }

    private static long directoryOffset(RandomAccessFile file) throws IOException {
        final long length = file.length();
        if (length < END_SIZE) return -1;
        final int size = (int) Math.min(length, END_SIZE + 0xffff);
        final ByteBuffer tail = bytes(file, length - size, size);
        for (int at = size - END_SIZE; at >= 0; at--) {
            if (tail.getInt(at) == END_RECORD && (tail.getShort(at + 20) & 0xffff) == size - END_SIZE - at) {
                return tail.getInt(at + 16) & 0xffffffffL;
            }
        }
        return -1;
    }

    private static ByteBuffer bytes(RandomAccessFile file, long offset, int size) throws IOException {
        final byte[] value = new byte[size];
        file.seek(offset);
        file.readFully(value);
        return ByteBuffer.wrap(value).order(ByteOrder.LITTLE_ENDIAN);
    }
}
