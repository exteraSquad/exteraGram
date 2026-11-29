package org.icegram.messenger.xray;

import org.json.JSONObject;

import java.util.HashSet;
import java.util.Locale;

final class XrayUserInfo {
    private XrayUserInfo() {}

    static JSONObject parse(String header) throws Exception {
        JSONObject result = new JSONObject();
        if (header == null || header.length() > 4096) return result;
        HashSet<String> seen = new HashSet<>();
        for (String field : header.split(";")) {
            String[] pair = field.trim().split("=", 2);
            if (pair.length != 2) continue;
            String key = pair[0].trim().toLowerCase(Locale.ROOT);
            if (!key.equals("upload") && !key.equals("download") && !key.equals("total") && !key.equals("expire")) continue;
            if (!seen.add(key)) { result.remove(key); continue; }
            try {
                String value = pair[1].trim();
                if (!value.matches("[0-9]{1,19}")) continue;
                long number = Long.parseLong(value);
                if (key.equals("expire") && number > 253402300799L) continue;
                result.put(key, number);
            } catch (NumberFormatException ignored) {}
        }
        if (result.has("total") && result.optLong("total") > 0 && result.has("upload") && result.has("download")) {
            long remaining = Math.max(0, result.getLong("total") - result.getLong("upload"));
            remaining = Math.max(0, remaining - result.getLong("download"));
            result.put("remaining", remaining);
        }
        return result;
    }
}
