package dev.ultragit.uploader.ui

import android.net.Uri
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.ultragit.uploader.AppContainer
import dev.ultragit.uploader.R
import dev.ultragit.uploader.core.ChunkPlanner
import dev.ultragit.uploader.core.Destination
import dev.ultragit.uploader.core.GitHubLimits
import dev.ultragit.uploader.core.Hashing
import dev.ultragit.uploader.core.SourceFile
import dev.ultragit.uploader.core.StrategySelector
import dev.ultragit.uploader.core.TaskStatus
import dev.ultragit.uploader.core.StrategyReason
import dev.ultragit.uploader.core.UploadStrategy
import dev.ultragit.uploader.data.AuthState
import dev.ultragit.uploader.data.AppSettings
import dev.ultragit.uploader.data.db.LogEntity
import dev.ultragit.uploader.data.db.PartEntity
import dev.ultragit.uploader.data.db.UploadTaskEntity
import dev.ultragit.uploader.net.Diagnosis
import dev.ultragit.uploader.net.DeviceCodeResponse
import dev.ultragit.uploader.net.ErrorReport
import dev.ultragit.uploader.net.GhAsset
import dev.ultragit.uploader.net.GhBranch
import dev.ultragit.uploader.core.LocalizedException
import dev.ultragit.uploader.net.GhContentEntry
import dev.ultragit.uploader.net.DeletePlan
import dev.ultragit.uploader.net.MovePlan
import dev.ultragit.uploader.ui.components.FolderDeletion
import dev.ultragit.uploader.ui.components.SelectionDeletion
import dev.ultragit.uploader.net.GhRateResource
import dev.ultragit.uploader.net.GhRelease
import dev.ultragit.uploader.net.GhRepo
import dev.ultragit.uploader.net.GitHubException
import dev.ultragit.uploader.upload.SelfTest
import dev.ultragit.uploader.upload.TaskProgress
import dev.ultragit.uploader.util.ShizukuBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

data class PlanPreview(
    val file: SourceFile,
    val strategy: UploadStrategy,
    val reason: String,
    val partCount: Int,
    val partSize: Long
)

data class RestoreState(
    val running: Boolean = false,
    val phase: String = "",
    val done: Long = 0,
    val total: Long = 0,
    val message: String? = null,
    val finished: Boolean = false
)

class AppViewModel(private val container: AppContainer) : ViewModel() {

    private val dao = container.database.uploadDao()
    private val logDao = container.database.logDao()
    private val engine = container.engine

