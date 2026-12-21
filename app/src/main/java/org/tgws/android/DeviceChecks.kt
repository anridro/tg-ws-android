package org.tgws.android

import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.PowerManager

/** Checks only public Android signals; OEM sleep lists and Telegram notifications are manual. */
internal object DeviceChecks {
    data class Telegram(val name: String, val packageName: String, val batteryExempt: Boolean?)
    data class Snapshot(
        val notifications: Boolean?,
        val channelBlocked: Boolean?,
        val batteryExempt: Boolean?,
        val telegram: List<Telegram>,
        val network: String
    ) {
        val warnings: Int get() =
            (if (notifications != true || channelBlocked == true) 1 else 0) +
            (if (batteryExempt != true) 1 else 0) +
            (if (telegram.isEmpty() || telegram.any { it.batteryExempt != true }) 1 else 0)
    }

    private val known = listOf(
        "Telegram" to "org.telegram.messenger",
        "Telegram (с сайта)" to "org.telegram.messenger.web",
        "Telegram X" to "org.thunderdog.challegram"
    )

    fun read(context: Context): Snapshot {
        val notifications = context.getSystemService(NotificationManager::class.java)
        val power = context.getSystemService(PowerManager::class.java)
        val enabled = runCatching {
            notifications.areNotificationsEnabled() &&
                (Build.VERSION.SDK_INT < 33 ||
                    context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED)
        }.getOrNull()
        val channelBlocked = runCatching {
            notifications.getNotificationChannel("proxy")?.let {
                it.importance == NotificationManager.IMPORTANCE_NONE
            }
        }.getOrNull()
        fun exempt(pkg: String) = runCatching { power.isIgnoringBatteryOptimizations(pkg) }.getOrNull()
        val installed = known.mapNotNull { (name, pkg) ->
            val exists = runCatching { context.packageManager.getApplicationInfo(pkg, 0).enabled }
                .getOrDefault(false)
            if (exists) Telegram(name, pkg, exempt(pkg)) else null
        }
        val network = runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            if (caps == null) "Нет активной сети"
            else {
                val kind = when {
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Мобильная сеть"
                    else -> "Другая сеть"
                }
                kind + if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
                    " (Android подтвердил интернет)" else " (интернет не подтверждён Android)"
            }
        }.getOrDefault("Не удалось определить")
        return Snapshot(enabled, channelBlocked, exempt(context.packageName), installed, network)
    }

    fun batteryText(exempt: Boolean?) = when (exempt) {
        true -> "В списке исключений Android"
        false -> "Исключение Android не обнаружено"
        null -> "Не удалось проверить"
    }

    fun notificationText(s: Snapshot) = when {
        s.notifications == false -> "Уведомления отключены"
        s.channelBlocked == true -> "Канал прокси отключён"
        s.notifications == true -> "Уведомления разрешены" +
            if (s.channelBlocked == null) " (канал проверится после запуска)" else ""
        else -> "Не удалось проверить"
    }
}
