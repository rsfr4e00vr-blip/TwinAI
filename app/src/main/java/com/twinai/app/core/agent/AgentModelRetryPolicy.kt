package com.twinai.app.core.agent

import java.io.IOException
import kotlin.math.min
import kotlin.random.Random

/**
 * Bounded retry policy for model inference only.
 *
 * A model request is retried before its tool call is parsed or executed, so a transient
 * network failure cannot repeat a phone action. HTTP client/auth errors are not retried.
 * Inspired by Mika's bounded retry/backoff approach; independently adapted to TwinAI.
 */
internal class AgentModelRetryPolicy(
    private val maxRetries: Int = 2,
    private val baseDelayMs: Long = 500L,
    private val maxDelayMs: Long = 2_000L,
    private val jitter: () -> Double = { Random.nextDouble() },
) {
    init {
        require(maxRetries >= 0)
        require(baseDelayMs > 0L && maxDelayMs >= baseDelayMs)
    }

    fun delayFor(error: Throwable, retriesSoFar: Int): Long? {
        if (retriesSoFar >= maxRetries || error !is IOException) return null

        val status = HTTP_STATUS.find(error.message.orEmpty())
            ?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (status != null && status != 408 && status != 429 && status !in 500..599) {
            return null
        }

        val ceiling = min(maxDelayMs, baseDelayMs * (1L shl retriesSoFar.coerceAtMost(20)))
        val half = ceiling / 2L
        val spread = (ceiling - half).coerceAtLeast(0L)
        return (half + (spread * jitter().coerceIn(0.0, 1.0)).toLong()).coerceAtMost(maxDelayMs)
    }

    private companion object {
        val HTTP_STATUS = Regex("""(?:HTTP\s+|status[=: ]+)(\d{3})""", RegexOption.IGNORE_CASE)
    }
}
