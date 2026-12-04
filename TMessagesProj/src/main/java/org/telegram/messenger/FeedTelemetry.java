package org.telegram.messenger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Random;


public final class FeedTelemetry {

    public interface Clock { long now(); }


    public static final class Attribution {
        public final Long id;
        public final int rank;
        public final String role;

        public Attribution(Long id, int rank, String role) {
            this.id = id;
            this.rank = rank;
            this.role = role;
        }

        public Attribution with(String role) { return new Attribution(id, rank, role); }
        @Override public String toString() { return (id == null ? "-" : id.toString()) + "#" + rank + " " + (role == null ? "-" : role); }
        @Override public boolean equals(Object o) { return o instanceof Attribution && o.toString().equals(toString()); }
        @Override public int hashCode() { return toString().hashCode(); }
    }


    public static final class Visit {
        public final Attribution rec;
        public final long groupId, since;
        private final int[] ids;

        public Visit(Attribution rec, int[] ids, long groupId, long since) {
            this.rec = rec;
            this.ids = ids;
            this.groupId = groupId;
            this.since = since;
        }

        public Attribution of(int msgId, long groupId) {
            boolean opened = groupId != 0 && groupId == this.groupId;
            for (int id : ids) opened |= id == msgId;
            return rec.with(opened ? "opened" : "neighbour");
        }
    }


    public static final class Screens {
        private final HashMap<Integer, Object> latest = new HashMap<>();

        public void open(int account, Object screen) { latest.put(account, screen); }
        public void close(int account, Object screen) { if (latest.get(account) == screen) latest.remove(account); }
        public boolean isLatest(int account, Object screen) { return latest.get(account) == screen; }
    }


    public static String linkKind(String url, boolean telegram) {
        if (url == null) return null;
        String scheme = url.indexOf(':') > 0 ? url.substring(0, url.indexOf(':')).toLowerCase() : "", lower = url.toLowerCase();
        if (url.startsWith("@") || scheme.equals("tg")) return "in_app";
        if (!scheme.equals("http") && !scheme.equals("https") && !scheme.equals("tonsite")) return null;
        String host = lower.substring(scheme.length() + 1).replaceFirst("^//", "").split("[/?#:]", 2)[0];
        if (host.equals("telegra.ph") || host.equals("te.legra.ph") || host.equals("graph.org") || host.equals("telegram.org") && lower.matches(".*telegram\\.org/(faq|privacy|blog).*")) return "iv";
        return telegram ? "in_app" : "external";
    }


    public static void keepLowest(HashMap<String, Integer> ids, String key, int id) {
        Integer known = ids.get(key);
        if (known == null || id < known) ids.put(key, id);
    }


    public static float[] albumBounds(float top, float bottom, float photoTop, float photoBottom, float[] rows, int first, int last) {
        float above = 0, shown = 0, below = 0;
        for (int y = 0; y < rows.length; y++) {
            if (y < first) above += rows[y];
            else if (y > last) below += rows[y];
            else shown += rows[y];
        }
        float scale = shown > 0 ? (photoBottom - photoTop) / shown : 0;
        return new float[] {Math.min(top, photoTop - above * scale), Math.max(bottom, photoBottom + below * scale)};
    }


    public static String place(long dialogId, boolean broadcast, boolean comments, boolean bot, boolean saved) {
        if (saved) return "saved";
        if (dialogId > 0) return bot ? "bot" : "chat";
        return broadcast ? "channel" : comments ? "discussion" : "group";
    }


    public static long[] source(boolean channel, long dialogId, int msgId, long fwdChannel, int fwdPost) {
        if (channel) return new long[] {dialogId, msgId};
        return fwdChannel != 0 && fwdPost != 0 ? new long[] {-fwdChannel, fwdPost} : null;
    }


    public static Event forwardHeader(String surface, long dialogId, int msgId, long fwdChannel, int fwdPost, int now, long randomId) {
        if (surface.equals("saved")) return null;
        Event event = new Event(-fwdChannel, 0, fwdPost, "open_channel", null, surface, null, now, randomId);
        event.via = dialogId;
        event.viaMsg = msgId;
        return event;
    }


