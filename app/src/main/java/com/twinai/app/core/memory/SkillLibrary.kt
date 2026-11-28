package com.twinai.app.core.memory

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** User-taught procedures and methods stored centrally on the Warehouse. */
class SkillLibrary internal constructor(private val file: File) {
    constructor(context: Context) : this(
        File(File(context.filesDir, "twinai/warehouse"), "skills.json")
    )

    init {
        val parent = file.parentFile
        check(parent != null && (parent.isDirectory || parent.mkdirs())) {
            "Не удалось создать каталог навыков"
        }
        if (!file.exists()) BoundedJsonFile.write(file, "[]", MAX_FILE_BYTES)
    }

    @Synchronized
    fun teach(name: String, instructions: String, tags: String = ""): String {
        require(name.isNotBlank() && instructions.isNotBlank()) {
            "Название и содержание навыка обязательны"
        }
        val array = read()
        val cleanName = name.trim().take(120)
        val cleanInstructions = instructions.trim().take(MAX_INSTRUCTIONS_CHARS)
        val existingIndex = (0 until array.length()).firstOrNull { index ->
            array.optJSONObject(index)?.optString("name")
                ?.equals(cleanName, ignoreCase = true) == true
        }
        if (existingIndex == null) {
            require(array.length() < MAX_SKILLS) { "Достигнут лимит сохранённых навыков" }
        }
        val existing = existingIndex?.let { array.optJSONObject(it) }
        val id = existing?.optString("id")?.takeIf { it.isNotBlank() }
            ?: UUID.randomUUID().toString()
        val updated = JSONObject().put("id", id).put("name", cleanName)
            .put("instructions", cleanInstructions).put("tags", tags.take(500))
            .put("updatedAt", System.currentTimeMillis())
        if (existingIndex == null) array.put(updated) else array.put(existingIndex, updated)
        write(array)
        return id
    }

    /** Idempotent import used by paired-device sync; never deletes unrelated skills. */
    @Synchronized
    fun importSkill(skill: JSONObject): Boolean {
        val name = skill.optString("name").trim().take(120)
        val instructions = skill.optString("instructions").trim().take(MAX_INSTRUCTIONS_CHARS)
        if (name.isBlank() || instructions.isBlank()) return false
        val id = skill.optString("id").trim().take(100).ifBlank { UUID.randomUUID().toString() }
        val array = read()
        val byId = (0 until array.length()).firstOrNull { index ->
            array.optJSONObject(index)?.optString("id") == id
        }
        val byName = (0 until array.length()).firstOrNull { index ->
            array.optJSONObject(index)?.optString("name")?.equals(name, ignoreCase = true) == true
        }
        if (byName != null) {
            val existing = array.optJSONObject(byName) ?: JSONObject()
            if (existing.optString("instructions") == instructions) return false
        }
        val targetName = when {
            byId != null -> array.optJSONObject(byId)?.optString("name")?.ifBlank { name } ?: name
            byName != null -> "${name.take(100)} (импорт ${id.take(6)})"
            else -> name
        }
        val targetIndex = byId
        if (targetIndex == null) {
            if (array.length() >= MAX_SKILLS) return false
        }
        val updated = JSONObject().put("id", id).put("name", targetName)
            .put("instructions", instructions).put("tags", skill.optString("tags").take(500))
            .put("updatedAt", skill.optLong("updatedAt", System.currentTimeMillis()))
        if (targetIndex == null) array.put(updated) else array.put(targetIndex, updated)
        write(array)
        return true
    }

    @Synchronized
    fun list(): List<JSONObject> {
        val array = read()
        return (0 until array.length()).map { array.getJSONObject(it) }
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
    fun clear(): Int {
        val count = read().length()
        write(JSONArray())
        return count
    }

    @Synchronized
    fun relevant(query: String, limit: Int = 5): List<JSONObject> {
        val terms = query.lowercase()
            .split(Regex("[^\\p{L}\\p{Nd}]+"))
            .filter { it.length >= 3 }
            .toSet()
        if (terms.isEmpty()) return emptyList()
        return list().map { skill ->
            skill to terms.count { term ->
                (skill.optString("name") + " " + skill.optString("tags") + " " +
                    skill.optString("instructions")).lowercase().contains(term)
            }
        }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(limit.coerceIn(1, MAX_SEARCH_RESULTS))
            .map { it.first }
    }

    private fun read(): JSONArray = BoundedJsonFile.readArray(file, MAX_FILE_BYTES)

    private fun write(array: JSONArray) {
        require(array.length() <= MAX_SKILLS) { "Слишком много навыков" }
        BoundedJsonFile.write(file, array.toString(), MAX_FILE_BYTES)
    }

    companion object {
        const val MAX_SKILLS = 300
        const val MAX_INSTRUCTIONS_CHARS = 30_000
        const val MAX_FILE_BYTES = 16L * 1024L * 1024L
        private const val MAX_SEARCH_RESULTS = 100
    }
}
