package org.icegram.messenger.xray;

import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import org.icegram.messenger.UltraEconomyController;
import org.telegram.messenger.ApplicationLoader;

import java.util.concurrent.TimeUnit;

public final class XrayScheduler {
    private static final String PERIODIC = "icegram_xray_periodic";
    private static final String SHORT = "icegram_xray_short";
    private static final String PROBLEM = "icegram_xray_problem";
    private static long lastProblem;

    private XrayScheduler() {}

    private static WorkManager manager() { return WorkManager.getInstance(ApplicationLoader.applicationContext); }
    private static Constraints constraints() {
        return new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build();
    }
    private static boolean eligible() {
        return XrayController.getInstance().hasSubscriptions() && XrayController.getInstance().hasBackgroundIntent()
                && !XrayVpnController.isPaused() && !UltraEconomyController.isBackgroundWorkPaused();
    }
    private static OneTimeWorkRequest once(long delay, TimeUnit unit) {
        OneTimeWorkRequest.Builder builder = new OneTimeWorkRequest.Builder(XrayAutomationWorker.class).setConstraints(constraints())
                .setInitialDelay(delay, unit);
        if (unit == TimeUnit.MINUTES) builder.addTag("xray-short");
        return builder.build();
    }

    public static void sync() {
        try {
            if (!eligible()) {
                manager().cancelUniqueWork(PERIODIC);
                manager().cancelUniqueWork(SHORT);
                manager().cancelUniqueWork(PROBLEM);
            } else if (XrayAutomationSettings.interval() == 5) {
                manager().cancelUniqueWork(PERIODIC);
                manager().enqueueUniqueWork(SHORT, ExistingWorkPolicy.KEEP, once(5, TimeUnit.MINUTES));
            } else {
                manager().cancelUniqueWork(SHORT);
                manager().enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE,
                        new PeriodicWorkRequest.Builder(XrayAutomationWorker.class, XrayAutomationSettings.interval(), TimeUnit.MINUTES)
                                .setConstraints(constraints()).setInitialDelay(1, TimeUnit.MINUTES).build());
            }
        } catch (Exception ignored) {}
    }

    public static void afterShortWork() {
        try {
            if (eligible() && XrayAutomationSettings.interval() == 5) {
                manager().enqueueUniqueWork(SHORT, ExistingWorkPolicy.APPEND_OR_REPLACE, once(5, TimeUnit.MINUTES));
            }
        } catch (Exception ignored) {}
    }

    static void problem() {
        long now = android.os.SystemClock.elapsedRealtime();
        if (lastProblem > 0 && now - lastProblem < 300_000) return;
        lastProblem = now;
        try {
            if (eligible()) manager().enqueueUniqueWork(PROBLEM, ExistingWorkPolicy.KEEP, once(10, TimeUnit.SECONDS));
        } catch (Exception ignored) {}
    }
}