    static final String NO_SLATE = "-#0 -";


    public static final class Entry {
        public long via;
        public int viaMsg;
        final long dialogId, groupId;
        final int msgId;
        final float top, bottom, height, viewport;
        final Attribution attr;

        Entry(long dialogId, int msgId, long groupId, float top, float bottom, float height, float viewport, Attribution attr) {
            this.dialogId = dialogId;
            this.msgId = msgId;
            this.groupId = groupId;
            this.top = top;
            this.bottom = bottom;
            this.height = height;
            this.viewport = viewport;
            this.attr = attr;
        }


        String key() { return dialogId + ":" + (groupId != 0 ? "g" + groupId : msgId); }
    }


    public static Entry inView(long dialogId, int msgId, long groupId, float top, float bottom, float viewTop, float viewBottom, Attribution attr) {
        float viewport = viewBottom - viewTop, from = Math.max(top, viewTop), to = Math.min(bottom, viewBottom);
        if (viewport <= 0 || from >= to || to - from < Math.min(bottom - top, viewport) / 2) return null;
        return new Entry(dialogId, msgId, groupId, from - top, to - top, bottom - top, viewport, attr);
    }


    public static final class Metric {
        public long via;
        public int viaMsg;
        public final long dialogId, viewId;
        public final int msgId, inView, active, height, seen;
        public final Attribution attr;
        public final String surface;
        public int eventTime;

        Metric(long dialogId, int msgId, long viewId, int inView, int active, int height, int seen, Attribution attr, String surface) {
            this.dialogId = dialogId;
            this.msgId = msgId;
            this.viewId = viewId;
            this.inView = inView;
            this.active = active;
            this.height = height;
            this.seen = seen;
            this.attr = attr;
            this.surface = surface;
        }

        @Override public String toString() {
            return msgId + " " + inView + "/" + active + "ms " + height + "/" + seen + "\u2030 " + surface + " " + (attr != null ? attr : NO_SLATE);
        }
    }


    public static final class Reads {
        public interface Sink { void add(Metric metric); }

        static final long GRACE = 300, MIN = 300, ACTIVE = 15_000, CAP = 300_000;
        private static final Random random = new Random();
        private final Clock clock;
        private final String surface;
        private final Sink sink;
        private final HashMap<String, Phase> phases = new HashMap<>();
        private List<Entry> visible = new ArrayList<>();
        private boolean active;
        private long lastActivity;

        public Reads(Clock clock, String surface, Sink sink) {
            this.clock = clock;
            this.surface = surface;
            this.sink = sink;
            lastActivity = clock.now();
        }

        private final class Phase {
            final Entry first;
            final long viewId = random.nextLong(), start;
            long total, activeTime, lastTick, graceStart;
            boolean parked;
            final ArrayList<float[]> seenParts = new ArrayList<>();
            float height, viewport;

            float partTop = Float.MAX_VALUE, partBottom, lastTop, lastBottom;
            long partStart;

            Phase(Entry entry, long now) {
                first = entry;
                start = lastTick = partStart = now;
                see(entry, now);
            }


            void see(Entry e, long now) {
                if (partBottom > 0 && (e.top > lastBottom || e.bottom < lastTop)) {
                    if (now - partStart >= MIN) seenParts.add(new float[] {partTop, partBottom});
                    partTop = Float.MAX_VALUE;
                    partBottom = 0;
                    partStart = now;
                }
                partTop = Math.min(partTop, lastTop = e.top);
                partBottom = Math.max(partBottom, lastBottom = e.bottom);
                height = e.height;
                viewport = e.viewport;
            }


            void accrue(long now) {
                if (lastTick < 0 || parked) return;
                total += now - lastTick;
                activeTime += Math.max(0, Math.min(now, lastActivity + ACTIVE) - lastTick);
                lastTick = now;
            }

