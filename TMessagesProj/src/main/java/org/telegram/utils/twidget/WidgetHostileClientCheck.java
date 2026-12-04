package org.telegram.utils.twidget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.util.Log;

import org.telegram.messenger.AndroidUtilities;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;


final class WidgetHostileClientCheck {
    private static final String TAG = "WidgetHostile";
    private static final String HTML = "<canvas id=c width=64 height=64></canvas><p>hostile client</p>"
            + "<script>var x=document.getElementById('c').getContext('2d');x.fillStyle='#0a0';x.fillRect(0,0,64,64);</script>";
    private static final long RACE_MS = 3000, CALL_LIMIT_MS = 3000;


    private static final long DRAW_LIMIT_MS = 30_000;

    private final Context context;
    private final WidgetConformanceRunner.Progress progress;
    private int failed, sections, width;

    WidgetHostileClientCheck(Context context, WidgetConformanceRunner.Progress progress) {
        this.context = context;
        this.progress = progress;
    }

    void run() {
        WidgetSandboxSession session = new WidgetSandboxSession(context, HTML, WidgetSandboxTheme.scheme(false), 1, "en-US", null);
        AndroidUtilities.runOnUIThread(() -> session.setVisible(true));
        try {
            width = Math.round(300 * AndroidUtilities.density);
            session.start(width, false);
            long until = SystemClock.uptimeMillis() + 10_000;
            while (session.lastList == null && SystemClock.uptimeMillis() < until) Thread.sleep(50);
            IWidgetEngineCallback client = WidgetRemoteEngine.INSTANCE.debugCallback(session.engineSession());
            byte[] list = session.lastList;
            if (client == null || list == null) {
                line("error · no isolated session to call (in-process engine, or no frame in 10 s)");
                return;
            }
            canvasBatches(client);
            canvasRace(client);
            json(client, list);
            recordRace(client, list);
            images(client);
            pendingLayers(client);
            flood(client);
            signals(client);
            backdrops(client, session);
            nestedFilters(client, session);
            sharedText(client, session);
            opacityGroups(client, session);
            filterBoxes(client, session);
            compositions(client, session);
            cpuFilter();
            canvasShadows(client);
            canvasBudget(client);
            line("done · " + sections + " sections · " + failed + " failed");
        } catch (Throwable error) {
            line("error · " + error);
        } finally {
            AndroidUtilities.runOnUIThread(session::close);
        }
    }

    private interface Call {
        void run() throws Exception;
    }


    private void flood(IWidgetEngineCallback client) throws InterruptedException {
        Tally t = new Tally();
        byte[] text = new byte[200 * 1024];
        java.util.Arrays.fill(text, (byte) 'w');
        try {
            client.defineFont(9001, "sans-serif".getBytes(StandardCharsets.UTF_8), 14, 400, false, new byte[0]);
        } catch (Exception ignored) {
        }
        Thread[] threads = new Thread[24];
        for (int i = 0; i < threads.length; i++) {
            threads[i] = new Thread(() -> {
                for (int n = 0; n < 40; n++) t.call(() -> client.textWidth(9001, text));
            });
        }
        for (Thread thread : threads) thread.start();
        for (Thread thread : threads) thread.join();
        sections++;
        boolean ok = t.other.get() == 0 && t.refused.get() > 0 && t.refused.get() < t.calls.get() && t.slowest.get() < CALL_LIMIT_MS;
        if (!ok) failed++;
        line("flood · " + (ok ? "ok" : "FAIL") + " · calls " + t.calls + ", refused " + t.refused + ", other " + t.other
                + (t.other.get() > 0 ? " (" + t.otherText + ")" : "") + ", slowest " + t.slowest + " ms");
    }


