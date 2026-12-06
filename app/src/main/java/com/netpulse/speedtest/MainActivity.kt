package com.netpulse.speedtest

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Locale

private val Page=Color(0xFFF3F7FC); private val Ink=Color(0xFF172B4D); private val Blue=Color(0xFF246BFD)
private val Red=Color(0xFFE05252); private val Green=Color(0xFF159B72); private val Muted=Color(0xFF718096); private val White=Color.White

class MainActivity:ComponentActivity(){
 private val ask=registerForActivityResult(ActivityResultContracts.RequestPermission()){ startMeter() }
 private fun startMeter(){ val i=Intent(this,LiveMeterService::class.java); if(Build.VERSION.SDK_INT>=26) startForegroundService(i) else startService(i) }
 override fun onCreate(savedInstanceState:Bundle?){ super.onCreate(savedInstanceState); setContent {
  val prefs=getSharedPreferences("live_meter",MODE_PRIVATE)
  var page by remember{mutableStateOf("الرئيسية")}; var running by remember{mutableStateOf(false)}
  var down by remember{mutableFloatStateOf(0f)}; var up by remember{mutableFloatStateOf(0f)}
  var wifi by remember{mutableStateOf(false)}; var cell by remember{mutableStateOf(false)}; var tick by remember{mutableIntStateOf(0)}; var monthOffset by remember{mutableIntStateOf(0)}
  LaunchedEffect(Unit){ while(true){ down=prefs.getFloat("down",0f);up=prefs.getFloat("up",0f);wifi=prefs.getBoolean("wifi",false);cell=prefs.getBoolean("cell",false);running=prefs.getBoolean("service_started",false);tick++;delay(1000) } }
  MaterialTheme(colorScheme=lightColorScheme(primary=Blue,background=Page,surface=White)){
   Row(Modifier.fillMaxSize().background(Page)){
    Column(Modifier.width(76.dp).fillMaxHeight().background(White).padding(top=16.dp),horizontalAlignment=Alignment.CenterHorizontally){
     Text("LS",color=Blue,fontSize=24.sp,fontWeight=FontWeight.Black);Spacer(Modifier.height(22.dp))
     listOf("الرئيسية","الاستخدام","الإعدادات","حول التطبيق").forEach{ p->
      TextButton(onClick={page=p},modifier=Modifier.fillMaxWidth().padding(horizontal=3.dp)){ Text((if(page==p)"●\\n" else "")+when(p){"الرئيسية"->"⌂";"الاستخدام"->"▦";"الإعدادات"->"⚙";else->"ⓘ"}+"\\n"+p,color=if(page==p)Blue else Muted,fontSize=10.sp,lineHeight=14.sp) }
     }
    }
    Column(Modifier.fillMaxSize().padding(horizontal=14.dp)){
     Row(Modifier.fillMaxWidth().padding(top=18.dp,bottom=14.dp),verticalAlignment=Alignment.CenterVertically){
      Column(Modifier.weight(1f)){Text("LiveSpeed Meter",color=Ink,fontSize=21.sp,fontWeight=FontWeight.ExtraBold);Text("راقب اتصالك… لحظة بلحظة",color=Muted,fontSize=11.sp)}
      Text(if(running)"● يعمل" else "○ متوقف",color=if(running)Green else Red,fontWeight=FontWeight.Bold,fontSize=12.sp)
     }
     when(page){
      "الرئيسية"->Home(down,up,wifi,cell,running,{
       if(!running){if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)ask.launch(Manifest.permission.POST_NOTIFICATIONS) else startMeter();running=true}
       else{stopService(Intent(this@MainActivity,LiveMeterService::class.java));running=false}
      },prefs)
      "الاستخدام"->Usage(prefs,tick,monthOffset){monthOffset=it}
      "الإعدادات"->Settings(prefs){tick++}
      else->About(this@MainActivity)
     }
    }
   }
  }
 } }
}

