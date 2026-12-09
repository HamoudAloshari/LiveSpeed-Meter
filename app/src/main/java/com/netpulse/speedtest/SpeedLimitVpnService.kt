package com.netpulse.speedtest

import android.app.*
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import com.wgtunnel.hevtunnel.TProxyService
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Local-only VPN data plane:
 * Android TUN -> hev tun2socks (TCP/UDP) -> loopback SOCKS5 -> protected direct sockets.
 * No remote VPN endpoint is used. The SOCKS5 relay applies aggregate byte-rate limits.
 */
class SpeedLimitVpnService : VpnService() {
    private var tun: ParcelFileDescriptor? = null
    private val started = AtomicBoolean(false)
    private val nativeStarted = AtomicBoolean(false)
    private var proxy: LocalSocks5RateLimitProxy? = null
    private var nativeThread: Thread? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopTunnel(); stopSelf(); return START_NOT_STICKY }
            ACTION_START -> startTunnel()
        }
        return START_STICKY
    }

    private fun startTunnel() {
        if (started.get()) return
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("LiveSpeed Meter • محدد السرعة")
            .setContentText("المحدد المحلي يعمل")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "محدد السرعة المحلي", NotificationManager.IMPORTANCE_LOW))
            startForeground(NOTIFICATION_ID, notification)
        } else {
            @Suppress("DEPRECATION") startForeground(NOTIFICATION_ID, notification)
        }

        try {
            val prefs = getSharedPreferences("live_meter", MODE_PRIVATE)
            val downKbps = prefs.getInt(KEY_DOWN, 0).coerceAtLeast(0)
            val upKbps = prefs.getInt(KEY_UP, 0).coerceAtLeast(0)
            proxy = LocalSocks5RateLimitProxy(this, 10808, downKbps * 1024L, upKbps * 1024L).also { it.start() }

            val builder = Builder()
                .setSession("LiveSpeed Meter • محدد السرعة المحلي")
                .setMtu(1500)
                .addAddress("10.77.0.1", 32)
                .addRoute("0.0.0.0", 0)
                .addAddress("fd00:77::1", 128)
                .addRoute("::", 0)
                .addDnsServer("1.1.1.1")
            tun = builder.establish() ?: error("تعذر إنشاء واجهة VPN المحلية")

            val config = """
                tunnel:
                  name: tun0
                  mtu: 1500
                  ipv4: 10.77.0.1
                  ipv6: 'fd00:77::1'
                  multi-queue: false
                socks5:
                  address: 127.0.0.1
                  port: 10808
                  udp: 'udp'
                misc:
                  log-level: warn
                  connect-timeout: 10000
                  tcp-read-write-timeout: 300000
                  udp-read-write-timeout: 60000
            """.trimIndent()
            val configFile = File(filesDir, "speed-limit-tun.yml")
            configFile.writeText(config)
            val fd = tun!!.fd
            started.set(true)
            nativeThread = Thread({
                try {
                    val ok = TProxyService.TProxyStartService(configFile.absolutePath, fd)
                    if (!ok) {
                        Log.e(TAG, "Hev tun2socks failed to start")
                        getSharedPreferences("live_meter", MODE_PRIVATE).edit()
                            .putBoolean("vpn_running", false)
                            .putString("vpn_error", "تعذر بدء محرك تمرير TCP/UDP").apply()
                        stopTunnel()
                    } else {
                        nativeStarted.set(true)
                        if (started.get()) {
                            getSharedPreferences("live_meter", MODE_PRIVATE).edit().putBoolean("vpn_running", true).remove("vpn_error").apply()
                        } else if (nativeStarted.getAndSet(false)) {
                            TProxyService.TProxyStopService()
                        }
                    }
                } catch (t: Throwable) {
                    Log.e(TAG, "Unable to start native tun2socks engine", t)
                    getSharedPreferences("live_meter", MODE_PRIVATE).edit()
                        .putString("vpn_error", t.message ?: "تعذر تشغيل محرك TCP/UDP").apply()
                    stopTunnel()
                }
            }, "LiveSpeed-Hev-Tun2Socks").apply { isDaemon = true; start() }

        } catch (t: Throwable) {
            Log.e(TAG, "VPN startup failed", t)
            getSharedPreferences("live_meter", MODE_PRIVATE).edit()
                .putBoolean("vpn_running", false)
                .putString("vpn_error", t.message ?: "تعذر تشغيل المحدد").apply()
            stopTunnel()
        }
    }

    private fun stopTunnel() {
        if (!started.getAndSet(false) && tun == null && proxy == null) return
        try {
            if (nativeStarted.getAndSet(false)) TProxyService.TProxyStopService()
        } catch (t: Throwable) { Log.w(TAG, "Native tunnel stop failed", t) }
        try { proxy?.close() } catch (_: Exception) {}
        proxy = null
        try { tun?.close() } catch (_: Exception) {}
        tun = null
        getSharedPreferences("live_meter", MODE_PRIVATE).edit().putBoolean("vpn_running", false).apply()
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE) else @Suppress("DEPRECATION") stopForeground(true)
    }

    override fun onRevoke() { stopTunnel(); stopSelf(); super.onRevoke() }
    override fun onDestroy() { stopTunnel(); super.onDestroy() }
    override fun onBind(intent: Intent?) = super.onBind(intent)

    companion object {
        const val ACTION_START = "com.netpulse.speedtest.action.START_SPEED_LIMIT_VPN"
        const val ACTION_STOP = "com.netpulse.speedtest.action.STOP_SPEED_LIMIT_VPN"
        const val KEY_DOWN = "vpn_down_kbps"
        const val KEY_UP = "vpn_up_kbps"
        private const val TAG = "SpeedLimitVpn"
        private const val CHANNEL_ID = "speed_limit_vpn"
        private const val NOTIFICATION_ID = 77
    }
}
