package com.twinai.app.hub

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.tts.TextToSpeech
import com.twinai.app.voice.LocalRussianVoiceRuntime
import com.twinai.app.voice.PiperVoiceEngine
import com.twinai.app.voice.SherpaModelInstaller
import java.util.Locale

/** Owns the offline voice pipeline. Android SpeechRecognizer is not used for wake-word input. */
class HubVoiceController(
    context: Context,
    private val onCommand: (String) -> String,
    private val onState: (String) -> Unit
) {
    private val app = context.applicationContext
    private val installer = SherpaModelInstaller(app)
    private val piper = PiperVoiceEngine(app)
    private var fallbackTts: TextToSpeech? = null
    private val runtime = LocalRussianVoiceRuntime(
        app,
        onCommand = onCommand,
        onSpeak = { text -> speak(text) },
        onState = onState
    )

    init {
        fallbackTts = TextToSpeech(app) { status ->
            if (status == TextToSpeech.SUCCESS) fallbackTts?.language = Locale("ru", "RU")
        }
    }

    fun speak(text: String) {
        if (installer.isReady()) {
            runCatching { piper.speak(text) }.onFailure {
                onState("Irina ONNX временно недоступна: ${it.message ?: "ошибка синтеза"}. Использую системный голос.")
                fallbackTts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "twinai-fallback")
            }
        } else fallbackTts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "twinai-fallback")
    }

    fun startContinuous() = runtime.start()
    fun stopContinuous() = runtime.stop()
    fun enrollOwner() = runtime.requestOwnerEnrollment()
    fun isContinuous() = true

    fun destroy() {
        runtime.stop()
        piper.close()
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