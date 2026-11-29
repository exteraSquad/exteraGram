package org.icegram.messenger.xray;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

public final class XrayJvmTest {
    private static int checks;

    private static void check(boolean condition) {
        checks++;
        if (!condition) throw new AssertionError("Xray assertion " + checks);
    }

    private static void configTests() throws Exception {
        for (String protocol : new String[]{"vless", "vmess", "trojan", "shadowsocks"}) {
            JSONObject outbound = new JSONObject().put("protocol", protocol).put("settings", new JSONObject());
            JSONObject config = XrayConfig.build(outbound, 49153, "local-user", "local-password");
            JSONObject inbound = config.getJSONArray("inbounds").getJSONObject(0);
            check(inbound.getString("listen").equals("127.0.0.1"));
            check(inbound.getString("protocol").equals("socks"));
            check(inbound.getJSONObject("settings").getString("auth").equals("password"));
            check(!inbound.getJSONObject("settings").getBoolean("udp"));
            check(config.getJSONArray("outbounds").length() == 1);
            check(!config.getJSONArray("outbounds").getJSONObject(0).getJSONObject("mux").getBoolean("enabled"));
            check(!config.has("stats") && !config.has("routing") && !config.has("dns") && !config.has("api"));
            check(config.getJSONObject("log").getString("loglevel").equals("warning"));
            check(!XrayConfig.build(outbound, 0, "", "").has("inbounds"));
        }
        for (String address : new String[]{"http://example.invalid/token", "https://user:pass@example.invalid/", "https://example.invalid/#token"}) {
            boolean rejected = false;
            try { XraySubscription.validateUrl(address); } catch (Exception expected) { rejected = true; }
            check(rejected);
        }
        check(XraySubscription.validateUrl("https://example.invalid/private?token=canary").getProtocol().equals("https"));
        boolean rejected = false;
        try { XrayConfig.outbound(new JSONObject().put("protocol", "freedom")); } catch (Exception expected) { rejected = true; }
        check(rejected);
        check(XraySubscription.normalize(base64("vless://fixture@127.0.0.1:1")).startsWith("vless://"));
    }

