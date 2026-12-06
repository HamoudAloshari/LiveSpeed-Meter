package com.netpulse.speedtest

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale

private val Bg = Color(0xFF071426)
private val Panel = Color(0xFF10243B)
private val Cyan = Color(0xFF35D5E8)
private val Green = Color(0xFF4DE0A8)
private val Muted = Color(0xFF9CB2C8)

class MainActivity : ComponentActivity() {
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { launchMeter() }
    private fun launchMeter() {
        val i = Intent(this, LiveMeterService::class.java)
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var running by remember { mutableStateOf(false) }
            var down by remember { mutableFloatStateOf(0f) }
            var up by remember { mutableFloatStateOf(0f) }
            var today by remember { mutableLongStateOf(0L) }
            var wifi by remember { mutableStateOf(false) }
            var cell by remember { mutableStateOf(false) }
            var tab by remember { mutableStateOf("انطلق") }
            LaunchedEffect(Unit) {
                while (true) {
                    val p = getSharedPreferences("live_meter", MODE_PRIVATE)
                    down = p.getFloat("down", 0f); up = p.getFloat("up", 0f)
                    today = p.getLong("today_bytes", 0L)
                    wifi = p.getBoolean("wifi", false); cell = p.getBoolean("cell", false)
                    running = p.getBoolean("service_started", false)
                    delay(1000)
                }
            }
            MaterialTheme(colorScheme = darkColorScheme(primary = Cyan, background = Bg, surface = Panel)) {
                Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF102A45), Bg))).padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("LiveSpeed Meter", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
                            Text("عداد الإنترنت اللحظي", color = Muted, fontSize = 13.sp)
                        }
                        Text("● LIVE", color = Green, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(28.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SpeedCard("↓ التنزيل", rate(down), Modifier.weight(1f), Cyan)
                        SpeedCard("↑ الرفع", rate(up), Modifier.weight(1f), Green)
                    }
                    Spacer(Modifier.height(14.dp))
                    Surface(color = Panel, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(18.dp)) {
                            Text("استهلاك اليوم", color = Muted, fontSize = 13.sp)
                            Text(bytes(today), color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                                Text(if (wifi) "● Wi-Fi" else "○ Wi-Fi", color = if (wifi) Green else Muted)
                                Text(if (cell) "● بيانات" else "○ بيانات", color = if (cell) Green else Muted)
                            }
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    Button(onClick = {
                        if (!running) {
                            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                                askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                            else launchMeter()
                            running = true
                        } else {
                            stopService(Intent(this@MainActivity, LiveMeterService::class.java)); running = false
                        }
                    }, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp)) {
                        Text(if (running) "إيقاف العداد" else "تشغيل العداد", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.weight(1f))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        listOf("بيانات", "واي فاي", "انطلق").forEach { name ->
                            TextButton(onClick = { tab = name }) {
                                Text(name, color = if (tab == name) Cyan else Muted, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    if (tab == "بيانات") Text("الاستهلاك هو مجموع حركة بيانات الجهاز (رفعاً وتنزيلاً) منذ تشغيل العداد، ويُصفّر يومياً.", color = Muted, fontSize = 11.sp)
                    if (tab == "واي فاي") Text(if (wifi) "الشبكة النشطة: Wi-Fi" else if (cell) "الشبكة النشطة: بيانات الهاتف" else "لا توجد شبكة نشطة", color = Muted)
                }
            }
        }
    }
    private fun rate(v: Float) = when {
        v >= 1048576 -> String.format(Locale.US, "%.2f MB/s", v / 1048576)
        v >= 1024 -> String.format(Locale.US, "%.0f KB/s", v / 1024)
        else -> String.format(Locale.US, "%.0f B/s", v)
    }
    private fun bytes(v: Long) = when {
        v >= 1073741824L -> String.format(Locale.US, "%.2f GB", v / 1073741824.0)
        v >= 1048576L -> String.format(Locale.US, "%.1f MB", v / 1048576.0)
        else -> String.format(Locale.US, "%.0f KB", v / 1024.0)
    }
}

@Composable
private fun SpeedCard(title: String, value: String, modifier: Modifier, accent: Color) {
    Surface(color = Panel, shape = RoundedCornerShape(20.dp), modifier = modifier.height(132.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.Center) {
            Text(title, color = Muted, fontSize = 14.sp)
            Spacer(Modifier.height(12.dp))
            Text(value, color = accent, fontSize = 23.sp, fontWeight = FontWeight.Bold)
            Text("في الثانية", color = Muted, fontSize = 11.sp)
        }
    }
}
