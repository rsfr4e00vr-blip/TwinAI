package com.twinai.app.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    fun broaderPhoneActionsUseAgentInsteadOfBeingTreatedAsChat() {
        listOf(
            "Позвони маме", "Набери +380...", "Напиши сообщение брату",
            "Ответь на сообщение", "Перешли этот файл", "Сфотографируй",
            "Сделай скриншот", "Отключи Bluetooth", "Подключи наушники",
            "Перезагрузи телефон", "Заблокируй телефон", "Поставь будильник на семь"
        ).forEach { phrase ->
            assertTrue("Expected an agent task for: $phrase", VoiceCommandParser.isAgentTask(phrase))
        }
    }

    @Test
    fun modalActionRequestsUseAgentInsteadOfPlainChat() {
        listOf(
            "Можешь позвонить маме", "Сможешь открыть Telegram",
            "Мне нужно поставить будильник", "Пожалуйста, отправь сообщение"
        ).forEach { phrase ->
            assertTrue("Expected an agent task for: $phrase", VoiceCommandParser.isAgentTask(phrase))
        }
    }

    @Test
    fun informationalQuestionsRemainPlainChat() {
        listOf("Почему телефон быстро разряжается?", "Расскажи, что ты умеешь", "Сколько времени сейчас?")
            .forEach { phrase -> assertFalse("Expected ordinary chat for: $phrase", VoiceCommandParser.isAgentTask(phrase)) }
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
    fun compoundAppLaunchRequestsGoToAgent() {
        assertEquals(null, VoiceCommandParser.appNameFromPhrase("Открой Telegram и напиши брату привет"))
        assertEquals(null, VoiceCommandParser.appNameFromPhrase("Запусти Chrome, найди погоду и открой первый сайт"))
        assertTrue(VoiceCommandParser.isAgentTask("Открой Telegram и напиши брату привет"))
    }

    @Test
    fun deviceTogglesAreNotMisreadAsAppNames() {
        assertEquals(null, VoiceCommandParser.appNameFromPhrase("Включи фонарик"))
        assertEquals(null, VoiceCommandParser.appNameFromPhrase("Включи музыку"))
        assertEquals(null, VoiceCommandParser.appNameFromPhrase("Включи Bluetooth"))
        assertTrue(VoiceCommandParser.isAgentTask("Включи фонарик"))
    }

    @Test
    fun systemSettingsSubpagesAreNotTreatedAsAppNames() {
        assertEquals(null, VoiceCommandParser.appNameFromPhrase("Открой настройки мобильной сети"))
        assertEquals(null, VoiceCommandParser.appNameFromPhrase("Открой настройки уведомлений"))
        assertTrue(VoiceCommandParser.isAgentTask("Открой настройки мобильной сети"))
    }
    @Test
    fun naturalLanguageTaskRequestsAreRoutedToMultiStepAgent() {
        listOf(
            "Задача: найди в интернете цены на SSD",
            "Поставь задачу: сравни два телефона",
            "Поручи подготовить план поездки",
            "Спланируй мой рабочий день",
            "Проанализируй этот документ",
            "Сравни эти варианты",
            "Рассчитай бюджет на месяц",
            "Составь список покупок",
            "Изучи вопрос и собери информацию",
            "Поищи в интернете свежие новости",
            "Хочу, чтобы ты открыл Telegram и нашёл сообщение",
            "Мне нужно, чтобы ты создал заметку",
            "Я хочу, чтобы ты подготовила план",
            "Мне надо, чтобы ты проверила настройки"
        ).forEach { phrase ->
            assertTrue("Expected agent task for: $phrase", VoiceCommandParser.isAgentTask(phrase))
        }
    }

}
