package com.netpulse.speedtest

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.net.VpnService
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import dev.netvalve.bridge.Bridge
import dev.netvalve.bridge.Handler
import dev.netvalve.bridge.TCPConn
import dev.netvalve.bridge.UDPConn
import kotlinx.coroutines.*
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Device-wide, local VPN traffic shaper. All app traffic is relayed through
 * gVisor netstack; upstream sockets are protected to prevent VPN recursion.
 */
class GlobalLimiterVpnService : VpnService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var tunnel: dev.netvalve.bridge.Tunnel? = null
    @Volatile private var tun: ParcelFileDescriptor? = null
    @Volatile private var starting = false
    private val prefs by lazy { getSharedPreferences("live_meter", MODE_PRIVATE) }
    private val upload = BandwidthLimiter(DEFAULT_RATE)
    private val download = BandwidthLimiter(DEFAULT_RATE)

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "محدد سرعة الإنترنت", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopTunnel(); stopSelf(); return START_NOT_STICKY }
            ACTION_UPDATE -> { updateRates(); return START_STICKY }
            else -> {
                startForegroundCompat()
                if (tunnel == null && !starting) {
                    starting = true
                    scope.launch {
                        try { establishTunnel() } finally { starting = false }
                    }
                }
            }
        }
        return START_STICKY
    }

    private fun startForegroundCompat() {
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("LiveSpeed Meter • محدد السرعة")
            .setContentText("يتم تطبيق الحد على الرفع والتنزيل")
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private suspend fun establishTunnel() {
        if (tunnel != null) return
        val connectivity = getSystemService(ConnectivityManager::class.java)
        // Capture Wi-Fi/mobile BEFORE establishing our VPN; after establish(), activeNetwork may be this VPN.
        val underlying = connectivity.activeNetwork
        val underlyingCaps = underlying?.let { connectivity.getNetworkCapabilities(it) }
        if (underlyingCaps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true) {
            prefs.edit().putBoolean(KEY_ENABLED, false)
                .putString(KEY_STATUS, "أوقف VPN الآخر أولاً ثم شغّل محدد السرعة").apply()
            stopForegroundCompat()
            stopSelf()
            return
        }
        val descriptor = try {
            Builder()
                .setSession("LiveSpeed Meter • محدد سرعة الإنترنت")
                .setMtu(1280)
                .addAddress("10.111.0.2", 32)
                .addRoute("0.0.0.0", 0)
                .addAddress("fd00:6e76:6376::2", 128)
                .addRoute("::", 0)
                .addDnsServer("1.1.1.1")
                .addDnsServer("2606:4700:4700::1111")
                .setBlocking(true)
                .establish()
        } catch (t: Throwable) {
            android.util.Log.e(TAG, "Could not establish VPN interface", t)
            prefs.edit().putString(KEY_STATUS, "فشل إنشاء واجهة VPN: ${t.message}").apply()
            prefs.edit().putBoolean(KEY_ENABLED, false).apply()
            stopForegroundCompat()
            stopSelf()
            return
        }

        if (descriptor == null) {
            prefs.edit().putBoolean(KEY_ENABLED, false).putString(KEY_STATUS, "رفض Android إنشاء اتصال VPN").apply()
            stopForegroundCompat()
            stopSelf()
            return
        }
        tun = descriptor
        // Use only the network captured before this VPN was created. This prevents routing relay sockets back into itself.
        runCatching {
            val networks = if (underlying != null && underlyingCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true) arrayOf(underlying) else emptyArray()
            setUnderlyingNetworks(networks)
            android.util.Log.i(TAG, "Underlying network pinned: ${networks.size}")
        }.onFailure { android.util.Log.w(TAG, "Could not set underlying network", it) }
        updateRates()
        try {
            tunnel = Bridge.newTunnel(
                descriptor.detachFd().toLong(),
                1500L,
                "RELAY",
                RelayHandler()
            )
            prefs.edit().putBoolean(KEY_ENABLED, true).putString(KEY_STATUS, "متصل — الحد مطبق على الرفع والتنزيل").apply()
            android.util.Log.i(TAG, "VPN relay started; rate=${prefs.getLong(KEY_RATE, DEFAULT_RATE)} B/s")
        } catch (t: Throwable) {
            runCatching { descriptor.close() }
            tun = null
            android.util.Log.e(TAG, "gVisor bridge startup failed", t)
            prefs.edit().putBoolean(KEY_ENABLED, false).putString(KEY_STATUS, "فشل تشغيل محرك gVisor: ${t.message}").apply()
            stopForegroundCompat()
            stopSelf()
        }
    }

    private fun updateRates() {
        val enabled = prefs.getBoolean(KEY_ENABLED, false)
        val bytesPerSecond = prefs.getLong(KEY_RATE, DEFAULT_RATE).coerceAtLeast(1L)
        val rate = if (enabled) bytesPerSecond else DEFAULT_RATE
        upload.updateRate(rate)
        download.updateRate(rate)
    }

    private inner class RelayHandler : Handler {
        override fun handleTCP(srcIp: String, srcPort: Long, dstIp: String, dstPort: Long, conn: TCPConn) {
            scope.launch {
                val socket = Socket()
                try {
                    if (!protect(socket)) throw IllegalStateException("تعذر حماية اتصال VPN الصادر")
                    socket.tcpNoDelay = true
                    socket.connect(InetSocketAddress(dstIp, dstPort.toInt()), CONNECT_TIMEOUT)
                    coroutineScope {
                        launch {
                            val buffer = ByteArray(RELAY_BUFFER)
                            while (isActive) {
                                val count = conn.read(buffer).toInt()
                                if (count <= 0) break
                                upload.acquire(count)
                                socket.getOutputStream().write(buffer, 0, count)
                                socket.getOutputStream().flush()
                            }
                            runCatching { socket.shutdownOutput() }
                        }
                        launch {
                            val buffer = ByteArray(RELAY_BUFFER)
                            while (isActive) {
                                val count = socket.getInputStream().read(buffer)
                                if (count <= 0) break
                                download.acquire(count)
                                conn.write(if (count == buffer.size) buffer else buffer.copyOf(count))
                            }
                            runCatching { conn.close() }
                        }
                    }
                } catch (t: Throwable) {
                    android.util.Log.w(TAG, "TCP relay flow failed: ${t.message}", t)
                    // A failed flow is closed without affecting other connections.
                } finally {
                    runCatching { socket.close() }
                    runCatching { conn.close() }
                }
            }
        }

        override fun handleUDP(srcIp: String, srcPort: Long, dstIp: String, dstPort: Long, conn: UDPConn) {
            scope.launch {
                val socket = DatagramSocket()
                try {
                    if (!protect(socket)) throw IllegalStateException("تعذر حماية اتصال UDP الصادر")
                    socket.soTimeout = UDP_TIMEOUT
                    socket.connect(InetSocketAddress(dstIp, dstPort.toInt()))
                    coroutineScope {
                        launch {
                            while (isActive) {
                                val data = conn.receive() ?: break
                                upload.acquire(data.size)
                                socket.send(DatagramPacket(data, data.size))
                            }
                        }
                        launch {
                            val buffer = ByteArray(65507)
                            while (isActive) {
                                val packet = DatagramPacket(buffer, buffer.size)
                                try {
                                    socket.receive(packet)
                                    val data = packet.data.copyOf(packet.length)
                                    download.acquire(data.size)
                                    conn.send(data)
                                } catch (_: java.net.SocketTimeoutException) {
                                    continue
                                }
                            }
                        }
                    }
                } catch (t: Throwable) {
                    android.util.Log.w(TAG, "UDP relay flow failed: ${t.message}", t)
                    // Close only this UDP association.
                } finally {
                    runCatching { socket.close() }
                    runCatching { conn.close() }
                }
            }
        }

        override fun log(level: Long, msg: String) {
            if (level >= 2L) android.util.Log.w(TAG, msg) else android.util.Log.d(TAG, msg)
        }
    }

    private fun stopTunnel() {
        prefs.edit().putBoolean(KEY_ENABLED, false).putString(KEY_STATUS, "متوقف").apply()
        runCatching { tunnel?.stop() }
        tunnel = null
        runCatching { tun?.close() }
        tun = null
        stopForegroundCompat()
    }

    @Suppress("DEPRECATION")
    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE) else stopForeground(true)
    }

    override fun onRevoke() {
        android.util.Log.w(TAG, "VPN revoked by Android or another VPN took over")
        runCatching { tunnel?.stop() }
        tunnel = null
        runCatching { tun?.close() }
        tun = null
        prefs.edit().putBoolean(KEY_ENABLED, false)
            .putString(KEY_STATUS, "أوقف Android اتصال VPN أو استبدله VPN آخر").apply()
        stopForegroundCompat()
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        if (tunnel != null || tun != null) {
            stopTunnel()
            prefs.edit().putString(KEY_STATUS, "توقف اتصال VPN").apply()
        }
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = super.onBind(intent)

    companion object {
        const val ACTION_START = "com.netpulse.speedtest.limiter.START"
        const val ACTION_STOP = "com.netpulse.speedtest.limiter.STOP"
        const val ACTION_UPDATE = "com.netpulse.speedtest.limiter.UPDATE"
        const val KEY_ENABLED = "global_limiter_enabled"
        const val KEY_RATE = "global_limiter_rate"
        const val KEY_STATUS = "global_limiter_status"
        private const val CHANNEL = "global_limiter_channel"
        private const val NOTIFICATION_ID = 52
        private const val TAG = "LiveSpeedLimiter"
        private const val DEFAULT_RATE = 100L * 1024L
        private const val CONNECT_TIMEOUT = 10_000
        private const val UDP_TIMEOUT = 60_000
        private const val RELAY_BUFFER = 16 * 1024
    }
}
