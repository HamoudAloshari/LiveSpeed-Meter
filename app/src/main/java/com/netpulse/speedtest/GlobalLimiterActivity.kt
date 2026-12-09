package com.netpulse.speedtest

import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class GlobalLimiterActivity : ComponentActivity() {
    private val vpnPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            startLimiter()
        } else {
            getSharedPreferences("live_meter", MODE_PRIVATE)
                .edit().putBoolean(GlobalLimiterVpnService.KEY_ENABLED, false).apply()
            recreate()
        }
    }

    private fun startLimiter() {
        val intent = Intent(this, GlobalLimiterVpnService::class.java).setAction(GlobalLimiterVpnService.ACTION_START)
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
    }

    private fun stopLimiter() {
        startService(Intent(this, GlobalLimiterVpnService::class.java).setAction(GlobalLimiterVpnService.ACTION_STOP))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("live_meter", MODE_PRIVATE)
        setContent {
            var enabled by remember { mutableStateOf(prefs.getBoolean(GlobalLimiterVpnService.KEY_ENABLED, false)) }
            var rate by remember { mutableLongStateOf(prefs.getLong(GlobalLimiterVpnService.KEY_RATE, 100L * 1024L)) }
            var expanded by remember { mutableStateOf(false) }
            val choices = listOf(
                50L * 1024L to "50 KB/s",
                100L * 1024L to "100 KB/s",
                200L * 1024L to "200 KB/s",
                300L * 1024L to "300 KB/s",
                500L * 1024L to "500 KB/s",
                1024L * 1024L to "1 MB/s"
            )
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF1769E8))) {
                Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    Text("محدد سرعة الإنترنت", fontSize = 23.sp)
                    Text("يطبق الحد نفسه على الرفع والتنزيل، على شبكة Wi-Fi أو بيانات الهاتف النشطة.")
                    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("الحد الأقصى لكل اتجاه")
                            Box {
                                OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text(choices.firstOrNull { it.first == rate }?.second ?: "100 KB/s")
                                }
                                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                    choices.forEach { choice ->
                                        DropdownMenuItem(text = { Text(choice.second) }, onClick = {
                                            rate = choice.first
                                            prefs.edit().putLong(GlobalLimiterVpnService.KEY_RATE, rate).apply()
                                            expanded = false
                                            if (enabled) startService(Intent(this@GlobalLimiterActivity, GlobalLimiterVpnService::class.java).setAction(GlobalLimiterVpnService.ACTION_UPDATE))
                                        })
                                    }
                                }
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(if (enabled) "المحدد يعمل" else "المحدد متوقف")
                                Switch(checked = enabled, onCheckedChange = { checked ->
                                    enabled = checked
                                    prefs.edit().putBoolean(GlobalLimiterVpnService.KEY_ENABLED, checked).apply()
                                    if (checked) {
                                        val prepare = VpnService.prepare(this@GlobalLimiterActivity)
                                        if (prepare == null) startLimiter() else vpnPermission.launch(prepare)
                                    } else {
                                        stopLimiter()
                                    }
                                })
                            }
                        }
                    }
                    Text("عند التفعيل سيطلب Android إذن إنشاء اتصال VPN محلي. لا يتصل التطبيق بخادم VPN خارجي.")
                    Text("ملاحظة: يسمح Android باتصال VPN نشط واحد فقط في الملف الشخصي.")
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(onClick = { finish() }, modifier = Modifier.fillMaxWidth()) { Text("رجوع") }
                }
            }
        }
    }
}
