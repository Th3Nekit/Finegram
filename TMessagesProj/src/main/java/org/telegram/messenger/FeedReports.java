package org.telegram.messenger;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.view.View;

import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.RequestDelegate;
import org.telegram.tgnet.TLMethod;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.INavigationLayout;
import org.telegram.ui.BubbleActivity;
import org.telegram.ui.Components.ForegroundDetector;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.MainTabsActivity;
import org.telegram.ui.PhotoViewer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;

public final class FeedReports {

    public static boolean isVisible(BaseFragment screen) {
        Activity activity = screen == null ? null : screen.getParentActivity();
        return !(activity instanceof BubbleActivity ? ApplicationLoader.externalInterfacePaused : ApplicationLoader.mainInterfacePaused) && !isCovered(screen);
    }

    public static boolean isOnView(BaseFragment screen) {
        if (screen.getParentLayout() != null) for (BaseFragment f : screen.getParentLayout().getFragmentStack()) {
            if (f instanceof MainTabsActivity && ((MainTabsActivity) f).getCurrentVisibleFragment() == screen) return isVisible(f) && !hasDialog(screen);
        }
        return isVisible(screen);
    }

    public static boolean isCovered(BaseFragment screen) {
        INavigationLayout layout = screen == null ? null : screen.getParentLayout();
        LaunchActivity app = screen != null && screen.getParentActivity() instanceof LaunchActivity ? (LaunchActivity) screen.getParentActivity() : null;
        INavigationLayout layers = app != null ? app.getLayersActionBarLayout() : null;
        INavigationLayout sheet = app == null || app.sheetFragmentsStack.isEmpty() ? null : app.sheetFragmentsStack.get(app.sheetFragmentsStack.size() - 1);
        return layout == null || layout.getSafeLastFragment() != screen || BaseFragment.hasSheets(screen) || hasDialog(screen) || SharedConfig.isWaitingForPasscodeEnter
            || layers != null && layers != layout && layers.getLastFragment() != null || sheet != null && sheet != layout
            || PhotoViewer.hasInstance() && PhotoViewer.getInstance().isVisible();
    }

    public static int now(int account) {
        return ConnectionsManager.getInstance(account).getCurrentTime();
    }

    public static Object top(BaseFragment screen) {
        LaunchActivity app = screen != null && screen.getParentActivity() instanceof LaunchActivity ? (LaunchActivity) screen.getParentActivity() : null;
        if (app != null && !app.sheetFragmentsStack.isEmpty()) return app.sheetFragmentsStack.get(app.sheetFragmentsStack.size() - 1).getLastFragment();
        INavigationLayout layers = app != null ? app.getLayersActionBarLayout() : null;
        if (layers != null && layers.getLastFragment() != null) return layers.getLastFragment();
        return screen != null && screen.getParentLayout() != null ? screen.getParentLayout().getSafeLastFragment() : null;
    }

    public static boolean hasDialog(BaseFragment screen) {
        return screen.getVisibleDialog() != null && screen.getVisibleDialog().isShowing();
    }

    public static boolean isHalfOnScreen(View view) {
        if (view == null || !view.isShown() || view.getWidth() <= 0) return false;
        float alpha = 1;
        for (View v = view; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) alpha *= v.getAlpha();
        int[] at = new int[2];
        view.getLocationInWindow(at);
        return alpha >= .5f && Math.min(at[0] + view.getWidth(), view.getRootView().getWidth()) - Math.max(at[0], 0) >= view.getWidth() / 2f;
    }

    private static final FeedTelemetry.Screens screens = new FeedTelemetry.Screens();
    private static long backgroundSince, longAwayEnded;

    static {
        if (ForegroundDetector.getInstance() != null) ForegroundDetector.getInstance().addListener(new ForegroundDetector.Listener() {
            @Override public void onBecameBackground() { backgroundSince = SystemClock.elapsedRealtime(); }
            @Override public void onBecameForeground() {
                long now = SystemClock.elapsedRealtime();
                if (backgroundSince != 0 && now - backgroundSince > 5 * 60 * 1000) longAwayEnded = now;
                backgroundSince = 0;
            }
        });
    }

    public static FeedTelemetry.Visit newVisit(FeedTelemetry.Attribution rec, int[] ids, long groupId) {
        return new FeedTelemetry.Visit(rec, ids, groupId, SystemClock.elapsedRealtime());
    }

    public static void openChat(int account, Object screen) {
        screens.open(account, screen);
    }

    public static void closeChat(int account, Object screen) {
        screens.close(account, screen);
    }

