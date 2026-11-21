package com.twinai.app.hub

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.twinai.app.MainActivity

class HubVoiceService : Service() {
    private var controller: HubVoiceController? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startInForeground()
        controller = HubVoiceController(this, { phrase ->
            val response = handleCommand(phrase)
            controller?.speak(response)
        }, { state ->
            val manager = getSystemService(NotificationManager::class.java)
            manager.notify(NOTIFICATION_ID, notification(state))
        })
        controller?.startContinuous()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            controller?.stopContinuous()
            controller?.destroy()
            controller = null
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        return START_NOT_STICKY
    }

    private fun handleCommand(phrase: String): String {
        val normalized = phrase.trim().lowercase()
        return when {
            normalized.startsWith("открой ") -> {
                val appName = phrase.substringAfter(" ", "")
                if (controller?.launchApp(appName) == true) "Уже открываю $appName." else "Чел, не нашла приложение «$appName». Проверь название."
            }
            HubAccessibilityService.instance == null ->
                "Ой, Android пока не дал мне доступ к управлению экраном. Включи TwinAI в специальных возможностях."
            else -> HubAccessibilityService.instance?.perform(phrase)
                ?: "Чел, служба управления экраном сейчас недоступна."
        }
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
        val n = notification("Запускаю голосовой режим…")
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
        private const val CHANNEL_ID = "twinai_voice"
        private const val NOTIFICATION_ID = 7312
    }
}
