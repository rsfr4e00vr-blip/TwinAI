package com.twinai.app.hub

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

class HubVoiceController(context: Context, private val onResult: (String) -> Unit, private val onState: (String) -> Unit) {
    private val app = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    @Volatile private var continuous = false
    @Volatile private var speaking = false

    init {
        tts = TextToSpeech(app) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts ?: return@TextToSpeech
                engine.language = Locale("ru", "RU")
                // Prefer a Russian voice with a feminine-sounding system voice name when available.
                val russianVoices = engine.voices?.filter { it.locale.language == "ru" }.orEmpty()
                val female = russianVoices.firstOrNull {
                    val n = it.name.lowercase()
                    listOf("female", "woman", "irina", "alena", "milena", "svetlana").any(n::contains)
                }
                if (female != null) engine.voice = female
                onState(if (female != null) "Женский русский голос выбран" else "Русский голос готов; доступные голоса зависят от движка Android")
            }
        }
    }

    fun speak(text: String) {
        val engine = tts ?: return
        speaking = true
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "twinai-hub")
    }

    fun startContinuous() {
        continuous = true
        onState("Постоянный диалог включён. Скажи команду — я отвечу и продолжу слушать.")
        listen()
    }

    fun stopContinuous() {
        continuous = false
        handler.removeCallbacksAndMessages(null)
        recognizer?.cancel()
        onState("Голосовой диалог остановлен")
    }

    fun isContinuous() = continuous

    fun listen() {
        if (!continuous) return
        if (!SpeechRecognizer.isRecognitionAvailable(app)) {
            onState("На устройстве нет сервиса распознавания речи")
            continuous = false
            return
        }
        if (speaking) return
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(app).also { r ->
            r.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { onState("Слушаю тебя…") }
                override fun onBeginningOfSpeech() { onState("Слышу голос…") }
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() { onState("Думаю над ответом…") }
                override fun onError(error: Int) {
                    onState("Не расслышала (код $error). Попробую снова.")
                    if (continuous) handler.postDelayed({ listen() }, 900)
                }
                override fun onResults(results: Bundle?) {
                    val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    if (phrase.isBlank()) {
                        if (continuous) handler.postDelayed({ listen() }, 500)
                    } else onResult(phrase)
                }
                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            r.startListening(intent)
        }
    }

    init {
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) { speaking = true }
            override fun onDone(utteranceId: String?) {
                speaking = false
                if (continuous) handler.postDelayed({ listen() }, 350)
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                speaking = false
                if (continuous) handler.postDelayed({ listen() }, 700)
            }
        })
    }

    fun destroy() {
        continuous = false
        handler.removeCallbacksAndMessages(null)
        recognizer?.destroy(); recognizer = null
        tts?.shutdown(); tts = null
    }

    fun launchApp(label: String): Boolean {
        val pm = app.packageManager
        val matches = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL)
        val target = matches.firstOrNull { it.loadLabel(pm).toString().equals(label, ignoreCase = true) }
            ?: matches.firstOrNull { it.loadLabel(pm).toString().contains(label, ignoreCase = true) }
        val launch = target?.activityInfo?.let { pm.getLaunchIntentForPackage(it.packageName) } ?: return false
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        app.startActivity(launch)
        return true
    }
}
