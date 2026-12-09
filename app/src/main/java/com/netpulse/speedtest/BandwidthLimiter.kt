package com.netpulse.speedtest

import android.os.SystemClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.ceil
import kotlin.math.max

/**
 * Coroutine-friendly token bucket used by the traffic relay.
 *
 * Create one instance for upload and another for download so the selected
 * ceiling is applied independently in both directions. This class paces
 * bytes; it must be called by a real packet/stream forwarding engine.
 */
internal class BandwidthLimiter(initialBytesPerSecond: Long) {
    private val mutex = Mutex()
    @Volatile private var rate = initialBytesPerSecond.coerceAtLeast(1L)
    private var tokens = burstCapacity(rate).toDouble()
    private var lastRefillMs = SystemClock.elapsedRealtime()

    fun updateRate(bytesPerSecond: Long) {
        rate = bytesPerSecond.coerceAtLeast(1L)
    }

    suspend fun acquire(byteCount: Int) {
        var remaining = byteCount.coerceAtLeast(0)
        while (remaining > 0) {
            val waitMs = mutex.withLock {
                val now = SystemClock.elapsedRealtime()
                val currentRate = rate
                val capacity = burstCapacity(currentRate).toDouble()
                val elapsed = (now - lastRefillMs).coerceAtLeast(0L)
                tokens = (tokens + elapsed * currentRate / 1000.0).coerceAtMost(capacity)
                lastRefillMs = now

                val granted = minOf(remaining.toDouble(), tokens).toInt()
                if (granted > 0) {
                    tokens -= granted
                    remaining -= granted
                    0L
                } else {
                    val missing = max(1.0, minOf(remaining.toDouble(), capacity) - tokens)
                    ceil(missing * 1000.0 / currentRate).toLong().coerceAtLeast(1L)
                }
            }
            if (waitMs > 0L) delay(waitMs)
        }
    }

    private companion object {
        fun burstCapacity(bytesPerSecond: Long): Long =
            max(512L, bytesPerSecond / 50L)
    }
}
