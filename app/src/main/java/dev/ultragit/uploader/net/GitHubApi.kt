package dev.ultragit.uploader.net

import dev.ultragit.uploader.core.Base64Codec
import dev.ultragit.uploader.core.SpeedLimiter
import dev.ultragit.uploader.core.ThrottleException
import dev.ultragit.uploader.core.ThrottledInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.io.InputStream
import java.net.URLEncoder
import kotlin.math.max

class GitHubException(
    val status: Int,
    override val message: String,
    val responseBody: String? = null,
    /** `x-oauth-scopes` of the token that made the call; null for fine-grained tokens. */
    val scopes: String? = null
) : Exception(message) {
    val isNotFound: Boolean get() = status == 404
    val isConflict: Boolean get() = status == 409
    val isUnprocessable: Boolean get() = status == 422
}

class RangeNotHonoredException(url: String) : IOException("Server ignored the Range request for $url")

data class ApiConfig(
    val apiBaseUrl: String = "https://api.github.com",
    val uploadsBaseUrl: String = "https://uploads.github.com",
    val webBaseUrl: String = "https://github.com",
    val oauthBaseUrl: String = "https://github.com"
) {
    companion object {
        /** Builds the three hosts for github.com or a GitHub Enterprise Server instance. */
        fun fromUserInput(input: String): ApiConfig {
            val trimmed = input.trim().trimEnd('/')
            if (trimmed.isEmpty() || trimmed.contains("api.github.com") || trimmed == "github.com" ||
                trimmed == "https://github.com"
            ) {
                return ApiConfig()
            }
            val withScheme = if (trimmed.startsWith("http")) trimmed else "https://$trimmed"
            // An explicit http:// is honoured: a GHES behind a local proxy (and the test server) is
            // reachable over plain http, and silently upgrading it would break every call.
            val scheme = if (withScheme.startsWith("http://")) "http" else "https"
            val host = withScheme.removePrefix("https://").removePrefix("http://").substringBefore('/')
            return if (withScheme.contains("/api/v3")) {
                ApiConfig(
                    apiBaseUrl = withScheme.substringBefore("/api/v3") + "/api/v3",
                    uploadsBaseUrl = "$scheme://$host/api/uploads",
                    webBaseUrl = "$scheme://$host",
                    oauthBaseUrl = "$scheme://$host"
                )
            } else {
                ApiConfig(
                    apiBaseUrl = "$scheme://$host/api/v3",
                    uploadsBaseUrl = "$scheme://$host/api/uploads",
                    webBaseUrl = "$scheme://$host",
                    oauthBaseUrl = "$scheme://$host"
                )
            }
        }
    }
}

/**
 * Thin, streaming-first GitHub REST client. Every call goes through [execute] so rate limits, error
 * bodies and auth failures are handled in exactly one place.
 */
