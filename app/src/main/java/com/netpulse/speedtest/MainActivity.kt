package com.netpulse.speedtest

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.provider.Settings
import android.os.Process
import kotlinx.coroutines.withContext
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.CompositionLocalProvider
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
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val Bg=Color(0xFFF3F6FB)
private val Navy=Color(0xFF102A43)
private val Blue=Color(0xFF1769E8)
private val BluePale=Color(0xFFE8F1FF)
private val Green=Color(0xFF07865B)
private val GreenPale=Color(0xFFE5F7EF)
private val Red=Color(0xFFD9364F)
private val RedPale=Color(0xFFFFE9ED)
private val Gray=Color(0xFF202B38)
private val White=Color.White
private val CairoFamily=FontFamily(Font(R.font.cairo_variable, FontWeight.Normal), Font(R.font.cairo_variable, FontWeight.Bold), Font(R.font.cairo_variable, FontWeight.ExtraBold))
private val Border=Color(0xFFE1E8F0)

class MainActivity:ComponentActivity(){
 private val permission=registerForActivityResult(ActivityResultContracts.RequestPermission()){granted->if(granted)startMonitor()}
 private fun startMonitor(){val i=Intent(this,LiveMeterService::class.java);if(Build.VERSION.SDK_INT>=26)startForegroundService(i) else startService(i)}
 private fun stopMonitor(){stopService(Intent(this,LiveMeterService::class.java))}
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)permission.launch(Manifest.permission.POST_NOTIFICATIONS) else startMonitor()
  setContent {
   val p=getSharedPreferences("live_meter",MODE_PRIVATE)
   val pageStack = remember { mutableStateListOf("الرئيسية") }
   val page = pageStack.last()
   val navigate: (String) -> Unit = { destination -> if (pageStack.lastOrNull() != destination) pageStack.add(destination) }
   BackHandler(enabled = pageStack.size > 1) { pageStack.removeAt(pageStack.lastIndex) }
   var running by remember{mutableStateOf(p.getBoolean("service_started",false))}
   var down by remember{mutableFloatStateOf(0f)}
   var up by remember{mutableFloatStateOf(0f)}
   var wifi by remember{mutableStateOf(false)}
   var cell by remember{mutableStateOf(false)}
   var menu by remember{mutableStateOf(false)}
   var offset by remember{mutableIntStateOf(0)}
   var refresh by remember{mutableIntStateOf(0)}
   LaunchedEffect(Unit){while(true){down=p.getFloat("down",0f);up=p.getFloat("up",0f);wifi=p.getBoolean("wifi",false);cell=p.getBoolean("cell",false);running=p.getBoolean("service_started",false);refresh++;delay(1000)}}
   MaterialTheme(colorScheme=lightColorScheme(primary=Blue,background=Bg,surface=White), typography=Typography(defaultFontFamily=CairoFamily)){
    CompositionLocalProvider(LocalTextStyle provides LocalTextStyle.current.copy(fontFamily=CairoFamily, textAlign=TextAlign.Center, color=Navy, fontSize=12.sp)){
    Column(Modifier.fillMaxSize().background(Bg)){
     Row(Modifier.fillMaxWidth().background(White).padding(horizontal=12.dp, vertical=9.dp),verticalAlignment=Alignment.CenterVertically){
      Column(Modifier.weight(1f)){Text("LiveSpeed Meter",fontSize=19.sp,fontWeight=FontWeight.ExtraBold,color=Navy);Text("Your Internet. Every Second.",fontSize=11.sp,color=Gray)}
      Box{TextButton(onClick={menu=true}){Text("⋮",fontSize=30.sp,fontWeight=FontWeight.Bold,color=Navy)};DropdownMenu(expanded=menu,onDismissRequest={menu=false}){
       DropdownMenuItem(text={Text(if(running)"إيقاف المراقبة" else "بدء المراقبة",color=if(running)Red else Green,fontWeight=FontWeight.Bold)},onClick={menu=false;if(running)stopMonitor() else startMonitor();running=!running})
       DropdownMenuItem(text={Text("الرئيسية")},onClick={menu=false;navigate("الرئيسية")})
       DropdownMenuItem(text={Text("استهلاك التطبيقات")},onClick={menu=false;navigate("التطبيقات")})
       DropdownMenuItem(text={Text("اختبار السرعة")},onClick={menu=false;navigate("اختبار السرعة")})
       DropdownMenuItem(text={Text("الإعدادات")},onClick={menu=false;navigate("الإعدادات")})
       DropdownMenuItem(text={Text("محدد سرعة الإنترنت")},onClick={menu=false;startActivity(Intent(this@MainActivity,GlobalLimiterActivity::class.java))})
       DropdownMenuItem(text={Text("عن التطبيق")},onClick={menu=false;navigate("عن التطبيق")})
      }}
     }
     Row(Modifier.fillMaxWidth().background(if(running)GreenPale else RedPale).padding(horizontal=12.dp,vertical=5.dp),verticalAlignment=Alignment.CenterVertically){
      Text(if(running)"●" else "●",color=if(running)Green else Red,fontSize=11.sp)
      Spacer(Modifier.width(8.dp));Text(if(running)"المراقبة تعمل الآن" else "المراقبة متوقفة",color=if(running)Green else Red,fontWeight=FontWeight.Bold,fontSize=12.sp)
      Spacer(Modifier.weight(1f));Text(if(wifi)"Wi-Fi متصل" else if(cell)"بيانات الهاتف" else "لا يوجد اتصال",color=Navy,fontSize=11.sp)
     }
     when(page){
      "الرئيسية"->Home(p,down,up,wifi,cell,offset){offset=it}
      "الإعدادات"->SettingsPage(p){refresh++}
      "التطبيقات"->AppUsagePage(this@MainActivity)
      "اختبار السرعة"->SpeedTestPage()
      else->AboutPage(this@MainActivity)
     }
    }
    }
   }
  }
 }
}

