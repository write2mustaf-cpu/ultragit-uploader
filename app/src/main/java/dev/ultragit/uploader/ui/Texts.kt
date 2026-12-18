package dev.ultragit.uploader.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import dev.ultragit.uploader.R
import dev.ultragit.uploader.ai.AiFailure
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
    "CANCELED" -> Indigo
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
    val (key, detail) = splitCode(code)
    return when {
        key == "AUTH_INVALID" -> stringResource(R.string.err_auth)
        key == "AUTH_NO_ACCESS" || key == "TOKEN_SCOPE" -> withDetail(stringResource(R.string.err_no_access), detail)
        key == "AUTH_REQUIRED" -> stringResource(R.string.auth_required)
        key == "SSO_REQUIRED" -> withDetail(stringResource(R.string.err_sso), detail)
        key == "RATE_LIMIT" -> stringResource(R.string.err_rate_limit)
        key == "ERR_OOM" -> stringResource(R.string.err_out_of_memory)
        key == "WAITING_NETWORK" -> stringResource(R.string.waiting_network)
        key == "WAITING_CONNECTION" -> stringResource(R.string.waiting_connection)
        key == "NETWORK" -> stringResource(R.string.err_network, detail ?: "")
        key == "NOT_FOUND" -> withDetail(stringResource(R.string.err_not_found), detail)
        key == "NO_FILE_ACCESS" -> withDetail(stringResource(R.string.err_no_file_access), detail)
        key == "TOO_LARGE" -> stringResource(R.string.err_payload_too_large)
        key == "REJECTED" -> stringResource(R.string.err_rejected, detail ?: "")
        key == "SERVER" -> stringResource(R.string.err_server)
        key == "LOCALIZED" -> detail ?: ""
        key == "NO_MANIFEST" -> stringResource(R.string.manifest_missing)
        key == "MANIFEST_MISSING" -> stringResource(R.string.manifest_missing)
        key == "EMPTY_FOLDER" -> stringResource(R.string.select_folder_empty)
        key == "NO_FILES" -> stringResource(R.string.no_files)
        key == "NO_DESTINATION" -> stringResource(R.string.destination_required)
        key == "TAG_REQUIRED" -> stringResource(R.string.tag_required)
        key.startsWith("SIGNED_IN") -> {
            val login = key.substringAfter(':', "").ifBlank { null }
            if (login != null) stringResource(R.string.auth_ok, login) else stringResource(R.string.auth_required)
        }
        key == "AI_APPLIED" -> stringResource(R.string.ai_applied)
        key == "RESTORED" -> stringResource(R.string.restored)
        key.startsWith("VERIFIED:") -> stringResource(R.string.verify_ok)
        key.startsWith("QUEUED:") -> stringResource(R.string.upload_started, key.substringAfter(':').toIntOrNull() ?: 0)
        key.startsWith("FILES_FOUND:") -> stringResource(R.string.folder_files_found, key.substringAfter(':').toIntOrNull() ?: 0)
        key.startsWith("SHARED_ADDED:") -> stringResource(R.string.share_added, key.substringAfter(':').toIntOrNull() ?: 0)
        key == "SHARE_FAILED" -> stringResource(R.string.share_failed)
        key == "REPO_CREATED" -> stringResource(R.string.repo_created)
        key == "RELEASE_CREATED" -> stringResource(R.string.release_created)
        key == "RELEASE_DELETED" -> stringResource(R.string.release_deleted)
        key == "ASSET_DELETED" -> stringResource(R.string.asset_deleted)
        key.startsWith("FILE_DELETED:") -> stringResource(R.string.file_deleted, key.substringAfter(':'))
        key.startsWith("FOLDER_DELETED:") ->
            stringResource(R.string.folder_deleted, key.substringAfter(':').toIntOrNull() ?: 0)
        key.startsWith("RENAMED:") -> stringResource(R.string.renamed, key.substringAfterLast(':'))
        key.startsWith("SELECTION_DELETED:") ->
            stringResource(R.string.selection_deleted, key.substringAfter(':').toIntOrNull() ?: 0)
        key.startsWith("MOVED:") -> movedText(
            key.substringAfter(':').substringBefore('|').toIntOrNull() ?: 0,
            key.substringAfter('|', "")
        )
        key.startsWith("RATE_LIMIT:") -> stringResource(R.string.err_rate_limit)
        else -> code
    }
}

