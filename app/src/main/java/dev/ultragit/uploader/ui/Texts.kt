package dev.ultragit.uploader.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import dev.ultragit.uploader.R
import dev.ultragit.uploader.core.StrategyReason
import dev.ultragit.uploader.core.UploadStrategy
import dev.ultragit.uploader.ui.theme.Amber
import dev.ultragit.uploader.ui.theme.Emerald
import dev.ultragit.uploader.ui.theme.Indigo
import dev.ultragit.uploader.ui.theme.Rose
import dev.ultragit.uploader.ui.theme.Sky
import dev.ultragit.uploader.ui.theme.Teal
import dev.ultragit.uploader.ui.theme.Violet

@Composable
fun statusText(status: String): String = stringResource(
    when (status) {
        "QUEUED" -> R.string.status_queued
        "PREPARING" -> R.string.status_preparing
        "HASHING" -> R.string.status_hashing
        "UPLOADING" -> R.string.status_uploading
        "PAUSED" -> R.string.status_paused
        "VERIFYING" -> R.string.status_verifying
        "COMPLETED" -> R.string.status_completed
        "FAILED" -> R.string.status_failed
        "CANCELED" -> R.string.status_canceled
        else -> R.string.unknown
    }
)

fun statusColor(status: String): Color = when (status) {
    "COMPLETED" -> Emerald
    "FAILED" -> Rose
    "PAUSED" -> Amber
    "UPLOADING", "HASHING", "VERIFYING", "PREPARING" -> Sky
    "CANCELED" -> Color(0xFF94A3B8)
    else -> Indigo
}

@Composable
fun strategyText(strategy: UploadStrategy): String = stringResource(
    when (strategy) {
        UploadStrategy.AUTO -> R.string.strategy_auto
        UploadStrategy.REPO_COMMIT -> R.string.strategy_repo
        UploadStrategy.RELEASE_ASSET -> R.string.strategy_release
        UploadStrategy.LFS -> R.string.strategy_lfs
        UploadStrategy.CHUNKED_RELEASE -> R.string.strategy_chunked
        UploadStrategy.REPO_TREE -> R.string.strategy_tree
    }
)

@Composable
fun strategyText(strategy: String): String =
    strategyText(runCatching { UploadStrategy.valueOf(strategy) }.getOrDefault(UploadStrategy.AUTO))

@Composable
fun reasonText(reason: String): String {
    val value = runCatching { StrategyReason.valueOf(reason) }.getOrDefault(StrategyReason.USER_CHOSEN)
    return stringResource(
        when (value) {
            StrategyReason.FITS_REPO_LIMIT -> R.string.reason_fits_repo_limit
            StrategyReason.EXCEEDS_REPO_LIMIT -> R.string.reason_exceeds_repo_limit
            StrategyReason.EXCEEDS_RELEASE_LIMIT -> R.string.reason_exceeds_release_limit
            StrategyReason.EXCEEDS_API_PAYLOAD -> R.string.reason_exceeds_api_payload
            StrategyReason.LFS_PREFERRED -> R.string.reason_lfs_preferred
            StrategyReason.EXCEEDS_LFS_LIMIT -> R.string.reason_exceeds_lfs_limit
            StrategyReason.RELEASE_REQUESTED -> R.string.reason_release_requested
            StrategyReason.USER_CHOSEN -> R.string.reason_user_chosen
            StrategyReason.SIZE_UNKNOWN -> R.string.reason_size_unknown
            StrategyReason.EXTRACTED_ARCHIVE -> R.string.reason_extracted_archive
        }
    )
}

