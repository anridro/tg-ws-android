package org.tgws.android

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.*
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("proxy", MODE_PRIVATE) }
    private lateinit var secret: String
    private lateinit var layout: LinearLayout
    private lateinit var status: TextView
    private lateinit var warning: TextView
    private lateinit var start: Button
    private lateinit var stop: Button
    private lateinit var open: Button
    private lateinit var snapshot: DeviceChecks.Snapshot
    private var wizard = false
    private var resumed = false
    private var started = false
    private var generation = 0
    private var ready: Boolean? = null
    private var transition: Boolean? = null // true = starting, false = stopping
    private var deadline = 0L
    private var timedOut = false
    private val bg = Color.parseColor("#101720")
    private val panel = Color.parseColor("#1B2835")
    private val white = Color.parseColor("#F0F5FA")
    private val muted = Color.parseColor("#B8C6D4")
    private val green = Color.parseColor("#62E6BC")
    private val amber = Color.parseColor("#FFD18A")
    private val inactive = Color.parseColor("#344454")
    private val teal = Color.parseColor("#087A72")
    private val red = Color.parseColor("#B63B44")
    private val blue = Color.parseColor("#126DA7")
    private val secondary = Color.parseColor("#263744")

    private val poll = object : Runnable {
        override fun run() {
            if (!started) return
            val token = generation
            executor.execute {
                val reachable = probePort()
                handler.post {
                    if (!started || token != generation || isDestroyed) return@post
                    val previous = ready
                    ready = reachable
                    val target = transition
                    if (target != null) {
                        if (reachable == target) {
                            transition = null
                            timedOut = false
                        } else if (SystemClock.elapsedRealtime() >= deadline) {
                            transition = null
                            timedOut = true
                        }
                    } else if (previous != reachable) timedOut = false
                    if (!wizard) renderState()
                    handler.postDelayed(this, 2000)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        secret = prefs.getString("secret", null) ?: ByteArray(16).also {
            SecureRandom().nextBytes(it)
        }.joinToString("") { "%02x".format(it.toInt() and 255) }.also {
            prefs.edit().putString("secret", it).commit()
        }
        snapshot = DeviceChecks.read(this)
        wizard = savedInstanceState?.getBoolean("wizard") ?: !prefs.getBoolean("setup_v3_seen", false)
        if (wizard) showWizard() else showMain()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("wizard", wizard)
        super.onSaveInstanceState(outState)
    }

    override fun onStart() {
        super.onStart()
        started = true
        restartPoll()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        snapshot = DeviceChecks.read(this)
        if (wizard) showWizard() else {
            renderWarnings()
            UpdateChecker.check(this, false)
        }
    }

    override fun onPause() {
        resumed = false
        super.onPause()
    }

    override fun onStop() {
        started = false
        generation++
        handler.removeCallbacks(poll)
        super.onStop()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        executor.shutdownNow()
        super.onDestroy()
    }

    internal fun canPresentUpdate() = resumed && !wizard && !isFinishing && !isDestroyed

    private fun probePort() = runCatching {
        Socket().use { it.connect(InetSocketAddress("127.0.0.1", 1443), 500) }
        true
    }.getOrDefault(false)

    private fun restartPoll() {
        generation++
        handler.removeCallbacks(poll)
        if (started) handler.post(poll)
    }

    private fun dp(n: Int) = (n * resources.displayMetrics.density + 0.5f).toInt()
    private fun shape(color: Int, radius: Int = 16) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }
    private fun label(value: String, size: Float, color: Int = white, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
        }

    private fun add(view: View, top: Int = 0) {
        layout.addView(view, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) })
    }

    private fun screen() {
        window.statusBarColor = bg
        window.navigationBarColor = bg
        layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(24))
            setBackgroundColor(bg)
        }
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_ram)
            contentDescription = null
        }, LinearLayout.LayoutParams(dp(54), dp(54)))
        header.addView(label("TG WS Ram", 28f, white, true),
            LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(12) })
        add(header)
        setContentView(ScrollView(this).apply {
            setBackgroundColor(bg)
            isFillViewport = true
            addView(layout)
        })
    }

    private fun button(title: String, color: Int = secondary, action: () -> Unit): Button =
        Button(this).apply {
            text = title
            isAllCaps = false
            textSize = 16f
            setTextColor(white)
            background = shape(color)
            minimumHeight = dp(52)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setOnClickListener { action() }
            add(this, 10)
        }

    private fun version(): String = packageManager.getPackageInfo(packageName, 0).versionName ?: "?"

    private fun showMain() {
        wizard = false
        screen()
        add(label("Локальный MTProto-прокси", 14f, muted), 4)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = shape(panel)
            setPadding(dp(18), dp(20), dp(18), dp(20))
        }
        card.addView(label("СОСТОЯНИЕ ПРОКСИ", 12f, muted, true))
        status = label("Проверка…", 22f, muted, true)
        card.addView(status, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        card.addView(label("127.0.0.1:1443 · MTProto", 14f, muted),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        add(card, 18)
        start = button("Запустить прокси", teal) { requestStart() }
        stop = button("Остановить прокси", red) { command(false) }
        open = button("Открыть Telegram", blue) {
            openIntent(Intent(Intent.ACTION_VIEW,
                Uri.parse("tg://proxy?server=127.0.0.1&port=1443&secret=dd$secret")),
                "Не удалось открыть Telegram")
        }
        warning = label("", 15f, amber, true).apply {
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = shape(panel)
            setOnClickListener { showWizard() }
        }
        add(warning, 18)
        button("Настройка фоновой работы") { showWizard() }
        button("Диагностика и обратная связь") { showDiagnostics() }
        button("Обновления") { UpdateChecker.showSettings(this) }
        button("О программе") { showAbout() }
        add(label("Версия " + version(), 12f, muted), 16)
        renderState()
        renderWarnings()
    }

    private fun renderState() {
        if (wizard || !::status.isInitialized) return
        val current = ready
        val pending = transition
        status.text = when {
            pending == true -> "◌ Запускается…"
            pending == false -> "◌ Останавливается…"
            timedOut && current == true -> "⚠ Локальный порт ещё доступен"
            current == true -> "● Прокси активен\nЛокальный порт доступен"
            current == null -> "◌ Проверка локального порта…"
            timedOut -> "⚠ Прокси не запустился"
            else -> "○ Прокси неактивен"
        }
        status.setTextColor(when {
            pending != null || timedOut -> amber
            current == true -> green
            else -> muted
        })
        start.text = when {
            pending == true -> "Запуск…"
            current == true && pending == null -> "● Прокси запущен"
            else -> "Запустить прокси"
        }
        start.isEnabled = current == false && pending == null
        start.background = shape(when {
            current == true && pending == null -> Color.parseColor("#167B56")
            start.isEnabled -> teal
            else -> inactive
        })
        stop.text = when {
            pending == false -> "Остановка…"
            current == false && pending == null && !timedOut -> "○ Прокси остановлен"
            else -> "Остановить прокси"
        }
        stop.isEnabled = pending != false && (current == true || pending == true || timedOut)
        stop.background = shape(if (stop.isEnabled) red else inactive)
        open.isEnabled = current == true && pending == null
        open.background = shape(if (open.isEnabled) blue else inactive)
        for (b in listOf(start, stop, open)) b.setTextColor(if (b.isEnabled ||
            (b === start && current == true && pending == null)) white else muted)
    }

    private fun renderWarnings() {
        if (wizard || !::warning.isInitialized) return
        warning.text = if (snapshot.warnings == 0)
            "✓ Проверяемые параметры в порядке. Проверьте доставку с выключенным экраном."
        else "⚠ Требуется настройка: " + snapshot.warnings + "\nНажмите, чтобы открыть рекомендации."
        warning.setTextColor(if (snapshot.warnings == 0) green else amber)
    }

    private fun requestStart() {
        snapshot = DeviceChecks.read(this)
        renderWarnings()
        if (snapshot.warnings == 0) command(true)
        else AlertDialog.Builder(this).setTitle("Проверьте фоновую работу")
            .setMessage("Некоторые важные настройки не подтверждены. Telegram может не получать сообщения при выключенном экране.")
            .setPositiveButton("Настроить") { _, _ -> showWizard() }
            .setNeutralButton("Всё равно запустить") { _, _ -> command(true) }
            .setNegativeButton("Отмена", null).show()
    }

    private fun command(run: Boolean) {
        transition = run
        ready = null
        timedOut = false
        deadline = SystemClock.elapsedRealtime() + 20000
        renderState()
        runCatching {
            if (run) startForegroundService(Intent(this, ProxyService::class.java).putExtra("secret", secret))
            else stopService(Intent(this, ProxyService::class.java))
        }.onFailure {
            transition = null
            Toast.makeText(this, "Не удалось выполнить команду", Toast.LENGTH_LONG).show()
        }
        restartPoll()
    }

    private fun showWizard() {
        wizard = true
        snapshot = DeviceChecks.read(this)
        screen()
        add(label("Настройка фоновой работы", 23f, white, true), 18)
        add(label("Чтобы прокси и Telegram работали при выключенном экране, проверьте настройки обоих приложений. После возврата проверка повторится автоматически.", 15f, muted), 8)
        add(label("1. Уведомления TG WS Ram", 18f, white, true), 20)
        add(label(DeviceChecks.notificationText(snapshot), 15f,
            if (snapshot.notifications == true && snapshot.channelBlocked != true) green else amber), 4)
        button("Разрешить / настроить уведомления") { notifications() }
        add(label("2. Батарея TG WS Ram", 18f, white, true), 20)
        add(label(DeviceChecks.batteryText(snapshot.batteryExempt), 15f,
            if (snapshot.batteryExempt == true) green else amber), 4)
        add(label("В настройках приложения откройте «Батарея» и выберите «Без ограничений» (если доступно).", 14f, muted), 4)
        button("Настройки батареи TG WS Ram") { appDetails(packageName) }
        button("Список оптимизации батареи Android") {
            openIntent(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), "Эти настройки недоступны")
        }
        add(label("3. Telegram", 18f, white, true), 20)
        if (snapshot.telegram.isEmpty()) {
            add(label("Известные варианты Telegram не обнаружены. Если используется другой клиент, проверьте его настройки вручную.", 15f, amber), 4)
        } else for (app in snapshot.telegram) {
            add(label(app.name + ": " + DeviceChecks.batteryText(app.batteryExempt), 15f,
                if (app.batteryExempt == true) green else amber), 8)
            button("Батарея · " + app.name) { appDetails(app.packageName) }
            button("Уведомления · " + app.name) { notificationSettings(app.packageName) }
        }
        add(label("Android не разрешает проверить уведомления другого приложения. Проверьте их вручную. На Samsung, Xiaomi и других устройствах также проверьте списки спящих приложений и фоновую работу: системное исключение не гарантирует отсутствие ограничений производителя.", 14f, muted), 12)
        button("Проверить ещё раз") { showWizard() }
        button(if (snapshot.warnings == 0) "Готово" else "Продолжить с предупреждениями", teal) {
            requestFinishWizard()
        }
    }

    private fun requestFinishWizard() {
        snapshot = DeviceChecks.read(this)
        if (snapshot.warnings == 0) finishWizard()
        else AlertDialog.Builder(this).setTitle("Настройка не завершена")
            .setMessage("Можно продолжить, но некоторые параметры требуют внимания. Проверьте доставку сообщений при выключенном экране.")
            .setPositiveButton("Продолжить") { _, _ -> finishWizard() }
            .setNegativeButton("Вернуться", null).show()
    }

    private fun finishWizard() {
        prefs.edit().putBoolean("setup_v3_seen", true).apply()
        snapshot = DeviceChecks.read(this)
        showMain()
        if (resumed) UpdateChecker.check(this, false)
    }

    @Deprecated("Retained for Android 8–14 activity back behavior")
    override fun onBackPressed() {
        if (wizard) requestFinishWizard() else super.onBackPressed()
    }

    private fun notifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            (!prefs.getBoolean("notifications_asked", false) ||
                shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
            prefs.edit().putBoolean("notifications_asked", true).apply()
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        } else notificationSettings(packageName)
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code == 1) {
            snapshot = DeviceChecks.read(this)
            if (wizard) showWizard() else renderWarnings()
        }
    }

    private fun notificationSettings(pkg: String) {
        if (!openIntent(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg),
                "Не удалось открыть настройки уведомлений")) appDetails(pkg)
    }

    private fun appDetails(pkg: String) {
        openIntent(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")),
            "Не удалось открыть настройки приложения")
    }

    internal fun openIntent(intent: Intent, error: String): Boolean = runCatching {
        startActivity(intent)
        true
    }.getOrElse {
        Toast.makeText(this, error, Toast.LENGTH_LONG).show()
        false
    }

    private fun showDiagnostics() {
        val check = DeviceChecks.read(this)
        snapshot = check
        renderWarnings()
        val report = buildString {
            appendLine("TG WS Ram " + version())
            appendLine("Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")")
            appendLine("Устройство: " + Build.MANUFACTURER + " " + Build.MODEL)
            appendLine("Локальный порт: " + when (ready) {
                true -> "доступен"
                false -> "недоступен"
                null -> "проверяется"
            })
            appendLine("Сеть: " + check.network)
            appendLine("TG WS Ram: " + DeviceChecks.notificationText(check))
            appendLine("Батарея TG WS Ram: " + DeviceChecks.batteryText(check.batteryExempt))
            if (check.telegram.isEmpty()) appendLine("Известный Telegram не обнаружен")
            check.telegram.forEach {
                appendLine(it.name + ": " + DeviceChecks.batteryText(it.batteryExempt))
            }
            appendLine("Уведомления Telegram и ограничения производителя: ручная проверка.")
            append("Доступность Telegram и доставка сообщений: не проверены (отправьте тестовое сообщение).")
        }
        AlertDialog.Builder(this).setTitle("Диагностический отчёт")
            .setMessage(report + "\n\nОтчёт не содержит секрет прокси, IP внешних серверов, контакты или сообщения. Он не отправляется автоматически. Вы можете отправить его через любой мессенджер или почту.")
            .setPositiveButton("Поделиться") { _, _ ->
                openIntent(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, report), "Отправить отчёт"), "Нет приложения для отправки")
            }
            .setNeutralButton("Копировать") { _, _ ->
                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("TG WS Ram", report))
                Toast.makeText(this, "Отчёт скопирован", Toast.LENGTH_SHORT).show()
            }.setNegativeButton("Закрыть", null).show()
    }

    private fun showAbout() {
        AlertDialog.Builder(this).setTitle("TG WS Ram " + version())
            .setMessage("Разработчик Android-оболочки: anridro\n\nПрокси на основе Flowseal/tg-ws-proxy (MIT). Независимый проект, не связан с Telegram или Flowseal.\n\nИсходный код и официальные обновления: GitHub. Для обратной связи воспользуйтесь диагностическим отчётом и выберите удобный способ отправки.")
            .setPositiveButton("Проект на GitHub") { _, _ ->
                openIntent(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/anridro/tg-ws-android")), "Не удалось открыть GitHub")
            }.setNeutralButton("Профиль разработчика") { _, _ ->
                openIntent(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/anridro")), "Не удалось открыть профиль")
            }.setNegativeButton("Закрыть", null).show()
    }
}