            Metric metric() {
                if (total < MIN) return null;
                ArrayList<float[]> parts = new ArrayList<>(seenParts);
                parts.add(new float[] {partTop, partBottom});
                int seen = Math.round(union(parts, height) / height * 1000);
                Metric m = new Metric(first.dialogId, first.msgId, viewId, (int) Math.min(total, CAP), (int) Math.min(activeTime, CAP),
                    Math.round(height / viewport * 1000), seen, first.attr, surface);
                m.via = first.via;
                m.viaMsg = first.viaMsg;
                return m;
            }
        }


        static float union(List<float[]> parts, float height) {
            java.util.Collections.sort(parts, (a, b) -> Float.compare(a[0], b[0]));
            float total = 0, end = 0;
            for (float[] p : parts) {
                float top = Math.max(p[0], end), bottom = Math.min(p[1], height);
                if (bottom > top) total += bottom - top;
                end = Math.max(end, bottom);
            }
            return total;
        }


        public boolean idle() { return phases.isEmpty(); }

        public void update(List<Entry> entries) {
            visible = entries;
            if (!active) return;
            long now = clock.now();
            HashSet<String> keys = new HashSet<>();
            for (Entry e : entries) keys.add(e.key());
            for (Phase p : phases.values()) {
                if (p.lastTick >= 0 && !keys.contains(p.first.key())) {
                    p.accrue(now);
                    p.lastTick = -1;
                    p.graceStart = now;
                }
            }
            for (Entry e : entries) {
                Phase p = phases.get(e.key());
                if (p != null && !java.util.Objects.equals(p.first.attr, e.attr)) {
                    end(p, now);
                    p = null;
                }
                if (p == null) {
                    phases.put(e.key(), new Phase(e, now));
                } else {
                    if (p.lastTick < 0) p.lastTick = now;
                    p.see(e, now);
                }
            }
        }

        public void userActivity() {
            long now = clock.now();
            for (Phase p : phases.values()) p.accrue(now);
            lastActivity = now;

            if (active) for (Entry e : visible) if (phases.get(e.key()) != null && phases.get(e.key()).parked) phases.put(e.key(), new Phase(e, now));
        }

        public void setActive(boolean value) {
            if (active == value) return;
            active = value;
            if (!value) {
                endAll();
                return;
            }
            lastActivity = clock.now();
            update(visible);
        }

        public void tick() {
            long now = clock.now();
            for (Phase p : new ArrayList<>(phases.values())) {
                boolean capped = !p.parked && p.lastTick >= 0 && now - p.start >= CAP;
                if (capped || p.lastTick < 0 && now - p.graceStart >= GRACE) end(p, now);
                if (!capped) continue;

                for (Entry e : visible) {
                    if (!e.key().equals(p.first.key())) continue;
                    p.parked = now - lastActivity > ACTIVE;
                    p.lastTick = now;
                    phases.put(e.key(), p.parked ? p : new Phase(e, now));
                }
            }
        }

        public void endAll() {
            long now = clock.now();
            for (Phase p : new ArrayList<>(phases.values())) end(p, now);
        }

        private void end(Phase p, long now) {
            p.accrue(now);
            p.lastTick = -1;
            phases.remove(p.first.key());
            Metric m = p.parked ? null : p.metric();
            if (m != null) sink.add(m);
        }
    }


    public static final class ListViews {
        public interface Sink { void add(long dialogId, int msgId, long start, long end); }

        static final long STILL = 2000;
        private final Clock clock;
        private final HashSet<String> sent;
        private final Sink sink;
        private HashMap<String, long[]> rows = new LinkedHashMap<>();

        public ListViews(Clock clock, HashSet<String> sent, Sink sink) {
            this.clock = clock;
            this.sent = sent;
            this.sink = sink;
        }


        public void still(List<long[]> rows) {
            long now = clock.now();
            HashMap<String, long[]> next = new LinkedHashMap<>();
            for (long[] row : rows) {
                long[] was = this.rows.remove(row[0] + ":" + row[1]);
                if (was != null && was[2] != row[2]) end(was, now);
                next.put(row[0] + ":" + row[1], was != null && was[2] == row[2] ? was : new long[] {row[0], row[1], row[2], now});
            }
            moved();
            this.rows = next;
        }

