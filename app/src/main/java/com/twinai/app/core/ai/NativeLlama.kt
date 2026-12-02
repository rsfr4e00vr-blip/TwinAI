package com.twinai.app.core.ai

import java.io.File
import java.util.function.Consumer

/** Single active llama.cpp model. All JNI operations are serialized across instances. */
class NativeLlama(private val modelFile: File, private val contextSize: Int = 2048) : TextModel {
    override val label: String get() = "llama.cpp native · ${modelFile.name}"

    companion object {
        @Volatile private var libraryLoaded = false
        @Volatile private var loadedModelPath: String? = null
        private val runtimeLock = Any()

        @Synchronized private fun ensureLibrary() {
            if (!libraryLoaded) {
                System.loadLibrary("twinai_native")
                libraryLoaded = true
            }
        }
    }

    private external fun loadModel(path: String, contextSize: Int): Boolean
    private external fun isLoaded(): Boolean
    private external fun generate(prompt: String, maxTokens: Int, onChunk: Consumer<String>): String
    private external fun unload()

    override fun isReady(): Boolean = synchronized(runtimeLock) {
        runCatching {
            ensureLibrary()
            val path = modelFile.absolutePath
            if (isLoaded() && loadedModelPath == path) return@synchronized true
            if (!modelFile.isFile || modelFile.length() < 50_000_000L) return@synchronized false
            loadedModelPath = null
            loadModel(path, contextSize).also { if (it) loadedModelPath = path }
        }.getOrDefault(false)
    }

    override fun complete(messages: List<ChatMessage>, onToken: (String) -> Unit): String =
        synchronized(runtimeLock) {
            check(isReady()) { "Локальная GGUF-модель не загружена: ${modelFile.name}" }
            val prompt = buildString {
                messages.forEach {
                    append("<|im_start|>").append(it.role).append('\n')
                        .append(it.content).append("<|im_end|>\n")
                }
                append("<|im_start|>assistant\n")
            }
            val generated = generate(prompt, 512, Consumer { chunk -> if (chunk.isNotEmpty()) onToken(chunk) })
            NativeGenerationValidator.requireComplete(generated)
        }

    fun close() = synchronized(runtimeLock) {
        runCatching {
            ensureLibrary()
            if (loadedModelPath == modelFile.absolutePath && isLoaded()) {
                unload()
                loadedModelPath = null
            }
        }
    }
}


/** Reject JNI diagnostic sentinels and empty output instead of treating them as model replies. */
internal object NativeGenerationValidator {
    fun requireComplete(output: String): String {
        if (output.startsWith("[TwinAI:") && output.endsWith("]")) {
            val detail = output.removePrefix("[TwinAI:").removeSuffix("]").trim()
            throw IllegalStateException(detail.ifBlank { "llama.cpp generation failed." })
        }
        if (output.isBlank()) throw IllegalStateException("llama.cpp returned an empty response.")
        return output
    }
}