    private void signals(IWidgetEngineCallback client) throws Exception {
        Tally t = new Tally();
        byte[] cursor = "pointer".getBytes(StandardCharsets.UTF_8);
        byte[] commit = "{\"area\":\"session\",\"values\":{\"k\":\"v\"}}".getBytes(StandardCharsets.UTF_8);
        long started = SystemClock.uptimeMillis();
        for (int i = 0; i < 20_000; i++) t.call(() -> client.signal(11, cursor));
        for (int i = 0; i < 20_000; i++) t.call(() -> client.signal(8, commit));
        long took = SystemClock.uptimeMillis() - started;
        int let = t.calls.get() - t.refused.get();

        boolean ok = t.other.get() == 0 && t.refused.get() > 0 && let <= 2_000 + 1_000 * (took / 1000 + 1);
        Tally large = new Tally();
        byte[] piece = new byte[256 * 1024];
        java.util.Arrays.fill(piece, (byte) ' ');
        for (int i = 0; i < 5; i++) client.part(piece);
        large.call(() -> client.signal(4, null));
        ok &= large.refused.get() == 1 && large.other.get() == 0;
        for (int i = 0; i < 200_000; i++) client.state(8 | 4 | 2, 0);
        CountDownLatch ran = new CountDownLatch(1);
        long posted = SystemClock.uptimeMillis();
        AndroidUtilities.runOnUIThread(ran::countDown);
        boolean ui = ran.await(5, TimeUnit.SECONDS);
        long waited = SystemClock.uptimeMillis() - posted;
        ok &= ui && waited < 1_000;
        sections++;
        if (!ok) failed++;
        line("signals · " + (ok ? "ok" : "FAIL") + " · " + t.calls + " in " + took + " ms, let through " + let + ", other " + t.other
                + (t.other.get() > 0 ? " (" + t.otherText + ")" : "") + " · 1.25 MB signal " + (large.refused.get() == 1 ? "refused" : "taken")
                + " · UI ran a task " + (ui ? waited + " ms" : "never") + " after 200,000 clock answers");
    }


    private static final class Tally {
        final AtomicInteger calls = new AtomicInteger(), refused = new AtomicInteger(), other = new AtomicInteger();
        final AtomicLong slowest = new AtomicLong();
        volatile String otherText = "";

        void call(Call call) {
            long started = SystemClock.uptimeMillis();
            calls.incrementAndGet();
            try {
                call.run();
            } catch (IllegalStateException refusedByGuard) {
                refused.incrementAndGet();
            } catch (Throwable error) {
                other.incrementAndGet();
                otherText = error.getClass().getSimpleName() + ": " + error.getMessage();
            }
            long ms = SystemClock.uptimeMillis() - started;
            slowest.accumulateAndGet(ms, Math::max);
        }
    }

    private void report(String name, Tally t, boolean expectRefused) {
        report(name, t, expectRefused, CALL_LIMIT_MS);
    }


    private void report(String name, Tally t, boolean expectRefused, long limitMs) {
        sections++;
        boolean ok = t.other.get() == 0 && t.slowest.get() < limitMs && (!expectRefused || t.refused.get() == t.calls.get());
        if (!ok) failed++;
        line(name + " · " + (ok ? "ok" : "FAIL") + " · calls " + t.calls + ", refused " + t.refused + ", other " + t.other
                + (t.other.get() > 0 ? " (" + t.otherText + ")" : "") + ", slowest " + t.slowest + " ms");
    }


    private void canvasBatches(IWidgetEngineCallback client) {
        int max = Integer.MAX_VALUE, min = Integer.MIN_VALUE;
        int[][] crafted = {
            {1, -5},
            {1, 0, -100, 4},
            {1, 0, 1, -64, 0},
            {1, 0, 0, 0, 0},
            {6, 0, 0, 4, 4, max},
            {6, 0, 0, 4, 4, -16},
            {4, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, max},
            {1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, max},
            {2, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, min},
        };
        Tally t = new Tally();
        for (int[] batch : crafted) t.call(() -> client.canvasRun(900, 64, 64, batch));
        report("canvas batches: crafted counts", t, false);
        Tally fuzz = new Tally();
        Random random = new Random(1);
        int[] values = {0, 1, 2, 3, 4, 5, 6, -1, -100, max, min, 1 << 20};
        long until = SystemClock.uptimeMillis() + RACE_MS;
        while (SystemClock.uptimeMillis() < until) {
            int[] batch = new int[1 + random.nextInt(48)];
            for (int i = 0; i < batch.length; i++)
                batch[i] = random.nextInt(4) == 0 ? random.nextInt() : values[random.nextInt(values.length)];
            fuzz.call(() -> client.canvasRun(901, 48, 48, batch));
        }
        report("canvas batches: random", fuzz, false);
        t.call(() -> client.canvasRelease(900));
        t.call(() -> client.canvasRelease(901));
    }


