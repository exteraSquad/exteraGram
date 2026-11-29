package org.icegram.messenger.xray;

import android.os.Bundle;

import org.json.JSONObject;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.security.SecureRandom;

public final class XrayService extends XrayBoundService {
    @Override
    protected Bundle handle(Bundle input) throws Exception {
        String operation = input.getString("operation", "");
        if (operation.equals("stop")) {
            XrayCore.call("stopXray", null);
            return new Bundle();
        }
        if (!operation.equals("start")) throw new IllegalArgumentException("Unknown operation");
        String raw = input.getString("outbound", "");
        if (raw.length() > 65536) throw new IllegalArgumentException("Node too large");
        return start(new JSONObject(raw));
    }

    static Bundle start(JSONObject source) throws Exception {
        JSONObject outbound = XrayConfig.outbound(source);
        XrayCore.call("stopXray", null);
        String user = randomToken();
        String password = randomToken();
        for (int attempt = 0; attempt < 3; attempt++) {
            int port;
            try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
                port = socket.getLocalPort();
            }
            JSONObject payload = new JSONObject().put("xrayJson", XrayConfig.build(outbound, port, user, password).toString());
            XrayCore.call("testXray", payload);
            try {
                XrayCore.call("runXray", payload);
                Bundle result = new Bundle();
                result.putInt("port", port);
                result.putString("user", user);
                result.putString("password", password);
                return result;
            } catch (Exception ignored) {
                XrayCore.call("stopXray", null);
            }
        }
        throw new IllegalStateException("Local endpoint unavailable");
    }

    private static String randomToken() {
        byte[] bytes = new byte[24];
        new SecureRandom().nextBytes(bytes);
        return android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP | android.util.Base64.URL_SAFE);
    }
}
