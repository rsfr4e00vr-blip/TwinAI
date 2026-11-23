package com.twinai.app.hub

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceCommandParserTest {
    @Test
    fun ordinaryQuestionsUseLocalChatInsteadOfAgentMode() {
        assertEquals(false, VoiceCommandParser.isAgentTask("Привет, как дела?"))
        assertEquals(false, VoiceCommandParser.isAgentTask("Расскажи, что ты умеешь"))
        assertEquals(false, VoiceCommandParser.isAgentTask("Почему телефон быстро разряжается?"))
    }

    @Test
    fun greetingAndQuestionsOpenConversationWindow() {
        assertEquals(true, VoiceCommandParser.shouldStartConversation("Привет"))
        assertEquals(true, VoiceCommandParser.shouldStartConversation("Как дела?"))
        assertEquals(false, VoiceCommandParser.shouldStartConversation("Открой YouTube"))
    }

    @Test
    fun imperativePhoneCommandsUseAgentMode() {
        assertEquals(true, VoiceCommandParser.isAgentTask("Открой настройки Wi-Fi"))
        assertEquals(true, VoiceCommandParser.isAgentTask("Найди приложение Telegram"))
        assertEquals(true, VoiceCommandParser.isAgentTask("Проверь, что на экране"))
    }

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

    @Test
    fun multiStepLaunchCommandsAreNotMistakenForApplicationNames() {
        assertEquals(null, VoiceCommandParser.appNameFromPhrase("Открой Telegram и напиши брату привет"))
        assertEquals(null, VoiceCommandParser.appNameFromPhrase("Запусти Chrome, найди погоду и открой первый сайт"))
        assertTrue(VoiceCommandParser.isAgentTask("Открой Telegram и напиши брату привет"))
    }

    @Test
    fun deviceTogglesAreNotMistakenForAppLaunches() {
        assertEquals(null, VoiceCommandParser.appNameFromPhrase("Включи фонарик"))
        assertEquals(null, VoiceCommandParser.appNameFromPhrase("Включи музыку"))
        assertEquals(null, VoiceCommandParser.appNameFromPhrase("Включи Bluetooth"))
        assertTrue(VoiceCommandParser.isAgentTask("Включи фонарик"))
    }

}