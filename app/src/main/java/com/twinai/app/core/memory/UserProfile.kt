package com.twinai.app.core.memory

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Persistent user profile stored only on the Warehouse device and included in every system prompt. */
class UserProfile(context: Context) {
    private val file = File(File(context.filesDir, "twinai/warehouse"), "user_profile.json").apply {
        parentFile?.mkdirs()
        if (!exists()) writeText("""{"name":"","howToAddress":"","facts":[]}""")
    }

    @Synchronized fun setIdentity(name: String, howToAddress: String) {
        val obj = read()
        obj.put("name", name.trim().take(120))
        obj.put("howToAddress", howToAddress.trim().take(120))
        file.writeText(obj.toString())
    }

    /** Merges profile data from a paired device; blank source values never erase Warehouse values. */
    @Synchronized fun mergeFrom(name: String, howToAddress: String, incomingFacts: List<Pair<String, String>>): Int {
        val obj = read()
        if (obj.optString("name").isBlank() && name.isNotBlank()) obj.put("name", name.trim().take(120))
        if (obj.optString("howToAddress").isBlank() && howToAddress.isNotBlank()) {
            obj.put("howToAddress", howToAddress.trim().take(120))
        }
        val facts = obj.optJSONArray("facts") ?: JSONArray()
        var added = 0
        incomingFacts.forEach { (categoryRaw, textRaw) ->
            val category = categoryRaw.trim().take(64).ifBlank { "общее" }
            val text = textRaw.trim().take(2_000)
            if (text.isBlank()) return@forEach
            val exists = (0 until facts.length()).any { index ->
                val item = facts.optJSONObject(index) ?: return@any false
                item.optString("category") == category && item.optString("text").equals(text, ignoreCase = true)
            }
            if (!exists) {
                facts.put(JSONObject().put("category", category).put("text", text)
                    .put("updatedAt", System.currentTimeMillis()))
                added++
            }
        }
        while (facts.length() > 150) facts.remove(0)
        obj.put("facts", facts)
        file.writeText(obj.toString())
        return added
    }

    @Synchronized fun addFact(fact: String, category: String = "общее"): String {
        val clean = fact.trim().take(2_000)
        if (clean.isBlank()) return "Пустой факт"
        val obj = read()
        val facts = obj.optJSONArray("facts") ?: JSONArray()
        for (i in facts.length() - 1 downTo 0) {
            val f = facts.optJSONObject(i) ?: continue
            if (f.optString("category") == category && f.optString("text").take(40) == clean.take(40)) facts.remove(i)
        }
        facts.put(JSONObject().put("category", category.take(64))
            .put("text", clean).put("updatedAt", System.currentTimeMillis()))
        while (facts.length() > 150) facts.remove(0)
        obj.put("facts", facts)
        file.writeText(obj.toString())
        return "Запомнила о тебе ($category): $clean"
    }

    @Synchronized fun clearIdentity() {
        val obj = read()
        obj.put("name", "")
        obj.put("howToAddress", "")
        file.writeText(obj.toString())
    }

    @Synchronized fun clearFacts(): Int {
        val obj = read()
        val facts = obj.optJSONArray("facts") ?: JSONArray()
        val count = facts.length()
        obj.put("facts", JSONArray())
        file.writeText(obj.toString())
        return count
    }

    @Synchronized fun removeFact(index: Int): Boolean {
        val obj = read()
        val facts = obj.optJSONArray("facts") ?: return false
        if (index !in 0 until facts.length()) return false
        facts.remove(index)
        obj.put("facts", facts)
        file.writeText(obj.toString())
        return true
    }

    fun identity(): Pair<String, String> {
        val obj = read()
        return obj.optString("name") to obj.optString("howToAddress")
    }

    fun facts(): List<Pair<String, String>> {
        val arr = read().optJSONArray("facts") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.let { it.optString("category") to it.optString("text") }
        }
    }

    fun promptBlock(): String {
        val (name, address) = identity()
        val lines = mutableListOf<String>()
        if (name.isNotBlank()) lines += "Имя пользователя: $name"
        if (address.isNotBlank()) lines += "Обращайся к пользователю: $address"
        facts().forEach { (cat, text) -> lines += "[$cat] $text" }
        return lines.joinToString("\n")
    }

    private fun read(): JSONObject = runCatching { JSONObject(file.readText()) }
        .getOrElse { JSONObject("""{"name":"","howToAddress":"","facts":[]}""") }
}