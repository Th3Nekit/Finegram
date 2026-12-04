package org.telegram.utils.twidget;

import android.content.Context;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.concurrent.CountDownLatch;


final class WidgetPoolCheck {
    private static final String TAG = "WidgetPool";
    private static final String HTML = "<p>pool check</p>";
    private static final int PROCESSES = 3;

    private final Context context;
    private final WidgetConformanceRunner.Progress progress;
    private final ArrayList<Widget> widgets = new ArrayList<>();
    private int failed, steps, width;

    WidgetPoolCheck(Context context, WidgetConformanceRunner.Progress progress) {
        this.context = context;
        this.progress = progress;
    }

    private final class Widget implements WidgetSandboxSession.Listener {
        final String name;
        final long key;
        final WidgetSandboxSession session;
        volatile boolean created, evicted, died, closed;
        volatile String failure;

        Widget(String name, long key, boolean shown) {
            this.name = name;
            this.key = key;
            session = new WidgetSandboxSession(context, HTML, WidgetSandboxTheme.scheme(false), 1, "en-US", null);
            session.setProcessKey(key);
            ui(() -> {
                session.setListener(this);
                session.setVisible(shown);
            });
            widgets.add(this);
        }


        Widget start() {
            new Thread(() -> {
                try {
                    session.start(width, false);
                    created = true;
                } catch (Exception error) {
                    failure = String.valueOf(error.getMessage());
                }
            }, "WidgetPool-" + name).start();
            return this;
        }


        boolean await(long ms) {
            long until = SystemClock.uptimeMillis() + ms;
            while (SystemClock.uptimeMillis() < until) {
                if (failure != null) return false;
                if (created && session.engineSession() != 0) return true;
                SystemClock.sleep(20);
            }
            return false;
        }

        int process() {
            return WidgetRemoteEngine.INSTANCE.debugProcessOf(session.engineSession());
        }

        boolean live() {
            return created && !evicted && !died && !closed;
        }

        void show(boolean shown) {
            ui(() -> session.setVisible(shown));
        }

        void close() {
            closed = true;
            ui(session::close);
        }

        @Override
        public void onFrame(WidgetSandboxSession session) {}

        @Override
        public void onGesture(boolean x, boolean y, boolean hold) {}

        @Override
        public void onDiagnostics(JSONObject diagnostics) {}

        @Override
        public void onFailure(String message) {
            failure = message;
        }

        @Override
        public void onEngineDied() {
            died = true;
            session.close();
        }

        @Override
        public void onEngineEvicted() {
            evicted = true;
            session.close();
        }
    }

