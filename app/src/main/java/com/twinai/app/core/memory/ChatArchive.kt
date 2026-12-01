package com.twinai.app.core.memory

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/**
 * Authoritative durable chat archive on the Warehouse device.
 *
 * Corrupt or oversized archives fail closed: they are never silently replaced
 * with an empty array, because doing so could destroy the user's history.
 */
class ChatArchive internal constructor(private val file: File) {
    constructor(context: Context) : this(
        File(File(context.filesDir, "twinai/warehouse"), "conversations.json")
    )

    init {
        val parent = file.parentFile
        check(parent != null && (parent.isDirectory || parent.mkdirs())) {
            "Не удалось создать каталог архива диалогов"
        }
        if (!file.exists()) atomicWrite(JSONArray())
    }

    @Synchronized
    fun append(conversationId: String, role: String, content: String) {
        if (content.isBlank()) return
        val source = read()
        source.put(
            JSONObject()
                .put("id", UUID.randomUUID().toString())
                .put("conversationId", conversationId)
                .put("role", role)
                .put("content", content.take(MAX_CONTENT_CHARS))
                .put("createdAt", System.currentTimeMillis())
        )

        val bounded = JSONArray()
        val start = (source.length() - MAX_RECORDS).coerceAtLeast(0)
        for (i in start until source.length()) bounded.put(source.getJSONObject(i))

        // Bound by both record count and serialized bytes, retaining newest messages.
        while (bounded.length() > 0 && encodedSize(bounded) > MAX_ARCHIVE_BYTES) {
            bounded.remove(0)
        }
        check(bounded.length() > 0 || encodedSize(bounded) <= MAX_ARCHIVE_BYTES) {
            "Архив диалогов превышает допустимый размер"
        }
        atomicWrite(bounded)
    }

    @Synchronized
    fun recent(limit: Int = 100): List<JSONObject> {
        val a = read()
        val safeLimit = limit.coerceIn(1, MAX_RECENT_RESULTS)
        val start = (a.length() - safeLimit).coerceAtLeast(0)
        return (start until a.length()).map { a.getJSONObject(it) }
    }

    @Synchronized
    fun delete(id: String): Boolean {
        val source = read()
        val kept = JSONArray()
        var removed = false
        for (i in 0 until source.length()) {
            val item = source.getJSONObject(i)
            if (item.optString("id") == id) removed = true else kept.put(item)
        }
        if (removed) atomicWrite(kept)
        return removed
    }

    @Synchronized
    fun clear(): Int {
        val count = read().length()
        atomicWrite(JSONArray())
        return count
    }

    @Synchronized
    fun search(query: String, limit: Int = 10): List<JSONObject> {
        val terms = query.lowercase()
            .split(Regex("[^\\p{L}\\p{Nd}]+"))
            .filter { it.length >= 3 }
            .toSet()
        if (terms.isEmpty()) return emptyList()

        val safeLimit = limit.coerceIn(1, MAX_SEARCH_RESULTS)
        return read().let { archive ->
            (0 until archive.length()).map { archive.getJSONObject(it) }
                .map { item ->
                    item to terms.count { term ->
                        item.optString("content").lowercase().contains(term)
                    }
                }
                .filter { it.second > 0 }
                .sortedByDescending { it.second }
                .take(safeLimit)
                .map { it.first }
        }
    }

    private fun read(): JSONArray {
        check(file.isFile) { "Файл архива диалогов отсутствует" }
        check(file.length() <= MAX_ARCHIVE_BYTES) {
            "Архив диалогов превышает допустимый размер; исходный файл сохранён"
        }
        val parsed = try {
            JSONArray(file.readText(Charsets.UTF_8))
        } catch (error: Exception) {
            throw IllegalStateException(
                "Архив диалогов повреждён; исходный файл сохранён без изменений",
                error
            )
        }
        for (i in 0 until parsed.length()) {
            check(parsed.optJSONObject(i) != null) {
                "Архив диалогов содержит запись неверного формата; исходный файл сохранён"
            }
        }
        return parsed
    }

    private fun atomicWrite(array: JSONArray) {
        val parent = checkNotNull(file.parentFile)
        val serialized = array.toString()
        val bytes = serialized.toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_ARCHIVE_BYTES) { "Архив диалогов превышает допустимый размер" }

        val tmp = File(parent, ".${file.name}.${UUID.randomUUID()}.tmp")
        try {
            tmp.outputStream().buffered().use { output ->
                output.write(bytes)
                output.flush()
            }
            try {
                Files.move(
                    tmp.toPath(), file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    private fun encodedSize(array: JSONArray): Int =
        array.toString().toByteArray(Charsets.UTF_8).size

    companion object {
        const val MAX_RECORDS = 20_000
        const val MAX_CONTENT_CHARS = 100_000
        const val MAX_ARCHIVE_BYTES = 32L * 1024L * 1024L
        private const val MAX_RECENT_RESULTS = 1_000
        private const val MAX_SEARCH_RESULTS = 100
    }
}
