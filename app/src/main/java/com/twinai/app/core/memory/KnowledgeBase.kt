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
        val words = query.lowercase()
            .split(Regex("[^\\p{L}\\p{Nd}]+"))
            .filter { it.length >= 3 }
            .toSet()
        if (words.isEmpty()) return emptyList()

        val scored = ArrayList<Triple<Int, String, String>>()
        var scannedBytes = 0L
        for (file in directFiles()) {
            if (file.extension.lowercase() !in exts || file.length() > MAX_SEARCH_FILE_BYTES) continue
            if (scannedBytes + file.length() > MAX_SEARCH_BYTES) break
            scannedBytes += file.length()
            val content = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: continue
            val lower = content.lowercase()
            val matched = words.filter { lower.contains(it) }
            if (matched.isEmpty()) continue
            val index = lower.indexOf(matched.first()).coerceIn(0, content.length)
            val start = (index - 200).coerceAtLeast(0)
            scored.add(
                Triple(
                    matched.size, file.name,
                    content.substring(start, minOf(content.length, start + 700))
                )
            )
        }
        return scored.sortedByDescending { it.first }
            .take(limit.coerceIn(1, MAX_SEARCH_RESULTS))
            .map { Hit(it.second, it.third) }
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
        name.isNotBlank() && name == File(name).name && '/' !in name && '\\\\' !in name &&
            name != "." && name != ".."

    private fun directFiles(): List<File> = dir.listFiles().orEmpty()
        .filter { file ->
            if (!file.isFile) return@filter false
            runCatching { safeChild(file.name).canonicalFile == file.canonicalFile }.getOrDefault(false)
        }
        .sortedBy { it.name }

    companion object {
        const val MAX_FILES = 500
        const val MAX_FILE_CHARS = 500_000
        const val MAX_FILE_BYTES = 2L * 1024L * 1024L
        const val MAX_TOTAL_BYTES = 50L * 1024L * 1024L
        private const val MAX_SEARCH_FILE_BYTES = 2L * 1024L * 1024L
        private const val MAX_SEARCH_BYTES = 50L * 1024L * 1024L
        private const val MAX_SEARCH_RESULTS = 50
    }
}
