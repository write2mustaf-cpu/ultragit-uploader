package dev.ultragit.uploader.core

/**
 * Upload transports supported by the engine. [AUTO] is resolved by [StrategySelector] before a
 * task is persisted, so persisted tasks always carry a concrete strategy.
 */
enum class UploadStrategy {
    AUTO,
    REPO_COMMIT,
    RELEASE_ASSET,
    LFS,
    CHUNKED_RELEASE,

    /** Unpacks a ZIP archive and commits every entry as its own file in the repository. */
    REPO_TREE;

    val isReleaseFamily: Boolean get() = this == RELEASE_ASSET || this == CHUNKED_RELEASE

    /** Strategies that write into a branch and therefore need that branch to exist. */
    val needsBranch: Boolean get() = this == REPO_COMMIT || this == REPO_TREE || this == LFS
}

enum class TaskStatus {
    QUEUED,
    PREPARING,
    HASHING,
    UPLOADING,
    PAUSED,
    VERIFYING,
    COMPLETED,
    FAILED,
    CANCELED;

    val isTerminal: Boolean get() = this == COMPLETED || this == FAILED || this == CANCELED
    val isActive: Boolean get() = this == PREPARING || this == HASHING || this == UPLOADING || this == VERIFYING
}

enum class PartStatus { PENDING, UPLOADING, UPLOADED, VERIFIED, FAILED }

/** Why the selector picked a strategy. Mapped to a localized explanation in the UI layer. */
enum class StrategyReason {
    FITS_REPO_LIMIT,
    EXCEEDS_REPO_LIMIT,
    EXCEEDS_RELEASE_LIMIT,
    /** Between the safe API payload and the repository file limit: a commit would need a huge base64 body. */
    EXCEEDS_API_PAYLOAD,
    LFS_PREFERRED,
    EXCEEDS_LFS_LIMIT,
    RELEASE_REQUESTED,
    USER_CHOSEN,
    /** The provider did not report a size; the plan is chosen after the first read. */
    SIZE_UNKNOWN,

    /** A ZIP archive the user asked to unpack into the repository instead of storing as one blob. */
    EXTRACTED_ARCHIVE
}

data class Destination(
    val owner: String,
    val repo: String,
    val branch: String = "main",
    val releaseTag: String? = null,
    val path: String = ""
) {
    val fullName: String get() = "$owner/$repo"
}

data class SourceFile(
    val uri: String,
    val displayName: String,
    val size: Long,
    val mimeType: String? = null,
    val lastModified: Long = 0L
)

data class PartSpec(
    val index: Int,
    val name: String,
    val offset: Long,
    val size: Long,
    val sha256: String? = null,
    val gitBlobSha1: String? = null
)

data class UploadPlan(
    val strategy: UploadStrategy,
    val chunkSize: Long,
    val parts: List<PartSpec>,
    val reason: StrategyReason
)

/** Published hard limits of the GitHub platform. Never treat these as app limitations. */
object GitHubLimits {
    /** Files pushed through the Git Data/Contents API must stay below 100 MiB. */
    const val REPO_FILE_LIMIT = 100L * 1024 * 1024
    /** Recommended maximum for a single API call payload (base64 inflates by ~33%). */
    const val REPO_API_SAFE_LIMIT = 50L * 1024 * 1024
    /** Release assets are capped at 2 GiB each. */
    const val RELEASE_ASSET_LIMIT = 2L * 1024 * 1024 * 1024
    /** LFS objects on github.com are capped at 2 GB per object. */
    const val LFS_OBJECT_LIMIT = 2L * 1024 * 1024 * 1024
    /** A part must stay clearly below the asset limit to leave room for protocol overhead. */
    const val SAFE_PART_LIMIT = RELEASE_ASSET_LIMIT - 64L * 1024 * 1024
    /** 512 MiB keeps a dropped connection from wasting more than half a gigabyte per part. */
    const val DEFAULT_PART_SIZE = 512L * 1024 * 1024
    const val MIN_PART_SIZE = 8L * 1024 * 1024
}

/** Bounds for unpacking an archive into a repository commit. */
object ArchiveLimits {
    /** A commit with more entries than this is slower than just storing the archive. */
    const val MAX_ENTRIES = 400
    /** One blob must stay below the base64 API payload limit. */
    const val MAX_ENTRY_BYTES = 45L * 1024 * 1024
    /** Total uncompressed size accepted before the task is refused. */
    const val MAX_TOTAL_BYTES = 300L * 1024 * 1024
}
