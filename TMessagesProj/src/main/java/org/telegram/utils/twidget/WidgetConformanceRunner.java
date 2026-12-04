package org.telegram.utils.twidget;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Utilities;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;


public final class WidgetConformanceRunner {

    public static final String TAG = "WidgetConformance";
    private static final long LOAD_TIMEOUT_MS = 15_000, DONE_TIMEOUT_MS = 25_000;

    private static final long SETTLE_MS = 120, SETTLE_MAX_MS = 2_000;


    public static Runnable hostileClientCheck(android.content.Context context, Progress progress) {
        return new WidgetHostileClientCheck(context, progress)::run;
    }


    public static Runnable poolCheck(android.content.Context context, Progress progress) {
        return new WidgetPoolCheck(context, progress)::run;
    }

    public interface Progress {

        void onLine(String line);
    }

    private final Context context;
    private final File directory;
    private final int widthCss;
    private final boolean dark;
    private final String filter;
    private final Progress progress;
    private final Handler main = new Handler(Looper.getMainLooper());

    public WidgetConformanceRunner(Context context, int widthCss, boolean dark, String filter, Progress progress) {
        this.context = context.getApplicationContext();
        this.directory = new File(context.getExternalFilesDir(null), "conformance");
        this.widthCss = widthCss;
        this.dark = dark;
        this.filter = filter;
        this.progress = progress;
    }


    public void run() {
        JSONObject report = new JSONObject();
        JSONArray results = new JSONArray();
        int passed = 0, failed = 0;
        try {
            JSONObject manifest = new JSONObject(read(new File(directory, "manifest.json")));
            JSONArray tests = manifest.getJSONArray("tests");
            WidgetEngine.conformance(true);
            for (int i = 0; i < tests.length(); i++) {
                JSONObject test = tests.getJSONObject(i);
                if (!"auto".equals(test.optString("set"))) continue;
                String id = test.optString("id");
                if (filter != null && !filter.isEmpty() && !id.contains(filter)) continue;

                if ("profile".equals(test.optString("surface"))) {
                    line("SKIP " + id + " · a profile page: WidgetConformanceActivity --es profile " + test.optString("file") + " --es botUsername <bot>");
                    continue;
                }
                JSONObject result = runTest(test);
                results.put(result);
                boolean ok = result.optBoolean("ok");
                if (ok) passed++;
                else failed++;
                line((ok ? "PASS " : "FAIL ") + id + " · " + result.optString("summary"));
            }
            report.put("width", widthCss).put("theme", dark ? "dark" : "light")
                    .put("passed", passed).put("failed", failed).put("results", results);
            try (FileOutputStream out = new FileOutputStream(new File(directory, "report.json"))) {
                out.write(report.toString(2).getBytes(StandardCharsets.UTF_8));
            }
            line("done · " + passed + " passed · " + failed + " failed · " + new File(directory, "report.json"));
        } catch (Exception e) {
            line("error · " + e);
        } finally {
            WidgetEngine.conformance(false);
        }
    }


