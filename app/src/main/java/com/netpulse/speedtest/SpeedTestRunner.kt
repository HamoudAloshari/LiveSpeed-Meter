package com.netpulse.speedtest

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs

data class SpeedTestResult(val downloadMbps:Double,val uploadMbps:Double,val pingMs:Double,val jitterMs:Double,val packetLoss:Double)

object SpeedTestRunner{
 suspend fun run():SpeedTestResult=withContext(Dispatchers.IO){
  val probes=mutableListOf<Long>();var failed=0
  repeat(8){
   try{
    val start=System.nanoTime()
    val c=(URL("https://www.google.com/generate_204").openConnection() as HttpURLConnection).apply{connectTimeout=5000;readTimeout=5000;requestMethod="GET"}
    c.inputStream.use{it.readBytes()}
    if(c.responseCode in 200..399)probes.add((System.nanoTime()-start)/1_000_000L) else failed++
    c.disconnect()
   }catch(_:Exception){failed++}
  }
  val ping=if(probes.isEmpty())0.0 else probes.average()
  val jitter=if(probes.size<2)0.0 else probes.zipWithNext().map{abs(it.second-it.first).toDouble()}.average()
  val loss=failed/8.0*100.0
  val downStart=System.nanoTime()
  val downConn=(URL("https://speed.cloudflare.com/__down?bytes=5000000").openConnection() as HttpURLConnection).apply{connectTimeout=15000;readTimeout=20000}
  val downloaded=downConn.inputStream.use{input->val buffer=ByteArray(32768);var total=0L;while(true){val n=input.read(buffer);if(n<0)break;total+=n};total}
  downConn.disconnect()
  val downSeconds=((System.nanoTime()-downStart)/1_000_000_000.0).coerceAtLeast(0.001)
  val downloadMbps=downloaded*8.0/downSeconds/1_000_000.0
  val payload=ByteArray(1_000_000){(it%251).toByte()}
  val upStart=System.nanoTime()
  val upConn=(URL("https://speed.cloudflare.com/__up").openConnection() as HttpURLConnection).apply{
   connectTimeout=15000;readTimeout=20000;requestMethod="POST";doOutput=true;setFixedLengthStreamingMode(payload.size);setRequestProperty("Content-Type","application/octet-stream")
  }
  upConn.outputStream.use{it.write(payload)}
  val code=upConn.responseCode
  if(code !in 200..299)throw IllegalStateException("Upload test server returned HTTP $code")
  upConn.inputStream?.close();upConn.disconnect()
  val upSeconds=((System.nanoTime()-upStart)/1_000_000_000.0).coerceAtLeast(0.001)
  SpeedTestResult(downloadMbps,payload.size*8.0/upSeconds/1_000_000.0,ping,jitter,loss)
 }
}
