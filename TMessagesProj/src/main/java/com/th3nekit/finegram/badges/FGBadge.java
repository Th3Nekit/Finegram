/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.badges;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;

public final class FGBadge {

    public enum Role {
        DEVELOPER("developer", 1, R.string.FG_Badge_Developer, R.string.FG_Badge_Developer_Desc),
        OFFICIAL("official", 18, R.string.FG_Badge_Official, R.string.FG_Badge_Official_Desc),
        SUPPORTER("supporter", 31, R.string.FG_Badge_Supporter, R.string.FG_Badge_Supporter_Desc),
        TESTER("tester", 41, R.string.FG_Badge_Tester, R.string.FG_Badge_Tester_Desc),
        PLUGINS("plugins", 53, R.string.FG_Badge_Plugins, R.string.FG_Badge_Plugins_Desc),
        HELPER("helper", 72, R.string.FG_Badge_Helper, R.string.FG_Badge_Helper_Desc),
        HUNTER("hunter", 131, R.string.FG_Badge_Hunter, R.string.FG_Badge_Hunter_Desc);

        public final String key;
        public final int icon;
        private final int title;
        private final int description;

        Role(String key, int icon, int title, int description) {
            this.key = key;
            this.icon = icon;
            this.title = title;
            this.description = description;
        }

        public String title() {
            return LocaleController.getString(title);
        }

        public String description() {
            return LocaleController.getString(description);
        }

        public static Role of(String key) {
            for (Role role : values()) {
                if (role.key.equals(key)) return role;
            }
            return null;
        }
    }

    public final Role role;
    public final int icon;
    public final boolean shown;

    public FGBadge(Role role, int icon, boolean shown) {
        this.role = role;
        this.icon = icon >= 1 && icon <= FGBadgeArt.COUNT ? icon : role.icon;
        this.shown = shown;
    }

    public FGBadge withIcon(int icon) {
        return new FGBadge(role, icon, shown);
    }

    public FGBadge withShown(boolean shown) {
        return new FGBadge(role, icon, shown);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof FGBadge && ((FGBadge) other).role == role && ((FGBadge) other).icon == icon && ((FGBadge) other).shown == shown;
    }

    @Override
    public int hashCode() {
        return (role.ordinal() * 31 + icon) * 2 + (shown ? 1 : 0);
    }
}
