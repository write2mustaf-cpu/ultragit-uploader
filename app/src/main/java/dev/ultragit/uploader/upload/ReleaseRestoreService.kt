package dev.ultragit.uploader.upload

import android.content.Context
import dev.ultragit.uploader.R
import dev.ultragit.uploader.core.Formatting
import dev.ultragit.uploader.core.Hashing
import dev.ultragit.uploader.core.Reassembler
import dev.ultragit.uploader.core.RestoreJournal
import dev.ultragit.uploader.core.RestorePaths
import dev.ultragit.uploader.core.RestoreSpace
import dev.ultragit.uploader.core.SpeedLimiter
import dev.ultragit.uploader.core.UploadManifest
import dev.ultragit.uploader.net.GitHubApi
import dev.ultragit.uploader.net.RangeNotHonoredException
import dev.ultragit.uploader.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest

/**
 * Downloads a release's parts, checks every SHA-256 against the manifest, appends them straight into
 * one growing file and only writes that file to the user's destination once the whole digest matches.
 *
 * Parts are appended as they arrive and deleted right after, so the peak disk cost is the file plus
 * one part. Progress is journalled per part: a restore that dies at 90% of a 50 GB release resumes
 * from the last appended part instead of starting over.
 */
class ReleaseRestoreService(
    private val context: Context,
    private val apiFactory: () -> GitHubApi,
    private val logger: AppLogger,
    private val limiter: SpeedLimiter
) {
    data class Progress(val phase: String, val done: Long, val total: Long, val message: String? = null)

    fun workDir(releaseId: Long): File = RestorePaths.workDir(context, releaseId)

    /** Non-null when a previous attempt left resumable work behind. */
    fun journal(releaseId: Long): RestoreJournal? = RestoreJournal.read(workDir(releaseId))

    fun discard(releaseId: Long) {
        runCatching { workDir(releaseId).deleteRecursively() }
    }

    /**
     * Keeps the work directory on failure on purpose: the next attempt picks the journal up. The
     * caller decides whether the leftovers are worth keeping and calls [discard] when they are not.
     */
    suspend fun restoreAndWrite(
        request: RestoreRunner.Request,
        output: OutputStream,
        onProgress: (Progress) -> Unit
    ): UploadManifest = withContext(Dispatchers.IO) {
        val api = apiFactory()
        val assets = api.listAssets(request.owner, request.repo, request.releaseId)
        val manifestAsset = assets.firstOrNull { it.name.endsWith(UploadManifest.ASSET_SUFFIX) }
            ?: throw IOException("NO_MANIFEST")
        val manifest = readManifest(api, manifestAsset)
        val errors = manifest.validate()
        if (errors.isNotEmpty()) throw IOException(errors.joinToString("; "))

        val byName = assets.associateBy { it.name }
        val dir = workDir(request.releaseId).apply { mkdirs() }
        val partsDir = File(dir, "parts").apply { mkdirs() }
        val assembled = File(dir, ASSEMBLED)

        val previous = journal(request.releaseId)
            ?.takeIf { it.size == manifest.size && it.sha256.equals(manifest.sha256, true) }
        var appended = previous?.appendedParts?.toSet().orEmpty()
        var written = previous?.appendedBytes ?: 0L
        if (written > 0) {
            if (!assembled.exists() || assembled.length() < written) {
                // The prefix is gone or short; stitching a hole would corrupt the file silently.
                assembled.delete()
                appended = emptySet()
                written = 0
            } else if (assembled.length() > written) {
                RandomAccessFile(assembled, "rw").use { it.setLength(written) }
            }
        }

        val pending = manifest.parts.filter { it.name !in appended }
        val largestPart = pending.maxOfOrNull { it.size } ?: 0L
        val remaining = (manifest.size - written).coerceAtLeast(0)
        val available = dir.usableSpace
        if (!RestoreSpace.enough(remaining, largestPart, available)) {
            throw IOException(
                context.getString(
                    R.string.err_restore_no_space,
                    Formatting.bytes(RestoreSpace.required(remaining, largestPart)),
                    Formatting.bytes(available)
                )
            )
        }

        var state = RestoreJournal(
            owner = request.owner,
            repo = request.repo,
            releaseId = request.releaseId,
            releaseName = request.releaseName,
            target = request.target.toString(),
            originalName = manifest.originalName,
            size = manifest.size,
            sha256 = manifest.sha256,
            appendedParts = appended.toList(),
            appendedBytes = written
        )
        RestoreJournal.write(dir, state)

        val digest = MessageDigest.getInstance("SHA-256")
        if (written > 0) {
            onProgress(Progress("verify", 0, written, null))
            Reassembler.hashInto(assembled, digest, written) { n -> onProgress(Progress("verify", n, written, null)) }
        }

        FileOutputStream(assembled, true).use { out ->
            var done = written
            for (part in pending) {
                val asset = byName[part.name] ?: throw IOException("Missing part ${part.name}")
                val url = asset.url ?: asset.downloadUrl ?: throw IOException("Part ${part.name} has no download URL")
                val dest = File(partsDir, part.name)
                downloadVerified(api, url, dest, part.size, part.sha256) { w ->
                    onProgress(Progress("download", done + w, manifest.size, part.name))
                }
                Reassembler.appendPart(part, dest, out, digest) { w ->
                    onProgress(Progress("reassemble", done + w, manifest.size, part.name))
                }
                done += part.size
                dest.delete()
                appended = appended + part.name
                state = state.copy(appendedParts = appended.toList(), appendedBytes = done)
                RestoreJournal.write(dir, state)
                onProgress(Progress("download", done, manifest.size, part.name))
            }
        }

        val sha = Hashing.hex(digest.digest())
        if (!sha.equals(manifest.sha256, true)) {
            discard(request.releaseId)
            throw IOException("Reassembled SHA-256 does not match the manifest")
        }

        onProgress(Progress("write", 0, manifest.size, null))
        assembled.inputStream().use { input -> input.copyTo(output, 256 * 1024) }
        onProgress(Progress("done", manifest.size, manifest.size, null))
        logger.info(
            "restore",
            "Restored ${manifest.originalName} (${manifest.size} bytes) and verified SHA-256" +
                if (written > 0) " after resuming at $written bytes" else ""
        )
        discard(request.releaseId)
        manifest
    }

    private fun readManifest(api: GitHubApi, asset: dev.ultragit.uploader.net.GhAsset): UploadManifest {
        val url = asset.url ?: asset.downloadUrl ?: throw IOException("Manifest has no download URL")
        val temp = File.createTempFile("ultragit-manifest", ".json", context.cacheDir)
        try {
            FileOutputStream(temp).use { out ->
                kotlinx.coroutines.runBlocking { api.downloadTo(url, 0, out) }
            }
            return UploadManifest.decode(temp.readText())
        } finally {
            temp.delete()
        }
    }

    private suspend fun downloadVerified(
        api: GitHubApi,
        url: String,
        dest: File,
        expectedSize: Long,
        expectedSha256: String,
        onProgress: (Long) -> Unit
    ) {
        var attempt = 0
        while (true) {
            attempt++
            if (dest.exists() && dest.length() == expectedSize) {
                if (Hashing.sha256(dest).equals(expectedSha256, true)) return
                dest.delete()
            }
            val offset = if (dest.exists()) dest.length() else 0L
            try {
                FileOutputStream(dest, offset > 0).use { out ->
                    api.downloadTo(url, offset, out) { written -> onProgress(offset + written) }
                }
            } catch (e: RangeNotHonoredException) {
                dest.delete()
                if (attempt > 4) throw e
                continue
            }
            if (dest.length() != expectedSize) {
                dest.delete()
                if (attempt > 4) throw IOException("Part size mismatch after $attempt attempts")
                continue
            }
            if (!Hashing.sha256(dest).equals(expectedSha256, true)) {
                dest.delete()
                if (attempt > 4) throw IOException("Part checksum mismatch after $attempt attempts")
                continue
            }
            return
        }
    }

    companion object {
        const val ASSEMBLED = "reassembled.bin"
    }
}
