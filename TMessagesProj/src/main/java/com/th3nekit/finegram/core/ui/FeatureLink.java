/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui;

import java.net.URI;

public final class FeatureLink {
    private FeatureLink() {}

    public static String parse(String value) {
        if (value == null || value.length() > 256) return null;
        try {
            URI uri = new URI(value);
            if (!"https".equals(uri.getScheme()) || !"fin.th3web.com".equalsIgnoreCase(uri.getHost())
                    || uri.getRawUserInfo() != null || uri.getPort() != -1 && uri.getPort() != 443
                    || uri.getRawQuery() != null || uri.getRawFragment() != null) return null;
            String path = uri.getRawPath();
            if (path == null || !path.startsWith("/finegram/open/")) return null;
            String name = path.substring(15);
            switch (name) {
                case "split": case "floating":
                case "lyrics": case "bypass": case "profile": return name;
                default: return null;
            }
        } catch (Exception ignored) {
            return null;
        }
    }

    public static final class Request {
        public final String name;
        public int account;
        public long owner;

        public Request(String name, int account, long owner) {
            if (parse("https://fin.th3web.com/finegram/open/" + name) == null) throw new IllegalArgumentException();
            this.name = name;
            this.account = account;
            this.owner = owner;
        }

        public boolean accepts(int currentAccount, long currentOwner) {
            if (currentOwner == 0) return false;
            if (owner == 0) {
                account = currentAccount;
                owner = currentOwner;
            }
            return account == currentAccount && owner == currentOwner;
        }
    }
}
