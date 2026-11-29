package org.icegram.messenger.xray;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.exteragram.messenger.proxy.AutoProxyScheduler;
import com.exteragram.messenger.proxy.ProxyController;

import org.icegram.messenger.UltraEconomyController;
import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.SharedConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.utils.proxy.ProxySettings;

import java.util.HashSet;

public final class XrayController {
    public interface Callback { void onComplete(boolean success); }

    private static final XrayController INSTANCE = new XrayController();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final HashSet<Runnable> listeners = new HashSet<>();
    private JSONObject snapshot = new JSONObject();
    private XrayIpc probe;
    private XrayIpc core;
    private ProxySettings endpoint;
    private boolean wanted;
    private boolean initialized;
    private int generation;
    private int operations;
    private int recoveries;
    private String selectedId = "";
    private long lastSwitch;
    private XrayTelegramProbe measurements;

    private XrayController() {}

    public static XrayController getInstance() { return INSTANCE; }
    public static boolean isSupported() { return BuildConfig.FLAVOR.toLowerCase(java.util.Locale.ROOT).contains("arm64"); }
    public boolean isEnabled() { return wanted || XrayAutomation.getInstance().isArmed(); }
    public boolean isBusy() { return operations > 0; }
    boolean isCoreRunning() { return wanted && endpoint != null && core != null; }
    public String getSelectedId() { return selectedId; }
    public JSONObject getSnapshot() { return snapshot; }
    public void addListener(Runnable listener) { listeners.add(listener); }
    public void removeListener(Runnable listener) { listeners.remove(listener); }

    private SharedPreferences preferences() {
        return ApplicationLoader.applicationContext.getSharedPreferences("icegram_xray_public", Context.MODE_PRIVATE);
    }

    public boolean hasSubscriptions() { return isSupported() && preferences().getBoolean("hasSubscriptions", false); }
    boolean hasBackgroundIntent() { return wanted || wasXrayRequested() || XrayAutomation.getInstance().isArmed(); }

    public void init() {
        if (initialized) return;
        initialized = true;
        XrayAutomation.getInstance().init();
        XrayVpnController.init(this::restoreStartup);
    }

    private void restoreStartup() {
        if (!isSupported()) return;
        selectedId = preferences().getString("selectedId", "");
        lastSwitch = preferences().getLong("lastSwitch", 0);
        if (lastSwitch > System.currentTimeMillis()) {
            lastSwitch = System.currentTimeMillis();
            preferences().edit().putLong("lastSwitch", lastSwitch).apply();
        }
        XrayScheduler.sync();
        if (XrayVpnController.isPaused() || wanted || operations > 0) return;
        if (!preferences().getBoolean("enabled", false)) return;
        ProxyController controller = ProxyController.getInstance();
        SharedConfig.ProxyInfo current = controller.getCurrentProxy();
        if (current != null && "127.0.0.1".equals(current.settings.getAddress())
                && current.settings.getPort() == 9 && controller.isProxyEnabled() && !selectedId.isEmpty()) {
            current.xray = true;
            activate(selectedId, success -> {});
        } else {
            preferences().edit().putBoolean("enabled", false).apply();
        }
    }

    public void command(String operation, String argument, boolean force, Callback callback) {
        handler.post(() -> request(operation, argument, force, callback));
    }

    public void rename(String id, String name, Callback callback) {
        try {
            command("rename", new JSONObject().put("id", id).put("name", name).toString(), false, callback);
        } catch (Exception ignored) { callback.onComplete(false); }
    }

    private void request(String operation, String argument, boolean force, Callback callback) {
        if (!isSupported()) { callback.onComplete(false); return; }
        if (probe == null) probe = new XrayIpc(ApplicationLoader.applicationContext, XrayProbeService.class, false, null);
        Bundle input = new Bundle();
        input.putString("operation", operation);
        input.putString("argument", argument);
        input.putBoolean("force", force);
        operations++;
        changed();
        probe.request(input, output -> {
            operations--;
            boolean success = updateSnapshot(output);
            if (success && operation.equals("delete") && isEnabled() && !containsNode(selectedId)) {
                XrayAutomation.getInstance().disableRequested();
                XrayAutomationSettings.pin("");
            }
            changed();
            callback.onComplete(success);
        });
    }

    public void refresh(boolean background, Callback callback) {
        handler.post(() -> {
            if (measurements != null || operations > 0 || !XrayVpnController.isReady()) { callback.onComplete(true); return; }
            if (XrayVpnController.isPaused() || background && (!hasSubscriptions() || !hasBackgroundIntent() || UltraEconomyController.isBackgroundWorkPaused())) {
                callback.onComplete(true);
                return;
            }
            if (background && !XrayAutomation.getInstance().shouldProbeXray()) {
                XrayAutomation.getInstance().round(snapshot, callback);
                return;
            }
            request("refresh", "", !background, success -> {
                if (!success || XrayVpnController.isPaused()) { callback.onComplete(false); return; }
                Runnable cancellation = this::cancelMeasurements;
                if (background) UltraEconomyController.registerBackgroundCancellation(cancellation);
                operations++;
                measurements = new XrayTelegramProbe(snapshot.optJSONArray("nodes"), result -> {
                    measurements = null;
                    UltraEconomyController.unregisterBackgroundCancellation(cancellation);
                    operations--;
                    boolean measured = updateSnapshot(result);
                    changed();
                    if (measured) evaluate(evaluated -> XrayAutomation.getInstance().round(snapshot, callback));
                    else callback.onComplete(false);
                });
                measurements.start();
            });
        });
    }

