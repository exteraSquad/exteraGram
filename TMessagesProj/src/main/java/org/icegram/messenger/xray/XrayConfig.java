package org.icegram.messenger.xray;

import org.json.JSONArray;
import org.json.JSONObject;

final class XrayConfig {
    private XrayConfig() {}

    static JSONObject outbound(JSONObject source) throws Exception {
        String protocol = source.getString("protocol");
        if (!protocol.equals("vless") && !protocol.equals("vmess")
                && !protocol.equals("trojan") && !protocol.equals("shadowsocks")) {
            throw new IllegalArgumentException("Unsupported node");
        }
        JSONObject result = new JSONObject(source.toString());
        JSONObject stream = result.optJSONObject("streamSettings");
        if (stream != null) {
            JSONObject tls = stream.optJSONObject("tlsSettings");
            if (tls != null && tls.optBoolean("allowInsecure")) throw new IllegalArgumentException("Verified TLS required");
        }
        result.put("tag", "proxy");
        result.put("mux", new JSONObject().put("enabled", false));
        result.remove("proxySettings");
        result.remove("sendThrough");
        return result;
    }

    static JSONObject build(JSONObject outbound, int port, String user, String password) throws Exception {
        JSONObject config = new JSONObject()
                .put("log", new JSONObject().put("loglevel", "warning").put("access", "none").put("error", "none"))
                .put("outbounds", new JSONArray().put(outbound(outbound)));
        if (port > 0) {
            if (port > 65535 || user.isEmpty() || password.isEmpty()) {
                throw new IllegalArgumentException("Invalid local endpoint");
            }
            JSONObject settings = new JSONObject().put("auth", "password").put("udp", false)
                    .put("accounts", new JSONArray().put(new JSONObject().put("user", user).put("pass", password)));
            config.put("inbounds", new JSONArray().put(new JSONObject().put("tag", "local-socks")
                    .put("listen", "127.0.0.1").put("port", port).put("protocol", "socks")
                    .put("settings", settings)));
        }
        return config;
    }
}
