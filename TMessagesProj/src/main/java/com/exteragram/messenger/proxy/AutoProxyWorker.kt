/* icegram additions. Licensed under GPL-3.0-or-later. */
package com.exteragram.messenger.proxy

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.suspendCancellableCoroutine
import org.icegram.messenger.IcegramConfig
import org.telegram.messenger.FileLog
import kotlin.coroutines.resume

class AutoProxyWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val xray = org.icegram.messenger.xray.XrayController.getInstance()
        if ((!IcegramConfig.isAutoProxyEnabled() && !xray.hasSubscriptions()) || org.icegram.messenger.UltraEconomyController.isBackgroundWorkPaused()) {
            return Result.success()
        }

        return try {
            val xrayOk = if (xray.hasSubscriptions()) suspendCancellableCoroutine<Boolean> { continuation ->
                xray.refresh(true) { success ->
                    if (continuation.isActive) continuation.resume(success)
                }
            } else true
            if (!IcegramConfig.isAutoProxyEnabled()) {
                return if (xrayOk || runAttemptCount >= 2) Result.success() else Result.retry()
            }
            val result = suspendCancellableCoroutine { continuation ->
                AutoProxyController.getInstance().refresh(true) { refreshResult ->
                    if (continuation.isActive) {
                        continuation.resume(refreshResult)
                    }
                }
            }
            if (result.sourceAvailable) Result.success() else Result.retry()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (t: Throwable) {
            FileLog.e(t)
            Result.retry()
        }
    }
}
