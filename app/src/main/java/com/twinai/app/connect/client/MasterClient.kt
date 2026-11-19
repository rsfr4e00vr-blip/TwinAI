package com.twinai.app.connect.client

import android.content.Context
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Client-side API. Holds only the endpoint and token (no model, no memory). */
class MasterClient(context: Context) {
    private val prefs = context.getSharedPreferences("twinai_client", Context.MODE_PRIVATE)
    var host: String
        get() = prefs.getString("host", "") ?: ""
        set(v) { prefs.edit().putString("host", v.trim()).apply() }
    var port: Int
        get() = prefs.getInt("port", 8765)
        set(v) { prefs.edit().putInt("port", v).apply() }
    private var token: String
        get() = prefs.getString("token", "") ?: ""
        set(v) { prefs.edit().putString("token", v).apply() }
    val paired: Boolean get() = token.isNotEmpty() && host.isNotEmpty()
    fun unpair() { token = "" }

    private fun open(path: String, method: String, timeoutMs: Int): HttpURLConnection {
        val c = URL("http://$host:$port$path").openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 4000
        c.readTimeout = timeoutMs
        if (token.isNotEmpty()) c.setRequestProperty("Authorization", "Bearer $token")
        c.setRequestProperty("Content-Type", "application/json")
        return c
    }

    private fun call(path: String, method: String, body: JSONObject? = null, timeoutMs: Int = 15_000): JSONObject {
        // Retry idempotent GET requests once after a short network interruption. Never retry POST:
        // repeating a chat/task request could execute the same operation twice.
        val attempts = if (method == "GET") 2 else 1
        var last: Exception? = null
        repeat(attempts) { attempt ->
            try {
                val c = open(path, method, timeoutMs)
                try {
                    if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toString().toByteArray()) } }
                    val code = c.responseCode
                    val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
                    if (code !in 200..299) throw IOException("HTTP $code ${text.take(100)}")
                    return JSONObject(text)
                } finally { c.disconnect() }
            } catch (e: Exception) {
                last = e
                if (attempt + 1 < attempts) Thread.sleep(500)
            }
        }
        throw IOException("Склад временно недоступен: ${last?.message ?: "нет ответа"}", last)
    }

    fun pair(code: String, deviceName: String) {
        token = ""
        val r = call("/v1/pairing/request", "POST", JSONObject().put("code", code).put("device", deviceName))
        token = r.getString("token")
    }

    fun status(): JSONObject = call("/v1/status", "GET")

    fun projects(): List<String> {
        val a = call("/v1/projects", "GET").getJSONArray("files")
        return (0 until a.length()).map { a.getString(it) }
    }

    fun diagnostics(): JSONObject = call("/v1/device/diagnostics", "GET")
    fun teachSkill(name: String, instructions: String, tags: String = ""): String =
        call("/v1/skills", "POST", JSONObject().put("name", name).put("instructions", instructions).put("tags", tags)).optString("id")
    fun history(limit: Int = 100): List<JSONObject> {
        val a = call("/v1/history", "GET").getJSONArray("messages")
        val start = (a.length() - limit).coerceAtLeast(0)
        return (start until a.length()).map { a.getJSONObject(it) }
    }

    fun chat(message: String, onToken: (String) -> Unit): String {
        val c = open("/v1/chat/stream", "POST", 180_000)
        c.doOutput = true
        c.outputStream.use { it.write(JSONObject().put("message", message).toString().toByteArray()) }
        if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
        val sb = StringBuilder()
        c.inputStream.bufferedReader().useLines { lines ->
            for (line in lines) {
                if (!line.startsWith("data:")) continue
                val o = runCatching { JSONObject(line.removePrefix("data:").trim()) }.getOrNull() ?: continue
                if (o.has("error")) throw IOException(o.getString("error"))
                if (o.optBoolean("done")) break
                val t = o.optString("t")
                if (t.isNotEmpty()) { sb.append(t); onToken(t) }
            }
        }
        c.disconnect()
        return sb.toString()
    }

    fun task(prompt: String): String {
        val r = call("/v1/tasks", "POST", JSONObject().put("prompt", prompt), timeoutMs = 600_000)
        val err = r.optString("error")
        return if (r.optString("status") == "SUCCEEDED") r.optString("summary") else "Задача не выполнена: $err"
    }
}