@Composable private fun Panel(content:@Composable ColumnScope.()->Unit){Surface(color=White,shape=RoundedCornerShape(20.dp),shadowElevation=2.dp,modifier=Modifier.fillMaxWidth()){Column(Modifier.padding(16.dp),content=content)}}
@Composable private fun Home(down:Float,up:Float,wifi:Boolean,cell:Boolean,running:Boolean,toggle:()->Unit,prefs:android.content.SharedPreferences){
 LazyColumn(verticalArrangement=Arrangement.spacedBy(13.dp),contentPadding=PaddingValues(bottom=22.dp)){
  item{Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){Speed("↓ التنزيل",speed(down,prefs),Red,Modifier.weight(1f));Speed("↑ الرفع",speed(up,prefs),Green,Modifier.weight(1f))}}
  item{Panel{Text("الاتصال الحالي",color=Muted,fontSize=12.sp);Spacer(Modifier.height(10.dp));Row(horizontalArrangement=Arrangement.spacedBy(18.dp)){Text(if(wifi)"● Wi-Fi" else "○ Wi-Fi",color=if(wifi)Green else Muted,fontWeight=FontWeight.Bold);Text(if(cell)"● بيانات الهاتف" else "○ بيانات الهاتف",color=if(cell)Green else Muted,fontWeight=FontWeight.Bold)}}}
  item{Panel{Text("استهلاك اليوم",color=Muted,fontSize=12.sp);Text(bytes(prefs.getLong("wifi_today",0)+prefs.getLong("cell_today",0)),color=Ink,fontSize=28.sp,fontWeight=FontWeight.ExtraBold);Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("Wi-Fi  "+bytes(prefs.getLong("wifi_today",0)),color=Blue,fontSize=11.sp);Text("بيانات  "+bytes(prefs.getLong("cell_today",0)),color=Green,fontSize=11.sp)}}}
  item{Button(onClick=toggle,modifier=Modifier.fillMaxWidth().height(54.dp),shape=RoundedCornerShape(16.dp)){Text(if(running)"إيقاف المراقبة" else "تشغيل المراقبة",fontWeight=FontWeight.Bold)}}
  item{Text("تُسجل الإحصاءات أثناء تشغيل المراقبة فقط، وقد تختلف عن عداد شركة الاتصالات.",color=Muted,fontSize=10.sp)}
 }
}
@Composable private fun Speed(title:String,value:String,color:Color,mod:Modifier){Surface(color=White,shape=RoundedCornerShape(20.dp),shadowElevation=2.dp,modifier=mod.height(140.dp)){Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.Center){Text(title,color=color,fontWeight=FontWeight.Bold);Spacer(Modifier.height(12.dp));Text(value,color=Ink,fontSize=21.sp,fontWeight=FontWeight.ExtraBold);Text("في الثانية",color=Muted,fontSize=10.sp)}}}

@Composable private fun Usage(p:android.content.SharedPreferences,tick:Int,offset:Int,onMonth:(Int)->Unit){
 val cal=java.util.Calendar.getInstance().apply{add(java.util.Calendar.MONTH,offset)}
 val year=cal.get(java.util.Calendar.YEAR);val m=cal.get(java.util.Calendar.MONTH);val days=cal.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
 val rows=(1..days).map{d->val k=String.format(Locale.US,"%04d%02d%02d",year,m+1,d);Triple(d,p.getLong("wifi_"+k,0),p.getLong("cell_"+k,0))}
 val w=rows.sumOf{it.second};val c=rows.sumOf{it.third}
 Column(Modifier.fillMaxSize()){
  Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){TextButton(onClick={onMonth(offset-1)}){Text("‹ السابق")};Text(SimpleDateFormat("MMMM yyyy",Locale.getDefault()).format(cal.time),color=Ink,fontWeight=FontWeight.Bold);TextButton(onClick={if(offset<0)onMonth(offset+1)}){Text("التالي ›")}}
  Panel{Text("إجمالي الشهر",color=Muted,fontSize=11.sp);Text(bytes(w+c),color=Ink,fontSize=25.sp,fontWeight=FontWeight.ExtraBold);Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("Wi-Fi "+bytes(w),color=Blue,fontSize=10.sp);Text("بيانات "+bytes(c),color=Green,fontSize=10.sp)}}
  Spacer(Modifier.height(10.dp))
  Row(Modifier.fillMaxWidth().background(Color(0xFFE7EEF8),RoundedCornerShape(9.dp)).padding(10.dp),horizontalArrangement=Arrangement.SpaceBetween){Text("التاريخ",color=Ink,fontSize=10.sp,fontWeight=FontWeight.Bold);Text("Wi-Fi",color=Blue,fontSize=10.sp,fontWeight=FontWeight.Bold);Text("بيانات الهاتف",color=Green,fontSize=10.sp,fontWeight=FontWeight.Bold)}
  LazyColumn{items(rows.reversed()){(d,wb,cb)->Row(Modifier.fillMaxWidth().background(if(d%2==0)White else Page).padding(10.dp),horizontalArrangement=Arrangement.SpaceBetween){Text(String.format(Locale.US,"%02d/%02d",d,m+1),color=Ink,fontSize=11.sp);Text(bytes(wb),color=Blue,fontSize=11.sp);Text(bytes(cb),color=Green,fontSize=11.sp)}}}
  Text("السجل يبدأ من تشغيل المراقبة، ولا يستعيد استهلاك الأيام السابقة.",color=Muted,fontSize=10.sp,modifier=Modifier.padding(vertical=6.dp))
 }
}

