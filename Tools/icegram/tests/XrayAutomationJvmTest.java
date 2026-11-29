package org.icegram.messenger.xray;

import android.net.NetworkCapabilities;

import org.json.JSONArray;
import org.json.JSONObject;

public final class XrayAutomationJvmTest {
    private static int checks;
    private static final long NOW = 10_000_000;
    private static final XrayStability.Parameters NORMAL = new XrayStability.Parameters("normal");

    private static void check(boolean value) {
        checks++;
        if (!value) throw new AssertionError("Xray2 assertion " + checks);
    }

    private static JSONObject node(String id, long... pings) throws Exception {
        JSONObject result = new JSONObject().put("id", id);
        for (int index = 0; index < pings.length; index++) {
            XrayStability.record(result, pings[index], NOW - (pings.length - index - 1) * 60_000L);
        }
        return result;
    }

    private static JSONObject stats(JSONObject node) throws Exception { return XrayStability.statistics(node, NOW, 3_600_000, NORMAL); }

    private static void scoring() throws Exception {
        JSONObject steady = node("steady", 100, 100, 100, 100, 100);
        JSONObject jittery = node("jitter", 20, 180, 100, 10, 190);
        check(stats(steady).getBoolean("stable"));
        check(stats(steady).getDouble("median") == 100);
        check(stats(steady).getDouble("jitter") == 0);
        check(stats(steady).getDouble("successRatio") == 1);
        check(stats(steady).getDouble("score") > stats(jittery).getDouble("score"));
        JSONObject favorite = new JSONObject(steady.toString()).put("favorite", true);
        check(Math.abs(stats(favorite).getDouble("score") / stats(steady).getDouble("score") - 1.1) < 0.0001);
        JSONObject flashing = node("flashing", 100, -1, 100, -1, 100, -1, 100, 100);
        check(stats(flashing).getBoolean("quarantined"));
        check(!stats(flashing).getBoolean("stable"));
        check(stats(flashing).getDouble("score") == 0);
        check(!stats(node("new", 50, 50)).getBoolean("stable"));
        check(!stats(node("failed", 100, 100, 100, -1)).getBoolean("stable"));
        check(stats(node("failed", 100, -1, -1)).getInt("consecutiveFailures") == 2);
        JSONObject stale = XrayStability.statistics(steady, NOW + 4_000_000, 3_600_000, NORMAL);
        check(!stale.getBoolean("stable") && stale.getDouble("score") == 0);
        JSONObject service = new JSONObject(steady.toString()).put("service", true);
        check(!stats(service).getBoolean("stable") && stats(service).getDouble("score") == 0);
        for (int index = 0; index < 30; index++) XrayStability.record(steady, 10, NOW + index);
        check(steady.getJSONArray("history").length() == XrayStability.WINDOW);
    }

    private static void hysteresis() throws Exception {
        JSONObject current = node("current", 200, 200, 200, 200, 200);
        JSONObject better = node("better", 10, 10, 10, 10, 10);
        JSONArray values = new JSONArray().put(current).put(better);
        JSONObject memory = new JSONObject();
        check(XrayStability.select(values, memory, "current", false, NOW, 0, 3_600_000, NORMAL).isEmpty());
        current = node("current", 100, 100, 100, 100, -1);
        values.put(0, current);
        check(XrayStability.select(values, memory, "current", true, NOW, 0, 3_600_000, NORMAL).isEmpty());
        check(XrayStability.select(values, memory, "current", false, NOW, NOW - NORMAL.cooldown + 1, 3_600_000, NORMAL).isEmpty());
        for (int index = 0; index < NORMAL.wins; index++) {
            XrayStability.record(better, 10, NOW + index * 60_000L);
            String selected = XrayStability.select(values, memory, "current", false, NOW + index * 60_000L, 0, 3_600_000, NORMAL);
            check(index == NORMAL.wins - 1 ? selected.equals("better") : selected.isEmpty());
            if (index < NORMAL.wins - 1) check(XrayStability.select(values, memory, "current", false,
                    NOW + index * 60_000L, 0, 3_600_000, NORMAL).isEmpty());
        }
        JSONObject weaker = node("near", 330, 330, 330, 330, 330);
        JSONArray noMargin = new JSONArray().put(current).put(weaker);
        JSONObject marginMemory = new JSONObject();
        check(stats(weaker).getDouble("score") > stats(current).getDouble("score"));
        check(stats(weaker).getDouble("score") < stats(current).getDouble("score") * (1 + NORMAL.margin));
        for (int index = 0; index < 10; index++) {
            XrayStability.record(weaker, 330, NOW + index * 1000);
            check(XrayStability.select(noMargin, marginMemory, "current", false, NOW + index * 1000,
                    0, 3_600_000, NORMAL).isEmpty());
            check(marginMemory.optInt("wins") == 0);
        }
        for (String mode : new String[]{"aggressive", "normal", "cautious"}) {
            XrayStability.Parameters parameters = new XrayStability.Parameters(mode);
            check(parameters.margin >= .20 && parameters.wins >= 2 && parameters.cooldown >= 300_000);
        }
    }

