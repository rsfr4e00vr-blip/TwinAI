package com.twinai.app.hub

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceCommandParserTest {
    @Test
    fun parsesCapitalizedYouTubeCommand() {
        assertEquals("YouTube", VoiceCommandParser.appNameFromPhrase("Открой YouTube"))
    }

    @Test
    fun parsesApplicationPrefixAndRussianAliases() {
        assertEquals("Telegram", VoiceCommandParser.appNameFromPhrase("Открой приложение Телеграм"))
        assertEquals("WhatsApp", VoiceCommandParser.appNameFromPhrase("Запусти Ватсап"))
    }

    @Test
    fun preservesUnknownApplicationName() {
        assertEquals("Моё приложение", VoiceCommandParser.appNameFromPhrase("Включи Моё приложение"))
    }

    @Test
    fun returnsNullForNonLaunchCommands() {
        assertEquals(null, VoiceCommandParser.appNameFromPhrase("Прочитай экран"))
    }

    @Test
    fun returnsEmptyNameWhenLaunchCommandHasNoApplication() {
        assertEquals("", VoiceCommandParser.appNameFromPhrase("Открой"))
    }
}
