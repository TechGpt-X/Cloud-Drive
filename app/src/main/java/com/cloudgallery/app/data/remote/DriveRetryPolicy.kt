package com.cloudgallery.app.data.remote

import kotlinx.coroutines.delay
import java.io.IOException
import kotlin.math.min
import kotlin.random.Random

object DriveRetryPolicy {
    suspend fun <T> withBackoff(
        maxAttempts: Int = 4,
        initialDelayMs: Long = 400L,
        maxDelayMs: Long = 8000L,
        block: suspend () -> T
    ): T {
        var attempt = 0
        var currentDelay = initialDelayMs
        while (true) {
            attempt++
            try {
                return block()
            } catch (e: DriveApiException) {
                val retryable = e.isRateLimited || e.httpCode in 500..599
                if (!retryable || attempt >= maxAttempts) throw e
            } catch (e: IOException) {
                if (attempt >= maxAttempts) throw e
            }
            val jitter = Random.nextLong(50L, 250L)
            delay(min(maxDelayMs, currentDelay) + jitter)
            currentDelay = min(maxDelayMs, currentDelay * 2)
        }
    }
}
