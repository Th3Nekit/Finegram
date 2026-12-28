/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.badges;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;

import com.th3nekit.finegram.core.configs.FinegramAppearanceConfig;
import com.th3nekit.finegram.misc.Constants;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

public final class FGBadges {

    static final long OWNER = 1189340642L;

    private static final String KEY_LIST = "list";
    private static final String KEY_TAG = "tag";
    private static final String KEY_CHECKED = "checked";
    private static final String KEY_DRAFTS = "drafts";
    private static final long REFRESH_INTERVAL = 60 * 60 * 1000L;
    private static final long PROFILE_INTERVAL = 5 * 60 * 1000L;
    private static final long RETRY_INTERVAL = 15 * 60 * 1000L;
    private static final String KEY_ARRANGE = "arrange";
    private static final int PROFILE_LIMIT = 8;

    private static volatile Map<Long, List<FGBadge>> published;
    private static volatile Map<Long, String> nicks;
    private static volatile Map<Long, List<FGBadge>> drafts;
    private static volatile boolean loading;

    private FGBadges() {
    }

    public static void warmUp() {
        if (!FinegramAppearanceConfig.INSTANCE.getBadges()) return;
        published();
        drafts();
        FGBadgeShapes.load();
    }

    static SharedPreferences preferences() {
        return ApplicationLoader.applicationContext.getSharedPreferences("finegram_badges", Context.MODE_PRIVATE);
    }

    private static Map<Long, List<FGBadge>> published() {
        Map<Long, List<FGBadge>> current = published;
        if (current == null) {
            final String text = preferences().getString(KEY_LIST, null);
            nicks = parseNicks(text);
            published = current = parseList(text);
        }
        return current;
    }

    private static Map<Long, List<FGBadge>> drafts() {
        Map<Long, List<FGBadge>> current = drafts;
        if (current == null) {
            current = new HashMap<>();
            final JSONObject saved = savedDrafts();
            for (Iterator<String> keys = saved.keys(); keys.hasNext(); ) {
                final String key = keys.next();
                current.put(Utilities.parseLong(key), parse(saved.optJSONObject(key)));
            }
            drafts = current;
        }
        return current;
    }