    public static boolean isVisitOn(int account, Object screen, FeedTelemetry.Visit visit) {
        return screens.isLatest(account, screen) && longAwayEnded <= visit.since;
    }

    public static final class Reads implements FeedTelemetry.Reads.Sink {
        public final FeedTelemetry.Reads tracker;
        private final int account;
        private final String owner;
        private final ArrayList<FeedTelemetry.Metric> pending = new ArrayList<>();
        private final Runnable flush = this::flush;

        public Reads(int account, String surface) {
            this.account = account;
            owner = owner(account);
            tracker = new FeedTelemetry.Reads(SystemClock::uptimeMillis, surface, this);
        }

        @Override public void add(FeedTelemetry.Metric metric) {
            metric.eventTime = now(account);
            if (pending.isEmpty()) AndroidUtilities.runOnUIThread(flush, 1000);
            pending.add(metric);
        }

        public void finish() {
            tracker.setActive(false);
            flush();
        }

        private void flush() {
            AndroidUtilities.cancelRunOnUIThread(flush);
            int now = (int) (SystemClock.elapsedRealtime() / 1000);
            cancel(inFlight.due(now));
            LinkedHashMap<String, ArrayList<FeedTelemetry.Metric>> byPeer = new LinkedHashMap<>();
            HashMap<String, TLGen_InputPeer> peers = new HashMap<>();
            for (FeedTelemetry.Metric m : pending) {
                TLGen_InputPeer peer = peer(account, m.dialogId, 0, m.via, m.viaMsg);
                if (peer == null) continue;
                String key = m.dialogId + (peer instanceof TLGen_InputPeer_inputPeerChannelFromMessage ? "/" + m.via + ":" + m.viaMsg : "");
                if (!byPeer.containsKey(key)) byPeer.put(key, new ArrayList<>());
                byPeer.get(key).add(m);
                peers.put(key, peer);
            }
            pending.clear();
            for (String key : byPeer.keySet()) for (List<FeedTelemetry.Metric> call : FeedTelemetry.calls(byPeer.get(key))) {
                TLMethod_messages_reportReadMetrics req = new TLMethod_messages_reportReadMetrics();
                req.peer = peers.get(key);
                req.metrics = new ArrayList<>();
                for (FeedTelemetry.Metric m : call) {
                    TLGen_InputMessageReadMetric t = new TLGen_InputMessageReadMetric();
                    t.msg_id = m.msgId;
                    t.view_id = m.viewId;
                    t.time_in_view_ms = m.inView;
                    t.active_time_in_view_ms = m.active;
                    t.height_to_viewport_ratio_permille = m.height;
                    t.seen_range_ratio_permille = m.seen;
                    t.flags = 8 | 16;
                    t.surface = m.surface;
                    t.event_time = m.eventTime;
                    if (m.attr != null) {
                        t.flags |= (m.attr.role != null ? 4 : 0) | (m.attr.id != null ? 1 | 2 : 0);
                        t.recommendation_id = m.attr.id != null ? m.attr.id : 0;
                        t.recommendation_rank = m.attr.rank;
                        t.recommendation_role = m.attr.role;
                    }
                    req.metrics.add(t);
                }
                sendAs(owner, account, req, (response, error) -> {}, ConnectionsManager.RequestFlagFailOnServerErrors, now + 3600);
            }
        }
    }

    private static final HashMap<Integer, HashSet<String>> listViewsSent = new HashMap<>();

    public static FeedTelemetry.ListViews listViews(int account) {
        if (!listViewsSent.containsKey(account)) listViewsSent.put(account, new HashSet<>());
        return new FeedTelemetry.ListViews(SystemClock::uptimeMillis, listViewsSent.get(account), (dialogId, msgId, start, end) -> {
            TLGen_Chat chat = MessagesController.getInstance(account).getChat(-dialogId);
            FeedTelemetry.Event e = new FeedTelemetry.Event(dialogId, chat != null && !chat.min ? chat.access_hash : 0, msgId, "list_view", null, "chat_list", null,
                now(account) - (int) ((SystemClock.uptimeMillis() - start) / 1000), Utilities.random.nextLong());
            e.duration = (int) (end - start);
            event(account, e);
        });
    }

    private static final DispatchQueue queue = new DispatchQueue("feedEvents");
    private static final HashMap<String, FeedTelemetry.Outbox> outboxes = new HashMap<>();

    public static void event(int account, FeedTelemetry.Event event) {
        enqueue(owner(account), event);
    }