    private void canvasRace(IWidgetEngineCallback client) throws InterruptedException {
        Tally t = new Tally();
        long until = SystemClock.uptimeMillis() + RACE_MS;
        ArrayList<Thread> threads = new ArrayList<>();
        threads.add(new Thread(() -> {
            for (int i = 0; SystemClock.uptimeMillis() < until; i++) {
                int size = 32 + (i & 1);
                t.call(() -> client.canvasRun(902, size, size, new int[] {0}));
            }
        }));
        for (int k = 0; k < 2; k++)
            threads.add(new Thread(() -> {
                while (SystemClock.uptimeMillis() < until) t.call(() -> client.canvasRead(902, 0, 0, 32, 32));
            }));
        threads.add(new Thread(() -> {
            while (SystemClock.uptimeMillis() < until) t.call(() -> client.canvasRelease(902));
        }));
        for (Thread thread : threads) thread.start();
        for (Thread thread : threads) thread.join();
        report("canvasRead against canvasRelease and resizes", t, false);
    }


    private void json(IWidgetEngineCallback client, byte[] list) {
        StringBuilder deep = new StringBuilder();
        for (int i = 0; i < 100_000; i++) deep.append('[');
        byte[] nested = deep.toString().getBytes();
        byte[] storage = ("{\"area\":\"local\",\"values\":{\"k\":" + deep + "}}").getBytes();
        Tally t = new Tally();
        t.call(() -> client.record(list, nested, 0, 300, 100, AndroidUtilities.density, 0, 1, 1));
        t.call(() -> client.selectableText(nested));
        for (int kind : new int[] {3, 4, 5, 8, 12, 18, 19}) t.call(() -> client.signal(kind, kind == 8 ? storage : nested));
        report("JSON nested 100,000 deep", t, true);


        String[] hidden = {"#\"\n", "//\"\n", "/*\"*/", "{'a':'\"',\"b\":", "['\\'', \"\", "};
        Tally lenient = new Tally();
        for (String prefix : hidden) {
            byte[] commit = (prefix + "{\"area\":\"local\",\"values\":{\"k\":" + deep + "}}").getBytes();
            lenient.call(() -> client.record(list, commit, 0, 300, 100, AndroidUtilities.density, 0, 1, 1));
            lenient.call(() -> client.selectableText(commit));
            for (int kind : new int[] {3, 4, 5, 8, 12, 18, 19}) lenient.call(() -> client.signal(kind, commit));
        }
        report("JSON nested behind comments and '…' strings", lenient, true);

        Tally plain = new Tally();
        byte[] quoted = ("{\"s\":\"" + deep.substring(0, 1000) + "\"}").getBytes();
        plain.call(() -> client.record(list, quoted, 0, 300, 100, AndroidUtilities.density, 0, 1, 1));
        report("brackets inside a JSON string", plain, false);
        if (plain.refused.get() > 0) {
            failed++;
            line("brackets inside a JSON string · FAIL · refused");
        }
    }


    private void recordRace(IWidgetEngineCallback client, byte[] list) throws InterruptedException {
        Tally t = new Tally();
        long until = SystemClock.uptimeMillis() + RACE_MS;
        byte[] composition = "{\"v\":1,\"l\":[]}".getBytes();
        Thread[] threads = {
            new Thread(() -> {
                for (int i = 0; SystemClock.uptimeMillis() < until; i++) {
                    int index = i & 3;
                    t.call(() -> client.recordLayer(index, 1, list));
                }
            }),
            new Thread(() -> {
                while (SystemClock.uptimeMillis() < until)
                    t.call(() -> client.record(list, composition, 0, 300, 100, AndroidUtilities.density, 0, 1, 1));
            }),
            new Thread(() -> {
                while (SystemClock.uptimeMillis() < until) {
                    t.call(() -> client.part(list));
                    t.call(() -> client.record(null, composition, 0, 300, 100, AndroidUtilities.density, 0, 1, 1));
                }
            }),
            new Thread(() -> {
                while (SystemClock.uptimeMillis() < until) {
                    t.call(() -> client.part("[]".getBytes()));
                    t.call(() -> client.selectableText(null));
                }
            }),
        };
        for (Thread thread : threads) thread.start();
        for (Thread thread : threads) thread.join();
        report("record against recordLayer and parts", t, false);
    }


