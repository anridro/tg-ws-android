package org.tgws.android
import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.content.Intent
import android.net.Uri
import android.widget.*
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.content.res.ColorStateList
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
    handler.post { status.text = if (ready) "●  Локальный порт доступен" else "○  Прокси остановлен или запускается"; status.setTextColor(Color.parseColor(if (ready) "#62E6BC" else "#B8C6D4")); open.isEnabled = ready }
   }
   handler.postDelayed(this,2000)
  }
 }
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  val prefs = getSharedPreferences("proxy",MODE_PRIVATE)
  secret = prefs.getString("secret",null) ?: ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it.toInt() and 255) }.also { prefs.edit().putString("secret",it).commit() }
  val bg = Color.parseColor("#101720")
  val panel = Color.parseColor("#1B2835")
  val white = Color.parseColor("#F0F5FA")
  val muted = Color.parseColor("#B8C6D4")
  fun dp(n: Int) = (n * resources.displayMetrics.density + 0.5f).toInt()
  fun shape(color: Int, radius: Int = 20) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
  window.statusBarColor = bg
  window.navigationBarColor = bg
  val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20),dp(24),dp(20),dp(24)); setBackgroundColor(bg) }
  fun label(value: String, size: Float, color: Int = white, bold: Boolean = false) = TextView(this).apply { text = value; textSize = size; setTextColor(color); if (bold) setTypeface(null,Typeface.BOLD) }
  fun add(view: android.view.View, top: Int = 0) { layout.addView(view, LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(top) }) }
  val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
  header.addView(ImageView(this).apply { setImageResource(R.drawable.ic_ram); contentDescription = "TG WS Ram" },LinearLayout.LayoutParams(dp(64),dp(64)))
  header.addView(label("TG WS Ram",30f,white,true),LinearLayout.LayoutParams(-2,-2).apply { leftMargin = dp(12) })
  add(header)
  add(label("Локальный MTProto-прокси",14f,muted),4)
  val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = shape(panel); setPadding(dp(20),dp(24),dp(20),dp(24)) }
  card.addView(label("СОСТОЯНИЕ ПРОКСИ",12f,muted,true))
  card.addView(ImageView(this).apply { setImageResource(R.drawable.ic_ram); contentDescription = null },LinearLayout.LayoutParams(dp(112),dp(112)).apply { gravity = android.view.Gravity.CENTER_HORIZONTAL; topMargin = dp(12) })
  status = label("Проверка локального порта…",20f,muted,true)
  card.addView(status, LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(18); bottomMargin = dp(18) })
  card.addView(label("MTProto  ·  127.0.0.1:1443",15f,muted))
  add(card,28)
  fun button(label: String, color: Int, action: () -> Unit) = Button(this).apply {
   text = label; isAllCaps = false; textSize = 16f; setTextColor(white); background = shape(color,16)
   minimumHeight = dp(54); setPadding(dp(12),dp(12),dp(12),dp(12)); setOnClickListener { action() }; add(this,12)
  }
  button("Запустить прокси",Color.parseColor("#087A72")) { if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),1); startForegroundService(Intent(this,ProxyService::class.java).putExtra("secret",secret)) }
  button("Остановить прокси",Color.parseColor("#344454")) { stopService(Intent(this,ProxyService::class.java)) }
  open = button("Открыть Telegram",Color.parseColor("#126DA7")) { runCatching { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("tg://proxy?server=127.0.0.1&port=1443&secret=dd$secret"))) }.onFailure { Toast.makeText(this,"Telegram не найден",Toast.LENGTH_LONG).show() } }
  open.backgroundTintList = ColorStateList(arrayOf(intArrayOf(-android.R.attr.state_enabled),intArrayOf()),intArrayOf(Color.parseColor("#344454"),Color.parseColor("#126DA7")))
  open.isEnabled = false
  add(label("Для получения сообщений при выключенном экране разрешите фоновую работу прокси и Telegram в настройках батареи Android.",14f,muted),24)
  button("Настройки батареи",Color.parseColor("#263744")) { runCatching { startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:$packageName"))) } }
  button("Проверить обновления",Color.parseColor("#263744")) { UpdateChecker.showSettings(this) }
  add(label("Версия 0.2.0",12f,muted),20)
  val scroll = ScrollView(this).apply { setBackgroundColor(bg); isFillViewport = true; addView(layout) }
  setContentView(scroll)
  UpdateChecker.check(this, false)
 }
 override fun onStart() { super.onStart(); handler.post(poll) }
 override fun onStop() { handler.removeCallbacks(poll); super.onStop() }
 override fun onDestroy() { executor.shutdownNow(); super.onDestroy() }
}
