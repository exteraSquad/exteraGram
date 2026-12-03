/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.messenger;

import android.content.Intent;

import org.telegram.messenger.support.JobIntentService;

import java.util.concurrent.CountDownLatch;

public class KeepAliveJob extends JobIntentService {

    private static final long TIMEOUT_MS = 15 * 1000;
    private static volatile CountDownLatch countDownLatch;
    private static volatile boolean startingJob;
    private static final Object sync = new Object();

    public static void startJob() {
        if (!ApplicationLoader.mainInterfacePaused || !ApplicationLoader.isNetworkOnline()) {
            return;
        }
        Utilities.globalQueue.postRunnable(() -> {
            if (!ApplicationLoader.mainInterfacePaused || !ApplicationLoader.isNetworkOnline()) {
                return;
            }
            synchronized (sync) {
                if (startingJob || countDownLatch != null) {
                    return;
                }
                startingJob = true;
            }
            try {
                if (BuildVars.LOGS_ENABLED) {
                    FileLog.d("starting keep-alive job");
                }
                enqueueWork(ApplicationLoader.applicationContext, KeepAliveJob.class, 1000, new Intent());
            } catch (Exception ignore) {
                synchronized (sync) {
                    startingJob = false;
                }
            }
        });
    }

    private static void finishJobInternal() {
        synchronized (sync) {
            if (countDownLatch != null) {
                if (BuildVars.LOGS_ENABLED) {
                    FileLog.d("finish keep-alive job");
                }
                countDownLatch.countDown();
            }
            if (startingJob) {
                if (BuildVars.LOGS_ENABLED) {
                    FileLog.d("finish queued keep-alive job");
                }
                startingJob = false;
            }
        }
    }

    public static void finishJob() {
        Utilities.globalQueue.postRunnable(KeepAliveJob::finishJobInternal);
    }

    private static Runnable finishJobByTimeoutRunnable = KeepAliveJob::finishJobInternal;

    @Override
    protected void onHandleWork(Intent intent) {
        CountDownLatch latch;
        synchronized (sync) {
            if (!startingJob) {
                return;
            }
            latch = countDownLatch = new CountDownLatch(1);
        }
        if (BuildVars.LOGS_ENABLED) {
            FileLog.d("started keep-alive job");
        }
        Utilities.globalQueue.postRunnable(finishJobByTimeoutRunnable, TIMEOUT_MS);
        try {
            latch.await();
        } catch (Throwable ignore) {

        } finally {
            Utilities.globalQueue.cancelRunnable(finishJobByTimeoutRunnable);
            synchronized (sync) {
                countDownLatch = null;
                startingJob = false;
            }
        }
        if (BuildVars.LOGS_ENABLED) {
            FileLog.d("ended keep-alive job");
        }
    }
}