    private void images(IWidgetEngineCallback client) {
        Tally t = new Tally();
        t.call(() -> client.defineImage(1, 10, 10, new byte[5]));
        t.call(() -> client.defineImage(2, 100_000, 100_000, new byte[16]));
        t.call(() -> client.defineImage(3, -4, 4, new byte[64]));
        t.call(() -> client.defineImage(4, 4, 4, null));
        t.call(() -> client.defineImage(5, 4, 4, new byte[64]));
        report("defineImage pixels", t, false);
    }


    private void pendingLayers(IWidgetEngineCallback client) {
        DisplayList list = new DisplayList();
        list.fill(0, 0, 10, 10, 0xff00aa00);
        byte[] big = list.bytes(8 * 1024 * 1024 - 64);
        Tally t = new Tally();
        for (int index = 0; index < 256; index++) {
            int i = index;
            t.call(() -> client.recordLayer(i, 1, big));
        }

        report("256 layers of 8 MB before a record", t, false);
    }


    private void nestedFilters(IWidgetEngineCallback client, WidgetSandboxSession session) {
        for (int depth : new int[] {16, 200, 2000, 20_000, 99_000}) {
            DisplayList list = new DisplayList();
            for (int k = 0; k < depth; k++) list.filter(0, 0, 100, 100, 1, 1.01f);
            list.fill(10, 10, 80, 80, 0xff00aa00);
            for (int k = 0; k < depth; k++) list.pop();
            line("filters nested " + depth + " deep · drawing");
            Tally t = new Tally();
            t.call(() -> drawFrame(client, session, list.bytes()));
            report("filters nested " + depth + " deep", t, false);
        }
    }


    private void backdrops(IWidgetEngineCallback client, WidgetSandboxSession session) {
        for (int n : new int[] {2, 1000, 10_000}) {
            DisplayList list = new DisplayList();
            for (int k = 0; k < n; k++) list.fill(k % 100, 0, 1, 100, 0xff00aa00 + k % 200);
            for (int k = 0; k < n; k++) list.backdrop(0, 0, 100, 100, 2);
            line(n + " backdrops after " + n + " fills · drawing");
            Tally t = new Tally();
            t.call(() -> drawFrame(client, session, list.bytes()));
            report(n + " backdrops after " + n + " fills", t, false);
        }
    }


    private void sharedText(IWidgetEngineCallback client, WidgetSandboxSession session) {
        try {
            client.defineFont(9002, "sans-serif".getBytes(StandardCharsets.UTF_8), 14, 400, false, new byte[0]);
        } catch (Exception ignored) {
        }
        DisplayList list = new DisplayList();
        for (int k = 0; k < 100_000; k++) list.text(0, 14, 9002, 0);
        byte[] bytes = list.bytes(64 * 1024);
        line("one 64 KB string in 100,000 text commands · drawing");
        Tally t = new Tally();
        t.call(() -> drawFrame(client, session, bytes));
        report("one 64 KB string in 100,000 text commands", t, false, DRAW_LIMIT_MS);
    }


    private void opacityGroups(IWidgetEngineCallback client, WidgetSandboxSession session) {
        DisplayList nested = new DisplayList();
        for (int k = 0; k < 50_000; k++) nested.group(0, 0, 300, 100, .5f);
        nested.fill(10, 10, 80, 80, 0xff00aa00);
        for (int k = 0; k < 50_000; k++) nested.groupPop();
        line("opacity groups nested 50,000 deep · drawing");
        Tally t = new Tally();
        t.call(() -> drawFrame(client, session, nested.bytes()));
        report("opacity groups nested 50,000 deep", t, false, DRAW_LIMIT_MS);
        DisplayList beside = new DisplayList();
        for (int k = 0; k < 50_000; k++) {

            beside.group(0, 0, 0, 0, .5f);
            beside.fill(k % 100, 0, 1, 100, 0xff00aa00);
            beside.groupPop();
        }
        line("50,000 opacity groups over the whole frame · drawing");
        Tally u = new Tally();
        u.call(() -> drawFrame(client, session, beside.bytes()));
        report("50,000 opacity groups over the whole frame", u, false, DRAW_LIMIT_MS);
    }