    public void cancelMeasurements() {
        handler.post(() -> { if (measurements != null) measurements.cancel(); });
    }

    private void evaluate(Callback callback) {
        if (!wanted || !XrayAutomationSettings.autoSelect() || !XrayAutomationSettings.pinned().isEmpty()) {
            callback.onComplete(true);
            return;
        }
        try {
            JSONObject options = new JSONObject().put("current", selectedId).put("lastSwitch", lastSwitch)
                    .put("pinned", !XrayAutomationSettings.pinned().isEmpty()).put("sensitivity", XrayAutomationSettings.sensitivity())
                    .put("freshness", XrayAutomationSettings.interval() * 120_000L);
            int revision = generation;
            request("evaluate", options.toString(), false, success -> {
                String next = snapshot.optString("switchId");
                if (success && revision == generation && wanted && !next.isEmpty() && !XrayVpnController.isPaused()
                        && XrayAutomationSettings.autoSelect() && XrayAutomationSettings.pinned().isEmpty()) {
                    activate(next, callback);
                } else callback.onComplete(success);
            });
        } catch (Exception ignored) { callback.onComplete(false); }
    }

    public void setEnabled(boolean enabled, Callback callback) {
        handler.post(() -> {
            XrayVpnController.manualChoice();
            if (!enabled) {
                if (XrayAutomation.getInstance().isArmed()) XrayAutomation.getInstance().disableRequested(); else disable();
                callback.onComplete(true);
                return;
            }
            String best = snapshot.optString("bestId");
            String pinned = XrayAutomationSettings.pinned();
            String node = !pinned.isEmpty() ? pinned : best.isEmpty() ? selectedId : best;
            if (node.isEmpty()) { callback.onComplete(false); return; }
            recoveries = 0;
            activate(node, success -> {
                if (success) XrayAutomation.getInstance().arm();
                callback.onComplete(success);
            });
        });
    }

    public void select(String node, Callback callback) {
        handler.post(() -> {
            XrayVpnController.manualChoice();
            XrayAutomation.getInstance().disarm();
            recoveries = 0;
            activate(node, success -> {
                if (success) XrayAutomationSettings.pin(node);
                if (success) XrayAutomation.getInstance().arm();
                changed();
                callback.onComplete(success);
            });
        });
    }

    void activateAutomatic(String node, Callback callback) { activate(node, callback); }

    void stopForAutomation() {
        generation++;
        wanted = false;
        endpoint = null;
        preferences().edit().putBoolean("enabled", false).apply();
        if (core != null) { XrayIpc previous = core; core = null; previous.close(); }
        ProxyController.getInstance().removeXrayProxies();
        XrayScheduler.sync();
    }

    void pauseForVpn() {
        generation++;
        wanted = false;
        endpoint = null;
        if (core != null) { XrayIpc previous = core; core = null; previous.close(); }
    }

    boolean wasXrayRequested() { return preferences().getBoolean("enabled", false); }

    void forgetVpnRestore() { preferences().edit().putBoolean("enabled", false).apply(); }

    void resumeAfterVpn() {
        if (selectedId.isEmpty()) selectedId = preferences().getString("selectedId", "");
        if (!selectedId.isEmpty()) activate(selectedId, success -> {});
    }

    private void activate(String node, Callback callback) {
        if (!isSupported() || node.isEmpty() || !XrayVpnController.isReady() || XrayVpnController.isPaused()) { callback.onComplete(false); return; }
        int revision = ++generation;
        wanted = true;
        if (probe == null) probe = new XrayIpc(ApplicationLoader.applicationContext, XrayProbeService.class, false, null);
        Bundle query = new Bundle();
        query.putString("operation", "select");
        query.putString("argument", node);
        operations++;
        changed();
        probe.request(query, selected -> {
            if (revision != generation || !wanted) { operations--; changed(); callback.onComplete(false); return; }
            if (!updateSnapshot(selected) || !selected.containsKey("outbound")) {
                operations--; activationFailed(); callback.onComplete(false); return;
            }
            if (core == null) core = new XrayIpc(ApplicationLoader.applicationContext, XrayService.class, true, this::coreLost);
            Bundle start = new Bundle();
            start.putString("operation", "start");
            start.putString("outbound", selected.getString("outbound"));
            core.request(start, result -> {
                operations--;
                if (revision != generation || !wanted) { changed(); callback.onComplete(false); return; }
                if (!result.getBoolean("ok")) { activationFailed(); callback.onComplete(false); return; }
                endpoint = ProxySettings.builder().setAddress("127.0.0.1").setPort(result.getInt("port"))
                        .setUser(result.getString("user")).setPassword(result.getString("password")).build();
                SharedConfig.ProxyInfo info = new SharedConfig.ProxyInfo(endpoint);
                info.xray = true;
                info.available = true;
                info.availableCheckTime = SystemClock.elapsedRealtime();
                JSONArray nodes = snapshot.optJSONArray("nodes");
                if (nodes != null) for (int index = 0; index < nodes.length(); index++) {
                    JSONObject candidate = nodes.optJSONObject(index);
                    if (candidate != null && node.equals(candidate.optString("id"))) info.ping = candidate.optLong("ping");
                }
                ProxyController controller = ProxyController.getInstance();
                controller.addXrayProxy(info);
                controller.setCurrentProxy(info);
                SharedPreferences.Editor editor = MessagesController.getGlobalMainSettings().edit();
                endpoint.toSharedPreferences(editor);
                editor.putBoolean("proxy_enabled", true).apply();
                selectedId = node;
                preferences().edit().putBoolean("enabled", true).putString("selectedId", node).apply();
                ConnectionsManager.setProxySettings(true, endpoint);
                lastSwitch = System.currentTimeMillis();
                preferences().edit().putLong("lastSwitch", lastSwitch).apply();
                XrayScheduler.sync();
                changed();
                callback.onComplete(true);
            });
        });
    }