    private static String base64(String value) {
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static void nativeTests(String[] arguments) throws Exception {
        Process process = new ProcessBuilder(arguments[0], arguments[1], "--bridge", arguments[2])
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try (PrintWriter writer = new PrintWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8), true);
             BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            XraySubscription.Native core = (method, payload) -> {
                writer.println(new JSONObject().put("apiVersion", 3).put("method", method).put("payload", payload));
                String line = reader.readLine();
                if (line == null) throw new IllegalStateException("Native bridge unavailable");
                JSONObject response = new JSONObject(line);
                if (!response.optBoolean("success")) throw new IllegalStateException("Native operation rejected (" + method + ")");
                return response.opt("data");
            };
            JSONObject vmess = new JSONObject().put("v", "2").put("ps", "VMess node").put("add", "192.0.2.10")
                    .put("port", "443").put("id", "11111111-1111-4111-8111-111111111111").put("aid", "0")
                    .put("net", "ws").put("path", "/").put("tls", "tls").put("sni", "example.invalid").put("scy", "auto");
            String[] links = {
                "vless://11111111-1111-4111-8111-111111111111@192.0.2.10:443?security=tls&sni=example.invalid&type=tcp#VLESS%20node",
                "vmess://" + base64(vmess.toString()),
                "trojan://canary-password@192.0.2.10:443?security=tls&sni=example.invalid#Trojan%20node",
                "ss://" + base64("aes-128-gcm:canary-password") + "@192.0.2.10:443#SS%20node"
            };
            JSONArray all = new JSONArray();
            for (String link : links) {
                System.out.println("Testing native fixture protocol: " + link.substring(0, link.indexOf(":")));
                JSONArray nodes = XraySubscription.parse(link, "owner-one", core);
                check(nodes.length() == 1);
                check(!nodes.getJSONObject(0).getString("name").contains("://"));
                check(!nodes.getJSONObject(0).getBoolean("service"));
                all.put(nodes.getJSONObject(0));
            }
            String subscription = String.join("\r\n", links);
            for (String encoded : new String[]{subscription, base64(subscription), base64(subscription).replace("=", ""),
                    Base64.getUrlEncoder().withoutPadding().encodeToString(subscription.getBytes(StandardCharsets.UTF_8))}) {
                check(XraySubscription.parse(encoded, "owner-one", core).length() == 4);
            }
            check(XraySubscription.parse(links[0] + "\n" + links[0], "owner-one", core).length() == 1);
            check(XraySubscription.parse("ss://" + base64("aes-128-gcm:canary-password@192.0.2.10:443") + "#legacy", "owner-one", core).length() == 1);
            check(!XraySubscription.parse(links[0], "owner-two", core).getJSONObject(0).getString("id")
                    .equals(all.getJSONObject(0).getString("id")));
            boolean rejected = false;
            check(XraySubscription.parse("https://example.invalid/not-a-node", "owner-one", core).getJSONObject(0).getBoolean("service"));
            JSONObject outbound = all.getJSONObject(0).getJSONObject("outbound");
            int port;
            try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) { port = socket.getLocalPort(); }
            String config = XrayConfig.build(outbound, port, "local-user", "local-password").toString();
            core.call("testXray", new JSONObject().put("xrayJson", config));
            core.call("runXray", new JSONObject().put("xrayJson", config));
            check(((JSONObject) core.call("getXrayState", new JSONObject())).getBoolean("running"));
            try (Socket socket = new Socket("127.0.0.1", port)) {
                socket.setSoTimeout(3000);
                socket.getOutputStream().write(new byte[]{5, 1, 0});
                check(socket.getInputStream().read() == 5);
                check(socket.getInputStream().read() == 255);
            }
            for (boolean valid : new boolean[]{false, true}) {
                try (Socket socket = new Socket("127.0.0.1", port)) {
                    socket.setSoTimeout(3000);
                    socket.getOutputStream().write(new byte[]{5, 1, 2});
                    check(socket.getInputStream().read() == 5);
                    check(socket.getInputStream().read() == 2);
                    byte[] user = "local-user".getBytes(StandardCharsets.UTF_8);
                    byte[] password = (valid ? "local-password" : "wrong-password").getBytes(StandardCharsets.UTF_8);
                    socket.getOutputStream().write(1);
                    socket.getOutputStream().write(user.length);
                    socket.getOutputStream().write(user);
                    socket.getOutputStream().write(password.length);
                    socket.getOutputStream().write(password);
                    check(socket.getInputStream().read() == 1);
                    check((socket.getInputStream().read() == 0) == valid);
                }
            }
            JSONArray configs = new JSONArray().put(new JSONObject().put("xrayJson", XrayConfig.build(outbound, 0, "", "").toString()).put("outboundTag", "proxy"));
            JSONObject ping = new JSONObject().put("configs", configs).put("timeout", 1).put("url", "http://127.0.0.1:1");
            rejected = false;
            try { core.call("pingBatch", ping); } catch (Exception expected) { rejected = true; }
            check(rejected);
            core.call("stopXray", new JSONObject());
            check(!((JSONObject) core.call("getXrayState", new JSONObject())).getBoolean("running"));
            check(((JSONObject) core.call("pingBatch", ping)).getJSONArray("results").length() == 1);
            for (int index = 1; index < 6; index++) configs.put(configs.getJSONObject(0));
            rejected = false;
            try { core.call("pingBatch", ping); } catch (Exception expected) { rejected = true; }
            check(rejected);
        } finally {
            process.destroyForcibly();
        }
    }

    public static void main(String[] arguments) throws Exception {
        configTests();
        if (arguments.length == 3) nativeTests(arguments);
        System.out.println("PASS: " + checks + " Java Xray checks" + (arguments.length == 3 ? " with official Linux native core" : " (no native runtime)"));
    }
}
