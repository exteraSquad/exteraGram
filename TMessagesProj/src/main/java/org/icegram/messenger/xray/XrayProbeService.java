package org.icegram.messenger.xray;

import android.os.Bundle;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.UUID;

public final class XrayProbeService extends XrayBoundService {
    @Override
    protected Bundle handle(Bundle input) throws Exception {
        XrayStore store = new XrayStore(this);
        JSONObject state = store.read();
        JSONArray subscriptions = state.getJSONArray("subscriptions");
        String operation = input.getString("operation", "state");
        String argument = input.getString("argument", "");
        switch (operation) {
            case "add":
                XraySubscription.validateUrl(argument);
                if (subscriptions.length() >= 8) throw new IllegalArgumentException("Subscription limit reached");
                for (int index = 0; index < subscriptions.length(); index++) {
                    if (argument.equals(subscriptions.getJSONObject(index).getString("url"))) {
                        return snapshot(state);
                    }
                }
                subscriptions.put(new JSONObject().put("id", UUID.randomUUID().toString()).put("url", argument));
                store.write(state);
                break;
            case "delete":
                JSONArray retained = new JSONArray();
                for (int index = 0; index < subscriptions.length(); index++) {
                    JSONObject subscription = subscriptions.getJSONObject(index);
                    if (!argument.equals(subscription.getString("id"))) retained.put(subscription);
                }
                state.put("subscriptions", retained);
                state.put("nodes", withoutOwner(state.getJSONArray("nodes"), argument));
                if (retained.length() == 0) state.put("status", "empty");
                store.write(state);
                break;
            case "refresh":
                if (input.getBoolean("force") || System.currentTimeMillis() - state.optLong("lastRefresh") > 300_000) {
                    refresh(state);
                    store.write(state);
                }
                break;
            case "select":
                JSONArray nodes = state.getJSONArray("nodes");
                for (int index = 0; index < nodes.length(); index++) {
                    JSONObject node = nodes.getJSONObject(index);
                    if (argument.equals(node.getString("id"))) {
                        Bundle selected = snapshot(state);
                        selected.putString("outbound", node.getJSONObject("outbound").toString());
                        return selected;
                    }
                }
                throw new IllegalArgumentException("Node unavailable");
            case "state":
                break;
            default:
                throw new IllegalArgumentException("Unknown operation");
        }
        return snapshot(state);
    }

    private static void refresh(JSONObject state) throws Exception {
        long deadline = SystemClock.elapsedRealtime() + 90_000;
        JSONArray subscriptions = state.getJSONArray("subscriptions");
        JSONArray nodes = state.getJSONArray("nodes");
        int failed = 0;
        int refreshed = 0;
        for (int index = 0; index < subscriptions.length(); index++) {
            if (SystemClock.elapsedRealtime() > deadline) {
                failed += subscriptions.length() - index;
                break;
            }
            JSONObject subscription = subscriptions.getJSONObject(index);
            try {
                String owner = subscription.getString("id");
                JSONArray parsed = XraySubscription.parse(XraySubscription.fetch(subscription.getString("url")), owner, XrayCore::call);
                JSONArray replacement = withoutOwner(nodes, owner);
                for (int position = 0; position < parsed.length() && replacement.length() < XraySubscription.MAX_NODES; position++) {
                    replacement.put(parsed.getJSONObject(position));
                }
                nodes = replacement;
                refreshed++;
            } catch (Exception ignored) {
                failed++;
            }
        }
        int available = 0;
        for (int offset = 0; offset < nodes.length(); offset += 5) {
            if (SystemClock.elapsedRealtime() > deadline) break;
            JSONArray configs = new JSONArray();
            int count = Math.min(5, nodes.length() - offset);
            for (int position = 0; position < count; position++) {
                JSONObject node = nodes.getJSONObject(offset + position);
                node.put("ping", -1).put("checkedAt", System.currentTimeMillis());
                configs.put(new JSONObject().put("xrayJson", XrayConfig.build(node.getJSONObject("outbound"), 0, "", "").toString())
                        .put("outboundTag", "proxy"));
            }
            try {
                JSONObject result = (JSONObject) XrayCore.call("pingBatch", new JSONObject().put("configs", configs)
                        .put("timeout", 5).put("url", "https://telegram.org"));
                JSONArray results = result.getJSONArray("results");
                for (int position = 0; position < count; position++) {
                    JSONObject probe = results.getJSONObject(position);
                    if (probe.optBoolean("success") && probe.optLong("delay", -1) >= 0) {
                        nodes.getJSONObject(offset + position).put("ping", Math.max(1, probe.getLong("delay")));
                        available++;
                    }
                }
            } catch (Exception ignored) {
            }
        }
        state.put("nodes", nodes).put("lastRefresh", System.currentTimeMillis())
                .put("status", subscriptions.length() == 0 ? "empty" : refreshed == 0 ? "failed" : failed > 0 ? "partial" : "ok")
                .put("available", available).put("failed", failed);
    }

    private static JSONArray withoutOwner(JSONArray nodes, String owner) throws Exception {
        JSONArray retained = new JSONArray();
        for (int index = 0; index < nodes.length(); index++) {
            JSONObject node = nodes.getJSONObject(index);
            if (!owner.equals(node.getString("subscriptionId"))) retained.put(node);
        }
        return retained;
    }

    private static Bundle snapshot(JSONObject state) throws Exception {
        JSONObject result = new JSONObject().put("subscriptions", new JSONArray()).put("nodes", new JSONArray())
                .put("lastRefresh", state.optLong("lastRefresh")).put("status", state.optString("status", "empty"))
                .put("available", state.optInt("available")).put("failed", state.optInt("failed"));
        JSONArray subscriptions = state.getJSONArray("subscriptions");
        for (int index = 0; index < subscriptions.length(); index++) {
            String id = subscriptions.getJSONObject(index).getString("id");
            result.getJSONArray("subscriptions").put(new JSONObject().put("id", id).put("label", "•••• " + id.substring(0, 6)));
        }
        JSONArray nodes = state.getJSONArray("nodes");
        String best = "";
        long lowest = Long.MAX_VALUE;
        for (int index = 0; index < nodes.length(); index++) {
            JSONObject node = nodes.getJSONObject(index);
            JSONObject publicNode = new JSONObject();
            for (String field : new String[]{"id", "subscriptionId", "name", "ping", "checkedAt"}) publicNode.put(field, node.get(field));
            result.getJSONArray("nodes").put(publicNode);
            long ping = node.optLong("ping", -1);
            if (ping > 0 && ping < lowest && System.currentTimeMillis() - node.optLong("checkedAt") < 900_000) {
                best = node.getString("id");
                lowest = ping;
            }
        }
        result.put("bestId", best);
        Bundle output = new Bundle();
        output.putString("state", result.toString());
        return output;
    }
}
