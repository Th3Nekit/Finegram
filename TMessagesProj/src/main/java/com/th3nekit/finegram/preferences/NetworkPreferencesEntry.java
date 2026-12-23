/**
 * This is the source code of Finegram for Android.
 * It is licensed under GNU GPL v. 2 or later.
 *
 * Based on Cherrygram (Copyright github.com/arsLan4k1390, 2022-2026),
 * itself based on Telegram for Android (github.com/DrKLO/Telegram).
 */
/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.preferences;

import static org.telegram.messenger.LocaleController.formatString;
import static org.telegram.messenger.LocaleController.getString;

import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.ProxyListActivity;

import java.util.ArrayList;

import com.th3nekit.finegram.net.bypass.FGBypassConfig;
import com.th3nekit.finegram.net.bypass.FGBypassController;
import com.th3nekit.finegram.net.bypass.FGBypassLocations;
import com.th3nekit.finegram.preferences.helpers.SettingsHelper;

public class NetworkPreferencesEntry extends BaseCGPreferencesEntry
        implements NotificationCenter.NotificationCenterDelegate {

    private final int enabledRow = 1;
    private final int locationRow = 2;
    private final int routeRow = 3;
    private final int proxyRow = 4;
    private final int suspendOnVpnRow = 5;
    private final int disableProxyOnVpnRow = 1005;
    private final int speedRow = 1006;

    private final FGBypassController controller = FGBypassController.getInstance();

    private Runnable statusReloader;
    private Runnable statusPoll;
    private NotificationCenter telegramStateObserver;

    @Override
    protected String getKey() {
        return "cg_network";
    }

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.FG_Menu_Network);
    }

    @Override
    public boolean onFragmentCreate() {
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.proxySettingsChanged);
        return super.onFragmentCreate();
    }

    @Override
    public void onResume() {
        super.onResume();
        stopObservingStatus();
        statusReloader = new Runnable() {
            @Override
            public void run() {
                if (statusReloader == this) {
                    updateRows(false);
                }
            }
        };
        controller.setSettingsReloader(statusReloader);
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.activeAccountChanged);
        updateRows(false);
    }

    @Override
    public void onPause() {
        stopObservingStatus();
        super.onPause();
    }

    private void stopObservingStatus() {
        Runnable reloader = statusReloader;
        statusReloader = null;
        if (reloader != null) {
            controller.removeSettingsReloader(reloader);
            NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.activeAccountChanged);
        }
        cancelStatusPoll();
        observeTelegramState(false);
    }

    private void observeTelegramState(boolean enabled) {
        NotificationCenter next = enabled ? getNotificationCenter() : null;
        if (telegramStateObserver == next) return;
        if (telegramStateObserver != null) {
            telegramStateObserver.removeObserver(this, NotificationCenter.didUpdateConnectionState);
        }
        telegramStateObserver = next;
        if (next != null) {
            next.addObserver(this, NotificationCenter.didUpdateConnectionState);
        }
    }

    @Override
    public void onFragmentDestroy() {
        stopObservingStatus();
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.proxySettingsChanged);
        super.onFragmentDestroy();
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (statusReloader == null) return;
        if (id == NotificationCenter.proxySettingsChanged || id == NotificationCenter.activeAccountChanged
                || (id == NotificationCenter.didUpdateConnectionState && telegramStateObserver != null
                    && FGBypassConfig.enabled && account == getCurrentAccount()
                    && account == UserConfig.selectedAccount)) {
            updateRows(false);
        }
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        final boolean enabled = FGBypassConfig.enabled;
        final boolean renderStatus = adapter != null && statusReloader != null;
        final String state = enabled && renderStatus ? controller.getConnectionState() : FGBypassController.STATE_OFF;
        final CharSequence subtitle = enabled && !renderStatus ? null : statusText(state);

        items.add(SettingsHelper.asSwitchCG(enabledRow, getString(R.string.FG_Bypass_Enable), subtitle)
                .setChecked(enabled)
        );
        final boolean showTelegramState = enabled && renderStatus
                && (FGBypassController.STATE_RUNNING.equals(state)
                    || FGBypassController.STATE_STARTING.equals(state)
                    || FGBypassController.STATE_FAILED.equals(state));
        final int fragmentAccount = getCurrentAccount();
        final boolean readTelegramState = showTelegramState && fragmentAccount == UserConfig.selectedAccount
                && getUserConfig().isClientActivated();
        if (adapter != null) {
            observeTelegramState(readTelegramState);
        }
        if (showTelegramState) {
            int telegramState = readTelegramState
                    ? ConnectionsManager.getCachedConnectionState(fragmentAccount)
                    : ConnectionsManager.ConnectionStateUnknown;
            items.add(UItem.asShadow(formatString(R.string.FG_NetworkStatus_Telegram,
                    getString(telegramStateText(telegramState)))));
        }
        items.add(UItem.asButton(locationRow, R.drawable.fg_globe_24, getString(R.string.FG_Bypass_Location),
                locationText()));
        items.add(UItem.asButton(routeRow, R.drawable.fg_route_24, getString(R.string.FG_Bypass_Route),
                routeText()));
        items.add(UItem.asButton(proxyRow, R.drawable.fg_server_24, getString(R.string.FG_Bypass_OpenProxy)));
        if (FGBypassController.STATE_PROXY.equals(state)) {
            items.add(UItem.asShadow(getString(R.string.FG_Bypass_Proxy_Pause_Desc)));
        }
        items.add(UItem.asShadow(getString(R.string.FG_Bypass_Desc)));

        items.add(SettingsHelper.asSwitchCG(suspendOnVpnRow, getString(R.string.FG_Bypass_SuspendOnVpn))
                .setChecked(FGBypassConfig.suspendOnVpn)
        );
        items.add(UItem.asShadow(getString(R.string.FG_Bypass_SuspendOnVpn_Desc)));

        items.add(SettingsHelper.asSwitchCG(disableProxyOnVpnRow,
                        getString(R.string.FG_Proxy_DisableOnVpn))
                .setChecked(FGBypassConfig.disableProxyOnVpn)
        );
        items.add(UItem.asShadow(getString(R.string.FG_Proxy_DisableOnVpn_Desc)));

        items.add(UItem.asButton(speedRow, R.drawable.msg_speed, getString(R.string.FG_NetworkSpeed_Title)).slug("speed"));
        items.add(UItem.asShadow(getString(R.string.FG_NetworkSpeed_Desc)));


        boolean settled = FGBypassController.STATE_RUNNING.equals(state)
                || FGBypassController.STATE_FAILED.equals(state)
                || FGBypassController.STATE_VPN.equals(state)
                || FGBypassController.STATE_PROXY.equals(state);
        if (adapter != null) {
            if (enabled && !settled && renderStatus) {
                schedulePoll();
            } else {
                cancelStatusPoll();
            }
        }
    }

    private void schedulePoll() {
        if (statusPoll != null) return;
        statusPoll = new Runnable() {
            @Override
            public void run() {
                if (statusPoll != this) return;
                statusPoll = null;
                if (statusReloader != null && FGBypassConfig.enabled) {
                    updateRows(false);
                }
            }
        };
        AndroidUtilities.runOnUIThread(statusPoll, 1000);
    }

    private void cancelStatusPoll() {
        Runnable poll = statusPoll;
        statusPoll = null;
        if (poll != null) {
            AndroidUtilities.cancelRunOnUIThread(poll);
        }
    }

    private CharSequence statusText(String state) {
        switch (state) {
            case FGBypassController.STATE_RUNNING:
                return getString(R.string.FG_NetworkStatus_LocalReady);
            case FGBypassController.STATE_STARTING:
                return getString(R.string.FG_Bypass_Connecting);
            case FGBypassController.STATE_FAILED:
                return getString(R.string.FG_Bypass_Status_Failed);
            case FGBypassController.STATE_PROXY:
                return getString(R.string.FG_Bypass_Status_Proxy);
            case FGBypassController.STATE_VPN:
                return getString(R.string.FG_Bypass_Status_Vpn);
            default:
                return getString(R.string.FG_Bypass_Status_Off);
        }
    }

    private static int telegramStateText(int state) {
        switch (state) {
            case ConnectionsManager.ConnectionStateConnected:
            case ConnectionsManager.ConnectionStateUpdating:
                return R.string.FG_NetworkStatus_TelegramConnected;
            case ConnectionsManager.ConnectionStateConnecting:
            case ConnectionsManager.ConnectionStateConnectingToProxy:
                return R.string.FG_NetworkStatus_TelegramConnecting;
            case ConnectionsManager.ConnectionStateWaitingForNetwork:
                return R.string.FG_NetworkStatus_TelegramWaiting;
            default:
                return R.string.FG_NetworkStatus_TelegramUnknown;
        }
    }

    private CharSequence routeText() {
        if (FGBypassConfig.waylineOnly()) {
            return getString(R.string.FG_Bypass_Route_Wayline);
        }
        return getString(FGBypassConfig.mixedRouting() ? R.string.FG_Bypass_Route_Mixed : FGBypassConfig.tgwsFirst()
                ? R.string.FG_Bypass_Route_Tgws : R.string.FG_Bypass_Route_Relay);
    }

    private CharSequence locationText() {
        FGBypassLocations.Location location = FGBypassLocations.selected();
        return location != null ? location.label() : getString(R.string.FG_Bypass_Location_Auto);
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == enabledRow) {
            FGBypassConfig.setEnabled(!FGBypassConfig.enabled);
            SettingsHelper.updateCheckState(view, FGBypassConfig.enabled);
            if (FGBypassConfig.enabled) {
                controller.ensureStarted();
            } else {
                controller.stop();
            }
            updateRows(false);
        } else if (item.id == locationRow) {
            presentFragment(new BypassLocationPreferencesEntry());
        } else if (item.id == routeRow) {
            presentFragment(new BypassRoutePreferencesEntry());
        } else if (item.id == speedRow) {
            presentFragment(new NetworkSpeedPreferencesEntry());
        } else if (item.id == proxyRow) {
            presentFragment(new ProxyListActivity());
        } else if (item.id == disableProxyOnVpnRow) {
            FGBypassConfig.setDisableProxyOnVpn(!FGBypassConfig.disableProxyOnVpn);
            SettingsHelper.updateCheckState(view, FGBypassConfig.disableProxyOnVpn);
            controller.reevaluateForVpnToggle();
        } else if (item.id == suspendOnVpnRow) {
            FGBypassConfig.setSuspendOnVpn(!FGBypassConfig.suspendOnVpn);
            SettingsHelper.updateCheckState(view, FGBypassConfig.suspendOnVpn);
            controller.reevaluateForVpnToggle();
            updateRows(false);
        }
    }
}
