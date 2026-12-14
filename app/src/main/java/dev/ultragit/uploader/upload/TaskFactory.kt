package dev.ultragit.uploader.upload

import dev.ultragit.uploader.core.Destination
import dev.ultragit.uploader.core.PartStatus
import dev.ultragit.uploader.core.SourceFile
import dev.ultragit.uploader.core.StrategyReason
import dev.ultragit.uploader.core.StrategySelector
import dev.ultragit.uploader.core.TaskStatus
import dev.ultragit.uploader.core.UploadStrategy
import dev.ultragit.uploader.data.db.PartEntity
import dev.ultragit.uploader.data.db.UploadTaskEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Builds the queue rows for one picked file.
 *
 * Providers such as browsers and archive apps often return a document without a size. Those picks
 * become a provisional AUTO task: the engine opens the file, learns the real size and re-plans,
 * instead of the file disappearing from the queue.
 */
object TaskFactory {

    data class Planned(val task: UploadTaskEntity, val parts: List<PartEntity>)

    fun create(
        file: SourceFile,
        destination: Destination,
        requested: UploadStrategy,
        manualPartSize: Long?,
        preferLfs: Boolean,
        commitMessage: String?,
        now: Long,
        unpackArchives: Boolean = false
    ): Planned {
        val plan = if (file.size > 0L) {
            StrategySelector.select(
                size = file.size,
                requested = requested,
                preferLfs = preferLfs,
                releaseRequested = !destination.releaseTag.isNullOrBlank(),
                manualPartSize = manualPartSize,
                fileName = file.displayName,
                unpackArchives = unpackArchives
            )
        } else {
            null
        }
        val strategy = plan?.strategy
            ?: requested.takeIf { it != UploadStrategy.AUTO }
            ?: UploadStrategy.AUTO
        val reason = plan?.reason ?: StrategyReason.SIZE_UNKNOWN
        val parts = plan?.let { StrategySelector.withNames(it, file.displayName).parts } ?: emptyList()
        val id = UUID.randomUUID().toString()
        val tag = destination.releaseTag?.takeIf { it.isNotBlank() }
            ?: if (strategy.isReleaseFamily) defaultTag(now) else null

        val task = UploadTaskEntity(
            id = id,
            createdAt = now,
            updatedAt = now,
            fileName = file.displayName,
            sourceUri = file.uri,
            fileSize = file.size.coerceAtLeast(0L),
            mimeType = file.mimeType,
            strategy = strategy.name,
            strategyReason = reason.name,
            owner = destination.owner,
            repo = destination.repo,
            branch = destination.branch,
            releaseTag = tag,
            remotePath = destination.path.ifBlank { file.displayName },
            partSize = plan?.chunkSize ?: manualPartSize ?: 0L,
            totalParts = parts.size,
            status = TaskStatus.QUEUED.name,
            commitMessage = commitMessage
        )

        val partEntities = parts.map { spec ->
            PartEntity(
                taskId = id,
                idx = spec.index,
                name = spec.name,
                offset = spec.offset,
                size = spec.size,
                sha256 = null,
                status = PartStatus.PENDING.name
            )
        }
        return Planned(task, partEntities)
    }

    fun defaultTag(now: Long = System.currentTimeMillis()): String =
        "ultragit-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(now))
}
