package org.icegram.messenger.xray;

import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;
import java.net.URL;
import java.net.URLEncoder;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Locale;
import java.util.zip.GZIPInputStream;

final class XraySubscription {
    static final int MAX_NODES = 60;
    private static final int MAX_BYTES = 1024 * 1024;

    interface Native {
        Object call(String method, JSONObject payload) throws Exception;
    }

    private XraySubscription() {}

    static final class Fetched {
        final String text;
        final JSONObject userInfo;

        Fetched(String text, JSONObject userInfo) {
            this.text = text;
            this.userInfo = userInfo;
        }
    }

    static URL validateUrl(String value) throws Exception {
        if (value.length() > 8192) throw new IllegalArgumentException("Invalid subscription URL");
        URL url = new URL(value);
        if (!"https".equalsIgnoreCase(url.getProtocol()) || url.getHost().isEmpty()
                || url.getUserInfo() != null || url.getRef() != null) {
            throw new IllegalArgumentException("HTTPS subscription required");
        }
        return url;
    }

    static Fetched fetch(String address) throws Exception {
        URL url = validateUrl(address);
        long deadline = System.nanoTime() + 30_000_000_000L;
        for (int redirect = 0; redirect <= 3; redirect++) {
            if (System.nanoTime() > deadline) throw new IllegalStateException("Subscription deadline exceeded");
            HttpURLConnection connection = (HttpURLConnection) url.openConnection(Proxy.NO_PROXY);
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(10_000);
            connection.setUseCaches(false);
            connection.setRequestProperty("Accept", "text/plain, application/octet-stream");
            connection.setRequestProperty("Accept-Encoding", "gzip");
            try {
                int status = connection.getResponseCode();
                if (status >= 300 && status <= 399) {
                    String location = connection.getHeaderField("Location");
                    if (location == null || redirect == 3) throw new IllegalStateException("Redirect unavailable");
                    url = validateUrl(new URL(url, location).toExternalForm());
                    continue;
                }
                if (status != 200 || connection.getContentLengthLong() > MAX_BYTES) {
                    throw new IllegalStateException("Subscription unavailable");
                }
                try (InputStream network = connection.getInputStream();
                     InputStream input = "gzip".equalsIgnoreCase(connection.getContentEncoding())
                             ? new GZIPInputStream(network) : network;
                     ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        if (output.size() + count > MAX_BYTES || System.nanoTime() > deadline) {
                            throw new IllegalStateException("Subscription limit exceeded");
                        }
                        output.write(buffer, 0, count);
                    }
                    return new Fetched(output.toString("UTF-8"), XrayUserInfo.parse(connection.getHeaderField("subscription-userinfo")));
                }
            } finally {
                connection.disconnect();
            }
        }
        throw new IllegalStateException("Subscription unavailable");
    }

    static JSONArray parse(String text, String owner, Native core) throws Exception {
        if (text.length() > MAX_BYTES) throw new IllegalArgumentException("Subscription too large");
        Object decoded = core.call("decodeSubscriptionText", new JSONObject().put("text", text));
        String content = ((JSONObject) decoded).getString("text");
        content = content.trim();
        if (!content.contains("://")) {
            try { content = decodeBase64(content); } catch (Exception ignored) {}
        }
        JSONArray nodes = new JSONArray();
        HashSet<String> identities = new HashSet<>();
        for (String raw : content.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.isEmpty() || line.length() > 16384 || nodes.length() >= MAX_NODES) continue;
            String id = identity(owner + "|" + line);
            if (!identities.add(id)) continue;
            String name = "—";
            JSONObject node = new JSONObject().put("id", id).put("subscriptionId", owner)
                    .put("ping", -1).put("checkedAt", 0).put("service", true);
            try {
                int fragment = line.lastIndexOf("#");
                name = safeName(fragment >= 0 ? URLDecoder.decode(line.substring(fragment + 1), "UTF-8") : line, "—");
                Object converted = core.call("convertShareLinksToXrayJson", new JSONObject().put("text", normalize(line)));
                JSONObject source = converted instanceof JSONObject ? (JSONObject) converted : new JSONObject(converted.toString());
                JSONObject original = source.getJSONArray("outbounds").getJSONObject(0);
                name = safeName(original.optString("tag"), original.optString("protocol", "—"));
                if (XrayNodeRules.service(original, name)) {
                    nodes.put(node.put("name", name));
                    continue;
                }
                JSONObject outbound = XrayConfig.outbound(original);
                if (outbound.toString().length() > 32768) throw new IllegalArgumentException("Node too large");
                JSONObject config = XrayConfig.build(outbound, 0, "", "");
                core.call("testXray", new JSONObject().put("xrayJson", config.toString()));
                node.put("outbound", outbound).put("service", false);
            } catch (Exception ignored) {
            }
            nodes.put(node.put("name", name));
        }
        if (nodes.length() == 0) throw new IllegalArgumentException("No subscription entries");
        return nodes;
    }

    static String normalize(String text) throws Exception {
        String content = text.trim();
        if (content.startsWith("\uFEFF")) content = content.substring(1);
        if (!content.contains("://")) content = decodeBase64(content);
        StringBuilder result = new StringBuilder();
        int attempted = 0;
        for (String candidate : content.split("\\r?\\n")) {
            String line = candidate.trim();
            int separator = line.indexOf("://");
            if (separator < 0 || line.length() > 16384) continue;
            String scheme = line.substring(0, separator).toLowerCase(Locale.ROOT);
            if (!scheme.equals("vless") && !scheme.equals("vmess") && !scheme.equals("trojan") && !scheme.equals("ss")) continue;
            if (++attempted > 120) break;
            line = scheme + line.substring(separator);
            try {
                if (scheme.equals("vmess") && !line.substring(8).contains("@")) line = legacyVmess(line);
                if (scheme.equals("ss") && !line.substring(5).split("#", 2)[0].contains("@")) line = legacyShadowsocks(line);
                result.append(line).append('\n');
            } catch (Exception ignored) {
            }
        }
        if (result.length() == 0) throw new IllegalArgumentException("No supported nodes");
        return result.toString();
    }

    private static String decodeBase64(String value) {
        return new String(Base64.decode(value.replace('-', '+').replace('_', '/'), Base64.DEFAULT), StandardCharsets.UTF_8);
    }

    private static String legacyVmess(String line) throws Exception {
        JSONObject node = new JSONObject(decodeBase64(line.substring(8).split("#", 2)[0]));
        String id = node.getString("id");
        String host = node.getString("add");
        int port = node.getInt("port");
        if (id.isEmpty() || host.isEmpty() || port < 1 || port > 65535 || node.optInt("aid", 0) != 0
                || node.optBoolean("allowInsecure") || node.optString("allowInsecure").equals("1")) {
            throw new IllegalArgumentException("Unsupported legacy VMess settings");
        }
        StringBuilder query = new StringBuilder();
        parameter(query, "encryption", node.optString("scy", "auto"));
        String transport = node.optString("net", "tcp");
        parameter(query, "type", transport);
        String tls = node.optString("tls");
        parameter(query, "security", tls.equals("tls") || tls.equals("true") ? "tls" : "none");
        parameter(query, "sni", node.optString("sni"));
        parameter(query, "fp", node.optString("fp"));
        parameter(query, "alpn", node.optString("alpn"));
        parameter(query, "host", node.optString("host"));
        parameter(query, "path", node.optString("path"));
        parameter(query, "headerType", node.optString("type"));
        if (transport.equals("grpc")) parameter(query, "serviceName", node.optString("serviceName", node.optString("path")));
        String address = new URI("vmess", id, host, port, null, null, null).toASCIIString();
        return address + "?" + query + "#" + URLEncoder.encode(node.optString("ps"), "UTF-8").replace("+", "%20");
    }

    private static void parameter(StringBuilder query, String name, String value) throws Exception {
        if (value.isEmpty()) return;
        if (query.length() > 0) query.append('&');
        query.append(name).append('=').append(URLEncoder.encode(value, "UTF-8"));
    }

    private static String legacyShadowsocks(String line) {
        String[] parts = line.substring(5).split("#", 2);
        String decoded = decodeBase64(parts[0]);
        int separator = decoded.lastIndexOf('@');
        if (separator < 1) throw new IllegalArgumentException("Invalid legacy Shadowsocks settings");
        String auth = Base64.encodeToString(decoded.substring(0, separator).getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP | Base64.URL_SAFE | Base64.NO_PADDING);
        return "ss://" + auth + "@" + decoded.substring(separator + 1) + (parts.length == 2 ? "#" + parts[1] : "");
    }

    private static String safeName(String name, String protocol) {
        if (name == null || name.isEmpty() || name.contains("://")) return protocol.toUpperCase(Locale.ROOT);
        String sanitized = name.replaceAll("[\\p{Cntrl}\\p{Cf}]", " ");
        return sanitized.substring(0, Math.min(sanitized.length(), 64));
    }

    private static String identity(String value) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        StringBuilder result = new StringBuilder();
        for (byte item : digest) result.append(String.format(Locale.ROOT, "%02x", item & 255));
        return result.toString();
    }
}