class GitHubApi(
    val config: ApiConfig = ApiConfig(),
    private val tokenProvider: () -> String?,
    private val http: OkHttpClient,
    private val limiter: SpeedLimiter? = null
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Volatile
    var lastRateLimit: GhRateResource? = null
        private set

    @Volatile
    var lastLogin: String? = null

    /** Scopes reported by the last response; classic tokens send them, fine-grained ones do not. */
    var lastScopes: String? = null

    // ---------------------------------------------------------------- core plumbing

    private fun url(path: String, upload: Boolean = false): String {
        val base = if (upload) config.uploadsBaseUrl else config.apiBaseUrl
        return base + path
    }

    private fun builder(path: String, upload: Boolean = false, body: RequestBody? = null): Request.Builder {
        val b = Request.Builder()
            .url(url(path, upload))
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "UltraGitUploader/1.0 (Android)")
        tokenProvider()?.takeIf { it.isNotBlank() }?.let { b.header("Authorization", "Bearer $it") }
        if (body != null) b.method("POST", body)
        return b
    }

    private suspend fun execute(request: Request): Response {
        val response = withContext(Dispatchers.IO) { http.newCall(request).execute() }
        response.header("x-ratelimit-remaining")?.toIntOrNull()?.let { remaining ->
            lastRateLimit = GhRateResource(
                limit = response.header("x-ratelimit-limit")?.toIntOrNull() ?: 0,
                remaining = remaining,
                reset = response.header("x-ratelimit-reset")?.toLongOrNull() ?: 0L
            )
        }
        response.header("x-oauth-scopes")?.let { lastScopes = it }
        if (!response.isSuccessful) {
            val text = runCatching { response.body?.string() }.getOrNull()
            val remaining = response.header("x-ratelimit-remaining")
            val retryAfter = response.header("retry-after")
            if ((response.code == 403 || response.code == 429) && (remaining == "0" || retryAfter != null)) {
                val reset = response.header("x-ratelimit-reset")?.toLongOrNull() ?: 0L
                val wait = retryAfter?.toLongOrNull()
                    ?: max(1L, reset - System.currentTimeMillis() / 1000L)
                response.close()
                throw ThrottleException("GitHub rate limit reached", wait)
            }
            val message = runCatching { json.decodeFromString(GhErrorBody.serializer(), text ?: "") }
                .getOrNull()?.message ?: "HTTP ${response.code}"
            val scopes = response.header("x-oauth-scopes") ?: lastScopes
            response.close()
            throw GitHubException(response.code, message, text, scopes)
        }
        return response
    }

    private suspend fun <T> getJson(path: String, serializer: kotlinx.serialization.DeserializationStrategy<T>): T =
        execute(builder(path).get().build()).use { response ->
            val body = response.body?.string() ?: throw IOException("Empty response")
            json.decodeFromString(serializer, body)
        }

    private suspend fun <T> sendJson(
        path: String,
        method: String,
        payload: String,
        serializer: kotlinx.serialization.DeserializationStrategy<T>
    ): T = execute(
        builder(path).method(method, payload.toRequestBody(JSON)).build()
    ).use { response ->
        val body = response.body?.string() ?: throw IOException("Empty response")
        json.decodeFromString(serializer, body)
    }

    private fun encPath(value: String): String = value.split('/').joinToString("/") {
        URLEncoder.encode(it, "UTF-8").replace("+", "%20")
    }

    private fun encQuery(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun nextLink(linkHeader: String?): String? {
        if (linkHeader.isNullOrBlank()) return null
        return linkHeader.split(',').firstOrNull { it.contains("rel=\"next\"") }
            ?.substringAfter('<')?.substringBefore('>')
    }

    // ---------------------------------------------------------------- account

    suspend fun currentUser(): GhUser {
        val user: GhUser = getJson("/user", GhUser.serializer())
        lastLogin = user.login
        return user
    }

    suspend fun rateLimit(): GhRateResource? {
        val limit: GhRateLimit = getJson("/rate_limit", GhRateLimit.serializer())
        return limit.resources["core"]
    }

    suspend fun listRepos(): List<GhRepo> {
        val result = mutableListOf<GhRepo>()
        var next: String? = url("/user/repos?per_page=100&sort=updated&affiliation=owner,collaborator,organization_member")
        var page = 0
        while (next != null && page < 30) {
            val response = execute(builder(next.removePrefix(config.apiBaseUrl)).get().build())
            val body = response.use { it.body?.string() ?: "[]" }
            result += json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(GhRepo.serializer()), body)
            next = nextLink(response.headers["link"])
            page++
        }
        return result
    }

    suspend fun getRepo(owner: String, repo: String): GhRepo =
        getJson("/repos/$owner/$repo", GhRepo.serializer())

    suspend fun createRepo(
        name: String,
        description: String?,
        private: Boolean,
        autoInit: Boolean = true
    ): GhRepo {
        val payload = buildString {
            append("{\"name\":\"").append(name.replace("\"", "\\\"")).append("\"")
            append(",\"private\":").append(private)
            append(",\"auto_init\":").append(autoInit)
            if (!description.isNullOrBlank()) {
                append(",\"description\":\"").append(description.replace("\"", "\\\"")).append("\"")
            }
            append("}")
        }
        return sendJson("/user/repos", "POST", payload, GhRepo.serializer())
    }

    // ---------------------------------------------------------------- git data

    suspend fun listBranches(owner: String, repo: String): List<GhBranch> =
        getJson("/repos/$owner/$repo/branches?per_page=100", LIST_BRANCH)

    suspend fun getBranch(owner: String, repo: String, branch: String): GhBranch? = try {
        getJson("/repos/$owner/$repo/branches/${encPath(branch)}", GhBranch.serializer())
    } catch (e: GitHubException) {
        if (e.isNotFound) null else throw e
    }

    suspend fun getCommit(owner: String, repo: String, sha: String): GhCommit =
        getJson("/repos/$owner/$repo/git/commits/$sha", GhCommit.serializer())

    suspend fun getRef(owner: String, repo: String, branch: String): GhRef? = try {
        getJson("/repos/$owner/$repo/git/ref/heads/${encPath(branch)}", GhRef.serializer())
    } catch (e: GitHubException) {
        // 404: no such branch. 409 "Git Repository is empty": no refs at all yet.
        if (e.isNotFound || e.isConflict) null else throw e
    }

    suspend fun blobExists(owner: String, repo: String, sha: String): Boolean = try {
        execute(builder("/repos/$owner/$repo/git/blobs/$sha").get().build()).use { true }
    } catch (e: GitHubException) {
        if (e.isNotFound) false else throw e
    }

    suspend fun createBlob(
        owner: String,
        repo: String,
        length: Long,
        openStream: () -> InputStream,
        onProgress: ((Long) -> Unit)? = null
    ): GhBlob {
        val job = currentCoroutineContext()[Job]
        val body = Base64JsonRequestBody(openStream, length, limiter, onProgress, isCancelled = { job?.isActive == false })
        val request = builder("/repos/$owner/$repo/git/blobs", body = body).build()
        return execute(request).use { response ->
            json.decodeFromString(GhBlob.serializer(), response.body?.string() ?: "{}")
        }
    }

    /** One request for the whole repository tree, however deep it is. */
    suspend fun listTree(owner: String, repo: String, ref: String): GhTreeListing =
        getJson("/repos/$owner/$repo/git/trees/${encPath(ref)}?recursive=1", GhTreeListing.serializer())

    /**
     * Deletes [paths] in a single commit: the tree is rebuilt without those blobs, committed on top
     * of the branch head, and the ref is moved with `force: false`. Either the whole folder goes or
     * nothing does, and a branch that moved while the user was deciding fails instead of losing the
     * commits that landed meanwhile. Costs five calls no matter how many files are removed.
     */
    suspend fun deletePathsInOneCommit(
        owner: String,
        repo: String,
        branch: String,
        paths: List<String>,
        message: String
    ): GhCommit {
        require(paths.isNotEmpty()) { "nothing to delete" }
        val head = getBranch(owner, repo, branch)?.commit?.sha
            ?: throw GitHubException(404, "Branch $branch not found")
        val root = listTree(owner, repo, branch)
        val pruned = createTreeRemoving(owner, repo, root.sha, paths)
        val commit = createCommit(owner, repo, message, pruned.sha, head)
        updateRef(owner, repo, branch, commit.sha)
        return commit
    }

    /** `sha: null` in a tree entry is how the Git Data API removes a path. */
    suspend fun createTreeRemoving(owner: String, repo: String, baseTree: String?, paths: List<String>): GhTree =
        createTreeChanging(owner, repo, baseTree, paths.map { TreeChange(path = it, sha = null) })

    suspend fun createTreeChanging(
        owner: String,
        repo: String,
        baseTree: String?,
        changes: List<TreeChange>
    ): GhTree {
        val payload = json.encodeToString(TreeChangeRequest.serializer(), TreeChangeRequest(baseTree, changes))
        return sendJson("/repos/$owner/$repo/git/trees", "POST", payload, GhTree.serializer())
    }

    /**
     * Moves [from] to [to] in one commit without transferring a single byte: git keeps the blobs and
     * only the paths change, so a renamed 2 GB file costs the same five calls as a 2 KB one.
     *
     * Refused when [to] is already taken, when a folder is moved inside itself, and when [from] is
     * not in the tree — all before the branch is touched.
     */
    suspend fun movePath(
        owner: String,
        repo: String,
        branch: String,
        from: String,
        to: String,
        message: String
    ): GhCommit = movePaths(owner, repo, branch, listOf(from to to), message)

    /**
     * Moves any number of files or folders in one commit. Every blob keeps its sha, so nothing is
     * uploaded; the only cost is the tree write itself. Refused before the branch is touched when a
     * source is missing, a destination is taken, or a destination lands inside a moved folder.
     */
    suspend fun movePaths(
        owner: String,
        repo: String,
        branch: String,
        moves: List<Pair<String, String>>,
        message: String
    ): GhCommit {
        require(moves.isNotEmpty()) { "nothing to move" }
        val pairs = moves.map { it.first.trim('/') to it.second.trim('/') }
        val sources = pairs.map { it.first }
        pairs.forEach { (from, to) ->
            require(from.isNotEmpty() && to.isNotEmpty()) { "empty path" }
            require(from != to) { "source and target are the same path" }
            require(sources.none { source -> to == source || to.startsWith("$source/") }) {
                "a folder cannot be moved inside itself"
            }
        }
        require(pairs.map { it.second }.toSet().size == pairs.size) { "two entries cannot land on one path" }

        val head = getBranch(owner, repo, branch)?.commit?.sha
            ?: throw GitHubException(404, "Branch $branch not found")
        val root = listTree(owner, repo, branch)
        val blobs = root.tree.filter { it.type == "blob" }
        val taken = blobs.map { it.path }.toSet() +
            root.tree.filter { it.type == "tree" }.map { it.path }

        val removed = mutableListOf<GhTreeEntry>()
        val additions = mutableListOf<TreeChange>()
        pairs.forEach { (from, to) ->
            val moved = blobs.filter { it.path == from || it.path.startsWith("$from/") }
            if (moved.isEmpty()) throw GitHubException(404, "Nothing at $from")
            moved.forEach { blob ->
                removed += blob
                additions += TreeChange(
                    path = if (blob.path == from) to else to + blob.path.removePrefix(from),
                    mode = blob.mode,
                    type = "blob",
                    sha = blob.sha
                )
            }
        }
        additions.forEach { addition ->
            val blocked = addition.path in taken || taken.any { it.startsWith(addition.path + "/") }
            if (blocked) throw GitHubException(422, "${addition.path} already exists")
        }

        // A deletion carries the mode it had, so the payload describes the entry it removes.
        val changes = additions + removed.map { TreeChange(path = it.path, mode = it.mode, type = it.type) }
        val tree = createTreeChanging(owner, repo, root.sha, changes)
        val commit = createCommit(owner, repo, message, tree.sha, head)
        updateRef(owner, repo, branch, commit.sha)
        return commit
    }

    suspend fun createTree(
        owner: String,
        repo: String,
        baseTree: String?,
        entries: List<GhTreeEntry>
    ): GhTree {
        val payload = json.encodeToString(TreeRequest.serializer(), TreeRequest(baseTree, entries))
        return sendJson("/repos/$owner/$repo/git/trees", "POST", payload, GhTree.serializer())
    }

    suspend fun createCommit(
        owner: String,
        repo: String,
        message: String,
        tree: String,
        parent: String?
    ): GhCommit {
        val payload = json.encodeToString(
            CommitRequest.serializer(),
            CommitRequest(message, tree, listOfNotNull(parent))
        )
        return sendJson("/repos/$owner/$repo/git/commits", "POST", payload, GhCommit.serializer())
    }

    suspend fun createRef(owner: String, repo: String, branch: String, sha: String) {
        val payload = "{\"ref\":\"refs/heads/$branch\",\"sha\":\"$sha\"}"
        sendJson("/repos/$owner/$repo/git/refs", "POST", payload, GhRef.serializer())
    }

    /** Removes a branch. Used to clean up short-lived upload branches. */
    suspend fun deleteRef(owner: String, repo: String, branch: String) {
        execute(
            builder("/repos/$owner/$repo/git/refs/heads/${encPath(branch)}").delete().build()
        ).close()
    }

    suspend fun updateRef(owner: String, repo: String, branch: String, sha: String) {
        val payload = "{\"sha\":\"$sha\",\"force\":false}"
        execute(
            builder("/repos/$owner/$repo/git/refs/heads/${encPath(branch)}", body = payload.toRequestBody(JSON))
                .method("PATCH", payload.toRequestBody(JSON))
                .build()
        ).close()
    }

    suspend fun getFileSha(owner: String, repo: String, path: String, branch: String): String? = try {
        val file: GhContent = getJson(
            "/repos/$owner/$repo/contents/${encPath(path)}?ref=${encQuery(branch)}",
            GhContent.serializer()
        )
        file.sha
    } catch (e: GitHubException) {
        if (e.isNotFound) null else throw e
    }

    /** Reads a small text file (`.gitattributes`, a pointer) from a branch, or null when absent. */
    suspend fun getFileText(owner: String, repo: String, path: String, branch: String): String? = try {
        val file: GhFileBody = getJson(
            "/repos/$owner/$repo/contents/${encPath(path)}?ref=${encQuery(branch)}",
            GhFileBody.serializer()
        )
        file.content
            ?.replace("\n", "")
            ?.let { String(Base64Codec.decode(it), Charsets.UTF_8) }
    } catch (e: GitHubException) {
        if (e.isNotFound) null else throw e
    }

    /**
     * One directory of a branch. GitHub answers a directory with a JSON array and a single file with
     * a JSON object on the same URL, so the body is parsed as a tree and normalised here; decoding
     * it straight into a list would fail on half the calls.
     *
     * A 404 means "empty repository" or "gone" — both render as an empty folder, which is what the
     * user needs to see rather than an error.
     */
    suspend fun listContents(
        owner: String,
        repo: String,
        path: String,
        branch: String
    ): List<GhContentEntry> {
        val suffix = if (path.isBlank()) "" else "/${encPath(path)}"
        val body = try {
            execute(builder("/repos/$owner/$repo/contents$suffix?ref=${encQuery(branch)}").get().build()).use {
                it.body?.string() ?: throw IOException("Empty response")
            }
        } catch (e: GitHubException) {
            if (e.isNotFound) return emptyList() else throw e
        }
        return when (val element = json.parseToJsonElement(body)) {
            is JsonArray -> element.mapNotNull { item ->
                runCatching { json.decodeFromJsonElement(GhContentEntry.serializer(), item) }.getOrNull()
            }
            is JsonObject -> listOfNotNull(
                runCatching { json.decodeFromJsonElement(GhContentEntry.serializer(), element) }.getOrNull()
            )
            else -> emptyList()
        }
    }

    /** Deletes one file in a single commit. The blob [sha] is required, so a stale listing cannot delete the wrong bytes. */
    suspend fun deleteFile(
        owner: String,
        repo: String,
        path: String,
        sha: String,
        message: String,
        branch: String
    ) {
        val payload = buildString {
            append("{\"message\":\"").append(message.replace("\"", "\\\"")).append("\"")
            append(",\"sha\":\"").append(sha).append("\"")
            if (branch.isNotBlank()) append(",\"branch\":\"").append(branch.replace("\"", "\\\"")).append("\"")
            append("}")
        }
        execute(
            builder("/repos/$owner/$repo/contents/${encPath(path)}", body = payload.toRequestBody(JSON))
                .method("DELETE", payload.toRequestBody(JSON))
                .build()
        ).close()
    }

    suspend fun putFile(
        owner: String,
        repo: String,
        path: String,
        contentBase64: String,
        message: String,
        branch: String?,
        existingSha: String? = null
    ): GhCreatedFile {
        val payload = buildString {
            append("{\"message\":\"").append(message.replace("\"", "\\\"")).append("\"")
            append(",\"content\":\"").append(contentBase64).append("\"")
            // An empty repository has no branch yet; GitHub creates the default one from this commit.
            if (branch != null) append(",\"branch\":\"").append(branch.replace("\"", "\\\"")).append("\"")
            if (existingSha != null) append(",\"sha\":\"").append(existingSha).append("\"")
            append("}")
        }
        return sendJson(
            "/repos/$owner/$repo/contents/${encPath(path)}",
            "PUT",
            payload,
            GhCreatedFile.serializer()
        )
    }

    // ---------------------------------------------------------------- releases

    suspend fun listReleases(owner: String, repo: String): List<GhRelease> =
        getJson("/repos/$owner/$repo/releases?per_page=100", LIST_RELEASE)

    suspend fun getReleaseByTag(owner: String, repo: String, tag: String): GhRelease? = try {
        getJson("/repos/$owner/$repo/releases/tags/${encPath(tag)}", GhRelease.serializer())
    } catch (e: GitHubException) {
        if (e.isNotFound) null else throw e
    }

    suspend fun createRelease(
        owner: String,
        repo: String,
        tag: String,
        name: String,
        body: String,
        target: String
    ): GhRelease {
        val payload = json.encodeToString(
            ReleaseRequest.serializer(),
            ReleaseRequest(tag, name, body, target, draft = false, prerelease = false)
        )
        return sendJson("/repos/$owner/$repo/releases", "POST", payload, GhRelease.serializer())
    }

    suspend fun deleteRelease(owner: String, repo: String, id: Long) {
        execute(builder("/repos/$owner/$repo/releases/$id").delete().build()).close()
    }

    suspend fun listAssets(owner: String, repo: String, releaseId: Long): List<GhAsset> {
        val assets = mutableListOf<GhAsset>()
        var page = 1
        while (page <= 20) {
            val batch: List<GhAsset> = getJson(
                "/repos/$owner/$repo/releases/$releaseId/assets?per_page=100&page=$page",
                LIST_ASSET
            )
            assets += batch
            if (batch.size < 100) break
            page++
        }
        return assets
    }

    suspend fun deleteAsset(owner: String, repo: String, assetId: Long) {
        execute(builder("/repos/$owner/$repo/releases/assets/$assetId").delete().build()).close()
    }

    suspend fun uploadReleaseAsset(
        owner: String,
        repo: String,
        releaseId: Long,
        name: String,
        length: Long,
        openStream: () -> InputStream,
        label: String? = null,
        onProgress: ((Long) -> Unit)? = null
    ): GhAsset {
        val query = buildString {
            append("?name=").append(encQuery(name))
            if (!label.isNullOrBlank()) append("&label=").append(encQuery(label))
        }
        val job = currentCoroutineContext()[Job]
        val body = StreamingRequestBody(
            openStream, length, limiter, StreamingRequestBody.OCTET_STREAM, onProgress,
            isCancelled = { job?.isActive == false }
        )
        val request = builder("/repos/$owner/$repo/releases/$releaseId/assets$query", upload = true, body = body)
            .header("Content-Type", "application/octet-stream")
            .build()
        return execute(request).use { response ->
            json.decodeFromString(GhAsset.serializer(), response.body?.string() ?: "{}")
        }
    }

    // ---------------------------------------------------------------- Git LFS

    /**
     * The LFS batch endpoint lives on the web host (`https://github.com/<owner>/<repo>.git/info/lfs`),
     * not on the REST host, and it authenticates with HTTP basic auth where the token is the password.
     */
    suspend fun lfsBatch(owner: String, repo: String, oid: String, size: Long): LfsBatchResponse {
        val payload = json.encodeToString(
            LfsBatchRequest.serializer(),
            LfsBatchRequest(objects = listOf(LfsObjectRef(oid, size)))
        )
        val token = tokenProvider()?.takeIf { it.isNotBlank() }
        val auth = token?.let { "Basic " + Base64Codec.encode("x-access-token:$it".toByteArray(Charsets.UTF_8)) }
        val request = Request.Builder()
            .url("${config.webBaseUrl}/$owner/$repo.git/info/lfs/objects/batch")
            .header("Accept", "application/vnd.git-lfs+json")
            .header("Content-Type", "application/vnd.git-lfs+json")
            .header("User-Agent", "UltraGitUploader/1.0 (Android)")
            .apply { auth?.let { header("Authorization", it) } }
            .post(payload.toRequestBody(LFS_JSON))
            .build()
        return execute(request).use { response ->
            json.decodeFromString(LfsBatchResponse.serializer(), response.body?.string() ?: "{}")
        }
    }

    /**
     * GitHub answers a batch with `upload` and `verify`. Bytes land in storage on `upload`, but the
     * object only counts as stored once `verify` accepts it — skip this and clones cannot fetch it.
     */
    suspend fun verifyLfsObject(href: String, headers: Map<String, String>, oid: String, size: Long) {
        val payload = "{\"oid\":\"$oid\",\"size\":$size}"
        val builder = Request.Builder()
            .url(href)
            .header("Accept", "application/vnd.git-lfs+json")
            .header("Content-Type", "application/vnd.git-lfs+json")
            .header("User-Agent", "UltraGitUploader/1.0 (Android)")
            .post(payload.toRequestBody(LFS_JSON))
        headers.forEach { (k, v) -> builder.header(k, v) }
        execute(builder.build()).close()
    }

    suspend fun uploadLfsObject(
        href: String,
        headers: Map<String, String>,
        length: Long,
        openStream: () -> InputStream,
        onProgress: ((Long) -> Unit)? = null
    ) {
        val job = currentCoroutineContext()[Job]
        val body = StreamingRequestBody(
            openStream, length, limiter, StreamingRequestBody.OCTET_STREAM, onProgress,
            isCancelled = { job?.isActive == false }
        )
        val builder = Request.Builder().url(href).put(body).header("Content-Type", "application/octet-stream")
        headers.forEach { (k, v) -> builder.header(k, v) }
        execute(builder.build()).close()
    }

    // ---------------------------------------------------------------- downloads

    data class DownloadResult(val bytesWritten: Long, val totalBytes: Long?, val rangeHonored: Boolean)

    /**
     * Downloads (part of) an asset. Callers pass the bytes already on disk and get a
     * [RangeNotHonoredException] when the server refuses to continue, so they can restart safely.
     */
    suspend fun downloadTo(
        url: String,
        offset: Long,
        sink: java.io.OutputStream,
        onProgress: ((Long) -> Unit)? = null
    ): DownloadResult {
        // Release assets on private repos are only reachable through the authenticated asset API;
        // presigned browser URLs must not receive the token.
        val authenticated = url.startsWith(config.apiBaseUrl)
        val request = Request.Builder().url(url).apply {
            header("User-Agent", "UltraGitUploader/1.0 (Android)")
            if (authenticated) {
                tokenProvider()?.takeIf { it.isNotBlank() }?.let { header("Authorization", "Bearer $it") }
            }
            if (url.contains("/releases/assets/")) header("Accept", "application/octet-stream")
            if (offset > 0) header("Range", "bytes=$offset-")
        }.build()
        val response = withContext(Dispatchers.IO) { http.newCall(request).execute() }
        if (!response.isSuccessful) {
            response.close()
            throw GitHubException(response.code, "Download failed: HTTP ${response.code}")
        }
        val honored = offset == 0L || response.code == 206
        if (offset > 0 && !honored) {
            response.close()
            throw RangeNotHonoredException(url)
        }
        val total = response.body?.contentLength()?.takeIf { it >= 0 }?.let { if (honored && offset > 0) it + offset else it }
        var written = 0L
        val stream: InputStream = response.body?.byteStream() ?: throw IOException("Empty download")
        val input = if (limiter != null) ThrottledInputStream(stream, limiter) else stream
        try {
            val buffer = ByteArray(64 * 1024)
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = input.read(buffer)
                if (read < 0) break
                if (read == 0) continue
                sink.write(buffer, 0, read)
                written += read
                onProgress?.invoke(written)
            }
        } finally {
            runCatching { input.close() }
            runCatching { response.close() }
        }
        return DownloadResult(written, total, honored)
    }

    companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
        val LFS_JSON = "application/vnd.git-lfs+json".toMediaType()

        private val LIST_BRANCH = kotlinx.serialization.builtins.ListSerializer(GhBranch.serializer())
        private val LIST_RELEASE = kotlinx.serialization.builtins.ListSerializer(GhRelease.serializer())
        private val LIST_ASSET = kotlinx.serialization.builtins.ListSerializer(GhAsset.serializer())
    }
}

