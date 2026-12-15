package dev.ultragit.uploader.upload

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import dev.ultragit.uploader.MainActivity
import dev.ultragit.uploader.R

/** Progress and result notifications for release restores, on their own channels. */
class RestoreNotifier(private val context: Context) {

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_PROGRESS) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_PROGRESS, context.getString(R.string.channel_restore), NotificationManager.IMPORTANCE_LOW)
                    .apply {
                        description = context.getString(R.string.restore_channel_note)
                        setShowBadge(false)
                    }
            )
        }
        if (manager.getNotificationChannel(CHANNEL_RESULTS) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_RESULTS, context.getString(R.string.channel_restore), NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
    }

    fun progress(title: String, text: String, percent: Int, indeterminate: Boolean): Notification {
        ensureChannels()
        return NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_upload)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openApp())
            .addAction(0, context.getString(R.string.cancel), cancelIntent())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setProgress(100, percent.coerceIn(0, 100), indeterminate)
            .build()
    }

    fun update(title: String, text: String, percent: Int, indeterminate: Boolean) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.notify(PROGRESS_ID, progress(title, text, percent, indeterminate)) }
    }

    fun completed(name: String) = result(context.getString(R.string.restore_notif_done, name))

    fun failed(error: String) = result(context.getString(R.string.restore_notif_failed, error))

    fun cancelled(name: String) = result(context.getString(R.string.restore_notif_cancelled, name))

    /** The transfer broke, but the journal kept the progress: offer a resume. */
    fun interrupted(name: String) = result(context.getString(R.string.restore_notif_interrupted, name))

    fun clearProgress() {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.cancel(PROGRESS_ID) }
    }

    private fun result(text: String) {
        ensureChannels()
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val notification = NotificationCompat.Builder(context, CHANNEL_RESULTS)
            .setSmallIcon(R.drawable.ic_stat_upload)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { manager.notify(RESULT_ID, notification) }
    }

    private fun openApp(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        return PendingIntent.getActivity(context, 1, intent, flags)
    }

    private fun cancelIntent(): PendingIntent {
        val intent = Intent(context, RestoreService::class.java).setAction(RestoreService.ACTION_CANCEL)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        return PendingIntent.getService(context, 2, intent, flags)
    }

    companion object {
        const val CHANNEL_PROGRESS = "restore_progress"
        const val CHANNEL_RESULTS = "restore_results"
        const val PROGRESS_ID = 4201
        const val RESULT_ID = 4202
    }
}
