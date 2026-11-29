package org.icegram.messenger.xray;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;

public final class XrayAutomationSettings {
    private XrayAutomationSettings() {}

    static SharedPreferences preferences() {
        return ApplicationLoader.applicationContext.getSharedPreferences("icegram_xray_automation", Context.MODE_PRIVATE);
    }

    public static boolean autoSelect() { return preferences().getBoolean("autoSelect", true); }
    public static boolean ladder() { return preferences().getBoolean("ladder", true); }
    public static boolean allowDirect() { return preferences().getBoolean("allowDirect", true); }
    public static boolean pauseVpn() { return preferences().getBoolean("pauseVpn", true); }
    public static String pinned() { return preferences().getString("pinned", ""); }
    public static String sensitivity() { return preferences().getString("sensitivity", "normal"); }
    public static int interval() {
        int value = preferences().getInt("interval", 15);
        return value == 5 || value == 30 ? value : 15;
    }

    public static void setBoolean(String key, boolean value) {
        if (!key.equals("autoSelect") && !key.equals("ladder") && !key.equals("allowDirect") && !key.equals("pauseVpn")) return;
        preferences().edit().putBoolean(key, value).apply();
    }

    public static void setInterval(int minutes) {
        if (minutes == 5 || minutes == 15 || minutes == 30) preferences().edit().putInt("interval", minutes).apply();
        XrayScheduler.sync();
    }

    public static void setSensitivity(String value) {
        if (value.equals("aggressive") || value.equals("normal") || value.equals("cautious")) {
            preferences().edit().putString("sensitivity", value).apply();
        }
    }

    public static void pin(String id) { preferences().edit().putString("pinned", id).apply(); }
}
