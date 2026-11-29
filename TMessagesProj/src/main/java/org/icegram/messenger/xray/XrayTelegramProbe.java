package org.icegram.messenger.xray;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.utils.proxy.ProxySettings;

import java.util.ArrayList;
import java.util.Comparator;

final class XrayTelegramProbe {
    interface Callback { void complete(Bundle result); }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final XrayIpc ipc = new XrayIpc(ApplicationLoader.applicationContext, XrayProbeService.class, true, null);
    private final ArrayList<JSONObject> nodes = new ArrayList<>();
    private final Callback callback;
    private final long deadline = SystemClock.elapsedRealtime() + 90_000;
    private boolean closed;
    private int sequence;
    private int position;

    XrayTelegramProbe(JSONArray values, Callback callback) {
        this.callback = callback;
        if (values != null) for (int index = 0; index < values.length(); index++) {
            JSONObject node = values.optJSONObject(index);
            if (node != null && !node.optBoolean("service")) nodes.add(node);
        }
        nodes.sort(Comparator.comparingLong(node -> node.optLong("checkedAt")));
    }

    void start() { next(); }

    private void next() {
        if (closed) return;
        if (position >= nodes.size() || SystemClock.elapsedRealtime() >= deadline) { finish(); return; }
        String id = nodes.get(position++).optString("id");
        int revision = ++sequence;
        Bundle input = new Bundle();
        input.putString("operation", "probeStart");
        input.putString("argument", id);
        ipc.request(input, endpoint -> {
            if (closed || revision != sequence) return;
            if (!endpoint.getBoolean("ok")) { record(id, -1, false); return; }
            ProxySettings settings = ProxySettings.builder().setAddress("127.0.0.1").setPort(endpoint.getInt("port"))
                    .setUser(endpoint.getString("user")).setPassword(endpoint.getString("password")).build();
            XrayCheckBudget.Lease lease = XrayCheckBudget.acquire();
            if (lease == null) { finish(); return; }
            Runnable timeout = () -> {
                if (!closed && revision == sequence) { sequence++; record(id, -1, true); }
            };
            handler.postDelayed(timeout, 8_000);
            long started = SystemClock.elapsedRealtime();
            try {
                ConnectionsManager.getInstance(UserConfig.selectedAccount).checkProxy(settings, ping -> {
                    lease.close();
                    handler.post(() -> {
                        if (closed || revision != sequence) return;
                        handler.removeCallbacks(timeout);
                        sequence++;
                        record(id, ping < 0 ? -1 : Math.max(1, SystemClock.elapsedRealtime() - started), false);
                    });
                });
            } catch (Exception ignored) {
                lease.close();
                handler.removeCallbacks(timeout);
                sequence++;
                record(id, -1, true);
            }
        });
    }

    private void record(String id, long ping, boolean abort) {
        Bundle result = new Bundle();
        result.putString("operation", "probeResult");
        result.putString("argument", id);
        result.putLong("ping", ping);
        ipc.request(result, state -> {
            if (closed) return;
            if (abort || !state.getBoolean("ok")) finish(); else next();
        });
    }

    void cancel() {
        if (closed) return;
        closed = true;
        sequence++;
        ipc.close();
        callback.complete(new Bundle());
    }

    private void finish() {
        if (closed) return;
        Bundle state = new Bundle();
        state.putString("operation", "state");
        ipc.request(state, result -> {
            if (closed) return;
            closed = true;
            ipc.close();
            callback.complete(result);
        });
    }
}
