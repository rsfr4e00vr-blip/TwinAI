package com.twinai.app.hub

/** Pure phrase parsing so voice app-launch commands can be tested without Android services. */
internal object VoiceCommandParser {
    private val prefixes = listOf(
        "открой приложение ", "открой ", "запусти приложение ",
        "запусти ", "включи приложение ", "включи "
    )

    // Broad spoken imperatives must be routed to the task executor, not plain chat.
    private val taskPrefixes = listOf(
        "сделай ", "найди ", "открой ", "запусти ", "нажми ", "перейди ",
        "прокрути ", "введи ", "прочитай ", "покажи ", "создай ", "удали ",
        "отправь ", "установи ", "измени ", "включи ", "выключи ", "скачай ",
        "загрузи ", "проверь ", "сохрани ", "выполни ", "поставь ", "найди на экране ",
        "позвони ", "набери ", "напиши ", "ответь ", "перешли ", "поделись ",
        "добавь ", "убери ", "очисти ", "перемести ", "скопируй ", "вставь ",
        "сфотографируй", "сделай фото", "сделай снимок", "сделай скриншот",
        "запиши ", "отключи ", "подключи ", "перезагрузи ", "разбуди ",
        "разблокируй ", "заблокируй ", "поставь будильник", "создай напоминание",
        "установи таймер", "отмени ", "останови ",
        // Explicit task-to-agent language: route work requests to the multi-step planner.
        "задача ", "поставь задачу ", "поручи ", "организуй ", "спланируй ",
        "подготовь ", "проанализируй ", "сравни ", "рассчитай ", "составь ",
        "изучи ", "собери информацию ", "поищи в интернете ", "найди в интернете ",
        "проверь в интернете "
    )
    private val modalTaskPrefixes = listOf(
        "можешь ", "можешь ли ", "сможешь ", "сможешь ли ", "пожалуйста, ",
        "пожалуйста ", "мне нужно ", "мне надо ", "надо ", "нужно ",
        "я хочу, чтобы ты ", "я хочу чтобы ты ", "хочу, чтобы ты ", "хочу чтобы ты ",
        "мне нужно, чтобы ты ", "мне нужно чтобы ты ", "мне надо, чтобы ты ", "мне надо чтобы ты ",
        "можешь ли ты ", "сможешь ли ты ",
        "пожалуйста, выполни ", "выполни задачу: ", "поставь задачу: "
    ).sortedByDescending { it.length }

    fun shouldStartConversation(phrase: String): Boolean {
        val normalized = phrase.trim().lowercase().replace('ё', 'е')
        if (normalized.isBlank()) return false
        if (listOf("включи запись экрана", "начни запись экрана", "запусти запись экрана",
                "записывай экран", "включай запись экрана", "включи запись", "включай запись",
                "начни запись", "запусти запись")
                .any { normalized.contains(it) }) return true
        if (isAgentTask(normalized)) return false
        return normalized in setOf(
            "привет", "здравствуй", "здравствуйте", "доброе утро", "добрый день",
            "добрый вечер", "как дела", "ты тут", "ты здесь", "поговорим",
            "давай поговорим", "начнем разговор", "начнём разговор"
        ) || normalized.endsWith("?")
    }

    fun isAgentTask(phrase: String): Boolean {
        val normalized = phrase.trim().lowercase().replace('ё', 'е')
            .replace(Regex("[,!?;:]+"), " ")
            .replace(Regex("\\s+"), " ")
        if (taskPrefixes.any { normalized.startsWith(it) }) return true
        if (normalized.contains("на телефоне ") || normalized.contains("в приложении ")) return true
        val unwrapped = modalTaskPrefixes.firstOrNull { normalized.startsWith(it) }
            ?.let { normalized.removePrefix(it).trim() } ?: return false
        val taskBody = unwrapped.removePrefix("задача:").trimStart()
        return taskPrefixes.any { unwrapped.startsWith(it) } ||
            taskPrefixes.any { taskBody.startsWith(it) } ||
            listOf("позвонить ", "набрать ", "написать ", "отправить ", "открыть ",
                "открыл ", "открыла ", "запустить ", "включить ", "выключить ", "поставить ", "создать ",
                "создал ", "создала ", "удалить ", "найти ", "нашел ", "нашла ",
                "сфотографировать ", "сделать скриншот", "подготовил ", "подготовила ",
                "проверил ", "проверила ", "составил ", "составила ", "сравнил ", "сравнила ",
                "проанализировал ", "проанализировала ", "перезагрузить ", "заблокировать ").any { unwrapped.startsWith(it) }
    }

    /** Only parse standalone app launches; compound requests and phone toggles go to AgentRunner. */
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
        if (Regex("\\b(отправь|напиши|нажми|найди|введи|прочитай|прокрути|удали|создай|сохрани|покажи|перейди|открой раздел|позвони|набери|ответь|перешли|сфотографируй|сделай скриншот)\\b").containsMatchIn(target)) return null
        if (target in setOf("музыку", "фонарик", "bluetooth", "блютуз", "wi-fi", "wifi", "вайфай",
            "интернет", "мобильный интернет", "точку доступа", "звук", "громкость", "экран",
            "яркость", "камеру", "скриншот", "режим полета", "авиарежим", "наушники",
            "настройки мобильной сети", "настройки сети", "настройки уведомлений",
            "настройки специальных возможностей", "настройки приложений",
            "настройки конфиденциальности", "настройки местоположения", "настройки батареи")) return null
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
