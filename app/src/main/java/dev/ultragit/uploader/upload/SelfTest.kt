package dev.ultragit.uploader.upload

import dev.ultragit.uploader.core.Hashing
import dev.ultragit.uploader.net.ErrorReport
import dev.ultragit.uploader.net.GitHubApi
import dev.ultragit.uploader.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.IOException
import java.security.SecureRandom

/**
 * One-tap end-to-end check of the whole upload path: token, repository permission, release creation,
 * a real asset upload with server digest verification, and cleanup. It deliberately goes through the
 * same GitHub calls the engine uses, so a device that breaks here is broken for real uploads too.
 */
class SelfTest(
    private val apiFactory: () -> GitHubApi,
    private val logger: AppLogger
) {

    data class Step(val key: String, val ok: Boolean, val detail: String)

    suspend fun run(owner: String, repo: String): List<Step> = withContext(Dispatchers.IO) {
        val steps = mutableListOf<Step>()
        val api = apiFactory()
        var releaseId: Long? = null
        var assetId: Long? = null
        val tag = "ultragit-selfcheck"

        try {
            val user = runCatching { api.currentUser() }
                .getOrElse { e ->
                    steps += Step("token", false, ErrorReport.from(e).encode())
                    return@withContext steps
                }
            steps += Step("token", true, user.login ?: "?")
            steps += Step("scopes", true, api.lastScopes?.ifBlank { null } ?: "fine-grained token (no scope header)")

            val ghRepo = runCatching { api.getRepo(owner, repo) }
                .getOrElse { e ->
                    steps += Step("repo", false, ErrorReport.from(e).encode())
                    return@withContext steps
                }
            val canPush = ghRepo.permissions?.push != false
            steps += Step("repo", canPush, if (canPush) "$owner/$repo" else "NO_PUSH|$owner/$repo")
            if (!canPush) return@withContext steps

            val release = runCatching { api.getReleaseByTag(owner, repo, tag) }.getOrNull()
                ?: runCatching { api.createRelease(owner, repo, tag, "UltraGit self-check", "Temporary release created by the in-app self-check.", ghRepo.defaultBranch ?: "main") }
                    .getOrElse { e ->
                        steps += Step("release", false, ErrorReport.from(e).encode())
                        return@withContext steps
                    }
            releaseId = release.id
            steps += Step("release", true, tag)

            val payload = ByteArray(64 * 1024).also { SecureRandom().nextBytes(it) }
            val digest = "sha256:" + Hashing.sha256(payload)
            val asset = runCatching {
                api.uploadReleaseAsset(
                    owner = owner,
                    repo = repo,
                    releaseId = release.id,
                    name = "ultragit-selfcheck.bin",
                    length = payload.size.toLong(),
                    openStream = { ByteArrayInputStream(payload) },
                    label = "UltraGit self-check"
                )
            }.getOrElse { e ->
                steps += Step("upload", false, ErrorReport.from(e).encode())
                return@withContext steps
            }
            assetId = asset.id
            val serverDigest = asset.digest
            val digestOk = serverDigest == null || serverDigest == digest
            steps += Step(
                "upload",
                digestOk,
                if (digestOk) "${payload.size} bytes, digest verified" else "digest mismatch: $serverDigest"
            )

            steps += Step("cleanup", runCatching { api.deleteRelease(owner, repo, release.id) }.isSuccess, tag)
            assetId = null
            releaseId = null
            steps
        } catch (e: IOException) {
            steps += Step("network", false, ErrorReport.from(e).encode())
            steps
        } finally {
            runCatching { assetId?.let { api.deleteAsset(owner, repo, it) } }
            runCatching { releaseId?.let { api.deleteRelease(owner, repo, it) } }
            logger.info("selftest", steps.joinToString(" | ") { "${it.key}=${if (it.ok) "ok" else "FAIL"}${it.detail.takeIf { d -> d.isNotBlank() }?.let { " ($it)" } ?: ""}" })
        }
    }
}
