package org.tgws.android

import android.app.AlertDialog
import android.app.ProgressDialog
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Stable GitHub releases only. Auto-check is foreground-only, at most daily.
 * APK transfer is explicit, streamed to private storage, verified before Android's installer.
 */
internal object UpdateChecker {
    private const val ENDPOINT = "https://api.github.com/repos/anridro/tg-ws-android/releases/latest"
    private const val RELEASES = "https://github.com/anridro/tg-ws-android/releases"
    private const val DOWNLOADS = "$RELEASES/download/"
    private const val PREFS = "updates"
    private const val DAY_MS = 24 * 60 * 60 * 1000L
    private const val RETRY_MS = 60 * 60 * 1000L
    private const val MAX_APK = 150L * 1024 * 1024
    private const val CERT_SHA256 = "e0d76beb8c5822ce826358f1a64fdaa3b1f77977cbcc6fe4681790609a46ebdf"
    private const val WARNING = "Android может предупреждать при установке APK вне Google Play. Предупреждение нельзя считать ложным автоматически, даже если исходный код открыт. Не отключайте Play Защиту и не обходите блокировку без проверки файла."
    private val worker = ThreadPoolExecutor(0, 1, 30, TimeUnit.SECONDS, LinkedBlockingQueue<Runnable>())
    private val main = Handler(Looper.getMainLooper())
    private var busy = false // main thread only
    private var ready: Verified? = null
    private var waitingPermission = false

    private data class Asset(val name: String, val url: String, val size: Long, val sha: String)
    private data class Release(val tag: String, val version: String, val url: String, val notes: String, val asset: Asset?)
    private data class Verified(val release: Release, val file: File)

    private fun current(activity: MainActivity) =
        activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: "0.0.0"

