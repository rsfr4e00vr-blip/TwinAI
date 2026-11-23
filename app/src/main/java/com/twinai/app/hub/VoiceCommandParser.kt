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

    /** Only parse standalone launches; compound requests belong to the agent. */
    fun appNameFromPhrase(phrase: String): String? {
        val trimmed = phrase.trim()
        val normalized = trimmed.lowercase().replace('ё', 'е')
        if (normalized in setOf("открой", "запусти", "включи")) return ""
        val prefix = prefixes.firstOrNull { normalized.startsWith(it) } ?: return null
        val requested = trimmed.drop(prefix.length)
            .replace(Regex("^(мне|пожалуйста)\\s+", RegexOption.IGNORE_CASE), "")
            .trim().trimEnd('.', ',', '!', '?')
        if (requested.isBlank()) return ""
        val target = requested.lowercase().replace('ё', 'е')
        if (Regex("\\s+(?:и|а потом|затем|после этого|и сразу|потом)\\s+").containsMatchIn(target)) return null
        if (Regex("\\b(отправь|напиши|нажми|найди|введи|прочитай|прокрути|удали|создай|сохрани|покажи|перейди|открой раздел)\\b").containsMatchIn(target)) return null
        if (target in setOf("музыку", "фонарик", "bluetooth", "блютуз", "wi-fi", "wifi", "вайфай",
            "интернет", "мобильный интернет", "точку доступа", "звук", "громкость", "экран",
            "яркость", "камеру", "скриншот", "режим полета", "авиарежим")) return null
        return when (target) {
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
