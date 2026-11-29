package org.icegram.messenger.xray;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;

final class XrayStability {
    static final int WINDOW = 8;

    static final class Parameters {
        final int wins;
        final int failures;
        final double margin;
        final long cooldown;
        final long quarantine;

        Parameters(String sensitivity) {
            int level = sensitivity.equals("aggressive") ? 0 : sensitivity.equals("cautious") ? 2 : 1;
            wins = 2 + level;
            failures = 2 + level;
            margin = 0.20 + level * 0.05;
            cooldown = (level == 0 ? 5 : level == 1 ? 10 : 20) * 60_000L;
            quarantine = (10 + level * 10) * 60_000L;
        }
    }

    private XrayStability() {}

    static void record(JSONObject node, long ping, long now) throws Exception {
        JSONArray previous = node.optJSONArray("history");
        JSONArray history = new JSONArray();
        if (previous != null) for (int index = Math.max(0, previous.length() - WINDOW + 1); index < previous.length(); index++) {
            history.put(previous.getJSONObject(index));
        }
        history.put(new JSONObject().put("at", now).put("ping", ping));
        node.put("history", history).put("ping", ping).put("checkedAt", now);
    }

    static JSONObject statistics(JSONObject node, long now, long freshness, Parameters parameters) throws Exception {
        JSONArray history = node.optJSONArray("history");
        int count = 0;
        int successes = 0;
        int transitions = 0;
        int consecutiveFailures = 0;
        boolean previousSuccess = false;
        long lastFailure = 0;
        long latest = 0;
        ArrayList<Long> rtts = new ArrayList<>();
        if (history != null) for (int index = Math.max(0, history.length() - WINDOW); index < history.length(); index++) {
            JSONObject sample = history.getJSONObject(index);
            long at = sample.optLong("at");
            if (at > now || now - at > 24 * 60 * 60_000L) continue;
            boolean success = sample.optLong("ping", -1) > 0;
            if (count > 0 && success != previousSuccess) transitions++;
            count++;
            latest = Math.max(latest, at);
            if (success) { successes++; consecutiveFailures = 0; rtts.add(sample.getLong("ping")); }
            else { lastFailure = Math.max(lastFailure, at); consecutiveFailures++; }
            previousSuccess = success;
        }
        Collections.sort(rtts);
        double median = rtts.isEmpty() ? 0 : rtts.size() % 2 == 1 ? rtts.get(rtts.size() / 2)
                : rtts.get(rtts.size() / 2 - 1) / 2.0 + rtts.get(rtts.size() / 2) / 2.0;
        double jitter = 0;
        for (long rtt : rtts) jitter += Math.abs(rtt - median);
        if (!rtts.isEmpty()) jitter /= rtts.size();
        double ratio = count == 0 ? 0 : (double) successes / count;
        boolean quarantined = transitions >= 3 && lastFailure > 0 && now - lastFailure < parameters.quarantine;
        boolean fresh = latest > 0 && now - latest <= freshness;
        boolean stable = !node.optBoolean("service") && fresh && !quarantined && previousSuccess && successes >= 3 && ratio >= 0.8;
        double score = !fresh || quarantined || node.optBoolean("service") || successes == 0 ? 0
                : ratio * ratio * 100_000 / (100 + median + 2 * jitter);
        if (lastFailure > 0 && now - lastFailure < parameters.quarantine) score *= 0.65;
        if (node.optBoolean("favorite")) score *= 1.10;
        return new JSONObject().put("score", score).put("stable", stable).put("quarantined", quarantined)
                .put("successRatio", ratio).put("median", median).put("jitter", jitter)
                .put("lastFailure", lastFailure).put("consecutiveFailures", consecutiveFailures).put("evidence", latest);
    }

    static String select(JSONArray nodes, JSONObject memory, String currentId, boolean pinned, long now,
                         long lastSwitch, long freshness, Parameters parameters) throws Exception {
        JSONObject current = null;
        JSONObject best = null;
        JSONObject bestStats = null;
        for (int index = 0; index < nodes.length(); index++) {
            JSONObject node = nodes.getJSONObject(index);
            JSONObject stats = statistics(node, now, freshness, parameters);
            if (node.getString("id").equals(currentId)) current = stats;
            if (stats.getBoolean("stable") && (bestStats == null || stats.getDouble("score") > bestStats.getDouble("score"))) {
                best = node;
                bestStats = stats;
            }
        }
        if (lastSwitch > now) lastSwitch = now;
        if (pinned || best == null || best.getString("id").equals(currentId)
                || current != null && current.optBoolean("stable")
                || lastSwitch > now || now - lastSwitch < parameters.cooldown
                || current != null && bestStats.getDouble("score") < current.getDouble("score") * (1 + parameters.margin)) {
            reset(memory);
            return "";
        }
        String candidate = best.getString("id");
        long evidence = bestStats.getLong("evidence");
        if (!candidate.equals(memory.optString("candidate"))) reset(memory);
        if (evidence <= memory.optLong("evidence")) return "";
        int wins = memory.optInt("wins") + 1;
        memory.put("candidate", candidate).put("wins", wins).put("evidence", evidence);
        if (wins < parameters.wins) return "";
        reset(memory);
        return candidate;
    }

    private static void reset(JSONObject memory) throws Exception {
        memory.put("candidate", "").put("wins", 0).put("evidence", 0);
    }
}