@Composable
private fun movedText(count: Int, dest: String): String = if (dest.isBlank()) {
    stringResource(R.string.moved_count_root, count)
} else {
    stringResource(R.string.moved_count, count, dest)
}

/** Every provider failure, worded once so the assistant screen and a snackbar agree. */
@Composable
fun aiFailureText(failure: AiFailure): String = stringResource(
    when (failure) {
        AiFailure.NO_KEY -> R.string.ai_err_no_key
        AiFailure.INVALID_KEY -> R.string.ai_err_invalid_key
        AiFailure.MODEL_NOT_FOUND -> R.string.ai_err_model
        AiFailure.RATE_LIMIT -> R.string.ai_err_rate
        AiFailure.QUOTA -> R.string.ai_err_quota
        AiFailure.BAD_URL -> R.string.ai_err_url
        AiFailure.BAD_REQUEST -> R.string.ai_err_bad_request
        AiFailure.PROVIDER_DOWN -> R.string.ai_err_down
        AiFailure.NETWORK -> R.string.ai_err_network
        AiFailure.BAD_RESPONSE -> R.string.ai_err_response
        AiFailure.LIMIT -> R.string.ai_err_limit
        AiFailure.CONFLICT -> R.string.ai_err_conflict
        AiFailure.GITHUB -> R.string.ai_err_github
        AiFailure.FILE_NOT_FOUND -> R.string.ai_err_file
        AiFailure.PATH_REQUIRED -> R.string.ai_err_path
    }
)

/** Editor failures are the four the GitHub and file calls can raise, worded by [aiFailureText]. */
val AiFailure.belongsToEditor: Boolean
    get() = this == AiFailure.CONFLICT || this == AiFailure.GITHUB ||
        this == AiFailure.FILE_NOT_FOUND || this == AiFailure.PATH_REQUIRED

fun strategyTint(strategy: UploadStrategy): Color = when (strategy) {
    UploadStrategy.REPO_COMMIT -> Teal
    UploadStrategy.RELEASE_ASSET -> Sky
    UploadStrategy.CHUNKED_RELEASE -> Violet
    UploadStrategy.LFS -> Indigo
    UploadStrategy.REPO_TREE -> Teal
    UploadStrategy.AUTO -> Amber
}

/** Splits `CODE|detail` without allocating when there is no detail. */
private fun splitCode(raw: String): Pair<String, String?> {
    val bar = raw.indexOf('|')
    return if (bar < 0) raw to null else raw.substring(0, bar) to raw.substring(bar + 1).takeIf { it.isNotBlank() }
}

/** GitHub's own sentence is kept next to the translated one: it names the exact refusal. */
private fun withDetail(base: String, detail: String?): String = if (detail == null) base else "$base · $detail"

