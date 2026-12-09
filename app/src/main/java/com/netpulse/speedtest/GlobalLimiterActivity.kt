package com.netpulse.speedtest

import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val LimiterCairo = FontFamily(Font(R.font.cairo_variable, FontWeight.Normal), Font(R.font.cairo_variable, FontWeight.Bold), Font(R.font.cairo_variable, FontWeight.ExtraBold))

class GlobalLimiterActivity : ComponentActivity() {
    private val vpnPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) startLimiter()
        else {
            getSharedPreferences("live_meter", MODE_PRIVATE).edit()
                .putBoolean(GlobalLimiterVpnService.KEY_ENABLED, false)
                .putString(GlobalLimiterVpnService.KEY_STATUS, "متوقف: لم تمنح إذن VPN").apply()
            recreate()
        }
    }

    private fun startLimiter() {
        val i = Intent(this, GlobalLimiterVpnService::class.java).setAction(GlobalLimiterVpnService.ACTION_START)
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
    }

    private fun stopLimiter() {
        val i = Intent(this, GlobalLimiterVpnService::class.java).setAction(GlobalLimiterVpnService.ACTION_STOP)
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i) else startService(i)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("live_meter", MODE_PRIVATE)
        setContent {
            BackHandler { finish() }
            var enabled by remember { mutableStateOf(prefs.getBoolean(GlobalLimiterVpnService.KEY_ENABLED, false)) }
            var rate by remember { mutableLongStateOf(prefs.getLong(GlobalLimiterVpnService.KEY_RATE, 100L * 1024L)) }
            var status by remember { mutableStateOf(prefs.getString(GlobalLimiterVpnService.KEY_STATUS, "متوقف") ?: "متوقف") }
            var expanded by remember { mutableStateOf(false) }
            val choices = listOf(
                50L * 1024L to "50 KB/s", 100L * 1024L to "100 KB/s",
                200L * 1024L to "200 KB/s", 300L * 1024L to "300 KB/s",
                500L * 1024L to "500 KB/s", 1024L * 1024L to "1 MB/s"
            )
            LaunchedEffect(Unit) {
                while (true) {
                    enabled = prefs.getBoolean(GlobalLimiterVpnService.KEY_ENABLED, false)
                    status = prefs.getString(GlobalLimiterVpnService.KEY_STATUS, "متوقف") ?: "متوقف"
                    rate = prefs.getLong(GlobalLimiterVpnService.KEY_RATE, 100L * 1024L)
                    delay(500)
                }
            }
            val navy = Color(0xFF102A43)
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF1457A6), onSurface = navy), typography = Typography(defaultFontFamily = LimiterCairo)) {
                CompositionLocalProvider(LocalTextStyle provides LocalTextStyle.current.copy(fontFamily = LimiterCairo, textAlign = TextAlign.Center, color = Color(0xFF111827), fontSize = 12.sp)) {
                Column(
                    Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text("محدد سرعة الإنترنت", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = navy)
                    Text(
                        "حد أقصى مستقل للرفع والتنزيل على الشبكة النشطة.",
                        fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color(0xFF202B38)
                    )
                    Card(
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("السرعة القصوى لكل اتجاه", fontWeight = FontWeight.Bold, color = navy, fontSize = 12.sp)
                            Box {
                                OutlinedButton(
                                    onClick = { expanded = true },
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(choices.firstOrNull { it.first == rate }?.second ?: "100 KB/s",
                                        fontWeight = FontWeight.Bold, color = navy)
                                }
                                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                    choices.forEach { choice ->
                                        DropdownMenuItem(
                                            text = { Text(choice.second, fontWeight = FontWeight.SemiBold, color = navy) },
                                            onClick = {
                                                rate = choice.first
                                                prefs.edit().putLong(GlobalLimiterVpnService.KEY_RATE, rate).apply()
                                                expanded = false
                                                if (enabled) {
                                                    val i = Intent(this@GlobalLimiterActivity, GlobalLimiterVpnService::class.java)
                                                        .setAction(GlobalLimiterVpnService.ACTION_UPDATE)
                                                    startService(i)
                                                }
                                            },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(color = Color(0xFFE1E7ED))
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(if (enabled) "تشغيل المحدد" else "المحدد متوقف",
                                        fontWeight = FontWeight.Bold, color = navy, fontSize = 14.sp)
                                    Text(status, fontWeight = FontWeight.Medium, color = Color(0xFF34495E), fontSize = 12.sp)
                                }
                                Switch(checked = enabled, onCheckedChange = { checked ->
                                    if (checked) {
                                        prefs.edit().putBoolean(GlobalLimiterVpnService.KEY_ENABLED, true)
                                            .putString(GlobalLimiterVpnService.KEY_STATUS, "جارٍ إنشاء اتصال VPN…").apply()
                                        val prepare = VpnService.prepare(this@GlobalLimiterActivity)
                                        if (prepare == null) startLimiter() else vpnPermission.launch(prepare)
                                    } else {
                                        prefs.edit().putBoolean(GlobalLimiterVpnService.KEY_ENABLED, false)
                                            .putString(GlobalLimiterVpnService.KEY_STATUS, "جارٍ الإيقاف…").apply()
                                        stopLimiter()
                                    }
                                })
                            }
                        }
                    }
                    Text(
                        "يتطلب Android إذن VPN محلياً. لا يستخدم التطبيق خادماً خارجياً. لا يمكن تشغيل VPN آخر بالتزامن.",
                        color = Color(0xFF34495E), fontWeight = FontWeight.Medium, fontSize = 12.sp
                    )
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(
                        onClick = { finish() }, modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 5.dp)
                    ) { Text("رجوع", fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}
