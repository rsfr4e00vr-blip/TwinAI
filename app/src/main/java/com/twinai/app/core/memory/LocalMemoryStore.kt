package com.twinai.app.core.memory

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/** App-private, device-local note memory. No network calls are performed. */
class LocalMemoryStore(context: Context) {
    private val file = File(File(context.filesDir, "twinai/memory"), "memory.json").apply {
        parentFile?.mkdirs()
        if (!exists()) writeText("[]")
    }

    @Synchronized fun add(text: String, tag: String = "note") {
        val clean = text.trim().take(8_000)
        if (clean.isEmpty()) return
        val array = readArray()
        array.put(JSONObject().put("id", java.util.UUID.randomUUID().toString())
            .put("createdAt", System.currentTimeMillis()).put("tag", tag.take(64)).put("text", clean))
        val bounded = JSONArray()
        val start = (array.length() - 500).coerceAtLeast(0)
        for (i in start until array.length()) bounded.put(array.getJSONObject(i))
        atomicWrite(bounded)
    }

    @Synchronized fun list(limit: Int = 100): List<MemoryNote> {
        val array = readArray()
        val start = (array.length() - limit.coerceIn(1, 500)).coerceAtLeast(0)
        return (start until array.length()).mapNotNull { i ->
            runCatching {
                val obj = array.getJSONObject(i)
                MemoryNote(obj.optString("id"), obj.optLong("createdAt"), obj.optString("tag"), obj.optString("text"))
            }.getOrNull()
        }
    }

    @Synchronized fun delete(id: String): Boolean {
        val array = readArray()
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
        val array = readArray()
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
        val count = readArray().length()
        atomicWrite(JSONArray())
        return count
    }

    private fun readArray(): JSONArray =
        runCatching { JSONArray(file.readText()) }.getOrElse { JSONArray() }

    private fun atomicWrite(array: JSONArray) {
        val parent = file.parentFile ?: error("Папка памяти недоступна")
        if (!parent.exists() && !parent.mkdirs()) error("Не удалось создать папку памяти")
        val tmp = File(parent, "memory.tmp")
        tmp.writeText(array.toString())
        if (!tmp.renameTo(file)) {
            // Some file systems do not replace an existing destination with renameTo.
            val backup = File(parent, "memory.bak")
            if (file.exists() && !file.renameTo(backup)) {
                tmp.delete()
                error("Не удалось сохранить память: исходный файл занят")
            }
            if (!tmp.renameTo(file)) {
                if (backup.exists()) backup.renameTo(file)
                tmp.delete()
                error("Не удалось завершить сохранение памяти")
            }
            backup.delete()
        }
    }

    /**
     * Weighted lexical retrieval (not semantic/vector search): exact phrases and rarer
     * query terms rank higher; recent notes break ties. Search is synchronized with writes.
     */
    @Synchronized fun search(query: String, limit: Int = 5): List<MemoryNote> {
        val normalizedQuery = normalize(query)
        if (normalizedQuery.isBlank()) return emptyList()
        val terms = tokenize(normalizedQuery).distinct().filter { it.length >= 2 }
        if (terms.isEmpty()) return emptyList()
        val notes = list(500)
        val documentFrequency = terms.associateWith { term ->
            notes.count { note -> tokenize(normalize(note.text)).contains(term) }.coerceAtLeast(1)
        }
        val phrase = normalizedQuery.trim()
        return notes.mapNotNull { note ->
            val text = normalize(note.text)
            val tokens = tokenize(text).toSet()
            var score = 0.0
            terms.forEach { term ->
                if (term in tokens) {
                    val rarity = kotlin.math.ln(1.0 + (notes.size.toDouble() / documentFrequency.getValue(term)))
                    score += 2.0 * rarity
                }
            }
            if (phrase.length >= 4 && text.contains(phrase)) score += 5.0
            if (score <= 0.0) null else {
                val ageDays = ((System.currentTimeMillis() - note.createdAt).coerceAtLeast(0L) / 86_400_000.0)
                val recencyBoost = 1.0 / (1.0 + ageDays / 30.0)
                note to (score + recencyBoost)
            }
        }.sortedWith(compareByDescending<Pair<MemoryNote, Double>> { it.second }
            .thenByDescending { it.first.createdAt })
            .take(limit.coerceIn(1, 50))
            .map { it.first }
    }

    private fun normalize(value: String): String =
        value.lowercase(Locale.ROOT).replace('ё', 'е').replace(Regex("[^\\p{L}\\p{Nd}]+"), " ").trim()

    private fun tokenize(value: String): List<String> =
        value.split(Regex("\\s+")).filter { it.isNotBlank() }
}

data class MemoryNote(val id: String, val createdAt: Long, val tag: String, val text: String)
