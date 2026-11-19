package com.twinai.app.core.ai

import java.io.File

/** In-process llama.cpp inference. The model file remains on the Warehouse device. */
class NativeLlama(private val modelFile: File, private val contextSize: Int = 2048) : TextModel {
    override val label: String get() = "llama.cpp native · ${modelFile.name}"

    companion object {
        @Volatile private var libraryLoaded = false
        @Synchronized private fun ensureLibrary() {
            if (!libraryLoaded) {
                System.loadLibrary("twinai_native")
                libraryLoaded = true
            }
        }
    }

    private external fun loadModel(path: String, contextSize: Int): Boolean
    private external fun isLoaded(): Boolean
    private external fun generate(prompt: String, maxTokens: Int): String
    private external fun unload()

    @Synchronized override fun isReady(): Boolean = runCatching {
        ensureLibrary()
        if (isLoaded()) true else modelFile.isFile && modelFile.length() > 50_000_000L && loadModel(modelFile.absolutePath, contextSize)
    }.getOrDefault(false)

    @Synchronized override fun complete(messages: List<ChatMessage>, onToken: (String) -> Unit): String {
        check(isReady()) { "Локальная GGUF-модель не загружена" }
        val prompt = buildString {
            messages.forEach { message ->
                append("<|im_start|>").append(message.role).append('\n')
                append(message.content).append("<|im_end|>\n")
            }
            append("<|im_start|>assistant\n")
        }
        val answer = generate(prompt, 512)
        if (answer.isNotEmpty()) onToken(answer)
        return answer
    }

    fun close() { runCatching { ensureLibrary(); unload() } }
}
