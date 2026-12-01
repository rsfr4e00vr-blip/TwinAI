package com.twinai.app.hub

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.IBinder
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.twinai.app.MainActivity
import com.twinai.app.core.TwinCore
import com.twinai.app.core.agent.ApprovalGate
import com.twinai.app.core.agent.TaskStatus
import com.twinai.app.connect.client.MasterClient
import com.twinai.app.connect.client.WarehouseTextModel

class HubVoiceService : Service() {
    private val stateHandler = Handler(Looper.getMainLooper())
    private val stateHeartbeat = object : Runnable {
        override fun run() {
            if (controller == null) return
            getSharedPreferences("twinai_voice_state", MODE_PRIVATE).edit()
                .putLong("heartbeat_at", System.currentTimeMillis())
                .apply()
            stateHandler.postDelayed(this, 5_000L)
        }
    }
    private var controller: HubVoiceController? = null
    @Volatile private var approvalRequest: ApprovalGate.Request? = null
    @Volatile private var screenRecordingPending = false
    @Volatile private var screenRecordingAccepted = false
    private val approvalListener: (ApprovalGate.Request?) -> Unit = { request ->
        approvalRequest = request
        val status = if (request == null) "Подтверждение завершено" else "Нужно разрешить действие: ${request.tool}"
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(status))
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val recordingPrefs = getSharedPreferences("twinai_screen_recording", MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val pendingAge = now - recordingPrefs.getLong("pending_at", 0L)
        val acceptedAge = now - recordingPrefs.getLong("accepted_at", 0L)
        val wasAccepted = recordingPrefs.getBoolean("accepted", false)
        val pendingLimit = if (wasAccepted) 120_000L else 30_000L
        screenRecordingPending = recordingPrefs.getBoolean("pending", false) &&
            pendingAge >= 0L && pendingAge <= pendingLimit
        screenRecordingAccepted = screenRecordingPending &&
            wasAccepted && acceptedAge >= 0L && acceptedAge <= 120_000L
        if (!screenRecordingPending) {
            recordingPrefs.edit().putBoolean("pending", false).putBoolean("accepted", false).apply()
        }
        startInForeground()
        TwinCore.get(this).gate.addPendingListener(approvalListener)
        getSharedPreferences("twinai_voice_state", MODE_PRIVATE).edit()
            .putBoolean("active", true)
            .putString("status", "Голосовой модуль запускается. Загружаю локальные модели…")
            .apply()
        controller = HubVoiceController(this, ::handleCommand) { state ->
            getSharedPreferences("twinai_voice_state", MODE_PRIVATE).edit()
                .putBoolean("active", true)
                .putString("status", state)
                .apply()
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(state))
        }
        controller?.startContinuous()
        stateHandler.post(stateHeartbeat)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val commandIntent = intent ?: return START_NOT_STICKY
        when (commandIntent.action) {
            ACTION_STOP -> {
                controller?.stopContinuous()
                controller?.destroy()
                controller = null
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_ENROLL_OWNER -> {
                getSharedPreferences("twinai_voice_state", MODE_PRIVATE).edit()
                    .putString("status", "Подготавливаю запись трёх образцов голоса…")
                    .apply()
                controller?.enrollOwner()
            }
            ACTION_SCREEN_RECORDING_START -> {
                // Release the wake-word AudioRecord before the recorder opens the microphone.
                val micReleased = controller?.stopContinuousAndWait() ?: true
                if (!micReleased) {
                    controller?.startContinuous()
                    getSystemService(NotificationManager::class.java).notify(
                        NOTIFICATION_ID, notification("Микрофон ещё занят голосовым движком. Повтори запуск записи через несколько секунд.")
                    )
                    return START_NOT_STICKY
                }
                screenRecordingPending = false
                screenRecordingAccepted = false
                getSharedPreferences("twinai_screen_recording", MODE_PRIVATE).edit()
                    .putBoolean("pending", false).putBoolean("accepted", false).apply()
                val projectionData: Intent? = if (Build.VERSION.SDK_INT >= 33) {
                    commandIntent.getParcelableExtra(ScreenRecordingService.EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    commandIntent.getParcelableExtra(ScreenRecordingService.EXTRA_RESULT_DATA)
                }
                val capture = Intent(this, ScreenRecordingService::class.java)
                    .setAction(ScreenRecordingService.ACTION_START)
                    .putExtra(ScreenRecordingService.EXTRA_RESULT_CODE, commandIntent.getIntExtra(ScreenRecordingService.EXTRA_RESULT_CODE, 0))
                    .putExtra(ScreenRecordingService.EXTRA_RESULT_DATA, projectionData)
                try {
                    startForegroundService(capture)
                } catch (error: Throwable) {
                    controller?.startContinuous()
                    getSystemService(NotificationManager::class.java).notify(
                        NOTIFICATION_ID, notification("Не удалось запустить запись: ${error.message ?: "ошибка Android"}")
                    )
                }
            }
            ACTION_SCREEN_RECORDING_RESUME -> {
                controller?.startContinuous()
            }
            ACTION_SCREEN_RECORDING_CANCEL -> {
                screenRecordingPending = false
                screenRecordingAccepted = false
                getSharedPreferences("twinai_screen_recording", MODE_PRIVATE).edit()
                    .putBoolean("pending", false).putBoolean("accepted", false).apply()
                getSystemService(NotificationManager::class.java).notify(
                    NOTIFICATION_ID, notification("Запись экрана отменена.")
                )
            }
            ACTION_APPROVE -> {
                TwinCore.get(this).gate.answer(true)
                approvalRequest = null
                getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification("Действие разрешено"))
            }
            ACTION_DENY -> {
                TwinCore.get(this).gate.answer(false)
                approvalRequest = null
                getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification("Действие отклонено"))
            }
        }
        // Keep the foreground listener eligible for system restart after process reclamation.
        // A deliberate user stop still returns START_NOT_STICKY above.
        return START_STICKY
    }

    private fun handleCommand(phrase: String): String {
        val normalized = phrase.trim().lowercase().replace('ё', 'е')
        val recordingReply = handleScreenRecordingVoiceCommand(normalized)
        if (recordingReply != null) return recordingReply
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
        val appName = VoiceCommandParser.appNameFromPhrase(phrase)
        if (appName != null) {
            if (appName.isBlank()) return "Назови приложение, которое нужно открыть."
            return if (controller?.launchApp(appName) == true) "Открываю $appName."
            else "Приложение «$appName» не найдено или Android не разрешил его запустить."
        }
        val direct = directDeviceCommand(phrase)
        if (direct != null) return direct
        val core = TwinCore.get(this)
        // A Client can still talk to its own local model before pairing a Warehouse.
        // If paired, normal speech uses chat and explicit phone actions use the remote agent.
        if (core.role.equals("client", ignoreCase = true)) {
            val warehouse = MasterClient(this)
            if (warehouse.paired) {
                return runCatching {
                    if (VoiceCommandParser.isAgentTask(phrase)) {
                        // Warehouse supplies inference; the phone that heard the command executes its own device tools.
                        val task = core.runTask(
                            phrase,
                            onEvent = { event -> getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(event)) },
                            modelOverride = WarehouseTextModel(warehouse)
                        )
                        if (task.status == TaskStatus.SUCCEEDED) task.finalSummary ?: "Задача выполнена."
                        else "Задача не выполнена: ${task.error ?: task.status.name}"
                    } else warehouse.chat(phrase) { }
                }.getOrElse { "Не удалось использовать модель Склада: ${it.message ?: "нет соединения"}. Проверь сеть и разрешения телефона." }
            }
        }
        return runCatching {
            if (!VoiceCommandParser.isAgentTask(phrase)) {
                // Normal speech goes to TwinAI's local chat model; the Warehouse is optional.
                core.chat(phrase, onToken = {})
            } else {
                val task = core.runTask(phrase, onEvent = { event ->
                    getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(event))
                })
                if (task.status == TaskStatus.SUCCEEDED) {
                    task.finalSummary?.takeIf { it.isNotBlank() } ?: "Задача выполнена, но агент не вернул итоговый ответ."
                } else {
                    "Задача не выполнена: ${task.error ?: task.status.name}"
                }
            }
        }.getOrElse { "Не удалось обработать голосовой запрос: ${it.message ?: "ошибка"}" }
    }

    /**
     * Screen capture requires a visible Activity and fresh Android consent for every session.
     * Voice confirmation therefore arms a notification action; it never starts capture invisibly.
     */
    private fun handleScreenRecordingVoiceCommand(normalized: String): String? {
        val prefs = getSharedPreferences("twinai_screen_recording", MODE_PRIVATE)
        val pendingAge = System.currentTimeMillis() - prefs.getLong("pending_at", 0L)
        val pendingLimit = if (screenRecordingAccepted) 120_000L else 30_000L
        if (screenRecordingPending && (pendingAge < 0L || pendingAge > pendingLimit)) {
            screenRecordingPending = false
            screenRecordingAccepted = false
            prefs.edit().putBoolean("pending", false).putBoolean("accepted", false).apply()
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification("Запрос записи истёк. Скажи команду ещё раз."))
            return "Время подтверждения истекло. Если нужна запись, попроси меня включить её ещё раз."
        }
        val yes = normalized.trimEnd('.', ',', '!', '?') in setOf("да", "ага", "подтверждаю", "разрешаю", "включай", "начинай")
        val no = normalized.trimEnd('.', ',', '!', '?') in setOf("нет", "не надо", "отмена", "отмени", "не включай")
        if (screenRecordingPending) {
            if (yes) {
                screenRecordingAccepted = true
                prefs.edit().putBoolean("accepted", true).putLong("accepted_at", System.currentTimeMillis()).apply()
                getSystemService(NotificationManager::class.java).notify(
                    NOTIFICATION_ID,
                    notification("Подтверждено. Нажми «Разрешить запись» в уведомлении — Android запросит доступ к экрану.")
                )
                return "Хорошо. Нажми «Разрешить запись» в уведомлении TwinAI. Android должен показать системное окно доступа к экрану."
            }
            if (no) {
                screenRecordingPending = false
                screenRecordingAccepted = false
                prefs.edit().putBoolean("pending", false).putBoolean("accepted", false).apply()
                getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification("Запись экрана отменена."))
                return "Запись отменена. Ничего не записываю."
            }
        }
        val startRequest = listOf(
            "включи запись экрана", "начни запись экрана", "запусти запись экрана",
            "записывай экран", "включай запись экрана", "включи запись", "включай запись",
            "начни запись", "запусти запись"
        ).any { normalized.contains(it) }
        if (!startRequest) return null
        val notifications = getSystemService(NotificationManager::class.java)
        val channelDisabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            notifications.getNotificationChannel(CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE
        if (!notifications.areNotificationsEnabled() || channelDisabled) {
            return "Сначала включи уведомления TwinAI в настройках Android. Без кнопки в уведомлении Android не даст безопасно открыть разрешение на запись экрана."
        }
        screenRecordingPending = true
        screenRecordingAccepted = false
        prefs.edit().putBoolean("pending", true).putBoolean("accepted", false)
            .putLong("pending_at", System.currentTimeMillis()).putLong("accepted_at", 0L).apply()
        getSystemService(NotificationManager::class.java).notify(
            NOTIFICATION_ID,
            notification("Ожидаю голосовое подтверждение записи экрана.")
        )
        return "Записать экран со звуком микрофона? Скажи «да» или «нет»."
    }

    private fun directDeviceCommand(phrase: String): String? {
        val normalized = phrase.trim().lowercase()
        if (normalized in setOf("информация об устройстве", "параметры устройства", "характеристики телефона")) {
            return NativeDeviceController.deviceInfo()
        }

        fun askForSettingsAccess(): String =
            "Сначала открой TwinAI → Hub → «Разрешить TwinAI изменять системные настройки», выдай разрешение Android и повтори команду."

        val brightnessMatch = Regex("""(?:яркость|установи яркость)\s+(\d{1,3})(%)?""").find(normalized)
        if (brightnessMatch != null) {
            val amount = brightnessMatch.groupValues[1].toIntOrNull()
                ?: return "Назови яркость числом от 0 до 255 или процентом."
            val value = if (brightnessMatch.groupValues[2] == "%") amount * 255 / 100 else amount
            if (value !in 0..255) return "Яркость должна быть от 0 до 255 или от 0 до 100 процентов."
            if (!NativeDeviceController.canModifySettings(this)) return askForSettingsAccess()
            return runCatching {
                NativeDeviceController.setBrightness(this, value)
                "Яркость установлена: $value из 255."
            }.getOrElse { "Не удалось изменить яркость: ${it.message}" }
        }

        val timeoutMatch = Regex("""(?:таймаут экрана|выключение экрана через)\s+(\d{1,4})""").find(normalized)
        if (timeoutMatch != null) {
            val seconds = timeoutMatch.groupValues[1].toIntOrNull() ?: return "Назови время в секундах."
            val milliseconds = seconds.toLong() * 1000L
            if (milliseconds !in 15_000L..1_800_000L) return "Время должно быть от 15 до 1800 секунд."
            if (!NativeDeviceController.canModifySettings(this)) return askForSettingsAccess()
            return runCatching {
                NativeDeviceController.setScreenTimeout(this, milliseconds.toInt())
                "Таймаут экрана установлен: $seconds секунд."
            }.getOrElse { "Не удалось изменить таймаут: ${it.message}" }
        }

        val animationMatch = Regex("""(?:скорость анимации|анимация)\s+(0(?:[.,]\d+)?|[1-5](?:[.,]\d+)?)""").find(normalized)
        if (animationMatch != null) {
            val scale = animationMatch.groupValues[1].replace(',', '.').toFloatOrNull()
                ?: return "Назови скорость от 0 до 5, например: скорость анимации 0.5."
            if (!NativeDeviceController.canWriteSecureSettings(this)) {
                return "Эта команда заработает после установки TwinAI как системного приложения в прошивке TwinAI OS. В обычном Android такой доступ запрещён."
            }
            return runCatching {
                NativeDeviceController.setAnimationScale(this, scale)
                "Системная скорость анимации установлена: $scale."
            }.getOrElse { "Не удалось изменить скорость анимации: ${it.message}" }
        }
        if (normalized.startsWith("останови приложение ")) {
            return "Android запрещает обычному приложению принудительно останавливать другие приложения. Открой настройки приложения или меню последних приложений."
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
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("TwinAI активен")
            .setContentText(state.ifBlank { "Готов слушать команды" })
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_media_pause, "Остановить", stopIntent)
        if (screenRecordingAccepted) {
            val recordIntent = PendingIntent.getActivity(
                this, 7, Intent(this, ScreenCapturePermissionActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(android.R.drawable.ic_menu_camera, "Разрешить запись", recordIntent)
        }
        if (approvalRequest != null) {
            val approveIntent = PendingIntent.getService(
                this, 3, Intent(this, HubVoiceService::class.java).setAction(ACTION_APPROVE),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val denyIntent = PendingIntent.getService(
                this, 4, Intent(this, HubVoiceService::class.java).setAction(ACTION_DENY),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(android.R.drawable.ic_menu_view, "Разрешить", approveIntent)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Отклонить", denyIntent)
        }
        return builder.build()
    }

    private fun startInForeground() {
        val n = notification("Запускаю локальный голосовой движок…")
        val foregroundType = ForegroundServiceTypePolicy.microphone(Build.VERSION.SDK_INT)
        if (foregroundType != null) {
            startForeground(NOTIFICATION_ID, n, foregroundType)
        } else {
            startForeground(NOTIFICATION_ID, n)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stateHandler.removeCallbacks(stateHeartbeat)
        controller?.destroy()
        controller = null
        // Runtime destruction emits a final callback, so persist the stopped state afterwards.
        getSharedPreferences("twinai_voice_state", MODE_PRIVATE).edit()
            .putBoolean("active", false)
            .putLong("heartbeat_at", 0L)
            .putString("status", "Голосовой модуль остановлен")
            .apply()
        TwinCore.get(this).gate.removePendingListener(approvalListener)
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.twinai.app.hub.STOP_VOICE"
        const val ACTION_ENROLL_OWNER = "com.twinai.app.hub.ENROLL_OWNER"
        const val ACTION_APPROVE = "com.twinai.app.hub.APPROVE"
        const val ACTION_DENY = "com.twinai.app.hub.DENY"
        const val ACTION_SCREEN_RECORDING_START = "com.twinai.app.hub.START_SCREEN_RECORDING"
        const val ACTION_SCREEN_RECORDING_CANCEL = "com.twinai.app.hub.CANCEL_SCREEN_RECORDING"
        const val ACTION_SCREEN_RECORDING_RESUME = "com.twinai.app.hub.RESUME_AFTER_SCREEN_RECORDING"
        private const val CHANNEL_ID = "twinai_voice"
        private const val NOTIFICATION_ID = 7312
    }
}