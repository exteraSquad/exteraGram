package org.icegram.messenger.xray;

import android.app.Application;
import android.os.Build;
import android.system.Os;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

public final class XrayProcess {
    private XrayProcess() {}

    public static boolean isDedicated() {
        String name = "";
        if (Build.VERSION.SDK_INT >= 28) {
            name = Application.getProcessName();
        } else {
            try (FileInputStream source = new FileInputStream("/proc/self/cmdline")) {
                byte[] buffer = new byte[256];
                int count = source.read(buffer);
                int end = 0;
                while (end < count && buffer[end] != 0) end++;
                name = new String(buffer, 0, end, StandardCharsets.UTF_8);
            } catch (Exception ignored) {
                return false;
            }
        }
        return name != null && (name.endsWith(":xray") || name.endsWith(":xray_probe"));
    }

    static void configureRuntime() throws Exception {
        if (!isDedicated()) throw new IllegalStateException("Dedicated process required");
        Os.setenv("GOMEMLIMIT", "64MiB", true);
        Os.setenv("GOMAXPROCS", "2", true);
        try (FileOutputStream sink = new FileOutputStream("/dev/null")) {
            Os.dup2(sink.getFD(), 1);
            Os.dup2(sink.getFD(), 2);
        }
    }
}
