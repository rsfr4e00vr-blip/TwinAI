package com.twinai.app.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpeechVoiceSelectorTest {
    private val offline = SpeechVoiceInfo("ru-local", "ru", 400, false, true)
    private val female = SpeechVoiceInfo("Anna", "ru", 300, false, true)
    private val network = SpeechVoiceInfo("ru-network", "ru", 500, true, true)
    private val missing = SpeechVoiceInfo("Elena", "ru", 500, false, false)
    private val english = SpeechVoiceInfo("en-local", "en", 500, false, true)

    @Test fun prefersInstalledOfflineVoicesAndFiltersLanguage() {
        assertEquals(listOf("Anna", "ru-local", "ru-network"),
            SpeechVoiceSelector.candidates(listOf(offline, female, network, missing, english), "ru").map { it.name })
    }

    @Test fun savedVoiceWinsWhenAvailableAndFallsBackWhenMissing() {
        val all = listOf(offline, female, network)
        assertEquals("ru-local", SpeechVoiceSelector.choose(all, "ru", "ru-local")?.name)
        assertEquals("Anna", SpeechVoiceSelector.choose(all, "ru", "gone")?.name)
    }

    @Test fun noMatchingLanguageReturnsNull() {
        assertNull(SpeechVoiceSelector.choose(listOf(offline), "uk", null))
    }

    @Test fun identifiesCommonVoiceMarkersWithoutAssumingUnknown() {
        assertEquals(VoiceGender.FEMALE, SpeechVoiceSelector.guessGender("ru-RU-SMTf00"))
        assertEquals(VoiceGender.MALE, SpeechVoiceSelector.guessGender("ru-RU-SMTm00"))
        assertEquals(VoiceGender.UNKNOWN, SpeechVoiceSelector.guessGender("ru-x-voice"))
    }
}
