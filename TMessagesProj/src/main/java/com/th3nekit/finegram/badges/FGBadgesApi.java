/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.badges;

import android.net.Uri;
import android.text.TextUtils;

import com.th3nekit.finegram.core.updater.FGUpdateHttp;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public final class FGBadgesApi {

    public enum Result {
        SAVED, DRAFT, FAILED
    }

    public static final class Holder {
        public final long id;
        public final String name;
        public final String username;
        public final List<FGBadge> badges;

        Holder(JSONObject source) {
            id = source.optLong("id");
            name = source.optString("name");
            username = source.optString("username");
            badges = FGBadges.parse(source);
        }
    }

    static final class Response {
        final int code;
        final String text;
        final String tag;

        Response(int code, String text, String tag) {
            this.code = code;
            this.text = text;
            this.tag = tag;
        }
    }

    private interface Callback {
        void run(JSONObject answer, boolean reachable);
    }

    private static final String ADDRESS = "https://th3web.com/finegram/badges/";
    private static final String KEY_TOKEN = "token_";
    private static final String KEY_OWNER = "owner_";
    private static final int TIMEOUT = 12000;
    private static final int LIMIT = 1024 * 1024;

    private FGBadgesApi() {
    }

    private static long user(int account) {
        return UserConfig.getInstance(account).getClientUserId();
    }

    public static boolean canAssign(int account) {
        final long user = user(account);
        return user == FGBadges.OWNER || FGBadges.preferences().getBoolean(KEY_OWNER + user, false);
    }

    public static void loadMine(int account, Utilities.Callback3<List<FGBadge>, String, Boolean> done) {
        final long user = user(account);
        request(account, "GET", "me", null, true, (answer, reachable) -> {
            if (answer == null) {
                done.run(FGBadges.stored(user), FGBadges.storedNick(user), false);
                return;
            }
            FGBadges.setCanArrange(answer.has("nick"));
            FGBadges.preferences().edit().putBoolean(KEY_OWNER + user, answer.optBoolean("owner")).apply();
            if (answer.optBoolean("owner") && FGBadges.savedDrafts().length() > 0) {
                sendDrafts(account, sent -> {
                    if (sent) loadMine(account, done);
                    else done.run(FGBadges.stored(user), FGBadges.storedNick(user), true);
                });
            } else {
                done.run(FGBadges.parse(answer), FGBadges.nick(answer), true);
            }
        });
    }

    public static boolean canArrange() {
        return FGBadges.canArrange();
    }

    private static JSONObject arrangement(List<FGBadge> state, String nick) {
        final JSONObject change = new JSONObject();
        try {
            final JSONArray order = new JSONArray();
            for (FGBadge badge : state) order.put(badge.role.key);
            change.put("order", order).put("nick", nick == null ? JSONObject.NULL : nick);
        } catch (JSONException e) {
            FileLog.e(e);
        }
        return change;
    }

    public static void arrangeMine(int account, List<FGBadge> state, String nick, Utilities.Callback<Result> done) {
        request(account, "POST", "me", arrangement(state, nick), true,
                (answer, reachable) -> finish(account, user(account), null, null, state, nick, answer, reachable, done));
    }

    public static void changeMine(int account, FGBadge badge, boolean main, List<FGBadge> state, String nick, Utilities.Callback<Result> done) {
        final JSONObject change = new JSONObject();
        try {
            change.put("role", badge.role.key).put("shown", badge.shown);
            if (main) change.put("main", true);
            if (badge.role == FGBadge.Role.DEVELOPER) change.put("icon", badge.icon);
        } catch (JSONException e) {
            FileLog.e(e);
        }
        final long user = user(account);
        request(account, "POST", "me", change, true, (answer, reachable) -> {
            final FGBadge first = main && answer != null ? FGBadges.main(FGBadges.parse(answer)) : null;
            if (first != null && first.role != badge.role) {
                done.run(Result.FAILED);
                return;
            }
            finish(account, user, null, null, state, nick, answer, reachable, done);
        });
    }

    public static void loadPeer(int account, long peer, Utilities.Callback2<List<FGBadge>, Boolean> done) {
        request(account, "GET", "peer?id=" + peer, null, true, (answer, reachable) -> {
            final boolean ready = answer != null && !FGBadges.hasDraft(peer);
            done.run(ready ? FGBadges.parse(answer) : FGBadges.stored(peer), answer != null);
        });
    }

    public static void assign(int account, long peer, String name, String username, List<FGBadge> badges, Utilities.Callback<Result> done) {
        request(account, "POST", "peer", FGBadges.pack(peer, name, username, badges, null), true,
                (answer, reachable) -> finish(account, peer, name, username, badges, FGBadges.storedNick(peer), answer, reachable, done));
    }

    private static void finish(int account, long peer, String name, String username, List<FGBadge> badges, String nick, JSONObject answer, boolean reachable, Utilities.Callback<Result> done) {
        if (answer != null) {
            FGBadges.saveDraft(peer, null);
            FGBadges.refresh(true, null);
            done.run(Result.SAVED);
        } else if (!reachable && canAssign(account)) {
            FGBadges.saveDraft(peer, FGBadges.pack(peer, name, username, badges, nick));
            done.run(Result.DRAFT);
        } else {
            done.run(Result.FAILED);
        }
    }

    public static void loadAll(int account, Utilities.Callback2<List<Holder>, Boolean> done) {
        request(account, "GET", "all", null, true, (answer, reachable) -> {
            final List<Holder> out = new ArrayList<>();
            final JSONObject drafts = FGBadges.savedDrafts();
            final JSONArray peers = answer == null ? null : answer.optJSONArray("peers");
            for (int i = 0; peers != null && i < peers.length(); i++) {
                final JSONObject peer = peers.optJSONObject(i);
                if (peer != null && !drafts.has(String.valueOf(peer.optLong("id")))) out.add(new Holder(peer));
            }
            for (Iterator<String> keys = drafts.keys(); keys.hasNext(); ) {
                final JSONObject draft = drafts.optJSONObject(keys.next());
                if (draft == null) continue;
                final Holder holder = new Holder(draft);
                if (!holder.badges.isEmpty()) out.add(0, holder);
            }
            done.run(out, answer != null);
        });
    }

    private static void sendDrafts(int account, Utilities.Callback<Boolean> done) {
        final Iterator<String> keys = FGBadges.savedDrafts().keys();
        if (!keys.hasNext()) {
            FGBadges.refresh(true, () -> done.run(true));
            return;
        }
        final String key = keys.next();
        final JSONObject draft = FGBadges.savedDrafts().optJSONObject(key);
        final long peer = Utilities.parseLong(key);
        if (draft == null) {
            FGBadges.saveDraft(peer, null);
            sendDrafts(account, done);
            return;
        }
        request(account, "POST", "peer", draft, true, (answer, reachable) -> {
            if (answer == null) {
                done.run(false);
                return;
            }
            final ArrayList<FGBadge> hidden = new ArrayList<>();
            if (peer == user(account)) {
                for (FGBadge badge : FGBadges.parse(draft)) {
                    if (!badge.shown) hidden.add(badge);
                }
            }
            final Runnable sent = () -> {
                FGBadges.saveDraft(peer, null);
                sendDrafts(account, done);
            };
            hide(account, hidden, () -> {
                final List<FGBadge> state = FGBadges.parse(draft);
                if (peer != user(account) || state.isEmpty() || !answer.has("nick")) sent.run();
                else request(account, "POST", "me", arrangement(state, FGBadges.nick(draft)), true, (saved, online) -> sent.run());
            });
        });
    }

    private static void hide(int account, ArrayList<FGBadge> badges, Runnable done) {
        if (badges.isEmpty()) {
            done.run();
            return;
        }
        final JSONObject change = new JSONObject();
        try {
            change.put("role", badges.remove(0).role.key).put("shown", false);
        } catch (JSONException e) {
            FileLog.e(e);
        }
        request(account, "POST", "me", change, true, (answer, reachable) -> hide(account, badges, done));
    }

    private static void request(int account, String method, String path, JSONObject body, boolean login, Callback done) {
        final String key = KEY_TOKEN + user(account);
        final String token = FGBadges.preferences().getString(key, null);
        if (token == null) {
            if (login) {
                login(account, key, reachable -> {
                    if (FGBadges.preferences().contains(key)) request(account, method, path, body, false, done);
                    else done.run(null, reachable);
                });
            } else {
                done.run(null, true);
            }
            return;
        }
        Utilities.externalNetworkQueue.postRunnable(() -> {
            JSONObject answer = null;
            boolean reachable = false;
            boolean expired = false;
            try {
                final Response response = http(method, path, body, token, null);
                reachable = response.code < 500 && response.code != 404;
                expired = response.code == 401;
                if (response.code == 200) answer = new JSONObject(response.text);
            } catch (Exception e) {
                FileLog.d("badges: " + e.getClass().getSimpleName());
            }
            final JSONObject result = answer;
            final boolean online = reachable;
            final boolean again = expired;
            AndroidUtilities.runOnUIThread(() -> {
                if (again) {
                    FGBadges.preferences().edit().remove(key).apply();
                    if (login) {
                        request(account, method, path, body, true, done);
                        return;
                    }
                }
                done.run(result, online);
            });
        });
    }

    private static void login(int account, String key, Utilities.Callback<Boolean> done) {
        final String bot = FGBadges.bot();
        if (TextUtils.isEmpty(bot)) {
            FGBadges.refresh(true, () -> {
                if (TextUtils.isEmpty(FGBadges.bot())) done.run(false);
                else login(account, key, done);
            });
            return;
        }
        final MessagesController controller = MessagesController.getInstance(account);
        controller.getUserNameResolver().resolve(bot, id -> {
            if (id == null || id <= 0 || id == Long.MAX_VALUE) {
                done.run(false);
                return;
            }
            final TLRPC.TL_messages_requestMainWebView request = new TLRPC.TL_messages_requestMainWebView();
            request.peer = controller.getInputPeer(id);
            request.bot = controller.getInputUser(id);
            request.platform = "android";
            ConnectionsManager.getInstance(account).sendRequest(request, (response, error) -> {
                final String data = response instanceof TLRPC.TL_webViewResultUrl ? initData(((TLRPC.TL_webViewResultUrl) response).url) : null;
                if (data == null) {
                    AndroidUtilities.runOnUIThread(() -> done.run(false));
                    return;
                }
                Utilities.externalNetworkQueue.postRunnable(() -> {
                    boolean reachable = false;
                    try {
                        final Response answer = http("POST", "login", new JSONObject().put("data", data), null, null);
                        reachable = answer.code < 500 && answer.code != 404;
                        if (answer.code == 200) {
                            final JSONObject session = new JSONObject(answer.text);
                            if (key.equals(KEY_TOKEN + session.getLong("id"))) {
                                FGBadges.preferences().edit().putString(key, session.getString("token")).apply();
                            }
                        }
                    } catch (Exception e) {
                        FileLog.d("badges: " + e.getClass().getSimpleName());
                    }
                    final boolean online = reachable;
                    AndroidUtilities.runOnUIThread(() -> done.run(online));
                });
            });
        });
    }

    private static String initData(String url) {
        final String fragment = url == null ? null : Uri.parse(url).getEncodedFragment();
        if (fragment == null) return null;
        for (String part : fragment.split("&")) {
            if (part.startsWith("tgWebAppData=")) return Uri.decode(part.substring(part.indexOf('=') + 1));
        }
        return null;
    }

    static Response http(String method, String path, JSONObject body, String token, String tag) throws IOException {
        try {
            return http(method, path, body, token, tag, null);
        } catch (IOException e) {
            final Proxy proxy = FGUpdateHttp.activeSocksProxy();
            if (proxy == null) throw e;
            return http(method, path, body, token, tag, proxy);
        }
    }

    private static Response http(String method, String path, JSONObject body, String token, String tag, Proxy proxy) throws IOException {
        final HttpURLConnection connection = FGUpdateHttp.openConnection(new URL(ADDRESS + path), proxy);
        try {
            connection.setConnectTimeout(TIMEOUT);
            connection.setReadTimeout(TIMEOUT);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod(method);
            connection.setRequestProperty("User-Agent", "Finegram");
            if (token != null) connection.setRequestProperty("Authorization", "Bearer " + token);
            if (tag != null) connection.setRequestProperty("If-None-Match", tag);
            if (body != null) {
                final byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(data.length);
                connection.setRequestProperty("Content-Type", "application/json");
                try (OutputStream output = connection.getOutputStream()) {
                    output.write(data);
                }
            }
            final int code = connection.getResponseCode();
            return new Response(code, code == 200 ? read(connection.getInputStream()) : "", connection.getHeaderField("ETag"));
        } finally {
            connection.disconnect();
        }
    }

    private static String read(InputStream source) throws IOException {
        try (InputStream input = source; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            final byte[] buffer = new byte[8192];
            for (int count; (count = input.read(buffer)) > 0; ) {
                output.write(buffer, 0, count);
                if (output.size() > LIMIT) throw new IOException("too large");
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
