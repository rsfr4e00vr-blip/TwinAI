package com.twinai.app.core.memory

import kotlin.math.ln

/**
 * Small on-device lexical memory index based on BM25.
 *
 * It indexes the existing note text and tag in memory; no schema migration, embedding model,
 * network request, or change to the Warehouse sync format is required.
 */
internal object MemorySearchRanker {
    private const val K1 = 1.2
    private const val B = 0.75
    private const val MIN_CORPUS = 50.0
    private const val TAG_TERM_WEIGHT = 2

    private val stopTerms = setOf(
        "это", "как", "что", "для", "или", "при", "над", "под", "мне", "мой", "моя",
        "мои", "тебе", "его", "ее", "они", "она", "оно", "был", "была", "были",
        "the", "and", "for", "with", "from", "that", "this", "you", "your"
    )
    private val wordPattern = Regex("[\\p{L}\\p{Nd}]{2,}")

    fun rank(notes: List<MemoryNote>, query: String, limit: Int): List<MemoryNote> {
        if (notes.isEmpty() || limit <= 0) return emptyList()
        val queryTerms = terms(query).distinct().filterNot { it in stopTerms }
        if (queryTerms.isEmpty()) return emptyList()

        val documents = notes.map { note ->
            val counts = HashMap<String, Int>()
            terms(note.text).forEach { counts.merge(it, 1, Int::plus) }
            terms(note.tag).forEach { counts.merge(it, TAG_TERM_WEIGHT, Int::plus) }
            counts
        }
        val lengths = documents.map { doc -> doc.values.sum() }
        val averageLength = lengths.average().coerceAtLeast(1.0)
        val corpusSize = maxOf(notes.size.toDouble(), MIN_CORPUS)
        val documentFrequency = queryTerms.associateWith { term ->
            documents.count { term in it }
        }
        val inverseFrequency = documentFrequency.mapValues { (_, frequency) ->
            ln(1.0 + (corpusSize - frequency + 0.5) / (frequency + 0.5))
        }
        val normalizedQuery = normalize(query)

        return notes.indices.mapNotNull { index ->
            val doc = documents[index]
            val matched = queryTerms.filter { it in doc }
            if (matched.isEmpty()) return@mapNotNull null
            val norm = K1 * (1.0 - B + B * lengths[index] / averageLength)
            val bm25 = matched.sumOf { term ->
                val tf = doc.getValue(term)
                inverseFrequency.getValue(term) * tf * (K1 + 1.0) / (tf + norm)
            }
            val phraseBonus = if (normalizedQuery.isNotBlank() &&
                normalize(notes[index].text).contains(normalizedQuery)) 2.0 else 0.0
            val tagBonus = if (matched.any { it in terms(notes[index].tag) }) 1.0 else 0.0
            Triple(notes[index], bm25 + phraseBonus + tagBonus, notes[index].createdAt)
        }.sortedWith(
            compareByDescending<Triple<MemoryNote, Double, Long>> { it.second }
                .thenByDescending { it.third }
        ).take(limit).map { it.first }
    }

    private fun terms(value: String): List<String> =
        wordPattern.findAll(normalize(value)).map { it.value }.toList()

    private fun normalize(value: String): String =
        value.lowercase().replace('ё', 'е').trim()
}
