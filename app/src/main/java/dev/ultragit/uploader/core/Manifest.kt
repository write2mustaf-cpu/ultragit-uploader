package dev.ultragit.uploader.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ManifestPart(
    val index: Int,
    val name: String,
    val size: Long,
    val sha256: String,
    @SerialName("release_asset_id") val releaseAssetId: Long? = null
)

/**
 * Self-describing sidecar published next to the parts. It lets anyone (including this app) verify
 * and reassemble the original file byte-for-byte, long after the upload session is gone.
 */
@Serializable
data class UploadManifest(
    @SerialName("format_version") val formatVersion: Int = 1,
    val tool: String = "ultra-git-uploader",
    val toolVersion: String = "1.0.0",
    @SerialName("original_name") val originalName: String,
    val size: Long,
    val sha256: String,
    @SerialName("part_size") val partSize: Long,
    @SerialName("part_count") val partCount: Int,
    val parts: List<ManifestPart>,
    @SerialName("created_at") val createdAt: Long,
    val repository: String? = null,
    val tag: String? = null
) {
    fun validate(): List<String> {
        val errors = mutableListOf<String>()
        if (formatVersion != 1) errors += "Unsupported manifest version $formatVersion"
        if (parts.size != partCount) errors += "part_count=$partCount but ${parts.size} parts listed"
        if (parts.sumOf { it.size } != size) errors += "Part sizes do not add up to $size"
        parts.forEachIndexed { i, p ->
            if (p.index != i) errors += "Part at position $i has index ${p.index}"
            if (p.size <= 0) errors += "Part ${p.name} has non-positive size"
            if (p.sha256.length != 64) errors += "Part ${p.name} has an invalid SHA-256"
        }
        if (size > 0 && parts.isEmpty()) errors += "No parts listed"
        return errors
    }

    fun isValid(): Boolean = validate().isEmpty()

    companion object {
        const val ASSET_SUFFIX = ".ultragit-manifest.json"

        val json = Json {
            prettyPrint = true
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
        }

        fun manifestAssetName(originalName: String): String = "$originalName$ASSET_SUFFIX"

        fun encode(manifest: UploadManifest): String = json.encodeToString(serializer(), manifest)

        fun decode(text: String): UploadManifest = json.decodeFromString(serializer(), text)

        fun build(
            originalName: String,
            hash: HashResult,
            strategy: UploadStrategy,
            destination: Destination,
            toolVersion: String = "1.0.0"
        ): UploadManifest = UploadManifest(
            toolVersion = toolVersion,
            originalName = originalName,
            size = hash.parts.sumOf { it.size },
            sha256 = hash.fileSha256,
            partSize = hash.parts.maxOfOrNull { it.size } ?: 0L,
            partCount = hash.parts.size,
            parts = hash.parts.map {
                ManifestPart(index = it.index, name = it.name, size = it.size, sha256 = it.sha256 ?: "")
            },
            createdAt = System.currentTimeMillis(),
            repository = destination.fullName,
            tag = destination.releaseTag
        )
    }
}

/**
 * Disk space a restore needs before it starts: every part once, plus room for the reassembled file
 * while the last part is still on disk.
 */
object RestoreSpace {
    fun required(size: Long, largestPart: Long): Long = size + largestPart + MARGIN

    fun enough(size: Long, largestPart: Long, available: Long): Boolean =
        available >= required(size, largestPart)

    const val MARGIN: Long = 64L * 1024 * 1024
}

/** Concatenates verified parts into a single output file. */
object Reassembler {
    private const val BUFFER = 256 * 1024

    data class Result(val outputSize: Long, val sha256: String, val verified: Boolean)

    /**
     * @param onPartConsumed called once a part has been appended in full, so a caller restoring a
     * 50 GB file can delete it and keep the peak disk cost near one copy instead of two.
     */
    fun reassemble(
        parts: List<Pair<ManifestPart, java.io.File>>,
        output: java.io.File,
        expectedSha256: String? = null,
        onProgress: (written: Long, total: Long) -> Unit = { _, _ -> },
        onPartConsumed: ((java.io.File) -> Unit)? = null
    ): Result {
        val total = parts.sumOf { it.first.size }
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        var written = 0L
        output.parentFile?.mkdirs()
        java.io.FileOutputStream(output).use { out ->
            for ((spec, file) in parts) {
                if (file.length() != spec.size) {
                    throw java.io.IOException("Part ${spec.name} has size ${file.length()}, expected ${spec.size}")
                }
                file.inputStream().use { input ->
                    val buffer = ByteArray(BUFFER)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        digest.update(buffer, 0, read)
                        out.write(buffer, 0, read)
                        written += read
                        onProgress(written, total)
                    }
                }
                onPartConsumed?.invoke(file)
            }
        }
        val sha = Hashing.hex(digest.digest())
        return Result(written, sha, expectedSha256 == null || expectedSha256 == sha)
    }

    /** Appends one part to an open output stream, feeding [digest] as it copies. */
    fun appendPart(
        spec: ManifestPart,
        file: java.io.File,
        out: java.io.OutputStream,
        digest: java.security.MessageDigest,
        onProgress: (Long) -> Unit = {}
    ) {
        if (file.length() != spec.size) {
            throw java.io.IOException("Part ${spec.name} has size ${file.length()}, expected ${spec.size}")
        }
        var copied = 0L
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read == 0) continue
                digest.update(buffer, 0, read)
                out.write(buffer, 0, read)
                copied += read
                onProgress(copied)
            }
        }
    }

    /** Feeds an existing prefix back into [digest] when a restore resumes mid-file. */
    fun hashInto(file: java.io.File, digest: java.security.MessageDigest, limit: Long, onProgress: (Long) -> Unit = {}) {
        var read = 0L
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER)
            while (read < limit) {
                val n = input.read(buffer, 0, minOf(buffer.size.toLong(), limit - read).toInt())
                if (n < 0) break
                digest.update(buffer, 0, n)
                read += n
                onProgress(read)
            }
        }
        if (read != limit) throw java.io.IOException("Assembled file is $read bytes, journal says $limit")
    }
}