    private static void ladder() throws Exception {
        XrayLadderState state = new XrayLadderState();
        for (int index = 1; index <= NORMAL.failures; index++) {
            check(state.currentCheck(false, NOW + index, true, true, NOW + index, NORMAL) == (index == NORMAL.failures));
        }
        check(state.tier == XrayLadderState.Tier.AUTO);
        check(!state.recoveryDue(NOW + NORMAL.cooldown - 1));
        check(!state.recovery(XrayLadderState.Tier.XRAY, NOW + NORMAL.cooldown - 1, NORMAL));
        for (int index = 1; index <= NORMAL.failures; index++) state.currentCheck(false, NOW + 100 + index, false, true, NOW + 100 + index, NORMAL);
        check(state.tier == XrayLadderState.Tier.DIRECT);
        check(state.currentCheck(true, NOW + 200, false, false, NOW + 200, NORMAL));
        check(state.tier == XrayLadderState.Tier.BLOCKED);
        long due = state.nextRecovery;
        check(!state.recovery(null, due, NORMAL));
        check(state.nextRecovery - due == NORMAL.cooldown * 2);
        due = state.nextRecovery;
        check(!state.recovery(null, due, NORMAL));
        check(state.nextRecovery - due == NORMAL.cooldown * 4);
        for (int index = 0; index < NORMAL.wins; index++) {
            long at = state.nextRecovery;
            check(state.recovery(XrayLadderState.Tier.XRAY, at, NORMAL) == (index == NORMAL.wins - 1));
        }
        check(state.tier == XrayLadderState.Tier.XRAY);
        check(new XrayLadderState(state.json()).tier == state.tier);
        state = new XrayLadderState();
        for (int index = 1; index <= NORMAL.failures; index++) state.currentCheck(false, NOW + index, false, false, NOW + index, NORMAL);
        check(state.tier == XrayLadderState.Tier.BLOCKED);
        state = new XrayLadderState();
        check(!state.currentCheck(false, NOW, true, true, NOW, NORMAL));
        check(!state.currentCheck(false, NOW, true, true, NOW, NORMAL));
        check(state.failures == 1);
        check(!state.currentCheck(true, NOW + 1, true, true, NOW + 1, NORMAL));
        check(state.failures == 0);
        XrayLadderState copied = state.copy();
        check(copied != state && copied.json().toString().equals(state.json().toString()));
        copied.failures++;
        check(copied.failures != state.failures);
        state.tier = XrayLadderState.Tier.AUTO;
        state.nextRecovery = NOW;
        check(!state.recovery(XrayLadderState.Tier.XRAY, NOW, NOW, NORMAL));
        int wins = state.recoveryWins;
        check(!state.recovery(XrayLadderState.Tier.XRAY, NOW, NOW + NORMAL.cooldown, NORMAL));
        check(state.recoveryWins == wins);
        check(!state.recovery(XrayLadderState.Tier.XRAY, NOW + NORMAL.cooldown * 2, NOW + NORMAL.cooldown, NORMAL));
    }

