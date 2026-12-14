package dev.ultragit.uploader.upload

import android.content.Context
import android.net.Uri
import dev.ultragit.uploader.core.UploadManifest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Everything a restore needs except the transport: which release, and where the bytes should end up.
 * Kept free of service plumbing so it can be driven directly from tests.
 */
object RestoreRunner {

    data class Request(
        val owner: String,
        val repo: String,
        val releaseId: Long,
        val releaseName: String,
        val target: Uri
    )

    data class Status(
        val running: Boolean = false,
        val phase: String = "",
        val done: Long = 0,
        val total: Long = 0,
        val message: String? = null,
        val finished: Boolean = false,
        val error: String? = null
    )

    suspend fun run(
        context: Context,
        request: Request,
        service: ReleaseRestoreService,
        onStatus: (Status) -> Unit
    ): UploadManifest = withContext(Dispatchers.IO) {
        val stream = context.contentResolver.openOutputStream(request.target)
            ?: throw IOException("Cannot open destination ${request.target}")
        stream.use { out ->
            service.restoreAndWrite(request.owner, request.repo, request.releaseId, out) { progress ->
                onStatus(
                    Status(
                        running = true,
                        phase = progress.phase,
                        done = progress.done,
                        total = progress.total,
                        message = progress.message
                    )
                )
            }
        }
    }
}
