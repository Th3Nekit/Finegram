package org.telegram.utils.twidget;

import android.content.Context;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.Components.WidgetSandboxPlayer;


public final class WidgetSandboxMessage implements WidgetSandboxSession.Listener {

    public interface Events {
        void onDiagnostics(WidgetSandboxMessage message, JSONObject diagnostics);


        void onAction(WidgetSandboxMessage message, JSONObject action);

        void onFailure(WidgetSandboxMessage message, String error);


        default void onEngineDied(WidgetSandboxMessage message, boolean restart) {
            if (restart) message.activate();
        }


        default void onResized(WidgetSandboxMessage message) {}


        default void onLoadedFrame(WidgetSandboxMessage message) {}


        default void onStorageCommit(WidgetSandboxMessage message, String area, JSONObject values) {}


        default void onRequest(WidgetSandboxMessage message, long id, String data, boolean wallet) {}


        default void onWallet(WidgetSandboxMessage message, long id, JSONObject call) {}


        default void onCopyText(WidgetSandboxMessage message, String text) {}


        default void onWatchPublicData(WidgetSandboxMessage message) {}
    }

    public static final int PLACEHOLDER_DP = 160;

    public final int index;
    public final String file;
    public final String title;
    private final String html;
    private final Context context;
    private final int cpuMultiplier;
    private Events events;
    private WidgetSandboxSession session;
    private WidgetSandboxSession.Frame snapshot;
    private WidgetSandboxPlayer player;
    private int heightPx, widthPx;

    private int frameWidthPx;

    private boolean anchorBottom;


    private boolean dark, visible, active, paused;
    private int sessions;

    private int loadedFrameSession;


    private String theme, locale, storage;

    private String data = "{}", contextJson = "{}";


    private volatile String safeArea;
    private boolean safeAreaExact, safeAreaOver;

    private boolean watchesPublicData;

    public WidgetSandboxMessage(
            Context context, int index, String file, String title, String html, boolean dark,
            int cpuMultiplier) {
        this.context = context.getApplicationContext();
        this.index = index;
        this.file = file;
        this.title = title;
        this.html = html;
        this.dark = dark;
        this.cpuMultiplier = cpuMultiplier;
    }

    private WidgetSandboxSession newSession() {
        WidgetSandboxSession created = theme == null && locale == null && storage == null
                ? new WidgetSandboxSession(context, html, dark, cpuMultiplier)
                : new WidgetSandboxSession(context, html, theme != null ? theme : WidgetSandboxTheme.scheme(dark), cpuMultiplier, locale, storage);
        created.setSdk("{\"data\":" + data + ",\"context\":" + contextJson + "}");
        created.setSafeArea(safeArea);
        created.setProcessKey(processKey);
        return created;
    }


    private long processKey;


    public void setProcessKey(long key) {
        processKey = key;
    }


    public void setContext(String context) {
        if (context != null) contextJson = context;
    }


    public void setData(String data) {
        if (data == null || data.equals(this.data)) return;
        this.data = data;
        if (session != null) session.setData(data);
    }


    public synchronized void setSafeArea(float bottom, float corner, boolean exact) {
        boolean over = bottom > 0;
        if (!exact && safeAreaExact && over == safeAreaOver) return;
        safeAreaExact = exact;
        safeAreaOver = over;
        String area = safeAreaJson(bottom, corner);
        if (area.equals(safeArea)) return;
        safeArea = area;

        AndroidUtilities.runOnUIThread(() -> {
            if (session != null) session.setSafeArea(safeArea);
        });
    }


    public synchronized void setPageGeometry(float top, float bottom, float left, float right, float chromeTop, float chromeBottom, float viewportHeight) {
        String area = String.format(java.util.Locale.US,
                "{\"device\":{\"top\":%.2f,\"right\":%.2f,\"bottom\":%.2f,\"left\":%.2f},"
                        + "\"content\":{\"top\":%.2f,\"right\":0,\"bottom\":%.2f,\"left\":0,\"cornerLeft\":0,\"cornerRight\":0},"
                        + "\"viewportHeight\":%.2f}",
                top, right, bottom, left, chromeTop, chromeBottom, viewportHeight);
        if (area.equals(safeArea)) return;
        safeArea = area;
        safeAreaExact = true;
        AndroidUtilities.runOnUIThread(() -> {
            if (session != null) session.setSafeArea(safeArea);
        });
    }


