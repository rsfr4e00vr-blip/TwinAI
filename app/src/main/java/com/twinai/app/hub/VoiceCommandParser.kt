package com.twinai.app.hub

/** Pure phrase parsing so voice app-launch commands can be tested without Android services. */
internal object VoiceCommandParser {
    private val prefixes = listOf(
        "открой приложение ", "открой ", "запусти приложение ",
        "запусти ", "включи приложение ", "включи "
    )

    private val taskPrefixes = listOf(
        "сделай ", "найди ", "открой ", "запусти ", "нажми ", "перейди ",
        "прокрути ", "введи ", "прочитай ", "покажи ", "создай ", "удали ",
        "отправь ", "установи ", "измени ", "включи ", "выключи ", "скачай ",
        "загрузи ", "проверь ", "сохрани ", "выполни ", "поставь ", "найди на экране "
    )

    fun shouldStartConversation(phrase: String): Boolean {
        val normalized = phrase.trim().lowercase().replace('ё', 'е')
        if (normalized.isBlank() || isAgentTask(normalized)) return false
        return normalized in setOf(
            "привет", "здравствуй", "здравствуйте", "доброе утро", "добрый день",
            "добрый вечер", "как дела", "ты тут", "ты здесь", "поговорим",
            "давай поговорим", "начнем разговор", "начнём разговор"
        ) || normalized.endsWith("?")
    }

    fun isAgentTask(phrase: String): Boolean {
        val normalized = phrase.trim().lowercase().replace('ё', 'е')
        return taskPrefixes.any { normalized.startsWith(it) } ||
            normalized.contains("на телефоне ") ||
            normalized.contains("в приложении ")
    }

    fun appNameFromPhrase(phrase: String): String? {
        val trimmed = phrase.trim()
        val normalized = trimmed.lowercase()
        if (normalized in setOf("открой", "запусти", "включи")) return ""
        val prefix = prefixes.firstOrNull { normalized.startsWith(it) } ?: return null
        val requested = trimmed.drop(prefix.length)
            .replace(Regex("^(мне|пожалуйста)\\s+", RegexOption.IGNORE_CASE), "")
            .trim().trimEnd('.', ',', '!', '?')
        if (requested.isBlank()) return ""
        return when (requested.lowercase().replace('ё', 'е')) {
            "ютуб", "ютьюб", "youtube" -> "YouTube"
            "телеграм", "телеграмм" -> "Telegram"
            "хром" -> "Chrome"
            "вотсап", "ватсап" -> "WhatsApp"
            "инстаграм" -> "Instagram"
            "тикток" -> "TikTok"
            else -> requested
        }
    }
}
