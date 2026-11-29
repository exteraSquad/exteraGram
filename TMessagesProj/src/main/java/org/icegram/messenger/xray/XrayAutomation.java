package org.icegram.messenger.xray;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.exteragram.messenger.proxy.ProxyController;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.utils.proxy.ProxySettings;

import java.util.ArrayList;
import java.util.Comparator;

public final class XrayAutomation implements NotificationCenter.NotificationCenterDelegate {
    private static final XrayAutomation INSTANCE = new XrayAutomation();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private XrayLadderState state = new XrayLadderState();
    private volatile boolean armed;
    private boolean initialized;
    private boolean checking;
    private volatile boolean applying;
    private int revision;
    private SharedConfig.ProxyInfo successfulAuto;
    private int autoWins;
    private long autoEvidence;

    private XrayAutomation() {}
    public static XrayAutomation getInstance() { return INSTANCE; }
    public static boolean ownsSwitching() { return INSTANCE.armed && XrayAutomationSettings.ladder() || XrayVpnController.isPaused(); }
    static boolean isApplying() { return INSTANCE.applying; }
    public boolean isArmed() { return armed; }
    public String tier() { return armed ? state.tier.name() : "OFF"; }
    public String reason() { return state.reason; }
    boolean shouldProbeXray() { return !ownsSwitching() || state.tier == XrayLadderState.Tier.XRAY || state.recoveryDue(System.currentTimeMillis()); }

    void init() {
        if (initialized) return;
        initialized = true;
        armed = XrayController.isSupported() && XrayAutomationSettings.preferences().getBoolean("armed", false);
        try { state = new XrayLadderState(new JSONObject(XrayAutomationSettings.preferences().getString("ladderState", "{}"))); }
        catch (Exception ignored) { state = new XrayLadderState(); }
        for (int account = 0; account < UserConfig.MAX_ACCOUNT_COUNT; account++) {
            NotificationCenter.getInstance(account).addObserver(this, NotificationCenter.didUpdateConnectionState);
        }
    }

    void arm() {
        revision++;
        armed = true;
        state = new XrayLadderState();
        persist();
    }

    void disarm() {
        revision++;
        armed = false;
        state.reason = "manual";
        persist();
    }