    private static final HashMap<Long, Runnable> answers = new HashMap<>();

    public static void event(int account, FeedTelemetry.Event event, Runnable answered) {
        String owner = owner(account);
        if (owner == null) return;
        queue.postRunnable(() -> {
            answers.put(event.randomId, answered);
            outbox(owner).enqueue(event);
        });
    }

    private static void enqueue(String owner, FeedTelemetry.Event event) {
        if (owner != null) queue.postRunnable(() -> outbox(owner).enqueue(event));
    }

    public static String mediaKind(MessageObject item) {
        return item.isSticker() || item.isAnimatedSticker() ? null : item.isRoundVideo() ? "round" : item.isGif() ? "gif" : item.isVideo() ? "video"
            : item.isVoice() ? "voice" : item.getDocument() != null ? "document" : "photo";
    }

    public static final FeedTelemetry.PendingLink pendingLink = new FeedTelemetry.PendingLink();

    private static FeedTelemetry.Event ivEvent;
    private static String ivUrl;

    public static FeedTelemetry.Timed timed(int account) {
        String owner = owner(account);
        return new FeedTelemetry.Timed(SystemClock::uptimeMillis, (event, duration) -> {
            if (event == ivEvent) ivEvent = null;
            event.duration = duration;
            enqueue(owner, event);
        });
    }

    public static void hold(int account, FeedTelemetry.Event event, String url) {
        ivEvent = url != null ? event : null;
        ivUrl = url;
        String owner = owner(account);
        FeedTelemetry.Event copy = FeedTelemetry.Event.decode(event.encode());
        if (owner != null) queue.postRunnable(() -> outbox(owner).hold(copy));
    }

    public static void instantViewAnswered(String url, boolean shown) {
        if (ivEvent == null || !url.equals(ivUrl)) return;
        ivUrl = null;
        if (shown) return;
        ivEvent.action = "open_link";
        ivEvent.kind = "external";
    }

    private static final FeedTelemetry.InFlight inFlight = new FeedTelemetry.InFlight();

    private static int sendAs(String owner, int account, TLMethod<?> req, RequestDelegate done, int flags, int cancelAt) {
        if (owner == null || !owner.equals(owner(account))) return 0;
        int[] token = {0};
        token[0] = ConnectionsManager.getInstance(account).sendRequestSync(req, (response, error) -> {
            AndroidUtilities.runOnUIThread(() -> inFlight.answered(account, token[0]));
            done.run(response, error);
        }, null, null, flags, ConnectionsManager.DEFAULT_DATACENTER_ID, ConnectionsManager.ConnectionTypeGeneric, true);
        inFlight.add(account, token[0], cancelAt);
        return token[0];
    }

    private static void cancel(List<int[]> requests) {
        for (int[] r : requests) ConnectionsManager.getInstance(r[0]).cancelRequest(r[1], false);
    }

    private static void cancelSent(int account, int token) {
        cancel(inFlight.take(account, token));
    }

    public static void connectionChanged(int account, int state) {
        if (state != ConnectionsManager.ConnectionStateConnected && state != ConnectionsManager.ConnectionStateUpdating) cancel(inFlight.dropped(account));
    }

    public static void loggedOut(int account) {
        cancelSent(account, 0);
    }

    public static void resume(int account) {
        String owner = owner(account);
        if (owner != null) queue.postRunnable(() -> outbox(owner).resume());
    }

    private static String owner(int account) {
        UserConfig config = UserConfig.getInstance(account);
        return config.isClientActivated() ? config.getClientUserId() + (ConnectionsManager.getInstance(account).isTestBackend() ? "t" : "") : null;
    }

    private static TLGen_InputPeer peer(int account, long dialogId, long accessHash, long via, int viaMsg) {
        TLGen_Chat chat = accessHash != 0 ? null : MessagesController.getInstance(account).getChat(-dialogId);
        if (chat != null && !chat.min && chat.access_hash != 0) accessHash = chat.access_hash;
        if (accessHash != 0) {
            TLGen_InputPeer_inputPeerChannel peer = new TLGen_InputPeer_inputPeerChannel();
            peer.channel_id = -dialogId;
            peer.access_hash = accessHash;
            return peer;
        }
        TLGen_InputPeer in = via != 0 ? MessagesController.getInstance(account).getInputPeer(via) : null;
        if (in != null && !(in instanceof TLGen_InputPeer_inputPeerEmpty)) {
            TLGen_InputPeer_inputPeerChannelFromMessage peer = new TLGen_InputPeer_inputPeerChannelFromMessage();
            peer.peer = in;
            peer.msg_id = viaMsg;
            peer.channel_id = -dialogId;
            return peer;
        }
        return null;
    }