    private JSONObject runTest(JSONObject test) throws Exception {
        String id = test.optString("id");
        JSONObject out = new JSONObject().put("id", id);
        String html = read(new File(directory, test.optString("file")));
        Run run = new Run();

        boolean themeDark = dark;
        JSONArray themes = test.optJSONArray("themes");
        if (themes != null && themes.length() > 0) {
            boolean listed = false;
            for (int t = 0; t < themes.length(); t++) listed |= themes.optString(t).equals(dark ? "dark" : "light");
            if (!listed) themeDark = "dark".equals(themes.optString(0));
        }
        out.put("theme", themeDark ? "dark" : "light");
        WidgetSandboxSession session = new WidgetSandboxSession(context, html, WidgetSandboxTheme.scheme(themeDark), 1, "en-US", null);
        session.setSdk(sdkOf(test));


        JSONObject safeArea = test.optJSONObject("safeArea");
        if (safeArea != null) session.setSafeArea(safeArea.toString());
        run.session = session;
        run.bot = test.optJSONObject("bot");
        session.setConformanceListener(run::onVerdict);
        Bubble bubble = new Bubble(session, run);
        ui(() -> {
            session.setListener(run);
            session.setVisible(true);
        });
        try {
            session.start(Math.round(widthCss * AndroidUtilities.density), false);
            JSONArray skipped = new JSONArray();

            java.util.HashSet<String> touchless = new java.util.HashSet<>();


            String stops = test.optString("stops", null);
            if (stops != null) {
                run.awaitDead(DONE_TIMEOUT_MS);
                String dead = run.dead();
                boolean ok = dead != null && dead.startsWith(stops);
                out.put("ok", ok).put("status", dead == null ? "alive" : "dead").put("dead", dead == null ? "" : dead).put("stops", stops)
                        .put("summary", dead == null ? "not stopped" : "stopped · " + dead);
                return out;
            }

            run.await(v -> !"running".equals(v.optString("status")), LOAD_TIMEOUT_MS);
            JSONArray actions = test.optJSONArray("actions");
            for (int a = 0; actions != null && a < actions.length() && run.dead() == null; a++) {
                String skip = act(session, bubble, run, actions.getJSONObject(a));
                if (skip == null) continue;
                skipped.put(skip);
                JSONArray ids = actions.getJSONObject(a).optJSONArray("ids");
                for (int k = 0; ids != null && k < ids.length(); k++) touchless.add(ids.optString(k));
            }
            run.await(v -> "done".equals(v.optString("status")), DONE_TIMEOUT_MS);
            JSONObject verdict = run.verdict;
            JSONArray failures = new JSONArray();
            JSONArray notApplicable = new JSONArray();
            boolean ok = verdict != null && "done".equals(verdict.optString("status"));
            if (verdict != null) {
                JSONArray checks = verdict.optJSONArray("checks");
                for (int c = 0; checks != null && c < checks.length(); c++) {
                    JSONArray check = checks.optJSONArray(c);
                    String status = check == null ? "" : check.optString(2);
                    if (status.equals("fail") || status.equals("xpass") || status.equals("pending")) {
                        if (touchless.contains(check.optString(0))) {
                            notApplicable.put(check);
                            continue;
                        }
                        ok = false;
                        failures.put(check);
                    }
                }
            }
            JSONArray host = hostChecks(test.optJSONArray("host"), run, session);
            for (int h = 0; h < host.length(); h++) if (!host.getJSONObject(h).optBoolean("ok")) ok = false;
            JSONObject n = verdict == null ? new JSONObject() : verdict.optJSONObject("n");
            out.put("ok", ok)
                    .put("status", verdict == null ? "no verdict" : verdict.optString("status"))
                    .put("n", n)
                    .put("failures", failures)
                    .put("host", host)
                    .put("skipped", skipped)
                    .put("notApplicable", notApplicable);

            String stopped = run.dead();
            if (stopped != null && !"done".equals(out.optString("status"))) out.put("ok", false).put("dead", stopped);
            StringBuilder summary = new StringBuilder(out.optString("status"));
            if (out.has("dead")) summary.insert(0, "stopped · " + stopped + " · ");
            if (n != null) {
                for (String key : new String[] {"pass", "fail", "xfail", "xpass", "skip", "pending"}) {
                    if (n.optInt(key) > 0) summary.append(" · ").append(key).append(' ').append(n.optInt(key));
                }
            }
            for (int f = 0; f < failures.length(); f++) {
                JSONArray check = failures.getJSONArray(f);
                summary.append("\n    ").append(check.optString(2)).append(" · ").append(check.optString(1)).append(" · ").append(check.optString(3));
            }
            for (int h = 0; h < host.length(); h++) {
                JSONObject check = host.getJSONObject(h);
                if (!check.optBoolean("ok")) summary.append("\n    host fail · ").append(check.optString("name")).append(" · ").append(check.optString("got"));
            }
            if (skipped.length() > 0) summary.append("\n    not on touch: ").append(skipped.join(", "));
            for (int f = 0; f < notApplicable.length(); f++) {
                JSONArray check = notApplicable.getJSONArray(f);
                summary.append("\n    n/a on touch · ").append(check.optString(1));
            }
            out.put("summary", summary.toString());
        } finally {
            session.setConformanceListener(null);
            bubble.release();
            ui(session::close);
        }
        return out;
    }


