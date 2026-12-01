package com.twinai.app.core.memory

import com.twinai.app.core.agent.AgentTask
import com.twinai.app.core.agent.TaskStatus
import kotlin.math.ln

/**
 * Retrieves similar completed tasks from TwinAI's existing task journal.
 *
 * This adapts Mika's task-memory retrieval idea without introducing another database,
 * changing the journal format, or replaying previously executed actions.
 */
internal object TaskMemoryRanker {
    private const val K1 = 1.2
    private const val B = 0.75
    private const val MIN_CORPUS = 50.0
    private const val PROMPT_WEIGHT = 2

    private val wordPattern = Regex("[\\p{L}\\p{Nd}]{2,}")
    private val stopTerms = setOf(
        "это", "как", "что", "для", "или", "при", "мне", "мой", "моя", "мои",
        "сделай", "сделать", "пожалуйста", "нужно", "надо", "чтобы", "этот", "эта",
        "the", "and", "for", "with", "from", "that", "this", "you", "your"
    )

    fun rank(tasks: List<AgentTask>, query: String, limit: Int = 3): List<AgentTask> {
        if (tasks.isEmpty() || limit <= 0 || query.isBlank()) return emptyList()
        val completed = tasks.filter { it.status == TaskStatus.SUCCEEDED }
        if (completed.isEmpty()) return emptyList()

        val queryTerms = terms(query).distinct().filterNot { it in stopTerms }
        if (queryTerms.isEmpty()) return emptyList()

        val documents = completed.map { task ->
            val counts = HashMap<String, Int>()
            terms(task.userPrompt).forEach { counts.merge(it, PROMPT_WEIGHT, Int::plus) }
            terms(task.finalSummary.orEmpty()).forEach { counts.merge(it, 1, Int::plus) }
            counts
        }
        val lengths = documents.map { it.values.sum() }
        val averageLength = lengths.average().coerceAtLeast(1.0)
        val corpusSize = maxOf(completed.size.toDouble(), MIN_CORPUS)
        val idf = queryTerms.associateWith { term ->
            val frequency = documents.count { term in it }
            ln(1.0 + (corpusSize - frequency + 0.5) / (frequency + 0.5))
        }
        val normalizedQuery = normalize(query)

        return completed.indices.mapNotNull { index ->
            val document = documents[index]
            val matched = queryTerms.filter { it in document }
            if (matched.isEmpty()) return@mapNotNull null
            val norm = K1 * (1.0 - B + B * lengths[index] / averageLength)
            val score = matched.sumOf { term ->
                val tf = document.getValue(term)
                idf.getValue(term) * tf * (K1 + 1.0) / (tf + norm)
            }
            val phraseBonus = if (normalize(completed[index].userPrompt).contains(normalizedQuery)) 2.0 else 0.0
            Triple(completed[index], score + phraseBonus, completed[index].createdAtEpochMs)
        }.sortedWith(
            compareByDescending<Triple<AgentTask, Double, Long>> { it.second }
                .thenByDescending { it.third }
        ).take(limit).map { it.first }
    }

    private fun terms(value: String): List<String> =
        wordPattern.findAll(normalize(value)).map { it.value }.toList()

    private fun normalize(value: String): String =
        value.lowercase().replace('ё', 'е').trim()
}