@Composable private fun Settings(p:android.content.SharedPreferences,refresh:()->Unit){
 var limit by remember{mutableStateOf(p.getString("limit_gb","5")?:"5")};var alerts by remember{mutableStateOf(p.getBoolean("alerts",true))}
 var unit by remember{mutableStateOf(p.getString("speed_unit","auto")?:"auto")};var ncolor by remember{mutableStateOf(p.getString("notify_color","blue")?:"blue")}
 var lang by remember{mutableStateOf(p.getString("language","system")?:"system")};var speedAlert by remember{mutableStateOf(p.getBoolean("speed_alert",false))};var speedLimit by remember{mutableStateOf(p.getString("speed_limit","10")?:"10")}
 LazyColumn(verticalArrangement=Arrangement.spacedBy(11.dp),contentPadding=PaddingValues(bottom=20.dp)){
  item{Text("الإعدادات والتخصيص",color=Ink,fontSize=19.sp,fontWeight=FontWeight.ExtraBold)}
  item{Panel{Text("تنبيهات الاستخدام",color=Ink,fontWeight=FontWeight.Bold);Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){Text("تنبيه عند بلوغ الحد الشهري",color=Ink,fontSize=12.sp);Switch(alerts,{alerts=it;p.edit().putBoolean("alerts",it).apply()})};OutlinedTextField(limit,{limit=it.filter{ch->ch.isDigit()||ch=='.'};p.edit().putString("limit_gb",limit).apply()},label={Text("حد الاستخدام الشهري")},suffix={Text("GB")},singleLine=true,modifier=Modifier.fillMaxWidth());Text("يظهر تنبيه عند تجاوز الحد الذي تحدده.",color=Muted,fontSize=10.sp)}}
  item{Panel{Text("تنبيه السرعة العالية",color=Ink,fontWeight=FontWeight.Bold);Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){Text("تنبيه عند تجاوز سرعة التنزيل",color=Ink,fontSize=12.sp);Switch(speedAlert,{speedAlert=it;p.edit().putBoolean("speed_alert",it).apply()})};OutlinedTextField(speedLimit,{speedLimit=it.filter{ch->ch.isDigit()||ch=='.'};p.edit().putString("speed_limit",speedLimit).apply()},label={Text("حد السرعة")},suffix={Text("MB/s")},singleLine=true,modifier=Modifier.fillMaxWidth())}}
  item{Panel{Text("وحدة عرض السرعة",color=Ink,fontWeight=FontWeight.Bold);listOf("auto" to "تلقائي","KB" to "KB/s","MB" to "MB/s").forEach{(v,l)->Row(verticalAlignment=Alignment.CenterVertically){RadioButton(unit==v,{unit=v;p.edit().putString("speed_unit",v).apply()});Text(l,color=Ink)}}}}
  item{Panel{Text("لون الإشعار",color=Ink,fontWeight=FontWeight.Bold);listOf("blue" to "أزرق","green" to "أخضر","red" to "أحمر").forEach{(v,l)->Row(verticalAlignment=Alignment.CenterVertically){RadioButton(ncolor==v,{ncolor=v;p.edit().putString("notify_color",v).apply()});Text(l,color=if(v=="green") Green else if(v=="red") Red else Blue{"green"->Green;"red"->Red;else->Blue)}}}}}
  item{Panel{Text("اللغة",color=Ink,fontWeight=FontWeight.Bold);listOf("system" to "لغة الجهاز","ar" to "العربية","en" to "English").forEach{(v,l)->Row(verticalAlignment=Alignment.CenterVertically){RadioButton(lang==v,{lang=v;p.edit().putString("language",v).apply()});Text(l,color=Ink)}};Text("سيُطبق دعم تغيير اللغة الكامل في تحديث لاحق.",color=Muted,fontSize=10.sp)}}
  item{Panel{Text("إدارة الإحصائيات",color=Ink,fontWeight=FontWeight.Bold);OutlinedButton(onClick={p.edit().clear().putBoolean("alerts",alerts).putString("limit_gb",limit).putString("speed_unit",unit).putString("notify_color",ncolor).putString("language",lang).putBoolean("speed_alert",speedAlert).putString("speed_limit",speedLimit).apply();refresh()},modifier=Modifier.fillMaxWidth()){Text("إعادة ضبط الإحصائيات")};Text("يمسح سجل الاستهلاك المحفوظ ولا يوقف الخدمة.",color=Muted,fontSize=10.sp)}}
 }
}