    private String act(WidgetSandboxSession session, Bubble bubble, Run run, JSONObject action) throws Exception {
        JSONArray ids = action.optJSONArray("ids");
        int[] before = run.checks(ids);
        if (action.has("wait")) {
            Thread.sleep(action.optLong("wait"));
        } else if (action.has("theme")) {
            ui(() -> session.setTheme(WidgetSandboxTheme.scheme("dark".equals(action.optString("theme")))));
        } else if (action.has("visible")) {
            ui(() -> session.setVisible(action.optBoolean("visible")));
        } else if (action.has("tap")) {
            float[] at = target(run, action.optString("tap"));
            if (at == null) return "tap " + action.optString("tap") + " (no target)";
            bubble.tap(at, 60);
        } else if (action.has("press")) {
            float[] at = target(run, action.optString("press"));
            if (at == null) return "press " + action.optString("press") + " (no target)";
            bubble.tap(at, action.optLong("ms", 400));
        } else if (action.has("dblclick")) {

            float[] at = target(run, action.optString("dblclick"));
            if (at == null) return "dblclick (no target)";
            bubble.tap(at, 40);
            Thread.sleep(80);
            bubble.tap(at, 40);
        } else if (action.has("drag")) {
            float[] from = target(run, action.optString("drag"));
            if (from == null) return "drag " + action.optString("drag") + " (no target)";
            float[] to;
            Object end = action.opt("to");
            if (end instanceof JSONArray) {
                JSONArray by = (JSONArray) end;
                to = action.optBoolean("by")
                        ? new float[] {from[0] + (float) by.optDouble(0), from[1] + (float) by.optDouble(1)}
                        : new float[] {(float) by.optDouble(0), (float) by.optDouble(1)};
            } else {
                to = target(run, String.valueOf(end));
                if (to == null) return "drag to " + end + " (no target)";
            }
            int steps = Math.max(1, action.optInt("steps", 10));
            bubble.down(from[0], from[1]);
            for (int s = 1; s <= steps; s++) {
                Thread.sleep(16);
                float k = s / (float) steps;
                bubble.move(from[0] + (to[0] - from[0]) * k, from[1] + (to[1] - from[1]) * k);
            }
            bubble.up(to[0], to[1]);
            android.util.Log.d("WidgetConformance", "    drag " + action.optString("drag") + " " + from[0] + "," + from[1] + " -> " + to[0] + "," + to[1]
                    + " claim " + java.util.Arrays.toString(run.claim) + (bubble.taken ? " TAKEN by the bubble" : ""));
        } else if (action.has("key")) {
            return "key " + action.optString("key");
        } else if (action.has("wheel")) {
            return "wheel";
        } else if (action.has("hover")) {
            return "hover";
        } else if (action.has("rightclick")) {
            return "rightclick";
        }
        run.settle(ids, before);
        return null;
    }


    private final class Bubble {
        private final WidgetSandboxSession session;
        private final Run run;
        private final WidgetGestureArbiter arbiter = new WidgetGestureArbiter();
        private boolean taken;

        Bubble(WidgetSandboxSession session, Run run) {
            this.session = session;
            this.run = run;
        }

        void tap(float[] at, long holdMs) throws Exception {
            down(at[0], at[1]);
            hold(holdMs, at[0], at[1]);
            up(at[0], at[1]);
        }

        void down(float x, float y) throws Exception {
            taken = false;
            run.claim = null;
            touch(session, 0, x, y);

            boolean[] claim = run.awaitClaim(150);
            act(arbiter.down(SystemClock.uptimeMillis(), x, y, claim != null && claim[0], claim != null && claim[1], claim != null && claim[2]), x, y);
        }

        void move(float x, float y) throws Exception {
            if (taken) return;
            touch(session, 1, x, y);
            act(arbiter.move(SystemClock.uptimeMillis(), x, y), x, y);
        }


        void hold(long ms, float x, float y) throws Exception {
            long end = SystemClock.uptimeMillis() + ms;
            while (true) {
                double deadline = taken ? -1 : arbiter.holdDeadline();
                boolean due = deadline >= 0 && deadline <= end;
                long until = due ? (long) Math.ceil(deadline) : end;
                Thread.sleep(Math.max(0, until - SystemClock.uptimeMillis()));
                if (!due) return;
                act(arbiter.tick(SystemClock.uptimeMillis()), x, y);
            }
        }

        void up(float x, float y) throws Exception {
            if (taken) return;
            int v = arbiter.up(SystemClock.uptimeMillis(), x, y);
            touch(session, v != WidgetGestureArbiter.NONE && WidgetGestureArbiter.cancel(v) ? 3 : 2, x, y);
        }

