package org.icegram.messenger.xray;

import org.json.JSONObject;

import java.lang.reflect.Method;

final class XrayCore {
    private static Method bridge;

    private XrayCore() {}

    static Object call(String method, JSONObject payload) throws Exception {
        if (!XrayProcess.isDedicated()) throw new IllegalStateException("Dedicated process required");
        if (bridge == null) {
            bridge = Class.forName("libXray.LibXray").getMethod("invoke", String.class);
        }
        JSONObject request = new JSONObject().put("apiVersion", 3).put("method", method)
                .put("payload", payload == null ? new JSONObject() : payload);
        String raw = (String) bridge.invoke(null, request.toString());
        JSONObject response = new JSONObject(raw);
        if (!response.optBoolean("success")) throw new IllegalStateException("Core operation failed");
        return response.opt("data");
    }
}
