package com.twinai.app.hub

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.ContentValues
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/**
 * Screen + microphone recorder. Capture starts only with the one-session Android
 * MediaProjection token returned by ScreenCapturePermissionActivity.
 */
class ScreenRecordingService : Service() {
    private var projection: MediaProjection? = null
    private var recorder: MediaRecorder? = null
    private var display: VirtualDisplay? = null
    private var output: File? = null
    private var outputUri: Uri? = null
    private var outputDescriptor: ParcelFileDescriptor? = null
    private val stopping = AtomicBoolean(false)
    private var projectionCallback: MediaProjection.Callback? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            finishRecording("Запись остановлена.", true)
            return START_NOT_STICKY
        }
        if (intent?.action != ACTION_START) return START_NOT_STICKY

        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, ActivityResult.RESULT_CANCELED)
        val data = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        if (data == null || resultCode != ActivityResult.RESULT_OK) {
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            startAsForeground()
            startCapture(resultCode, data)
        } catch (error: Throwable) {
            finishRecording("Не удалось начать запись: ${error.message ?: error.javaClass.simpleName}", false)
        }
        return START_NOT_STICKY
    }

    private fun startAsForeground() {
        val notification = buildNotification("Подготавливаю запись экрана…")
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
            else -> startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startCapture(resultCode: Int, data: Intent) {
        val manager = getSystemService(MediaProjectionManager::class.java)
        val activeProjection = manager.getMediaProjection(resultCode, data)
            ?: error("Android не выдал MediaProjection")
        projection = activeProjection

        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
        // Keep the encoder within common Android hardware limits while preserving screen ratio.
        val scale = minOf(1f, 1920f / maxOf(metrics.widthPixels, metrics.heightPixels).toFloat())
        val width = ((metrics.widthPixels * scale).roundToInt() / 2 * 2).coerceAtLeast(2)
        val height = ((metrics.heightPixels * scale).roundToInt() / 2 * 2).coerceAtLeast(2)
        val density = metrics.densityDpi

        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val displayName = "TwinAI_screen_${stamp}.mp4"
        val mediaOutput: String
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/TwinAI")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("Не удалось создать видео в галерее")
            outputUri = uri
            outputDescriptor = contentResolver.openFileDescriptor(uri, "w")
                ?: error("Не удалось открыть файл видео для записи")
            mediaOutput = "media-store"
        } else {
            val moviesDirectory = getExternalFilesDir(Environment.DIRECTORY_MOVIES)
                ?: error("Android не предоставил папку для сохранения видео")
            val folder = File(moviesDirectory, "TwinAI")
            if (!folder.exists() && !folder.mkdirs()) error("Не удалось создать папку для видео")
            val file = File(folder, displayName)
            output = file
            mediaOutput = file.absolutePath
        }

        val media = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(this) else MediaRecorder()
        recorder = media
        media.setAudioSource(MediaRecorder.AudioSource.MIC)
        media.setVideoSource(MediaRecorder.VideoSource.SURFACE)
        media.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) media.setOutputFile(outputDescriptor!!.fileDescriptor)
        else media.setOutputFile(mediaOutput)
        media.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
        media.setVideoSize(width, height)
        media.setVideoFrameRate(30)
        media.setVideoEncodingBitRate(5_000_000)
        media.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        media.setAudioChannels(1)
        media.setAudioSamplingRate(44_100)
        media.setAudioEncodingBitRate(128_000)
        media.prepare()

        val callback = object : MediaProjection.Callback() {
            override fun onStop() {
                finishRecording("Системная запись экрана остановлена.", false)
            }
        }
        projectionCallback = callback
        activeProjection.registerCallback(callback, Handler(Looper.getMainLooper()))
        display = activeProjection.createVirtualDisplay(
            "TwinAI Screen Recording",
            width,
            height,
            density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            media.surface,
            null,
            null
        ) ?: error("Android не создал виртуальный экран")
        media.start()
        getSystemService(NotificationManager::class.java).notify(
            NOTIFICATION_ID,
            buildNotification("Идёт запись экрана и звука микрофона. Нажми «Остановить», когда закончишь.")
        )
    }

    private fun finishRecording(message: String, userRequested: Boolean) {
        if (!stopping.compareAndSet(false, true)) return
        val file = output
        val uri = outputUri
        val stopped = recorder != null && runCatching { recorder?.stop() }.isSuccess
        runCatching { recorder?.reset() }
        runCatching { recorder?.release() }
        recorder = null
        runCatching { outputDescriptor?.close() }
        outputDescriptor = null
        runCatching { display?.release() }
        display = null
        projection?.let { active ->
            runCatching { projectionCallback?.let(active::unregisterCallback) }
            runCatching { active.stop() }
        }
        projection = null
        projectionCallback = null

        val saved = when {
            uri != null && stopped -> runCatching {
                val values = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                contentResolver.update(uri, values, null, null) > 0
            }.getOrDefault(false)
            file != null && stopped -> file.isFile && file.length() > 0L
            else -> false
        }
        val finalMessage = if (saved) {
            if (uri != null) "Видео сохранено в галерею: Movies/TwinAI"
            else "Видео сохранено: ${file!!.absolutePath}"
        } else {
            if (uri != null) runCatching { contentResolver.delete(uri, null, null) }
            if (file != null) runCatching { file.delete() }
            "Запись не сохранилась. Возможно, она была остановлена слишком быстро."
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java).notify(
            RESULT_NOTIFICATION_ID,
            buildNotification(finalMessage, ongoing = false, includeStop = false)
        )
        runCatching {
            startService(
                Intent(this, HubVoiceService::class.java)
                    .setAction(HubVoiceService.ACTION_SCREEN_RECORDING_RESUME)
            )
        }
        stopSelf()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "TwinAI — запись экрана", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun buildNotification(text: String, ongoing: Boolean = true, includeStop: Boolean = true): Notification {
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.presence_video_online)
            .setContentTitle("TwinAI — запись экрана")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
        if (includeStop) {
            val stop = PendingIntent.getService(
                this, 81, Intent(this, ScreenRecordingService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(android.R.drawable.ic_media_pause, "Остановить", stop)
        }
        return builder.build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        if (!stopping.get()) {
            stopping.set(true)
            runCatching { recorder?.stop() }
            runCatching { recorder?.release() }
            runCatching { outputDescriptor?.close() }
            outputDescriptor = null
            outputUri?.let { uri -> runCatching { contentResolver.delete(uri, null, null) } }
            outputUri = null
            output?.let { file -> runCatching { file.delete() } }
            runCatching { display?.release() }
            runCatching { projection?.stop() }
            runCatching {
                startService(
                    Intent(this, HubVoiceService::class.java)
                        .setAction(HubVoiceService.ACTION_SCREEN_RECORDING_RESUME)
                )
            }
        }
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.twinai.app.recording.START"
        const val ACTION_STOP = "com.twinai.app.recording.STOP"
        const val EXTRA_RESULT_CODE = "projection_result_code"
        const val EXTRA_RESULT_DATA = "projection_result_data"
        private const val CHANNEL_ID = "twinai_screen_recording"
        private const val NOTIFICATION_ID = 7320
        private const val RESULT_NOTIFICATION_ID = 7321
    }

    private object ActivityResult {
        const val RESULT_CANCELED = 0
        const val RESULT_OK = -1
    }
}