@Composable private fun CardBox(content:@Composable ColumnScope.()->Unit){
 Surface(color=White,shape=RoundedCornerShape(12.dp),shadowElevation=2.dp,modifier=Modifier.fillMaxWidth()){Column(Modifier.padding(8.dp),verticalArrangement=Arrangement.spacedBy(4.dp),content=content)}
}
@Composable private fun Home(p:android.content.SharedPreferences,down:Float,up:Float,wifi:Boolean,cell:Boolean,offset:Int,onOffset:(Int)->Unit){
 val cal=Calendar.getInstance().apply{add(Calendar.MONTH,offset)}
 val year=cal.get(Calendar.YEAR);val month=cal.get(Calendar.MONTH);val days=cal.getActualMaximum(Calendar.DAY_OF_MONTH)
 val entries=(1..days).map{d->val k=String.format(Locale.US,"%04d%02d%02d",year,month+1,d);Triple(d,p.getLong("wifi_"+k,0),p.getLong("cell_"+k,0))}
 val wifiTotal=entries.sumOf{it.second};val cellTotal=entries.sumOf{it.third}
 LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(8.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
  item{Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){
   SpeedCard("↓  سرعة التنزيل",formatSpeed(down,p),Red,RedPale,Modifier.weight(1f))
   SpeedCard("↑  سرعة الرفع",formatSpeed(up,p),Green,GreenPale,Modifier.weight(1f))
  }}
  item{CardBox{
   Text("حالة الاتصال",color=Gray,fontSize=12.sp,fontWeight=FontWeight.SemiBold)
   Spacer(Modifier.height(5.dp))
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
    NetworkStatus("Wi-Fi",wifi,Blue);NetworkStatus("بيانات الهاتف",cell,Green)
   }
  }}
  item{CardBox{
   Text("ملخص الاستهلاك الشهري",color=Navy,fontSize=13.sp,fontWeight=FontWeight.Bold)
   Spacer(Modifier.height(10.dp))
   Text(formatBytes(wifiTotal+cellTotal),color=Navy,fontSize=29.sp,fontWeight=FontWeight.ExtraBold)
   Spacer(Modifier.height(4.dp))
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("Wi-Fi  "+formatBytes(wifiTotal),color=Blue,fontSize=12.sp,fontWeight=FontWeight.Bold);Text("بيانات الهاتف  "+formatBytes(cellTotal),color=Green,fontSize=12.sp,fontWeight=FontWeight.Bold)}
  }}
  item{CardBox{
   Text("الاستهلاك خلال آخر 24 ساعة",color=Navy,fontSize=15.sp,fontWeight=FontWeight.Bold)
   Spacer(Modifier.height(12.dp))
   val now=Calendar.getInstance()
   val hourly=(0..23).map{back->val c=(now.clone() as Calendar).apply{add(Calendar.HOUR_OF_DAY,-(23-back))};val key=SimpleDateFormat("yyyyMMdd_HH",Locale.US).format(c.time);p.getLong("hour_wifi_"+key,0L)+p.getLong("hour_cell_"+key,0L)}
   val peak=(hourly.maxOrNull()?:0L).coerceAtLeast(1L)
   Row(Modifier.fillMaxWidth().height(104.dp),horizontalArrangement=Arrangement.spacedBy(3.dp),verticalAlignment=Alignment.Bottom){
    hourly.forEachIndexed{index,value->Column(Modifier.weight(1f).fillMaxHeight(),verticalArrangement=Arrangement.Bottom,horizontalAlignment=Alignment.CenterHorizontally){
     Box(Modifier.fillMaxWidth().weight((value.toFloat()/peak).coerceAtLeast(0.04f)).background(Blue,RoundedCornerShape(topStart=4.dp,topEnd=4.dp)))
     Spacer(Modifier.height(3.dp))
     if(index%4==0)Text(String.format(Locale.US,"%02d",((now.get(Calendar.HOUR_OF_DAY)-23+index+24*3)%24)),fontSize=8.sp,color=Gray) else Spacer(Modifier.height(10.dp))
    }}
   }
   Spacer(Modifier.height(8.dp))
   Text("تُسجل البيانات بالساعات منذ بدء المراقبة.",color=Gray,fontSize=10.sp)
  }}
  item{CardBox{
   Text("توقع استهلاك الباقة",color=Navy,fontSize=15.sp,fontWeight=FontWeight.Bold)
   val limitGb=(p.getString("limit_gb","5")?.toDoubleOrNull()?:5.0).coerceAtLeast(0.1)
   val monthUsed=(wifiTotal+cellTotal).toDouble()/1073741824.0
   val dayOfMonth=Calendar.getInstance().get(Calendar.DAY_OF_MONTH).coerceAtLeast(1)
   val dailyAverage=monthUsed/dayOfMonth
   val remaining=(limitGb-monthUsed).coerceAtLeast(0.0)
   val daysLeft=if(dailyAverage>0.000001)remaining/dailyAverage else Double.POSITIVE_INFINITY
   Spacer(Modifier.height(8.dp))
   Text(String.format(Locale.getDefault(),"المستهلك: %.2f من %.1f GB",monthUsed,limitGb),color=Navy,fontSize=13.sp)
   Text(if(daysLeft.isFinite())String.format(Locale.getDefault(),"المتبقي وفق المتوسط الحالي: %.1f يوم",daysLeft) else "لا توجد بيانات كافية لتقدير موعد النفاد",color=if(remaining<=0)Red else Green,fontSize=12.sp,fontWeight=FontWeight.Bold)
   Text("تقدير تقريبي يعتمد على متوسط الاستهلاك منذ بداية الشهر، وليس ضماناً.",color=Gray,fontSize=10.sp)
  }}
  item{CardBox{
   Text("سجل تغيّرات الاتصال",color=Navy,fontSize=15.sp,fontWeight=FontWeight.Bold)
   val count=p.getInt("network_event_count",0)
   if(count==0)Text("سيظهر السجل عند حدوث اتصال أو انقطاع جديد.",color=Gray,fontSize=11.sp)
   else (0 until minOf(count,8)).forEach{idx->val pos=(count-1-idx)%100;Text(p.getString("network_event_"+pos,"")?:"",color=Gray,fontSize=11.sp,modifier=Modifier.padding(vertical=1.dp))}
  }}
  item{CardBox{
   Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
    Text("سجل الاستهلاك اليومي",color=Navy,fontSize=15.sp,fontWeight=FontWeight.Bold)
    Text("شهري",color=Blue,fontSize=11.sp,fontWeight=FontWeight.Bold)
   }
   Spacer(Modifier.height(10.dp))
   Row(Modifier.fillMaxWidth().background(BluePale,RoundedCornerShape(9.dp)).padding(10.dp),horizontalArrangement=Arrangement.SpaceBetween){
    Text("اليوم",color=Navy,fontWeight=FontWeight.Bold,fontSize=11.sp);Text("Wi-Fi",color=Blue,fontWeight=FontWeight.Bold,fontSize=11.sp);Text("بيانات الهاتف",color=Green,fontWeight=FontWeight.Bold,fontSize=11.sp)
   }
   entries.forEach{(d,w,c)->Row(Modifier.fillMaxWidth().padding(vertical=9.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
    Text(String.format(Locale.US,"%02d",d),color=Navy,fontSize=12.sp);Text(formatBytes(w),color=Blue,fontSize=12.sp);Text(formatBytes(c),color=Green,fontSize=12.sp)
   };HorizontalDivider(color=Border,thickness=0.6.dp)}
   Spacer(Modifier.height(8.dp))
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
    TextButton(onClick={onOffset(offset-1)}){Text("‹ الشهر السابق")}
    Text(SimpleDateFormat("MMMM yyyy",Locale.getDefault()).format(cal.time),color=Navy,fontWeight=FontWeight.Bold,fontSize=12.sp)
    TextButton(onClick={if(offset<0)onOffset(offset+1)}){Text("الشهر التالي ›")}
   }
  }}
  item{Text("يبدأ تسجيل الاستهلاك من لحظة تشغيل المراقبة، ولا يستعيد بيانات الأيام السابقة.",color=Gray,fontSize=10.sp,modifier=Modifier.padding(horizontal=4.dp))}
 }
}
@Composable private fun SpeedCard(title:String,value:String,color:Color,pale:Color,modifier:Modifier){
 Surface(color=White,shape=RoundedCornerShape(18.dp),shadowElevation=2.dp,modifier=modifier.height(138.dp)){
  Column(Modifier.fillMaxSize().padding(14.dp),verticalArrangement=Arrangement.Center){
   Text(title,color=color,fontWeight=FontWeight.Bold,fontSize=12.sp)
   Spacer(Modifier.height(5.dp));Text(value,color=Navy,fontSize=20.sp,fontWeight=FontWeight.ExtraBold)
   Spacer(Modifier.height(3.dp));Box(Modifier.background(pale,RoundedCornerShape(6.dp)).padding(horizontal=8.dp,vertical=4.dp)){Text("مباشر",color=color,fontSize=10.sp,fontWeight=FontWeight.Bold)}
  }
 }
}
@Composable private fun NetworkStatus(name:String,active:Boolean,color:Color){
 Row(verticalAlignment=Alignment.CenterVertically){Text("●",color=if(active)color else Color(0xFFB7C1CD),fontSize=15.sp);Spacer(Modifier.width(7.dp));Text(name,color=if(active)color else Gray,fontWeight=FontWeight.Bold,fontSize=12.sp)}
}
@Composable private fun SettingsPage(p:android.content.SharedPreferences,onRefresh:()->Unit){
 var limit by remember{mutableStateOf(p.getString("limit_gb","5")?:"5")}
 var alerts by remember{mutableStateOf(p.getBoolean("alerts",true))}
 var unit by remember{mutableStateOf(p.getString("speed_unit","auto")?:"auto")}
 var speedAlert by remember{mutableStateOf(p.getBoolean("speed_alert",false))}
 var speedLimit by remember{mutableStateOf(p.getString("speed_limit","10")?:"10")}
 LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(9.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
  item{Text("الإعدادات",color=Navy,fontSize=18.sp,fontWeight=FontWeight.ExtraBold)}
  item{CardBox{Text("حد الاستهلاك الشهري",color=Navy,fontWeight=FontWeight.Bold);Row(verticalAlignment=Alignment.CenterVertically){Switch(alerts,{alerts=it;p.edit().putBoolean("alerts",it).apply()});Text("تفعيل تنبيه الحد الشهري",color=Gray,fontSize=12.sp)};OutlinedTextField(limit,{limit=it.filter{c->c.isDigit()||c=='.'};p.edit().putString("limit_gb",limit).apply()},label={Text("الحد بالجيجابايت")},singleLine=true,modifier=Modifier.fillMaxWidth())}}
  item{CardBox{Text("تنبيه سرعة التنزيل",color=Navy,fontWeight=FontWeight.Bold);Row(verticalAlignment=Alignment.CenterVertically){Switch(speedAlert,{speedAlert=it;p.edit().putBoolean("speed_alert",it).apply()});Text("تفعيل التنبيه",color=Gray,fontSize=12.sp)};OutlinedTextField(speedLimit,{speedLimit=it.filter{c->c.isDigit()||c=='.'};p.edit().putString("speed_limit",speedLimit).apply()},label={Text("الحد MB/s")},singleLine=true,modifier=Modifier.fillMaxWidth())}}
  item{CardBox{Text("وحدة السرعة",color=Navy,fontWeight=FontWeight.Bold);listOf("auto" to "تلقائي","KB" to "KB/s","MB" to "MB/s").forEach{(v,label)->Row(verticalAlignment=Alignment.CenterVertically){RadioButton(unit==v,{unit=v;p.edit().putString("speed_unit",v).apply()});Text(label,color=Gray)}}}}
  item{Text("تغيير وحدة السرعة يؤثر على العرض داخل التطبيق.",color=Gray,fontSize=11.sp)}
 }
}
@Composable private fun AboutPage(activity:ComponentActivity){
 LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
  item{CardBox{Text("LiveSpeed Meter",color=Navy,fontSize=24.sp,fontWeight=FontWeight.ExtraBold);Text("Your Internet. Every Second.",color=Blue);Spacer(Modifier.height(8.dp));Text("مراقبة سرعة الإنترنت واستهلاك البيانات بشكل مباشر.",color=Gray,fontSize=13.sp)}}
  item{Button(onClick={val i=Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,"LiveSpeed Meter - Your Internet. Every Second.");activity.startActivity(Intent.createChooser(i,"مشاركة التطبيق"))},modifier=Modifier.fillMaxWidth()){Text("مشاركة التطبيق")}}
  item{OutlinedButton(onClick={activity.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/HamoudAloshari/LiveSpeed-Meter")))},modifier=Modifier.fillMaxWidth()){Text("التواصل مع المطور")}}
  item{CardBox{Text("الخصوصية",color=Navy,fontWeight=FontWeight.Bold);Text("تُستخدم إحصاءات حركة الشبكة في Android لحساب السرعة والاستهلاك. تُحفظ الإحصاءات محلياً على الجهاز ولا يقرأ التطبيق محتوى التصفح أو كلمات المرور.",color=Gray,fontSize=12.sp)}}
 }
}
@Composable private fun SpeedTestPage(){
 var running by remember{mutableStateOf(false)}
 var result by remember{mutableStateOf<SpeedTestResult?>(null)}
 var error by remember{mutableStateOf<String?>(null)}
 val scope=rememberCoroutineScope()
 LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
  item{Text("اختبار سرعة الإنترنت",color=Navy,fontSize=21.sp,fontWeight=FontWeight.ExtraBold)}
  item{CardBox{
   Text("اختبار فعلي عبر خوادم الإنترنت",color=Navy,fontWeight=FontWeight.Bold)
   Text("يقيس سرعة التنزيل والرفع، ومتوسط زمن الاستجابة والتذبذب ونسبة فشل محاولات الاتصال.",color=Gray,fontSize=12.sp)
   Spacer(Modifier.height(10.dp))
   Button(enabled=!running,onClick={
    running=true;error=null
    scope.launch{
     try{result=withContext(kotlinx.coroutines.Dispatchers.IO){SpeedTestRunner.run()}}
     catch(e:Exception){error=e.message?:"تعذر إكمال الاختبار"}
     finally{running=false}
    }
   },modifier=Modifier.fillMaxWidth()){Text(if(running)"جارٍ الاختبار..." else "ابدأ اختبار السرعة")}
   if(running){Spacer(Modifier.height(10.dp));LinearProgressIndicator(Modifier.fillMaxWidth())}
  }}
  result?.let{r->
   item{CardBox{
    Text("سرعة التنزيل",color=Blue,fontSize=12.sp);Text(String.format(Locale.US,"%.2f Mbps",r.downloadMbps),color=Navy,fontSize=28.sp,fontWeight=FontWeight.ExtraBold)
    Spacer(Modifier.height(8.dp));Text("سرعة الرفع",color=Green,fontSize=12.sp);Text(String.format(Locale.US,"%.2f Mbps",r.uploadMbps),color=Navy,fontSize=25.sp,fontWeight=FontWeight.Bold)
   }}
   item{CardBox{
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("Ping",color=Gray);Text(String.format(Locale.US,"%.1f ms",r.pingMs),color=Navy,fontWeight=FontWeight.Bold)}
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("Jitter",color=Gray);Text(String.format(Locale.US,"%.1f ms",r.jitterMs),color=Navy,fontWeight=FontWeight.Bold)}
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("فشل الاتصال",color=Gray);Text(String.format(Locale.US,"%.1f%%",r.packetLoss),color=if(r.packetLoss>0)Red else Green,fontWeight=FontWeight.Bold)}
   }}
  }
  error?.let{message->item{Text("تعذر الاختبار: "+message,color=Red,fontSize=12.sp)}}
  item{Text("ملاحظة: Ping وJitter وفقدان الحزم محسوبة من 8 طلبات HTTP تجريبية، وليست قياس ICMP خاماً. النتائج تتأثر بالخادم والاتصال ووقت الاختبار.",color=Gray,fontSize=10.sp)}
 }
}

