package com.netpulse.speedtest

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs

/**
 * Real transfer-based test against Cloudflare's public speed-test endpoint.
 * Results describe the route to this endpoint, not a guaranteed ISP line rate.
 */
class SpeedTestEngine {
    private val base = "https://speed.cloudflare.com"

    suspend fun measureLatency(): Pair<Double, Double> = withContext(Dispatchers.IO) {
        val samples = mutableListOf<Double>()
        repeat(7) {
            val start = System.nanoTime()
            val c = (URL("$base/__down?bytes=0&cachebust=$start").openConnection() as HttpURLConnection)
            c.connectTimeout = 10000
            c.readTimeout = 10000
            c.requestMethod = "GET"
            try { c.inputStream.use { while (it.read() != -1) { } } } finally { c.disconnect() }
            samples += (System.nanoTime() - start) / 1_000_000.0
        }
        val mean = samples.average()
        val jitter = samples.zipWithNext { a, b -> abs(a - b) }.average()
        mean to jitter
    }

    suspend fun measureDownload(): Double = withContext(Dispatchers.IO) {
        val sizes = listOf(1_000_000, 5_000_000, 10_000_000)
        val rates = sizes.map { bytes ->
            val c = (URL("$base/__down?bytes=$bytes").openConnection() as HttpURLConnection)
            c.connectTimeout = 15000
            c.readTimeout = 30000
            c.requestMethod = "GET"
            val start = System.nanoTime()
            var total = 0L
            try {
                c.inputStream.use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                    }
                }
            } finally { c.disconnect() }
            if (total == 0L) error("لم تصل بيانات التنزيل من الخادم")
            total * 8.0 / ((System.nanoTime() - start) / 1e9) / 1_000_000.0
        }
        rates.sorted().drop(1).firstOrNull() ?: rates.average()
    }

    suspend fun measureUpload(): Double = withContext(Dispatchers.IO) {
        val payload = ByteArray(5_000_000) { (it * 31).toByte() }
        val c = (URL("$base/__up").openConnection() as HttpURLConnection)
        c.connectTimeout = 15000
        c.readTimeout = 30000
        c.requestMethod = "POST"
        c.doOutput = true
        c.setFixedLengthStreamingMode(payload.size)
        c.setRequestProperty("Content-Type", "application/octet-stream")
        val start = System.nanoTime()
        try {
            c.outputStream.use { it.write(payload) }
            val code = c.responseCode
            if (code !in 200..299) error("خادم الاختبار رفض الرفع: HTTP $code")
            c.inputStream.use { while (it.read() != -1) { } }
        } finally { c.disconnect() }
        payload.size * 8.0 / ((System.nanoTime() - start) / 1e9) / 1_000_000.0
    }
}
