package com.twinai.app.core.ai

/**
 * Только метаданные. Веса скачиваются отдельно после проверки лицензии и RAM.
 * Основной выбор для программирования на телефоне: Qwen2.5-Coder-1.5B (Apache 2.0).
 */
data class ModelProfile(
    val id: String,
    val displayName: String,
    val family: String,
    val minSuggestedRamGb: Int,
    val notes: String,
)

object ModelCatalog {
    val candidates = listOf(
        ModelProfile(
            "qwen2.5-coder-1.5b",
            "Qwen2.5-Coder-1.5B Instruct (GGUF Q4_K_M)",
            "Qwen",
            4,
            "Основная модель для кода. ~1 ГБ файл, ~2 ГБ RAM. Лицензия Apache 2.0 — бесплатно. bartowski/Qwen2.5-Coder-1.5B-Instruct-GGUF",
        ),
        ModelProfile(
            "qwen2.5-1.5b",
            "Qwen2.5-1.5B Instruct (GGUF Q4)",
            "Qwen",
            4,
            "Универсальный диалог, если кодер не нужен. Apache 2.0.",
        ),
        ModelProfile(
            "deepseek-coder-1.3b",
            "DeepSeek Coder 1.3B instruct (GGUF Q4)",
            "DeepSeek",
            4,
            "Запасной вариант для кода. Проверьте deepseek-license перед использованием.",
        ),
        ModelProfile(
            "qwen2.5-coder-0.5b",
            "Qwen2.5-Coder-0.5B (GGUF Q4)",
            "Qwen",
            3,
            "Очень слабые телефоны. Качество кода ниже.",
        ),
        ModelProfile(
            "phi-mini",
            "Phi mini / Phi-3.5 mini (GGUF Q4)",
            "Phi",
            4,
            "Компактная общая модель. Лицензия Microsoft — проверьте условия.",
        ),
    )
}
