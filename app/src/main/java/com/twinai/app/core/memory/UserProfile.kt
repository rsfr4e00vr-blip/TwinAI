package com.twinai.app.core.memory

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Persistent user profile stored only on the Warehouse device and included in every system prompt. */
class UserProfile internal constructor(private val file: File) {
    constructor(context: Context) : this(
        File(File(context.filesDir, "twinai/warehouse"), "user_profile.json")
    )

    init {
        val parent = file.parentFile
        check(parent != null && (parent.isDirectory || parent.mkdirs())) {
            "Не удалось создать каталог профиля"
        }
        if (!file.exists()) {
            BoundedJsonFile.write(
                file, """{"name":"","howToAddress":"","facts":[]}""", MAX_FILE_BYTES
            )
        }
    }

    @Synchronized
    fun setIdentity(name: String, howToAddress: String) {
        val obj = read()
        obj.put("name", name.trim().take(120))
        obj.put("howToAddress", howToAddress.trim().take(120))
        write(obj)
    }

    /** Merges profile data from a paired device; blank source values never erase Warehouse values. */
    @Synchronized
    fun mergeFrom(
        name: String,
        howToAddress: String,
        incomingFacts: List<Pair<String, String>>
    ): Int {
        val obj = read()
        if (obj.optString("name").isBlank() && name.isNotBlank()) {
            obj.put("name", name.trim().take(120))
        }
        if (obj.optString("howToAddress").isBlank() && howToAddress.isNotBlank()) {
            obj.put("howToAddress", howToAddress.trim().take(120))
        }
        val facts = factsArray(obj)
        var added = 0
        incomingFacts.forEach { (categoryRaw, textRaw) ->
            val category = categoryRaw.trim().take(64).ifBlank { "общее" }
            val text = textRaw.trim().take(MAX_FACT_CHARS)
            if (text.isBlank()) return@forEach
            val exists = (0 until facts.length()).any { index ->
                val item = facts.getJSONObject(index)
                item.optString("category") == category &&
                    item.optString("text").equals(text, ignoreCase = true)
            }
            if (!exists) {
                facts.put(
                    JSONObject().put("category", category).put("text", text)
                        .put("updatedAt", System.currentTimeMillis())
                )
                added++
            }
        }
        while (facts.length() > MAX_FACTS) facts.remove(0)
        obj.put("facts", facts)
        write(obj)
        return added
    }

    @Synchronized
    fun addFact(fact: String, category: String = "общее"): String {
        val clean = fact.trim().take(MAX_FACT_CHARS)
        if (clean.isBlank()) return "Пустой факт"
        val cleanCategory = category.trim().take(64).ifBlank { "общее" }
        val obj = read()
        val facts = factsArray(obj)
        for (i in facts.length() - 1 downTo 0) {
            val existing = facts.getJSONObject(i)
            if (existing.optString("category") == cleanCategory &&
                existing.optString("text").take(40) == clean.take(40)) {
                facts.remove(i)
            }
        }
        facts.put(
            JSONObject().put("category", cleanCategory)
                .put("text", clean).put("updatedAt", System.currentTimeMillis())
        )
        while (facts.length() > MAX_FACTS) facts.remove(0)
        obj.put("facts", facts)
        write(obj)
        return "Запомнила о тебе ($cleanCategory): $clean"
    }

    @Synchronized
    fun clearIdentity() {
        val obj = read()
        obj.put("name", "")
        obj.put("howToAddress", "")
        write(obj)
    }

    @Synchronized
    fun clearFacts(): Int {
        val obj = read()
        val facts = factsArray(obj)
        val count = facts.length()
        obj.put("facts", JSONArray())
        write(obj)
        return count
    }

    @Synchronized
    fun removeFact(index: Int): Boolean {
        val obj = read()
        val facts = factsArray(obj)
        if (index !in 0 until facts.length()) return false
        facts.remove(index)
        obj.put("facts", facts)
        write(obj)
        return true
    }

    @Synchronized
    fun identity(): Pair<String, String> {
        val obj = read()
        return obj.optString("name") to obj.optString("howToAddress")
    }

    @Synchronized
    fun facts(): List<Pair<String, String>> {
        val array = factsArray(read())
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            item.optString("category") to item.optString("text")
        }
    }

    @Synchronized
    fun promptBlock(): String {
        val obj = read()
        val lines = mutableListOf<String>()
        val name = obj.optString("name")
        val address = obj.optString("howToAddress")
        if (name.isNotBlank()) lines += "Имя пользователя: $name"
        if (address.isNotBlank()) lines += "Обращайся к пользователю: $address"
        val array = factsArray(obj)
        for (index in 0 until array.length()) {
            val item = array.getJSONObject(index)
            lines += "[${item.optString("category")}] ${item.optString("text")}"
        }
        return lines.joinToString("\n")
    }

    private fun read(): JSONObject {
        val obj = BoundedJsonFile.readObject(file, MAX_FILE_BYTES)
        factsArray(obj) // Validate the nested collection before any mutation.
        return obj
    }

    private fun factsArray(obj: JSONObject): JSONArray {
        if (obj.has("facts") && obj.optJSONArray("facts") == null) {
            throw IllegalStateException("Профиль содержит поле facts неверного формата")
        }
        val array = obj.optJSONArray("facts") ?: JSONArray()
        for (index in 0 until array.length()) {
            check(array.optJSONObject(index) != null) {
                "Профиль содержит повреждённый факт; исходные данные сохранены"
            }
        }
        return array
    }

    private fun write(obj: JSONObject) {
        BoundedJsonFile.write(file, obj.toString(), MAX_FILE_BYTES)
    }

    companion object {
        const val MAX_FACTS = 150
        const val MAX_FACT_CHARS = 2_000
        const val MAX_FILE_BYTES = 1L * 1024L * 1024L
    }
}