    fun check(activity: MainActivity, manual: Boolean) {
        if (!activity.canPresentUpdate()) return
        val cached = ready
        if (cached != null && waitingPermission) {
            waitingPermission = false
            if (activity.packageManager.canRequestPackageInstalls()) showInstall(activity, cached)
            else toast(activity, "Установка не разрешена. Можно вернуться в раздел обновлений.")
            return
        }
        if (manual && cached != null && cached.file.isFile && UpdateRules.compare(cached.release.version, current(activity)) > 0) {
            showInstall(activity, cached)
            return
        }
        val prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!manual && (!prefs.getBoolean("enabled", true) ||
                now - prefs.getLong("checkedAt", 0) in 0L until DAY_MS ||
                now - prefs.getLong("attemptAt", 0) in 0L until RETRY_MS)) return
        if (busy) {
            if (manual) toast(activity, "Проверка или загрузка уже выполняется")
            return
        }
        busy = true
        prefs.edit().putLong("attemptAt", now).apply()
        worker.execute {
            val result = runCatching { fetchRelease() }
            main.post {
                busy = false
                if (!activity.canPresentUpdate()) return@post
                result.onSuccess { release ->
                    prefs.edit().putLong("checkedAt", System.currentTimeMillis()).apply()
                    if (UpdateRules.compare(release.version, current(activity)) <= 0) {
                        if (manual) AlertDialog.Builder(activity).setTitle("Обновления")
                            .setMessage("Более новой стабильной версии нет. Установлена " + current(activity))
                            .setPositiveButton("OK", null).show()
                    } else if (manual || prefs.getString("offered", "") != release.tag) {
                        prefs.edit().putString("offered", release.tag).apply()
                        showRelease(activity, release)
                    }
                }.onFailure {
                    if (manual) AlertDialog.Builder(activity).setTitle("Ошибка проверки")
                        .setMessage("Не удалось получить сведения об официальном релизе. Проверьте сеть и повторите позже.")
                        .setNeutralButton("GitHub") { _, _ -> browser(activity, RELEASES) }
                        .setPositiveButton("Закрыть", null).show()
                }
            }
        }
    }

    private fun fetchRelease(): Release {
        val json = JSONObject(connection(URL(ENDPOINT), true).let { connection ->
            try {
                require(connection.responseCode == 200)
                connection.inputStream.buffered().use { input ->
                    val bytes = ByteArray(256 * 1024)
                    var used = 0
                    while (used < bytes.size) {
                        val n = input.read(bytes, used, bytes.size - used)
                        if (n < 0) break
                        used += n
                    }
                    require(used < bytes.size || input.read() == -1)
                    String(bytes, 0, used, Charsets.UTF_8)
                }
            } finally { connection.disconnect() }
        })
        require(!json.optBoolean("draft") && !json.optBoolean("prerelease"))
        val tag = json.getString("tag_name")
        val version = tag.removePrefix("v")
        require(UpdateRules.parts(version) != null && tag == "v$version")
        val url = "$RELEASES/tag/$tag"
        require(json.getString("html_url") == url)
        val assets = json.getJSONArray("assets")
        val candidates = (0 until assets.length()).mapNotNull { i ->
            val item = assets.getJSONObject(i)
            val name = item.optString("name")
            val digest = item.optString("digest")
            val size = item.optLong("size", -1)
            val expected = "$DOWNLOADS$tag/$name"
            if (name.matches(Regex("TG-WS-Ram-v${Regex.escape(version)}-build[0-9]+(?:-attempt[0-9]+)?\\.apk")) &&
                UpdateRules.validName(name) && item.optString("state") == "uploaded" &&
                item.optString("browser_download_url") == expected &&
                UpdateRules.validDigest(digest) && size in 1L..MAX_APK
            ) Asset(name, expected, size, digest.removePrefix("sha256:")) else null
        }
        return Release(tag, version, url, json.optString("body").take(1500), candidates.singleOrNull())
    }

    private fun showRelease(activity: MainActivity, release: Release) {
        val asset = release.asset
        val compatible = runCatching {
            certificates(activity.packageManager.getPackageInfo(activity.packageName, signingFlags())) == setOf(CERT_SHA256)
        }.getOrDefault(false)
        val message = buildString {
            append("Установлена " + current(activity) + ". Доступна " + release.tag + ".\n\n")
            if (release.notes.isNotBlank()) append(release.notes + "\n\n")
            append(WARNING)
            if (!compatible) append("\n\nПодпись установленного APK отличается от официального сертификата. Встроенное обновление недоступно. Не удаляйте рабочую версию без необходимости.")
            else if (asset == null) append("\n\nНе найден единственный официальный APK с опубликованной SHA-256. Встроенная установка недоступна.")
            else append("\n\nФайл: " + asset.name + "\nПеред установкой будут проверены контрольная сумма, пакет, версия и сертификат.")
        }
        val dialog = AlertDialog.Builder(activity).setTitle("Доступно обновление " + release.tag)
            .setMessage(message).setNegativeButton("Позже", null)
            .setNeutralButton("Страница релиза") { _, _ -> browser(activity, release.url) }
        if (compatible && asset != null) dialog.setPositiveButton("Скачать и проверить") { _, _ ->
            download(activity, release, asset)
        }
        dialog.show()
    }

    private fun download(activity: MainActivity, release: Release, asset: Asset) {
        if (busy) {
            toast(activity, "Загрузка уже выполняется")
            return
        }
        busy = true
        ready = null
        val cancel = AtomicBoolean(false)
        @Suppress("DEPRECATION")
        val progress = ProgressDialog(activity).apply {
            setTitle("Скачивание " + release.tag)
            setMessage("Скачивание и проверка APK…")
            setProgressStyle(ProgressDialog.STYLE_HORIZONTAL)
            max = 100
            setButton(android.content.DialogInterface.BUTTON_NEGATIVE, "Отмена") { _, _ -> cancel.set(true) }
            setCancelable(false)
            show()
        }
        val context = activity.applicationContext
        worker.execute {
            val dir = File(context.cacheDir, "updates")
            val result = runCatching {
                require(dir.isDirectory || dir.mkdirs())
                val target = File(dir, asset.name)
                val temp = File(dir, asset.name + ".part.apk")
                // Private cache only; never trust a previously cached file without verification.
                readyFileCleanup(dir)
                try {
                    val digest = MessageDigest.getInstance("SHA-256")
                    val conn = connection(URL(asset.url), false)
                    try {
                        require(conn.responseCode == 200)
                        conn.inputStream.buffered().use { input ->
                            temp.outputStream().buffered().use { output ->
                                val buffer = ByteArray(32 * 1024)
                                var total = 0L
                                var displayed = -1
                                while (true) {
                                    check(!cancel.get() && !activity.isDestroyed)
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    total += count
                                    require(total <= asset.size && total <= MAX_APK)
                                    digest.update(buffer, 0, count)
                                    output.write(buffer, 0, count)
                                    val percent = (total * 100 / asset.size).toInt()
                                    if (percent != displayed) {
                                        displayed = percent
                                        main.post { if (!activity.isDestroyed && progress.isShowing) progress.progress = percent }
                                    }
                                }
                                require(total == asset.size)
                            }
                        }
                    } finally { conn.disconnect() }
                    require(hex(digest.digest()) == asset.sha)
                    require(!cancel.get() && !activity.isDestroyed)
                    verifyApk(context, temp, release.version)
                    require(!cancel.get() && !activity.isDestroyed)
                    require(temp.renameTo(target))
                    Verified(release, target)
                } finally { temp.delete() }
            }
            main.post {
                busy = false
                if (!activity.isDestroyed && progress.isShowing) progress.dismiss()
                result.onSuccess {
                    ready = it
                    if (activity.canPresentUpdate()) showInstall(activity, it)
                    else toast(context, "APK проверен. Откройте раздел обновлений для установки.")
                }.onFailure {
                    if (activity.canPresentUpdate() && !cancel.get()) AlertDialog.Builder(activity)
                        .setTitle("Обновление не установлено")
                        .setMessage("Загрузка прервана либо APK не прошёл проверку размера, SHA-256, пакета, версии или сертификата. Непроверенный файл не передан установщику.")
                        .setNeutralButton("Страница релиза") { _, _ -> browser(activity, release.url) }
                        .setPositiveButton("Закрыть", null).show()
                }
            }
        }
    }

    private fun readyFileCleanup(dir: File) {
        dir.listFiles()?.forEach {
            if (UpdateRules.validName(it.name) ||
                (it.name.endsWith(".part.apk") && UpdateRules.validName(it.name.removeSuffix(".part.apk")))) it.delete()
        }
    }

    private fun verifyApk(context: Context, file: File, version: String) {
        val pm = context.packageManager
        val installed = pm.getPackageInfo(context.packageName, signingFlags())
        val archive = pm.getPackageArchiveInfo(file.absolutePath, signingFlags()) ?: error("Invalid APK")
        require(archive.packageName == installed.packageName)
        require(archive.versionName == version && UpdateRules.compare(version, installed.versionName ?: "") > 0)
        require(versionCode(archive) > versionCode(installed))
        require(certificates(installed) == setOf(CERT_SHA256))
        require(certificates(archive) == certificates(installed))
    }

    @Suppress("DEPRECATION")
    private fun versionCode(info: PackageInfo) =
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()

    @Suppress("DEPRECATION")
    private fun signingFlags() = if (Build.VERSION.SDK_INT >= 28)
        PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

    @Suppress("DEPRECATION")
    private fun certificates(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
        return signatures?.map {
            hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray()))
        }?.toSet() ?: emptySet()
    }

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 255) }

    private fun showInstall(activity: MainActivity, item: Verified) {
        if (!item.file.isFile || UpdateRules.compare(item.release.version, current(activity)) <= 0) {
            ready = null
            toast(activity, "Проверенный APK недоступен. Повторите проверку обновлений.")
            return
        }
        AlertDialog.Builder(activity).setTitle("APK проверен")
            .setMessage(item.file.name + "\n\nSHA-256, пакет, версия и сертификат совпадают. " +
                "Подтвердите установку в системном установщике Android.\n\n" + WARNING)
            .setNegativeButton("Позже", null)
            .setPositiveButton("Установить") { _, _ ->
                if (!activity.packageManager.canRequestPackageInstalls()) {
                    AlertDialog.Builder(activity).setTitle("Разрешение Android")
                        .setMessage("Для установки проверенного APK Android требует отдельное разрешение для TG WS Ram. Если вы не хотите его выдавать, закройте окно. Не отключайте Play Защиту.")
                        .setPositiveButton("Открыть настройки") { _, _ ->
                            waitingPermission = activity.openIntent(
                                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + activity.packageName)),
                                "Настройки установки недоступны"
                            )
                        }.setNegativeButton("Отмена", null).show()
                } else {
                    val uri = Uri.Builder().scheme("content")
                        .authority(activity.packageName + ".updates").appendPath(item.file.name).build()
                    activity.openIntent(Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        .apply { clipData = ClipData.newRawUri("APK", uri) }, "Не удалось открыть установщик Android")
                }
            }.show()
    }

    private fun browser(activity: MainActivity, url: String) {
        activity.openIntent(Intent(Intent.ACTION_VIEW, Uri.parse(url)), "Не удалось открыть GitHub")
    }

    private fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    // No HTTP downgrade, no arbitrary redirects, and bounded connection/read timeouts.
    private fun connection(initial: URL, api: Boolean): HttpURLConnection {
        var url = initial
        repeat(5) {
            require(UpdateRules.trustedUrl(url, api))
            val c = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000
                readTimeout = 15000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "TG-WS-Ram-Android")
                if (api) setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("Accept-Encoding", "identity")
            }
            val code = try { c.responseCode } catch (e: Exception) { c.disconnect(); throw e }
            if (code !in listOf(301, 302, 303, 307, 308)) return c
            val location = c.getHeaderField("Location")
            c.disconnect()
            require(!location.isNullOrBlank())
            url = URL(url, location)
        }
        error("Too many redirects")
    }

    fun showSettings(activity: MainActivity) {
        val prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val holder = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val p = (20 * resources.displayMetrics.density).toInt()
            setPadding(p, p, p, 0)
        }
        holder.addView(TextView(activity).apply {
            text = "Проверяем стабильные версии на GitHub при открытии приложения, не чаще раза в сутки после успешной проверки. Загрузка и установка — только по вашему подтверждению."
        })
        holder.addView(CheckBox(activity).apply {
            text = "Автоматическая проверка обновлений"
            isChecked = prefs.getBoolean("enabled", true)
            setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean("enabled", checked).apply() }
        })
        AlertDialog.Builder(activity).setTitle("Обновления · " + current(activity))
            .setView(holder)
            .setPositiveButton(if (ready?.file?.isFile == true) "Установить / проверить" else "Проверить сейчас") { _, _ -> check(activity, true) }
            .setNeutralButton("GitHub") { _, _ -> browser(activity, RELEASES) }
            .setNegativeButton("Закрыть", null).show()
    }
}
