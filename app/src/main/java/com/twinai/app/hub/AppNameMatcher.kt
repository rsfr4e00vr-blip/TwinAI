package com.twinai.app.hub

/**
 * Conservative launcher-name resolver. It tolerates small speech/transcription
 * mistakes, but refuses ambiguous matches instead of launching an arbitrary app.
 */
internal object AppNameMatcher {
    data class Candidate(val label: String, val packageName: String)

    fun find(requested: String, candidates: List<Candidate>): Candidate? {
        val query = normalize(requested)
        if (query.length < 2) return null
        val unique = candidates.distinctBy { it.packageName }
        val exact = unique.filter {
            val label = normalize(it.label)
            label == query || transliterate(label) == query || label == transliterate(query)
        }
        if (exact.size == 1) return exact.single()
        if (exact.size > 1) return null

        val partial = unique.filter {
            val label = normalize(it.label)
            label.contains(query) || query.contains(label) ||
                transliterate(label).contains(query) || label.contains(transliterate(query))
        }
        if (partial.size == 1) return partial.single()
        if (partial.size > 1) return null

        val q = transliterate(query)
        val ranked = unique.mapNotNull { candidate ->
            val label = transliterate(normalize(candidate.label))
            val distance = levenshtein(q, label)
            val allowed = when {
                minOf(q.length, label.length) <= 4 -> 1
                minOf(q.length, label.length) <= 8 -> 2
                else -> 3
            }
            if (distance <= allowed) candidate to distance else null
        }.sortedBy { it.second }
        if (ranked.isEmpty()) return null
        val bestDistance = ranked.first().second
        return ranked.filter { it.second == bestDistance }.singleOrNull()?.first
    }

    private fun normalize(value: String): String = value.lowercase()
        .replace('ё', 'е')
        .filter { it.isLetterOrDigit() }

    private fun transliterate(value: String): String {
        val map = mapOf(
            'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e",
            'ж' to "zh", 'з' to "z", 'и' to "i", 'й' to "i", 'к' to "k", 'л' to "l",
            'м' to "m", 'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r", 'с' to "s",
            'т' to "t", 'у' to "u", 'ф' to "f", 'х' to "h", 'ц' to "ts", 'ч' to "ch",
            'ш' to "sh", 'щ' to "shch", 'ъ' to "", 'ы' to "y", 'ь' to "", 'э' to "e",
            'ю' to "yu", 'я' to "ya"
        )
        return buildString { value.forEach { append(map[it] ?: it.toString()) } }
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var previous = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val current = IntArray(b.length + 1)
            current[0] = i + 1
            for (j in b.indices) {
                val cost = if (a[i] == b[j]) 0 else 1
                current[j + 1] = minOf(current[j] + 1, previous[j + 1] + 1, previous[j] + cost)
            }
            previous = current
        }
        return previous[b.length]
    }
}
