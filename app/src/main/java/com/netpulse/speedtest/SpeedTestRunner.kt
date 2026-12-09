package com.netpulse.speedtest

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs

data class SpeedTestResult(
    val downloadMbps: Double,
    val uploadMbps: Double,
    val pingMs: Double,
    val jitterMs: Double,
    val packetLoss: Double
)

object SpeedTestRunner {
    private const val CONNECT_TIMEOUT_MS = 8000
    private const val READ_TIMEOUT_MS = 12000
    private const val DOWNLOAD_BYTES = 4_000_000
    private const val UPLOAD_BYTES = 750_000

    suspend fun run(): SpeedTestResult = withContext(Dispatchers.IO) {
        val probes = mutableListOf<Double>()
        var failed = 0

        // HTTP response timing (not raw ICMP ping).
        repeat(5) {
            var connection: HttpURLConnection? = null
            try {
                val started = System.nanoTime()
                connection = (URL("https://www.google.com/generate_204")
                    .openConnection() as HttpURLConnection).apply {
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    requestMethod = "GET"
                    useCaches = false
                    instanceFollowRedirects = true
                }
                val code = connection.responseCode
                if (code in 200..399) {
                    connection.inputStream?.use { input ->
                        val buffer = ByteArray(256)
                        while (input.read(buffer) != -1) { /* drain response */ }
                    }
                    probes += (System.nanoTime() - started) / 1_000_000.0
                } else {
                    failed++
                }
            } catch (_: Exception) {
                failed++
            } finally {
                connection?.disconnect()
            }
        }

        if (probes.isEmpty()) {
            throw IllegalStateException("تعذر الوصول إلى خادم قياس الاستجابة. تحقق من الإنترنت أو جرّب لاحقاً.")
        }

        val ping = probes.average()
        val jitter = if (probes.size < 2) 0.0 else
            probes.zipWithNext { a, b -> abs(b - a) }.average()
        val packetLoss = failed * 100.0 / 5.0

        val downloadMbps = measureDownload()
        val uploadMbps = measureUpload()

        SpeedTestResult(downloadMbps, uploadMbps, ping, jitter, packetLoss)
    }

    private fun measureDownload(): Double {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL("https://speed.cloudflare.com/__down?bytes=$DOWNLOAD_BYTES&cache=${System.nanoTime()}")
                .openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                useCaches = false
            }
            val started = System.nanoTime()
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("خادم التنزيل أعاد رمز HTTP $code")
            }
            var total = 0L
            connection.inputStream.use { input ->
                val buffer = ByteArray(32 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                }
            }
            if (total == 0L) throw IllegalStateException("لم تصل بيانات من خادم التنزيل")
            val seconds = ((System.nanoTime() - started) / 1_000_000_000.0).coerceAtLeast(0.001)
            return total * 8.0 / seconds / 1_000_000.0
        } finally {
            connection?.disconnect()
        }
    }

    private fun measureUpload(): Double {
        var connection: HttpURLConnection? = null
        try {
            val payload = ByteArray(UPLOAD_BYTES) { (it % 251).toByte() }
            connection = (URL("https://speed.cloudflare.com/__up")
                .openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "POST"
                doOutput = true
                useCaches = false
                setFixedLengthStreamingMode(payload.size)
                setRequestProperty("Content-Type", "application/octet-stream")
            }
            val started = System.nanoTime()
            connection.outputStream.use { it.write(payload) }
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("خادم الرفع أعاد رمز HTTP $code")
            }
            connection.inputStream?.use { input ->
                val buffer = ByteArray(256)
                while (input.read(buffer) != -1) { /* drain response */ }
            }
            val seconds = ((System.nanoTime() - started) / 1_000_000_000.0).coerceAtLeast(0.001)
            return payload.size * 8.0 / seconds / 1_000_000.0
        } finally {
            connection?.disconnect()
        }
    }
}
