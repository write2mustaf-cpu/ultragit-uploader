package dev.ultragit.uploader.core

import kotlin.random.Random

class RetryPolicy(
    val maxAttempts: Int = 5,
    val baseDelayMillis: Long = 1200L,
    val maxDelayMillis: Long = 60_000L,
    val jitterFraction: Double = 0.25
) {
    fun delayFor(attempt: Int): Long {
        val exponential = baseDelayMillis * (1L shl (attempt - 1).coerceIn(0, 20))
        val capped = exponential.coerceAtMost(maxDelayMillis)
        val jitter = (capped * jitterFraction * Random.nextDouble()).toLong()
        return capped + jitter
    }
}

/** Error that carries a server-provided wait time (rate limits, Retry-After). */
class ThrottleException(message: String, val waitSeconds: Long) : Exception(message)

class RetryExhaustedException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * A failure whose message is already worded for the user (a localized string from the engine).
 * It is never re-wrapped as a network error.
 */
class LocalizedException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Retries only transient failures. [ThrottleException] waits exactly as long as the server asked,
 * [isRetryable] filters the rest so permanent errors surface immediately.
 */
suspend fun <T> retrying(
    policy: RetryPolicy,
    onAttempt: suspend (attempt: Int) -> Unit = {},
    isRetryable: (Throwable) -> Boolean = { it is java.io.IOException || it is ThrottleException },
    block: suspend (attempt: Int) -> T
): T {
    var lastError: Throwable? = null
    for (attempt in 1..policy.maxAttempts) {
        try {
            onAttempt(attempt)
            return block(attempt)
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            lastError = t
            if (attempt == policy.maxAttempts || !isRetryable(t)) {
                throw if (t is ThrottleException) t else RetryExhaustedException(t.message ?: "Request failed", t)
            }
            val wait = if (t is ThrottleException) t.waitSeconds * 1000L else policy.delayFor(attempt)
            kotlinx.coroutines.delay(wait)
        }
    }
    throw RetryExhaustedException(lastError?.message ?: "Request failed", lastError)
}
