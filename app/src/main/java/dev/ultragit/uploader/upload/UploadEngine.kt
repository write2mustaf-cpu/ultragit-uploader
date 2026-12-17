package dev.ultragit.uploader.upload

import android.content.Context
import android.os.PowerManager
import android.net.Uri
import dev.ultragit.uploader.R
import dev.ultragit.uploader.core.ArchiveExtractor
import dev.ultragit.uploader.core.ArchiveTooLargeException
import dev.ultragit.uploader.core.ArchiveLimits
import dev.ultragit.uploader.core.Base64Codec
import dev.ultragit.uploader.core.RemotePath
import dev.ultragit.uploader.core.ChunkPlanner
import dev.ultragit.uploader.core.Destination
import dev.ultragit.uploader.core.FileHasher
import dev.ultragit.uploader.core.Formatting
import dev.ultragit.uploader.core.GitHubLimits
import dev.ultragit.uploader.core.Hashing
import dev.ultragit.uploader.core.LocalizedException
import dev.ultragit.uploader.core.NetworkGate
import dev.ultragit.uploader.core.PartSpec
import dev.ultragit.uploader.core.PartStatus
import dev.ultragit.uploader.core.RandomAccessSource
import dev.ultragit.uploader.core.RetryPolicy
import dev.ultragit.uploader.core.RetryExhaustedException
import dev.ultragit.uploader.core.SourceFile
import dev.ultragit.uploader.core.SpeedLimiter
import dev.ultragit.uploader.core.SpeedMeter
import dev.ultragit.uploader.core.StrategyReason
import dev.ultragit.uploader.core.StrategySelector
import dev.ultragit.uploader.core.TaskStatus
import dev.ultragit.uploader.core.ThrottleException
import dev.ultragit.uploader.core.UploadManifest
import dev.ultragit.uploader.core.UploadStrategy
import dev.ultragit.uploader.core.retrying
import dev.ultragit.uploader.net.ErrorReport
import dev.ultragit.uploader.ui.messageText
import dev.ultragit.uploader.data.AppSettings
import dev.ultragit.uploader.data.SettingsStore
import dev.ultragit.uploader.data.SourceResolver
import dev.ultragit.uploader.data.TrackedSource
import dev.ultragit.uploader.data.db.PartEntity
import dev.ultragit.uploader.data.db.UploadDao
import dev.ultragit.uploader.data.db.UploadTaskEntity
import dev.ultragit.uploader.net.GhAsset
import dev.ultragit.uploader.net.GhRelease
import dev.ultragit.uploader.net.GhTreeEntry
import dev.ultragit.uploader.net.GitHubApi
import dev.ultragit.uploader.net.GitHubException
import dev.ultragit.uploader.util.AppLogger
import dev.ultragit.uploader.util.UploadWatchdog
import dev.ultragit.uploader.util.NetworkMonitor
import dev.ultragit.uploader.util.awaitOnline
import dev.ultragit.uploader.util.awaitUnmetered
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import kotlin.coroutines.coroutineContext
import java.io.FileInputStream
import java.io.IOException
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class TaskProgress(
    val taskId: String,
    val phase: String,
    val uploadedBytes: Long,
    val totalBytes: Long,
    val completedParts: Int,
    val totalParts: Int,
    val currentPart: Int,
    val currentPartBytes: Long,
    val currentPartSize: Long,
    val speedBps: Double,
    val message: String? = null
)

enum class StopKind { PAUSE, CANCEL }

/**
 * The upload engine. It owns the queue, the per-part state machine, retries, resumption and
 * verification. Parts are streamed straight from the source into the socket, so a 50 GB file never
 * needs 50 GB of free space or RAM.
 */