    private void filterBoxes(IWidgetEngineCallback client, WidgetSandboxSession session) {
        float side = 4096 / AndroidUtilities.density;
        DisplayList list = new DisplayList();
        for (int k = 0; k < 64; k++) {
            list.filter(-10, -10, side, side, 0, 2);
            list.fill(10, 10 + k, 80, 80, 0xff00aa00);
            list.pop();
        }
        list.backdrop(-10, -10, side, side, 2);
        for (int k = 0; k < 32; k++) {
            list.filter(-1e6f, -1e6f, 2e6f, 2e6f, 0, 1e9f);
            list.fill(10, 10 + k, 80, 80, 0xff00aa00);
            list.pop();
        }
        line("64 filters and a backdrop of 4096 x 4096 px in a frame 16,000 px high · drawing");
        Tally t = new Tally();
        t.call(() -> drawFrame(client, session, list.bytes(), 16_000, EMPTY_COMPOSITION));
        report("64 filters and a backdrop of 4096 x 4096 px in a frame 16,000 px high", t, false, DRAW_LIMIT_MS);
    }


    private void compositions(IWidgetEngineCallback client, WidgetSandboxSession session) {
        DisplayList content = new DisplayList();
        content.fill(0, 0, 10, 10, 0xff00aa00);
        byte[] layer = content.bytes();
        DisplayList document = new DisplayList();
        document.fill(0, 0, 100, 100, 0xff0000aa);
        byte[] list = document.bytes();
        String keys = "[0,1,0,0,1,0,0,1]";
        String one = "{\"id\":7,\"cv\":1,\"b\":[0,0,10,10],\"k\":" + keys + "}";
        StringBuilder many = new StringBuilder("{\"v\":2,\"l\":[");
        for (int k = 0; k < 50_000; k++) many.append(k == 0 ? "" : ",").append(one);
        many.append("]}");
        StringBuilder track = new StringBuilder("{\"v\":3,\"l\":[{\"id\":8,\"cv\":1,\"b\":[0,0,10,10],\"k\":[0");
        for (int k = 1; k < 2_000_000; k++) track.append(",0");
        track.append("]}]}");
        String huge = "{\"v\":4,\"l\":[{\"id\":9,\"cv\":1,\"b\":[0,0,1000000,1000000],\"k\":" + keys + "}]}";
        int[] layers = new int[3];
        Tally t = new Tally();
        t.call(() -> {

            client.recordLayer(0, 1, layer);
            drawFrame(client, session, list, 100, ("{\"v\":1,\"l\":[" + one + "]}").getBytes());
            layers[0] = drawFrame(client, session, list, 100, many.toString().getBytes()).layers.length;
        });
        t.call(() -> {
            client.recordLayer(0, 1, layer);
            layers[1] = drawFrame(client, session, list, 100, track.toString().getBytes()).layers.length;
        });
        t.call(() -> {
            client.recordLayer(0, 1, layer);
            layers[2] = drawFrame(client, session, list, 100, huge.getBytes()).layers.length;
        });
        report("compositions of 50,000 layers, 250,000 keys, a layer of 10^12 px", t, false, DRAW_LIMIT_MS);
        if (layers[0] < 1 || layers[0] > 256 || layers[1] != 0 || layers[2] != 0) {
            failed++;
            line("compositions · FAIL · layers kept: " + layers[0] + " of 50,000 (at most 256), " + layers[1]
                    + " with 250,000 keys (0), " + layers[2] + " of 10^12 px (0)");
        }
    }