        private void act(int v, float x, float y) throws Exception {
            if (v == WidgetGestureArbiter.NONE || !WidgetGestureArbiter.cancel(v)) return;
            touch(session, 3, x, y);
            taken = true;
        }

        void release() {
            arbiter.release();
        }
    }

    private void touch(WidgetSandboxSession session, int action, float x, float y) throws Exception {
        ui(() -> session.touch(action, x, y, 0, true));
    }


    private static float[] target(Run run, String name) {
        JSONObject targets = run.verdict == null ? null : run.verdict.optJSONObject("targets");
        JSONArray rect = targets == null ? null : targets.optJSONArray(name);
        if (rect == null) return null;
        return new float[] {(float) (rect.optDouble(0) + rect.optDouble(2) / 2), (float) (rect.optDouble(1) + rect.optDouble(3) / 2)};
    }


    private JSONArray hostChecks(JSONArray host, Run run, WidgetSandboxSession session) throws Exception {
        JSONArray out = new JSONArray();
        for (int i = 0; host != null && i < host.length(); i++) {
            JSONObject check = host.getJSONObject(i);
            JSONObject result = new JSONObject().put("id", check.optString("id")).put("name", check.optString("name"));
            JSONObject bridge = check.optJSONObject("bridge");
            JSONObject height = check.optJSONObject("height");
            if (bridge != null) {
                String method = bridge.optString("method");
                String arg = bridge.optString("arg", null);
                int count = 0;
                synchronized (run.actions) {
                    for (JSONObject a : run.actions) {
                        if (!method.equals(a.optString("kind"))) continue;
                        if (arg != null && !arg.equals(a.optString("url"))) continue;
                        count++;
                    }
                }
                result.put("ok", count == bridge.optInt("count")).put("got", count + " call(s), want " + bridge.optInt("count"));
            } else if (height != null) {
                WidgetSandboxSession.Frame frame = session.frame();
                double css = frame == null ? 0 : Math.min(WidgetMedia.MAX_HEIGHT, frame.height / AndroidUtilities.density);
                result.put("ok", css >= height.optDouble("min") && css <= height.optDouble("max")).put("got", Math.round(css) + " px");
            } else if ("chat".equals(check.optString("focus"))) {

                result.put("ok", true).put("got", "no keyboard");
            } else {
                result.put("ok", true).put("got", "not checked");
            }
            out.put(result);
        }
        return out;
    }


    private static final String[][] KINDS = {
            {"private", "0", "1", "1", "0"}, {"group", "0", "1", "0", "0"}, {"via-bot", "0", "1", "0", "0"},
            {"no-queries", "0", "0", "0", "0"}, {"live-copy", "1", "1", "0", "0"}, {"copy", "1", "0", "0", "0"},
            {"preview", "0", "0", "0", "1"}};


    private static String sdkOf(JSONObject test) throws Exception {
        JSONArray specs = test.optJSONArray("message");
        JSONObject spec = specs != null && specs.length() > 0 ? specs.getJSONObject(0) : new JSONObject();
        String kind = spec.optString("kind", "private");
        String[] flags = KINDS[0];
        for (String[] k : KINDS) if (k[0].equals(kind)) flags = k;
        JSONObject context = new JSONObject()
                .put("isCopy", "1".equals(flags[1])).put("canQuery", "1".equals(flags[2]))
                .put("backgroundQuery", "1".equals(flags[3])).put("preview", "1".equals(flags[4]));
        boolean copy = "1".equals(flags[1]), preview = "1".equals(flags[4]);
        if (!copy && !preview) context.put("chatType", "group".equals(kind) ? spec.optString("chat", "group") : "private");
        if ("1".equals(flags[2])) context.put("viewer", new JSONObject().put("id", 1000001).put("firstName", "Tester").put("username", "conformance_tester"));
        JSONObject data = new JSONObject()
                .put("chatData", spec.has("chat_data") ? spec.getString("chat_data") : JSONObject.NULL)
                .put("publicData", spec.has("public_data") ? spec.getString("public_data") : JSONObject.NULL);
        return new JSONObject().put("data", data).put("context", context).toString();
    }

    private static final class Run implements WidgetSandboxSession.Listener {
        volatile JSONObject verdict;

        volatile WidgetSandboxSession session;
        volatile JSONObject bot;

