/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.net.bypass;

import java.io.InputStream;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

final class VlessMtprotoProbe {
    static void verify(VlessXray process, int dc, long deadline, BooleanSupplier cancelled) throws Exception {
        Socket socket = process.connect(dc, deadline);
        try {
            socket.setSoTimeout((int) Math.max(1, Math.min(6000, TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime()))));
            byte[] init = MtprotoHandshake.generateRelayInit(MtprotoHandshake.PROTO_TAG_INTERMEDIATE, dc);
            Cipher up = cipher(Arrays.copyOfRange(init, 8, 40), Arrays.copyOfRange(init, 40, 56));
            up.update(new byte[64]);
            byte[] reversed = new byte[48];
            for (int i = 0; i < reversed.length; i++) reversed[i] = init[55 - i];
            Cipher down = cipher(Arrays.copyOf(reversed, 32), Arrays.copyOfRange(reversed, 32, 48));
            byte[] nonce = new byte[16]; new SecureRandom().nextBytes(nonce);
            ByteBuffer request = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
            request.putInt(40).putLong(0).putLong((System.currentTimeMillis() / 1000) << 32)
                    .putInt(20).putInt(0xbe7e8ef1).put(nonce);
            if (cancelled.getAsBoolean() || System.nanoTime() >= deadline) throw failed();
            socket.getOutputStream().write(init);
            socket.getOutputStream().write(up.update(request.array()));
            InputStream input = socket.getInputStream();
            int size = ByteBuffer.wrap(down.update(read(input, 4))).order(ByteOrder.LITTLE_ENDIAN).getInt();
            if (size < 84 || size > 4096) throw failed();
            byte[] response = down.update(read(input, size));
            ByteBuffer parsed = ByteBuffer.wrap(response).order(ByteOrder.LITTLE_ENDIAN);
            if (parsed.getLong(0) != 0 || parsed.getInt(16) != size - 20 || parsed.getInt(20) != 0x05162463
                    || !Arrays.equals(nonce, Arrays.copyOfRange(response, 24, 40))
                    || cancelled.getAsBoolean() || System.nanoTime() >= deadline) throw failed();
        } finally {
            process.release(socket);
            socket.close();
        }
    }
    private static Cipher cipher(byte[] key, byte[] iv) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/CTR/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
        return cipher;
    }
    private static byte[] read(InputStream input, int length) throws Exception {
        byte[] bytes = new byte[length]; int offset = 0;
        while (offset < length) {
            int n = input.read(bytes, offset, length - offset);
            if (n < 0) throw failed();
            offset += n;
        }
        return bytes;
    }
    private static java.io.IOException failed() { return new java.io.IOException("secure bypass probe unavailable"); }
    private VlessMtprotoProbe() {}
}
