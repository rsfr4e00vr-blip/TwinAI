package com.twinai.app.connect.client

import android.content.Context
import org.json.JSONObject
import org.json.JSONArray
import com.twinai.app.core.ai.ChatMessage
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Client-side API. Holds only the endpoint and token (no model, no memory). */
class MasterClient(context: Context) {
    private val prefs = context.getSharedPreferences("twinai_client", Context.MODE_PRIVATE)
    /** Stable per-install namespace for documents synced from this Client to the Warehouse. */
    private val syncDeviceId: String by lazy {
        val existing = prefs.getString("sync_device_id", null)?.takeIf { it.isNotBlank() }
        existing ?: java.util.UUID.randomUUID().toString().replace("-", "").take(16).also {
            prefs.edit().putString("sync_device_id", it).apply()
        }
    }
    var host: String
        get() = prefs.getString("host", "") ?: ""
        set(v) {
            val next = v.trim()
            if (next != host) prefs.edit().putString("host", next).remove("token").apply()
        }
    var port: Int
        get() = prefs.getInt("port", 8765)
        set(v) {
            require(v in 1..65535) { "Некорректный порт Склада." }
            if (v != port) prefs.edit().putInt("port", v).remove("token").apply()
        }
    private var token: String
        get() = prefs.getString("token", "") ?: ""
        set(v) { prefs.edit().putString("token", v).apply() }
    val paired: Boolean get() = token.isNotBlank() && host.isNotBlank()
    fun unpair() { token = "" }

    private fun authError(): IOException =
        IOException("HTTP 401 Unauthorized: привязка больше не действительна. Создай новый код на Складе и привяжи Мастер заново.")

    /** Accepts LAN IP, VPN IP, DNS name, or a full http(s) endpoint. */
    val endpoint: String
        get() {
            val raw = host.trim().trimEnd('/')
            if (raw.startsWith("https://", true) || raw.startsWith("http://", true)) return raw
            return "http://$raw:$port"
        }

    private fun open(path: String, method: String, timeoutMs: Int): HttpURLConnection {
        val base = endpoint
        require(base.startsWith("https://", true) || base.startsWith("http://", true)) {
            "Адрес должен начинаться с https:// или http:// либо быть IP/доменом."
        }
        val c = URL("$base$path").openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 4000
        c.readTimeout = timeoutMs
        if (token.isNotEmpty()) c.setRequestProperty("Authorization", "Bearer $token")
        c.setRequestProperty("Content-Type", "application/json")
        return c
    }

