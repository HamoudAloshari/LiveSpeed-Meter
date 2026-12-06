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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.coroutineContext

class LiveMeterService:Service(){
 private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Default)
 private val prefs by lazy{getSharedPreferences("live_meter",Context.MODE_PRIVATE)}
 private val channelId="live_speed_channel"
 override fun onCreate(){super.onCreate();prefs.edit().putBoolean("service_started",true).apply();createChannel();startForeground(41,buildNotification("↑ 0 KB/s    ↓ 0 KB/s","جارٍ بدء مراقبة الإنترنت"));scope.launch{monitor()}}
 private suspend fun monitor(){
  var rx=TrafficStats.getTotalRxBytes();var tx=TrafficStats.getTotalTxBytes();var time=SystemClock.elapsedRealtime()
  while(coroutineContext.isActive){
   delay(1000)
   val nr=TrafficStats.getTotalRxBytes();val nt=TrafficStats.getTotalTxBytes();val now=SystemClock.elapsedRealtime()
   val seconds=((now-time).coerceAtLeast(1L))/1000.0
   val down=if(nr>=rx)(nr-rx)/seconds else 0.0;val up=if(nt>=tx)(nt-tx)/seconds else 0.0
   rx=nr;tx=nt;time=now
   val key=SimpleDateFormat("yyyyMMdd",Locale.US).format(Date())
   val wifi=isTransport(NetworkCapabilities.TRANSPORT_WIFI);val cell=isTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
   val delta=((down+up)*seconds).toLong().coerceAtLeast(0L)
   val calendar=java.util.Calendar.getInstance()
   val hourKey=SimpleDateFormat("yyyyMMdd_HH",Locale.US).format(Date())
   val networkName=when{wifi->"Wi-Fi";cell->"بيانات الهاتف";else->"غير متصل"}
   val previousNetwork=prefs.getString("last_network_state","")
   val editor=prefs.edit()
   if(previousNetwork!=networkName){
    val stamp=SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.getDefault()).format(Date())
    val count=prefs.getInt("network_event_count",0)
    editor.putString("network_event_"+(count%100),stamp+"  •  "+networkName)
     .putInt("network_event_count",count+1).putString("last_network_state",networkName)
   }
   if(wifi)editor.putLong("hour_wifi_"+hourKey,prefs.getLong("hour_wifi_"+hourKey,0L)+delta)
   else if(cell)editor.putLong("hour_cell_"+hourKey,prefs.getLong("hour_cell_"+hourKey,0L)+delta)
   val wifiDay=prefs.getString("wifi_day",key)
   val cellDay=prefs.getString("cell_day",key)
   if(wifiDay!=key)editor.putLong("wifi_today",0).putString("wifi_day",key)
   if(cellDay!=key)editor.putLong("cell_today",0).putString("cell_day",key)
   if(wifi){val v=prefs.getLong("wifi_"+key,0)+delta;val base=if(wifiDay!=key)0L else prefs.getLong("wifi_today",0);editor.putLong("wifi_"+key,v).putLong("wifi_today",base+delta)}
   else if(cell){val v=prefs.getLong("cell_"+key,0)+delta;val base=if(cellDay!=key)0L else prefs.getLong("cell_today",0);editor.putLong("cell_"+key,v).putLong("cell_today",base+delta)}
   val todayWifi=if(wifi)(if(wifiDay!=key)0L else prefs.getLong("wifi_today",0))+delta else if(wifiDay!=key)0L else prefs.getLong("wifi_today",0)
   val todayCell=if(cell)(if(cellDay!=key)0L else prefs.getLong("cell_today",0))+delta else if(cellDay!=key)0L else prefs.getLong("cell_today",0)
   editor.putFloat("down",down.toFloat()).putFloat("up",up.toFloat()).putBoolean("wifi",wifi).putBoolean("cell",cell).putLong("today_bytes",todayWifi+todayCell).apply()
   checkLimit(todayWifi+todayCell)
   checkSpeed(down)
   val net=when{wifi->"Wi-Fi ●    بيانات ○";cell->"Wi-Fi ○    بيانات ●";else->"لا يوجد اتصال نشط"}
   val title="↑ "+formatRate(up)+"    ↓ "+formatRate(down)
   getSystemService(NotificationManager::class.java).notify(41,buildNotification(title,net+"  •  اليوم "+formatBytes(todayWifi+todayCell)))
   UsageWidgetProvider.refresh(this)
   sendBroadcast(Intent(ACTION_UPDATE).setPackage(packageName))
  }
 }
 private fun checkLimit(monthBytes:Long){
  if(!prefs.getBoolean("alerts",true))return
  val limit=(prefs.getString("limit_gb","5")?.toDoubleOrNull()?:5.0)*1073741824.0
  val cal=java.util.Calendar.getInstance();val month=String.format(Locale.US,"%04d%02d",cal.get(java.util.Calendar.YEAR),cal.get(java.util.Calendar.MONTH)+1)
  val last=prefs.getString("alert_month","")
  var total=0L
  val days=cal.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
  for(d in 1..days){val k=month+String.format(Locale.US,"%02d",d);total+=prefs.getLong("wifi_"+k,0)+prefs.getLong("cell_"+k,0)}
  if(total>=limit&&last!=month){
   prefs.edit().putString("alert_month",month).apply()
   val n=NotificationCompat.Builder(this,"usage_alert_channel").setSmallIcon(android.R.drawable.stat_notify_more)
    .setContentTitle("LiveSpeed Meter • تنبيه الاستخدام").setContentText("وصل استهلاكك الشهري إلى الحد المحدد.")
    .setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_HIGH).build()
   getSystemService(NotificationManager::class.java).notify(42,n)
  }
 }
 private fun checkSpeed(download:Double){
  if(!prefs.getBoolean("speed_alert",false))return
  val limit=(prefs.getString("speed_limit","10")?.toDoubleOrNull()?:10.0)*1048576.0
  val now=SystemClock.elapsedRealtime()
  val last=prefs.getLong("speed_alert_last",0L)
  if(download>=limit&&now-last>=300000L){
   prefs.edit().putLong("speed_alert_last",now).apply()
   val n=NotificationCompat.Builder(this,"usage_alert_channel").setSmallIcon(android.R.drawable.stat_notify_more)
    .setContentTitle("LiveSpeed Meter • تنبيه السرعة").setContentText("سرعة التنزيل تجاوزت الحد الذي حددته: "+formatRate(download))
    .setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_HIGH).build()
   getSystemService(NotificationManager::class.java).notify(43,n)
  }
 }
 private fun isTransport(t:Int):Boolean{val cm=getSystemService(ConnectivityManager::class.java);val caps=cm.activeNetwork?.let{cm.getNetworkCapabilities(it)}?:return false;return caps.hasTransport(t)}
 private fun buildNotification(title:String,detail:String):Notification{
  val open=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  val tint=when(prefs.getString("notify_color","blue")){"green"->android.graphics.Color.rgb(21,155,114);"red"->android.graphics.Color.rgb(224,82,82);else->android.graphics.Color.rgb(36,107,253)}
  return NotificationCompat.Builder(this,channelId).setSmallIcon(android.R.drawable.stat_sys_download)
   .setContentTitle(title).setContentText(detail).setStyle(NotificationCompat.BigTextStyle().bigText(title+"\n"+detail))
   .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false).setColor(tint)
   .setCategory(NotificationCompat.CATEGORY_SERVICE).setPriority(NotificationCompat.PRIORITY_LOW).build()
 }
 private fun createChannel(){
  if(Build.VERSION.SDK_INT>=26){
   val channel=NotificationChannel(channelId,"عداد السرعة المباشر",NotificationManager.IMPORTANCE_LOW)
   channel.description="سرعة الرفع والتنزيل واستهلاك البيانات لحظياً"
   getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
   val alert=NotificationChannel("usage_alert_channel","تنبيهات حد الاستخدام",NotificationManager.IMPORTANCE_DEFAULT)
   getSystemService(NotificationManager::class.java).createNotificationChannel(alert)
  }
 }
 private fun formatRate(v:Double)=when{v>=1048576->String.format(Locale.US,"%.1f MB/s",v/1048576);v>=1024->String.format(Locale.US,"%.0f KB/s",v/1024);else->String.format(Locale.US,"%.0f B/s",v)}
 private fun formatBytes(v:Long)=when{v>=1073741824L->String.format(Locale.US,"%.2f GB",v/1073741824.0);v>=1048576L->String.format(Locale.US,"%.1f MB",v/1048576.0);else->String.format(Locale.US,"%.0f KB",v/1024.0)}
 override fun onDestroy(){prefs.edit().putBoolean("service_started",false).apply();scope.cancel();super.onDestroy()}
 override fun onBind(intent:Intent?):IBinder?=null
 companion object{const val ACTION_UPDATE="com.netpulse.speedtest.LIVE_UPDATE"}
}