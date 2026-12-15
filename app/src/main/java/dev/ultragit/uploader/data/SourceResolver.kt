package dev.ultragit.uploader.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import dev.ultragit.uploader.R
import dev.ultragit.uploader.core.BoundedInputStream
import dev.ultragit.uploader.core.FileRandomAccessSource
import dev.ultragit.uploader.core.Formatting
import dev.ultragit.uploader.core.RandomAccessSource
import dev.ultragit.uploader.core.SourceFile
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.util.UUID

/**
 * Turns SAF content URIs into random-access sources. Seekable providers (the normal case for
 * documents and media) are streamed directly; pipes without seek support are copied once into the
 * app cache so parts can still be uploaded independently.
 */
class SourceResolver(private val context: Context) {

    fun metadata(uri: Uri): SourceFile? {
        if (uri.scheme == "file") {
            val file = File(uri.path ?: return null)
            if (!file.exists()) return null
            return SourceFile(
                uri = uri.toString(),
                displayName = file.name,
                size = file.length(),
                mimeType = context.contentResolver.getType(uri),
                lastModified = file.lastModified()
            )
        }
        var name: String? = null
        var size = -1L
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) name = cursor.getString(nameIdx)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        }
        val doc = runCatching { DocumentFile.fromSingleUri(context, uri) }.getOrNull()
        if (name == null) name = doc?.name ?: uri.lastPathSegment ?: "file"
        if (size <= 0) {
            val fromDoc = runCatching { doc?.length() ?: -1L }.getOrDefault(-1L)
            if (fromDoc > 0) size = fromDoc
        }
        if (size <= 0) size = statSize(uri)
        return SourceFile(
            uri = uri.toString(),
            displayName = name ?: "file",
            size = size,
            mimeType = runCatching { context.contentResolver.getType(uri) }.getOrNull(),
            lastModified = runCatching { doc?.lastModified() ?: 0L }.getOrDefault(0L)
        )
    }

    /**
     * Size straight from the provider's file descriptor. Browsers, download managers and archive
     * apps routinely publish documents without [OpenableColumns.SIZE], which used to make those
     * picks look like zero-byte files.
     */
    private fun statSize(uri: Uri): Long {
        val fromFd = runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize }
        }.getOrNull()
        if (fromFd != null && fromFd > 0) return fromFd
        val fromAsset = runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
        }.getOrNull()
        if (fromAsset != null && fromAsset > 0) return fromAsset
        return -1L
    }

    /** Lists every regular file below a SAF tree, breadth-first, without loading content. */
    fun listTree(treeUri: Uri, onProgress: (found: Int) -> Unit = {}): List<SourceFile> {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
        val result = mutableListOf<SourceFile>()
        val queue = ArrayDeque<Pair<DocumentFile, String>>()
        queue.addLast(root to "")
        var visited = 0
        while (queue.isNotEmpty() && result.size < MAX_FILES) {
            val (dir, prefix) = queue.removeFirst()
            val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
            for (child in children) {
                visited++
                if (child.isDirectory) {
                    queue.addLast(child to "$prefix${child.name}/")
                } else if (child.isFile) {
                    val name = child.name ?: continue
                    result += SourceFile(
                        uri = child.uri.toString(),
                        displayName = name,
                        size = child.length(),
                        mimeType = child.type,
                        lastModified = child.lastModified()
                    )
                    if (result.size % 25 == 0) onProgress(result.size)
                }
                if (visited > MAX_VISITS) break
            }
        }
        onProgress(result.size)
        return result
    }

    fun openSource(
        uri: Uri,
        expectedSize: Long,
        onProgress: (copied: Long, total: Long) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false }
    ): RandomAccessSource {
        if (uri.scheme == "file") {
            val file = File(uri.path ?: throw IOException("Invalid file URI"))
            if (!file.canRead()) throw IOException("Cannot read ${file.name}")
            return FileRandomAccessSource(file)
        }
        val pfd = runCatching { context.contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
        if (pfd != null) {
            val size = if (pfd.statSize >= 0) pfd.statSize else expectedSize
            val seekable = runCatching {
                FileInputStream(pfd.fileDescriptor).channel.use { it.position(0) }
                true
            }.getOrDefault(false)
            if (seekable && size > 0) {
                pfd.close()
                return ContentRandomAccessSource(context, uri, size)
            }
            pfd.close()
        }
        return materialize(uri, expectedSize, onProgress, isCancelled)
    }

    private fun materialize(
        uri: Uri,
        expectedSize: Long,
        onProgress: (Long, Long) -> Unit,
        isCancelled: () -> Boolean
    ): RandomAccessSource {
        val dir = File(context.cacheDir, "prepared").apply { mkdirs() }
        val target = File(dir, "source-${UUID.randomUUID()}.bin")
        val usable = dir.usableSpace
        if (expectedSize > 0 && usable in 1 until expectedSize + STAGING_MARGIN) {
            throw IOException(
                context.getString(
                    R.string.err_no_space_detail,
                    Formatting.bytes(expectedSize),
                    Formatting.bytes(usable)
                )
            )
        }
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Provider returned no stream for $uri")
        var copied = 0L
        try {
            input.use { source ->
                target.outputStream().use { out ->
                    val buffer = ByteArray(256 * 1024)
                    while (true) {
                        // Pause and cancel must stop a multi-gigabyte staging copy, not wait it out.
                        if (isCancelled()) throw CancellationException("Staging copy cancelled")
                        val read = source.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        out.write(buffer, 0, read)
                        copied += read
                        onProgress(copied, expectedSize.coerceAtLeast(copied))
                    }
                }
            }
        } catch (e: IOException) {
            target.delete()
            throw IOException(context.getString(R.string.err_cache_copy_failed), e)
        } catch (t: Throwable) {
            target.delete()
            throw t
        }
        return TrackedSource(FileRandomAccessSource(target), target)
    }

    companion object {
        private const val MAX_FILES = 5000
        private const val MAX_VISITS = 20000
        /** Headroom left on disk after staging a copy so the upload itself can still write. */
        private const val STAGING_MARGIN = 32L * 1024 * 1024
    }
}

class ContentRandomAccessSource(
    private val context: Context,
    private val uri: Uri,
    override val size: Long
) : RandomAccessSource {

    override fun openStream(offset: Long, length: Long): InputStream {
        if (offset < 0 || length < 0 || offset + length > size) {
            throw IOException("Range $offset+$length outside of $size byte source")
        }
        val pfd = context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw IOException("Cannot reopen $uri")
        val stream = FileInputStream(pfd.fileDescriptor)
        stream.channel.position(offset)
        return BoundedInputStream(stream, length, pfd)
    }

    override fun close() = Unit
}

/** Wraps a source and removes its temporary cache copy when the task finishes. */
class TrackedSource(
    private val delegate: RandomAccessSource,
    private val tempFile: File?
) : RandomAccessSource {
    /** Set to false by the engine when the user asked to keep temporary cache copies. */
    var deleteOnClose: Boolean = true

    override val size: Long get() = delegate.size
    override fun openStream(offset: Long, length: Long): InputStream = delegate.openStream(offset, length)
    override fun close() {
        runCatching { delegate.close() }
        if (deleteOnClose) tempFile?.delete()
    }
}
