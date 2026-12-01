package com.twinai.app.core.memory

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/** Local text knowledge base stored on the Warehouse phone. Keyword search only. */
class KnowledgeBase(private val dir: File) {
    data class Hit(val file: String, val snippet: String)

    private val exts = setOf(
        "txt", "md", "pdf", "kt", "java", "py", "js", "ts", "json",
        "html", "css", "csv", "xml", "yaml", "yml", "sh"
    )

    init {
        check(dir.isDirectory || dir.mkdirs()) { "Не удалось создать каталог базы знаний" }
        check(dir.canonicalFile.toPath().normalize() == dir.absoluteFile.toPath().normalize()) {
            "Каталог базы знаний не должен быть символической ссылкой"
        }
    }

    @Synchronized
    fun save(name: String, text: String): String {
        require(isPlainFileName(name)) { "Недопустимый путь файла" }
        val safe = name.replace(Regex("[^\\p{L}\\p{Nd}._ -]"), "_")
            .take(80).ifBlank { "note.txt" }
        require(text.length <= MAX_FILE_CHARS) { "Текстовый файл базы знаний превышает допустимую длину" }
        val content = text
        val bytes = content.toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_FILE_BYTES) { "Файл базы знаний превышает допустимый размер" }
        val target = safeChild(safe)
        val files = directFiles()
        val existingBytes = files.filter { it.canonicalFile != target.canonicalFile }
            .sumOf { it.length() }
        val existingCount = files.count { it.canonicalFile != target.canonicalFile }
        require(existingCount < MAX_FILES || target.isFile) {
            "Достигнут лимит файлов базы знаний"
        }
        require(existingBytes + bytes.size <= MAX_TOTAL_BYTES) {
            "База знаний превысит допустимый общий размер"
        }

        val tmp = File(dir, ".${safe}.${UUID.randomUUID()}.tmp")
        try {
            tmp.outputStream().buffered().use { output ->
                output.write(bytes)
                output.flush()
            }
            try {
                Files.move(
                    tmp.toPath(), target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            if (tmp.exists()) tmp.delete()
        }
        return safe
    }

    @Synchronized
    fun files(): List<String> = directFiles().take(MAX_FILES).map { it.name }.sorted()

    @Synchronized
    fun read(name: String): String? {
        val target = runCatching { safeChild(name) }.getOrNull() ?: return null
        if (!target.isFile || target.length() > MAX_FILE_BYTES) return null
        return runCatching { target.readText(Charsets.UTF_8) }.getOrNull()
    }

    @Synchronized
    fun delete(name: String): Boolean {
        val target = runCatching { safeChild(name) }.getOrNull() ?: return false
        if (!target.isFile) return false
        return target.delete()
    }

    @Synchronized
    fun clear(): Int {
        val files = directFiles()
        var removed = 0
        files.forEach { if (it.delete()) removed++ }
        return removed
    }

    @Synchronized
    fun search(query: String, limit: Int = 3): List<Hit> {
        val queryTerms = WORD_PATTERN.findAll(normalize(query))
            .map { it.value }.distinct().filterNot { it in STOP_TERMS }
        if (queryTerms.isEmpty()) return emptyList()

        data class Document(val file: String, val content: String, val terms: List<String>, val snippet: String)
        val documents = ArrayList<Document>()
        var scannedBytes = 0L
        for (file in directFiles()) {
            if (file.extension.lowercase() !in exts || file.length() > MAX_SEARCH_FILE_BYTES) continue
            if (scannedBytes + file.length() > MAX_SEARCH_BYTES) break
            scannedBytes += file.length()
            val content = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: continue
            val tokens = WORD_PATTERN.findAll(normalize(content)).map { it.value }.toList()
            if (tokens.none { it in queryTerms }) continue
            val firstMatch = queryTerms.firstNotNullOfOrNull { term ->
                normalize(content).indexOf(term).takeIf { it >= 0 }
            } ?: continue
            val start = (firstMatch - 200).coerceAtLeast(0)
            documents += Document(
                file.name,
                content,
                tokens,
                content.substring(start, minOf(content.length, start + 700))
            )
        }
        if (documents.isEmpty()) return emptyList()

        val averageLength = documents.map { it.terms.size }.average().coerceAtLeast(1.0)
        val idf = queryTerms.associateWith { term ->
            val frequency = documents.count { term in it.terms }
            kotlin.math.ln(1.0 + (documents.size - frequency + 0.5) / (frequency + 0.5))
        }
        return documents.mapNotNull { document ->
            val counts = document.terms.groupingBy { it }.eachCount()
            val matched = queryTerms.filter { it in counts }
            if (matched.isEmpty()) return@mapNotNull null
            val lengthNorm = K1 * (1.0 - B + B * document.terms.size / averageLength)
            val score = matched.sumOf { term ->
                val tf = counts.getValue(term)
                idf.getValue(term) * tf * (K1 + 1.0) / (tf + lengthNorm)
            }
            val phraseBonus = if (normalize(document.content).contains(normalize(query))) 2.0 else 0.0
            Triple(document, score + phraseBonus, document.file)
        }.sortedWith(
            compareByDescending<Triple<Document, Double, String>> { it.second }
                .thenBy { it.third }
        ).take(limit.coerceIn(1, MAX_SEARCH_RESULTS))
            .map { Hit(it.first.file, it.first.snippet) }
    }

    private fun safeChild(name: String): File {
        require(isPlainFileName(name)) { "Недопустимое имя файла" }
        val target = File(dir, name)
        val canonical = target.canonicalFile
        require(canonical.parentFile == dir.canonicalFile) { "Путь выходит за пределы базы знаний" }
        require(target.absoluteFile.toPath().normalize() == canonical.toPath().normalize()) {
            "Символические ссылки в базе знаний запрещены"
        }
        return target
    }

    private fun isPlainFileName(name: String): Boolean =
        name.isNotBlank() && name == File(name).name && '/' !in name && '\\' !in name &&
            name != "." && name != ".."

    private fun directFiles(): List<File> = dir.listFiles().orEmpty()
        .filter { file ->
            if (!file.isFile) return@filter false
            runCatching { safeChild(file.name).canonicalFile == file.canonicalFile }.getOrDefault(false)
        }
        .sortedBy { it.name }

    companion object {
        private const val K1 = 1.2
        private const val B = 0.75
        private val WORD_PATTERN = Regex("[\\p{L}\\p{Nd}]{2,}")
        private val STOP_TERMS = setOf("это", "как", "что", "для", "или", "при", "the", "and", "for", "with", "from")
        private fun normalize(value: String): String = value.lowercase().replace('ё', 'е').trim()

        const val MAX_FILES = 500
        const val MAX_FILE_CHARS = 500_000
        const val MAX_FILE_BYTES = 2L * 1024L * 1024L
        const val MAX_TOTAL_BYTES = 50L * 1024L * 1024L
        private const val MAX_SEARCH_FILE_BYTES = 2L * 1024L * 1024L
        private const val MAX_SEARCH_BYTES = 50L * 1024L * 1024L
        private const val MAX_SEARCH_RESULTS = 50
    }
}
