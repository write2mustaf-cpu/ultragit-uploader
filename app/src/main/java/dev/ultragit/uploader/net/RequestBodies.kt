package dev.ultragit.uploader.net

import dev.ultragit.uploader.core.SpeedLimiter
import dev.ultragit.uploader.core.ThrottledInputStream
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody
import okio.BufferedSink
import java.io.IOException
import java.io.InputStream

/**
 * Streams a byte range straight from the source into the socket. Nothing is buffered on disk or in
 * memory, which is what makes multi-gigabyte parts possible on a phone.
 */
class StreamingRequestBody(
    private val openStream: () -> InputStream,
    private val length: Long,
    private val limiter: SpeedLimiter? = null,
    private val contentType: MediaType = OCTET_STREAM,
    private val onProgress: ((sent: Long) -> Unit)? = null,
    /** Lets a cancelled coroutine abort the socket write within one buffer instead of a whole part. */
    private val isCancelled: (() -> Boolean)? = null
) : RequestBody() {

    override fun contentType(): MediaType = contentType
    override fun contentLength(): Long = length
    override fun isOneShot(): Boolean = true

    override fun writeTo(sink: BufferedSink) {
        openStream().use { raw ->
            val input = if (limiter != null) ThrottledInputStream(raw, limiter) else raw
            val buffer = ByteArray(BUFFER)
            var sent = 0L
            while (true) {
                if (isCancelled?.invoke() == true) throw IOException("Transfer cancelled")
                val read = input.read(buffer)
                if (read < 0) break
                if (read == 0) continue
                sink.write(buffer, 0, read)
                sent += read
                onProgress?.invoke(sent)
            }
            if (sent != length) {
                throw IOException("Source ended after $sent of $length bytes")
            }
        }
    }

    companion object {
        const val BUFFER = 64 * 1024
        val OCTET_STREAM: MediaType = "application/octet-stream".toMediaType()
    }
}

/**
 * Builds `{"content":"<base64>","encoding":"base64"}` incrementally so the Git Data blob API can be
 * used without ever holding the base64 string (or the file) in memory.
 */
class Base64JsonRequestBody(
    private val openStream: () -> InputStream,
    private val rawLength: Long,
    private val limiter: SpeedLimiter? = null,
    private val onProgress: ((sent: Long) -> Unit)? = null,
    private val isCancelled: (() -> Boolean)? = null
) : RequestBody() {

    private val prefix = "{\"content\":\"".toByteArray(Charsets.US_ASCII)
    private val suffix = "\",\"encoding\":\"base64\"}".toByteArray(Charsets.US_ASCII)
    private val base64Length = 4L * ((rawLength + 2) / 3)

    override fun contentType(): MediaType = JSON
    override fun contentLength(): Long = prefix.size + base64Length + suffix.size
    override fun isOneShot(): Boolean = true

    override fun writeTo(sink: BufferedSink) {
        sink.write(prefix)
        openStream().use { raw ->
            val input = if (limiter != null) ThrottledInputStream(raw, limiter) else raw
            // Always encode whole 3-byte groups: a short read must never emit padding mid-stream.
            val work = ByteArray(2 + BASE64_CHUNK)
            val encoded = CharArray(((work.size / 3) + 1) * 4)
            var pending = 0
            var readTotal = 0L
            while (true) {
                if (isCancelled?.invoke() == true) throw IOException("Transfer cancelled")
                val read = input.read(work, pending, BASE64_CHUNK)
                if (read < 0) break
                if (read == 0) continue
                val total = pending + read
                val full = total - (total % 3)
                var o = 0
                var i = 0
                while (i < full) {
                    val n = ((work[i].toInt() and 0xff) shl 16) or
                        ((work[i + 1].toInt() and 0xff) shl 8) or
                        (work[i + 2].toInt() and 0xff)
                    encoded[o++] = ALPHABET[(n ushr 18) and 0x3f]
                    encoded[o++] = ALPHABET[(n ushr 12) and 0x3f]
                    encoded[o++] = ALPHABET[(n ushr 6) and 0x3f]
                    encoded[o++] = ALPHABET[n and 0x3f]
                    i += 3
                }
                for (k in 0 until o) sink.writeByte(encoded[k].code)
                pending = total - full
                if (pending > 0) System.arraycopy(work, full, work, 0, pending)
                readTotal += read
                onProgress?.invoke(readTotal)
            }
            if (pending > 0) {
                val n = ((work[0].toInt() and 0xff) shl 16) or
                    (if (pending > 1) (work[1].toInt() and 0xff) shl 8 else 0)
                sink.writeByte(ALPHABET[(n ushr 18) and 0x3f].code)
                sink.writeByte(ALPHABET[(n ushr 12) and 0x3f].code)
                sink.writeByte(if (pending > 1) ALPHABET[(n ushr 6) and 0x3f].code else '='.code)
                sink.writeByte('='.code)
            }
            if (readTotal != rawLength) {
                throw IOException("Source ended after $readTotal of $rawLength bytes")
            }
        }
        sink.write(suffix)
    }

    companion object {
        const val BASE64_CHUNK = 3 * 16 * 1024
        val JSON: MediaType = "application/json".toMediaType()
        private val ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray()
    }
}
