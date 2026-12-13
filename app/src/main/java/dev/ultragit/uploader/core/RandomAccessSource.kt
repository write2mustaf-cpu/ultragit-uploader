package dev.ultragit.uploader.core

import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream

/**
 * Random access to the bytes of a source file. Implementations must allow several concurrent
 * [openStream] calls: parts are uploaded in parallel and never loaded fully into memory.
 */
interface RandomAccessSource : Closeable {
    val size: Long

    /** Opens a bounded view of [length] bytes starting at [offset]. */
    fun openStream(offset: Long, length: Long): InputStream
}

class FileRandomAccessSource(private val file: File) : RandomAccessSource {
    override val size: Long get() = file.length()

    override fun openStream(offset: Long, length: Long): InputStream {
        if (offset < 0 || length < 0 || offset + length > size) {
            throw IOException("Range $offset+$length is outside of ${file.name} ($size bytes)")
        }
        val stream = FileInputStream(file)
        val channel = stream.channel
        channel.position(offset)
        return BoundedInputStream(stream, length, null)
    }

    override fun close() = Unit
}

/** Reads at most [limit] bytes from [delegate] and closes both it and [extra] on close. */
class BoundedInputStream(
    private val delegate: InputStream,
    private val limit: Long,
    private val extra: Closeable?
) : InputStream() {
    private var remaining = limit

    override fun read(): Int {
        if (remaining <= 0) return -1
        val b = delegate.read()
        if (b >= 0) remaining--
        return b
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (remaining <= 0) return -1
        val toRead = minOf(len.toLong(), remaining).toInt()
        val read = delegate.read(b, off, toRead)
        if (read > 0) remaining -= read
        return read
    }

    override fun available(): Int = minOf(delegate.available().toLong(), remaining).toInt()

    override fun close() {
        try {
            delegate.close()
        } finally {
            extra?.close()
        }
    }
}