    private fun call(
        path: String,
        method: String,
        body: JSONObject? = null,
        timeoutMs: Int = 15_000,
        retryIdempotent: Boolean = false,
    ): JSONObject {
        // Retry GET plus explicitly idempotent sync writes. Chat/task POSTs are never retried:
        // repeating those requests could execute the same operation twice.
        val attempts = if (method == "GET" || retryIdempotent) 2 else 1
        var last: Exception? = null
        repeat(attempts) { attempt ->
            try {
                val c = open(path, method, timeoutMs)
                try {
                    if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toString().toByteArray()) } }
                    val code = c.responseCode
                    val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
                    if (code == 401) {
                        token = ""
                        throw authError()
                    }
                    if (code !in 200..299) throw IOException("HTTP $code ${text.take(160)}")
                    return JSONObject(text)
                } finally { c.disconnect() }
            } catch (e: Exception) {
                if (e.message?.contains("HTTP 401 Unauthorized") == true) throw e
                last = e
                if (attempt + 1 < attempts) Thread.sleep(500)
            }
        }
        throw IOException("Склад временно недоступен: ${last?.message ?: "нет ответа"}", last)
    }

    @Synchronized
    fun pair(code: String, deviceName: String) {
        require(host.isNotBlank()) { "Укажи IP, VPN-адрес или HTTPS-адрес Склада." }
        require(code.matches(Regex("\\d{6}"))) { "Код привязки должен содержать ровно 6 цифр." }
        token = ""
        val r = call("/v1/pairing/request", "POST", JSONObject().put("code", code).put("device", deviceName))
        val received = r.optString("token")
        require(received.length >= 32) { "Склад вернул некорректный токен привязки." }
        token = received
    }

    fun status(): JSONObject {
        check(paired) { "Устройство ещё не привязано. Сначала введи шестизначный код со Склада." }
        return call("/v1/status", "GET")
    }

    fun projects(): List<String> {
        val a = call("/v1/projects", "GET").getJSONArray("files")
        return (0 until a.length()).map { a.getString(it) }
    }

    fun diagnostics(): JSONObject = call("/v1/device/diagnostics", "GET")
    data class LearnedSyncResult(
        val notes: Int, val knowledgeFiles: Int, val skills: Int, val profileFacts: Int, val warnings: List<String>
    ) {
        fun summary(): String = buildString {
            append("Синхронизация завершена: заметок $notes, документов $knowledgeFiles, навыков $skills, фактов профиля $profileFacts.")
            if (warnings.isNotEmpty()) append("\nПропущено/ошибки: ${warnings.take(8).joinToString("; ")}")
        }
    }

    /**
     * Pushes locally learned material to the paired Warehouse. Uses the configured endpoint, so it
     * works over Wi-Fi, hotspot, Bluetooth PAN, VPN, mobile data or the HTTPS relay. Re-running is safe.
     * It only adds/updates learned data; it never clears Warehouse content.
     */
    fun syncLearnedDataToWarehouse(core: com.twinai.app.core.TwinCore): LearnedSyncResult {
        check(paired) { "Сначала привяжи телефон к Склада и проверь соединение." }
        val warnings = mutableListOf<String>()
        var notes = 0
        var docs = 0
        var skillsCount = 0
        var facts = 0
        core.memory.list(500).forEach { note ->
            runCatching {
                call("/v1/memory", "POST", JSONObject().put("id", note.id).put("createdAt", note.createdAt)
                    .put("tag", note.tag).put("text", note.text), retryIdempotent = true)
            }.onSuccess { if (it.optBoolean("imported", true)) notes++ }
                .onFailure { warnings += "память ${note.id.take(8)}: ${it.message}" }
        }
        core.knowledge.files().forEach { sourceName ->
            val text = core.knowledge.read(sourceName)
            if (text == null) {
                warnings += "документ $sourceName: файл не прочитан (пустой/слишком большой/недоступный)"
            } else {
                // The same local document always maps to the same Warehouse filename. A later
                // edit updates that imported copy; a similarly named Warehouse document is kept.
                val safeSourceName = sourceName.replace(Regex("[^\\p{L}\\p{Nd}._ -]"), "_")
                val sourceHash = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(sourceName.toByteArray(Charsets.UTF_8)).take(4).joinToString("") { "%02x".format(it) }
                val dot = safeSourceName.lastIndexOf('.')
                val stem = if (dot > 0) safeSourceName.substring(0, dot) else safeSourceName
                val extension = if (dot > 0) safeSourceName.substring(dot).take(10) else ""
                val label = "${stem.take(43)}$extension"
                val targetName = "c-${syncDeviceId.take(12)}-$sourceHash-$label".take(80)
                runCatching {
                    call("/v1/knowledge/add", "POST", JSONObject().put("name", targetName).put("text", text),
                        timeoutMs = 45_000, retryIdempotent = true)
                }.onSuccess { docs++ }
                    .onFailure { warnings += "документ $sourceName: ${it.message}" }
            }
        }
        core.skills.list().forEach { skill ->
            runCatching { call("/v1/skills", "POST", skill, timeoutMs = 30_000, retryIdempotent = true) }
                .onSuccess { if (it.optBoolean("imported", true)) skillsCount++ }
                .onFailure { warnings += "навык ${skill.optString("name")}: ${it.message}" }
        }
        val (name, howToAddress) = core.profile.identity()
        runCatching {
            call("/v1/profile", "POST", JSONObject().put("name", name).put("howToAddress", howToAddress), retryIdempotent = true)
        }.onFailure { warnings += "имя/обращение: ${it.message}" }
        core.profile.facts().forEach { (category, text) ->
            runCatching {
                call("/v1/profile/add_fact", "POST", JSONObject().put("category", category).put("text", text), retryIdempotent = true)
            }.onSuccess { if (it.optBoolean("imported", false)) facts++ }
                .onFailure { warnings += "факт профиля: ${it.message}" }
        }
        return LearnedSyncResult(notes, docs, skillsCount, facts, warnings)
    }

    fun teachSkill(name: String, instructions: String, tags: String = ""): String =
        call("/v1/skills", "POST", JSONObject().put("name", name).put("instructions", instructions).put("tags", tags)).optString("id")
    fun history(limit: Int = 100): List<JSONObject> {
        val a = call("/v1/history", "GET").getJSONArray("messages")
        val start = (a.length() - limit).coerceAtLeast(0)
        return (start until a.length()).map { a.getJSONObject(it) }
    }

    fun memory(limit: Int = 500): List<JSONObject> {
        val a = call("/v1/memory", "GET").getJSONArray("notes")
        val start = (a.length() - limit).coerceAtLeast(0)
        return (start until a.length()).map { a.getJSONObject(it) }
    }
    fun deleteMemory(id: String): Boolean = call("/v1/memory/delete", "POST", JSONObject().put("id", id)).optBoolean("deleted")
    fun clearMemory(): Int = call("/v1/memory/clear", "POST", JSONObject()).optInt("deleted")
    fun deleteHistory(id: String): Boolean = call("/v1/history/delete", "POST", JSONObject().put("id", id)).optBoolean("deleted")
    fun clearHistory(): Int = call("/v1/history/clear", "POST", JSONObject()).optInt("deleted")
    fun knowledgeFiles(): List<String> {
        val a = call("/v1/knowledge", "GET").getJSONArray("files")
        return (0 until a.length()).map { a.getString(it) }
    }
    fun addKnowledge(name: String, text: String): String =
        call("/v1/knowledge/add", "POST", JSONObject().put("name", name).put("text", text)).optString("name")
    fun deleteKnowledge(name: String): Boolean = call("/v1/knowledge/delete", "POST", JSONObject().put("name", name)).optBoolean("deleted")
    fun clearKnowledge(): Int = call("/v1/knowledge/clear", "POST", JSONObject()).optInt("deleted")
    fun skills(): List<JSONObject> {
        val a = call("/v1/skills", "GET").getJSONArray("skills")
        return (0 until a.length()).map { a.getJSONObject(it) }
    }
    fun deleteSkill(id: String): Boolean = call("/v1/skills/delete", "POST", JSONObject().put("id", id)).optBoolean("deleted")
    fun clearSkills(): Int = call("/v1/skills/clear", "POST", JSONObject()).optInt("deleted")
    fun profile(): JSONObject = call("/v1/profile", "GET")
    fun deleteProfileFact(index: Int): Boolean = call("/v1/profile/delete_fact", "POST", JSONObject().put("index", index)).optBoolean("deleted")
    fun clearProfileFacts(): Int = call("/v1/profile/clear_facts", "POST", JSONObject()).optInt("deleted")
    fun clearProfileIdentity(): Boolean = call("/v1/profile/clear_identity", "POST", JSONObject()).optBoolean("deleted")

    fun chat(message: String, onToken: (String) -> Unit): String {
        check(paired) { "Мастер не привязан к Складу. Открой Twin Connect и выполни привязку." }
        val c = open("/v1/chat/stream", "POST", 180_000)
        try {
            c.doOutput = true
            c.outputStream.use { it.write(JSONObject().put("message", message).toString().toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            if (code == 401) {
                token = ""
                throw authError()
            }
            if (code !in 200..299) {
                val errorBody = c.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IOException("HTTP $code ${errorBody.take(160)}")
            }
            val sb = StringBuilder()
            var receivedDone = false
            c.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                for (line in lines) {
                    if (!line.startsWith("data:")) continue
                    val o = runCatching { JSONObject(line.removePrefix("data:").trim()) }.getOrNull() ?: continue
                    if (o.has("error")) throw IOException(o.getString("error"))
                    if (o.optBoolean("done")) {
                        receivedDone = true
                        break
                    }
                    val t = o.optString("t")
                    if (t.isNotEmpty()) { sb.append(t); onToken(t) }
                }
            }
            if (!receivedDone) throw IOException("Склад завершил поток до подтверждения ответа.")
            return sb.toString().takeIf { it.isNotBlank() }
                ?: throw IOException("Склад вернул пустой ответ.")
        } finally {
            c.disconnect()
        }
    }

    /** Remote inference only; the paired Client executes Android tools locally. */
    fun complete(messages: List<ChatMessage>): String {
        check(paired) { "Мастер не привязан к Склада." }
        require(messages.size in 1..128) { "Недопустимое количество сообщений." }
        val payload = JSONArray(); var totalChars = 0
        messages.forEach { message ->
            require(message.role in setOf("system", "user", "assistant")) { "Недопустимая роль сообщения." }
            totalChars += message.content.length
            require(totalChars <= 200_000) { "Контекст запроса слишком большой." }
            payload.put(JSONObject().put("role", message.role).put("content", message.content))
        }
        val response = call("/v1/model/complete", "POST", JSONObject().put("messages", payload), timeoutMs = 180_000)
        return response.optString("text").takeIf { it.isNotBlank() } ?: throw IOException("Склад вернул пустой ответ модели.")
    }

    fun task(prompt: String): String {
        check(paired) { "Мастер не привязан к Складу. Открой Twin Connect и выполни привязку." }
        val r = call("/v1/tasks", "POST", JSONObject().put("prompt", prompt), timeoutMs = 620_000)
        val err = r.optString("error")
        return if (r.optString("status") == "SUCCEEDED") r.optString("summary") else "Задача не выполнена: $err"
    }
}
