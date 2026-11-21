package com.twinai.app.hub

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.twinai.app.MainActivity
import com.twinai.app.core.TwinCore
import com.twinai.app.shizuku.ShizukuDeviceController

class HubVoiceService : Service() {
    private var controller: HubVoiceController? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startInForeground()
        controller = HubVoiceController(this, ::handleCommand) { state ->
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(state))
        }
        controller?.startContinuous()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                controller?.stopContinuous()
                controller?.destroy()
                controller = null
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_ENROLL_OWNER -> controller?.enrollOwner()
        }
        return START_NOT_STICKY
    }

    private fun handleCommand(phrase: String): String {
        val normalized = phrase.trim().lowercase()
        val settingsAction = when (normalized) {
            "открой настройки", "настройки" -> Settings.ACTION_SETTINGS
            "открой настройки wi-fi", "открой настройки wifi", "настройки wi-fi", "настройки wifi" -> Settings.ACTION_WIFI_SETTINGS
            "открой настройки bluetooth", "настройки bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "открой настройки экрана", "настройки экрана" -> Settings.ACTION_DISPLAY_SETTINGS
            "открой настройки звука", "настройки звука" -> Settings.ACTION_SOUND_SETTINGS
            else -> null
        }
        if (settingsAction != null) {
            return runCatching {
                startActivity(Intent(settingsAction).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Открываю системные настройки. Изменения подтвердить должен ты."
            }.getOrElse { "Не удалось открыть настройки: ${it.message}" }
        }
        val openPrefix = listOf("открой приложение ", "открой ", "запусти приложение ", "запусти ", "включи приложение ", "включи ")
            .firstOrNull { normalized.startsWith(it) }
        if (openPrefix != null) {
            val requested = phrase.substringAfter(openPrefix, "").trim()
                .replace(Regex("^(мне|пожалуйста)\\s+", RegexOption.IGNORE_CASE), "")
                .trim().trimEnd('.', ',', '!', '?')
            val appName = when (requested.lowercase().replace('ё', 'е')) {
                "ютуб", "ютьюб", "youtube" -> "YouTube"
                "телеграм", "телеграмм" -> "Telegram"
                "хром" -> "Chrome"
                "вотсап", "ватсап" -> "WhatsApp"
                "инстаграм" -> "Instagram"
                "тикток" -> "TikTok"
                else -> requested
            }
            if (appName.isBlank()) return "Назови приложение, которое нужно открыть."
            return if (controller?.launchApp(appName) == true) "Открываю $appName."
            else "Приложение «$appName» не найдено или Android не разрешил его запустить."
        }
        val direct = directDeviceCommand(phrase)
        if (direct != null) return direct
        return runCatching { TwinCore.get(this).chat(phrase) }
            .getOrElse { "Не смогла обработать запрос: ${it.message ?: "ошибка"}" }
    }

    private fun directDeviceCommand(phrase: String): String? {
        val normalized = phrase.trim().lowercase()
        val shizukuConnected = ShizukuDeviceController.isConnected()
        fun requireShizuku(): String? =
            if (shizukuConnected) null else "Сначала подключи Shizuku в разделе «Расширенное управление Android»."

        if (normalized in setOf("информация об устройстве", "параметры устройства", "характеристики телефона")) {
            requireShizuku()?.let { return it }
            return runCatching { ShizukuDeviceController.getDeviceInfo() }
                .getOrElse { "Не удалось прочитать устройство: ${it.message}" }
        }
        val brightnessMatch = Regex("""(?:яркость|установи яркость)\s+(\d{1,3})(%)?""").find(normalized)
        if (brightnessMatch != null) {
            requireShizuku()?.let { return it }
            val amount = brightnessMatch.groupValues[1].toIntOrNull() ?: return "Назови яркость числом от 0 до 255 или процентом."
            val value = if (brightnessMatch.groupValues[2] == "%") (amount * 255 / 100) else amount
            if (value !in 0..255) return "Яркость должна быть от 0 до 255 или от 0 до 100 процентов."
            return runCatching { ShizukuDeviceController.setScreenBrightness(value); "Яркость установлена: $value из 255." }
                .getOrElse { "Не удалось изменить яркость: ${it.message}" }
        }
        val timeoutMatch = Regex("""(?:таймаут экрана|выключение экрана через)\s+(\d{1,4})""").find(normalized)
        if (timeoutMatch != null) {
            requireShizuku()?.let { return it }
            val seconds = timeoutMatch.groupValues[1].toIntOrNull() ?: return "Назови время в секундах."
            val milliseconds = seconds.toLong() * 1000L
            if (milliseconds !in 15_000L..1_800_000L) return "Время должно быть от 15 до 1800 секунд."
            return runCatching { ShizukuDeviceController.setScreenTimeout(milliseconds.toInt()); "Таймаут экрана установлен: $seconds секунд." }
                .getOrElse { "Не удалось изменить таймаут: ${it.message}" }
        }
        val animationMatch = Regex("""(?:скорость анимации|анимация)\s+(\d+(?:[.,]\d+)?)""").find(normalized)
        if (animationMatch != null) {
            requireShizuku()?.let { return it }
            val scale = animationMatch.groupValues[1].replace(',', '.').toFloatOrNull()
                ?: return "Назови скорость анимации от 0 до 2."
            if (!scale.isFinite() || scale !in 0f..2f) return "Скорость анимации должна быть от 0 до 2."
            return runCatching { ShizukuDeviceController.setAnimationScale(scale); "Скорость анимации установлена: $scale." }
                .getOrElse { "Не удалось изменить анимацию: ${it.message}" }
        }
        if (normalized.startsWith("останови приложение ")) {
            requireShizuku()?.let { return it }
            val label = phrase.substringAfter("останови приложение ").trim()
            val pm = packageManager
            val target = pm.queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL
            ).firstOrNull { it.loadLabel(pm).toString().equals(label, ignoreCase = true) }
                ?: pm.queryIntentActivities(
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL
                ).firstOrNull { it.loadLabel(pm).toString().contains(label, ignoreCase = true) }
            val packageName = target?.activityInfo?.packageName ?: return "Не нашла приложение «$label»."
            return runCatching { ShizukuDeviceController.forceStopApp(packageName); "Остановила приложение $label." }
                .getOrElse { "Не удалось остановить приложение: ${it.message}" }
        }
        val deviceVerbs = listOf(
            "назад", "домой", "на главный", "рабочий стол", "последние приложения", "недавние",
            "уведомлени", "быстрые настройки", "открой быстрые настройки", "меню питания", "открой меню питания",
            "настройки wi-fi", "настройки wifi", "открой настройки", "настройки bluetooth", "настройки экрана", "настройки звука",
            "разделенный экран", "громче", "увеличь громкость", "тише", "уменьши громкость", "выключи звук",
            "без звука", "заблокируй", "выключи экран", "нажми ", "долгое нажатие ", "введи ",
            "прочитай экран", "что на экране", "найди на экране ", "прокрути ", "свайп ", "тап "
        )
        if (deviceVerbs.none { normalized.startsWith(it) || normalized == it.trim() }) return null
        val service = HubAccessibilityService.instance
            ?: return "Android пока не дал доступ к управлению экраном. Включи TwinAI в специальных возможностях."
        return service.perform(phrase)
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "TwinAI — голосовой помощник", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Показывает, когда TwinAI слушает голосовые команды"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun notification(state: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 2, Intent(this, HubVoiceService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("TwinAI активен")
            .setContentText(state.ifBlank { "Готов слушать команды" })
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_media_pause, "Остановить", stopIntent)
            .build()
    }

    private fun startInForeground() {
        val n = notification("Запускаю локальный голосовой движок…")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else startForeground(NOTIFICATION_ID, n)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        controller?.destroy()
        controller = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.twinai.app.hub.STOP_VOICE"
        const val ACTION_ENROLL_OWNER = "com.twinai.app.hub.ENROLL_OWNER"
        private const val CHANNEL_ID = "twinai_voice"
        private const val NOTIFICATION_ID = 7312
    }
}