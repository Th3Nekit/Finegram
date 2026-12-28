/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.badges.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.text.TextUtils;
import android.view.View;

import com.th3nekit.finegram.badges.FGBadge;
import com.th3nekit.finegram.badges.FGBadgesApi;
import com.th3nekit.finegram.preferences.BaseCGPreferencesEntry;

import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;
import java.util.List;

public class FGBadgeHoldersActivity extends BaseCGPreferencesEntry {

    private static final int ASSIGN = 1;
    private static final int HOLDER = 100;

    private List<FGBadgesApi.Holder> holders = new ArrayList<>();
    private boolean loaded;
    private boolean online;

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.FG_Badges_Holders);
    }

    @Override
    public void onResume() {
        super.onResume();
        FGBadgesApi.loadAll(currentAccount, (all, reachable) -> {
            holders = all;
            online = reachable;
            loaded = true;
            updateRows(true);
        });
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        items.add(UItem.asButton(ASSIGN, R.drawable.msg_addcontact, getString(R.string.FG_Badges_Assign)).accent());
        items.add(UItem.asShadow(null));
        for (int i = 0; i < holders.size(); i++) {
            final FGBadgesApi.Holder holder = holders.get(i);
            final StringBuilder roles = new StringBuilder();
            for (FGBadge badge : holder.badges) {
                if (roles.length() > 0) roles.append(", ");
                roles.append(badge.role.title());
            }
            items.add(UItem.asButton(HOLDER + i, name(holder), roles));
        }
        items.add(UItem.asShadow(!loaded ? getString(R.string.FG_Badges_Loading)
                : !online ? getString(R.string.FG_Badges_Offline_Owner)
                : holders.isEmpty() ? getString(R.string.FG_Badges_Holders_Empty) : null));
    }

    private String name(FGBadgesApi.Holder holder) {
        if (holder.id > 0) {
            final TLRPC.User user = getMessagesController().getUser(holder.id);
            if (user != null) return UserObject.getUserName(user);
        } else {
            final TLRPC.Chat chat = getMessagesController().getChat(-holder.id);
            if (chat != null) return chat.title;
        }
        return !TextUtils.isEmpty(holder.name) ? holder.name
                : !TextUtils.isEmpty(holder.username) ? "@" + holder.username : String.valueOf(holder.id);
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == ASSIGN) {
            FGBadgeAssign.ask(this);
        } else if (item.id >= HOLDER && item.id - HOLDER < holders.size()) {
            final FGBadgesApi.Holder holder = holders.get(item.id - HOLDER);
            presentFragment(new FGBadgeEditActivity(holder.id, holder.name, holder.username));
        }
    }
}
