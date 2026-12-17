package dev.ultragit.uploader.upload

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ForegroundInfo
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OutOfQuotaPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.ultragit.uploader.R
import dev.ultragit.uploader.UltraGitApp
import java.util.concurrent.TimeUnit

/**
 * Keeps the queue alive outside the UI. The worker simply waits for the shared engine to drain, so
 * there is exactly one upload loop per process and no duplicated transfers.
 */
class UploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    /**
     * WorkManager promotes expedited work to a foreground service on Android 11 and older, and the
     * base implementation throws "Not implemented" — the queue would never start there.
     */
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val container = (applicationContext as UltraGitApp).container
        return container.notifier.foregroundInfo(
            title = applicationContext.getString(R.string.notif_title, applicationContext.getString(R.string.app_name)),
            text = applicationContext.getString(R.string.home_subtitle),
            percent = 0,
            indeterminate = true
        )
    }

    override suspend fun doWork(): Result {
        val container = (applicationContext as UltraGitApp).container
        // Escape hatch: on devices where a dataSync foreground service is rejected, the queue can
        // still drain while the app is open instead of taking the process down.
        if (container.settings.current.foregroundService) {
            try {
                setForeground(
                    container.notifier.foregroundInfo(
                        title = applicationContext.getString(R.string.notif_title, applicationContext.getString(R.string.app_name)),
                        text = applicationContext.getString(R.string.home_subtitle),
                        percent = 0,
                        indeterminate = true
                    )
                )
            } catch (t: Throwable) {
                // Some OEM builds refuse a dataSync service started from the background. Say so in
                // the log instead of letting the queue die silently when the app leaves the screen.
                container.logger.warn("worker", "Background service refused: ${t.message}")
            }
        }
        return try {
            // WorkManager can be the first thing to run in a fresh process, long before the UI is
            // opened: without this the killed task stays UPLOADING and the worker waits forever.
            container.engine.recoverInterrupted()
            container.engine.awaitIdle()
            Result.success()
        } catch (t: Throwable) {
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val UNIQUE_NAME = "ultragit-upload-queue"

        fun schedule(context: Context) {
            val request = OneTimeWorkRequestBuilder<UploadWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .addTag(UNIQUE_NAME)
                .build()
            runCatching {
                WorkManager.getInstance(context)
                    .enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
            }
        }
    }
}