    private void activationFailed() {
        SharedConfig.ProxyInfo current = ProxyController.getInstance().getCurrentProxy();
        wanted = current != null && current.xray;
        if (wanted) current.available = false;
        preferences().edit().putBoolean("enabled", wanted).apply();
        if (core != null) { XrayIpc previous = core; core = null; previous.close(); }
        changed();
    }

    private void coreLost() {
        if (!wanted || XrayVpnController.isPaused()) return;
        endpoint = null;
        SharedConfig.ProxyInfo current = ProxyController.getInstance().getCurrentProxy();
        if (current != null && current.xray) current.available = false;
        changed();
        XrayScheduler.problem();
        if (++recoveries > 3 || selectedId.isEmpty()) return;
        int revision = generation;
        handler.postDelayed(() -> {
            if (!wanted || revision != generation) return;
            if (core != null) { XrayIpc previous = core; core = null; previous.close(); }
            activate(selectedId, success -> {});
        }, recoveries * 2000L);
    }

    private void disable() {
        generation++;
        wanted = false;
        preferences().edit().putBoolean("enabled", false).apply();
        SharedConfig.ProxyInfo current = ProxyController.getInstance().getCurrentProxy();
        if (current != null && current.xray) {
            SharedPreferences.Editor editor = MessagesController.getGlobalMainSettings().edit();
            ProxySettings.EMPTY.toSharedPreferences(editor);
            editor.putBoolean("proxy_enabled", false).apply();
            ConnectionsManager.setProxySettings(false, null);
        }
        endpoint = null;
        if (core != null) { XrayIpc previous = core; core = null; previous.close(); }
        ProxyController.getInstance().removeXrayProxies();
        XrayScheduler.sync();
        changed();
    }

    public static boolean isEndpoint(ProxySettings settings) {
        return settings != null && INSTANCE.endpoint != null && INSTANCE.endpoint.equals(settings);
    }

    public static void onProxyChanged(boolean enabled, ProxySettings settings) {
        if (XrayVpnController.isApplying()) return;
        XrayAutomation.onProxyChanged(enabled, settings);
        if (!INSTANCE.wanted || enabled && isEndpoint(settings)) return;
        Runnable stop = () -> {
            if (enabled && isEndpoint(settings)) return;
            INSTANCE.generation++;
            INSTANCE.wanted = false;
            INSTANCE.preferences().edit().putBoolean("enabled", false).apply();
            INSTANCE.endpoint = null;
            if (INSTANCE.core != null) { XrayIpc previous = INSTANCE.core; INSTANCE.core = null; previous.close(); }
            ProxyController.getInstance().removeXrayProxies();
            XrayScheduler.sync();
            INSTANCE.changed();
        };
        if (Looper.myLooper() == Looper.getMainLooper()) stop.run();
        else INSTANCE.handler.post(stop);
    }

    private boolean containsNode(String identifier) {
        JSONArray nodes = snapshot.optJSONArray("nodes");
        if (nodes != null) for (int index = 0; index < nodes.length(); index++) {
            JSONObject node = nodes.optJSONObject(index);
            if (node != null && identifier.equals(node.optString("id"))) return true;
        }
        return false;
    }

    private boolean updateSnapshot(Bundle result) {
        if (!result.getBoolean("ok")) return false;
        try {
            snapshot = new JSONObject(result.getString("state", "{}"));
            boolean hasSubscriptions = snapshot.getJSONArray("subscriptions").length() > 0;
            if (hasSubscriptions != preferences().getBoolean("hasSubscriptions", false)) {
                preferences().edit().putBoolean("hasSubscriptions", hasSubscriptions).apply();
                AutoProxyScheduler.sync();
                XrayScheduler.sync();
            }
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    void notifyStateChanged() { handler.post(this::changed); }

    private void changed() {
        for (Runnable listener : new HashSet<>(listeners)) listener.run();
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged);
    }
}
