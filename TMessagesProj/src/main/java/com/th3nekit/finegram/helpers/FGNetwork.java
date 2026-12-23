/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.helpers;

import org.telegram.messenger.FileLog;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public final class FGNetwork {

    private static final int THREADS = 3;
    private static final AtomicInteger NUMBER = new AtomicInteger();
    private static final ThreadPoolExecutor POOL = new ThreadPoolExecutor(THREADS, THREADS, 30, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(), task -> {
        Thread thread = new Thread(task, "fgNetwork" + NUMBER.incrementAndGet());
        thread.setDaemon(true);
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        return thread;
    });

    static {
        POOL.allowCoreThreadTimeOut(true);
    }

    private FGNetwork() {
    }

    public static void execute(Runnable task) {
        POOL.execute(() -> {
            try {
                task.run();
            } catch (Exception e) {
                FileLog.e(e);
            }
        });
    }
}
