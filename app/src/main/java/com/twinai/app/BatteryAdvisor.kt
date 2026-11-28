package com.twinai.app

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Консультативные рекомендации по батарее и приложениям.
 * Не меняет системные настройки и не удаляет приложения без явного согласия пользователя.
 * «Вредоносные» приложения полноценно детектировать без антивирусного движка нельзя —
 * здесь только подсказки и глубокие ссылки в системные экраны Android.
 */
object BatteryAdvisor {

    data class Advice(
        val summary: String,
        val actions: List<String>,
        val suspectPackages: List<String>,
    )

    fun analyze(context: Context, snapshot: DeviceSnapshot): Advice {
        val actions = mutableListOf<String>()
        val suspects = mutableListOf<String>()

        when {
            snapshot.batteryPercent !in 0..100 -> actions += "Android не предоставил достоверный уровень заряда. Обновите измерение и проверьте системный индикатор батареи."
            snapshot.batteryPercent < 15 -> actions += "Заряд критически низкий — подключите зарядку и включите энергосбережение Android."
            snapshot.batteryPercent < 25 -> actions += "Заряд низкий. Закройте тяжёлые приложения и снизьте яркость."
            else -> actions += "Уровень заряда в приемлемом диапазоне."
        }

        snapshot.temperatureC?.let { t ->
            when {
                t >= 42f -> actions += "Температура батареи высокая (${"%.1f".format(t)}°C). Снимите чехол, остановите тяжёлые задачи, дайте остыть."
                t >= 38f -> actions += "Температура повышена (${"%.1f".format(t)}°C). Избегайте долгих игр и зарядки на солнце."
                else -> actions += "Температура батареи в норме."
            }
        }

        if (snapshot.ramAvailableMb < 800) {
            actions += "Мало свободной RAM (${snapshot.ramAvailableMb} МБ). Закройте фоновые приложения через недавние задачи."
        }

        // Подозрительные по имени установленные сторонние пакеты (эвристика, не антивирус)
        val pm = context.packageManager
        val installed = runCatching {
            pm.getInstalledApplications(PackageManager.GET_META_DATA)
                .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 }
                .mapNotNull { ai ->
                    val label = runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(ai.packageName)
                    ai.packageName to label
                }
        }.getOrDefault(emptyList())

        val drainHints = listOf("cleaner", "booster", "optimizer", "battery doctor", "speed up", "ram booster", "antivirus free")
        for ((pkg, label) in installed) {
            val low = (label + " " + pkg).lowercase()
            if (drainHints.any { low.contains(it) }) {
                suspects += "$label ($pkg) — часто такие «ускорители» сами едят батарею"
            }
        }

        if (suspects.isEmpty()) {
            actions += "Явных «ускорителей/чистильщиков» по имени не найдено. Проверьте расход батареи в системных настройках."
        } else {
            actions += "Найдены приложения, которые часто сами расходуют батарею. Удаление — только вручную через системный экран (кнопка ниже)."
        }

        actions += "TwinAI не удаляет приложения сам и не меняет настройки системы без вашего подтверждения."

        val summary = buildString {
            append(if (snapshot.batteryPercent in 0..100) "Батарея ${snapshot.batteryPercent}%" else "Уровень заряда неизвестен")
            if (snapshot.isCharging) append(", на зарядке")
            snapshot.temperatureC?.let { append(", ${"%.1f".format(it)}°C") }
            append(". RAM свободно ${snapshot.ramAvailableMb} МБ.")
        }

        return Advice(summary, actions, suspects.take(12))
    }

    /** Открыть системный экран использования батареи (пользователь сам решает). */
    fun openBatteryUsage(context: Context) {
        val intents = listOf(
            Intent(Intent.ACTION_POWER_USAGE_SUMMARY),
            Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS),
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        )
        for (i in intents) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (i.resolveActivity(context.packageManager) != null) {
                context.startActivity(i)
                return
            }
        }
        openAppSettings(context, context.packageName)
    }

    fun openAppSettings(context: Context, packageName: String) {
        val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(i) }
    }

    fun openUninstall(context: Context, packageName: String) {
        val i = Intent(Intent.ACTION_DELETE).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(i) }
    }
}
