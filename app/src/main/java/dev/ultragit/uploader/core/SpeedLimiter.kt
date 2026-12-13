package dev.ultragit.uploader.core

import java.io.InputStream
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.math.max

/**
 * Global token bucket used by every transfer so the configured speed limit is a hard ceiling across
 * parallel parts, not a per-part hint. A [limitBytesPerSecond] of 0 disables throttling entirely.
 */
class SpeedLimiter(@Volatile var limitBytesPerSecond: Long) {
    private val lock = ReentrantLock()
    private var tokens: Double = 0.0
    private var lastRefillNanos: Long = System.nanoTime()

    fun acquire(bytes: Int) {
        val limit = limitBytesPerSecond
        if (limit <= 0L || bytes <= 0) return
        val need = bytes.toDouble()
        while (true) {
            var waitMillis: Long
            lock.withLock {
                refill(limit)
                if (tokens >= need) {
                    tokens -= need
                    return
                }
                val missing = need - tokens
                waitMillis = max(1L, ((missing / limit) * 1000.0).toLong())
            }
            Thread.sleep(waitMillis)
        }
    }

    private fun refill(limit: Long) {
        val now = System.nanoTime()
        val elapsedSeconds = (now - lastRefillNanos) / 1_000_000_000.0
        lastRefillNanos = now
        // Allow a burst of one second worth of data so small reads are not individually delayed.
        tokens = minOf(limit.toDouble(), tokens + elapsedSeconds * limit)
    }

    fun reset() = lock.withLock {
        tokens = 0.0
        lastRefillNanos = System.nanoTime()
    }
}

/** Wraps a stream, charging the global limiter for every byte actually read. */
class ThrottledInputStream(
    private val delegate: InputStream,
    private val limiter: SpeedLimiter
) : InputStream() {
    override fun read(): Int {
        val b = delegate.read()
        if (b >= 0) limiter.acquire(1)
        return b
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val read = delegate.read(b, off, len)
        if (read > 0) limiter.acquire(read)
        return read
    }

    override fun available(): Int = delegate.available()
    override fun close() = delegate.close()
}

/** Rolling-window throughput meter, cheap enough to update on every buffer. */
class SpeedMeter(private val windowMillis: Long = 3000L) {
    private val samples = ArrayDeque<Pair<Long, Long>>()
    private var lastTotal = 0L

    @Synchronized
    fun update(totalBytes: Long, now: Long = System.currentTimeMillis()) {
        lastTotal = totalBytes
        samples.addLast(now to totalBytes)
        while (samples.size > 2 && now - samples.first().first > windowMillis) {
            samples.removeFirst()
        }
    }

    @Synchronized
    fun bytesPerSecond(now: Long = System.currentTimeMillis()): Double {
        if (samples.size < 2) return 0.0
        val (firstT, firstB) = samples.first()
        val (lastT, lastB) = samples.last()
        val dt = (lastT - firstT).coerceAtLeast(1L)
        return ((lastB - firstB).toDouble() / dt.toDouble()) * 1000.0
    }

    @Synchronized
    fun total(): Long = lastTotal

    @Synchronized
    fun reset() {
        samples.clear()
        lastTotal = 0L
    }
}