        public void moved() {
            long now = clock.now();
            for (long[] row : rows.values()) end(row, now);
            rows = new LinkedHashMap<>();
        }

        private void end(long[] row, long now) {
            if (now - row[3] >= STILL && sent.add(row[0] + ":" + row[1])) sink.add(row[0], (int) row[1], row[3], now);
        }
    }


    public static final class SameLink {
        private String url;
        private long at;

        public boolean repeat(String url, long now) {
            if (url != null && url.equals(this.url) && now - at < 1000) return true;
            this.url = url;
            at = now;
            return false;
        }
    }


    public static final class PendingLink {
        private Object key;
        private Runnable action;

        public void hold(Object key, Runnable action) {
            this.key = key;
            this.action = action;
        }

        public void opened(Object key) {
            Runnable action = this.action;
            if (action == null || !key.equals(this.key)) return;
            this.action = null;
            action.run();
        }


        public void left() {
            if (key instanceof String) action = null;
        }
    }


    public static final class Timed {
        public interface Sink { void end(Event event, Integer duration); }
        static final long HOLD = 3_600_000;

        private final Clock clock;
        private final Sink sink;
        public Event event;
        public long start;
        private boolean media, seen, wasActive;
        private Object cover;

        public Timed(Clock clock, Sink sink) {
            this.clock = clock;
            this.sink = sink;
        }


        public void begin(Event event, boolean media, boolean viewer) {
            end();
            this.event = event;
            start = clock.now();
            this.media = media;
            seen = media && viewer;
            cover = null;
            wasActive = true;
        }


        public void tick(boolean visible, boolean active, boolean viewer, Object top) {
            boolean due = event != null && clock.now() - start >= HOLD;
            if (event != null && (!visible || due)) seen = true;
            if (event != null && !visible && cover == null) cover = top;
            boolean moved = cover != null && top != cover;
            if (event != null && seen && (due || (media ? !viewer : active && !wasActive || moved))) end();
            wasActive = active;
        }


        public void touch(long downTime) {
            if (event != null && !(media && seen) && downTime >= start + 1000) end();
        }

        public void end() {
            if (event == null) return;
            Event e = event;
            event = null;
            sink.end(e, seen ? (int) (clock.now() - start) : null);
        }


        public void close() {
            seen &= media;
            end();
        }
    }


    public static final class Event {

        public static final String LIKE = "feed.likePost", DISLIKE = "feed.dislikePost";
        public final long dialogId, accessHash, randomId;
        public final int msgId;
        public final String surface;
        public final Attribution attr;
        public String action, kind;
        public Integer duration;
        public int eventTime;
        public long via;
        public int viaMsg;

        public Event(long dialogId, long accessHash, int msgId, String action, String kind, String surface, Attribution attr, int eventTime, long randomId) {
            this.dialogId = dialogId;
            this.accessHash = accessHash;
            this.msgId = msgId;
            this.action = action;
            this.kind = kind;
            this.surface = surface;
            this.attr = attr;
            this.eventTime = eventTime;
            this.randomId = randomId;
        }

        public boolean isCall() { return action.equals(LIKE) || action.equals(DISLIKE); }

        @Override public String toString() {
            return action + (kind != null ? "(" + kind + ")" : "") + " " + -dialogId + ":" + msgId + " " + surface
                + " " + (attr != null ? attr : NO_SLATE) + (duration != null ? " " + duration + "ms" : "");
        }

        String encode() {
            return dialogId + "\t" + accessHash + "\t" + msgId + "\t" + action + "\t" + kind + "\t" + surface + "\t" + (attr == null ? "null\t0\tnull" : attr.id + "\t" + attr.rank + "\t" + attr.role)
                + "\t" + duration + "\t" + eventTime + "\t" + randomId + "\t" + via + "\t" + viaMsg;
        }

