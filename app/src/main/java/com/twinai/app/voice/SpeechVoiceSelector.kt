package com.twinai.app.voice

/** A snapshot of an Android TTS voice, safe to use in UI and unit tests. */
data class SpeechVoiceInfo(
    val name: String,
    val language: String,
    val quality: Int,
    val requiresNetwork: Boolean,
    val installed: Boolean
)

enum class VoiceGender { FEMALE, MALE, UNKNOWN }

/** Deterministic voice ordering: installed offline voices first, then network voices. */
object SpeechVoiceSelector {
    fun guessGender(name: String): VoiceGender {
        val value = name.lowercase()
        if (listOf("female", "smtf", "irina", "anna", "elena", "maria", "olga").any(value::contains)) {
            return VoiceGender.FEMALE
        }
        if (listOf("male", "smtm", "alexander", "aleksandr", "dmitry", "sergey").any(value::contains)) {
            return VoiceGender.MALE
        }
        return VoiceGender.UNKNOWN
    }

    fun candidates(
        all: List<SpeechVoiceInfo>,
        language: String,
        preferFemale: Boolean = true
    ): List<SpeechVoiceInfo> = all.asSequence()
        .filter { it.language.equals(language, ignoreCase = true) && it.installed }
        .sortedWith(
            compareBy<SpeechVoiceInfo> { it.requiresNetwork }
                .thenByDescending { if (preferFemale && guessGender(it.name) == VoiceGender.FEMALE) 1 else 0 }
                .thenByDescending { it.quality }
                .thenBy { it.name.lowercase() }
        )
        .toList()

    fun choose(
        all: List<SpeechVoiceInfo>,
        language: String,
        savedName: String?,
        preferFemale: Boolean = true
    ): SpeechVoiceInfo? {
        val list = candidates(all, language, preferFemale)
        return list.firstOrNull { !savedName.isNullOrBlank() && it.name == savedName }
            ?: list.firstOrNull()
    }
}
