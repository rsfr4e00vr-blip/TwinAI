package com.twinai.app.core.memory

import org.json.JSONObject
import kotlin.math.ln

/**
 * On-device BM25 ranking for the existing skill records.
 *
 * Names and tags receive more weight than instruction bodies. The source JSON objects are
 * returned unchanged, so this search layer does not alter Warehouse sync or saved skill data.
 */
internal object SkillSearchRanker {
    private const val K1 = 1.2
    private const val B = 0.75
    private const val NAME_WEIGHT = 3
    private const val TAG_WEIGHT = 2
    private val wordPattern = Regex("[\\p{L}\\p{Nd}]{2,}")
    private val russianInflectionSuffixes = listOf(
        "иями", "ями", "ами", "ого", "ему", "ому", "ее", "ие", "ые", "ое",
        "ей", "ий", "ый", "ой", "ая", "яя", "ую", "юю", "ам", "ям", "ах",
        "ях", "ов", "ев", "ом", "ем", "а", "я", "ы", "и", "е", "у", "ю", "о"
    )
    private val stopTerms = setOf(
        "это", "как", "что", "для", "или", "при", "мне", "мой", "моя", "мои",
        "the", "and", "for", "with", "from", "that", "this", "you", "your"
    )

    fun rank(skills: List<JSONObject>, query: String, limit: Int): List<JSONObject> {
        if (skills.isEmpty() || limit <= 0) return emptyList()
        val queryTerms = terms(query).distinct().filterNot { it in stopTerms }
        if (queryTerms.isEmpty()) return emptyList()

        val documents = skills.map { skill ->
            val counts = HashMap<String, Int>()
            terms(skill.optString("instructions")).forEach { counts.merge(it, 1, Int::plus) }
            terms(skill.optString("name")).forEach { counts.merge(it, NAME_WEIGHT, Int::plus) }
            terms(skill.optString("tags")).forEach { counts.merge(it, TAG_WEIGHT, Int::plus) }
            counts
        }
        val lengths = documents.map { it.values.sum() }
        val averageLength = lengths.average().coerceAtLeast(1.0)
        val corpusSize = skills.size.toDouble()
        val idf = queryTerms.associateWith { term ->
            val frequency = documents.count { term in it }
            ln(1.0 + (corpusSize - frequency + 0.5) / (frequency + 0.5))
        }
        val normalizedQuery = normalize(query)

        return skills.indices.mapNotNull { index ->
            val document = documents[index]
            val matched = queryTerms.filter { it in document }
            if (matched.isEmpty()) return@mapNotNull null
            val norm = K1 * (1.0 - B + B * lengths[index] / averageLength)
            val score = matched.sumOf { term ->
                val tf = document.getValue(term)
                idf.getValue(term) * tf * (K1 + 1.0) / (tf + norm)
            }
            val phraseBonus = if (normalizedQuery.isNotBlank() &&
                normalize(skills[index].optString("name") + " " + skills[index].optString("tags"))
                    .contains(normalizedQuery)) 2.0 else 0.0
            val updatedAt = skills[index].optLong("updatedAt", 0L)
            Triple(skills[index], score + phraseBonus, updatedAt)
        }.sortedWith(
            compareByDescending<Triple<JSONObject, Double, Long>> { it.second }
                .thenByDescending { it.third }
        ).take(limit).map { it.first }
    }

    private fun terms(value: String): List<String> =
        wordPattern.findAll(normalize(value)).map { stemRussian(it.value) }.toList()

    /**
     * Small conservative suffix normalizer: it handles common Russian case/number endings
     * (e.g. "склада" -> "склад") without changing the stored text or returned JSON.
     */
    private fun stemRussian(token: String): String {
        if (token.length < 5 || token.any { it !in 'а'..'я' }) return token
        val suffix = russianInflectionSuffixes.firstOrNull { token.endsWith(it) } ?: return token
        val stem = token.dropLast(suffix.length)
        return if (stem.length >= 3) stem else token
    }

    private fun normalize(value: String): String =
        value.lowercase().replace('ё', 'е').trim()
}
