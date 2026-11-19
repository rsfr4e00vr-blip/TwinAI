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
        // Keep memory bounded; newer notes remain available.
        val bounded = JSONArray()
        val start = (array.length() - 500).coerceAtLeast(0)
        for (i in start until array.length()) bounded.put(array.getJSONObject(i))
        file.writeText(bounded.toString())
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

    /** Keyword relevance search (token overlap). Semantic/vector search is not implemented yet. */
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
