package dev.ultragit.uploader.upload

import android.content.Context
import dev.ultragit.uploader.core.Hashing
import dev.ultragit.uploader.core.ManifestPart
import dev.ultragit.uploader.R
import dev.ultragit.uploader.core.Formatting
import dev.ultragit.uploader.core.Reassembler
import dev.ultragit.uploader.core.RestoreSpace
import dev.ultragit.uploader.core.SpeedLimiter
import dev.ultragit.uploader.core.UploadManifest
import dev.ultragit.uploader.net.GhRelease
import dev.ultragit.uploader.net.GitHubApi
import dev.ultragit.uploader.net.RangeNotHonoredException
import dev.ultragit.uploader.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

/**
 * Downloads a release's parts, checks every SHA-256 against the manifest, reassembles the original
 * file byte-for-byte and only then writes it to the user-selected destination.
 */
class ReleaseRestoreService(
    private val context: Context,
    private val apiFactory: () -> GitHubApi,
    private val logger: AppLogger,
    private val limiter: SpeedLimiter
) {
    data class Progress(val phase: String, val done: Long, val total: Long, val message: String? = null)

    suspend fun restoreAndWrite(
        owner: String,
        repo: String,
        release: GhRelease,
        output: OutputStream,
        onProgress: (Progress) -> Unit
    ): UploadManifest = withContext(Dispatchers.IO) {
        val api = apiFactory()
        val assets = api.listAssets(owner, repo, release.id)
        val manifestAsset = assets.firstOrNull { it.name.endsWith(UploadManifest.ASSET_SUFFIX) }
            ?: throw IOException("NO_MANIFEST")
        val manifest = readManifest(api, manifestAsset)
        val errors = manifest.validate()
        if (errors.isNotEmpty()) throw IOException(errors.joinToString("; "))

        val byName = assets.associateBy { it.name }
        val workDir = File(context.cacheDir, "restore/${release.id}").apply { mkdirs() }
        val largestPart = manifest.parts.maxOfOrNull { it.size } ?: 0L
        val available = workDir.usableSpace
        if (!RestoreSpace.enough(manifest.size, largestPart, available)) {
            throw IOException(
                context.getString(
                    R.string.err_restore_no_space,
                    Formatting.bytes(RestoreSpace.required(manifest.size, largestPart)),
                    Formatting.bytes(available)
                )
            )
        }
        try {
            val partFiles = mutableListOf<Pair<ManifestPart, File>>()
            var downloaded = 0L
            for (part in manifest.parts) {
                val asset = byName[part.name] ?: throw IOException("Missing part ${part.name}")
                val url = asset.url ?: asset.downloadUrl ?: throw IOException("Part ${part.name} has no download URL")
                val dest = File(workDir, part.name)
                downloadVerified(api, url, dest, part.size, part.sha256) { written ->
                    onProgress(Progress("download", downloaded + written, manifest.size, part.name))
                }
                downloaded += part.size
                partFiles += part to dest
                onProgress(Progress("download", downloaded, manifest.size, part.name))
            }

            onProgress(Progress("reassemble", 0, manifest.size, null))
            val reassembled = File(workDir, "reassembled.bin")
            val result = Reassembler.reassemble(
                partFiles,
                reassembled,
                manifest.sha256,
                onProgress = { written, total -> onProgress(Progress("reassemble", written, total, null)) },
                onPartConsumed = { part -> part.delete() }
            )
            if (!result.verified) {
                throw IOException("Reassembled SHA-256 does not match the manifest")
            }

            onProgress(Progress("write", 0, manifest.size, null))
            reassembled.inputStream().use { input -> input.copyTo(output, 256 * 1024) }
            onProgress(Progress("done", manifest.size, manifest.size, null))
            logger.info("restore", "Restored ${manifest.originalName} (${manifest.size} bytes) and verified SHA-256")
            manifest
        } finally {
            workDir.deleteRecursively()
        }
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
}