/** Non-composable resolver so snackbars and notifications can share the same wording. */
fun messageText(context: android.content.Context, code: String?): String {
    if (code.isNullOrBlank()) return ""
    val (key, detail) = splitCode(code)
    return when {
        key == "AUTH_INVALID" -> context.getString(R.string.err_auth)
        key == "AUTH_NO_ACCESS" || key == "TOKEN_SCOPE" ->
            withDetail(context.getString(R.string.err_no_access), detail)
        key == "AUTH_REQUIRED" -> context.getString(R.string.auth_required)
        key == "VAULT_UNAVAILABLE" -> context.getString(R.string.err_vault_unavailable)
        key == "SSO_REQUIRED" -> withDetail(context.getString(R.string.err_sso), detail)
        key == "RATE_LIMIT" -> context.getString(R.string.err_rate_limit)
        key == "ERR_OOM" -> context.getString(R.string.err_out_of_memory)
        key == "WAITING_NETWORK" -> context.getString(R.string.waiting_network)
        key == "WAITING_CONNECTION" -> context.getString(R.string.waiting_connection)
        key == "NETWORK" -> context.getString(R.string.err_network, detail ?: "")
        key == "NOT_FOUND" -> withDetail(context.getString(R.string.err_not_found), detail)
        key == "NO_FILE_ACCESS" -> withDetail(context.getString(R.string.err_no_file_access), detail)
        key == "TOO_LARGE" -> context.getString(R.string.err_payload_too_large)
        key == "REJECTED" -> context.getString(R.string.err_rejected, detail ?: "")
        key == "SERVER" -> context.getString(R.string.err_server)
        key == "LOCALIZED" -> detail ?: ""
        key == "NO_MANIFEST" || key == "MANIFEST_MISSING" -> context.getString(R.string.manifest_missing)
        key == "EMPTY_FOLDER" -> context.getString(R.string.select_folder_empty)
        key == "NO_FILES" -> context.getString(R.string.no_files)
        key == "NO_DESTINATION" -> context.getString(R.string.destination_required)
        key == "TAG_REQUIRED" -> context.getString(R.string.tag_required)
        key.startsWith("SIGNED_IN") -> {
            val login = key.substringAfter(':', "").ifBlank { null }
            if (login != null) context.getString(R.string.auth_ok, login) else context.getString(R.string.auth_required)
        }
        key == "AI_APPLIED" -> context.getString(R.string.ai_applied)
        key == "RESTORED" -> context.getString(R.string.restored)
        key == "SHIZUKU_DENIED" -> context.getString(R.string.shizuku_denied)
        key == "REPO_CREATED" -> context.getString(R.string.repo_created)
        key == "RELEASE_CREATED" -> context.getString(R.string.release_created)
        key == "RELEASE_DELETED" -> context.getString(R.string.release_deleted)
        key == "ASSET_DELETED" -> context.getString(R.string.asset_deleted)
        key.startsWith("FILE_DELETED:") -> context.getString(R.string.file_deleted, key.substringAfter(':'))
        key.startsWith("FOLDER_DELETED:") ->
            context.getString(R.string.folder_deleted, key.substringAfter(':').toIntOrNull() ?: 0)
        key.startsWith("RENAMED:") -> context.getString(R.string.renamed, key.substringAfterLast(':'))
        key.startsWith("SELECTION_DELETED:") ->
            context.getString(R.string.selection_deleted, key.substringAfter(':').toIntOrNull() ?: 0)
        key.startsWith("MOVED:") -> {
            val count = key.substringAfter(':').substringBefore('|').toIntOrNull() ?: 0
            val dest = key.substringAfter('|', "")
            if (dest.isBlank()) {
                context.getString(R.string.moved_count_root, count)
            } else {
                context.getString(R.string.moved_count, count, dest)
            }
        }
        key.startsWith("VERIFIED:") -> context.getString(R.string.verify_ok)
        key.startsWith("QUEUED:") -> context.getString(
            R.string.upload_started,
            key.substringAfter(':').toIntOrNull() ?: 0
        )
        key.startsWith("FILES_FOUND:") -> context.getString(
            R.string.folder_files_found,
            key.substringAfter(':').toIntOrNull() ?: 0
        )
        key.startsWith("SHARED_ADDED:") -> context.getString(
            R.string.share_added,
            key.substringAfter(':').toIntOrNull() ?: 0
        )
        key == "SHARE_FAILED" -> context.getString(R.string.share_failed)
        key.startsWith("RATE_LIMIT:") -> context.getString(R.string.err_rate_limit)
        else -> if (detail == null) key else "$key · $detail"
    }
}
