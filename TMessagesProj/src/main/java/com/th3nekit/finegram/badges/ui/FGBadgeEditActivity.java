/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.badges.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.text.TextUtils;

import com.th3nekit.finegram.badges.FGBadge;
import com.th3nekit.finegram.badges.FGBadges;
import com.th3nekit.finegram.badges.FGBadgesApi;
import com.th3nekit.finegram.preferences.BaseCGPreferencesEntry;
import com.th3nekit.finegram.preferences.helpers.SettingsHelper;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

public class FGBadgeEditActivity extends BaseCGPreferencesEntry {

    private static final int PREVIEW = 1;
    private static final int ROLE = 100;
    private static final long SAVE_DELAY = 700;

    private final long peer;
    private final String savedName;
    private final String savedUsername;
    private final EnumMap<FGBadge.Role, FGBadgeRow> rows = new EnumMap<>(FGBadge.Role.class);
    private final Runnable save = this::save;
    private List<FGBadge> badges;
    private FGBadgePreview preview;
    private boolean loading = true;
    private boolean online;
    private boolean dirty;

    public FGBadgeEditActivity(long peer, String name, String username) {
        this.peer = peer;
        this.savedName = name;
        this.savedUsername = username;
        this.badges = new ArrayList<>(FGBadges.stored(peer));
    }

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.FG_Badges_Assign_Header);
    }

    @Override
    public boolean onFragmentCreate() {
        FGBadgesApi.loadPeer(currentAccount, peer, (known, reachable) -> {
            loading = false;
            online = reachable;
            if (!dirty) badges = new ArrayList<>(known);
            updateRows(true);
        });
        return super.onFragmentCreate();
    }

    @Override
    public void onFragmentDestroy() {
        super.onFragmentDestroy();
        if (dirty) {
            AndroidUtilities.cancelRunOnUIThread(save);
            save();
        }
    }

    @Override
    public void clearViews() {
        super.clearViews();
        rows.clear();
        preview = null;
    }

    private TLObject object() {
        return peer > 0 ? getMessagesController().getUser(peer) : getMessagesController().getChat(-peer);
    }

    private String name() {
        final TLObject object = object();
        if (object instanceof TLRPC.User) return UserObject.getUserName((TLRPC.User) object);
        if (object instanceof TLRPC.Chat) return ((TLRPC.Chat) object).title;
        return !TextUtils.isEmpty(savedName) ? savedName : !TextUtils.isEmpty(savedUsername) ? "@" + savedUsername : String.valueOf(peer);
    }

    private String username() {
        final TLObject object = object();
        final String known = object instanceof TLRPC.User ? UserObject.getPublicUsername((TLRPC.User) object)
                : object instanceof TLRPC.Chat ? ChatObject.getPublicUsername((TLRPC.Chat) object) : null;
        return known != null ? known : savedUsername;
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        if (preview == null) preview = new FGBadgePreview(getContext(), getResourceProvider());
        preview.bind(currentAccount, object(), name(), badges, FGBadges.storedNick(peer));
        items.add(SettingsHelper.asCustomWithBackground(PREVIEW, preview, FGBadgePreview.HEIGHT));
        items.add(UItem.asShadow(null));
        items.add(UItem.asHeader(getString(R.string.FG_Badges)));
        for (FGBadge.Role role : FGBadge.Role.values()) {
            items.add(SettingsHelper.asCustomWithBackground(ROLE + role.ordinal(), row(role), FGBadgeRow.HEIGHT));
        }
        items.add(UItem.asShadow(getString(loading ? R.string.FG_Badges_Loading : online ? R.string.FG_Badges_Edit_Info : R.string.FG_Badges_Offline_Owner)));
    }

    private FGBadgeRow row(FGBadge.Role role) {
        FGBadgeRow row = rows.get(role);
        final boolean fresh = row == null;
        if (fresh) rows.put(role, row = new FGBadgeRow(getContext(), role, getResourceProvider()));
        final FGBadge badge = find(role);
        row.bind(badge == null ? role.icon : badge.icon, badge != null, !fresh, () -> toggle(role), () -> chooseIcon(role));
        return row;
    }

    private FGBadge find(FGBadge.Role role) {
        for (FGBadge badge : badges) {
            if (badge.role == role) return badge;
        }
        return null;
    }

    private void toggle(FGBadge.Role role) {
        if (find(role) == null) put(new FGBadge(role, role.icon, true));
        else remove(role);
    }

    private void chooseIcon(FGBadge.Role role) {
        final FGBadge badge = find(role);
        presentFragment(new FGBadgeIconsActivity(badge == null ? role.icon : badge.icon, icon -> {
            final FGBadge current = find(role);
            put(current == null ? new FGBadge(role, icon, true) : current.withIcon(icon));
        }));
    }

    private void put(FGBadge badge) {
        final List<FGBadge> next = new ArrayList<>();
        for (FGBadge current : badges) next.add(current.role == badge.role ? badge : current);
        if (find(badge.role) == null) next.add(badge);
        change(next);
    }

    private void remove(FGBadge.Role role) {
        final List<FGBadge> next = new ArrayList<>();
        for (FGBadge badge : badges) {
            if (badge.role != role) next.add(badge);
        }
        change(next);
    }

    private void change(List<FGBadge> next) {
        badges = next;
        dirty = true;
        updateRows(true);
        AndroidUtilities.cancelRunOnUIThread(save);
        AndroidUtilities.runOnUIThread(save, SAVE_DELAY);
    }

    private void save() {
        dirty = false;
        FGBadgesApi.assign(currentAccount, peer, name(), username(), badges, result -> {
            if (isFinished || getContext() == null) return;
            if (result == FGBadgesApi.Result.FAILED) {
                BulletinFactory.of(this).createErrorBulletin(getString(R.string.FG_Badges_Failed)).show();
            } else if (result == FGBadgesApi.Result.DRAFT) {
                online = false;
                updateRows(true);
            }
        });
    }
}