private data class AppTraffic(val label:String,val rx:Long,val tx:Long)
private fun hasUsageAccess(context:Context):Boolean{
 val appOps=context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
 return appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,Process.myUid(),context.packageName)==AppOpsManager.MODE_ALLOWED
}
private fun loadAppTraffic(context:Context):List<AppTraffic>{
 val manager=context.getSystemService(Context.NETWORK_STATS_SERVICE) as NetworkStatsManager
 val end=System.currentTimeMillis()
 val start=Calendar.getInstance().apply{set(Calendar.DAY_OF_MONTH,1);set(Calendar.HOUR_OF_DAY,0);set(Calendar.MINUTE,0);set(Calendar.SECOND,0)}.timeInMillis
 val result=mutableListOf<AppTraffic>()
 for(app in context.packageManager.getInstalledApplications(0)){
  var rx=0L;var tx=0L
  for(type in listOf(android.net.ConnectivityManager.TYPE_WIFI,android.net.ConnectivityManager.TYPE_MOBILE)){
   try{
    val stats=manager.queryDetailsForUid(type,null,start,end,app.uid)
    val bucket=NetworkStats.Bucket()
    while(stats.hasNextBucket())if(stats.getNextBucket(bucket)){rx+=bucket.rxBytes;tx+=bucket.txBytes}
    stats.close()
   }catch(_:Exception){}
  }
  if(rx+tx>0)result.add(AppTraffic(context.packageManager.getApplicationLabel(app).toString(),rx,tx))
 }
 return result.sortedByDescending{it.rx+it.tx}.take(40)
}
@Composable private fun AppUsagePage(activity:ComponentActivity){
 var allowed by remember{mutableStateOf(hasUsageAccess(activity))}
 var rows by remember{mutableStateOf(emptyList<AppTraffic>())}
 var loading by remember{mutableStateOf(false)}
 LaunchedEffect(allowed){if(allowed){loading=true;rows=withContext(kotlinx.coroutines.Dispatchers.IO){loadAppTraffic(activity)};loading=false}}
 LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
  item{Text("استهلاك التطبيقات",color=Navy,fontSize=21.sp,fontWeight=FontWeight.ExtraBold)}
  if(!allowed)item{CardBox{
   Text("يلزم تفعيل صلاحية الوصول إلى بيانات الاستخدام",color=Navy,fontWeight=FontWeight.Bold)
   Text("افتح إعدادات الوصول إلى بيانات الاستخدام واسمح لـ LiveSpeed Meter. قد تختلف البيانات المتاحة حسب إصدار أندرويد والشركة المصنّعة.",color=Gray,fontSize=12.sp)
   Spacer(Modifier.height(8.dp))
   Button(onClick={activity.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))}){Text("فتح إعدادات الصلاحية")}
  }} else {
   item{Text("إحصاءات الشبكة منذ بداية الشهر. قد لا يعرض أندرويد بيانات جميع التطبيقات أو كل أنواع الشبكات.",color=Gray,fontSize=11.sp)}
   if(loading)item{CircularProgressIndicator()}
   if(rows.isEmpty()&&!loading)item{Text("لا توجد بيانات متاحة لهذه الفترة.",color=Gray)}
   items(rows.size){i->val row=rows[i];CardBox{
    Text(row.label,color=Navy,fontWeight=FontWeight.Bold,fontSize=12.sp)
    Spacer(Modifier.height(5.dp))
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
     Text("تنزيل: "+formatBytes(row.rx),color=Blue,fontSize=12.sp)
     Text("رفع: "+formatBytes(row.tx),color=Green,fontSize=12.sp)
    }
    Text("الإجمالي: "+formatBytes(row.rx+row.tx),color=Navy,fontSize=12.sp,fontWeight=FontWeight.Bold)
   }}
   item{OutlinedButton(onClick={allowed=hasUsageAccess(activity)},modifier=Modifier.fillMaxWidth()){Text("تحديث الإحصاءات")}}
  }
 }
}

fun formatSpeed(v:Float,p:android.content.SharedPreferences):String{
 val unit=p.getString("speed_unit","auto")
 return when(unit){"KB"->String.format(Locale.US,"%.1f KB/s",v/1024);"MB"->String.format(Locale.US,"%.2f MB/s",v/1048576);else->when{v>=1048576->String.format(Locale.US,"%.2f MB/s",v/1048576);v>=1024->String.format(Locale.US,"%.1f KB/s",v/1024);else->String.format(Locale.US,"%.0f B/s",v)}}
}
private fun formatBytes(v:Long):String=when{v>=1073741824L->String.format(Locale.US,"%.2f GB",v/1073741824.0);v>=1048576L->String.format(Locale.US,"%.1f MB",v/1048576.0);v>=1024L->String.format(Locale.US,"%.0f KB",v/1024.0);else->"$v B"}
