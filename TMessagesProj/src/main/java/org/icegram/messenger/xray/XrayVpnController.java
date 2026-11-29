package org.icegram.messenger.xray;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Handler;
import android.os.Looper;

import com.exteragram.messenger.proxy.ProxyController;

import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.SharedConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.utils.proxy.ProxySettings;

import java.util.HashSet;
import java.util.concurrent.Executors;

public final class XrayVpnController {
    private static final XrayVpnController INSTANCE = new XrayVpnController();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final HashSet<Network> networks = new HashSet<>();
    private final HashSet<Network> touchedDuringInit = new HashSet<>();
    private XrayVpnState state = new XrayVpnState();
    private volatile boolean systemVpn;
    private volatile boolean applying;
    private boolean initialized;
    private volatile boolean ready;
    private boolean restoreXray;

    private XrayVpnController() {}
    public static boolean isPaused() { return XrayAutomationSettings.pauseVpn() && INSTANCE.systemVpn; }
    static boolean isApplying() { return INSTANCE.applying; }
    static boolean isReady() { return INSTANCE.ready; }

    static void init(Runnable onReady) {
        if (INSTANCE.initialized) { onReady.run(); return; }
        INSTANCE.initialized = true;
        try { INSTANCE.state = new XrayVpnState(new JSONObject(XrayAutomationSettings.preferences().getString("vpnState", "{}"))); }
        catch (Exception ignored) { INSTANCE.state = new XrayVpnState(); }
        INSTANCE.restoreXray = XrayAutomationSettings.preferences().getBoolean("vpnRestoreXray", false);
        java.util.concurrent.ExecutorService executor = Executors.newSingleThreadExecutor();
        executor.execute(() -> {
            ConnectivityManager manager = (ConnectivityManager) ApplicationLoader.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE);
            try {
                manager.registerNetworkCallback(new NetworkRequest.Builder().clearCapabilities()
                        .addTransportType(NetworkCapabilities.TRANSPORT_VPN).build(), INSTANCE.callback);
                for (Network network : manager.getAllNetworks()) {
                    boolean vpn = XrayVpnState.isVpn(manager.getNetworkCapabilities(network));
                    synchronized (INSTANCE.networks) {
                        if (vpn && !INSTANCE.touchedDuringInit.contains(network)) INSTANCE.networks.add(network);
                    }
                }
            } catch (Exception ignored) {}
            INSTANCE.handler.post(() -> {
                INSTANCE.ready = true;
                INSTANCE.update();
                onReady.run();
            });
            executor.shutdown();
        });
    }

    private final ConnectivityManager.NetworkCallback callback = new ConnectivityManager.NetworkCallback() {
        @Override
        public void onCapabilitiesChanged(Network network, NetworkCapabilities capabilities) {
            synchronized (networks) {
                if (!ready) touchedDuringInit.add(network);
                if (XrayVpnState.isVpn(capabilities)) networks.add(network); else networks.remove(network);
            }
            handler.post(INSTANCE::update);
        }

        @Override
        public void onLost(Network network) {
            synchronized (networks) {
                if (!ready) touchedDuringInit.add(network);
                networks.remove(network);
            }
            handler.post(INSTANCE::update);
        }
    };

    public static void settingsChanged() { INSTANCE.handler.post(INSTANCE::update); }

    private void update() {
        if (!ready) return;
        synchronized (networks) { systemVpn = !networks.isEmpty(); }
        ProxyController proxies = ProxyController.getInstance();
        XrayVpnState.Action action = state.network(isPaused(), proxies.isProxyEnabled());
        if (action == XrayVpnState.Action.SUSPEND) {
            SharedConfig.ProxyInfo current = proxies.getCurrentProxy();
            restoreXray = current != null && (current.xray || XrayController.getInstance().wasXrayRequested());
            applying = true;
            try {
                XrayController.getInstance().pauseForVpn();
                MessagesController.getGlobalMainSettings().edit().putBoolean("proxy_enabled", false).apply();
                ConnectionsManager.setProxySettings(false, null);
            } finally { applying = false; }
        }
        persist();
        if (action == XrayVpnState.Action.RESTORE) {
            if (restoreXray) XrayController.getInstance().resumeAfterVpn();
            else {
                SharedConfig.ProxyInfo previous = proxies.getCurrentProxy();
                if (previous != null && previous.settings.isValid()) {
                    applying = true;
                    try {
                        MessagesController.getGlobalMainSettings().edit().putBoolean("proxy_enabled", true).apply();
                        ConnectionsManager.setProxySettings(true, previous.settings);
                    } finally { applying = false; }
                }
            }
        }
        if (isPaused()) {
            XrayController.getInstance().pauseForVpn();
            XrayController.getInstance().cancelMeasurements();
        }
        if (!isPaused()) XrayAutomation.getInstance().enforceDirectPolicy();
        XrayScheduler.sync();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged);
        XrayController.getInstance().notifyStateChanged();
    }

    public static boolean beforeProxyChange(boolean enabled, ProxySettings settings) {
        if (INSTANCE.applying || XrayAutomation.isApplying() || !isPaused()) return false;
        INSTANCE.state.manualChange();
        XrayController.getInstance().forgetVpnRestore();
        INSTANCE.persist();
        if (enabled) MessagesController.getGlobalMainSettings().edit().putBoolean("proxy_enabled", false).apply();
        return enabled;
    }

    static void manualChoice() {
        if (isPaused()) {
            INSTANCE.state.manualChange();
            XrayController.getInstance().forgetVpnRestore();
            XrayAutomation.getInstance().disarm();
            INSTANCE.persist();
        }
    }

    private void persist() {
        try {
            XrayAutomationSettings.preferences().edit().putString("vpnState", state.json().toString())
                    .putBoolean("vpnRestoreXray", restoreXray).apply();
        } catch (Exception ignored) {}
    }
}
