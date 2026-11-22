package com.twinai.app.hub

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.twinai.app.voice.LocalRussianVoiceRuntime
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Owns the offline recognition pipeline and uses the Android-selected Russian TTS voice. */
class HubVoiceController(
    context: Context,
    private val onCommand: (String) -> String,
    private val onState: (String) -> Unit
) {
    private val app = context.applicationContext
    @Volatile private var fallbackTts: TextToSpeech? = null
    private val runtime = LocalRussianVoiceRuntime(
        app,
        onCommand = onCommand,
        onSpeak = { text -> speak(text) },
        onState = onState
    )

    init {
        fallbackTts = TextToSpeech(app) { status ->
            if (status == TextToSpeech.SUCCESS) {
                fallbackTts?.language = Locale("ru", "RU")
                onState("Системный русский голос Android готов")
            } else {
                onState("Системный синтез речи Android недоступен")
            }
        }
    }

    fun speak(text: String) {
        val tts = fallbackTts ?: return
        val clean = text.trim().take(2500)
        if (clean.isEmpty()) return
        val latch = CountDownLatch(1)
        val utteranceId = "twinai-system-${UUID.randomUUID()}"
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) { if (id == utteranceId) latch.countDown() }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) { if (id == utteranceId) latch.countDown() }
            override fun onError(id: String?, errorCode: Int) { if (id == utteranceId) latch.countDown() }
        })
        val result = tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (result == TextToSpeech.SUCCESS) runCatching { latch.await(30, TimeUnit.SECONDS) }
    }

    fun startContinuous() = runtime.start()
    fun stopContinuous() = runtime.stop()
    fun enrollOwner() = runtime.requestOwnerEnrollment()
    fun isContinuous() = runtime.isRunning()

    fun destroy() {
        runtime.stop()
        fallbackTts?.stop()
        fallbackTts?.shutdown()
        fallbackTts = null
    }

    fun launchApp(label: String): Boolean {
        val pm = app.packageManager
        val matches = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            PackageManager.MATCH_ALL
        )
        val target = matches.firstOrNull { it.loadLabel(pm).toString().equals(label, ignoreCase = true) }
            ?: matches.firstOrNull { it.loadLabel(pm).toString().contains(label, ignoreCase = true) }
        val launch = target?.activityInfo?.let { pm.getLaunchIntentForPackage(it.packageName) } ?: return false
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        app.startActivity(launch)
        return true
    }
}