    static String safeAreaJson(float bottom, float corner) {
        return String.format(java.util.Locale.US,
                "{\"top\":0,\"right\":0,\"bottom\":%.2f,\"left\":0,\"cornerLeft\":0,\"cornerRight\":%.2f}", bottom, corner);
    }


    public void answerRequest(long id, int failure, String result) {
        if (session != null) session.answerRequest(id, failure, result);
    }


    public boolean watchesPublicData() {
        return session != null && watchesPublicData;
    }


    public void setSdk(String locale, String storage) {
        this.locale = locale;
        this.storage = storage;
    }

    public void setEvents(Events events) {
        this.events = events;
    }


    public void activate() {
        if (active) return;

        if (WidgetSandboxSession.disabledByConfig()) return;
        active = true;
        if (session != null) {
            session.releaseScripts();
            return;
        }
        WidgetSandboxSession created = newSession();
        created.setListener(this);
        created.setVisible(visible && !paused);
        session = created;
        sessions++;
        int width = widthPx;
        WidgetSandboxResources.IO.execute(
                () -> {
                    try {
                        created.start(width, false);
                    } catch (Exception ignored) {

                    }
                });
    }


    public void unload() {
        active = false;
        if (session == null) return;
        WidgetSandboxSession.Frame frame = frame();
        if (frame != null) snapshot = frame;
        session.close();
        session = null;
        if (watchesPublicData) {
            watchesPublicData = false;
            if (events != null) events.onWatchPublicData(this);
        }
    }


    public void dropSnapshot() {
        if (session == null) snapshot = null;
    }


    public void reload() {
        unload();
        snapshot = null;
    }


    public void forget() {
        reload();
        heightPx = 0;
        frameWidthPx = 0;
        anchorBottom = false;
    }

    public void release() {
        unload();
        snapshot = null;
        player = null;
        events = null;
    }


    public WidgetSandboxSession.Frame frame() {
        WidgetSandboxSession.Frame live = session == null ? null : session.frame();
        if (live != null && (snapshot == null || session.loaded())) return live;
        if (snapshot != null && Math.abs(snapshot.width - widthPx) <= 1) return snapshot;

        return live != null ? live : snapshot;
    }

    public boolean dark() {
        return dark;
    }

    public int heightPx() {
        return heightPx;
    }


    public int frameWidthPx() {
        return frameWidthPx;
    }


    public boolean anchorBottom() {
        return anchorBottom;
    }


    public boolean hasLoadedFrame() {
        return session != null && session.hasLoadedFrame();
    }


    public boolean hasTheme() {
        return theme != null;
    }


    public boolean isActive() {
        return active;
    }

    public boolean hasSession() {
        return session != null;
    }

    public boolean scriptsRunning() {
        return session != null && session.scriptsReleased();
    }

    public boolean hasSnapshot() {
        return snapshot != null;
    }


    public int sessions() {
        return sessions;
    }

    public WidgetSandboxSession session() {
        return session;
    }

    public void setWidthPx(int width) {
        if (width <= 0 || width == widthPx) return;
        widthPx = width;
        if (session != null) session.setWidthPx(width);
    }

    public void setDarkTheme(boolean dark) {
        this.dark = dark;
        if (session != null) session.setDarkTheme(dark);
    }


    public void setTheme(String theme) {
        if (theme == null || theme.equals(this.theme)) return;
        this.theme = theme;
        dark = theme.contains("\"dark\"");
        if (session != null) session.setTheme(theme);
    }


    void setPaused(boolean paused) {
        if (this.paused == paused) return;
        this.paused = paused;
        if (session != null) session.setVisible(visible && !paused);
    }

    public void setVisible(boolean visible) {
        this.visible = visible;
        if (session != null) session.setVisible(visible && !paused);
    }

