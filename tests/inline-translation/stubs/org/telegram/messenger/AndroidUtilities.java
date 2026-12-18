package org.telegram.messenger;

import java.util.HashMap;
import java.util.Map;

public final class AndroidUtilities {
    private static final Map<Runnable, Runnable> pending = new HashMap<>();
    public static void runOnUIThread(Runnable runnable) { runnable.run(); }
    public static void runOnUIThread(Runnable runnable, long delay) { pending.put(runnable, runnable); }
    public static void cancelRunOnUIThread(Runnable runnable) { pending.remove(runnable); }
    public static void firePending() { for (Runnable runnable : pending.values().toArray(new Runnable[0])) runnable.run(); pending.clear(); }
}
