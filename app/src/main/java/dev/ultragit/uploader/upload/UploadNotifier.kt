package dev.ultragit.uploader.upload

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.ForegroundInfo
import dev.ultragit.uploader.MainActivity
import dev.ultragit.uploader.R

class UploadNotifier(private val context: Context) {

    init {
        ensureChannels()
    }

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_PROGRESS) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_PROGRESS, context.getString(R.string.channel_uploads), NotificationManager.IMPORTANCE_LOW)
                    .apply {
                        description = context.getString(R.string.home_subtitle)
                        setShowBadge(false)
                    }
            )
        }
        if (manager.getNotificationChannel(CHANNEL_RESULTS) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_RESULTS, context.getString(R.string.channel_uploads), NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
    }

    fun foregroundInfo(title: String, text: String, percent: Int, indeterminate: Boolean): ForegroundInfo {
        ensureChannels()
        val notification = progressNotification(title, text, percent, indeterminate)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(PROGRESS_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(PROGRESS_ID, notification)
        }
    }

    fun updateProgress(title: String, text: String, percent: Int, indeterminate: Boolean = false) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.notify(PROGRESS_ID, progressNotification(title, text, percent, indeterminate)) }
    }

    fun completed(taskName: String) {
        notifyResult(
            id = RESULT_ID,
            title = context.getString(R.string.notif_done, taskName),
            text = context.getString(R.string.app_name)
        )
    }

    fun failed(taskName: String, error: String) {
        notifyResult(
            id = RESULT_ID,
            title = context.getString(R.string.notif_failed, taskName),
            text = error
        )
    }

    fun clearProgress() {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.cancel(PROGRESS_ID) }
    }

    private fun notifyResult(id: Int, title: String, text: String) {
        ensureChannels()
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val notification = NotificationCompat.Builder(context, CHANNEL_RESULTS)
            .setSmallIcon(R.drawable.ic_stat_upload)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(contentIntent())
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { manager.notify(id, notification) }
    }

    private fun progressNotification(title: String, text: String, percent: Int, indeterminate: Boolean): Notification {
        return NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_upload)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(contentIntent())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setProgress(100, percent.coerceIn(0, 100), indeterminate)
            .build()
    }

    private fun contentIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_UPLOADS, true)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        return PendingIntent.getActivity(context, 0, intent, flags)
    }

    companion object {
        const val CHANNEL_PROGRESS = "uploads_progress"
        const val CHANNEL_RESULTS = "uploads_results"
        const val PROGRESS_ID = 4101
        const val RESULT_ID = 4102
    }
}
