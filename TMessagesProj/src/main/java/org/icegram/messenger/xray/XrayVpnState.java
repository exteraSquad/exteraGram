package org.icegram.messenger.xray;

import android.net.NetworkCapabilities;

import org.json.JSONObject;

final class XrayVpnState {
    enum Action { NONE, SUSPEND, RESTORE }
    boolean active;
    boolean disabledByVpn;
    boolean manualChanged;

    XrayVpnState() {}
    XrayVpnState(JSONObject value) {
        active = value.optBoolean("active");
        disabledByVpn = value.optBoolean("disabledByVpn");
        manualChanged = value.optBoolean("manualChanged");
    }

    static boolean isVpn(NetworkCapabilities capabilities) {
        return capabilities != null && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
    }

    Action network(boolean vpn, boolean proxyEnabled) {
        if (vpn == active) return Action.NONE;
        active = vpn;
        if (vpn) {
            disabledByVpn = proxyEnabled;
            manualChanged = false;
            return proxyEnabled ? Action.SUSPEND : Action.NONE;
        }
        boolean restore = disabledByVpn && !manualChanged;
        disabledByVpn = false;
        manualChanged = false;
        return restore ? Action.RESTORE : Action.NONE;
    }

    void manualChange() {
        if (!active) return;
        manualChanged = true;
        disabledByVpn = false;
    }

    JSONObject json() throws Exception {
        return new JSONObject().put("active", active).put("disabledByVpn", disabledByVpn).put("manualChanged", manualChanged);
    }
}
