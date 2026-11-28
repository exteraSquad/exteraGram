package org.icegram.messenger.xray;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URL;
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

    static URL validateUrl(String value) throws Exception {
        if (value.length() > 8192) throw new IllegalArgumentException("Invalid subscription URL");
        URL url = new URL(value);
        if (!"https".equalsIgnoreCase(url.getProtocol()) || url.getHost().isEmpty()
                || url.getUserInfo() != null || url.getRef() != null) {
            throw new IllegalArgumentException("HTTPS subscription required");
        }
        return url;
    }

    static String fetch(String address) throws Exception {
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
                    return output.toString("UTF-8");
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
        JSONArray nodes = new JSONArray();
        HashSet<String> identities = new HashSet<>();
        int attempted = 0;
        for (String candidate : content.split("\\r?\\n")) {
            String line = candidate.trim();
            String scheme = line.toLowerCase(Locale.ROOT);
            if (!scheme.startsWith("vless://") && !scheme.startsWith("vmess://")
                    && !scheme.startsWith("trojan://") && !scheme.startsWith("ss://")) continue;
            if (++attempted > 120 || nodes.length() >= MAX_NODES) break;
            if (line.length() > 16384) continue;
            try {
                Object converted = core.call("convertShareLinksToXrayJson", new JSONObject().put("text", line));
                JSONObject source = converted instanceof JSONObject ? (JSONObject) converted : new JSONObject(converted.toString());
                JSONObject original = source.getJSONArray("outbounds").getJSONObject(0);
                String name = safeName(original.optString("tag"), original.getString("protocol"));
                JSONObject outbound = XrayConfig.outbound(original);
                if (outbound.toString().length() > 32768) continue;
                String id = identity(owner + "|" + outbound.toString());
                if (!identities.add(id)) continue;
                JSONObject config = XrayConfig.build(outbound, 0, "", "");
                core.call("testXray", new JSONObject().put("xrayJson", config.toString()));
                nodes.put(new JSONObject().put("id", id).put("subscriptionId", owner).put("name", name)
                        .put("outbound", outbound).put("ping", -1).put("checkedAt", 0));
            } catch (Exception ignored) {
            }
        }
        if (nodes.length() == 0) throw new IllegalArgumentException("No supported nodes");
        return nodes;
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