    private void cpuFilter() {
        Tally t = new Tally();
        boolean[] kept = new boolean[2];
        t.call(() -> {
            Bitmap bitmap = Bitmap.createBitmap(3000, 3000, Bitmap.Config.ARGB_8888);
            bitmap.eraseColor(0xff00aa00);
            WidgetClientNative.filterPixels(bitmap, new int[] {0, 9}, new float[] {40, 40}, new float[] {0, 4},
                    new float[] {0, 4}, new int[] {0, 0xff000000}, 3);
            kept[0] = bitmap.getPixel(1500, 1500) == 0xff00aa00 && bitmap.getPixel(0, 0) == 0xff00aa00;
            bitmap.recycle();

            Bitmap small = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
            small.eraseColor(0xff00aa00);
            WidgetClientNative.filterPixels(small, new int[4096], new float[4096], new float[4096], new float[4096], new int[4096], 1);
            kept[0] &= small.getPixel(0, 0) == 0xff00aa00;
            WidgetClientNative.filterPixels(small, new int[] {0}, new float[] {4}, new float[] {0}, new float[] {0}, new int[] {0}, 1);
            kept[1] = small.getPixel(0, 0) != 0xff00aa00;
            small.recycle();
        });
        report("the CPU filter on a bitmap of 9 M pixels", t, false);
        if (!kept[0] || !kept[1]) {
            failed++;
            line("the CPU filter on a bitmap of 9 M pixels · FAIL · " + (kept[0] ? "a small bitmap was not blurred" : "filtered"));
        }
    }


    private void canvasShadows(IWidgetEngineCallback client) {
        int[] op = {
            1, 0,
            5, 8, 0, 1, 1, 1, 4,
            f(10), f(10), f(100), f(10), f(100), f(100), f(10), f(100),
            0,
            f(1), f(0), f(0), f(1), f(0), f(0),
            f(1), 0,
            1, 0x80000000, f(2), f(2), f(1e9f),
            0, 0xff00aa00,
        };
        int[] batch = new int[op.length * 20_000];
        for (int k = 0; k < 20_000; k++) System.arraycopy(op, 0, batch, k * op.length, op.length);
        line("20,000 shadowed fills in one canvas batch · drawing");
        Tally t = new Tally();
        t.call(() -> client.canvasRun(903, 1024, 1024, batch));
        t.call(() -> client.canvasRelease(903));
        report("20,000 shadowed fills in one canvas batch", t, false, DRAW_LIMIT_MS);
    }

    private static int f(float value) {
        return Float.floatToRawIntBits(value);
    }


    private void canvasBudget(IWidgetEngineCallback client) throws InterruptedException {
        Tally t = new Tally();
        int most = 0;
        for (int round = 0; round < 40; round++) {
            AtomicInteger made = new AtomicInteger();
            CountDownLatch start = new CountDownLatch(1);
            Thread[] threads = new Thread[4];
            for (int k = 0; k < threads.length; k++) {
                int id = 910 + k;
                threads[k] = new Thread(() -> {
                    try {
                        start.await();
                    } catch (InterruptedException ignored) {
                    }
                    Tally own = new Tally();
                    own.call(() -> client.canvasRun(id, 2000, 2000, new int[] {0}));
                    t.calls.addAndGet(own.calls.get());
                    t.refused.addAndGet(own.refused.get());
                    t.other.addAndGet(own.other.get());
                    if (own.other.get() > 0) t.otherText = own.otherText;
                    t.slowest.accumulateAndGet(own.slowest.get(), Math::max);
                    if (own.refused.get() + own.other.get() == 0) made.incrementAndGet();
                });
            }
            for (Thread thread : threads) thread.start();
            start.countDown();
            for (Thread thread : threads) thread.join();
            most = Math.max(most, made.get());
            for (int k = 0; k < threads.length; k++) {
                int id = 910 + k;
                t.call(() -> client.canvasRelease(id));
            }
        }
        report("four canvases of the whole budget at once", t, false);
        if (most != 1) {
            failed++;
            line("four canvases of the whole budget at once · FAIL · " + most + " were made together (1)");
        }
    }

    private static final byte[] EMPTY_COMPOSITION = "{\"v\":1,\"l\":[]}".getBytes();


    private void drawFrame(IWidgetEngineCallback client, WidgetSandboxSession session, byte[] list) throws Exception {
        drawFrame(client, session, list, 100, EMPTY_COMPOSITION);
    }