@kotlinx.serialization.Serializable
data class GhTreeEntry(
    val path: String,
    val mode: String = "100644",
    val type: String = "blob",
    val sha: String
)

/**
 * One change to a tree: a null [sha] removes the path, a sha re-points it at an existing blob, which
 * is how a move avoids uploading anything.
 */
@kotlinx.serialization.Serializable
data class TreeChange(
    val path: String,
    val mode: String = "100644",
    val type: String = "blob",
    val sha: String? = null
)

@kotlinx.serialization.Serializable
data class TreeChangeRequest(
    @kotlinx.serialization.SerialName("base_tree") val baseTree: String? = null,
    val tree: List<TreeChange>
)

@kotlinx.serialization.Serializable
data class TreeRequest(
    @kotlinx.serialization.SerialName("base_tree") val baseTree: String? = null,
    val tree: List<GhTreeEntry>
)

@kotlinx.serialization.Serializable
data class CommitRequest(
    val message: String,
    val tree: String,
    val parents: List<String>
)

@kotlinx.serialization.Serializable
data class ReleaseRequest(
    @kotlinx.serialization.SerialName("tag_name") val tagName: String,
    val name: String,
    val body: String,
    @kotlinx.serialization.SerialName("target_commitish") val target: String,
    val draft: Boolean = false,
    val prerelease: Boolean = false
)
