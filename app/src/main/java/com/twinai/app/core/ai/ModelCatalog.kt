package com.twinai.app.core.ai

data class ModelProfile(
    val id: String, val displayName: String, val minSuggestedRamGb: Int,
    val notes: String, val fileName: String, val downloadUrl: String,
    val minimumDownloadBytes: Long, val approximateBytes: Long,
    val license: String, val licenseUrl: String,
)

object ModelCatalog {
    const val DEFAULT_ID = "qwen2.5-0.5b"
    val candidates = listOf(
        ModelProfile("qwen2.5-0.5b", "Qwen2.5 0.5B Instruct · Q4_K_M", 3,
            "Компактная модель для слабых телефонов; качество сложных рассуждений ограничено.",
            "qwen2.5-0.5b-instruct-q4_k_m.gguf",
            "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf",
            420_000_000L, 491_000_000L, "Apache-2.0", "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF"),
        ModelProfile("qwen2.5-coder-1.5b", "Qwen2.5-Coder 1.5B Instruct · Q4_K_M", 6,
            "Более сильная модель для программирования. На телефонах с малым объёмом RAM может не загрузиться.",
            "Qwen2.5-Coder-1.5B-Instruct-Q4_K_M.gguf",
            "https://huggingface.co/bartowski/Qwen2.5-Coder-1.5B-Instruct-GGUF/resolve/main/Qwen2.5-Coder-1.5B-Instruct-Q4_K_M.gguf",
            960_000_000L, 986_000_000L, "Apache-2.0", "https://huggingface.co/bartowski/Qwen2.5-Coder-1.5B-Instruct-GGUF")
    )
    fun find(id: String): ModelProfile? = candidates.firstOrNull { it.id == id }
    fun default(): ModelProfile = find(DEFAULT_ID) ?: candidates.first()
}
