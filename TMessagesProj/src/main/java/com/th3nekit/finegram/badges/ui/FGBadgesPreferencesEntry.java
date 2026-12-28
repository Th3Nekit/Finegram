/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.badges.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;

import com.th3nekit.finegram.badges.FGBadge;
import com.th3nekit.finegram.badges.FGBadgeDrawable;
import com.th3nekit.finegram.badges.FGBadges;
import com.th3nekit.finegram.badges.FGBadgesApi;
import com.th3nekit.finegram.core.configs.FinegramAppearanceConfig;
import com.th3nekit.finegram.preferences.BaseCGPreferencesEntry;
import com.th3nekit.finegram.preferences.helpers.SettingsHelper;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

public class FGBadgesPreferencesEntry extends BaseCGPreferencesEntry {

    private final int previewRow = 1;
    private final int enabledRow = 2;
    private final int animationRow = 3;
    private final int mainRow = 4;
    private final int assignRow = 5;
    private final int holdersRow = 6;
    private final int underNameRow = 7;
    private final int badgeRow = 100;

    private final EnumMap<FGBadge.Role, FGBadgeRow> rows = new EnumMap<>(FGBadge.Role.class);
    private List<FGBadge> badges = new ArrayList<>();
    private FGBadgePreview preview;
    private String nick;
    private int reorderSection = -1;
    private boolean loading;
    private boolean online;
    private boolean asked;

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.FG_Badges);
    }

    @Override
    public boolean onFragmentCreate() {
        badges = new ArrayList<>(FGBadges.stored(getUserConfig().getClientUserId()));
        nick = FGBadges.storedNick(getUserConfig().getClientUserId());
        return super.onFragmentCreate();
    }

    @Override
    public View createView(Context context) {
        final View view = super.createView(context);
        listView.listenReorder(this::onReordered);
        listView.allowReorder(true);
        return view;
    }

    private void onReordered(int section, ArrayList<UItem> reordered) {
        if (section != reorderSection) return;
        final List<FGBadge> after = new ArrayList<>();
        for (UItem item : reordered) {
            for (FGBadge badge : badges) {
                if (item.id == badgeRow + badge.role.ordinal()) after.add(badge);
            }
        }
        if (after.size() == badges.size() && !after.equals(badges)) arrange(after, nick);
        else updateRows(true);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!asked) {
            asked = true;
            load();
        }
    }

    @Override
    public void clearViews() {
        super.clearViews();
        rows.clear();
        preview = null;
    }

    private void load() {
        loading = true;
        FGBadgesApi.loadMine(currentAccount, (mine, chosen, reachable) -> {
            nick = chosen;
            loading = false;
            online = reachable;
            badges = new ArrayList<>(mine);
            updateRows(true);
        });
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        final boolean enabled = FinegramAppearanceConfig.INSTANCE.getBadges();
        if (getContext() != null) {
            if (preview == null) preview = new FGBadgePreview(getContext(), getResourceProvider());
            preview.bind(currentAccount, getUserConfig().getCurrentUser(), null, enabled ? badges : new ArrayList<>(), nick);
            items.add(SettingsHelper.asCustomWithBackground(previewRow, preview, FGBadgePreview.HEIGHT));
            items.add(UItem.asShadow(null));
        }

        items.add(SettingsHelper.asSwitchCG(enabledRow, getString(R.string.FG_Badges_Show), getString(R.string.FG_Badges_Show_Desc))
                .setChecked(enabled)
                .slug("show"));
        if (enabled) {
            items.add(SettingsHelper.asSwitchCG(animationRow, getString(R.string.FG_Badges_Animation), getString(R.string.FG_Badges_Animation_Desc))
                    .setChecked(FinegramAppearanceConfig.INSTANCE.getBadgeAnimation())
                    .slug("animation"));
            items.add(SettingsHelper.asSwitchCG(underNameRow, getString(R.string.FG_Badges_UnderName), getString(R.string.FG_Badges_UnderName_Desc))
                    .setChecked(FinegramAppearanceConfig.INSTANCE.getBadgeUnderName())
                    .slug("underName"));
        }
        items.add(UItem.asShadow(null));

        if (getContext() != null && !badges.isEmpty()) {
            items.add(UItem.asHeader(getString(R.string.FG_Badges_Mine)));
            if (badges.size() > 1 || arranging()) {
                final FGBadge main = FGBadges.nickBadge(badges, nick);
                items.add(UItem.asButton(mainRow, getString(R.string.FG_Badges_Main),
                        main != null ? main.role.title() : getString("".equals(nick) ? R.string.FG_Badges_Main_Without : R.string.FG_Badges_Main_None)).slug("main"));
            }
            reorderSection = arranging() && badges.size() > 1 ? adapter.reorderSectionStart() : -1;
            for (FGBadge badge : badges) {
                items.add(SettingsHelper.asCustomWithBackground(badgeRow + badge.role.ordinal(), row(badge), FGBadgeRow.HEIGHT));
            }
            if (reorderSection >= 0) adapter.reorderSectionEnd();
        }
        items.add(UItem.asShadow(status()));

        if (FGBadgesApi.canAssign(currentAccount)) {
            items.add(UItem.asHeader(getString(R.string.FG_Badges_Assign_Header)));
            items.add(UItem.asButton(assignRow, R.drawable.msg_addcontact, getString(R.string.FG_Badges_Assign)));
            items.add(UItem.asButton(holdersRow, R.drawable.msg_groups, getString(R.string.FG_Badges_Holders)));
            items.add(UItem.asShadow(getString(R.string.FG_Badges_Assign_Info)));
        }
    }

    private CharSequence status() {
        if (loading) return getString(R.string.FG_Badges_Loading);
        if (!online && asked) return getString(FGBadgesApi.canAssign(currentAccount) ? R.string.FG_Badges_Offline_Owner : R.string.FG_Badges_Offline);
        if (badges.isEmpty()) return getString(R.string.FG_Badges_None);
        final boolean developer = find(FGBadge.Role.DEVELOPER) != null;
        final String info = getString(developer ? R.string.FG_Badges_Mine_Info_Icon : R.string.FG_Badges_Mine_Info);
        return reorderSection >= 0 ? info + " " + getString(R.string.FG_Badges_Mine_Info_Order) : info;
    }

    private boolean arranging() {
        return online && FGBadgesApi.canArrange();
    }

    private FGBadgeRow row(FGBadge badge) {
        FGBadgeRow row = rows.get(badge.role);
        final boolean fresh = row == null;
        if (fresh) rows.put(badge.role, row = new FGBadgeRow(getContext(), badge.role, getResourceProvider()));
        row.bind(badge.icon, badge.shown, !fresh, () -> toggle(badge.role),
                badge.role == FGBadge.Role.DEVELOPER ? () -> chooseIcon(badge.role) : null);
        row.setMovable(reorderSection >= 0);
        return row;
    }

    private FGBadge find(FGBadge.Role role) {
        for (FGBadge badge : badges) {
            if (badge.role == role) return badge;
        }
        return null;
    }

    private void toggle(FGBadge.Role role) {
        final FGBadge badge = find(role);
        if (badge != null) change(badge.withShown(!badge.shown), false);
    }

    private void chooseNick(String chosen) {
        if (!TextUtils.equals(nick, chosen)) arrange(badges, chosen);
    }

    private void arrange(List<FGBadge> after, String chosen) {
        final List<FGBadge> before = badges;
        final String previous = nick;
        badges = after;
        nick = chosen;
        updateRows(true);
        FGBadgesApi.arrangeMine(currentAccount, after, chosen, result -> {
            if (result == FGBadgesApi.Result.FAILED) {
                if (badges == after && TextUtils.equals(nick, chosen)) {
                    badges = before;
                    nick = previous;
                }
                failed();
            }
        });
    }

    private void failed() {
        updateRows(true);
        if (getContext() != null && !isFinished) {
            BulletinFactory.of(this).createErrorBulletin(getString(R.string.FG_Badges_Failed)).show();
        }
    }

    private void choose(FGBadge.Role role) {
        final FGBadge badge = find(role), main = FGBadges.main(badges);
        if (badge != null && (main == null || main.role != role)) change(badge.withShown(true), true);
    }

    private void chooseIcon(FGBadge.Role role) {
        final FGBadge badge = find(role);
        if (badge == null) return;
        presentFragment(new FGBadgeIconsActivity(badge.icon, icon -> {
            final FGBadge current = find(role);
            if (current != null && current.icon != icon) change(current.withIcon(icon), false);
        }));
    }

    private void change(FGBadge changed, boolean main) {
        final List<FGBadge> before = badges;
        final List<FGBadge> after = new ArrayList<>();
        if (main) after.add(changed);
        for (FGBadge badge : before) {
            if (badge.role != changed.role) after.add(badge);
            else if (!main) after.add(changed);
        }
        badges = after;
        updateRows(true);
        FGBadgesApi.changeMine(currentAccount, changed, main, after, nick, result -> {
            if (result == FGBadgesApi.Result.FAILED) {
                if (badges == after) badges = before;
                failed();
            }
        });
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == enabledRow) {
            final boolean enabled = !FinegramAppearanceConfig.INSTANCE.getBadges();
            FinegramAppearanceConfig.INSTANCE.setBadges(enabled);
            SettingsHelper.updateCheckState(view, enabled);
            FGBadges.notifyChanged();
            updateRows(true);
        } else if (item.id == underNameRow) {
            FinegramAppearanceConfig.INSTANCE.setBadgeUnderName(!FinegramAppearanceConfig.INSTANCE.getBadgeUnderName());
            SettingsHelper.updateCheckState(view, FinegramAppearanceConfig.INSTANCE.getBadgeUnderName());
            updateRows(true);
        } else if (item.id == animationRow) {
            final boolean enabled = !FinegramAppearanceConfig.INSTANCE.getBadgeAnimation();
            FinegramAppearanceConfig.INSTANCE.setBadgeAnimation(enabled);
            SettingsHelper.updateCheckState(view, enabled);
            FGBadges.notifyChanged();
            rows.clear();
            updateRows(true);
        } else if (item.id == mainRow) {
            final ItemOptions options = ItemOptions.makeOptions(this, view);
            final boolean arranging = arranging();
            if (arranging) {
                options.add(R.drawable.msg_cancel, getString(R.string.FG_Badges_Main_Without), () -> chooseNick(""));
                options.add(R.drawable.msg_list, getString(R.string.FG_Badges_Main_First), () -> chooseNick(null));
                options.addGap();
            }
            for (FGBadge badge : badges) {
                options.add(new FGBadgeDrawable(badge.icon, AndroidUtilities.dp(24), getThemedColor(Theme.key_actionBarDefaultSubmenuItemIcon)),
                        badge.role.title(), () -> {
                            if (arranging) chooseNick(badge.role.key);
                            else choose(badge.role);
                        });
            }
            options.setGravity(LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT).show();
        } else if (item.id == assignRow) {
            FGBadgeAssign.ask(this);
        } else if (item.id == holdersRow) {
            presentFragment(new FGBadgeHoldersActivity());
        }
    }

    @Override
    protected String getKey() {
        return "cg_badges";
    }
}
