package com.netpulse.speedtest

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import kotlin.coroutines.coroutineContext

class LiveMeterService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val prefs by lazy { getSharedPreferences("live_meter", Context.MODE_PRIVATE) }
    private val channelId = "live_speed_channel"

    override fun onCreate() {
        super.onCreate()
        prefs.edit().putBoolean("service_started", true).apply()
        createChannel()
        startForeground(41, buildNotification("↑ 0 KB/s    ↓ 0 KB/s", "جارٍ بدء مراقبة الإنترنت"))
        scope.launch { monitor() }
    }

    private suspend fun monitor() {
        var lastRx = TrafficStats.getTotalRxBytes()
        var lastTx = TrafficStats.getTotalTxBytes()
        var lastTime = SystemClock.elapsedRealtime()
        while (coroutineContext.isActive) {
            delay(1000)
            val nowRx = TrafficStats.getTotalRxBytes()
            val nowTx = TrafficStats.getTotalTxBytes()
            val nowTime = SystemClock.elapsedRealtime()
            val seconds = ((nowTime - lastTime).coerceAtLeast(1L)) / 1000.0
            val down = if (nowRx >= lastRx) (nowRx - lastRx) / seconds else 0.0
            val up = if (nowTx >= lastTx) (nowTx - lastTx) / seconds else 0.0
            lastRx = nowRx; lastTx = nowTx; lastTime = nowTime
            val day = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
            val savedDay = prefs.getString("day", day)
            var today = prefs.getLong("today_bytes", 0L)
            if (savedDay != day) { today = 0L; prefs.edit().putString("day", day).apply() }
            today += ((down + up) * seconds).toLong()
            val wifi = isTransport(NetworkCapabilities.TRANSPORT_WIFI)
            val cell = isTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
            prefs.edit().putLong("today_bytes", today).putString("day", day)
                .putFloat("down", down.toFloat()).putFloat("up", up.toFloat())
                .putBoolean("wifi", wifi).putBoolean("cell", cell).apply()
            val net = when { wifi -> "Wi-Fi ●    بيانات ○"; cell -> "Wi-Fi ○    بيانات ●"; else -> "لا يوجد اتصال نشط" }
            val title = "↑ " + formatRate(up) + "    ↓ " + formatRate(down)
            getSystemService(NotificationManager::class.java).notify(41,
                buildNotification(title, net + "  •  اليوم " + formatBytes(today)))
            sendBroadcast(Intent(ACTION_UPDATE).setPackage(packageName))
        }
    }

    private fun isTransport(transport: Int): Boolean {
        val cm = getSystemService(ConnectivityManager::class.java)
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) } ?: return false
        return caps.hasTransport(transport)
    }
    private fun buildNotification(title: String, detail: String): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle(title).setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(title + "\n" + detail))
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE).setPriority(NotificationCompat.PRIORITY_LOW).build()
    }
    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(channelId, "عداد السرعة المباشر", NotificationManager.IMPORTANCE_LOW)
            channel.description = "سرعة الرفع والتنزيل واستهلاك البيانات لحظياً"
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
    private fun formatRate(bytes: Double): String = when {
        bytes >= 1048576 -> String.format(java.util.Locale.US, "%.1f MB/s", bytes / 1048576)
        bytes >= 1024 -> String.format(java.util.Locale.US, "%.0f KB/s", bytes / 1024)
        else -> String.format(java.util.Locale.US, "%.0f B/s", bytes)
    }
    private fun formatBytes(bytes: Long): String = when {
        bytes >= 1073741824L -> String.format(java.util.Locale.US, "%.2f GB", bytes / 1073741824.0)
        bytes >= 1048576L -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1048576.0)
        else -> String.format(java.util.Locale.US, "%.0f KB", bytes / 1024.0)
    }
    override fun onDestroy() { prefs.edit().putBoolean("service_started", false).apply(); scope.cancel(); super.onDestroy() }
    override fun onBind(intent: Intent?): IBinder? = null
    companion object { const val ACTION_UPDATE = "com.netpulse.speedtest.LIVE_UPDATE" }
}