    private static Map<Long, List<FGBadge>> parseList(String text) {
        final Map<Long, List<FGBadge>> out = new HashMap<>();
        if (text == null) return out;
        try {
            final JSONObject peers = new JSONObject(text).getJSONObject("peers");
            for (Iterator<String> keys = peers.keys(); keys.hasNext(); ) {
                final String key = keys.next();
                final JSONArray source = peers.getJSONArray(key);
                final List<FGBadge> badges = new ArrayList<>();
                for (int i = 0; i < source.length(); i++) {
                    final String[] parts = source.getString(i).split(":");
                    final FGBadge.Role role = FGBadge.Role.of(parts[0]);
                    if (role != null) badges.add(new FGBadge(role, parts.length > 1 ? Utilities.parseInt(parts[1]) : role.icon, true));
                }
                if (!badges.isEmpty()) out.put(Utilities.parseLong(key), badges);
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        return out;
    }

    private static Map<Long, String> parseNicks(String text) {
        final Map<Long, String> out = new HashMap<>();
        if (text == null) return out;
        try {
            final JSONObject source = new JSONObject(text).optJSONObject("nicks");
            if (source == null) return out;
            for (Iterator<String> keys = source.keys(); keys.hasNext(); ) {
                final String key = keys.next();
                out.put(Utilities.parseLong(key), source.optString(key));
            }
        } catch (JSONException e) {
            FileLog.e(e);
        }
        return out;
    }

    static String nick(JSONObject peer) {
        return peer == null || peer.isNull("nick") ? null : peer.optString("nick");
    }

    public static String storedNick(long peer) {
        if (hasDraft(peer)) return nick(savedDrafts().optJSONObject(String.valueOf(peer)));
        published();
        final Map<Long, String> known = nicks;
        final String value = known == null ? null : known.get(peer);
        return value == null ? null : value.split(":")[0];
    }

    public static FGBadge nickBadge(List<FGBadge> badges, String nick) {
        if (nick == null) return main(badges);
        for (FGBadge badge : badges) {
            if (badge.role.key.equals(nick)) return badge.withShown(true);
        }
        return null;
    }

    private static FGBadge nickBadge(long peer) {
        if (!hasDraft(peer)) {
            published();
            final Map<Long, String> known = nicks;
            final String value = known == null ? null : known.get(peer);
            if (value != null) {
                final String[] parts = value.split(":");
                final FGBadge.Role role = FGBadge.Role.of(parts[0]);
                return role == null ? null : new FGBadge(role, parts.length > 1 ? Utilities.parseInt(parts[1]) : role.icon, true);
            }
        }
        final List<FGBadge> badges = stored(peer);
        return badges.isEmpty() ? null : nickBadge(badges, storedNick(peer));
    }

    static boolean canArrange() {
        return preferences().getBoolean(KEY_ARRANGE, false);
    }

    static void setCanArrange(boolean value) {
        preferences().edit().putBoolean(KEY_ARRANGE, value).apply();
    }

    static List<FGBadge> parse(JSONObject peer) {
        final List<FGBadge> out = new ArrayList<>();
        final JSONArray source = peer == null ? null : peer.optJSONArray("badges");
        for (int i = 0; source != null && i < source.length(); i++) {
            final JSONObject item = source.optJSONObject(i);
            final FGBadge.Role role = item == null ? null : FGBadge.Role.of(item.optString("role"));
            if (role != null) out.add(new FGBadge(role, item.optInt("icon", role.icon), item.optBoolean("shown", true)));
        }
        return out;
    }

    static JSONObject pack(long peer, String name, String username, List<FGBadge> badges, String nick) {
        final JSONObject out = new JSONObject();
        try {
            final JSONArray items = new JSONArray();
            for (FGBadge badge : badges) {
                items.put(new JSONObject().put("role", badge.role.key).put("icon", badge.icon).put("shown", badge.shown));
            }
            out.put("id", peer).put("name", name == null ? "" : name).put("username", username == null ? "" : username).put("badges", items);
            if (nick != null) out.put("nick", nick);
        } catch (JSONException e) {
            FileLog.e(e);
        }
        return out;
    }

    static JSONObject savedDrafts() {
        try {
            return new JSONObject(preferences().getString(KEY_DRAFTS, "{}"));
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    static void saveDraft(long peer, JSONObject value) {
        final JSONObject saved = savedDrafts();
        final String key = String.valueOf(peer);
        if (value == null) {
            if (!saved.has(key)) return;
            saved.remove(key);
        } else {
            try {
                saved.put(key, value);
            } catch (JSONException e) {
                FileLog.e(e);
            }
        }
        preferences().edit().putString(KEY_DRAFTS, saved.toString()).apply();
        drafts = null;
        notifyChanged();
    }

    static boolean hasDraft(long peer) {
        return drafts().containsKey(peer);
    }

    static String bot() {
        try {
            return new JSONObject(preferences().getString(KEY_LIST, "{}")).optString("bot");
        } catch (JSONException e) {
            return "";
        }
    }

    public static List<FGBadge> stored(long peer) {
        final List<FGBadge> draft = drafts().get(peer);
        if (draft != null) return draft;
        final List<FGBadge> known = published().get(peer);
        if (known != null) return known;
        if (peer == OWNER && !preferences().contains(KEY_LIST)) {
            return Collections.singletonList(new FGBadge(FGBadge.Role.DEVELOPER, FGBadge.Role.DEVELOPER.icon, true));
        }
        return Collections.emptyList();
    }

    public static List<FGBadge> visible(List<FGBadge> badges) {
        final List<FGBadge> out = new ArrayList<>(PROFILE_LIMIT);
        for (FGBadge badge : badges) {
            if (badge.shown && out.size() < PROFILE_LIMIT) out.add(badge);
        }
        return out;
    }

    public static List<FGBadge> of(TLObject peer) {
        return of(peer, true);
    }

    private static List<FGBadge> of(TLObject peer, boolean inName) {
        if (peer == null || !FinegramAppearanceConfig.INSTANCE.getBadges()) return Collections.emptyList();
        final long id;
        if (peer instanceof TLRPC.User) {
            final TLRPC.User user = (TLRPC.User) peer;
            if (user.scam || user.fake) return Collections.emptyList();
            id = user.id;
        } else if (peer instanceof TLRPC.Chat) {
            final TLRPC.Chat chat = (TLRPC.Chat) peer;
            if (chat.scam || chat.fake) return Collections.emptyList();
            id = -chat.id;
            if (!preferences().contains(KEY_LIST) && !hasDraft(id)
                    && Constants.FG_CHANNEL_USERNAME.equalsIgnoreCase(ChatObject.getPublicUsername(chat))) {
                return Collections.singletonList(new FGBadge(FGBadge.Role.OFFICIAL, FGBadge.Role.OFFICIAL.icon, true));
            }
        } else {
            return Collections.emptyList();
        }
        if (!inName) return visible(stored(id));
        final FGBadge badge = nickBadge(id);
        return badge == null ? Collections.emptyList() : Collections.singletonList(badge);
    }

    public static boolean nameInProfile(TLObject peer) {
        return of(peer, false).containsAll(of(peer, true));
    }

    public static boolean onlyInProfile(TLObject peer) {
        final List<FGBadge> badges = of(peer, false);
        return !badges.isEmpty() && !badges.equals(of(peer, true));
    }

    public static FGBadge main(List<FGBadge> badges) {
        for (FGBadge badge : badges) {
            if (badge.shown) return badge;
        }
        return null;
    }

    public static FGBadgeSpan span(TLObject peer, View host) {
        return span(peer, host, null, false);
    }

    public static FGBadgeSpan span(TLObject peer, View host, Runnable refresh, boolean named) {
        final List<FGBadge> badges = of(peer);
        return badges.isEmpty() ? null : new FGBadgeSpan(badges, host, refresh, named);
    }

    public static CharSequence name(CharSequence name, TLObject peer, View host) {
        final FGBadgeSpan span = span(peer, host);
        return span == null ? name : span.append(name);
    }

    public static CharSequence appendAll(CharSequence name, TLObject peer, View host) {
        return name(name, of(peer, false), host);
    }

    public static CharSequence name(CharSequence name, List<FGBadge> badges, View host) {
        return badges.isEmpty() ? name : new FGBadgeSpan(badges, host, null, false).append(name);
    }

    public static void show(BaseFragment fragment, TLObject peer, int index, boolean inName) {
        final List<FGBadge> badges = of(peer, inName);
        if (fragment == null || badges.isEmpty()) return;
        final FGBadge badge = badges.get(Math.max(0, Math.min(index, badges.size() - 1)));
        final String name = peer instanceof TLRPC.User ? UserObject.getFirstName((TLRPC.User) peer) : ((TLRPC.Chat) peer).title;
        final FGBadgeDrawable icon = new FGBadgeDrawable(badge.icon, AndroidUtilities.dp(30), 0xFFFFFFFF);
        BulletinFactory.of(fragment).createSimpleBulletin(icon,
                LocaleController.formatString(R.string.FG_Badges_Holder, name, badge.role.title()),
                badge.role.description()).show();
    }

    public static void notifyChanged() {
        AndroidUtilities.runOnUIThread(() -> {
            for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
                if (UserConfig.getInstance(a).isClientActivated()) {
                    NotificationCenter.getInstance(a).postNotificationName(NotificationCenter.updateInterfaces,
                            MessagesController.UPDATE_MASK_EMOJI_STATUS | MessagesController.UPDATE_MASK_NAME | MessagesController.UPDATE_MASK_CHAT_NAME);
                }
            }
        });
    }

    public static void refresh() {
        refresh(false, null);
    }

    public static void refreshForProfile() {
        if (loading || !FinegramAppearanceConfig.INSTANCE.getBadges()) return;
        final long passed = System.currentTimeMillis() - preferences().getLong(KEY_CHECKED, 0);
        if (passed < 0 || passed >= PROFILE_INTERVAL) refresh(true, null);
    }

    static void refresh(boolean force, Runnable done) {
        final long passed = System.currentTimeMillis() - preferences().getLong(KEY_CHECKED, 0);
        if (!force && (loading || !FinegramAppearanceConfig.INSTANCE.getBadges() || passed >= 0 && passed < REFRESH_INTERVAL)) return;
        loading = true;
        Utilities.externalNetworkQueue.postRunnable(() -> {
            long checked = System.currentTimeMillis();
            try {
                final FGBadgesApi.Response response = FGBadgesApi.http("GET", "list", null, null, preferences().getString(KEY_TAG, null));
                if (response.code == 200) {
                    new JSONObject(response.text).getJSONObject("peers");
                    preferences().edit().putString(KEY_LIST, response.text).putString(KEY_TAG, response.tag).apply();
                    nicks = parseNicks(response.text);
                    published = parseList(response.text);
                    notifyChanged();
                } else if (response.code != 304) {
                    checked -= REFRESH_INTERVAL - RETRY_INTERVAL;
                }
            } catch (Exception e) {
                checked -= REFRESH_INTERVAL - RETRY_INTERVAL;
                FileLog.d("badges: " + e.getClass().getSimpleName());
            } finally {
                preferences().edit().putLong(KEY_CHECKED, checked).apply();
                loading = false;
                if (done != null) AndroidUtilities.runOnUIThread(done);
            }
        });
    }
}