        static Event decode(String line) {
            String[] f = line.split("\t");
            Long id = f[6].equals("null") ? null : Long.valueOf(f[6]);
            Event e = new Event(Long.parseLong(f[0]), Long.parseLong(f[1]), Integer.parseInt(f[2]), f[3], nul(f[4]), f[5],
                id == null && f[8].equals("null") ? null : new Attribution(id, Integer.parseInt(f[7]), nul(f[8])), Integer.parseInt(f[10]), Long.parseLong(f[11]));
            e.duration = f[9].equals("null") ? null : Integer.valueOf(f[9]);
            e.via = Long.parseLong(f[12]);
            e.viaMsg = Integer.parseInt(f[13]);
            return e;
        }

        private static String nul(String s) { return s.equals("null") ? null : s; }
    }


    public static final int MAX_CALL = 100;


    public static <T> List<List<T>> calls(List<T> items) {
        ArrayList<List<T>> calls = new ArrayList<>();
        for (int i = 0; i < items.size(); i += MAX_CALL) calls.add(items.subList(i, Math.min(items.size(), i + MAX_CALL)));
        return calls;
    }


    public static final class Outbox {

        public static final int ACCEPTED = -1, DENIED = -2, REFUSED = -3, RETRY = -4, NO_ANSWER = -5;
        static final int MAX_AGE = 3600;
        static final long ANSWER_TIMEOUT = 60_000;

        public interface Done { void done(int result); }


        public interface Env {
            void post(Runnable r, long delayMs);
            void cancel(Runnable r);
            int wallSeconds();

            Runnable send(List<Event> batch, Done done);
            String load();
            void save(String data);
            void log(String text);
        }

        private final Env env;
        private final long batchDelay, retryDelay;
        private final ArrayList<Event> events = new ArrayList<>();
        private final HashMap<Long, Integer> refusals = new HashMap<>();
        private final Runnable flush = this::flush;
        private boolean loaded, sending, timer, cuttable;
        private int failures, batchLimit = MAX_CALL, generation;

        private Event held;

        public Outbox(Env env, long batchDelay, long retryDelay) {
            this.env = env;
            this.batchDelay = batchDelay;
            this.retryDelay = retryDelay;
        }


        public static int classify(String error, int code, boolean accepted) {
            if (error == null) return accepted ? ACCEPTED : REFUSED;
            if (error.equals("ACCESS_DENIED")) return DENIED;
            if (code == 420) {
                try {
                    return Math.max(0, Integer.parseInt(error.substring(error.lastIndexOf('_') + 1)));
                } catch (NumberFormatException ignore) {}
            }
            if (code < 0 || code >= 500 || error.contains("TIMEOUT") || error.equals("ENGINE_SWITCHED") || error.equals("TL_VERIFICATION_ERROR")) return RETRY;
            return REFUSED;
        }


        public void hold(Event event) {
            load();
            held = event;
            save();
        }

        public void enqueue(Event event) {
            load();
            if (held != null && held.randomId == event.randomId) held = null;
            events.add(event);
            save();

            if (cuttable) {
                env.cancel(flush);
                timer = false;
                cuttable = false;
            }
            schedule(batchDelay);
        }

        public void resume() { schedule(0); }

        public int size() { return events.size(); }

        private void load() {
            if (loaded) return;
            loaded = true;
            ArrayList<Event> saved = new ArrayList<>();
            boolean changed = false;
            for (String raw : env.load().split("\n")) {
                String line = raw.trim();
                if (line.isEmpty()) continue;
                try {
                    boolean wasHeld = line.startsWith("~");
                    Event e = Event.decode(wasHeld ? line.substring(1) : line);
                    saved.add(e);
                    changed |= wasHeld;
                } catch (RuntimeException e) {
                    env.log("The event outbox has an unreadable line, dropped");
                    changed = true;
                }
            }
            events.addAll(0, saved);
            if (changed) save();
        }

        private void save() {
            StringBuilder data = new StringBuilder();
            for (Event e : events) data.append(e.encode()).append('\n');
            if (held != null) data.append('~').append(held.encode()).append('\n');
            env.save(data.toString());
        }

        private void schedule(long delay) {
            if (timer || sending) return;
            timer = true;
            env.post(flush, delay);
        }

