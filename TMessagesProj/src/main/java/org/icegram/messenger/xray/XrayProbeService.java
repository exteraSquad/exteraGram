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
        state.put("healthSensitivity", input.getString("sensitivity", "normal"))
                .put("healthFreshness", input.getLong("freshness", 1_800_000));
        JSONArray existing = state.getJSONArray("nodes");
        for (int index = 0; index < existing.length(); index++) {
            JSONObject node = existing.getJSONObject(index);
            if (!node.has("service")) node.put("service", node.optJSONObject("outbound") == null
                    || XrayNodeRules.service(node.getJSONObject("outbound"), node.optString("name")));
        }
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
            case "rename":
                JSONObject rename = new JSONObject(argument);
                String customName = rename.getString("name").replaceAll("[\\p{Cntrl}\\p{Cf}]", " ").trim();
                if (customName.length() > 64 || customName.contains("://")) throw new IllegalArgumentException("Invalid name");
                boolean found = false;
                for (int index = 0; index < subscriptions.length(); index++) {
                    JSONObject subscription = subscriptions.getJSONObject(index);
                    if (rename.getString("id").equals(subscription.getString("id"))) {
                        subscription.put("name", customName);
                        found = true;
                    }
                }
                if (!found) throw new IllegalArgumentException("Subscription unavailable");
                store.write(state);
                break;
            case "favorite":
                JSONArray favorites = state.getJSONArray("nodes");
                for (int index = 0; index < favorites.length(); index++) {
                    JSONObject node = favorites.getJSONObject(index);
                    if (argument.equals(node.getString("id")) && !node.optBoolean("service")) node.put("favorite", !node.optBoolean("favorite"));
                }
                store.write(state);
                break;
            case "evaluate":
                JSONObject options = new JSONObject(argument);
                JSONObject memory = state.optJSONObject("selection");
                if (memory == null) memory = new JSONObject();
                String switchId = XrayStability.select(state.getJSONArray("nodes"), memory, options.optString("current"),
                        options.optBoolean("pinned"), System.currentTimeMillis(), options.optLong("lastSwitch"),
                        options.optLong("freshness", 1_800_000), new XrayStability.Parameters(options.optString("sensitivity")));
                state.put("selection", memory).put("switchId", switchId);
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
                    if (argument.equals(node.getString("id")) && !node.optBoolean("service")) {
                        Bundle selected = snapshot(state);
                        selected.putString("outbound", node.getJSONObject("outbound").toString());
                        return selected;
                    }
                }
                throw new IllegalArgumentException("Node unavailable");
            case "probeStart":
                JSONArray candidates = state.getJSONArray("nodes");
                for (int index = 0; index < candidates.length(); index++) {
                    JSONObject candidate = candidates.getJSONObject(index);
                    if (argument.equals(candidate.getString("id")) && !candidate.optBoolean("service")) {
                        return XrayService.start(candidate.getJSONObject("outbound"));
                    }
                }
                throw new IllegalArgumentException("Node unavailable");
            case "probeResult":
                XrayCore.call("stopXray", null);
                JSONArray measured = state.getJSONArray("nodes");
                for (int index = 0; index < measured.length(); index++) {
                    JSONObject node = measured.getJSONObject(index);
                    if (argument.equals(node.getString("id")) && !node.optBoolean("service")) {
                        XrayStability.record(node, input.getLong("ping", -1), System.currentTimeMillis());
                    }
                }
                store.write(state);
                break;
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
                XraySubscription.Fetched fetched = XraySubscription.fetch(subscription.getString("url"));
                JSONArray parsed = XraySubscription.parse(fetched.text, owner, XrayCore::call);
                subscription.put("userInfo", fetched.userInfo);
                for (int position = 0; position < parsed.length(); position++) {
                    JSONObject replacementNode = parsed.getJSONObject(position);
                    for (int previous = 0; previous < nodes.length(); previous++) {
                        JSONObject cached = nodes.getJSONObject(previous);
                        if (cached.getString("id").equals(replacementNode.getString("id")) && !replacementNode.optBoolean("service")) {
                            for (String field : new String[]{"ping", "checkedAt", "history", "favorite"}) {
                                if (cached.has(field)) replacementNode.put(field, cached.get(field));
                            }
                            break;
                        }
                    }
                }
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
        state.put("nodes", nodes).put("lastRefresh", System.currentTimeMillis())
                .put("status", subscriptions.length() == 0 ? "empty" : refreshed == 0 ? "failed" : failed > 0 ? "partial" : "ok")
                .put("failed", failed);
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
        result.put("switchId", state.optString("switchId"));
        JSONArray subscriptions = state.getJSONArray("subscriptions");
        for (int index = 0; index < subscriptions.length(); index++) {
            JSONObject subscription = subscriptions.getJSONObject(index);
            String id = subscription.getString("id");
            String label = subscription.optString("name");
            result.getJSONArray("subscriptions").put(new JSONObject().put("id", id)
                    .put("label", label.isEmpty() ? "•••• " + id.substring(0, 6) : label)
                    .put("userInfo", subscription.optJSONObject("userInfo")));
        }
        JSONArray nodes = state.getJSONArray("nodes");
        String best = "";
        XrayStability.Parameters parameters = new XrayStability.Parameters(state.optString("healthSensitivity", "normal"));
        int available = 0;
        long lowest = Long.MAX_VALUE;
        for (int index = 0; index < nodes.length(); index++) {
            JSONObject node = nodes.getJSONObject(index);
            JSONObject publicNode = new JSONObject();
            for (String field : new String[]{"id", "subscriptionId", "name", "ping", "checkedAt"}) publicNode.put(field, node.get(field));
            publicNode.put("service", node.optBoolean("service"));
            publicNode.put("favorite", node.optBoolean("favorite"));
            publicNode.put("health", XrayStability.statistics(node, System.currentTimeMillis(),
                    state.optLong("healthFreshness", 1_800_000), parameters));
            result.getJSONArray("nodes").put(publicNode);
            long ping = node.optLong("ping", -1);
            if (!node.optBoolean("service") && ping > 0 && System.currentTimeMillis() - node.optLong("checkedAt") < 1_800_000) available++;
            if (!node.optBoolean("service") && ping > 0 && ping < lowest && System.currentTimeMillis() - node.optLong("checkedAt") < 1_800_000) {
                best = node.getString("id");
                lowest = ping;
            }
        }
        result.put("bestId", best).put("available", available);
        Bundle output = new Bundle();
        output.putString("state", result.toString());
        return output;
    }
}
