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
        val cleanName = name.trim().take(120)
        val cleanInstructions = instructions.trim().take(30000)
        val existingIndex = (0 until a.length()).firstOrNull { index ->
            a.optJSONObject(index)?.optString("name")?.equals(cleanName, ignoreCase = true) == true
        }
        val existing = existingIndex?.let { a.optJSONObject(it) }
        val id = existing?.optString("id")?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
        val updated = JSONObject().put("id", id).put("name", cleanName)
            .put("instructions", cleanInstructions).put("tags", tags.take(500))
            .put("updatedAt", System.currentTimeMillis())
        if (existingIndex == null) a.put(updated) else a.put(existingIndex, updated)
        write(a)
        return id
    }

    /** Idempotent import used by the paired-device sync; never deletes unrelated skills. */
    @Synchronized fun importSkill(skill: JSONObject): Boolean {
        val name = skill.optString("name").trim().take(120)
        val instructions = skill.optString("instructions").trim().take(30000)
        if (name.isBlank() || instructions.isBlank()) return false
        val id = skill.optString("id").trim().take(100).ifBlank { UUID.randomUUID().toString() }
        val a = read()
        val byId = (0 until a.length()).firstOrNull { index ->
            a.optJSONObject(index)?.optString("id") == id
        }
        val byName = (0 until a.length()).firstOrNull { index ->
            a.optJSONObject(index)?.optString("name")?.equals(name, ignoreCase = true) == true
        }
        if (byName != null) {
            val existing = a.optJSONObject(byName) ?: JSONObject()
            if (existing.optString("instructions") == instructions) return false
        }
        val targetName = when {
            byId != null -> a.optJSONObject(byId)?.optString("name")?.ifBlank { name } ?: name
            byName != null -> "${name.take(100)} (импорт ${id.take(6)})"
            else -> name
        }
        val targetIndex = byId
        val updated = JSONObject().put("id", id).put("name", targetName)
            .put("instructions", instructions).put("tags", skill.optString("tags").take(500))
            .put("updatedAt", skill.optLong("updatedAt", System.currentTimeMillis()))
        if (targetIndex == null) a.put(updated) else a.put(targetIndex, updated)
        write(a)
        return true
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