    void run() {
        int processesBefore = WidgetRemoteEngine.debugMaxProcesses;
        try {
            if (android.os.Build.VERSION.SDK_INT < 29) {
                line("error · one process for every widget before Android 10");
                return;
            }
            width = Math.round(300 * AndroidUtilities.density);
            WidgetRemoteEngine.debugMaxProcesses = PROCESSES;
            WidgetRemoteEngine.INSTANCE.debugDrop();
            SystemClock.sleep(500);
            long a = WidgetSandboxSession.processKey(0, 1001), b = WidgetSandboxSession.processKey(0, 1002),
                    c = WidgetSandboxSession.processKey(0, 1003), d = WidgetSandboxSession.processKey(0, 1004);


            Widget a1 = new Widget("a1", a, true).start();
            boolean ok = a1.await(15_000);
            Widget a2 = new Widget("a2", a, true).start();
            ok &= a2.await(15_000);
            Widget b1 = new Widget("b1", b, true).start();
            ok &= b1.await(15_000);
            step("a process each below the cap", ok && distinct(a1, a2, b1) && unmixed(), state());


            Widget c1 = new Widget("c1", c, true).start();
            ok = c1.await(15_000);
            long until = SystemClock.uptimeMillis() + 3_000;
            while (!a1.evicted && !a2.evicted && SystemClock.uptimeMillis() < until) SystemClock.sleep(20);
            Widget kept = a1.evicted ? a2 : a1, gone = a1.evicted ? a1 : a2;
            step("a new bot takes a process from the bot with two", ok && gone.evicted && !gone.died && !kept.evicted && !b1.evicted
                    && distinct(kept, b1, c1) && unmixed(), state());


            Widget a3 = new Widget("a3", a, true).start();
            ok = a3.await(15_000);
            step("at the cap a bot's widget joins its own process", ok && a3.process() != 0 && a3.process() == kept.process() && unmixed(), state());


            Widget d1 = new Widget("d1", d, true).start();
            boolean early = d1.await(1_500);
            boolean mixedWhileWaiting = !unmixed();
            b1.show(false);
            ok = d1.await(5_000);
            until = SystemClock.uptimeMillis() + 2_000;
            while (!b1.evicted && SystemClock.uptimeMillis() < until) SystemClock.sleep(20);
            step("a bot waits while every process shows another's widget", !early && !mixedWhileWaiting && ok && b1.evicted && !b1.died
                    && distinct(kept, c1, d1) && unmixed(), state());


            Widget b2 = new Widget("b2", b, true).start();
            long started = SystemClock.uptimeMillis();
            boolean made = b2.await(20_000);
            step("no process in time: the session fails, nothing is shared", !made && b2.failure != null && unmixed(),
                    "after " + (SystemClock.uptimeMillis() - started) + " ms: " + b2.failure + " · " + state());


            for (Widget widget : new ArrayList<>(widgets)) widget.close();
            SystemClock.sleep(500);
            widgets.clear();
            Widget x0 = new Widget("x@0", WidgetSandboxSession.processKey(0, 1005), true).start();
            ok = x0.await(15_000);
            Widget x1 = new Widget("x@1", WidgetSandboxSession.processKey(1, 1005), true).start();
            ok &= x1.await(15_000);
            Widget x2 = new Widget("x@0'", WidgetSandboxSession.processKey(0, 1005), true).start();
            ok &= x2.await(15_000);
            Widget x3 = new Widget("x@1'", WidgetSandboxSession.processKey(1, 1005), true).start();
            ok &= x3.await(15_000);
            step("a bot on another account is another owner", ok && x0.key != x1.key && x3.process() == x1.process()
                    && x3.process() != x0.process() && x3.process() != x2.process() && unmixed(), state());
            line("done · " + steps + " steps · " + failed + " failed");
        } catch (Throwable error) {
            line("error · " + error);
        } finally {
            for (Widget widget : widgets) {
                if (!widget.closed) widget.close();
            }
            WidgetRemoteEngine.debugMaxProcesses = processesBefore;
        }
    }

    private static boolean distinct(Widget... all) {
        for (int i = 0; i < all.length; i++) {
            if (all[i].process() == 0) return false;
            for (int j = 0; j < i; j++) {
                if (all[i].process() == all[j].process()) return false;
            }
        }
        return true;
    }


    private boolean unmixed() {
        HashMap<Integer, Long> owners = new HashMap<>();
        for (Widget widget : widgets) {
            if (!widget.live()) continue;
            int process = widget.process();
            if (process == 0) continue;
            Long owner = owners.put(process, widget.key);
            if (owner != null && owner != widget.key) return false;
        }
        return true;
    }

    private String state() {
        StringBuilder out = new StringBuilder();
        for (Widget widget : widgets) {
            if (out.length() > 0) out.append(' ');
            out.append(widget.name).append(':');
            if (widget.evicted) out.append("evicted");
            else if (widget.died) out.append("died");
            else if (!widget.created) out.append(widget.failure != null ? "failed" : "waits");
            else out.append('p').append(widget.process());
        }
        return out + " · " + WidgetRemoteEngine.INSTANCE.debugState();
    }

    private void step(String name, boolean ok, String detail) {
        steps++;
        if (!ok) failed++;
        line(name + " · " + (ok ? "ok" : "FAIL") + " · " + detail);
    }

    private static void ui(Runnable work) {
        CountDownLatch done = new CountDownLatch(1);
        AndroidUtilities.runOnUIThread(() -> {
            try {
                work.run();
            } finally {
                done.countDown();
            }
        });
        try {
            done.await();
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    private void line(String text) {
        Log.i(TAG, text);
        AndroidUtilities.runOnUIThread(() -> progress.onLine(text));
    }
}
