package org.tgws.android
import android.app.*
import android.content.Intent
import android.os.IBinder
import android.util.Log
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import java.util.concurrent.atomic.AtomicBoolean
class ProxyService : Service() {
 private val running = AtomicBoolean(false)
 override fun onBind(intent: Intent?): IBinder? = null
 override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
  val secret = intent?.getStringExtra("secret")
  if (secret == null || !secret.matches(Regex("[0-9a-f]{32}"))) { stopSelf(); return START_NOT_STICKY }
  getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("proxy","MTProto proxy",NotificationManager.IMPORTANCE_LOW))
  val launch = PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
  startForeground(1,Notification.Builder(this,"proxy").setSmallIcon(android.R.drawable.stat_sys_upload).setContentTitle("TG WS Proxy").setContentText("Локальная служба MTProto").setContentIntent(launch).setOngoing(true).build())
  if (running.compareAndSet(false,true)) Thread {
   try {
    if (!Python.isStarted()) Python.start(AndroidPlatform(this))
    Python.getInstance().getModule("android_bridge").callAttr("run",secret)
   } catch (e: Exception) { Log.e("TgWsProxy","Proxy failed",e) }
   finally { running.set(false); stopSelf() }
  }.start()
  return START_NOT_STICKY
 }
 override fun onDestroy() { super.onDestroy(); android.os.Process.killProcess(android.os.Process.myPid()) }
}
