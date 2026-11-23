package com.twinai.app.core.memory

import java.io.File

/** Local text knowledge base stored on the Warehouse phone. Keyword search only. */
class KnowledgeBase(private val dir: File) {
    data class Hit(val file: String, val snippet: String)
    private val exts = setOf("txt", "md", "pdf", "kt", "java", "py", "js", "ts", "json", "html", "css", "csv", "xml", "yaml", "yml", "sh")

    init { dir.mkdirs() }

    fun save(name: String, text: String): String {
        val safe = name.replace(Regex("[^\\p{L}\\p{Nd}._ -]"), "_").take(80).ifBlank { "note.txt" }
        File(dir, safe).writeText(text.take(500_000))
        return safe
    }

    fun files(): List<String> = dir.listFiles().orEmpty().filter { it.isFile }.map { it.name }.sorted()
    @Synchronized fun read(name: String): String? {
        val safe = name.substringAfterLast('/').substringAfterLast(92.toChar())
        val target = File(dir, safe).canonicalFile
        if (target.parentFile != dir.canonicalFile || !target.isFile || target.length() > 500_000) return null
        return runCatching { target.readText() }.getOrNull()
    }


    @Synchronized fun delete(name: String): Boolean {
        val safe = name.substringAfterLast('/').substringAfterLast(92.toChar())
        val target = File(dir, safe).canonicalFile
        if (target.parentFile != dir.canonicalFile || !target.isFile) return false
        return target.delete()
    }

    @Synchronized fun clear(): Int {
        val files = dir.listFiles().orEmpty().filter { it.isFile }
        var removed = 0
        files.forEach { if (it.delete()) removed++ }
        return removed
    }

    fun search(query: String, limit: Int = 3): List<Hit> {
        val words = query.lowercase().split(Regex("[^\\p{L}\\p{Nd}]+")).filter { it.length >= 3 }.toSet()
        if (words.isEmpty()) return emptyList()
        val scored = ArrayList<Triple<Int, String, String>>()
        for (f in dir.listFiles().orEmpty()) {
            if (!f.isFile || f.extension.lowercase() !in exts || f.length() > 600_000) continue
            val text = runCatching { f.readText() }.getOrNull() ?: continue
            val low = text.lowercase()
            val matched = words.filter { low.contains(it) }
            if (matched.isEmpty()) continue
            val idx = low.indexOf(matched.first()).coerceIn(0, text.length)
            val start = (idx - 200).coerceAtLeast(0)
            scored.add(Triple(matched.size, f.name, text.substring(start, minOf(text.length, start + 700))))
        }
        return scored.sortedByDescending { it.first }.take(limit).map { Hit(it.second, it.third) }
    }
}