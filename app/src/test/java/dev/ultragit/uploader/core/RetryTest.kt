package dev.ultragit.uploader.core


import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

class RetryTest {

    @Test
    fun `transient failures are retried until success`() = runTest {
        var attempts = 0
        val result = retrying(
            RetryPolicy(maxAttempts = 4, baseDelayMillis = 1, maxDelayMillis = 5, jitterFraction = 0.0)
        ) {
            attempts++
            if (attempts < 3) throw IOException("connection reset")
            "ok"
        }
        assertEquals("ok", result)
        assertEquals(3, attempts)
    }

    @Test
    fun `permanent failures are not retried`() = runTest {
        var attempts = 0
        try {
            retrying(RetryPolicy(maxAttempts = 5, baseDelayMillis = 1)) {
                attempts++
                throw IllegalArgumentException("bad request")
            }
            fail("Expected a failure")
        } catch (e: RetryExhaustedException) {
            assertEquals(1, attempts)
            assertTrue(e.cause is IllegalArgumentException)
        }
    }

    @Test
    fun `throttle exceptions wait for the server-provided delay`() = runTest {
        var attempts = 0
        val started = testScheduler.currentTime
        retrying(RetryPolicy(maxAttempts = 3, baseDelayMillis = 1000, maxDelayMillis = 60_000)) {
            attempts++
            if (attempts == 1) throw ThrottleException("rate limited", waitSeconds = 30)
        }
        assertEquals(2, attempts)
        assertTrue("Expected a 30s wait, got ${testScheduler.currentTime - started} ms", testScheduler.currentTime - started >= 30_000)
    }

    @Test
    fun `exhausted retries carry the last error`() = runTest {
        var attempts = 0
        try {
            retrying(RetryPolicy(maxAttempts = 3, baseDelayMillis = 1)) {
                attempts++
                throw IOException("offline")
            }
            fail("Expected a failure")
        } catch (e: RetryExhaustedException) {
            assertEquals(3, attempts)
            assertEquals("offline", e.message)
        }
    }
}
