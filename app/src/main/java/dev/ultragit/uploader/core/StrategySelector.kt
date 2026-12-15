package dev.ultragit.uploader.core

/**
 * Picks the cheapest transport that GitHub can actually accept for a given size. Every decision
 * comes with a [StrategyReason] so the UI can explain it instead of acting like a black box.
 */
object StrategySelector {

    fun select(
        size: Long,
        requested: UploadStrategy = UploadStrategy.AUTO,
        preferLfs: Boolean = false,
        releaseRequested: Boolean = false,
        manualPartSize: Long? = null,
        fileName: String = "",
        unpackArchives: Boolean = false
    ): UploadPlan {
        require(size > 0) { "Cannot plan an empty file" }
        val partSize = manualPartSize?.coerceIn(GitHubLimits.MIN_PART_SIZE, GitHubLimits.SAFE_PART_LIMIT)

        if (requested != UploadStrategy.AUTO) {
            return userChoice(size, requested, partSize)
        }

        // A ZIP that fits the unpacking budget lands as files; a bigger one is stored as one blob so
        // a 3 GB archive never turns into a failed task.
        if (unpackArchives && FileKinds.isZip(fileName) && size <= ArchiveLimits.MAX_TOTAL_BYTES) {
            return single(size, UploadStrategy.REPO_TREE, StrategyReason.EXTRACTED_ARCHIVE)
        }

        if (releaseRequested) {
            return releasePlan(size, partSize, StrategyReason.RELEASE_REQUESTED)
        }

        if (size <= GitHubLimits.REPO_API_SAFE_LIMIT) {
            return single(size, UploadStrategy.REPO_COMMIT, StrategyReason.FITS_REPO_LIMIT)
        }

        if (preferLfs && size <= GitHubLimits.LFS_OBJECT_LIMIT) {
            return single(size, UploadStrategy.LFS, StrategyReason.LFS_PREFERRED)
        }

        if (size <= GitHubLimits.REPO_FILE_LIMIT) {
            // A commit is still possible, but the base64 body would be far beyond a sane API call.
            return releasePlan(size, partSize, StrategyReason.EXCEEDS_API_PAYLOAD)
        }

        if (preferLfs && size > GitHubLimits.LFS_OBJECT_LIMIT) {
            return releasePlan(size, partSize, StrategyReason.EXCEEDS_LFS_LIMIT)
        }

        return releasePlan(size, partSize, StrategyReason.EXCEEDS_REPO_LIMIT)
    }

    private fun userChoice(size: Long, requested: UploadStrategy, partSize: Long?): UploadPlan = when (requested) {
        // A manual choice still has to fit the transport: streaming 2 GB into a blob endpoint that
        // rejects anything above 100 MiB only wastes the user's data before failing.
        UploadStrategy.REPO_COMMIT -> if (size <= GitHubLimits.REPO_FILE_LIMIT) {
            single(size, UploadStrategy.REPO_COMMIT, StrategyReason.USER_CHOSEN)
        } else {
            releasePlan(size, partSize, StrategyReason.EXCEEDS_REPO_LIMIT)
        }
        UploadStrategy.LFS -> if (size <= GitHubLimits.LFS_OBJECT_LIMIT) {
            single(size, UploadStrategy.LFS, StrategyReason.USER_CHOSEN)
        } else {
            releasePlan(size, partSize, StrategyReason.EXCEEDS_LFS_LIMIT)
        }
        UploadStrategy.RELEASE_ASSET -> releasePlan(size, partSize, StrategyReason.USER_CHOSEN)
        UploadStrategy.CHUNKED_RELEASE -> releasePlan(size, partSize, StrategyReason.USER_CHOSEN)
        UploadStrategy.REPO_TREE -> if (size <= GitHubLimits.REPO_FILE_LIMIT) {
            single(size, UploadStrategy.REPO_TREE, StrategyReason.EXTRACTED_ARCHIVE)
        } else {
            releasePlan(size, partSize, StrategyReason.EXCEEDS_REPO_LIMIT)
        }
        UploadStrategy.AUTO -> releasePlan(size, partSize, StrategyReason.EXCEEDS_REPO_LIMIT)
    }

    private fun single(size: Long, strategy: UploadStrategy, reason: StrategyReason) = UploadPlan(
        strategy = strategy,
        chunkSize = size,
        parts = listOf(PartSpec(index = 0, name = "file", offset = 0, size = size)),
        reason = reason
    )

    private fun releasePlan(size: Long, manualPartSize: Long?, reason: StrategyReason): UploadPlan {
        val partSize = when {
            manualPartSize != null -> manualPartSize
            size <= GitHubLimits.SAFE_PART_LIMIT -> size
            else -> ChunkPlanner.autoChunkSize(size)
        }
        val chunked = partSize < size
        return UploadPlan(
            strategy = if (chunked) UploadStrategy.CHUNKED_RELEASE else UploadStrategy.RELEASE_ASSET,
            chunkSize = partSize,
            parts = ChunkPlanner.plan(size, partSize, "file"),
            reason = reason
        )
    }

    /** Re-plans the parts once the real file name is known. */
    fun withNames(plan: UploadPlan, fileName: String): UploadPlan =
        plan.copy(parts = ChunkPlanner.plan(plan.parts.sumOf { it.size }, plan.chunkSize, fileName))

    /** Explains whether a strategy can physically work for [size]. */
    fun isFeasible(strategy: UploadStrategy, size: Long): Boolean = when (strategy) {
        UploadStrategy.REPO_COMMIT -> size <= GitHubLimits.REPO_FILE_LIMIT
        UploadStrategy.LFS -> size <= GitHubLimits.LFS_OBJECT_LIMIT
        UploadStrategy.RELEASE_ASSET -> size <= GitHubLimits.SAFE_PART_LIMIT
        UploadStrategy.REPO_TREE -> true
        UploadStrategy.CHUNKED_RELEASE, UploadStrategy.AUTO -> true
    }
}
