package dev.ultragit.uploader.upload

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.ultragit.uploader.R
import dev.ultragit.uploader.UltraGitApp
import dev.ultragit.uploader.core.Formatting
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

/**
 * Restores a split release in a dataSync foreground service, so a multi-hour download survives the
 * user leaving the app, locking the screen, or the activity being recreated.
 */
class RestoreService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    @Volatile
    private var cancelled = false

    private var lastNotifyAt = 0L
    private var lastPhase = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            cancelled = true
            val running = job?.isActive == true
            job?.cancel()
            if (!running) {
                _status.value = RestoreRunner.Status(running = false, phase = "cancelled")
                stopSelf()
            }
            return START_NOT_STICKY
        }
        val container = (application as UltraGitApp).container
        val request = when {
            intent?.action == ACTION_RESUME -> resumeRequest(intent.getLongExtra(EXTRA_RELEASE_ID, 0L), container)
            else -> intent?.let(::readRequest)
        }
        if (request == null) {
            _status.value = RestoreRunner.Status(running = false, phase = "failed", error = getString(R.string.restore_notif_nothing_to_resume))
            stopSelf()
            return START_NOT_STICKY
        }

        val notifier = container.restoreNotifier
        val title = getString(R.string.restore_notif_title, request.releaseName)
        startForeground(notifier.progress(title, getString(R.string.restore_notif_prepare), 0, true))

        cancelled = false
        lastPhase = ""
        _status.value = RestoreRunner.Status(running = true, phase = "prepare")
        cleanupStaleWork(request.releaseId)

        job?.cancel()
        job = scope.launch {
            val service = ReleaseRestoreService(
                context = applicationContext,
                apiFactory = { container.api },
                logger = container.logger,
                limiter = container.limiter
            )
            try {
                val manifest = RestoreRunner.run(applicationContext, request, service) { progress ->
                    if (cancelled) throw CancellationException("cancelled")
                    _status.value = progress
                    maybeNotify(notifier, title, progress)
                }
                _status.value = RestoreRunner.Status(
                    running = false,
                    phase = "done",
                    done = manifest.size,
                    total = manifest.size,
                    finished = true
                )
                notifier.clearProgress()
                notifier.completed(manifest.originalName)
            } catch (t: Throwable) {
                // A blocking read keeps running after cancel(); report what the user asked for, not
                // whatever the interrupted call threw on the way out.
                if (cancelled || t is CancellationException) {
                    service.discard(request.releaseId)
                    val text = getString(R.string.restore_notif_cancelled, request.releaseName)
                    _status.value = RestoreRunner.Status(running = false, phase = "cancelled", error = text)
                    notifier.clearProgress()
                    notifier.cancelled(request.releaseName)
                    container.logger.warn("restore", "Restore of ${request.releaseName} cancelled")
                } else {
                    val message = t.message ?: t.javaClass.simpleName
                    val resumable = keepPartialWork(service, request.releaseId)
                    _status.value = RestoreRunner.Status(
                        running = false,
                        phase = "failed",
                        error = message,
                        resumable = resumable
                    )
                    notifier.clearProgress()
                    if (resumable) {
                        notifier.interrupted(request.releaseName)
                        container.logger.warn(
                            "restore",
                            "Restore of ${request.releaseName} interrupted at " +
                                "${service.journal(request.releaseId)?.appendedBytes ?: 0} bytes: $message"
                        )
                    } else {
                        notifier.failed(message)
                        container.logger.error("restore", "Restore of ${request.releaseName} failed: $message")
                    }
                }
            } finally {
                ServiceCompat.stopForeground(this@RestoreService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun maybeNotify(notifier: RestoreNotifier, title: String, progress: RestoreRunner.Status) {
        val now = System.currentTimeMillis()
        val percent = if (progress.total > 0) ((progress.done * 100) / progress.total).toInt() else 0
        if (progress.phase == lastPhase && now - lastNotifyAt < NOTIFY_INTERVAL_MS && percent < 100) return
        lastNotifyAt = now
        lastPhase = progress.phase
        val text = when (progress.phase) {
            "reassemble" -> getString(R.string.restore_notif_reassemble)
            "write" -> getString(R.string.restore_notif_write)
            else -> getString(
                R.string.restore_notif_progress,
                Formatting.bytes(progress.done),
                Formatting.bytes(progress.total)
            )
        }
        notifier.update(title, text, percent, indeterminate = false)
    }

    private fun resumeRequest(releaseId: Long, container: dev.ultragit.uploader.AppContainer): RestoreRunner.Request? {
        val journal = ReleaseRestoreService(
            context = applicationContext,
            apiFactory = { container.api },
            logger = container.logger,
            limiter = container.limiter
        ).journal(releaseId) ?: return null
        return RestoreRunner.Request(
            owner = journal.owner,
            repo = journal.repo,
            releaseId = journal.releaseId,
            releaseName = journal.releaseName,
            target = Uri.parse(journal.target)
        )
    }

    /**
     * Leftovers are worth keeping only when the failure was a transfer problem and something was
     * already appended; anything else (no manifest, wrong digest, no space) would fail the same way.
     */
    private fun keepPartialWork(service: ReleaseRestoreService, releaseId: Long): Boolean {
        val journal = service.journal(releaseId) ?: return false
        if (journal.appendedBytes <= 0) {
            service.discard(releaseId)
            return false
        }
        return true
    }

    /** A process that died mid-restore leaves parts in the cache; keep journalled work for a week. */
    private fun cleanupStaleWork(releaseId: Long) {
        val root = dev.ultragit.uploader.core.RestorePaths.root(this)
        val cutoff = System.currentTimeMillis() - RESUME_WINDOW_MS
        root.listFiles()
            ?.filter { it.name != releaseId.toString() }
            ?.forEach { dir ->
                val journal = File(dir, dev.ultragit.uploader.core.RestoreJournal.FILE_NAME)
                val keep = journal.exists() && journal.lastModified() >= cutoff
                if (!keep) runCatching { dir.deleteRecursively() }
            }
    }

    private fun readRequest(intent: Intent): RestoreRunner.Request? {
        val owner = intent.getStringExtra(EXTRA_OWNER) ?: return null
        val repo = intent.getStringExtra(EXTRA_REPO) ?: return null
        val target = intent.getStringExtra(EXTRA_TARGET)?.let(Uri::parse) ?: return null
        return RestoreRunner.Request(
            owner = owner,
            repo = repo,
            releaseId = intent.getLongExtra(EXTRA_RELEASE_ID, 0L),
            releaseName = intent.getStringExtra(EXTRA_RELEASE_NAME) ?: "release",
            target = target
        )
    }

    private fun startForeground(notification: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(this, RestoreNotifier.PROGRESS_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(RestoreNotifier.PROGRESS_ID, notification)
        }
    }

    companion object {
        const val ACTION_CANCEL = "dev.ultragit.uploader.action.RESTORE_CANCEL"
        const val ACTION_RESUME = "dev.ultragit.uploader.action.RESTORE_RESUME"

        private const val EXTRA_OWNER = "owner"
        private const val EXTRA_REPO = "repo"
        private const val EXTRA_RELEASE_ID = "releaseId"
        private const val EXTRA_RELEASE_NAME = "releaseName"
        private const val EXTRA_TARGET = "target"
        private const val NOTIFY_INTERVAL_MS = 400L
        private const val RESUME_WINDOW_MS = 7L * 24 * 60 * 60 * 1000

        private val _status = MutableStateFlow(RestoreRunner.Status())

        /** Survives activity recreation, so the dialog keeps showing progress after a rotation. */
        val status: StateFlow<RestoreRunner.Status> = _status.asStateFlow()

        fun start(context: Context, request: RestoreRunner.Request) {
            val intent = Intent(context, RestoreService::class.java)
                .putExtra(EXTRA_OWNER, request.owner)
                .putExtra(EXTRA_REPO, request.repo)
                .putExtra(EXTRA_RELEASE_ID, request.releaseId)
                .putExtra(EXTRA_RELEASE_NAME, request.releaseName)
                .putExtra(EXTRA_TARGET, request.target.toString())
            ContextCompat.startForegroundService(context, intent)
        }

        /** Continues a journalled restore without asking for the destination again. */
        fun resume(context: Context, releaseId: Long) {
            val intent = Intent(context, RestoreService::class.java)
                .setAction(ACTION_RESUME)
                .putExtra(EXTRA_RELEASE_ID, releaseId)
            ContextCompat.startForegroundService(context, intent)
        }

        fun cancel(context: Context) {
            val intent = Intent(context, RestoreService::class.java).setAction(ACTION_CANCEL)
            runCatching { context.startService(intent) }
        }
    }
}
