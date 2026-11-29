package com.twinai.app.hub

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.twinai.app.voice.LocalRussianVoiceRuntime
import com.twinai.app.voice.SpeechVoiceApplier
import com.twinai.app.voice.SpeechVoicePrefs
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Owns offline recognition and uses the Russian voice selected in Android system settings. */
class HubVoiceController(
    context: Context,
    private val onCommand: (String) -> String,
    private val onState: (String) -> Unit
) {
    private val app = context.applicationContext
    @Volatile private var fallbackTts: TextToSpeech? = null
    private val ttsReady = CountDownLatch(1)
    @Volatile private var ttsLanguageReady = false
    private val speechVoicePrefs = SpeechVoicePrefs(app)
    private val runtime = LocalRussianVoiceRuntime(
        app,
        onCommand = onCommand,
        onSpeak = { text -> speak(text) },
        onState = onState
    )

    init {
        fallbackTts = TextToSpeech(app) { status ->
            val engine = fallbackTts
            ttsLanguageReady = status == TextToSpeech.SUCCESS && runCatching {
                engine?.setLanguage(Locale("ru", "RU"))?.let { it >= TextToSpeech.LANG_AVAILABLE } == true
            }.getOrDefault(false)
            if (ttsLanguageReady) {
                onState("Системный русский голос Android готов")
            } else {
                onState("Русский голос Android недоступен. Проверь движок синтеза речи и установку русского языка.")
            }
            ttsReady.countDown()
        }
    }

    /** Wait for TTS initialization and playback so the microphone cannot capture its own reply. */
    fun speak(text: String) {
        val clean = text.trim().take(2500)
        if (clean.isEmpty()) return
        if (!runCatching { ttsReady.await(10, TimeUnit.SECONDS) }.getOrDefault(false)) {
            onState("Системный синтез речи не успел запуститься. Ответ не был озвучен.")
            return
        }
        val tts = fallbackTts
        if (tts == null || !ttsLanguageReady) {
            onState("Озвучивание недоступно: проверь русский голос в настройках Android.")
            return
        }

        // Read preferences for every utterance so changes in Hub take effect without restarting the service.
        SpeechVoiceApplier.applyRussian(tts, speechVoicePrefs)
        val latch = CountDownLatch(1)
        val failed = AtomicBoolean(false)
        val utteranceId = "twinai-system-${UUID.randomUUID()}"
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) { if (id == utteranceId) latch.countDown() }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) {
                if (id == utteranceId) {
                    failed.set(true)
                    latch.countDown()
                }
            }
            override fun onError(id: String?, errorCode: Int) {
                if (id == utteranceId) {
                    failed.set(true)
                    latch.countDown()
                }
            }
        })
        val result = tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (result != TextToSpeech.SUCCESS) {
            onState("Android отклонил запрос на озвучивание ответа.")
            return
        }
        val completed = runCatching { latch.await(30, TimeUnit.SECONDS) }.getOrDefault(false)
        if (!completed) {
            runCatching { tts.stop() }
            onState("Озвучивание прервано по тайм-ауту.")
        } else if (failed.get()) {
            onState("Системный движок Android не смог озвучить ответ.")
        }
    }

    fun startContinuous() = runtime.start()
    fun stopContinuous() = runtime.stop()
    fun stopContinuousAndWait() = runtime.stopAndWait()
    fun enrollOwner() = runtime.requestOwnerEnrollment()
    fun isContinuous() = runtime.isRunning()

    fun destroy() {
        runtime.destroy()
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
        val candidates = matches.mapNotNull { info ->
            val actualLabel = info.loadLabel(pm)?.toString()?.trim().orEmpty()
            val packageName = info.activityInfo?.packageName.orEmpty()
            if (actualLabel.isBlank() || packageName.isBlank()) null
            else AppNameMatcher.Candidate(actualLabel, packageName)
        }.distinctBy { it.packageName }
        val match = AppNameMatcher.find(label, candidates) ?: return false
        val launch = pm.getLaunchIntentForPackage(match.packageName) ?: return false
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        app.startActivity(launch)
        return true
    }
}
