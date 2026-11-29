package org.icegram.messenger.xray;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;

final class XrayNodeRules {
    private XrayNodeRules() {}

    static boolean service(JSONObject outbound, String name) {
        String label = name.toLowerCase(Locale.ROOT);
        if (label.contains("обход глушилок") || label.contains("авто-выбор") || label.contains("автовыбор")
                || label.contains("auto-select") || label.contains("auto select")) return true;
        String protocol = outbound.optString("protocol");
        if (!protocol.equals("vless") && !protocol.equals("vmess") && !protocol.equals("trojan")
                && !protocol.equals("shadowsocks")) return true;
        JSONObject settings = outbound.optJSONObject("settings");
        if (settings == null) return true;
        if (settings.has("address") || settings.has("port")) {
            return invalidHost(settings.optString("address")) || settings.optInt("port") <= 1 || settings.optInt("port") > 65535;
        }
        JSONArray servers = settings.optJSONArray(protocol.equals("vless") || protocol.equals("vmess") ? "vnext" : "servers");
        if (servers == null || servers.length() == 0) return true;
        for (int index = 0; index < servers.length(); index++) {
            JSONObject server = servers.optJSONObject(index);
            if (server == null || invalidHost(server.optString("address")) || server.optInt("port") <= 1
                    || server.optInt("port") > 65535) return true;
        }
        return false;
    }

    static boolean invalidHost(String value) {
        String host = value.trim().toLowerCase(Locale.ROOT).replace("[", "").replace("]", "");
        return host.isEmpty() || host.equals("0.0.0.0") || host.startsWith("127.") || host.equals("::")
                || host.equals("::1") || host.startsWith("::ffff:127.") || host.equals("localhost")
                || host.endsWith(".localhost") || host.endsWith(".invalid") || host.endsWith(".test")
                || host.endsWith(".example") || host.equals("example.com") || host.equals("example.org")
                || host.equals("example.net") || host.contains(" ") || host.contains("/")
                || (!host.contains(".") && !host.contains(":"));
    }
}
