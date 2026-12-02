package com.twinai.app.core.ai

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class ChatMessage(val role: String, val content: String)

/** Text generation backend. Real inference is done by llama.cpp's llama-server; TwinAI does not fake answers. */
interface TextModel {
    val label: String
    fun isReady(): Boolean
    fun complete(messages: List<ChatMessage>, onToken: (String) -> Unit = {}): String
}

/**
 * Talks to a llama.cpp `llama-server` (OpenAI-compatible API), e.g. started in Termux on the Master phone:
 *   llama-server -m model.gguf --host 127.0.0.1 --port 8080 -c 4096
 */
class LlamaServerModel(private val baseUrl: String) : TextModel {
    override val label: String get() = "llama.cpp @ $baseUrl"

    override fun isReady(): Boolean = runCatching {
        val c = URL("$baseUrl/health").openConnection() as HttpURLConnection
        c.connectTimeout = 1500
        c.readTimeout = 1500
        val ok = c.responseCode in 200..299
        c.disconnect()
        ok
    }.getOrDefault(false)

    override fun complete(messages: List<ChatMessage>, onToken: (String) -> Unit): String {
        val arr = JSONArray()
        messages.forEach { arr.put(JSONObject().put("role", it.role).put("content", it.content)) }
        val body = JSONObject().put("model", "local").put("stream", true).put("temperature", 0.4).put("messages", arr)
        val c = URL("$baseUrl/v1/chat/completions").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 5000
            c.readTimeout = 180_000
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            if (code !in 200..299) {
                val detail = c.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                throw IOException("llama-server HTTP " + code + ": " + detail.take(240))
            }
            return c.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                LlamaSseResponse.read(lines, onToken)
            }
        } finally {
            c.disconnect()
        }
    }
}

/** Strict reader for OpenAI-compatible llama-server SSE responses. */
internal object LlamaSseResponse {
    fun read(lines: Sequence<String>, onToken: (String) -> Unit): String {
        val output = StringBuilder()
        var receivedDone = false
        for (line in lines) {
            if (!line.startsWith("data:")) continue
            val data = line.removePrefix("data:").trim()
            if (data.isEmpty()) continue
            if (data == "[DONE]") {
                receivedDone = true
                break
            }
            val event = try {
                JSONObject(data)
            } catch (error: Exception) {
                throw IOException("Некорректное событие от llama-server.", error)
            }
            val serverError = event.opt("error")
            if (serverError != null && serverError != JSONObject.NULL) {
                val message = if (serverError is JSONObject) {
                    serverError.optString("message").ifBlank { serverError.toString() }
                } else serverError.toString()
                throw IOException("llama-server: " + message)
            }
            val choices = event.optJSONArray("choices") ?: continue
            if (choices.length() == 0) continue
            val delta = choices.optJSONObject(0)?.optJSONObject("delta") ?: continue
            val token = delta.opt("content") as? String ?: ""
            if (token.isNotEmpty()) {
                output.append(token)
                onToken(token)
            }
        }
        if (!receivedDone) throw IOException("llama-server stream ended before [DONE].")
        val answer = output.toString()
        if (answer.isBlank()) throw IOException("llama-server returned an empty response.")
        return answer
    }
}

/** Used when no model server is reachable. It never pretends to be intelligent. */
object OfflineModel : TextModel {
    const val NOTICE = "Модель не подключена. Запустите llama-server с GGUF-моделью на этом телефоне (см. docs/RUN_MODEL.md) и проверьте адрес на вкладке Devices."
    override val label = "offline"
    override fun isReady() = false
    override fun complete(messages: List<ChatMessage>, onToken: (String) -> Unit): String = NOTICE
}