    void disableRequested() {
        disarm();
        applying = true;
        try {
            XrayController.getInstance().stopForAutomation();
            android.content.SharedPreferences.Editor editor = MessagesController.getGlobalMainSettings().edit();
            ProxySettings.EMPTY.toSharedPreferences(editor);
            editor.putBoolean("proxy_enabled", false).apply();
            ProxyController.getInstance().setCurrentProxy(null);
            ConnectionsManager.setProxySettings(false, null);
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged);
        } finally { applying = false; }
    }

    public static void onProxyChanged(boolean enabled, ProxySettings settings) {
        if (INSTANCE.applying || XrayVpnController.isApplying() || enabled && XrayController.isEndpoint(settings)) return;
        Runnable manual = () -> { if (!INSTANCE.applying) INSTANCE.disarm(); };
        if (Looper.myLooper() == Looper.getMainLooper()) manual.run(); else INSTANCE.handler.post(manual);
    }

    void round(JSONObject snapshot, XrayController.Callback callback) {
        if (!ownsSwitching() || XrayVpnController.isPaused() || checking) { callback.onComplete(true); return; }
        if ((state.tier == XrayLadderState.Tier.DIRECT || state.tier == XrayLadderState.Tier.BLOCKED)
                && !state.recoveryDue(System.currentTimeMillis())) { callback.onComplete(true); return; }
        checking = true;
        int token = revision;
        long now = System.currentTimeMillis();
        XrayStability.Parameters parameters = new XrayStability.Parameters(XrayAutomationSettings.sensitivity());
        JSONObject selected = node(snapshot, XrayController.getInstance().getSelectedId());
        boolean currentHealthy = XrayController.getInstance().isCoreRunning() && selected != null
                && !selected.optBoolean("service") && selected.optLong("ping", -1) > 0
                && now - selected.optLong("checkedAt") <= XrayAutomationSettings.interval() * 120_000L;
        boolean needAuto = state.tier != XrayLadderState.Tier.XRAY || !currentHealthy;
        ArrayList<SharedConfig.ProxyInfo> automatic = new ArrayList<>();
        ProxyController proxies = ProxyController.getInstance();
        if (needAuto) for (SharedConfig.ProxyInfo proxy : proxies.getProxyList()) {
            if (!proxy.xray && proxies.isAutomaticProxy(proxy) && proxy.settings.getType() == ProxySettings.Type.MTPROTO) automatic.add(proxy);
        }
        automatic.sort(Comparator.comparingLong(proxy -> proxy == proxies.getCurrentProxy() ? -1 : proxy.ping > 0 ? proxy.ping : Long.MAX_VALUE));
        autoEvidence = 0;
        probeAutomatic(automatic, 0, null, token, best -> {
            checking = false;
            if (token != revision || !ownsSwitching() || XrayVpnController.isPaused()) { callback.onComplete(true); return; }
            long checked = System.currentTimeMillis();
            if (best != null && best == successfulAuto) autoWins++;
            else { successfulAuto = best; autoWins = best == null ? 0 : 1; }
            long evidence = state.tier == XrayLadderState.Tier.XRAY ? selected == null ? 0 : selected.optLong("checkedAt")
                    : automatic.isEmpty() ? checked : autoEvidence;
            XrayLadderState before = state.copy();
            boolean healthy = state.tier == XrayLadderState.Tier.XRAY ? currentHealthy : best != null;
            boolean moved = state.currentCheck(healthy, evidence, best != null, XrayAutomationSettings.allowDirect(), checked, parameters);
            String upperNode = stableNode(snapshot, checked);
            if (!moved && state.recoveryDue(checked)) {
                XrayLadderState.Tier upper = !upperNode.isEmpty() ? XrayLadderState.Tier.XRAY
                        : autoWins >= 3 ? XrayLadderState.Tier.AUTO : null;
                JSONObject upperEvidence = node(snapshot, upperNode);
                long recoveryEvidence = upper == XrayLadderState.Tier.XRAY && upperEvidence != null
                        ? upperEvidence.optLong("checkedAt") : autoEvidence;
                moved = state.recovery(upper, recoveryEvidence, checked, parameters);
            }
            persist();
            if (moved || state.tier == XrayLadderState.Tier.AUTO && best != null && best != proxies.getCurrentProxy()
                    && (proxies.getCurrentProxy() == null || !proxies.getCurrentProxy().available)) {
                boolean recoveringXray = moved && state.tier == XrayLadderState.Tier.XRAY;
                apply(best, upperNode, success -> {
                    if (!success && recoveringXray && token == revision && !XrayVpnController.isPaused()) {
                        state = before;
                        state.recovery(null, System.currentTimeMillis(), parameters);
                        persist();
                    }
                    callback.onComplete(success);
                });
            } else callback.onComplete(true);
        });
    }

    private interface AutoCallback { void done(SharedConfig.ProxyInfo best); }

    private void probeAutomatic(ArrayList<SharedConfig.ProxyInfo> values, int index, SharedConfig.ProxyInfo best, int token, AutoCallback callback) {
        if (token != revision || index >= Math.min(3, values.size())) { callback.done(best); return; }
        SharedConfig.ProxyInfo candidate = values.get(index);
        XrayCheckBudget.Lease lease = XrayCheckBudget.acquire();
        if (lease == null) { callback.done(best); return; }
        boolean[] completed = {false};
        long started = SystemClock.elapsedRealtime();
        Runnable timeout = () -> {
            if (completed[0]) return;
            completed[0] = true;
            autoEvidence = System.currentTimeMillis();
            callback.done(best);
        };
        handler.postDelayed(timeout, 8_000);
        try {
            ConnectionsManager.getInstance(UserConfig.selectedAccount).checkProxy(candidate.settings, ping -> {
                lease.close();
                handler.post(() -> {
                    if (completed[0]) return;
                    completed[0] = true;
                    handler.removeCallbacks(timeout);
                    if (token != revision || XrayVpnController.isPaused()) { callback.done(null); return; }
                    autoEvidence = System.currentTimeMillis();
                    candidate.available = ping >= 0;
                    candidate.ping = ping < 0 ? 0 : Math.max(1, SystemClock.elapsedRealtime() - started);
                    candidate.availableCheckTime = SystemClock.elapsedRealtime();
                    SharedConfig.ProxyInfo next = candidate.available && (best == null || candidate.ping < best.ping) ? candidate : best;
                    probeAutomatic(values, index + 1, next, token, callback);
                });
            });
        } catch (Exception ignored) {
            lease.close();
            handler.removeCallbacks(timeout);
            completed[0] = true;
            autoEvidence = System.currentTimeMillis();
            callback.done(best);
        }
    }

    private String stableNode(JSONObject snapshot, long now) {
        JSONArray nodes = snapshot.optJSONArray("nodes");
        String pinned = XrayAutomationSettings.pinned();
        String best = "";
        double score = 0;
        if (nodes != null) for (int index = 0; index < nodes.length(); index++) {
            JSONObject node = nodes.optJSONObject(index);
            if (node == null || !pinned.isEmpty() && !pinned.equals(node.optString("id"))) continue;
            JSONObject health = node.optJSONObject("health");
            if (health != null && health.optBoolean("stable") && !node.optBoolean("service")
                    && now - node.optLong("checkedAt") <= XrayAutomationSettings.interval() * 120_000L && health.optDouble("score") > score) {
                best = node.optString("id");
                score = health.optDouble("score");
            }
        }
        return best;
    }

    private static JSONObject node(JSONObject snapshot, String id) {
        JSONArray nodes = snapshot.optJSONArray("nodes");
        if (nodes != null) for (int index = 0; index < nodes.length(); index++) {
            JSONObject node = nodes.optJSONObject(index);
            if (node != null && id.equals(node.optString("id"))) return node;
        }
        return null;
    }

    private void apply(SharedConfig.ProxyInfo automatic, String xrayNode, XrayController.Callback callback) {
        if (XrayVpnController.isPaused()) { callback.onComplete(true); return; }
        if (state.tier == XrayLadderState.Tier.XRAY) {
            int token = revision;
            XrayController.getInstance().activateAutomatic(xrayNode, success -> {
                if (!success && token == revision) XrayScheduler.problem();
                callback.onComplete(success);
            });
            return;
        }
        applying = true;
        try {
            XrayController.getInstance().stopForAutomation();
            ProxyController proxies = ProxyController.getInstance();
            SharedConfig.ProxyInfo target = automatic;
            boolean enabled = state.tier != XrayLadderState.Tier.DIRECT;
            if (state.tier == XrayLadderState.Tier.BLOCKED || target == null && enabled) {
                target = new SharedConfig.ProxyInfo(ProxySettings.builder().setAddress("127.0.0.1").setPort(9).build());
                target.xray = true;
                proxies.addXrayProxy(target);
            }
            proxies.setCurrentProxy(enabled ? target : null);
            ProxySettings settings = enabled ? target.settings : ProxySettings.EMPTY;
            android.content.SharedPreferences.Editor editor = MessagesController.getGlobalMainSettings().edit();
            settings.toSharedPreferences(editor);
            editor.putBoolean("proxy_enabled", enabled).apply();
            ConnectionsManager.setProxySettings(enabled, enabled ? settings : null);
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged);
            callback.onComplete(true);
        } finally { applying = false; }
    }

    public void settingsChanged() {
        revision++;
        XrayVpnController.settingsChanged();
        enforceDirectPolicy();
        XrayScheduler.sync();
        XrayController.getInstance().notifyStateChanged();
    }

    void enforceDirectPolicy() {
        if (armed && !XrayVpnController.isPaused() && !XrayAutomationSettings.allowDirect() && state.tier == XrayLadderState.Tier.DIRECT) {
            state.currentCheck(false, System.currentTimeMillis(), false, false, System.currentTimeMillis(),
                    new XrayStability.Parameters(XrayAutomationSettings.sensitivity()));
            persist();
            apply(null, "", success -> {});
        }
    }

    private void persist() {
        try { XrayAutomationSettings.preferences().edit().putBoolean("armed", armed).putString("ladderState", state.json().toString()).apply(); }
        catch (Exception ignored) {}
        XrayScheduler.sync();
        XrayController.getInstance().notifyStateChanged();
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (!ownsSwitching() || account != UserConfig.selectedAccount) return;
        int connection = ConnectionsManager.getInstance(account).getConnectionState();
        if (connection == ConnectionsManager.ConnectionStateConnecting || connection == ConnectionsManager.ConnectionStateConnectingToProxy) {
            XrayScheduler.problem();
        }
    }
}
