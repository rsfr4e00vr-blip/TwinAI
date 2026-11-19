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
        c.requestMethod = "POST"
        c.doOutput = true
        c.connectTimeout = 5000
        c.readTimeout = 180_000
        c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        if (c.responseCode !in 200..299) throw IOException("llama-server HTTP ${c.responseCode}")
        val sb = StringBuilder()
        c.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
            for (line in lines) {
                if (!line.startsWith("data:")) continue
                val data = line.removePrefix("data:").trim()
                if (data == "[DONE]") break
                val token = runCatching {
                    val delta = JSONObject(data).getJSONArray("choices").getJSONObject(0).optJSONObject("delta")
                    if (delta == null || delta.isNull("content")) "" else delta.getString("content")
                }.getOrDefault("")
                if (token.isNotEmpty()) { sb.append(token); onToken(token) }
            }
        }
        c.disconnect()
        return sb.toString()
    }
}

/** Used when no model server is reachable. It never pretends to be intelligent. */
object OfflineModel : TextModel {
    const val NOTICE = "Модель не подключена. Запустите llama-server с GGUF-моделью на этом телефоне (см. docs/RUN_MODEL.md) и проверьте адрес на вкладке Devices."
    override val label = "offline"
    override fun isReady() = false
    override fun complete(messages: List<ChatMessage>, onToken: (String) -> Unit): String = NOTICE
}
