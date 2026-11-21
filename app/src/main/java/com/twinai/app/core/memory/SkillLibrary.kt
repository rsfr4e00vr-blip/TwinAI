package com.twinai.app.core.memory

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** User-taught procedures and methods stored centrally on the Warehouse. */
class SkillLibrary(context: Context) {
    private val file = File(File(context.filesDir, "twinai/warehouse"), "skills.json").apply {
        parentFile?.mkdirs()
        if (!exists()) writeText("[]")
    }

    @Synchronized fun teach(name: String, instructions: String, tags: String = ""): String {
        require(name.isNotBlank() && instructions.isNotBlank()) { "Название и содержание навыка обязательны" }
        val a = read()
        val id = UUID.randomUUID().toString()
        a.put(JSONObject().put("id", id).put("name", name.trim().take(120))
            .put("instructions", instructions.trim().take(30000)).put("tags", tags.take(500))
            .put("updatedAt", System.currentTimeMillis()))
        write(a)
        return id
    }

    @Synchronized fun list(): List<JSONObject> {
        val a = read()
        return (0 until a.length()).map { a.getJSONObject(it) }
    }

    @Synchronized fun delete(id: String): Boolean {
        val a = read()
        val kept = JSONArray()
        var removed = false
        for (i in 0 until a.length()) {
            val item = a.optJSONObject(i) ?: continue
            if (item.optString("id") == id) removed = true else kept.put(item)
        }
        if (removed) write(kept)
        return removed
    }

    @Synchronized fun clear(): Int {
        val count = read().length()
        write(JSONArray())
        return count
    }

    @Synchronized fun relevant(query: String, limit: Int = 5): List<JSONObject> {
        val terms = query.lowercase().split(Regex("[^\\p{L}\\p{Nd}]+")).filter { it.length >= 3 }.toSet()
        return list().map { skill ->
            skill to terms.count { term ->
                (skill.optString("name") + " " + skill.optString("tags") + " " + skill.optString("instructions"))
                    .lowercase().contains(term)
            }
        }.filter { it.second > 0 }.sortedByDescending { it.second }.take(limit).map { it.first }
    }

    private fun read() = runCatching { JSONArray(file.readText()) }.getOrElse { JSONArray() }
    private fun write(a: JSONArray) {
        val tmp = File(file.parentFile, "skills.tmp")
        tmp.writeText(a.toString())
        if (!tmp.renameTo(file)) { file.writeText(tmp.readText()); tmp.delete() }
    }
}