    private static FeedTelemetry.Outbox outbox(String owner) {
        if (outboxes.get(owner) == null) outboxes.put(owner, new FeedTelemetry.Outbox(new Env(owner), 1000, 2000));
        return outboxes.get(owner);
    }

    private static final class Env implements FeedTelemetry.Outbox.Env {
        private final String owner;

        Env(String owner) { this.owner = owner; }

        private static SharedPreferences prefs() { return ApplicationLoader.applicationContext.getSharedPreferences("feed_events", Context.MODE_PRIVATE); }

        @Override public void post(Runnable r, long delayMs) { queue.postRunnable(r, delayMs); }
        @Override public void cancel(Runnable r) { queue.cancelRunnable(r); }
        @Override public int wallSeconds() {
            int account = UserConfig.selectedAccount;
            for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) if (owner.equals(owner(a))) account = a;
            return now(account);
        }
        @Override public String load() { return prefs().getString("outbox" + owner, ""); }
        @Override public void save(String data) { prefs().edit().putString("outbox" + owner, data).apply(); }
        @Override public void log(String text) {}

        @Override public Runnable send(List<FeedTelemetry.Event> batch, FeedTelemetry.Outbox.Done done) {
            int account = -1;
            for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) if (owner.equals(owner(a))) account = a;
            if (account < 0) {
                queue.postRunnable(() -> done.done(FeedTelemetry.Outbox.RETRY), 0);
                return null;
            }
            TLMethod_messages_reportFeedEvents events = new TLMethod_messages_reportFeedEvents();
            TLMethod<?> req = events;
            for (FeedTelemetry.Event e : batch) {
                TLGen_InputPeer peer = peer(account, e.dialogId, e.accessHash, e.via, e.viaMsg);
                if (peer == null) {
                    queue.postRunnable(() -> done.done(FeedTelemetry.Outbox.REFUSED), 0);
                    return null;
                }
                if (e.isCall()) {
                    TLMethod_feed_likePost like = new TLMethod_feed_likePost();
                    TLMethod_feed_dislikePost dislike = new TLMethod_feed_dislikePost();
                    like.peer = dislike.peer = peer;
                    like.msg_id = dislike.msg_id = e.msgId;
                    req = e.action.equals(FeedTelemetry.Event.LIKE) ? like : dislike;
                    break;
                }
                TLGen_InputFeedEvent t = new TLGen_InputFeedEvent();
                t.peer = peer;
                t.msg_id = e.msgId;
                t.action = e.action;
                t.surface = e.surface;
                t.flags = 32 | 64;
                if (e.attr != null) {
                    t.flags |= (e.attr.role != null ? 4 : 0) | (e.attr.id != null ? 1 | 2 : 0);
                    t.recommendation_id = e.attr.id != null ? e.attr.id : 0;
                    t.recommendation_rank = e.attr.rank;
                    t.recommendation_role = e.attr.role;
                }
                if (e.kind != null) {
                    t.flags |= 8;
                    t.kind = e.kind;
                }
                if (e.duration != null) {
                    t.flags |= 16;
                    t.duration_ms = e.duration;
                }
                t.event_time = e.eventTime;
                t.random_id = e.randomId;
                events.events.add(t);
            }
            TLMethod<?> request = req;
            int slot = account;
            int[] token = {0};
            AndroidUtilities.runOnUIThread(() -> {
                token[0] = sendAs(owner, slot, request, (response, error) -> {
                    int result = FeedTelemetry.Outbox.classify(error != null ? error.text : null, error != null ? error.code : 0, TLGen_Bool.boolTrue.is(response));
                    queue.postRunnable(() -> {
                        done.done(result);
                        if (result == FeedTelemetry.Outbox.RETRY || result >= 0) return;
                        for (FeedTelemetry.Event e : batch) {
                            Runnable answered = answers.remove(e.randomId);
                            if (answered != null) AndroidUtilities.runOnUIThread(answered);
                        }
                    }, 0);
                }, ConnectionsManager.RequestFlagFailOnServerErrors, 0);
                if (token[0] == 0) queue.postRunnable(() -> done.done(FeedTelemetry.Outbox.RETRY), 0);
            });
            return () -> AndroidUtilities.runOnUIThread(() -> {
                if (token[0] != 0) cancelSent(slot, token[0]);
            });
        }
    }
}
