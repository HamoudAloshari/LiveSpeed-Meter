package com.netpulse.speedtest

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

class UsageWidgetProvider:AppWidgetProvider(){
 override fun onUpdate(context:Context,manager:AppWidgetManager,ids:IntArray){
  val prefs=context.getSharedPreferences("live_meter",Context.MODE_PRIVATE)
  ids.forEach{id->
   val views=RemoteViews(context.packageName,R.layout.usage_widget)
   val down=prefs.getFloat("down",0f)
   val up=prefs.getFloat("up",0f)
   views.setTextViewText(R.id.widget_down,formatSpeed(down,prefs))
   views.setTextViewText(R.id.widget_up,formatSpeed(up,prefs))
   views.setTextViewText(R.id.widget_state,if(prefs.getBoolean("service_started",false))"المراقبة تعمل" else "المراقبة متوقفة")
   val open=PendingIntent.getActivity(context,0,Intent(context,MainActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
   views.setOnClickPendingIntent(R.id.widget_root,open)
   manager.updateAppWidget(id,views)
  }
 }
 companion object{
  fun refresh(context:Context){
   val manager=AppWidgetManager.getInstance(context)
   val ids=manager.getAppWidgetIds(ComponentName(context,UsageWidgetProvider::class.java))
   if(ids.isNotEmpty())UsageWidgetProvider().onUpdate(context,manager,ids)
  }
 }
}
