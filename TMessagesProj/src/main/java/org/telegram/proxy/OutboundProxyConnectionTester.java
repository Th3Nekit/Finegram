/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package org.telegram.proxy;

import com.th3nekit.finegram.net.outbound.FGOutboundCore;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.tgnet.RequestTimeDelegate;

import java.util.ArrayDeque;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class OutboundProxyConnectionTester {
    private static final OutboundProxyConnectionTester INSTANCE = new OutboundProxyConnectionTester();
    private final ArrayDeque<Request> queue = new ArrayDeque<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "OutboundChecks");
        thread.setDaemon(true);
        return thread;
    });
    private Request current;

    public interface TestImplementation {
        void doCheck(int port, RequestTimeDelegate delegate);
    }

    private static final class Request {
        final String link;
        final RequestTimeDelegate delegate;
        final TestImplementation test;
        FGOutboundCore.Probe probe;
        Runnable timeout;
        boolean otherCore, hasOtherCore;

        Request(String link, RequestTimeDelegate delegate, TestImplementation test) {
            this.link = link;
            this.delegate = delegate;
            this.test = test;
        }
    }

    private OutboundProxyConnectionTester() {
    }

    public static OutboundProxyConnectionTester getInstance() {
        return INSTANCE;
    }

    public void checkProxy(ProxySettings settings, RequestTimeDelegate delegate, TestImplementation test) {
        if (delegate == null) return;
        AndroidUtilities.runOnUIThread(() -> {
            if (settings == null || test == null || !settings.isValid()) {
                delegate.run(-1);
                return;
            }
            queue.addLast(new Request(settings.getSecret(), delegate, test));
            processNext();
        });
    }

    private void processNext() {
        if (current != null) return;
        Request request = queue.pollFirst();
        if (request == null) return;
        current = request;
        probe(request);
    }

    private void probe(Request request) {
        final boolean otherCore = request.otherCore;
        request.timeout = () -> finish(request, otherCore, -1);
        AndroidUtilities.runOnUIThread(request.timeout, otherCore ? 15_000 : 30_000);
        worker.execute(() -> {
            final boolean hasOtherCore = !otherCore && FGOutboundCore.hasOtherCore(request.link);
            FGOutboundCore.Probe probe = FGOutboundCore.startProbe(request.link, otherCore);
            AndroidUtilities.runOnUIThread(() -> {
                if (current != request || request.otherCore != otherCore) {
                    if (probe != null) worker.execute(probe::close);
                    return;
                }
                request.probe = probe;
                request.hasOtherCore = hasOtherCore;
                if (probe == null) {
                    finish(request, otherCore, -1);
                    return;
                }
                if (hasOtherCore) {
                    AndroidUtilities.cancelRunOnUIThread(request.timeout);
                    AndroidUtilities.runOnUIThread(request.timeout, 15_000);
                }
                try {
                    request.test.doCheck(probe.port,
                            time -> AndroidUtilities.runOnUIThread(() -> finish(request, otherCore, time)));
                } catch (Throwable ignored) {
                    finish(request, otherCore, -1);
                }
            });
        });
    }

    private void finish(Request request, boolean otherCore, long time) {
        if (current != request || request.otherCore != otherCore) return;
        AndroidUtilities.cancelRunOnUIThread(request.timeout);
        FGOutboundCore.Probe probe = request.probe;
        request.probe = null;
        if (time < 0 && request.hasOtherCore && !otherCore) {
            if (probe != null) worker.execute(probe::close);
            request.otherCore = true;
            probe(request);
            return;
        }
        if (time >= 0 && otherCore) FGOutboundCore.switchCore(request.link);
        current = null;
        worker.execute(() -> {
            if (probe != null) probe.close();
            AndroidUtilities.runOnUIThread(() -> {
                try {
                    request.delegate.run(time);
                } finally {
                    processNext();
                }
            });
        });
    }
}
