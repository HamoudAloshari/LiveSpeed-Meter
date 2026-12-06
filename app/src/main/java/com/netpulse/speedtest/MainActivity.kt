package com.netpulse.speedtest

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Navy = Color(0xFF071426)
private val Panel = Color(0xFF10243B)
private val Cyan = Color(0xFF35D5E8)
private val Mint = Color(0xFF4DE0B5)
private val Muted = Color(0xFF9CB2C8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { NetPulseApp() }
    }
}

@Composable
fun NetPulseApp() {
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var stage by remember { mutableStateOf("جاهز لقياس اتصالك") }
    var download by remember { mutableStateOf(0.0) }
    var upload by remember { mutableStateOf(0.0) }
    var ping by remember { mutableStateOf(0.0) }
    var jitter by remember { mutableStateOf(0.0) }
    var error by remember { mutableStateOf<String?>(null) }
    var history by remember { mutableStateOf(listOf<SpeedTestResult>()) }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = Cyan, secondary = Mint, background = Navy, surface = Panel,
        onBackground = Color.White, onSurface = Color.White
    )) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0B2138), Navy)))) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = RoundedCornerShape(14.dp), color = Cyan.copy(alpha = .14f)) {
                            Icon(Icons.Default.NetworkCheck, null, tint = Cyan, modifier = Modifier.padding(12.dp).size(28.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("NetPulse", fontSize = 25.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                            Text("اختبار سرعة الإنترنت", color = Muted, fontSize = 13.sp)
                        }
                        Surface(shape = CircleShape, color = Mint.copy(alpha = .12f)) {
                            Text("LIVE", color = Mint, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp))
                        }
                    }
                    Spacer(Modifier.height(28.dp))
                    Text(stage, color = Muted, fontSize = 14.sp)
                    Spacer(Modifier.height(12.dp))
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(230.dp)) {
                        Canvas(Modifier.fillMaxSize()) {
                            drawArc(Color.White.copy(alpha = .08f), 135f, 270f, false, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 15.dp.toPx(), cap = StrokeCap.Round))
                            drawArc(Brush.sweepGradient(listOf(Cyan, Mint, Cyan)), 135f, if (running) 210f else 270f, false, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 15.dp.toPx(), cap = StrokeCap.Round))
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Speed, null, tint = Cyan, modifier = Modifier.size(27.dp))
                            Text(if (running) "..." else String.format(Locale.US, "%.1f", download), fontSize = 43.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            Text("Mbps DOWNLOAD", fontSize = 10.sp, color = Muted, letterSpacing = 1.5.sp)
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    Button(
                        onClick = {
                            if (!running) {
                                running = true; error = null
                                scope.launch {
                                    try {
                                        val engine = SpeedTestEngine()
                                        stage = "قياس زمن الاستجابة..."
                                        val latency = engine.measureLatency()
                                        ping = latency.first; jitter = latency.second
                                        stage = "اختبار سرعة التنزيل..."
                                        download = engine.measureDownload()
                                        stage = "اختبار سرعة الرفع..."
                                        upload = engine.measureUpload()
                                        stage = "اكتمل الاختبار"
                                        history = (listOf(SpeedTestResult(download, upload, ping, jitter, System.currentTimeMillis())) + history).take(10)
                                    } catch (t: Throwable) {
                                        error = t.message ?: "تعذر إكمال الاختبار. تحقق من الاتصال وحاول مجدداً."
                                        stage = "لم يكتمل الاختبار"
                                    } finally { running = false }
                                }
                            }
                        },
                        enabled = !running,
                        colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Navy),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth().height(58.dp)
                    ) {
                        Text(if (running) "جارٍ الاختبار..." else "ابدأ اختبار السرعة", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    }
                    if (error != null) {
                        Spacer(Modifier.height(10.dp))
                        Text(error!!, color = Color(0xFFFF9B9B), fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(24.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetricCard("سرعة الرفع", upload, "Mbps", Modifier.weight(1f), Mint)
                        MetricCard("Ping", ping, "ms", Modifier.weight(1f), Cyan)
                        MetricCard("Jitter", jitter, "ms", Modifier.weight(1f), Color(0xFFFFC66D))
                    }
                    Spacer(Modifier.height(24.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.History, null, tint = Cyan)
                        Spacer(Modifier.width(8.dp))
                        Text("سجل الاختبارات", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(10.dp))
                }
                if (history.isEmpty()) {
                    item { Text("ستظهر نتائجك السابقة هنا بعد أول اختبار.", color = Muted, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) }
                } else {
                    items(history.size) { i ->
                        val h = history[i]
                        Surface(color = Panel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column {
                                    Text(String.format(Locale.US, "%.1f Mbps", h.download), color = Cyan, fontWeight = FontWeight.Bold)
                                    Text(String.format(Locale.US, "رفع %.1f • Ping %.0f ms", h.upload, h.ping), color = Muted, fontSize = 12.sp)
                                }
                                Text(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(h.time)), color = Muted)
                            }
                        }
                    }
                }
                item {
                    Spacer(Modifier.height(18.dp))
                    Text("الخادم: Cloudflare Speed Test  •  النتائج تقيس المسار إلى الخادم", color = Muted, fontSize = 10.sp)
                    Text("قد تختلف النتيجة حسب الشبكة والخادم وازدحام الاتصال.", color = Muted, fontSize = 10.sp)
                }
            }
        }
    }
}

@Composable
private fun MetricCard(title: String, value: Double, unit: String, modifier: Modifier, accent: Color) {
    Surface(modifier = modifier.height(94.dp), color = Panel, shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.Center) {
            Text(title, color = Muted, fontSize = 11.sp)
            Spacer(Modifier.height(7.dp))
            Text(String.format(Locale.US, "%.1f", value), color = accent, fontSize = 23.sp, fontWeight = FontWeight.Bold)
            Text(unit, color = Muted, fontSize = 10.sp)
        }
    }
}

data class SpeedTestResult(val download: Double, val upload: Double, val ping: Double, val jitter: Double, val time: Long)