    val auth: StateFlow<AuthState> = container.auth.state
    val settings: StateFlow<AppSettings> = container.settings.state
    val tasks: StateFlow<List<UploadTaskEntity>> =
        dao.observeTasks().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val progress: StateFlow<Map<String, TaskProgress>> = engine.progress
    val running: StateFlow<Boolean> = engine.running
    val logs: StateFlow<List<LogEntity>> =
        logDao.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val uploadedBytes: StateFlow<Long> =
        dao.observeUploadedBytes().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)
    val completedCount: StateFlow<Int> =
        dao.observeCompletedCount().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val failedCount: StateFlow<Int> =
        dao.observeFailedCount().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val remainingParts: StateFlow<Int> =
        dao.observeRemainingParts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    // ---------------------------------------------------------------- selection state

    val selectedFiles = MutableStateFlow<List<SourceFile>>(emptyList())
    val fileHashes = MutableStateFlow<Map<String, String>>(emptyMap())
    val hashingUris = MutableStateFlow<Set<String>>(emptySet())
    val selectedRepo = MutableStateFlow<GhRepo?>(null)
    val branches = MutableStateFlow<List<String>>(emptyList())
    val selectedBranch = MutableStateFlow("main")
    val releaseTag = MutableStateFlow("")
    val remotePath = MutableStateFlow("")
    val strategyChoice = MutableStateFlow(UploadStrategy.AUTO)
    /** Optional message for the commit a repository upload creates; blank lets the engine word it. */
    val commitMessage = MutableStateFlow("")
    val manualPartMiB = MutableStateFlow(0)
    val planPreviews = MutableStateFlow<List<PlanPreview>>(emptyList())
    val busy = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)

    private val selfTest = SelfTest({ container.api }, container.logger)
    val selfTestSteps = MutableStateFlow<List<SelfTest.Step>?>(null)
    val selfTestRunning = MutableStateFlow(false)
    val scanning = MutableStateFlow(false)

    // ---------------------------------------------------------------- remote state

    val repos = MutableStateFlow<List<GhRepo>>(emptyList())
    val loadingRepos = MutableStateFlow(false)
    val rateLimit = MutableStateFlow<GhRateResource?>(null)
    val remoteError = MutableStateFlow<String?>(null)

    val detailRepo = MutableStateFlow<GhRepo?>(null)
    val detailBranches = MutableStateFlow<List<GhBranch>>(emptyList())
    val detailReleases = MutableStateFlow<List<GhRelease>>(emptyList())
    val detailAssets = MutableStateFlow<Map<Long, List<GhAsset>>>(emptyMap())
    val detailBusy = MutableStateFlow(false)
    val detailError = MutableStateFlow<String?>(null)
    val detailMessage = MutableStateFlow<String?>(null)

    // Repository file browser: its own state so a slow directory does not block the release list.
    val filesRepo = MutableStateFlow<GhRepo?>(null)
    val filesBranch = MutableStateFlow("")
    val filesPath = MutableStateFlow("")
    val filesEntries = MutableStateFlow<List<GhContentEntry>>(emptyList())
    val filesBranches = MutableStateFlow<List<String>>(emptyList())
    val filesBusy = MutableStateFlow(false)
    val filesError = MutableStateFlow<String?>(null)
    /** A folder waiting for the user's confirmation, with the number of files it will remove. */
    val folderDeletion = MutableStateFlow<FolderDeletion?>(null)
    val selectionDeletion = MutableStateFlow<SelectionDeletion?>(null)

    val restoreState = MutableStateFlow(RestoreState())
    val verifyingReleaseId = MutableStateFlow<Long?>(null)
    val verifiedReleaseId = MutableStateFlow<Long?>(null)

    // ---------------------------------------------------------------- shizuku

    val shizukuAvailable = MutableStateFlow(false)
    val shizukuGranted = MutableStateFlow(false)

    val speedSamples = MutableStateFlow<List<Float>>(emptyList())

    init {
        safeLaunch {
            engine.progress.collect { map ->
                val totalSpeed = map.values
                    .filter { it.phase == TaskStatus.UPLOADING.name }
                    .sumOf { it.speedBps }
                speedSamples.value = (speedSamples.value + totalSpeed.toFloat()).takeLast(60)
            }
        }
        safeLaunch {
            auth.collect { state -> if (state.isConnected && repos.value.isEmpty()) refreshRepos() }
        }
        safeLaunch {
            dev.ultragit.uploader.upload.RestoreService.status.collect { status ->
                restoreState.value = RestoreState(
                    running = status.running,
                    phase = status.phase,
                    done = status.done,
                    total = status.total,
                    message = status.message,
                    finished = status.finished
                )
                when {
                    status.finished -> detailMessage.value = "RESTORED"
                    status.error != null -> detailError.value = status.error
                }
                if (status.resumable || status.finished) refreshResumable()
            }
        }
        refreshShizuku()
    }

    // ---------------------------------------------------------------- helpers

    private fun friendly(t: Throwable): String = ErrorReport.from(t).encode()

    fun consumeMessage() {
        message.value = null
    }

    fun consumeRemoteError() {
        remoteError.value = null
    }

    fun consumeDetailMessage() {
        detailMessage.value = null
    }

    fun consumeDetailError() {
        detailError.value = null
    }

    // ---------------------------------------------------------------- auth

    fun refreshAuth() {
        safeLaunch { container.auth.refresh() }
    }

    fun signInWithToken(token: String) {
        safeLaunch {
            busy.value = true
            runCatching { container.auth.signInWithToken(token) }
                .onSuccess {
                    message.value = signedInEvent()
                    refreshRepos()
                }
                .onFailure { message.value = friendly(it) }
            busy.value = false
        }
    }

    fun signInWithDeviceFlow(clientId: String, onCode: (DeviceCodeResponse) -> Unit) {
        safeLaunch {
            busy.value = true
            runCatching {
                container.auth.signInWithDeviceFlow(clientId) { code -> onCode(code) }
            }.onSuccess {
                message.value = signedInEvent()
                refreshRepos()
            }.onFailure { message.value = friendly(it) }
            busy.value = false
        }
    }

    /** `SIGNED_IN:<login>` so the toast can name the account instead of printing a format placeholder. */
    private fun signedInEvent(): String =
        "SIGNED_IN:" + (container.auth.state.value.login ?: "")

    fun signOut() {
        container.auth.signOut()
        repos.value = emptyList()
        selectedRepo.value = null
    }

    // ---------------------------------------------------------------- files

    /**
     * Every UI action funnels through here: an unexpected throwable becomes a logged error and a
     * snackbar instead of an uncaught main-thread exception that closes the app.
     */
    private fun safeLaunch(block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit) =
        viewModelScope.launch {
            try {
                block()
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (t: Throwable) {
                runCatching { container.logger.error("ui", "Action failed: ${t.message}", t) }
                runCatching { message.value = friendly(t) }
            }
        }

    fun addFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        safeLaunch {
            val added = withContext(Dispatchers.IO) {
                // A missing size is not a reason to drop the pick: the provider may only reveal it
                // when the file is opened, so such files are planned during preparation.
                uris.mapNotNull { container.sourceResolver.metadata(it) }
            }
            selectedFiles.value = (selectedFiles.value + added).distinctBy { it.uri }
            recomputePlans()
        }
    }

    /**
     * A file another app shared into UltraGit. Its read grant may be shorter-lived than the upload,
     * so [dev.ultragit.uploader.data.SourceResolver.adopt] stages a copy when it has to.
     */
    fun adoptShared(uris: List<Uri>) {
        if (uris.isEmpty()) return
        safeLaunch {
            val adopted = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri -> runCatching { container.sourceResolver.adopt(uri) }.getOrNull() }
            }
            if (adopted.isEmpty()) {
                message.value = "SHARE_FAILED"
                return@safeLaunch
            }
            selectedFiles.value = (selectedFiles.value + adopted).distinctBy { it.uri }
            message.value = "SHARED_ADDED:${adopted.size}"
            recomputePlans()
        }
    }

    fun addFolder(treeUri: Uri) {
        safeLaunch {
            scanning.value = true
            val files = withContext(Dispatchers.IO) { container.sourceResolver.listTree(treeUri) }
            selectedFiles.value = (selectedFiles.value + files).distinctBy { it.uri }
            scanning.value = false
            message.value = if (files.isEmpty()) "EMPTY_FOLDER" else "FILES_FOUND:${files.size}"
            recomputePlans()
        }
    }

    fun removeFile(uri: String) {
        selectedFiles.value = selectedFiles.value.filterNot { it.uri == uri }
        recomputePlans()
    }

    fun clearFiles() {
        selectedFiles.value = emptyList()
        planPreviews.value = emptyList()
    }

    fun hashFile(file: SourceFile) {
        if (hashingUris.value.contains(file.uri)) return
        hashingUris.value = hashingUris.value + file.uri
        safeLaunch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    container.sourceResolver.openSource(Uri.parse(file.uri), file.size).use { source ->
                        Hashing.sha256(source.openStream(0, source.size))
                    }
                }
            }
            result.onSuccess { sha -> fileHashes.value = fileHashes.value + (file.uri to sha) }
                .onFailure { message.value = friendly(it) }
            hashingUris.value = hashingUris.value - file.uri
        }
    }

    fun recomputePlans() {
        val cfg = settings.value
        val files = selectedFiles.value
        planPreviews.value = files.map { file ->
            val requested = strategyChoice.value
            if (file.size <= 0L) {
                PlanPreview(
                    file = file,
                    strategy = requested.takeIf { it != UploadStrategy.AUTO } ?: UploadStrategy.AUTO,
                    reason = StrategyReason.SIZE_UNKNOWN.name,
                    partCount = 0,
                    partSize = 0
                )
            } else {
                val plan = StrategySelector.select(
                    size = file.size,
                    requested = requested,
                    preferLfs = cfg.preferLfs,
                    releaseRequested = releaseTag.value.isNotBlank(),
                    manualPartSize = manualPartMiB.value.takeIf { it > 0 }?.toLong()?.times(1024L * 1024L),
                    fileName = file.displayName,
                    unpackArchives = cfg.unpackArchives
                )
                PlanPreview(
                    file = file,
                    strategy = plan.strategy,
                    reason = plan.reason.name,
                    partCount = ChunkPlanner.partCount(file.size, plan.chunkSize),
                    partSize = plan.chunkSize
                )
            }
        }
    }

    fun setStrategy(strategy: UploadStrategy) {
        strategyChoice.value = strategy
        recomputePlans()
    }

    fun setManualPartMiB(value: Int) {
        manualPartMiB.value = value
        recomputePlans()
    }

    fun setReleaseTag(value: String) {
        releaseTag.value = value
        recomputePlans()
    }

    /**
     * Fills the upload form from an assistant advice. Only the fields it actually decided are
     * touched, so an advice about a release cannot wipe a repository path the user typed.
     */
    fun applyAdvice(strategy: UploadStrategy, partMiB: Int, releaseTag: String?, commitMessage: String) {
        strategyChoice.value = strategy
        manualPartMiB.value = partMiB.coerceAtLeast(0)
        if (!releaseTag.isNullOrBlank()) this.releaseTag.value = releaseTag
        if (commitMessage.isNotBlank()) this.commitMessage.value = commitMessage
        recomputePlans()
        message.value = "AI_APPLIED"
    }

    // ---------------------------------------------------------------- repositories

    fun refreshRepos() {
        if (!auth.value.isConnected) return
        safeLaunch {
            loadingRepos.value = true
            runCatching { container.api.listRepos() }
                .onSuccess {
                    repos.value = it
                    remoteError.value = null
                }
                .onFailure { remoteError.value = friendly(it) }
            runCatching { container.api.rateLimit() }.onSuccess { rateLimit.value = it }
            loadingRepos.value = false
        }
    }

    fun chooseRepo(repo: GhRepo) {
        selectedRepo.value = repo
        selectedBranch.value = repo.defaultBranch
        branches.value = emptyList()
        loadBranches(repo)
    }

    private fun loadBranches(repo: GhRepo) {
        safeLaunch {
            val owner = ownerOf(repo)
            runCatching { container.api.listBranches(owner, repo.name) }
                .onSuccess { list ->
                    branches.value = list.map { it.name }
                    if (list.none { it.name == selectedBranch.value }) {
                        selectedBranch.value = list.firstOrNull()?.name ?: repo.defaultBranch
                    }
                }
                .onFailure { remoteError.value = friendly(it) }
        }
    }

    fun createRepo(name: String, description: String, private: Boolean, onDone: (GhRepo) -> Unit = {}) {
        safeLaunch {
            busy.value = true
            runCatching { container.api.createRepo(name.trim(), description.trim().ifBlank { null }, private) }
                .onSuccess { repo ->
                    repos.value = listOf(repo) + repos.value
                    message.value = "REPO_CREATED"
                    onDone(repo)
                }
                .onFailure { message.value = friendly(it) }
            busy.value = false
        }
    }

    private fun ownerOf(repo: GhRepo): String =
        repo.owner?.login ?: repo.fullName.substringBefore('/')

    // ---------------------------------------------------------------- uploads

    fun startUpload() {
        val files = selectedFiles.value
        val repo = selectedRepo.value
        if (files.isEmpty()) {
            message.value = "NO_FILES"
            return
        }
        if (repo == null) {
            message.value = "NO_DESTINATION"
            return
        }
        if (!repo.canPush) {
            // The list already knows the answer; failing here beats hashing a large file first.
            message.value = Diagnosis(
                ErrorReport.LOCALIZED,
                container.context.getString(R.string.err_no_push_access, "${ownerOf(repo)}/${repo.name}")
            ).encode()
            return
        }
        if (container.auth.state.value.needsWriteScope) {
            // A token GitHub already described as read-only fails deep inside the transfer; say so
            // here, before a 5 GB file is hashed and the first part is refused.
            message.value = Diagnosis(
                ErrorReport.LOCALIZED,
                container.context.getString(R.string.err_token_cannot_write)
            ).encode()
            return
        }
        val destination = Destination(
            owner = ownerOf(repo),
            repo = repo.name,
            branch = selectedBranch.value.ifBlank { repo.defaultBranch },
            releaseTag = releaseTag.value.trim().ifBlank { null },
            path = remotePath.value.trim()
        )
        val partSize = manualPartMiB.value.takeIf { it > 0 }?.toLong()?.times(1024L * 1024L)
        safeLaunch {
            busy.value = true
            runCatching {
                engine.enqueue(
                    files,
                    destination,
                    strategyChoice.value,
                    partSize,
                    commitMessage.value.trim().ifBlank { null }
                )
            }.onSuccess { count ->
                message.value = "QUEUED:$count"
                clearFiles()
            }.onFailure { message.value = friendly(it) }
            busy.value = false
        }
    }

    /** Runs the real upload path against a temporary release and reports every step. */
    fun runSelfTest() {
        val repo = selectedRepo.value
        if (repo == null) {
            message.value = "NO_DESTINATION"
            return
        }
        if (selfTestRunning.value) return
        safeLaunch {
            selfTestRunning.value = true
            selfTestSteps.value = emptyList()
            runCatching { selfTest.run(ownerOf(repo), repo.name) }
                .onSuccess { selfTestSteps.value = it }
                .onFailure { selfTestSteps.value = listOf(SelfTest.Step("engine", false, it.message ?: "failed")) }
            selfTestRunning.value = false
        }
    }

    fun dismissSelfTest() {
        selfTestSteps.value = null
    }

    fun pause(taskId: String) = engine.pause(taskId)
    fun resume(taskId: String) = engine.resume(taskId)
    fun cancel(taskId: String) = engine.cancel(taskId)
    fun retry(taskId: String) = engine.resume(taskId)

    fun removeTask(taskId: String) {
        safeLaunch { engine.remove(taskId) }
    }

    fun partsOf(taskId: String): StateFlow<List<PartEntity>> =
        allParts.map { list -> list.filter { it.taskId == taskId } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(3_000), emptyList())

    val allParts: StateFlow<List<PartEntity>> =
        dao.observeAllParts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // ---------------------------------------------------------------- releases

    fun openRepoDetail(repo: GhRepo) {
        detailRepo.value = repo
        detailReleases.value = emptyList()
        detailAssets.value = emptyMap()
        detailError.value = null
        detailBusy.value = true
        safeLaunch {
            val owner = ownerOf(repo)
            runCatching { container.api.listBranches(owner, repo.name) }
                .onSuccess { detailBranches.value = it }
            runCatching { container.api.listReleases(owner, repo.name) }
                .onSuccess { releases ->
                    detailReleases.value = releases
                    releases.forEach { release ->
                        runCatching { container.api.listAssets(owner, repo.name, release.id) }
                            .onSuccess { assets ->
                                detailAssets.value = detailAssets.value + (release.id to assets)
                            }
                    }
                }
                .onFailure { detailError.value = friendly(it) }
            detailBusy.value = false
        }
    }

    fun refreshReleases(repo: GhRepo? = detailRepo.value) {
        val target = repo ?: return
        detailBusy.value = true
        safeLaunch {
            val owner = ownerOf(target)
            runCatching { container.api.listReleases(owner, target.name) }
                .onSuccess { releases ->
                    detailReleases.value = releases
                    val assets = mutableMapOf<Long, List<GhAsset>>()
                    releases.forEach { release ->
                        runCatching { container.api.listAssets(owner, target.name, release.id) }
                            .onSuccess { assets[release.id] = it }
                    }
                    detailAssets.value = assets
                    detailError.value = null
                }
                .onFailure { detailError.value = friendly(it) }
            detailBusy.value = false
        }
    }

    // ---------------------------------------------------------------- repository files

    fun openRepoFiles(repo: GhRepo? = detailRepo.value, branch: String? = null) {
        val target = repo ?: return
        filesRepo.value = target
        filesBranch.value = branch ?: target.defaultBranch
        filesPath.value = ""
        filesEntries.value = emptyList()
        filesError.value = null
        filesBranches.value = detailBranches.value.map { it.name }
        loadFiles()
        safeLaunch {
            runCatching { container.api.listBranches(ownerOf(target), target.name) }
                .onSuccess { branches -> filesBranches.value = branches.map { it.name } }
        }
    }

    fun closeRepoFiles() {
        filesRepo.value = null
        filesEntries.value = emptyList()
        filesError.value = null
    }

    /** Switching branch always starts at the root: a path from one branch rarely exists on another. */
    fun switchFilesBranch(branch: String) {
        if (branch == filesBranch.value || branch.isBlank()) return
        filesBranch.value = branch
        filesPath.value = ""
        filesEntries.value = emptyList()
        loadFiles()
    }

    fun browseTo(path: String) {
        filesPath.value = path
        loadFiles()
    }

    fun refreshFiles() = loadFiles()

    private fun loadFiles() {
        val repo = filesRepo.value ?: return
        val path = filesPath.value
        val branch = filesBranch.value
        filesBusy.value = true
        safeLaunch {
            runCatching { container.api.listContents(ownerOf(repo), repo.name, path, branch) }
                .onSuccess { entries ->
                    // Folders first, then by name: the order the web UI uses, and stable for keys.
                    filesEntries.value = entries.sortedWith(
                        compareByDescending<GhContentEntry> { it.isDirectory }
                            .thenBy { it.name.lowercase() }
                    )
                    filesError.value = null
                }
                .onFailure { filesError.value = friendly(it) }
            filesBusy.value = false
        }
    }

    /** Deletes one file and reloads the folder, so the row disappears only after GitHub accepted it. */
    fun deleteRepoFile(entry: GhContentEntry) {
        val repo = filesRepo.value ?: return
        val branch = filesBranch.value
        val message = container.context.getString(R.string.commit_delete_file, entry.path)
        filesBusy.value = true
        safeLaunch {
            runCatching { container.api.deleteFile(ownerOf(repo), repo.name, entry.path, entry.sha, message, branch) }
                .onSuccess {
                    detailMessage.value = "FILE_DELETED:${entry.name}"
                    filesEntries.value = filesEntries.value.filterNot { it.path == entry.path }
                    filesError.value = null
                }
                .onFailure { filesError.value = friendly(it) }
            filesBusy.value = false
        }
    }

    /**
     * Counts the folder's files before asking: the confirmation has to say how much will go, and the
     * count is only known after one tree request.
     */
    fun requestFolderDelete(entry: GhContentEntry) {
        val repo = filesRepo.value ?: return
        val branch = filesBranch.value
        filesBusy.value = true
        safeLaunch {
            runCatching {
                val tree = container.api.listTree(ownerOf(repo), repo.name, branch)
                if (tree.truncated) {
                    throw LocalizedException(container.context.getString(R.string.tree_truncated))
                }
                tree.tree.filter { it.type == "blob" && it.path.startsWith(entry.path + "/") }.map { it.path }
            }.onSuccess { paths ->
                if (paths.isEmpty()) {
                    // Git keeps no empty folders, so this only happens when the folder just vanished.
                    filesError.value = null
                    loadFiles()
                } else {
                    folderDeletion.value = FolderDeletion(entry.path, paths.size, paths)
                }
            }.onFailure { filesError.value = friendly(it) }
            filesBusy.value = false
        }
    }

    fun cancelFolderDelete() {
        folderDeletion.value = null
    }

    /** One commit for the whole folder: a partial delete is not a state this app can produce. */
    fun confirmFolderDelete() {
        val pending = folderDeletion.value ?: return
        folderDeletion.value = null
        val repo = filesRepo.value ?: return
        val branch = filesBranch.value
        val message = container.context.getString(R.string.commit_delete_folder, pending.path)
        filesBusy.value = true
        safeLaunch {
            runCatching {
                container.api.deletePathsInOneCommit(ownerOf(repo), repo.name, branch, pending.paths, message)
            }.onSuccess {
                detailMessage.value = "FOLDER_DELETED:${pending.count}"
                filesEntries.value = filesEntries.value.filterNot { it.path == pending.path }
                filesError.value = null
            }.onFailure { filesError.value = friendly(it) }
            filesBusy.value = false
        }
    }

    /**
     * Moves a file or a folder in one commit. Nothing is uploaded: git re-points the existing blobs at
     * the new paths, so renaming a 2 GB asset costs the same five calls as renaming a 2 KB one.
     */
    fun renameRepoEntry(entry: GhContentEntry, newPath: String) {
        val repo = filesRepo.value ?: return
        val branch = filesBranch.value
        val target = newPath.trim().trim('/')
        val message = container.context.getString(R.string.commit_move, entry.path, target)
        if (target.isEmpty()) {
            detailError.value = container.context.getString(R.string.new_path_required)
            return
        }
        if (target == entry.path) {
            detailError.value = container.context.getString(R.string.same_path)
            return
        }
        filesBusy.value = true
        safeLaunch {
            runCatching { container.api.movePath(ownerOf(repo), repo.name, branch, entry.path, target, message) }
                .onSuccess {
                    detailMessage.value = "RENAMED:${entry.name}:$target"
                    // A move can land in the folder being shown or outside it; re-read rather than guess.
                    loadFiles()
                }
                .onFailure { failure ->
                    val rejected = failure is GitHubException && failure.status == 422
                    detailError.value = if (rejected) {
                        container.context.getString(R.string.target_exists, target)
                    } else {
                        friendly(failure)
                    }
                }
            filesBusy.value = false
        }
    }

    /**
     * Deletes the picked rows in one commit. The count is only known after one tree request (a
     * folder stands for all its files), and it is what the confirmation says.
     */
    fun requestSelectionDelete(entries: List<GhContentEntry>) {
        val repo = filesRepo.value ?: return
        val branch = filesBranch.value
        if (entries.isEmpty()) return
        filesBusy.value = true
        safeLaunch {
            runCatching {
                val tree = container.api.listTree(ownerOf(repo), repo.name, branch)
                if (tree.truncated) {
                    throw LocalizedException(container.context.getString(R.string.tree_truncated))
                }
                DeletePlan.paths(entries, tree.tree)
            }.onSuccess { paths ->
                if (paths.isEmpty()) {
                    filesError.value = null
                    loadFiles()
                } else {
                    selectionDeletion.value = SelectionDeletion(paths.size, paths)
                }
            }.onFailure { filesError.value = friendly(it) }
            filesBusy.value = false
        }
    }

    fun cancelSelectionDelete() {
        selectionDeletion.value = null
    }

    fun confirmSelectionDelete() {
        val pending = selectionDeletion.value ?: return
        selectionDeletion.value = null
        val repo = filesRepo.value ?: return
        val branch = filesBranch.value
        val message = container.context.getString(R.string.commit_delete_selection, pending.count)
        filesBusy.value = true
        safeLaunch {
            runCatching {
                container.api.deletePathsInOneCommit(ownerOf(repo), repo.name, branch, pending.paths, message)
            }.onSuccess {
                detailMessage.value = "SELECTION_DELETED:${pending.count}"
                loadFiles()
            }.onFailure { filesError.value = friendly(it) }
            filesBusy.value = false
        }
    }

    /**
     * Moves the picked entries into one folder in a single commit. Nothing is uploaded, so picking
     * forty files costs one tree write, not forty.
     */
    fun moveRepoEntries(entries: List<GhContentEntry>, folder: String) {
        val repo = filesRepo.value ?: return
        val branch = filesBranch.value
        val moves = MovePlan.targets(entries, folder)
        if (moves.isEmpty()) {
            detailError.value = container.context.getString(R.string.same_path)
            return
        }
        val dest = folder.trim().trim('/')
        val message = if (dest.isEmpty()) {
            container.context.getString(R.string.commit_move_many, moves.size, "/")
        } else {
            container.context.getString(R.string.commit_move_many, moves.size, dest)
        }
        filesBusy.value = true
        safeLaunch {
            runCatching { container.api.movePaths(ownerOf(repo), repo.name, branch, moves, message) }
                .onSuccess {
                    detailMessage.value = "MOVED:${moves.size}|$dest"
                    loadFiles()
                }
                .onFailure { failure ->
                    val rejected = failure is GitHubException && failure.status == 422
                    detailError.value = if (rejected) {
                        container.context.getString(R.string.target_exists, dest.ifBlank { "/" })
                    } else {
                        friendly(failure)
                    }
                }
            filesBusy.value = false
        }
    }

    fun createRelease(tag: String, title: String, notes: String) {
        val repo = detailRepo.value ?: return
        if (tag.isBlank()) {
            detailError.value = "TAG_REQUIRED"
            return
        }
        safeLaunch {
            detailBusy.value = true
            val owner = ownerOf(repo)
            runCatching {
                container.api.createRelease(
                    owner = owner,
                    repo = repo.name,
                    tag = tag.trim(),
                    name = title.ifBlank { tag.trim() },
                    body = notes,
                    target = repo.defaultBranch
                )
            }.onSuccess {
                detailMessage.value = "RELEASE_CREATED"
                refreshReleases(repo)
            }.onFailure { detailError.value = friendly(it) }
            detailBusy.value = false
        }
    }

    fun deleteRelease(release: GhRelease) {
        val repo = detailRepo.value ?: return
        safeLaunch {
            detailBusy.value = true
            runCatching { container.api.deleteRelease(ownerOf(repo), repo.name, release.id) }
                .onSuccess {
                    detailMessage.value = "RELEASE_DELETED"
                    refreshReleases(repo)
                }
                .onFailure { detailError.value = friendly(it) }
            detailBusy.value = false
        }
    }

    fun deleteAsset(release: GhRelease, asset: GhAsset) {
        val repo = detailRepo.value ?: return
        safeLaunch {
            runCatching { container.api.deleteAsset(ownerOf(repo), repo.name, asset.id) }
                .onSuccess {
                    detailMessage.value = "ASSET_DELETED"
                    refreshReleases(repo)
                }
                .onFailure { detailError.value = friendly(it) }
        }
    }

    fun verifyRelease(release: GhRelease) {
        val repo = detailRepo.value ?: return
        safeLaunch {
            verifyingReleaseId.value = release.id
            verifiedReleaseId.value = null
            val assets = detailAssets.value[release.id]
                ?: runCatching { container.api.listAssets(ownerOf(repo), repo.name, release.id) }.getOrDefault(emptyList())
            val manifestAsset = assets.firstOrNull { it.name.endsWith(".ultragit-manifest.json") }
            if (manifestAsset == null) {
                detailError.value = "MANIFEST_MISSING"
                verifyingReleaseId.value = null
                return@safeLaunch
            }
            runCatching {
                val manifest = downloadManifest(manifestAsset)
                val errors = manifest.validate()
                if (errors.isNotEmpty()) throw IOException(errors.first())
                val byName = assets.associateBy { it.name }
                for (part in manifest.parts) {
                    val asset = byName[part.name] ?: throw IOException("Missing part ${part.name}")
                    if (asset.size != part.size) throw IOException("Part ${part.name} size mismatch")
                    val digest = asset.digest?.removePrefix("sha256:")
                    if (digest != null && !digest.equals(part.sha256, true)) {
                        throw IOException("Part ${part.name} checksum mismatch")
                    }
                }
                manifest
            }.onSuccess {
                verifiedReleaseId.value = release.id
                detailMessage.value = "VERIFIED:${it.partCount}"
            }.onFailure { detailError.value = friendly(it) }
            verifyingReleaseId.value = null
        }
    }

    private suspend fun downloadManifest(asset: GhAsset): dev.ultragit.uploader.core.UploadManifest {
        val url = asset.downloadUrl ?: throw IOException("Manifest has no download URL")
        val temp = File.createTempFile("manifest", ".json", container.context.cacheDir)
        try {
            File(temp.absolutePath).outputStream().use { out -> container.api.downloadTo(url, 0, out) }
            return dev.ultragit.uploader.core.UploadManifest.decode(temp.readText())
        } finally {
            temp.delete()
        }
    }

    fun restoreRelease(release: GhRelease, target: Uri) {
        val repo = detailRepo.value ?: return
        restoreState.value = RestoreState(running = true, phase = "prepare")
        dev.ultragit.uploader.upload.RestoreService.start(
            container.context,
            dev.ultragit.uploader.upload.RestoreRunner.Request(
                owner = ownerOf(repo),
                repo = repo.name,
                releaseId = release.id,
                releaseName = release.name?.takeIf { it.isNotBlank() } ?: release.tagName,
                target = target
            )
        )
    }

    fun cancelRestore() {
        dev.ultragit.uploader.upload.RestoreService.cancel(container.context)
    }

    /** Releases whose restore left a journal behind, so the dialog can offer "Resume". */
    val resumableReleases = MutableStateFlow<Set<Long>>(emptySet())

    fun refreshResumable() {
        safeLaunch {
            val ids = withContext(Dispatchers.IO) {
                dev.ultragit.uploader.core.RestorePaths.root(container.context).listFiles()
                    ?.mapNotNull { dir ->
                        dev.ultragit.uploader.core.RestoreJournal.read(dir)
                            ?.takeIf { it.appendedBytes > 0 }
                            ?.releaseId
                    }
                    ?.toSet()
                    .orEmpty()
            }
            resumableReleases.value = ids
        }
    }

    fun resumeRestore(releaseId: Long) {
        restoreState.value = RestoreState(running = true, phase = "verify")
        dev.ultragit.uploader.upload.RestoreService.resume(container.context, releaseId)
    }

    // ---------------------------------------------------------------- settings

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        safeLaunch { container.settings.update(transform) }
    }

    fun setLanguage(tag: String) {
        safeLaunch { container.settings.update { it.copy(language = tag) } }
        val locales = if (tag == "system") LocaleListCompat.getEmptyLocaleList()
        else LocaleListCompat.forLanguageTags(tag)
        AppCompatDelegate.setApplicationLocales(locales)
    }

    // ---------------------------------------------------------------- logs & shizuku

    fun clearLogs() {
        safeLaunch { logDao.clear() }
    }

    suspend fun exportLogs(): String = withContext(Dispatchers.IO) {
        logDao.all().joinToString("\n") { entry ->
            val time = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
                .format(java.util.Date(entry.ts))
            "$time [${entry.level}] ${entry.tag}: ${entry.message}"
        }
    }

    fun refreshShizuku() {
        shizukuAvailable.value = ShizukuBridge.isAvailable()
        shizukuGranted.value = ShizukuBridge.hasPermission()
    }

    fun requestShizuku() {
        ShizukuBridge.requestPermission { granted ->
            shizukuGranted.value = granted
            shizukuAvailable.value = ShizukuBridge.isAvailable()
            if (!granted) message.value = "SHIZUKU_DENIED"
        }
    }

    fun limitsSummary(): String =
        "repo ${GitHubLimits.REPO_FILE_LIMIT / (1024 * 1024)} MiB · " +
            "release asset ${GitHubLimits.RELEASE_ASSET_LIMIT / (1024 * 1024 * 1024)} GiB · " +
            "LFS ${GitHubLimits.LFS_OBJECT_LIMIT / (1024 * 1024 * 1024)} GiB"
}
