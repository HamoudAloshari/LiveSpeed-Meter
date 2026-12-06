package com.netpulse.speedtest

import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class MonitorTileService:TileService(){
 override fun onClick(){
  super.onClick()
  val prefs=getSharedPreferences("live_meter",MODE_PRIVATE)
  if(prefs.getBoolean("service_started",false)) stopService(Intent(this,LiveMeterService::class.java))
  else {
   val intent=Intent(this,LiveMeterService::class.java)
   if(Build.VERSION.SDK_INT>=26) startForegroundService(intent) else startService(intent)
  }
  qsTile?.state=if(prefs.getBoolean("service_started",false))Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
  qsTile?.label=if(prefs.getBoolean("service_started",false))"إيقاف العداد" else "تشغيل العداد"
  qsTile?.updateTile()
 }
 override fun onStartListening(){
  super.onStartListening()
  val active=getSharedPreferences("live_meter",MODE_PRIVATE).getBoolean("service_started",false)
  qsTile?.state=if(active)Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
  qsTile?.label=if(active)"إيقاف العداد" else "تشغيل العداد"
  qsTile?.updateTile()
 }
}
