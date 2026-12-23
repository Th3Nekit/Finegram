/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.net.bypass;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

final class VlessTcpBridge {
    static void run(Socket client, Socket upstream, byte[] init, CryptoCtx ctx, byte[] firstPlain,
                    BooleanSupplier cancelled, Runnable onResponse) throws Exception {
        AtomicBoolean done = new AtomicBoolean();
        Thread up = null;
        try {
            if (cancelled.getAsBoolean()) return;
            upstream.getOutputStream().write(init);
            if (firstPlain != null && firstPlain.length > 0) upstream.getOutputStream().write(ctx.tgEnc.update(firstPlain));
            up = new Thread(() -> {
                try {
                    copy(client, upstream, ctx.cltDec, ctx.tgEnc, done, cancelled, () -> {});
                } catch (Exception ignored) {
                } finally {
                    done.set(true);
                    close(upstream); close(client);
                }
            }, "bypass-vless-up");
            up.setDaemon(true); up.start();
            copy(upstream, client, ctx.tgDec, ctx.cltEnc, done, cancelled, onResponse);
        } finally {
            done.set(true); close(upstream); close(client);
            if (up != null) {
                try { up.join(500); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            }
        }
    }

    private static void copy(Socket from, Socket to, javax.crypto.Cipher decrypt, javax.crypto.Cipher encrypt,
                             AtomicBoolean done, BooleanSupplier cancelled, Runnable received) throws Exception {
        InputStream in = from.getInputStream(); OutputStream out = to.getOutputStream();
        byte[] buffer = new byte[64 * 1024];
        while (!done.get() && !cancelled.getAsBoolean()) {
            int n = in.read(buffer);
            if (n < 0) return;
            if (n == 0) continue;
            byte[] plain = decrypt.update(buffer, 0, n);
            if (plain == null || plain.length == 0) throw new java.io.IOException("bypass cipher unavailable");
            byte[] encrypted = encrypt.update(plain);
            if (encrypted == null || encrypted.length != n) throw new java.io.IOException("bypass cipher unavailable");
            out.write(encrypted);
            received.run();
        }
    }
    private static void close(Socket socket) { try { socket.close(); } catch (Exception ignored) {} }
}
