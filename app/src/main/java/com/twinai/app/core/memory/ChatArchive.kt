package com.twinai.app.core.memory

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Authoritative durable chat archive on the Warehouse device. */
class ChatArchive(context: Context) {
    private val file = File(File(context.filesDir, "twinai/warehouse"), "conversations.json").apply {
        parentFile?.mkdirs()
        if (!exists()) writeText("[]")
    }

    @Synchronized fun append(conversationId: String, role: String, content: String) {
        if (content.isBlank()) return
        val a = read()
        a.put(JSONObject().put("id", UUID.randomUUID().toString())
            .put("conversationId", conversationId).put("role", role)
            .put("content", content.take(100_000)).put("createdAt", System.currentTimeMillis()))
        val bounded = JSONArray()
        val start = (a.length() - 20000).coerceAtLeast(0)
        for (i in start until a.length()) bounded.put(a.getJSONObject(i))
        atomicWrite(bounded)
    }

    @Synchronized fun recent(limit: Int = 100): List<JSONObject> {
        val a = read()
        val start = (a.length() - limit.coerceIn(1, 1000)).coerceAtLeast(0)
        return (start until a.length()).map { a.getJSONObject(it) }
    }

    @Synchronized fun delete(id: String): Boolean {
        val source = read()
        val kept = JSONArray()
        var removed = false
        for (i in 0 until source.length()) {
            val item = source.optJSONObject(i) ?: continue
            if (item.optString("id") == id) removed = true else kept.put(item)
        }
        if (removed) atomicWrite(kept)
        return removed
    }

    @Synchronized fun clear(): Int {
        val count = read().length()
        atomicWrite(JSONArray())
        return count
    }

    @Synchronized fun search(query: String, limit: Int = 10): List<JSONObject> {
        val terms = query.lowercase().split(Regex("[^\\p{L}\\p{Nd}]+")).filter { it.length >= 3 }.toSet()
        if (terms.isEmpty()) return emptyList()
        return recent(20000).map { item ->
            item to terms.count { item.optString("content").lowercase().contains(it) }
        }.filter { it.second > 0 }.sortedByDescending { it.second }.take(limit).map { it.first }
    }

    private fun read() = runCatching { JSONArray(file.readText()) }.getOrElse { JSONArray() }
    private fun atomicWrite(a: JSONArray) {
        val tmp = File(file.parentFile, "conversations.tmp")
        tmp.writeText(a.toString())
        if (!tmp.renameTo(file)) { file.writeText(tmp.readText()); tmp.delete() }
    }
}