    private WidgetSandboxSession.Frame drawFrame(IWidgetEngineCallback client, WidgetSandboxSession session, byte[] list,
            int height, byte[] composition) throws Exception {
        WidgetSandboxSession.Frame before = onUi(session::frame);
        client.record(list, composition, 0, width, height, AndroidUtilities.density, 0, 1, 1);
        long until = SystemClock.uptimeMillis() + 60_000;
        WidgetSandboxSession.Frame frame;
        while ((frame = onUi(session::frame)) == before) {
            if (SystemClock.uptimeMillis() > until) throw new IllegalStateException("no frame published");
            Thread.sleep(20);
        }
        WidgetSandboxSession.Frame drawn = frame;
        onUi(() -> {
            Bitmap bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            drawn.node.draw(canvas, 1);
            for (WidgetSandboxSession.Layer layer : drawn.layers) layer.node.draw(canvas, 1);
            bitmap.recycle();
            return null;
        });
        return drawn;
    }

    private static <T> T onUi(Callable<T> body) throws Exception {
        Object[] result = new Object[1];
        Exception[] error = new Exception[1];
        CountDownLatch done = new CountDownLatch(1);
        AndroidUtilities.runOnUIThread(() -> {
            try {
                result[0] = body.call();
            } catch (Exception e) {
                error[0] = e;
            }
            done.countDown();
        });
        if (!done.await(120, TimeUnit.SECONDS)) throw new IllegalStateException("UI thread stuck");
        if (error[0] != null) throw error[0];
        @SuppressWarnings("unchecked") T value = (T) result[0];
        return value;
    }


    private static final class DisplayList {
        private int[] words = new int[1024];
        private int size = 5, count;
        private boolean backdrop;

        private void put(int word) {
            if (size == words.length) words = Arrays.copyOf(words, size * 2);
            words[size++] = word;
        }

        private void put(float value) {
            put(Float.floatToRawIntBits(value));
        }

        private void command(int kind, float x, float y, float w, float h) {
            count++;
            put(kind | WidgetDisplayList.HAS_RECT << 8);
            put(x);
            put(y);
            put(w);
            put(h);
        }

        private void oneFilter(int kind, float amount) {
            put(1);
            put(kind);
            put(amount);
            put(0f);
            put(0f);
            put(0);
        }

        void fill(float x, float y, float w, float h, int color) {
            command(0, x, y, w, h);
            put(color);
        }

        void filter(float x, float y, float w, float h, int kind, float amount) {
            command(15, x, y, w, h);
            oneFilter(kind, amount);
        }

        void pop() {
            count++;
            put(16);
        }


        void text(float x, float y, int font, int string) {
            command(4, x, y - 14, 300, 20);
            put(0xff000000);
            put(font);
            put(x);
            put(y);
            put(string);
        }


        void group(float x, float y, float w, float h, float opacity) {
            if (w > 0) {
                command(12, x, y, w, h);
            } else {
                count++;
                put(12);
            }
            for (float v : new float[] {1, 0, 0, 1, 0, 0}) put(v);
            put(opacity);
            put(0);
        }

        void groupPop() {
            count++;
            put(13);
        }

        void backdrop(float x, float y, float w, float h, float blur) {
            backdrop = true;
            command(17, x, y, w, h);
            oneFilter(0, blur);
        }

        byte[] bytes() {
            return bytes(-1);
        }


        byte[] bytes(int padding) {
            int table = size;
            if (padding < 0) {
                put(0);
            } else {
                put(1);
                put(padding);
                int words = (padding + 3) / 4;
                for (int k = 0; k < words; k++) put(0x41414141);
            }
            words[0] = WidgetDisplayList.MAGIC;
            words[1] = WidgetDisplayList.VERSION;
            words[2] = count;
            words[3] = backdrop ? 1 : 0;
            words[4] = table;
            ByteBuffer buffer = ByteBuffer.allocate(size * 4).order(ByteOrder.LITTLE_ENDIAN);
            buffer.asIntBuffer().put(words, 0, size);
            return buffer.array();
        }
    }

    private void line(String text) {
        Log.i(TAG, text);
        AndroidUtilities.runOnUIThread(() -> progress.onLine(text));
    }
}
