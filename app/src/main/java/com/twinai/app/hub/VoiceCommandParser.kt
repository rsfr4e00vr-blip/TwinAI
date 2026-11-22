package com.twinai.app.hub

/** Pure phrase parsing so voice app-launch commands can be tested without Android services. */
internal object VoiceCommandParser {
    private val prefixes = listOf(
        "открой приложение ", "открой ", "запусти приложение ",
        "запусти ", "включи приложение ", "включи "
    )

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