@Composable
fun errorText(code: String?): String {
    if (code.isNullOrBlank()) return ""
    return when {
        code == "AUTH_INVALID" -> stringResource(R.string.err_auth)
        code == "AUTH_NO_ACCESS" -> stringResource(R.string.err_no_access)
        code == "AUTH_REQUIRED" -> stringResource(R.string.auth_required)
        code == "RATE_LIMIT" -> stringResource(R.string.err_rate_limit)
        code == "ERR_OOM" -> stringResource(R.string.err_out_of_memory)
        code == "WAITING_NETWORK" -> stringResource(R.string.waiting_network)
        code == "NO_MANIFEST" -> stringResource(R.string.manifest_missing)
        code == "MANIFEST_MISSING" -> stringResource(R.string.manifest_missing)
        code == "EMPTY_FOLDER" -> stringResource(R.string.select_folder_empty)
        code == "NO_FILES" -> stringResource(R.string.no_files)
        code == "NO_DESTINATION" -> stringResource(R.string.destination_required)
        code == "TAG_REQUIRED" -> stringResource(R.string.tag_required)
        code == "SIGNED_IN" -> stringResource(R.string.auth_ok)
        code == "RESTORED" -> stringResource(R.string.restored)
        code.startsWith("VERIFIED:") -> stringResource(R.string.verify_ok)
        code.startsWith("QUEUED:") -> stringResource(R.string.upload_started, code.substringAfter(':').toIntOrNull() ?: 0)
        code.startsWith("FILES_FOUND:") -> stringResource(R.string.folder_files_found, code.substringAfter(':').toIntOrNull() ?: 0)
        code.startsWith("RATE_LIMIT:") -> stringResource(R.string.err_rate_limit)
        else -> code
    }
}

fun strategyTint(strategy: UploadStrategy): Color = when (strategy) {
    UploadStrategy.REPO_COMMIT -> Teal
    UploadStrategy.RELEASE_ASSET -> Sky
    UploadStrategy.CHUNKED_RELEASE -> Violet
    UploadStrategy.LFS -> Indigo
    UploadStrategy.REPO_TREE -> Teal
    UploadStrategy.AUTO -> Amber
}

/** Non-composable resolver so snackbars and notifications can share the same wording. */
fun messageText(context: android.content.Context, code: String?): String {
    if (code.isNullOrBlank()) return ""
    return when {
        code == "AUTH_INVALID" -> context.getString(R.string.err_auth)
        code == "AUTH_NO_ACCESS" -> context.getString(R.string.err_no_access)
        code == "AUTH_REQUIRED" -> context.getString(R.string.auth_required)
        code == "RATE_LIMIT" -> context.getString(R.string.err_rate_limit)
        code == "ERR_OOM" -> context.getString(R.string.err_out_of_memory)
        code == "WAITING_NETWORK" -> context.getString(R.string.waiting_network)
        code == "NO_MANIFEST" || code == "MANIFEST_MISSING" -> context.getString(R.string.manifest_missing)
        code == "EMPTY_FOLDER" -> context.getString(R.string.select_folder_empty)
        code == "NO_FILES" -> context.getString(R.string.no_files)
        code == "NO_DESTINATION" -> context.getString(R.string.destination_required)
        code == "TAG_REQUIRED" -> context.getString(R.string.tag_required)
        code == "SIGNED_IN" -> context.getString(R.string.auth_ok)
        code == "RESTORED" -> context.getString(R.string.restored)
        code == "SHIZUKU_DENIED" -> context.getString(R.string.shizuku_denied)
        code == "REPO_CREATED" -> context.getString(R.string.repo_created)
        code == "RELEASE_CREATED" -> context.getString(R.string.create_release)
        code == "RELEASE_DELETED" -> context.getString(R.string.delete_release)
        code == "ASSET_DELETED" -> context.getString(R.string.delete_asset)
        code.startsWith("VERIFIED:") -> context.getString(R.string.verify_ok)
        code.startsWith("QUEUED:") -> context.getString(
            R.string.upload_started,
            code.substringAfter(':').toIntOrNull() ?: 0
        )
        code.startsWith("FILES_FOUND:") -> context.getString(
            R.string.folder_files_found,
            code.substringAfter(':').toIntOrNull() ?: 0
        )
        code.startsWith("RATE_LIMIT:") -> context.getString(R.string.err_rate_limit)
        else -> code
    }
}
