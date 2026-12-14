package dev.ultragit.uploader.upload

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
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

    override suspend fun doWork(): Result {
        val container = (applicationContext as UltraGitApp).container
        // Escape hatch: on devices where a dataSync foreground service is rejected, the queue can
        // still drain while the app is open instead of taking the process down.
        if (container.settings.current.foregroundService) runCatching {
            setForeground(
                container.notifier.foregroundInfo(
                    title = applicationContext.getString(R.string.notif_title, applicationContext.getString(R.string.app_name)),
                    text = applicationContext.getString(R.string.home_subtitle),
                    percent = 0,
                    indeterminate = true
                )
            )
        }
        return try {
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
                .addTag(UNIQUE_NAME)
                .build()
            runCatching {
                WorkManager.getInstance(context)
                    .enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
            }
        }
    }
}
