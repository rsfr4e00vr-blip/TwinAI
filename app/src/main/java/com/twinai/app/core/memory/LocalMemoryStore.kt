package com.twinai.app.core.memory

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** App-private, device-local note memory. No network calls are performed. */
class LocalMemoryStore internal constructor(private val file: File) {
    constructor(context: Context) : this(
        File(File(context.filesDir, "twinai/memory"), "memory.json")
    )

    init {
        val parent = file.parentFile
        check(parent != null && (parent.isDirectory || parent.mkdirs())) {
            "Не удалось создать каталог памяти"
        }
        if (!file.exists()) BoundedJsonFile.write(file, "[]", MAX_FILE_BYTES)
    }

    @Synchronized
    fun add(text: String, tag: String = "note") {
        val clean = text.trim().take(MAX_TEXT_CHARS)
        if (clean.isEmpty()) return
        val array = read()
        array.put(
            JSONObject().put("id", UUID.randomUUID().toString())
                .put("createdAt", System.currentTimeMillis())
                .put("tag", tag.take(64)).put("text", clean)
        )
        trimToLimit(array)
        write(array)
    }

    /** Imports one note from another owner-paired device without duplicating it on retries. */
    @Synchronized
    fun importNote(note: JSONObject): Boolean {
        val text = note.optString("text").trim().take(MAX_TEXT_CHARS)
        if (text.isBlank()) return false
        val tag = note.optString("tag", "sync").take(64)
        val id = note.optString("id").trim().take(100).ifBlank { UUID.randomUUID().toString() }
        val array = read()
        for (i in 0 until array.length()) {
            val current = array.getJSONObject(i)
            if (current.optString("id") == id ||
                (current.optString("tag") == tag && current.optString("text") == text)) return false
        }
        array.put(
            JSONObject().put("id", id)
                .put("createdAt", note.optLong("createdAt", System.currentTimeMillis()))
                .put("tag", tag).put("text", text)
        )
        trimToLimit(array)
        write(array)
        return true
    }

    @Synchronized
    fun list(limit: Int = 100): List<MemoryNote> {
        val array = read()
        val start = (array.length() - limit.coerceIn(1, MAX_NOTES)).coerceAtLeast(0)
        return (start until array.length()).map { i ->
            val obj = array.getJSONObject(i)
            MemoryNote(
                obj.optString("id"), obj.optLong("createdAt"),
                obj.optString("tag"), obj.optString("text")
            )
        }
    }

    @Synchronized
    fun delete(id: String): Boolean {
        val array = read()
        val kept = JSONArray()
        var removed = false
        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)
            if (item.optString("id") == id) removed = true else kept.put(item)
        }
        if (removed) write(kept)
        return removed
    }

    @Synchronized
    fun deleteByTag(tag: String): Int {
        val array = read()
        val kept = JSONArray()
        var removed = 0
        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)
            if (item.optString("tag") == tag) removed++ else kept.put(item)
        }
        if (removed > 0) write(kept)
        return removed
    }

    @Synchronized
    fun clear(): Int {
        val count = read().length()
        write(JSONArray())
        return count
    }

    /** Keyword relevance search; semantic/vector search is not implemented yet. */
    fun search(query: String, limit: Int = 5): List<MemoryNote> {
        val words = query.lowercase()
            .split(Regex("[^\\p{L}\\p{Nd}]+"))
            .filter { it.length >= 3 }
            .toSet()
        if (words.isEmpty()) return emptyList()
        return list(MAX_NOTES).map { note ->
            val lower = note.text.lowercase()
            note to words.count { word -> lower.contains(word.take(maxOf(3, word.length - 2))) }
        }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(limit.coerceIn(1, MAX_SEARCH_RESULTS))
            .map { it.first }
    }

    private fun read(): JSONArray = BoundedJsonFile.readArray(file, MAX_FILE_BYTES)

    private fun write(array: JSONArray) {
        BoundedJsonFile.write(file, array.toString(), MAX_FILE_BYTES)
    }

    private fun trimToLimit(array: JSONArray) {
        while (array.length() > MAX_NOTES) array.remove(0)
    }

    companion object {
        const val MAX_NOTES = 500
        const val MAX_TEXT_CHARS = 8_000
        const val MAX_FILE_BYTES = 8L * 1024L * 1024L
        private const val MAX_SEARCH_RESULTS = 100
    }
}

data class MemoryNote(val id: String, val createdAt: Long, val tag: String, val text: String)
