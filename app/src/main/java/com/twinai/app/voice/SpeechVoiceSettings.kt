package com.twinai.app.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/** App-private preferences for the selected Android TTS voice. */
class SpeechVoicePrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    var voiceName: String
        get() = prefs.getString(KEY_VOICE, "") ?: ""
        set(value) { prefs.edit().putString(KEY_VOICE, value).apply() }

    var rate: Float
        get() = prefs.getFloat(KEY_RATE, 1f).coerceIn(RATE_MIN, RATE_MAX)
        set(value) { prefs.edit().putFloat(KEY_RATE, value.coerceIn(RATE_MIN, RATE_MAX)).apply() }

    var pitch: Float
        get() = prefs.getFloat(KEY_PITCH, 1f).coerceIn(PITCH_MIN, PITCH_MAX)
        set(value) { prefs.edit().putFloat(KEY_PITCH, value.coerceIn(PITCH_MIN, PITCH_MAX)).apply() }

    companion object {
        const val PREFS = "twinai_speech_voice"
        private const val KEY_VOICE = "voice_name"
        private const val KEY_RATE = "rate"
        private const val KEY_PITCH = "pitch"
        const val RATE_MIN = 0.6f
        const val RATE_MAX = 1.6f
        const val PITCH_MIN = 0.7f
        const val PITCH_MAX = 1.4f
    }
}

/** Applies the saved Russian voice when available; otherwise keeps Android's default Russian voice. */
object SpeechVoiceApplier {
    private val russian = Locale("ru", "RU")

    fun listVoices(tts: TextToSpeech): List<SpeechVoiceInfo> = runCatching {
        (tts.voices ?: emptySet()).map { voice ->
            SpeechVoiceInfo(
                name = voice.name,
                language = voice.locale?.language.orEmpty(),
                quality = voice.quality,
                requiresNetwork = voice.isNetworkConnectionRequired,
                installed = voice.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != true
            )
        }
    }.getOrDefault(emptyList())

    fun applyRussian(tts: TextToSpeech, prefs: SpeechVoicePrefs): String? {
        runCatching { tts.setLanguage(russian) }
        val selected = SpeechVoiceSelector.choose(listVoices(tts), "ru", prefs.voiceName)
        if (selected != null) {
            val voice = runCatching { tts.voices?.firstOrNull { it.name == selected.name } }.getOrNull()
            if (voice != null && runCatching { tts.setVoice(voice) }.getOrDefault(TextToSpeech.ERROR) == TextToSpeech.SUCCESS) {
                runCatching { tts.setSpeechRate(prefs.rate) }
                runCatching { tts.setPitch(prefs.pitch) }
                return selected.name
            }
        }
        runCatching { tts.setSpeechRate(prefs.rate) }
        runCatching { tts.setPitch(prefs.pitch) }
        return null
    }

    fun preview(tts: TextToSpeech, voiceName: String, rate: Float, pitch: Float): Boolean {
        val voice = runCatching { tts.voices?.firstOrNull { it.name == voiceName } }.getOrNull() ?: return false
        if (runCatching { tts.setVoice(voice) }.getOrDefault(TextToSpeech.ERROR) != TextToSpeech.SUCCESS) return false
        runCatching { tts.setSpeechRate(rate.coerceIn(SpeechVoicePrefs.RATE_MIN, SpeechVoicePrefs.RATE_MAX)) }
        runCatching { tts.setPitch(pitch.coerceIn(SpeechVoicePrefs.PITCH_MIN, SpeechVoicePrefs.PITCH_MAX)) }
        return runCatching {
            tts.speak("Привет! Я Твин. Так звучит мой голос.", TextToSpeech.QUEUE_FLUSH, null, "twinai-voice-preview") == TextToSpeech.SUCCESS
        }.getOrDefault(false)
    }
}
