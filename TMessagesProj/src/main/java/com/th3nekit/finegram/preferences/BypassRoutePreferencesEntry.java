/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.preferences;

import android.text.TextUtils;

import static org.telegram.messenger.LocaleController.getString;

import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;

import java.util.ArrayList;

import com.th3nekit.finegram.helpers.FGNetwork;
import com.th3nekit.finegram.net.bypass.FGBypassConfig;
import com.th3nekit.finegram.net.bypass.FGBypassController;
import com.th3nekit.finegram.net.bypass.TgwsRoute;
import com.th3nekit.finegram.net.bypass.FGBypassVless;
import com.th3nekit.finegram.net.bypass.WsBypassCore;
import com.th3nekit.finegram.net.bypass.ProxyApplier;

public class BypassRoutePreferencesEntry extends BaseCGPreferencesEntry {

    private static final int TGWS_ROW = 1;
    private static final int RELAY_ROW = 2;
    private static final int MIXED_ROW = 3;
    private static final int WAYLINE_ROW = 4;

    private static final int MEASURE_DC = 2;

    private boolean measuring;
    private int tgwsPing;
    private boolean resumed;
    private final Runnable refreshState = new Runnable() {
        @Override public void run() {
            if (!resumed) return;
            updateRows(false);
            AndroidUtilities.runOnUIThread(this, 1000);
        }
    };

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.FG_Bypass_Route);
    }

    @Override
    public void onResume() {
        super.onResume();
        resumed = true;
        AndroidUtilities.cancelRunOnUIThread(refreshState);
        AndroidUtilities.runOnUIThread(refreshState);
        measure();
    }

    @Override
    public void onPause() {
        resumed = false;
        AndroidUtilities.cancelRunOnUIThread(refreshState);
        super.onPause();
    }

    @Override
    public void onFragmentDestroy() {
        resumed = false;
        AndroidUtilities.cancelRunOnUIThread(refreshState);
        super.onFragmentDestroy();
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        final int source = FGBypassConfig.source;

        if (FGBypassConfig.enabled && ProxyApplier.hasForeignProxy()) {
            items.add(UItem.asShadow(getString(R.string.FG_Bypass_Proxy_Pause_Desc)));
        }
        items.add(UItem.asRadio2(MIXED_ROW, getString(R.string.FG_Bypass_Vless_Mixed),
                        getString(R.string.FG_Bypass_Vless_Mixed_Short))
                .setChecked(source == FGBypassConfig.SOURCE_MIXED));
        items.add(UItem.asRadio2(WAYLINE_ROW, getString(R.string.FG_Bypass_Route_Wayline),
                        getString(R.string.FG_Bypass_Route_Wayline_Short))
                .setChecked(source == FGBypassConfig.SOURCE_WAYLINE));
        final CharSequence tgws = pingText(tgwsPing);
        items.add(UItem.asRadio2(TGWS_ROW, getString(R.string.FG_Bypass_Route_Tgws),
                        TextUtils.isEmpty(tgws) ? getString(R.string.FG_Bypass_Tgws_Short) : tgws)
                .setChecked(source == FGBypassConfig.SOURCE_TGWS));
        items.add(UItem.asRadio2(RELAY_ROW, getString(R.string.FG_Bypass_Vless_Own),
                        vlessText())
                .setChecked(source == FGBypassConfig.SOURCE_RELAY));
        items.add(UItem.asShadow(getString(source == FGBypassConfig.SOURCE_MIXED ? R.string.FG_Bypass_Vless_Mixed_Desc
                : source == FGBypassConfig.SOURCE_WAYLINE ? R.string.FG_Bypass_Route_Wayline_Desc
                : source == FGBypassConfig.SOURCE_TGWS ? R.string.FG_Bypass_Vless_Tgws_Desc : R.string.FG_Bypass_Vless_Own_Desc)));
    }

    private CharSequence vlessText() {
        if (FGBypassConfig.enabled && ProxyApplier.hasForeignProxy()) return getString(R.string.FG_Bypass_Status_Proxy);
        switch (FGBypassVless.state()) {
            case "authorizing": return getString(R.string.FG_Bypass_Vless_Authorizing);
            case "connecting": return getString(R.string.FG_Bypass_Vless_Connecting);
            case "connected":
                int latency = FGBypassVless.probeLatencyMs();
                return latency > 0 ? LocaleController.formatString(R.string.FG_Bypass_Vless_Ready_Latency, latency)
                        : getString(R.string.FG_Bypass_Vless_Ready);
            default: return WsBypassCore.relayFallbackActive() ? getString(R.string.FG_Bypass_Vless_Fallback)
                    : getString(R.string.FG_Bypass_Vless_Unavailable);
        }
    }

    private CharSequence pingText(int ping) {
        if (FGBypassConfig.enabled && ProxyApplier.hasForeignProxy()) return getString(R.string.FG_Bypass_Status_Proxy);
        if (ping > 0) return LocaleController.formatString(R.string.FG_Bypass_Location_Ping, ping);
        if (ping < 0) return getString(R.string.FG_Bypass_Location_Unreachable);
        return measuring ? getString(R.string.FG_Bypass_Location_Measuring) : "";
    }

    private void measure() {
        if (measuring || !FGBypassConfig.enabled || ProxyApplier.hasForeignProxy()
                || FGBypassConfig.source != FGBypassConfig.SOURCE_TGWS) return;
        measuring = true;
        updateRows(false);
        FGNetwork.execute(() -> {
            final int tgws = TgwsRoute.measure(MEASURE_DC);
            AndroidUtilities.runOnUIThread(() -> {
                tgwsPing = tgws;
                measuring = false;
                if (resumed) updateRows(false);
            });
        });
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == TGWS_ROW) {
            apply(FGBypassConfig.SOURCE_TGWS);
        } else if (item.id == RELAY_ROW) {
            apply(FGBypassConfig.SOURCE_RELAY);
        } else if (item.id == MIXED_ROW) {
            apply(FGBypassConfig.SOURCE_MIXED);
        } else if (item.id == WAYLINE_ROW) {
            apply(FGBypassConfig.SOURCE_WAYLINE);
        }
    }

    private void apply(int source) {
        if (FGBypassConfig.source == source) return;
        FGBypassConfig.setSource(source);
        if (FGBypassConfig.enabled) {
            final FGBypassController controller = FGBypassController.getInstance();
            controller.stop();
            controller.ensureStarted();
        }
        updateRows(true);
        measure();
    }

    @Override
    protected String getKey() {
        return "cg_bypass_route";
    }
}
