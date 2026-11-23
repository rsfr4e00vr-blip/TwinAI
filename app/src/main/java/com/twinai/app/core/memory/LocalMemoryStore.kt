package com.twinai.app.core.memory

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** App-private, device-local note memory. No network calls are performed. */
class LocalMemoryStore(context: Context) {
    private val file = File(File(context.filesDir, "twinai/memory"), "memory.json").apply {
        parentFile?.mkdirs()
        if (!exists()) writeText("[]")
    }

    @Synchronized fun add(text: String, tag: String = "note") {
        val clean = text.trim().take(8_000)
        if (clean.isEmpty()) return
        val array = runCatching { JSONArray(file.readText()) }.getOrElse { JSONArray() }
        array.put(JSONObject().put("id", java.util.UUID.randomUUID().toString())
            .put("createdAt", System.currentTimeMillis()).put("tag", tag.take(64)).put("text", clean))
        val bounded = JSONArray()
        val start = (array.length() - 500).coerceAtLeast(0)
        for (i in start until array.length()) bounded.put(array.getJSONObject(i))
        file.writeText(bounded.toString())
    }

    /** Imports one note from another owner-paired device without duplicating it on retries. */
    @Synchronized fun importNote(note: JSONObject): Boolean {
        val text = note.optString("text").trim().take(8_000)
        if (text.isBlank()) return false
        val tag = note.optString("tag", "sync").take(64)
        val id = note.optString("id").trim().take(100).ifBlank { java.util.UUID.randomUUID().toString() }
        val array = runCatching { JSONArray(file.readText()) }.getOrElse { JSONArray() }
        for (i in 0 until array.length()) {
            val current = array.optJSONObject(i) ?: continue
            if (current.optString("id") == id ||
                (current.optString("tag") == tag && current.optString("text") == text)) return false
        }
        array.put(JSONObject().put("id", id)
            .put("createdAt", note.optLong("createdAt", System.currentTimeMillis()))
            .put("tag", tag).put("text", text))
        val bounded = JSONArray()
        val start = (array.length() - 500).coerceAtLeast(0)
        for (i in start until array.length()) bounded.put(array.getJSONObject(i))
        atomicWrite(bounded)
        return true
    }

    @Synchronized fun list(limit: Int = 100): List<MemoryNote> {
        val array = runCatching { JSONArray(file.readText()) }.getOrElse { JSONArray() }
        val start = (array.length() - limit.coerceIn(1, 500)).coerceAtLeast(0)
        return (start until array.length()).mapNotNull { i ->
            runCatching {
                val obj = array.getJSONObject(i)
                MemoryNote(obj.optString("id"), obj.optLong("createdAt"), obj.optString("tag"), obj.optString("text"))
            }.getOrNull()
        }
    }

    @Synchronized fun delete(id: String): Boolean {
        val array = runCatching { JSONArray(file.readText()) }.getOrElse { JSONArray() }
        val kept = JSONArray()
        var removed = false
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            if (item.optString("id") == id) removed = true else kept.put(item)
        }
        if (removed) atomicWrite(kept)
        return removed
    }

    @Synchronized fun deleteByTag(tag: String): Int {
        val array = runCatching { JSONArray(file.readText()) }.getOrElse { JSONArray() }
        val kept = JSONArray()
        var removed = 0
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            if (item.optString("tag") == tag) removed++ else kept.put(item)
        }
        if (removed > 0) atomicWrite(kept)
        return removed
    }

    @Synchronized fun clear(): Int {
        val count = runCatching { JSONArray(file.readText()).length() }.getOrDefault(0)
        atomicWrite(JSONArray())
        return count
    }

    private fun atomicWrite(array: JSONArray) {
        val tmp = File(file.parentFile, "memory.tmp")
        tmp.writeText(array.toString())
        if (!tmp.renameTo(file)) { file.writeText(tmp.readText()); tmp.delete() }
    }

    /** Keyword relevance search; semantic/vector search is not implemented yet. */
    fun search(query: String, limit: Int = 5): List<MemoryNote> {
        val words = query.lowercase().split(Regex("[^\\p{L}\\p{Nd}]+")).filter { it.length >= 3 }.toSet()
        if (words.isEmpty()) return emptyList()
        return list(500).map { n ->
            val t = n.text.lowercase()
            n to words.count { w -> t.contains(w.take(maxOf(3, w.length - 2))) }
        }.filter { it.second > 0 }.sortedByDescending { it.second }.take(limit).map { it.first }
    }
}

data class MemoryNote(val id: String, val createdAt: Long, val tag: String, val text: String)