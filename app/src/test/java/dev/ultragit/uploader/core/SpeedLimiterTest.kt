package dev.ultragit.uploader.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class SpeedLimiterTest {

    @Test
    fun `zero limit never blocks`() {
        val limiter = SpeedLimiter(0)
        val started = System.nanoTime()
        repeat(50) { limiter.acquire(64 * 1024) }
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        assertTrue("Unlimited transfer took ${elapsedMs}ms", elapsedMs < 250)
    }

    @Test
    fun `limit delays a burst`() {
        val limiter = SpeedLimiter(1_000)
        val started = System.nanoTime()
        limiter.acquire(500)
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        assertTrue("Expected throttling, finished in ${elapsedMs}ms", elapsedMs >= 300)
    }

    @Test
    fun `throttled stream still returns every byte`() {
        val payload = ByteArray(10_000) { (it % 251).toByte() }
        val limiter = SpeedLimiter(0)
        val stream = ThrottledInputStream(ByteArrayInputStream(payload), limiter)
        val read = stream.readBytes()
        assertEquals(payload.size, read.size)
        assertTrue(payload.contentEquals(read))
    }

    @Test
    fun `speed meter reports a rate from samples`() {
        val meter = SpeedMeter()
        meter.update(0, 1_000)
        meter.update(2_000, 2_000)
        val rate = meter.bytesPerSecond(2_000)
        assertEquals(2_000.0, rate, 1.0)
    }
}
