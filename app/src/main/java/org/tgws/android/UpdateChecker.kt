package org.tgws.android

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Checks public GitHub Releases. Does not download or sideload APKs:
 * doing so securely requires a persistent signing key and artifact verification.
 */
object UpdateChecker {
    private const val ENDPOINT = "https://api.github.com/repos/anridro/tg-ws-android/releases/latest"
    private const val RELEASES = "https://github.com/anridro/tg-ws-android/releases"
    private const val PREFS = "updates"
    private const val DAY_MS = 24 * 60 * 60 * 1000L
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private data class Release(val tag: String, val url: String, val notes: String, val newer: Boolean)

    fun check(activity: Activity, manual: Boolean) {
        val prefs = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!manual && (!prefs.getBoolean("enabled", true) || now - prefs.getLong("checkedAt", 0) < DAY_MS)) return
        val current = activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: "0.0.0"
        worker.execute {
            val result = runCatching {
                val connection = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "TG-WS-Ram-Android")
                }
                try {
                    if (connection.responseCode != 200) error("GitHub HTTP ${connection.responseCode}")
                    val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                    val tag = json.getString("tag_name")
                    val version = tag.removePrefix("v")
                    val page = json.getString("html_url")
                    require(page.startsWith("https://github.com/anridro/tg-ws-android/releases/"))
                    val notes = json.optString("body", "").take(450)
                    Release(tag, page, notes, compare(version, current) > 0)
                } finally { connection.disconnect() }
            }
            main.post {
                if (activity.isFinishing || activity.isDestroyed) return@post
                result.onSuccess { release ->
                    prefs.edit().putLong("checkedAt", System.currentTimeMillis()).apply()
                    if (!release.newer) {
                        if (manual) AlertDialog.Builder(activity).setTitle("Обновления").setMessage("Установлена актуальная версия: $current").setPositiveButton("OK", null).show()
                    } else if (manual || prefs.getString("offered", "") != release.tag) {
                        prefs.edit().putString("offered", release.tag).apply()
                        val message = "Установлена версия $current. Доступна ${release.tag}.\n\n" +
                            (if (release.notes.isNotBlank()) release.notes + "\n\n" else "") +
                            "Android может предупреждать при установке APK вне Google Play. Предупреждение нельзя считать ложным автоматически, даже если исходный код открыт. Не отключайте Play Защиту и не обходите блокировку без проверки файла.\n\n" +
                            "Скачивайте файлы только из официального релиза, проверяйте SHA-256 и подпись. Если подпись нового APK отличается, Android не сможет обновить приложение поверх старого; не удаляйте рабочую версию без необходимости."
                        AlertDialog.Builder(activity).setTitle("Доступно обновление ${release.tag}")
                            .setMessage(message).setNegativeButton("Позже", null)
                            .setPositiveButton("Открыть GitHub") { _, _ ->
                                activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release.url)))
                            }.show()
                    }
                }.onFailure { e ->
                    if (manual) AlertDialog.Builder(activity).setTitle("Ошибка проверки")
                        .setMessage("Не удалось проверить GitHub Releases: ${e.message ?: "ошибка сети"}. Можно открыть страницу релизов вручную.")
                        .setNegativeButton("Закрыть", null)
                        .setPositiveButton("GitHub") { _, _ ->
                            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES)))
                        }.show()
                }
            }
        }
    }

    private fun compare(a: String, b: String): Int {
        fun parts(value: String): List<Int>? {
            val match = Regex("^(\\d+)\\.(\\d+)\\.(\\d+)$").matchEntire(value) ?: return null
            return match.groupValues.drop(1).map { it.toIntOrNull() ?: return null }
        }
        val aa = parts(a) ?: return -1
        val bb = parts(b) ?: return -1
        for (i in 0..2) if (aa[i] != bb[i]) return aa[i].compareTo(bb[i])
        return 0
    }

    fun showSettings(activity: Activity) {
        val prefs = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE)
        val enabled = prefs.getBoolean("enabled", true)
        AlertDialog.Builder(activity).setTitle("Обновления")
            .setMessage("Автоматически проверять официальный GitHub Releases не чаще одного раза в сутки?\n\nСкачивание и установка обновлений выполняются вручную после проверки APK. Это защищает от несовместимых подписей и непроверенных файлов.")
            .setMultiChoiceItems(arrayOf("Автоматическая проверка"), booleanArrayOf(enabled)) { _, _, checked ->
                prefs.edit().putBoolean("enabled", checked).apply()
            }
            .setNeutralButton("Проверить сейчас") { _, _ -> check(activity, true) }
            .setNegativeButton("Закрыть", null).show()
    }
}