@Composable private fun About(activity:ComponentActivity){
 var dialog by remember{mutableStateOf("")}
 LazyColumn(verticalArrangement=Arrangement.spacedBy(10.dp)){
  item{Panel{Text("LiveSpeed Meter",color=Ink,fontSize=23.sp,fontWeight=FontWeight.ExtraBold);Text("Your Internet. Every Second.",color=Blue);Text("عداد مجاني لمراقبة سرعة الإنترنت واستهلاك البيانات.",color=Muted,fontSize=12.sp)}}
  item{AboutAction("مشاركة التطبيق"){val i=Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,"جرّب LiveSpeed Meter لمراقبة سرعة الإنترنت واستهلاك البيانات.");activity.startActivity(Intent.createChooser(i,"مشاركة التطبيق"))}}
  item{AboutAction("تقييم التطبيق"){runCatching{activity.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("market://details?id="+activity.packageName)))}.onFailure{activity.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://play.google.com/store/apps/details?id="+activity.packageName)))}}}
  item{AboutAction("التواصل مع المطور"){activity.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/HamoudAloshari/LiveSpeed-Meter")))}}
  item{AboutAction("سياسة الخصوصية"){dialog="privacy"}}
  item{AboutAction("عن التطبيق"){dialog="about"}}
  item{Text("لا يجمع التطبيق سجل المواقع التي تزورها. تتم معالجة إحصاءات السرعة والاستهلاك محلياً على جهازك.",color=Muted,fontSize=11.sp)}
 }
 if(dialog.isNotEmpty()) AlertDialog(onDismissRequest={dialog=""},title={Text(if(dialog=="privacy")"سياسة الخصوصية" else "عن LiveSpeed Meter",color=Ink)},text={Text(if(dialog=="privacy")"يستخدم التطبيق إحصاءات حركة الشبكة في Android لعرض سرعة التنزيل والرفع وتقدير استهلاك Wi-Fi وبيانات الهاتف. تُحفظ الأرقام في مساحة التطبيق المحلية ولا تُرسل إلى خادم. لا يقرأ التطبيق محتوى التصفح أو كلمات المرور أو سجل المواقع. حذف التطبيق يمسح بياناته المحلية. قد تختلف التقديرات عن أرقام مزود الخدمة." else "LiveSpeed Meter أداة مجانية لمراقبة سرعة الإنترنت لحظياً، وعرض استهلاك Wi-Fi وبيانات الهاتف حسب اليوم والشهر، مع تنبيهات حد الاستخدام وإشعار دائم اختياري أثناء تشغيل المراقبة.",color=Muted)},confirmButton={TextButton(onClick={dialog=""}){Text("إغلاق")}})
}
@Composable private fun AboutAction(label:String,action:()->Unit){Surface(color=White,shape=RoundedCornerShape(14.dp),shadowElevation=1.dp,modifier=Modifier.fillMaxWidth()){TextButton(onClick=action,modifier=Modifier.fillMaxWidth().padding(7.dp)){Text(label,color=Ink,modifier=Modifier.weight(1f));Text("›",color=Blue,fontSize=20.sp)}}}
private fun speed(v:Float,p:android.content.SharedPreferences):String{ return when(p.getString("speed_unit","auto")){"KB"->String.format(Locale.US,"%.1f KB/s",v/1024);"MB"->String.format(Locale.US,"%.2f MB/s",v/1048576);else->when{v>=1048576->String.format(Locale.US,"%.2f MB/s",v/1048576);v>=1024->String.format(Locale.US,"%.1f KB/s",v/1024);else->String.format(Locale.US,"%.0f B/s",v)}}}
private fun bytes(v:Long):String=when{v>=1073741824L->String.format(Locale.US,"%.2f GB",v/1073741824.0);v>=1048576L->String.format(Locale.US,"%.1f MB",v/1048576.0);v>=1024L->String.format(Locale.US,"%.0f KB",v/1024.0);else->"$v B"}