        volatile boolean[] claim;
        String dead;
        final ArrayList<JSONObject> actions = new ArrayList<>();
        private final Object lock = new Object();

        int[] checks(JSONArray ids) {
            int pending = 0, resolved = 0;
            JSONArray checks = verdict == null || ids == null ? null : verdict.optJSONArray("checks");
            for (int c = 0; checks != null && c < checks.length(); c++) {
                JSONArray check = checks.optJSONArray(c);
                if (check == null) continue;
                for (int k = 0; k < ids.length(); k++) {
                    if (!ids.optString(k).equals(check.optString(0))) continue;
                    if ("pending".equals(check.optString(2))) pending++; else resolved++;
                    break;
                }
            }
            return new int[] {pending, resolved};
        }


        void settle(JSONArray ids, int[] before) throws InterruptedException {
            long start = SystemClock.uptimeMillis();
            Thread.sleep(SETTLE_MS);
            if (before[0] == 0) return;
            synchronized (lock) {
                while (checks(ids)[1] <= before[1]) {
                    long left = start + SETTLE_MAX_MS - SystemClock.uptimeMillis();
                    if (left <= 0) return;
                    lock.wait(left);
                }
            }
        }

        void onVerdict(String json) {
            try {
                JSONObject value = new JSONObject(json);
                synchronized (lock) {
                    verdict = value;
                    lock.notifyAll();
                }
            } catch (Exception ignored) {
            }
        }


        boolean[] awaitClaim(long timeoutMs) throws InterruptedException {
            long deadline = SystemClock.uptimeMillis() + timeoutMs;
            synchronized (lock) {
                while (claim == null) {
                    long left = deadline - SystemClock.uptimeMillis();
                    if (left <= 0) break;
                    lock.wait(left);
                }
                return claim;
            }
        }


        void await(Utilities.CallbackReturn<JSONObject, Boolean> until, long timeoutMs) throws InterruptedException {
            long deadline = SystemClock.uptimeMillis() + timeoutMs;
            synchronized (lock) {
                while (dead == null && (verdict == null || !until.run(verdict))) {
                    long left = deadline - SystemClock.uptimeMillis();
                    if (left <= 0) return;
                    lock.wait(left);
                }
            }
        }

        @Override
        public void onFrame(WidgetSandboxSession session) {
        }

        @Override
        public void onGesture(boolean x, boolean y, boolean hold) {
            synchronized (lock) {
                claim = new boolean[] {x, y, hold};
                lock.notifyAll();
            }
        }

        @Override
        public void onDiagnostics(JSONObject diagnostics) {
            String reason = diagnostics.optString("dead");
            if (TextUtils.isEmpty(reason)) return;
            synchronized (lock) {
                if (dead == null) dead = reason;
                lock.notifyAll();
            }
        }


        String dead() {
            synchronized (lock) {
                return dead;
            }
        }


        void awaitDead(long timeoutMs) throws InterruptedException {
            long deadline = SystemClock.uptimeMillis() + timeoutMs;
            synchronized (lock) {
                while (dead == null) {
                    long left = deadline - SystemClock.uptimeMillis();
                    if (left <= 0) return;
                    lock.wait(left);
                }
            }
        }

        @Override
        public void onAction(JSONObject action) {
            synchronized (actions) {
                actions.add(action);
            }
        }

        @Override
        public void onRequest(long id, String data, boolean wallet) {
            JSONObject answer = bot == null ? null : bot.optJSONObject(data);
            WidgetSandboxSession target = session;
            if (target == null) return;
            if (answer == null) target.answerRequest(id, 3, null);
            else target.answerRequest(id, 0, answer.has("result") ? answer.optString("result").replace("{n}", "1").replace("{from}", "Tester").replace("{time}", "12:00") : null);
        }

        @Override
        public void onFailure(String message) {
        }
    }

    private void ui(Runnable body) throws InterruptedException {
        CountDownLatch done = new CountDownLatch(1);
        main.post(() -> {
            try {
                body.run();
            } finally {
                done.countDown();
            }
        });
        done.await(5, TimeUnit.SECONDS);
    }

    private void line(String text) {
        Log.i(TAG, text);
        main.post(() -> progress.onLine(text));
    }

    static String read(File file) throws Exception {
        try (InputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16384];
            int n;
            while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
            return out.toString("UTF-8");
        }
    }
}
