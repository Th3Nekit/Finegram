/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.updater;

import android.text.TextUtils;

import org.telegram.messenger.SharedConfig;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URL;

public final class FGUpdateHttp {

    private FGUpdateHttp() {
    }

    public static Proxy activeSocksProxy() {
        if (!SharedConfig.isProxyEnabled()) {
            return null;
        }
        SharedConfig.ProxyInfo info = SharedConfig.currentProxy;
        if (info == null || TextUtils.isEmpty(info.address) || info.port <= 0) {
            return null;
        }
        if (!TextUtils.isEmpty(info.secret) || !TextUtils.isEmpty(info.username)) {
            return null;
        }
        return new Proxy(Proxy.Type.SOCKS, new InetSocketAddress(info.address, info.port));
    }

    public static HttpURLConnection openConnection(URL target, Proxy proxy) throws IOException {
        return (HttpURLConnection) (proxy == null ? target.openConnection() : target.openConnection(proxy));
    }
}