class UploadEngine(
    private val context: Context,
    private val dao: UploadDao,
    private val settings: SettingsStore,
    private val sourceResolver: SourceResolver,
    private val apiFactory: () -> GitHubApi,
    private val logger: AppLogger,
    private val notifier: UploadNotifier,
    private val limiter: SpeedLimiter,
    private val versionName: String,
    /** Returns true once the network is usable again; a seam so the wait can be tested. */
    private val awaitNetwork: suspend (Long) -> Boolean = { awaitOnline(context, it) }
) {
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, t ->
            logger.error("engine", "Unhandled upload failure", t)
        }
    )
    private val jobs = ConcurrentHashMap<String, kotlinx.coroutines.Job>()
    private val stopKinds = ConcurrentHashMap<String, StopKind>()
    private val meters = ConcurrentHashMap<String, SpeedMeter>()
    private val liveParts = ConcurrentHashMap<String, Long>()
    private val lastEmit = ConcurrentHashMap<String, Long>()
    private val lastDbWrite = ConcurrentHashMap<String, Long>()
    private val lastNotif = ConcurrentHashMap<String, Long>()

    private val _progress = MutableStateFlow<Map<String, TaskProgress>>(emptyMap())
    val progress: StateFlow<Map<String, TaskProgress>> = _progress.asStateFlow()

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    @Volatile
    private var loop: kotlinx.coroutines.Job? = null

    private fun now() = System.currentTimeMillis()

    // ------------------------------------------------------------------ queue control

    suspend fun enqueue(
        files: List<SourceFile>,
        destination: Destination,
        requested: UploadStrategy,
        manualPartSize: Long?,
        commitMessage: String?
    ): Int = withContext(Dispatchers.IO) {
        val cfg = settings.current
        var created = 0
        for (file in files) {
            val planned = TaskFactory.create(
                file = file,
                destination = destination,
                requested = requested,
                manualPartSize = manualPartSize,
                preferLfs = cfg.preferLfs,
                commitMessage = commitMessage,
                now = now(),
                unpackArchives = cfg.unpackArchives
            )
            dao.upsert(planned.task)
            if (planned.parts.isNotEmpty()) dao.upsertParts(planned.parts)
            created++
            logger.info(
                "enqueue",
                "Queued ${file.displayName} (${Formatting.bytes(file.size)}) → ${destination.fullName} via ${planned.task.strategy}"
            )
        }
        if (created > 0) {
            kick()
            UploadWorker.schedule(context)
        }
        created
    }

    /** Stops the queue loop and every running transfer. The app never calls this; tests do. */
    fun close() {
        scope.cancel()
    }

    fun kick() {
        if (loop?.isActive == true) return
        synchronized(this) {
            if (loop?.isActive == true) return
            loop = scope.launch { drain() }
        }
    }

    suspend fun awaitIdle() {
        kick()
        while (true) {
            val active = jobs.values.count { it.isActive }
            val queued = dao.nextQueued()
            // A task is claimed (status set, job not yet registered) in the gap between the two
            // checks, so the stored rows decide when the queue is really quiet.
            val busy = dao.observeTasks().first().any {
                val status = runCatching { TaskStatus.valueOf(it.status) }.getOrNull()
                status != null && !status.isTerminal && status != TaskStatus.PAUSED
            }
            if (active == 0 && queued == null && !busy) break
            delay(400)
        }
    }

    fun pause(taskId: String) {
        scope.launch {
            val job = jobs[taskId]
            if (job != null && job.isActive) {
                stopKinds[taskId] = StopKind.PAUSE
                job.cancel()
            } else {
                val task = dao.task(taskId) ?: return@launch
                if (task.status == TaskStatus.QUEUED.name) {
                    dao.update(task.copy(status = TaskStatus.PAUSED.name, updatedAt = now()))
                }
            }
        }
    }

    fun cancel(taskId: String) {
        scope.launch {
            val job = jobs[taskId]
            if (job != null && job.isActive) {
                stopKinds[taskId] = StopKind.CANCEL
                job.cancel()
            } else {
                val task = dao.task(taskId) ?: return@launch
                if (!task.status.let { it == TaskStatus.COMPLETED.name }) {
                    dao.update(task.copy(status = TaskStatus.CANCELED.name, speedBps = 0, updatedAt = now()))
                }
            }
        }
    }

    fun resume(taskId: String) {
        scope.launch {
            val task = dao.task(taskId) ?: return@launch
            if (task.status == TaskStatus.PAUSED.name || task.status == TaskStatus.FAILED.name ||
                task.status == TaskStatus.CANCELED.name
            ) {
                dao.update(task.copy(status = TaskStatus.QUEUED.name, error = null, speedBps = 0, updatedAt = now()))
                kick()
                UploadWorker.schedule(context)
            }
        }
    }

    suspend fun remove(taskId: String) {
        jobs[taskId]?.cancel()
        dao.deleteParts(taskId)
        dao.deleteTask(taskId)
        _progress.update { it - taskId }
    }

    /** Re-queues tasks that were mid-flight when the process died. */
    suspend fun recoverInterrupted() {
        // Only rows that no live job owns: this runs both at app start and from the worker, and
        // re-queueing a task that is genuinely uploading would start a second copy of it.
        val interrupted = dao.interrupted().filter { task ->
            jobs[task.id]?.isActive != true && now() - task.updatedAt > ORPHAN_GRACE_MS
        }
        for (task in interrupted) {
            dao.update(task.copy(status = TaskStatus.QUEUED.name, speedBps = 0, updatedAt = now()))
            logger.info("recover", "Re-queued ${task.fileName} after interruption")
        }
        if (interrupted.isNotEmpty()) {
            kick()
            UploadWorker.schedule(context)
        }
    }

    // ------------------------------------------------------------------ loop

    private suspend fun drain() {
        _running.value = true
        val wakeLock = acquireWakeLock()
        try {
            while (true) {
                val next = dao.nextQueued() ?: break
                val cfg = settings.current
                if (cfg.wifiOnly && !NetworkMonitor.isUnmetered(context)) {
                    dao.update(
                        next.copy(
                            status = TaskStatus.PAUSED.name,
                            error = ERROR_WAITING_NETWORK,
                            updatedAt = now()
                        )
                    )
                    logger.warn("queue", "Paused ${next.fileName}: waiting for an unmetered network")
                    // Resume by itself once Wi-Fi is back instead of leaving the queue stuck.
                    scope.launch {
                        awaitUnmetered(context)
                        kick()
                    }
                    break
                }
                runOne(next.id)
            }
        } catch (c: CancellationException) {
            // The queue loop itself was cancelled; individual tasks keep their own state.
        } catch (t: Throwable) {
            logger.error("queue", "Queue loop failed", t)
        } finally {
            _running.value = false
            if (jobs.isEmpty()) notifier.clearProgress()
            runCatching { wakeLock?.release() }
        }
    }

    /** Keeps the CPU awake between parts; the transfer itself must not die with the screen. */
    private fun acquireWakeLock(): PowerManager.WakeLock? = runCatching {
        val manager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        manager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ultragit:upload").apply {
            setReferenceCounted(false)
            acquire(12 * 60 * 60 * 1000L)
        }
    }.getOrNull()

    private suspend fun runOne(taskId: String) {
        val job = scope.launch { executeTask(taskId) }
        jobs[taskId] = job
        job.join()
        jobs.remove(taskId)
    }

    // ------------------------------------------------------------------ task execution

    /**
     * Runs the task and, when the connection drops, waits for it instead of failing: a phone that
     * loses Wi-Fi for a minute must not cost a multi-gigabyte upload. Every step is resumable, so the
     * task simply runs again once the network is back, within the budget from settings.
     */
    private suspend fun executeTask(taskId: String) {
        val cfg = settings.current
        val budget = cfg.networkWaitMinutes * 60_000L
        val deadline = now() + budget
        while (true) {
            val error = executeOnce(taskId) ?: return
            if (budget <= 0 || !NetworkGate.isConnectivityError(error) || now() >= deadline) {
                fail(taskId, error)
                return
            }
            val waiting = dao.task(taskId) ?: return
            if (waiting.status == TaskStatus.COMPLETED.name || waiting.status == TaskStatus.CANCELED.name) return
            logger.warn("net", "${waiting.fileName}: connection lost, waiting for the network")
            dao.update(waiting.copy(status = TaskStatus.QUEUED.name, error = ERROR_WAITING_CONNECTION, speedBps = 0, updatedAt = now()))
            val back = awaitNetwork((deadline - now()).coerceIn(1_000L, 60_000L))
            val resumed = dao.task(taskId) ?: return
            if (!back && now() >= deadline) {
                fail(taskId, error)
                return
            }
            dao.update(resumed.copy(error = null, updatedAt = now()))
            if (back) logger.info("net", "${waiting.fileName}: network is back, resuming")
        }
    }

    /** One attempt at the whole task. Returns the failure instead of storing it, so the caller decides. */
    private suspend fun executeOnce(taskId: String): Throwable? {
        var task = dao.task(taskId) ?: return null
        val cfg = settings.current
        limiter.limitBytesPerSecond = cfg.speedLimitBytesPerSecond
        meters[taskId] = SpeedMeter()
        var source: RandomAccessSource? = null

        try {
            task = task.copy(status = TaskStatus.PREPARING.name, error = null, updatedAt = now())
            dao.update(task)
            UploadWatchdog.start(context, task.id, task.fileName, task.fileSize)
            report(task, TaskStatus.PREPARING.name, 0, 0, 0, 0, 0, force = true)

            val api = apiFactory()
            preflight(task, api)
            if (strategyOf(task).needsBranch) ensureBranch(task, api)

            val stagingJob = coroutineContext[Job]
            val opened = sourceResolver.openSource(
                Uri.parse(task.sourceUri),
                task.fileSize,
                onProgress = { copied, total ->
                    report(task, TaskStatus.PREPARING.name, 0, 0, 0, copied, total)
                },
                isCancelled = { stagingJob?.isActive == false }
            )
            source = opened
            if (opened is TrackedSource) opened.deleteOnClose = cfg.deleteChunks
            if (opened.size <= 0L) throw LocalizedException(context.getString(R.string.err_empty_file))

            if (opened.size != task.fileSize && opened.size > 0) {
                task = replan(task, opened.size, cfg)
            }

            if (task.fileSha256 == null) {
                task = task.copy(status = TaskStatus.HASHING.name, updatedAt = now())
                dao.update(task)
                val specs = dao.parts(taskId).map { PartSpec(it.idx, it.name, it.offset, it.size, it.sha256) }
                val hash = FileHasher.hashParts(opened, specs) { hashed, total ->
                    report(task, TaskStatus.HASHING.name, 0, hashed, 0, hashed, total)
                }
                val stored = dao.parts(taskId)
                dao.upsertParts(
                    stored.mapIndexed { index, part ->
                        part.copy(sha256 = hash.parts.getOrNull(index)?.sha256 ?: part.sha256)
                    }
                )
                val manifest = UploadManifest.build(
                    originalName = task.fileName,
                    hash = hash,
                    strategy = strategyOf(task),
                    destination = Destination(task.owner, task.repo, task.branch, task.releaseTag, task.remotePath),
                    toolVersion = versionName
                )
                task = task.copy(
                    fileSha256 = hash.fileSha256,
                    gitBlobSha1 = hash.gitBlobSha1,
                    manifestJson = UploadManifest.encode(manifest),
                    updatedAt = now()
                )
                dao.update(task)
                logger.info("hash", "${task.fileName}: ${hash.fileSha256}")
            }

            task = task.copy(status = TaskStatus.UPLOADING.name, updatedAt = now())
            dao.update(task)
            report(task, TaskStatus.UPLOADING.name, task.completedParts, 0, 0, 0, 0, force = true)

            when (strategyOf(task)) {
                UploadStrategy.RELEASE_ASSET, UploadStrategy.CHUNKED_RELEASE -> uploadRelease(task, api, opened, cfg)
                UploadStrategy.REPO_COMMIT -> uploadRepo(task, api, opened, cfg)
                UploadStrategy.REPO_TREE -> try {
                    uploadRepoTree(task, api, opened, cfg)
                } catch (e: ArchiveTooLargeException) {
                    // Nothing was committed, so the archive can still land as one exact blob.
                    logger.warn("unpack", "${task.fileName}: ${e.message}; storing the archive as one file")
                    val folder = treeFolder(task)
                    val single = (dao.task(task.id) ?: task).copy(
                        strategy = UploadStrategy.REPO_COMMIT.name,
                        remotePath = "$folder/${task.fileName}"
                    )
                    dao.update(single)
                    uploadRepo(single, api, opened, cfg)
                }
                UploadStrategy.LFS -> uploadLfs(task, api, opened, cfg)
                UploadStrategy.AUTO -> throw IllegalStateException("AUTO strategy reached the engine")
            }

            if (cfg.verifyAfterUpload) {
                var latest = dao.task(taskId) ?: task
                latest = latest.copy(status = TaskStatus.VERIFYING.name, updatedAt = now())
                dao.update(latest)
                report(latest, TaskStatus.VERIFYING.name, latest.totalParts, latest.fileSize, latest.totalParts, 0, 0, force = true)
                verify(latest, api)
            }

            complete(taskId)
        } catch (c: CancellationException) {
            val kind = stopKinds.remove(taskId)
            withContext(NonCancellable) {
                val latest = dao.task(taskId)
                if (latest != null && latest.status != TaskStatus.COMPLETED.name && latest.status != TaskStatus.FAILED.name) {
                    if (kind == StopKind.CANCEL) {
                        dao.update(latest.copy(status = TaskStatus.CANCELED.name, speedBps = 0, updatedAt = now()))
                        logger.info("upload", "Canceled ${latest.fileName}")
                    } else {
                        dao.update(latest.copy(status = TaskStatus.PAUSED.name, speedBps = 0, updatedAt = now(), error = null))
                        logger.info("upload", "Paused ${latest.fileName}")
                    }
                }
            }
        } catch (t: Throwable) {
            return t
        } finally {
            UploadWatchdog.stop(context)
            runCatching { source?.close() }
            _progress.update { it - taskId }
            meters.remove(taskId)
            lastEmit.remove(taskId)
            lastDbWrite.remove(taskId)
            lastNotif.remove(taskId)
            liveParts.keys.removeAll { it.startsWith("$taskId:") }
        }
        return null
    }

    /**
     * Fails before a single byte is staged or hashed when the destination cannot accept it: a wrong
     * repository name or a read-only token would otherwise surface after a long transfer.
     */
    private suspend fun preflight(task: UploadTaskEntity, api: GitHubApi) {
        val target = "${task.owner}/${task.repo}"
        val repo = try {
            api.getRepo(task.owner, task.repo)
        } catch (e: GitHubException) {
            if (e.isNotFound) throw LocalizedException(context.getString(R.string.err_repo_not_found, target), e)
            throw e
        }
        val canPush = repo.permissions?.push
        if (canPush == false) throw LocalizedException(context.getString(R.string.err_no_push_access, target))
        val strategy = strategyOf(task)
        if (strategy.isReleaseFamily || strategy == UploadStrategy.LFS) {
            ensureFirstCommit(task, api, repo.defaultBranch)
        }
    }

    /**
     * GitHub refuses to tag or release in a repository without commits. A README commit on the
     * default branch costs one request and turns "Repository is empty" into a working upload.
     */
    private suspend fun ensureFirstCommit(task: UploadTaskEntity, api: GitHubApi, defaultBranch: String) {
        val owner = task.owner
        val repo = task.repo
        if (api.getRef(owner, repo, task.branch) != null) return
        if (api.getRef(owner, repo, defaultBranch) != null) return
        val body = Base64Codec.encode(
            "# ${task.repo}\n\nFirst commit created by Ultra Git Uploader so this repository can receive uploads.\n"
                .toByteArray()
        )
        api.putFile(
            owner = owner,
            repo = repo,
            path = "README.md",
            contentBase64 = body,
            message = "Initial commit via Ultra Git Uploader",
            branch = null
        )
        logger.info("repo", "Created the first commit in $owner/$repo so releases and LFS work")
    }

    private suspend fun replan(task: UploadTaskEntity, size: Long, cfg: AppSettings): UploadTaskEntity {
        val plan = StrategySelector.select(
            size = size,
            requested = strategyOf(task),
            preferLfs = cfg.preferLfs,
            releaseRequested = !task.releaseTag.isNullOrBlank(),
            manualPartSize = task.partSize.takeIf { it > 0 && it < GitHubLimits.SAFE_PART_LIMIT },
            fileName = task.fileName,
            unpackArchives = cfg.unpackArchives
        )
        val named = StrategySelector.withNames(plan, task.fileName)
        dao.deleteParts(task.id)
        dao.upsertParts(
            named.parts.map {
                PartEntity(
                    taskId = task.id,
                    idx = it.index,
                    name = it.name,
                    offset = it.offset,
                    size = it.size,
                    sha256 = null,
                    status = PartStatus.PENDING.name
                )
            }
        )
        val updated = task.copy(
            fileSize = size,
            partSize = plan.chunkSize,
            totalParts = named.parts.size,
            strategy = plan.strategy.name,
            strategyReason = plan.reason.name,
            completedParts = 0,
            uploadedBytes = 0,
            fileSha256 = null,
            gitBlobSha1 = null,
            updatedAt = now()
        )
        dao.update(updated)
        logger.warn("plan", "${task.fileName} size changed to ${Formatting.bytes(size)}; re-planned into ${named.parts.size} part(s)")
        return updated
    }

    private suspend fun fail(taskId: String, t: Throwable) {
        withContext(NonCancellable) {
            val latest = dao.task(taskId) ?: return@withContext
            val message = ErrorReport.from(t).encode()
            dao.update(latest.copy(status = TaskStatus.FAILED.name, error = message, speedBps = 0, updatedAt = now()))
            logger.error("upload", "Failed ${latest.fileName}: $message", t)
            notifier.failed(latest.fileName, messageText(context, message))
            report(
                latest.copy(status = TaskStatus.FAILED.name), TaskStatus.FAILED.name,
                latest.completedParts, latest.uploadedBytes, 0, 0, 0, message = message, force = true
            )
            _progress.update { it - taskId }
        }
    }

    private suspend fun complete(taskId: String) {
        val latest = dao.task(taskId) ?: return
        val done = latest.copy(
            status = TaskStatus.COMPLETED.name,
            uploadedBytes = latest.fileSize,
            completedParts = latest.totalParts,
            speedBps = 0,
            error = null,
            updatedAt = now()
        )
        dao.update(done)
        logger.info("upload", "Completed ${latest.fileName} → ${latest.owner}/${latest.repo}")
        notifier.completed(latest.fileName)
        report(done, TaskStatus.COMPLETED.name, done.totalParts, done.fileSize, done.totalParts, done.fileSize, done.fileSize, force = true)
        val prepared = File(context.cacheDir, "prepared")
        prepared.listFiles()?.forEach { if (it.lastModified() < now() - DAY_MILLIS) it.delete() }
    }

    // ------------------------------------------------------------------ transports

    private suspend fun uploadRelease(
        task: UploadTaskEntity,
        api: GitHubApi,
        source: RandomAccessSource,
        cfg: AppSettings
    ) {
        val release = ensureRelease(task, api)
        val current = dao.task(task.id) ?: task
        val parts = dao.parts(task.id)
        val existing = api.listAssets(current.owner, current.repo, release.id).associateBy { it.name }
        uploadParts(current, api, source, cfg, parts, release, existing)
        if (parts.size > 1) uploadManifest(current, api, release)
    }

    private suspend fun uploadParts(
        task: UploadTaskEntity,
        api: GitHubApi,
        source: RandomAccessSource,
        cfg: AppSettings,
        parts: List<PartEntity>,
        release: GhRelease,
        existing: Map<String, GhAsset>
    ) {
        val completedBytes = AtomicLong(parts.filter { it.status == PartStatus.VERIFIED.name || it.status == PartStatus.UPLOADED.name }.sumOf { it.size })
        val completedCount = AtomicInteger(parts.count { it.status == PartStatus.VERIFIED.name || it.status == PartStatus.UPLOADED.name })
        val errors = Collections.synchronizedList(mutableListOf<Throwable>())
        val policy = RetryPolicy(maxAttempts = cfg.maxRetries)
        val semaphore = Semaphore(cfg.parallelParts.coerceIn(1, 4))

        kotlinx.coroutines.coroutineScope {
            parts.forEach { part ->
                launch {
                    semaphore.withPermit {
                        try {
                            if (part.status == PartStatus.VERIFIED.name || part.status == PartStatus.UPLOADED.name) {
                                return@withPermit
                            }
                            val assetName = if (parts.size == 1) task.fileName else part.name
                            val remote = existing[assetName]
                            if (remote != null && remote.size == part.size && remote.state != "starter") {
                                val digest = remote.digest?.removePrefix("sha256:")
                                if (digest == null || part.sha256 == null || digest.equals(part.sha256, true)) {
                                    dao.markPart(task.id, part.idx, PartStatus.VERIFIED.name, remote.id, part.size)
                                    completedBytes.addAndGet(part.size)
                                    completedCount.incrementAndGet()
                                    report(
                                        task, TaskStatus.UPLOADING.name, completedCount.get(), completedBytes.get(),
                                        part.idx + 1, part.size, part.size, force = true
                                    )
                                    return@withPermit
                                }
                            }
                            if (remote != null) runCatching { api.deleteAsset(task.owner, task.repo, remote.id) }

                            retrying(policy) { attempt ->
                                dao.updatePartProgress(task.id, part.idx, 0, attempt - 1)
                                val asset = api.uploadReleaseAsset(
                                    owner = task.owner,
                                    repo = task.repo,
                                    releaseId = release.id,
                                    name = assetName,
                                    length = part.size,
                                    openStream = { source.openStream(part.offset, part.size) },
                                    label = part.name.takeIf { parts.size > 1 },
                                    onProgress = { sent ->
                                        liveParts["${task.id}:${part.idx}"] = sent
                                        report(
                                            task, TaskStatus.UPLOADING.name, completedCount.get(),
                                            completedBytes.get(), part.idx + 1, sent, part.size
                                        )
                                    }
                                )
                                val digest = asset.digest?.removePrefix("sha256:")
                                if (digest != null && part.sha256 != null && !digest.equals(part.sha256, true)) {
                                    runCatching { api.deleteAsset(task.owner, task.repo, asset.id) }
                                    throw IOException("Checksum mismatch for $assetName (server $digest, local ${part.sha256})")
                                }
                                dao.markPart(task.id, part.idx, PartStatus.VERIFIED.name, asset.id, part.size)
                                liveParts.remove("${task.id}:${part.idx}")
                                completedBytes.addAndGet(part.size)
                                completedCount.incrementAndGet()
                                report(
                                    task, TaskStatus.UPLOADING.name, completedCount.get(), completedBytes.get(),
                                    part.idx + 1, part.size, part.size, force = true
                                )
                            }
                        } catch (c: CancellationException) {
                            throw c
                        } catch (t: Throwable) {
                            errors += t
                            runCatching {
                                dao.failPart(task.id, part.idx, PartStatus.FAILED.name, t.message, part.attempts + 1)
                            }
                            logger.error("upload", "Part ${part.name} failed: ${t.message}", t)
                        }
                    }
                }
            }
        }
        if (errors.isNotEmpty()) throw errors.first()
    }

    private suspend fun uploadManifest(task: UploadTaskEntity, api: GitHubApi, release: GhRelease) {
        val json = task.manifestJson ?: return
        val bytes = json.toByteArray(Charsets.UTF_8)
        val name = UploadManifest.manifestAssetName(task.fileName)
        val digest = "sha256:" + Hashing.sha256(bytes)
        val existing = api.listAssets(task.owner, task.repo, release.id).firstOrNull { it.name == name }
        if (existing != null) {
            if (existing.size == bytes.size.toLong() && (existing.digest == null || existing.digest == digest)) return
            runCatching { api.deleteAsset(task.owner, task.repo, existing.id) }
        }
        val policy = RetryPolicy(maxAttempts = settings.current.maxRetries)
        retrying(policy) {
            api.uploadReleaseAsset(
                owner = task.owner,
                repo = task.repo,
                releaseId = release.id,
                name = name,
                length = bytes.size.toLong(),
                openStream = { ByteArrayInputStream(bytes) },
                label = "UltraGit manifest"
            )
        }
        logger.info("manifest", "Published $name for ${task.fileName}")
    }

    private suspend fun uploadRepo(
        task: UploadTaskEntity,
        api: GitHubApi,
        source: RandomAccessSource,
        cfg: AppSettings
    ) {
        val parts = dao.parts(task.id)
        val part = parts.firstOrNull() ?: throw IOException("No part planned")
        val path = RemotePath.file(task.remotePath, task.fileName)
        val branch = task.branch
        var blobSha = task.gitBlobSha1

        if (blobSha != null && api.blobExists(task.owner, task.repo, blobSha)) {
            dao.markPart(task.id, part.idx, PartStatus.VERIFIED.name, null, part.size)
            report(task, TaskStatus.UPLOADING.name, 1, part.size, 1, part.size, part.size, force = true)
        } else {
            val policy = RetryPolicy(maxAttempts = cfg.maxRetries)
            val blob = retrying(policy) {
                api.createBlob(
                    owner = task.owner,
                    repo = task.repo,
                    length = part.size,
                    openStream = { source.openStream(part.offset, part.size) },
                    onProgress = { sent ->
                        liveParts["${task.id}:${part.idx}"] = sent
                        report(task, TaskStatus.UPLOADING.name, 0, sent, 1, sent, part.size)
                    }
                )
            }
            val expectedSha = task.gitBlobSha1
            if (expectedSha != null && blob.sha != expectedSha) {
                // A blob that does not hash back to the local file would put corrupted bytes in the repo.
                throw IOException(
                    context.getString(R.string.err_blob_mismatch, blob.sha.take(12), expectedSha.take(12))
                )
            }
            blobSha = blob.sha
            dao.markPart(task.id, part.idx, PartStatus.VERIFIED.name, null, part.size)
            report(task, TaskStatus.UPLOADING.name, 1, part.size, 1, part.size, part.size, force = true)
        }
        val sha = blobSha ?: throw IOException("GitHub did not return a blob id")

        if (api.getFileSha(task.owner, task.repo, path, branch) == sha) {
            logger.info("commit", "$path already points at $sha on $branch")
            return
        }

        val message = task.commitMessage?.takeIf { it.isNotBlank() }
            ?: "Upload ${task.fileName} via Ultra Git Uploader"
        val entries = listOf(GhTreeEntry(path = path, mode = "100644", type = "blob", sha = sha))
        var attempt = 0
        while (true) {
            attempt++
            try {
                val ref = api.getRef(task.owner, task.repo, branch)
                if (ref == null) {
                    // A repository with no commits has no ref to build on, so the first commit is
                    // parentless and the branch is created from it.
                    val tree = api.createTree(task.owner, task.repo, null, entries)
                    val commit = api.createCommit(task.owner, task.repo, message, tree.sha, null)
                    api.createRef(task.owner, task.repo, branch, commit.sha)
                    logger.info("commit", "Started $branch in an empty repository with $path")
                } else {
                    val parent = api.getCommit(task.owner, task.repo, ref.target.sha)
                    val tree = api.createTree(task.owner, task.repo, parent.tree?.sha, entries)
                    val commit = api.createCommit(task.owner, task.repo, message, tree.sha, ref.target.sha)
                    api.updateRef(task.owner, task.repo, branch, commit.sha)
                    logger.info("commit", "Committed $path to $branch (${commit.sha.take(8)})")
                }
                break
            } catch (e: GitHubException) {
                if ((e.isConflict || e.isUnprocessable) && attempt < 3) {
                    delay(1200L * attempt)
                    continue
                }
                throw e
            }
        }
        dao.update((dao.task(task.id) ?: task).copy(gitBlobSha1 = sha))
    }

    /**
     * A branch typed in the UI may not exist yet. Creating it from the default branch is what the
     * user means by "upload to this branch", and it beats failing after the bytes are already sent.
     * A failure here is logged and ignored: the strategy itself reports a missing branch precisely.
     */
    private suspend fun ensureBranch(task: UploadTaskEntity, api: GitHubApi) {
        if (api.getRef(task.owner, task.repo, task.branch) != null) return
        try {
            val info = api.getRepo(task.owner, task.repo)
            val base = api.getRef(task.owner, task.repo, info.defaultBranch)?.target?.sha
                ?: api.getBranch(task.owner, task.repo, info.defaultBranch)?.commit?.sha
            if (base == null) {
                logger.warn("branch", context.getString(R.string.err_empty_repo, "${task.owner}/${task.repo}"))
                return
            }
            api.createRef(task.owner, task.repo, task.branch, base)
            logger.info("branch", "Created ${task.branch} from ${info.defaultBranch}")
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            logger.warn("branch", "Could not create ${task.branch}: ${t.message}")
        }
    }

    /**
     * Commits an unpacked ZIP: every entry becomes its own blob, all of them land in one tree and
     * one commit, so the repository never shows a half-extracted folder.
     */
    private suspend fun uploadRepoTree(
        task: UploadTaskEntity,
        api: GitHubApi,
        source: RandomAccessSource,
        cfg: AppSettings
    ) {
        val folder = treeFolder(task)
        val scratch = File(context.cacheDir, "unpack-${task.id}")
        scratch.deleteRecursively()
        try {
            val entries = withContext(Dispatchers.IO) {
                source.openStream(0, source.size).use { input ->
                    ArchiveExtractor.extract(input, scratch) { count, bytes ->
                        liveParts["${task.id}:$count"] = bytes
                        report(
                            task, TaskStatus.UPLOADING.name, count, bytes, count, bytes, source.size,
                            message = "$count/${ArchiveLimits.MAX_ENTRIES} files"
                        )
                    }
                }
            }
            logger.info("unpack", "${task.fileName}: ${entries.size} files, ${Formatting.bytes(entries.sumOf { it.size })}")

            val treeEntries = mutableListOf<GhTreeEntry>()
            var sent = 0L
            for (entry in entries) {
                coroutineContext.ensureActive()
                val blob = api.createBlob(
                    owner = task.owner,
                    repo = task.repo,
                    length = entry.size,
                    openStream = { FileInputStream(entry.file) },
                    onProgress = { partSent ->
                        liveParts["${task.id}:${entry.path.hashCode()}"] = partSent
                        report(
                            task, TaskStatus.UPLOADING.name, treeEntries.size, sent + partSent,
                            treeEntries.size, partSent, entry.size,
                            message = entry.path
                        )
                    }
                )
                liveParts.keys.removeAll { it.startsWith("${task.id}:") && it != "${task.id}:${entry.path.hashCode()}" }
                treeEntries += GhTreeEntry(path = "$folder/${entry.path}", mode = "100644", type = "blob", sha = blob.sha)
                sent += entry.size
                report(
                    task, TaskStatus.UPLOADING.name, treeEntries.size, sent,
                    treeEntries.size, entry.size, entry.size,
                    message = entry.path, force = true
                )
            }

            val message = task.commitMessage?.takeIf { it.isNotBlank() }
                ?: "Add ${task.fileName} contents via Ultra Git Uploader"
            var attempt = 0
            while (true) {
                attempt++
                try {
                    val ref = api.getRef(task.owner, task.repo, task.branch)
                    val commitSha = if (ref == null) {
                        val tree = api.createTree(task.owner, task.repo, null, treeEntries)
                        val commit = api.createCommit(task.owner, task.repo, message, tree.sha, null)
                        api.createRef(task.owner, task.repo, task.branch, commit.sha)
                        logger.info("commit", "Started ${task.branch} in an empty repository with ${treeEntries.size} files")
                        commit.sha
                    } else {
                        val parent = api.getCommit(task.owner, task.repo, ref.target.sha)
                        val tree = api.createTree(task.owner, task.repo, parent.tree?.sha, treeEntries)
                        val commit = api.createCommit(task.owner, task.repo, message, tree.sha, ref.target.sha)
                        api.updateRef(task.owner, task.repo, task.branch, commit.sha)
                        logger.info("commit", "Committed ${treeEntries.size} files to $folder/ on ${task.branch} (${commit.sha.take(8)})")
                        commit.sha
                    }
                    dao.update((dao.task(task.id) ?: task).copy(gitBlobSha1 = commitSha))
                    break
                } catch (e: GitHubException) {
                    if ((e.isConflict || e.isUnprocessable) && attempt < 3) {
                        delay(1200L * attempt)
                        continue
                    }
                    throw e
                }
            }
        } finally {
            withContext(NonCancellable) { withContext(Dispatchers.IO) { scratch.deleteRecursively() } }
        }
    }

    /** Folder that receives the extracted entries: the requested path, else the archive name. */
    private fun treeFolder(task: UploadTaskEntity): String = RemotePath.folder(task.remotePath, task.fileName)

    private suspend fun uploadLfs(
        task: UploadTaskEntity,
        api: GitHubApi,
        source: RandomAccessSource,
        cfg: AppSettings
    ) {
        val part = dao.parts(task.id).firstOrNull() ?: throw IOException("No part planned")
        val oid = task.fileSha256 ?: throw IOException("Missing SHA-256 for LFS object")
        val batch = try {
            api.lfsBatch(task.owner, task.repo, oid, part.size)
        } catch (e: GitHubException) {
            if (e.isNotFound || e.isUnprocessable) {
                throw LocalizedException(context.getString(R.string.err_lfs_disabled, "${task.owner}/${task.repo}"), e)
            }
            throw e
        }
        val obj = batch.objects.firstOrNull() ?: throw IOException("LFS batch returned no object")
        obj.error?.let { throw IOException("LFS error ${it.code}: ${it.message}") }

        val upload = obj.actions["upload"]
        if (upload != null) {
            val policy = RetryPolicy(maxAttempts = cfg.maxRetries)
            retrying(policy) {
                api.uploadLfsObject(
                    href = upload.href,
                    headers = upload.header,
                    length = part.size,
                    openStream = { source.openStream(part.offset, part.size) },
                    onProgress = { sent ->
                        liveParts["${task.id}:${part.idx}"] = sent
                        report(task, TaskStatus.UPLOADING.name, 0, sent, 1, sent, part.size)
                    }
                )
            }
            logger.info("lfs", "Uploaded LFS object ${oid.take(12)}… (${Formatting.bytes(part.size)})")
        } else {
            logger.info("lfs", "LFS object ${oid.take(12)}… already present, skipping upload")
        }
        obj.actions["verify"]?.let { verify ->
            retrying(RetryPolicy(maxAttempts = cfg.maxRetries)) {
                api.verifyLfsObject(verify.href, verify.header, oid, part.size)
            }
        }
        dao.markPart(task.id, part.idx, PartStatus.VERIFIED.name, null, part.size)
        report(task, TaskStatus.UPLOADING.name, 1, part.size, 1, part.size, part.size, force = true)

        val path = RemotePath.file(task.remotePath, task.fileName)
        ensureGitAttributes(task, api, path)
        val pointer = "version https://git-lfs.github.com/spec/v1\noid sha256:$oid\nsize ${part.size}\n"
        val pointerSha = Hashing.gitBlobSha1(pointer.toByteArray(Charsets.UTF_8))
        val existingSha = api.getFileSha(task.owner, task.repo, path, task.branch)
        if (existingSha == pointerSha) {
            logger.info("lfs", "Pointer $path already up to date")
            return
        }
        val base64 = Base64Codec.encode(pointer.toByteArray(Charsets.UTF_8))
        val message = task.commitMessage?.takeIf { it.isNotBlank() }
            ?: "Add ${task.fileName} via Git LFS (Ultra Git Uploader)"
        api.putFile(task.owner, task.repo, path, base64, message, task.branch, existingSha)
    }

    /**
     * A pointer file is only useful if git knows the path is LFS-tracked, otherwise a clone gets the
     * 130-byte pointer text instead of the file. This keeps `.gitattributes` in step with the upload.
     */
    private suspend fun ensureGitAttributes(task: UploadTaskEntity, api: GitHubApi, path: String) {
        val fileName = path.substringAfterLast('/')
        val pattern = if (fileName.contains('.') && !fileName.startsWith('.')) {
            "*." + fileName.substringAfterLast('.')
        } else {
            path
        }
        try {
            val existing = api.getFileText(task.owner, task.repo, ".gitattributes", task.branch)
            val tracked = existing?.lineSequence()?.any {
                it.trim().startsWith(pattern) && it.contains("filter=lfs")
            } == true
            if (tracked) return
            val prefix = existing?.let { if (it.isEmpty() || it.endsWith("\n")) it else "$it\n" } ?: ""
            val updated = "$prefix$pattern filter=lfs diff=lfs merge=lfs -text\n"
            val base64 = Base64Codec.encode(updated.toByteArray(Charsets.UTF_8))
            api.putFile(
                owner = task.owner,
                repo = task.repo,
                path = ".gitattributes",
                contentBase64 = base64,
                message = "Track $pattern with Git LFS (Ultra Git Uploader)",
                branch = task.branch,
                existingSha = api.getFileSha(task.owner, task.repo, ".gitattributes", task.branch)
            )
            logger.info("lfs", "Added $pattern to .gitattributes")
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            logger.warn("lfs", "Could not update .gitattributes: ${t.message}")
        }
    }

    // ------------------------------------------------------------------ releases & verification

    private suspend fun ensureRelease(task: UploadTaskEntity, api: GitHubApi): GhRelease {
        task.releaseId?.let { id ->
            val existing = runCatching { api.listAssets(task.owner, task.repo, id) }.getOrNull()
            if (existing != null) {
                return GhRelease(id = id, tagName = task.releaseTag ?: "", assets = existing)
            }
        }
        val tag = task.releaseTag?.takeIf { it.isNotBlank() } ?: defaultTag()
        api.getReleaseByTag(task.owner, task.repo, tag)?.let { release ->
            dao.update((dao.task(task.id) ?: task).copy(releaseId = release.id, releaseTag = tag))
            return release
        }
        val release = api.createRelease(
            owner = task.owner,
            repo = task.repo,
            tag = tag,
            name = "Ultra Git Upload — ${task.fileName}",
            body = buildString {
                appendLine("Uploaded with Ultra Git Uploader.")
                appendLine()
                appendLine("- File: `${task.fileName}`")
                appendLine("- Size: ${task.fileSize} bytes")
                appendLine("- SHA-256: `${task.fileSha256}`")
                if (task.totalParts > 1) {
                    appendLine("- Parts: ${task.totalParts}")
                    appendLine()
                    appendLine("Download the `${UploadManifest.manifestAssetName(task.fileName)}` manifest to verify and reassemble the parts.")
                }
            },
            target = task.branch
        )
        dao.update((dao.task(task.id) ?: task).copy(releaseId = release.id, releaseTag = tag))
        logger.info("release", "Created release $tag in ${task.owner}/${task.repo}")
        return release
    }

    private suspend fun verify(task: UploadTaskEntity, api: GitHubApi) {
        when (strategyOf(task)) {
            UploadStrategy.RELEASE_ASSET, UploadStrategy.CHUNKED_RELEASE -> {
                val release = ensureRelease(task, api)
                val assets = api.listAssets(task.owner, task.repo, release.id).associateBy { it.name }
                val parts = dao.parts(task.id)
                for (part in parts) {
                    val name = if (parts.size == 1) task.fileName else part.name
                    val asset = assets[name] ?: throw IOException("Asset $name is missing on GitHub")
                    if (asset.size != part.size) {
                        throw IOException("Asset $name has ${asset.size} bytes, expected ${part.size}")
                    }
                    val digest = asset.digest?.removePrefix("sha256:")
                    if (digest != null && part.sha256 != null && !digest.equals(part.sha256, true)) {
                        throw IOException("Asset $name failed SHA-256 verification")
                    }
                }
                if (parts.size > 1) {
                    val manifestName = UploadManifest.manifestAssetName(task.fileName)
                    if (!assets.containsKey(manifestName)) throw IOException("Manifest $manifestName is missing")
                }
            }
            UploadStrategy.REPO_COMMIT -> {
                val path = RemotePath.file(task.remotePath, task.fileName)
                val remote = api.getFileSha(task.owner, task.repo, path, task.branch)
                if (remote != task.gitBlobSha1) {
                    throw LocalizedException(
                        context.getString(R.string.err_blob_unconfirmed, path, task.branch)
                    )
                }
            }
            UploadStrategy.REPO_TREE -> {
                // The commit is atomic, so the branch tip is the proof that every entry landed.
                val commitSha = task.gitBlobSha1 ?: throw IOException("Missing commit id")
                val head = api.getBranch(task.owner, task.repo, task.branch)
                if (head?.commit?.sha != commitSha) {
                    // A protection rule that rejects direct pushes leaves the old tip in place.
                    throw LocalizedException(context.getString(R.string.err_branch_tip, task.branch))
                }
            }
            UploadStrategy.LFS -> {
                val oid = task.fileSha256 ?: throw IOException("Missing SHA-256")
                val size = dao.parts(task.id).firstOrNull()?.size ?: task.fileSize
                val batch = api.lfsBatch(task.owner, task.repo, oid, size)
                val obj = batch.objects.firstOrNull()
                if (obj == null) throw IOException("LFS object $oid not found after upload")
                if (obj.actions.containsKey("upload")) throw IOException("LFS still requests an upload for $oid")
                val path = RemotePath.file(task.remotePath, task.fileName)
                if (api.getFileSha(task.owner, task.repo, path, task.branch) == null) {
                    throw IOException("LFS pointer $path is missing")
                }
            }
            UploadStrategy.AUTO -> Unit
        }
        dao.update((dao.task(task.id) ?: task).copy(verified = true, updatedAt = now()))
        logger.info("verify", "Verified ${task.fileName}")
    }

    // ------------------------------------------------------------------ progress

    private fun report(
        task: UploadTaskEntity,
        phase: String,
        completedParts: Int,
        uploaded: Long,
        currentPart: Int,
        currentBytes: Long,
        currentSize: Long,
        message: String? = null,
        force: Boolean = false
    ) {
        val timestamp = now()
        val last = lastEmit[task.id] ?: 0L
        if (!force && timestamp - last < 250L) return
        lastEmit[task.id] = timestamp

        val live = liveParts.entries.filter { it.key.startsWith("${task.id}:") }.sumOf { it.value }
        val total = task.fileSize.coerceAtLeast(1L)
        val effective = when (phase) {
            TaskStatus.HASHING.name -> currentBytes
            TaskStatus.PREPARING.name -> currentBytes
            else -> (uploaded + live).coerceIn(0L, total)
        }
        val meter = meters.getOrPut(task.id) { SpeedMeter() }
        meter.update(effective, timestamp)
        val speed = if (phase == TaskStatus.UPLOADING.name) meter.bytesPerSecond(timestamp) else 0.0

        _progress.update {
            it + (task.id to TaskProgress(
                taskId = task.id,
                phase = phase,
                uploadedBytes = effective,
                totalBytes = total,
                completedParts = completedParts,
                totalParts = task.totalParts,
                currentPart = currentPart,
                currentPartBytes = currentBytes,
                currentPartSize = currentSize,
                speedBps = speed,
                message = message
            ))
        }

        if (force || timestamp - (lastDbWrite[task.id] ?: 0L) > 1000L) {
            lastDbWrite[task.id] = timestamp
            scope.launch {
                runCatching { dao.updateProgress(task.id, effective, completedParts, speed.toLong(), timestamp) }
            }
        }

        if (force || timestamp - (lastNotif[task.id] ?: 0L) > 1500L) {
            lastNotif[task.id] = timestamp
            val percent = Formatting.percent(effective, total)
            runCatching {
                notifier.updateProgress(
                    context.getString(R.string.notif_title, task.fileName),
                    context.getString(R.string.notif_progress, percent, Formatting.speed(speed)),
                    percent,
                    phase == TaskStatus.PREPARING.name
                )
            }
        }
    }

    private fun strategyOf(task: UploadTaskEntity): UploadStrategy =
        runCatching { UploadStrategy.valueOf(task.strategy) }.getOrDefault(UploadStrategy.RELEASE_ASSET)

    private fun defaultTag(): String = TaskFactory.defaultTag()

    companion object {
        const val ERROR_WAITING_NETWORK = "WAITING_NETWORK"
        const val ERROR_WAITING_CONNECTION = "WAITING_CONNECTION"
        private const val DAY_MILLIS = 24 * 60 * 60 * 1000L

        /**
         * A row that moved this recently belongs to a job in this process that has not registered
         * itself yet, so recovery must leave it alone.
         */
        internal const val ORPHAN_GRACE_MS = 10_000L

        fun reasonKey(reason: String): StrategyReason =
            runCatching { StrategyReason.valueOf(reason) }.getOrDefault(StrategyReason.FITS_REPO_LIMIT)
    }
}
