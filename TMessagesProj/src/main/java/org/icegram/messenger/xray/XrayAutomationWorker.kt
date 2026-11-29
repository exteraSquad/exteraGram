package org.icegram.messenger.xray

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class XrayAutomationWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        return try {
            suspendCancellableCoroutine<Unit> { continuation ->
                XrayController.getInstance().refresh(true) {
                    if (continuation.isActive) continuation.resume(Unit)
                }
                continuation.invokeOnCancellation { XrayController.getInstance().cancelMeasurements() }
            }
            Result.success()
        } finally {
            if (tags.contains("xray-short")) XrayScheduler.afterShortWork()
        }
    }
}
