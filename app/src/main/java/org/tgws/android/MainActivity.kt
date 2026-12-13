package org.tgws.android
import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.content.Intent
import android.net.Uri
import android.widget.*
import java.security.SecureRandom
import java.net.Socket
import java.net.InetSocketAddress
import java.util.concurrent.Executors

class MainActivity : Activity() {
 private val handler = Handler(Looper.getMainLooper())
 private val executor = Executors.newSingleThreadExecutor()
 private lateinit var status: TextView
 private lateinit var open: Button
 private lateinit var secret: String
 private val poll = object : Runnable {
  override fun run() {
   executor.execute {
    val ready = runCatching { Socket().use { it.connect(InetSocketAddress("127.0.0.1",1443),500) }; true }.getOrDefault(false)
    handler.post { status.text = if (ready) "Локальный порт доступен" else "Прокси остановлен или запускается"; open.isEnabled = ready }
   }
   handler.postDelayed(this,2000)
  }
 }
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  val prefs = getSharedPreferences("proxy",MODE_PRIVATE)
  secret = prefs.getString("secret",null) ?: ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it.toInt() and 255) }.also { prefs.edit().putString("secret",it).commit() }
  val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32,64,32,32) }
  layout.addView(TextView(this).apply { text = "TG WS Proxy"; textSize = 30f })
  status = TextView(this).apply { text = "Проверка локального порта…"; textSize = 18f }; layout.addView(status)
  layout.addView(TextView(this).apply { text = "MTProto · 127.0.0.1:1443" })
  fun button(label: String, action: () -> Unit) = Button(this).apply { text = label; setOnClickListener { action() }; layout.addView(this) }
  button("Запустить") { if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),1); startForegroundService(Intent(this,ProxyService::class.java).putExtra("secret",secret)) }
  button("Остановить") { stopService(Intent(this,ProxyService::class.java)) }
  open = button("Открыть Telegram") { runCatching { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("tg://proxy?server=127.0.0.1&port=1443&secret=dd$secret"))) }.onFailure { Toast.makeText(this,"Telegram не найден",Toast.LENGTH_LONG).show() } }; open.isEnabled = false
  setContentView(layout)
 }
 override fun onStart() { super.onStart(); handler.post(poll) }
 override fun onStop() { handler.removeCallbacks(poll); super.onStop() }
 override fun onDestroy() { executor.shutdownNow(); super.onDestroy() }
}
