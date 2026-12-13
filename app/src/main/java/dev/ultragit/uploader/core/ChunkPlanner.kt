package dev.ultragit.uploader.core

import java.io.InputStream
import java.security.MessageDigest
import kotlin.math.ceil

object ChunkPlanner {
    fun partCount(size: Long, chunkSize: Long): Int {
        if (size <= 0L) return 0
        require(chunkSize > 0) { "chunkSize must be positive" }
        return ceil(size.toDouble() / chunkSize.toDouble()).toInt()
    }

    fun plan(size: Long, chunkSize: Long, baseName: String): List<PartSpec> {
        if (size <= 0L) return emptyList()
        val effective = chunkSize.coerceIn(1L, GitHubLimits.SAFE_PART_LIMIT)
        val count = partCount(size, effective)
        val width = maxOf(3, count.toString().length)
        return (0 until count).map { index ->
            val offset = index.toLong() * effective
            val length = minOf(effective, size - offset)
            PartSpec(
                index = index,
                name = if (count == 1) baseName
                else "$baseName.part" + (index + 1).toString().padStart(width, '0'),
                offset = offset,
                size = length
            )
        }
    }

    /** Chooses a part size that keeps every part below the release asset limit. */
    fun autoChunkSize(size: Long, preferred: Long = GitHubLimits.DEFAULT_PART_SIZE): Long {
        if (size <= GitHubLimits.SAFE_PART_LIMIT) return size.coerceAtLeast(1)
        val target = preferred.coerceIn(GitHubLimits.MIN_PART_SIZE, GitHubLimits.SAFE_PART_LIMIT)
        return target
    }
}

data class HashResult(
    val fileSha256: String,
    val gitBlobSha1: String,
    val parts: List<PartSpec>,
    val bytesHashed: Long
)

object FileHasher {
    private const val BUFFER = 256 * 1024

    /**
     * Single sequential pass that produces the SHA-256 of the whole file, its git blob id and the
     * SHA-256 of every part. Nothing is buffered in memory beyond one read buffer.
     */
    fun hashParts(
        source: RandomAccessSource,
        parts: List<PartSpec>,
        onProgress: (bytesHashed: Long, total: Long) -> Unit = { _, _ -> }
    ): HashResult {
        val fileDigest = MessageDigest.getInstance("SHA-256")
        val gitDigest = MessageDigest.getInstance("SHA-1")
        gitDigest.update("blob ${source.size}\u0000".toByteArray(Charsets.US_ASCII))

        val partDigests = parts.map { MessageDigest.getInstance("SHA-256") }
        val buffer = ByteArray(BUFFER)
        var partIndex = 0
        var consumedInPart = 0L
        var hashed = 0L

        source.openStream(0, source.size).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read == 0) continue
                fileDigest.update(buffer, 0, read)
                gitDigest.update(buffer, 0, read)
                var offset = 0
                while (offset < read) {
                    val part = parts.getOrNull(partIndex) ?: break
                    val room = (part.size - consumedInPart).toInt()
                    val chunk = minOf(room, read - offset)
                    partDigests[partIndex].update(buffer, offset, chunk)
                    consumedInPart += chunk
                    offset += chunk
                    if (consumedInPart >= part.size) {
                        partIndex++
                        consumedInPart = 0
                    }
                }
                hashed += read
                onProgress(hashed, source.size)
            }
        }

        val hashedParts = parts.mapIndexed { index, part ->
            part.copy(sha256 = Hashing.hex(partDigests[index].digest()))
        }
        return HashResult(
            fileSha256 = Hashing.hex(fileDigest.digest()),
            gitBlobSha1 = Hashing.hex(gitDigest.digest()),
            parts = hashedParts,
            bytesHashed = hashed
        )
    }

    fun hashStream(input: InputStream): String = Hashing.sha256(input)
}