        private void flush() {
            timer = cuttable = false;
            if (sending) return;
            load();
            int now = env.wallSeconds(), size = events.size();
            for (java.util.Iterator<Event> it = events.iterator(); it.hasNext(); ) {
                Event e = it.next();
                if (now - e.eventTime - (e.duration != null ? e.duration / 1000 : 0) < MAX_AGE) continue;
                env.log("reportFeedEvents: " + e + " dropped, too old");
                it.remove();
                refusals.remove(e.randomId);
            }
            if (events.size() < size) save();
            if (events.isEmpty()) return;

            ArrayList<Event> clean = new ArrayList<>(), refused = new ArrayList<>();
            for (Event e : events) (refusals.containsKey(e.randomId) ? refused : clean).add(e);
            events.clear();
            events.addAll(clean);
            events.addAll(refused);
            int n = clean.isEmpty() ? 1 : Math.min(batchLimit, clean.size());
            for (int i = 0; i < n; i++) if (events.get(i).isCall()) n = Math.max(1, i);
            List<Event> batch = new ArrayList<>(events.subList(0, n));
            sending = true;
            int sent = ++generation;
            Runnable cancel = env.send(batch, result -> done(sent, batch, result));
            env.post(() -> {
                if (sent == generation && sending && cancel != null) cancel.run();
                done(sent, batch, NO_ANSWER);
            }, ANSWER_TIMEOUT);
        }

        private void done(int sent, List<Event> batch, int result) {
            if (sent != generation || !sending) return;
            sending = false;
            int n = batch.size();
            if (result == ACCEPTED || result == DENIED) {
                if (result == DENIED) env.log("reportFeedEvents(" + n + "): access denied, dropped");
                events.subList(0, n).clear();
                for (Event e : batch) refusals.remove(e.randomId);
                save();
                batchLimit = MAX_CALL;
                failures = 0;
                if (!events.isEmpty()) schedule(0);
                return;
            }
            if (result >= 0) {
                env.log("reportFeedEvents(" + n + "): flood wait " + result + " s");
                schedule(Math.max(result * 1000L, retryDelay));
                return;
            }
            env.log("reportFeedEvents(" + n + "): " + (result == NO_ANSWER ? "no answer in 60 s" : result == REFUSED ? "refused" : "failed") + ", retrying");
            if (result == REFUSED && n > 1) {
                batchLimit = n / 2;
                schedule(0);
                return;
            }
            if (result == REFUSED) {
                Event e = events.remove(0);
                Integer before = refusals.remove(e.randomId);
                int refused = before == null ? 1 : before + 1;
                if (refused < 3) {
                    events.add(e);
                    refusals.put(e.randomId, refused);
                } else {
                    env.log("reportFeedEvents(1): dropped (refused alone 3 times)");
                }
                save();
                batchLimit = MAX_CALL;
                for (Event other : events) {
                    if (!refusals.containsKey(other.randomId)) {
                        schedule(0);
                        return;
                    }
                }
            }

            if (result != NO_ANSWER) failures = Math.min(failures + 1, 8);
            cuttable = result == REFUSED;
            schedule(result == NO_ANSWER ? retryDelay : retryDelay << (failures - 1));
        }
    }


    public static final class InFlight {
        private final ArrayList<int[]> requests = new ArrayList<>();

        public void add(int account, int token, int cancelAt) { requests.add(new int[] {account, token, cancelAt}); }
        public void answered(int account, int token) { take(account, token, false, 0); }

        public List<int[]> take(int account, int token) { return take(account, token, false, 0); }

        public List<int[]> due(int now) { return take(0, 0, true, now); }

        public List<int[]> dropped(int account) { return take(account, 0, true, 0); }

        private List<int[]> take(int account, int token, boolean reads, int now) {
            ArrayList<int[]> taken = new ArrayList<>();
            for (int[] r : new ArrayList<>(requests)) {
                if (reads && r[2] == 0) continue;
                if (now != 0 ? r[2] > now : r[0] != account || token != 0 && r[1] != token) continue;
                taken.add(r);
                requests.remove(r);
            }
            return taken;
        }
    }
}