    public void bind(WidgetSandboxPlayer player) {
        this.player = player;
    }

    public void unbind(WidgetSandboxPlayer player) {
        if (this.player == player) this.player = null;
    }

    public void ensureDisplayList() {
        if (session != null) session.ensureDisplayList();
    }

    public void touch(int action, float x, float y, int pointer, boolean primary, boolean mouse, int modifiers, int button) {
        if (session != null) session.touch(action, x, y, pointer, primary, mouse, modifiers, button);
    }

    public void hover(int action, float x, float y, int modifiers) {
        if (session != null) session.hover(action, x, y, modifiers);
    }

    public String failure() {
        return session == null ? null : session.failure();
    }


    @Override
    public void onFrame(WidgetSandboxSession from) {
        if (from != session) return;
        WidgetSandboxSession.Frame live = from.frame();
        if (live == null) return;
        boolean shown = snapshot == null || from.loaded();
        if (!shown) return;
        snapshot = null;
        frameWidthPx = live.width;
        boolean anchored = live.anchorBottom != anchorBottom;
        anchorBottom = live.anchorBottom;
        int height = Math.max(1, live.height);
        boolean resized = height != heightPx;
        heightPx = height;
        if (player != null) player.onMessageFrame(resized);

        if ((resized || anchored) && events != null) events.onResized(this);

        if (loadedFrameNow() && !resized && player != null) player.onMessageFrame(true);
    }


    private boolean loadedFrameNow() {
        if (loadedFrameSession == sessions || session == null || !session.hasLoadedFrame()) return false;
        loadedFrameSession = sessions;
        if (events != null) events.onLoadedFrame(this);
        return true;
    }

    @Override
    public void onGesture(boolean x, boolean y, boolean hold) {
        if (player != null) player.onGesture(x, y, hold);
    }

    @Override
    public void onRequest(long id, String data, boolean wallet) {
        if (events != null) events.onRequest(this, id, data, wallet);
        else answerRequest(id, WidgetSandboxSession.REQUEST_FAILED, null);
    }

    @Override
    public void onWallet(long id, JSONObject call) {
        if (events != null) events.onWallet(this, id, call);
        else answerRequest(id, WidgetSandboxSession.REQUEST_FAILED, null);
    }

    @Override
    public void onCopyText(String text) {
        if (events != null) events.onCopyText(this, text);
    }

    @Override
    public void onWatchPublicData(boolean on) {
        if (watchesPublicData == on) return;
        watchesPublicData = on;
        if (events != null) events.onWatchPublicData(this);
    }

    @Override
    public void onCursor(String cursor) {
        if (player != null) player.onCursor(cursor);
    }

    @Override
    public void onDiagnostics(JSONObject diagnostics) {
        if (events != null) events.onDiagnostics(this, diagnostics);

        if (diagnostics.optBoolean("loaded") && snapshot != null && session != null)
            onFrame(session);

        else if (loadedFrameNow() && player != null)
            player.onMessageFrame(true);
    }


    private int engineDeaths;
    private long engineDeathsSince;


    @Override
    public void onEngineDied() {
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - engineDeathsSince > 60_000) {
            engineDeathsSince = now;
            engineDeaths = 0;
        }
        boolean restart = active && engineDeaths++ < 2;
        unload();
        if (events != null) events.onEngineDied(this, restart);
        else if (restart) activate();
        if (!restart) onFailure("Widget engine stopped");
    }


    @Override
    public void onEngineEvicted() {
        boolean restart = active && visible && !paused;
        unload();
        if (!restart) return;
        if (events != null) events.onEngineDied(this, true);
        else activate();
    }

    @Override
    public void onAction(JSONObject action) {
        if (events != null) events.onAction(this, action);
    }

    @Override
    public void onStorageCommit(String area, JSONObject values) {
        if (events != null) events.onStorageCommit(this, area, values);
    }

    @Override
    public void onFailure(String message) {
        if (events != null) events.onFailure(this, message);
        if (player != null) player.onMessageFailure();
    }
}