    private static void vpn() throws Exception {
        check(!XrayVpnState.isVpn(null));
        check(!XrayVpnState.isVpn(new NetworkCapabilities().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)));
        check(XrayVpnState.isVpn(new NetworkCapabilities().addTransportType(NetworkCapabilities.TRANSPORT_VPN)));
        XrayVpnState state = new XrayVpnState();
        check(state.network(true, true) == XrayVpnState.Action.SUSPEND);
        check(state.disabledByVpn);
        check(state.network(true, false) == XrayVpnState.Action.NONE);
        state = new XrayVpnState(state.json());
        check(state.network(false, false) == XrayVpnState.Action.RESTORE);
        check(state.network(false, true) == XrayVpnState.Action.NONE);
        check(state.network(true, false) == XrayVpnState.Action.NONE);
        check(state.network(false, false) == XrayVpnState.Action.NONE);
        check(state.network(true, true) == XrayVpnState.Action.SUSPEND);
        state.manualChange();
        state = new XrayVpnState(state.json());
        check(!state.disabledByVpn && state.manualChanged);
        check(state.network(false, false) == XrayVpnState.Action.NONE);
        state.manualChange();
        check(!state.manualChanged);
    }

    private static void userInfo() throws Exception {
        JSONObject info = XrayUserInfo.parse("upload=10; download=20; total=100; expire=1800000000");
        check(info.getLong("remaining") == 70 && info.getLong("expire") == 1800000000);
        check(XrayUserInfo.parse("UPLOAD=5; download=9; total=10").getLong("remaining") == 0);
        check(!XrayUserInfo.parse("upload=0; download=0; total=0; expire=0").has("remaining"));
        check(!XrayUserInfo.parse("total=100; download=5").has("remaining"));
        check(!XrayUserInfo.parse("upload=-1; total=100; download=1").has("remaining"));
        check(!XrayUserInfo.parse("upload=9223372036854775808").has("upload"));
        check(!XrayUserInfo.parse("expire=999999999999999999").has("expire"));
        check(!XrayUserInfo.parse("upload=1;upload=2;upload=3").has("upload"));
        check(XrayUserInfo.parse(null).length() == 0);
        check(XrayUserInfo.parse("x".repeat(4097)).length() == 0);
        check(XrayUserInfo.parse("upload=9223372036854775807;download=9223372036854775807;total=1").getLong("remaining") == 0);
    }

    private static JSONObject outbound(String protocol, String host, int port) throws Exception {
        return new JSONObject().put("protocol", protocol).put("settings", new JSONObject().put(
                protocol.equals("vless") || protocol.equals("vmess") ? "vnext" : "servers",
                new JSONArray().put(new JSONObject().put("address", host).put("port", port))));
    }

    private static void classification() throws Exception {
        for (String protocol : new String[]{"vless", "vmess", "trojan", "shadowsocks"}) {
            JSONObject canonical = new JSONObject().put("protocol", protocol).put("settings", new JSONObject().put("address", "192.0.2.10").put("port", 443));
            check(!XrayNodeRules.service(canonical, "Node"));
            canonical.getJSONObject("settings").put("address", "127.0.0.1");
            check(XrayNodeRules.service(canonical, "Node"));
            canonical.getJSONObject("settings").put("address", "192.0.2.10").put("port", 1);
            check(XrayNodeRules.service(canonical, "Node"));
            check(!XrayNodeRules.service(outbound(protocol, "192.0.2.10", 443), "Node"));
            for (String host : new String[]{"", "0.0.0.0", "127.0.0.1", "127.6.5.4", "::1", "::", "localhost", "test.invalid", "fake", "example.com"}) {
                check(XrayNodeRules.service(outbound(protocol, host, 443), "Node"));
            }
            check(XrayNodeRules.service(outbound(protocol, "192.0.2.10", 1), "Node"));
            check(XrayNodeRules.service(outbound(protocol, "192.0.2.10", 0), "Node"));
            check(XrayNodeRules.service(outbound(protocol, "192.0.2.10", 443), "Авто-выбор узла"));
            check(XrayNodeRules.service(outbound(protocol, "192.0.2.10", 443), "Обход глушилок"));
        }
        check(XrayNodeRules.service(outbound("freedom", "192.0.2.10", 443), "Node"));
        XraySubscription.Native core = (method, payload) -> {
            if (method.equals("decodeSubscriptionText")) return new JSONObject().put("text", payload.getString("text"));
            if (method.equals("convertShareLinksToXrayJson")) return new JSONObject().put("outbounds", new JSONArray()
                    .put(outbound("vless", "192.0.2.10", 443).put("tag", "Node")));
            return new JSONObject();
        };
        JSONArray parsed = XraySubscription.parse("Обход глушилок\nvless://canary@192.0.2.10:443#Node\nunknown://private-token@127.0.0.1:1", "fixture", core);
        check(parsed.length() == 3);
        check(parsed.getJSONObject(0).getBoolean("service"));
        check(!parsed.getJSONObject(1).getBoolean("service"));
        check(parsed.getJSONObject(2).getBoolean("service"));
        check(!parsed.getJSONObject(2).getString("name").contains("private-token"));
    }

    public static void main(String[] arguments) throws Exception {
        scoring();
        hysteresis();
        ladder();
        vpn();
        userInfo();
        classification();
        XrayCheckBudget.Lease first = XrayCheckBudget.acquire();
        XrayCheckBudget.Lease second = XrayCheckBudget.acquire();
        XrayCheckBudget.Lease third = XrayCheckBudget.acquire();
        check(first != null && second != null && third != null);
        check(XrayCheckBudget.acquire() == null);
        first.close();
        first.close();
        XrayCheckBudget.Lease fourth = XrayCheckBudget.acquire();
        check(fourth != null);
        check(XrayCheckBudget.acquire() == null);
        second.close();
        third.close();
        fourth.close();
        System.out.println("PASS: " + checks + " Xray2 JVM assertions (NetworkCapabilities fixture; not Android/device)");
    }
}
