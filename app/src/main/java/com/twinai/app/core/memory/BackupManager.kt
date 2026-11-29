package com.twinai.app.core.memory

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Bounded backup/restore for app-private memory and knowledge directories. */
class BackupManager(
    private val root: File,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val maxTotalBytes: Long = DEFAULT_MAX_TOTAL_BYTES,
    private val maxEntryBytes: Long = DEFAULT_MAX_ENTRY_BYTES
) {
    private val dir = File(root, "backups")

    init {
        check(root.isDirectory || root.mkdirs()) { "Не удалось создать хранилище резервных копий" }
        check(root.canonicalFile.toPath().normalize() == root.absoluteFile.toPath().normalize()) {
            "Корневой каталог резервных копий не должен быть символической ссылкой"
        }
        check(dir.isDirectory || dir.mkdirs()) { "Не удалось создать каталог резервных копий" }
        check(dir.canonicalFile.toPath().normalize() == dir.absoluteFile.toPath().normalize()) {
            "Каталог резервных копий не должен быть символической ссылкой"
        }
        require(maxEntries in 1..10_000)
        require(maxTotalBytes in 1..1_073_741_824L)
        require(maxEntryBytes in 1..maxTotalBytes)
    }

    @Synchronized
    fun create(): File {
        check(dir.isDirectory || dir.mkdirs()) { "Не удалось создать папку резервных копий" }
        val stamp = System.currentTimeMillis()
        val nonce = UUID.randomUUID().toString()
        val out = File(dir, "backup-$stamp-$nonce.zip")
        val tmp = File(dir, ".backup-$stamp-$nonce.tmp")
        var entries = 0
        var total = 0L
        try {
            ZipOutputStream(FileOutputStream(tmp)).use { zip ->
                for (sub in BACKUP_DIRS) {
                    val source = File(root, sub)
                    if (!source.exists()) continue
                    val canonicalRoot = source.canonicalFile
                    require(canonicalRoot.toPath().normalize() == source.absoluteFile.toPath().normalize()) {
                        "Каталог $sub является символической ссылкой"
                    }
                    source.walkTopDown().forEach { file ->
                        if (!file.isFile) return@forEach
                        val canonical = file.canonicalFile
                        require(canonical.path.startsWith(canonicalRoot.path + File.separator)) {
                            "Файл выходит за пределы $sub"
                        }
                        val length = file.length()
                        require(length <= maxEntryBytes) { "Файл слишком большой: ${file.name}" }
                        entries++
                        require(entries <= maxEntries) { "Слишком много файлов для резервной копии" }
                        total += length
                        require(total <= maxTotalBytes) { "Резервная копия превышает допустимый размер" }
                        val name = file.relativeTo(root).path.replace(File.separatorChar, '/')
                        require(isAllowedEntry(name)) { "Недопустимое имя файла в резервной копии" }
                        zip.putNextEntry(ZipEntry(name))
                        FileInputStream(file).use { input ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            var copied = 0L
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                copied += read
                                require(copied <= maxEntryBytes && copied <= length + 1L) {
                                    "Файл изменился во время резервного копирования"
                                }
                                zip.write(buffer, 0, read)
                            }
                        }
                        zip.closeEntry()
                    }
                }
            }
            check(tmp.length() <= maxTotalBytes) { "Архив превысил допустимый размер" }
            try {
                Files.move(tmp.toPath(), out.toPath(), StandardCopyOption.ATOMIC_MOVE)
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), out.toPath())
            }
        } catch (error: Exception) {
            tmp.delete()
            out.delete()
            throw error
        }

        dir.listFiles().orEmpty()
            .filter { it.isFile && it.extension == "zip" && it != out }
            .sortedByDescending { it.lastModified() }
            .drop(KEEP_BACKUPS - 1)
            .forEach { it.delete() }
        return out
    }

    fun latest(): File? = dir.listFiles().orEmpty()
        .filter { it.isFile && it.extension == "zip" }
        .maxByOrNull { it.lastModified() }

    /** Returns restored file count, or -1 when no backup exists. */
    @Synchronized
    fun restoreLatest(): Int {
        val zip = latest() ?: return -1
        require(zip.canonicalFile.parentFile == dir.canonicalFile) { "Архив находится вне каталога резервных копий" }

        // Validate the complete archive before touching live data. A malformed late
        // entry must never leave earlier files partially restored.
        preflightArchive(zip)

        val base = root.canonicalFile.path + File.separator
        val seen = HashSet<String>()
        var count = 0
        var entryCount = 0
        var total = 0L

        ZipInputStream(FileInputStream(zip)).use { zin ->
            var entry = zin.nextEntry
            while (entry != null) {
                val name = entry.name
                val normalizedName = if (entry.isDirectory) name.removeSuffix("/") else name
                val allowed = isAllowedEntry(normalizedName) ||
                    (entry.isDirectory && normalizedName in BACKUP_DIRS)
                require(allowed) { "Архив содержит недопустимый путь" }
                require(seen.add(normalizedName)) { "Архив содержит повторяющийся путь" }
                entryCount++
                require(entryCount <= maxEntries) { "В архиве слишком много элементов" }
                if (!entry.isDirectory) {
                    count++
                    val target = File(root.canonicalFile, name).canonicalFile
                    require(target.path.startsWith(base)) { "Путь архива выходит за пределы хранилища" }
                    val parent = target.parentFile ?: error("Некорректный путь восстановления")
                    require(parent.mkdirs() || parent.isDirectory) { "Не удалось создать каталог восстановления" }
                    require(parent.canonicalFile.toPath().normalize() == parent.absoluteFile.toPath().normalize()) {
                        "Путь восстановления содержит символическую ссылку"
                    }
                    val staged = File(parent, ".${target.name}.${UUID.randomUUID()}.restore")
                    try {
                        var copied = 0L
                        FileOutputStream(staged).use { output ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            while (true) {
                                val read = zin.read(buffer)
                                if (read < 0) break
                                copied += read
                                total += read
                                require(copied <= maxEntryBytes) { "Файл в архиве слишком большой" }
                                require(total <= maxTotalBytes) { "Распакованный архив слишком большой" }
                                output.write(buffer, 0, read)
                            }
                        }
                        try {
                            Files.move(staged.toPath(), target.toPath(),
                                StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                        } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                            Files.move(staged.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                        }
                    } finally {
                        staged.delete()
                    }
                }
                zin.closeEntry()
                entry = zin.nextEntry
            }
        }
        return count
    }

    /**
     * Fully reads and validates every ZIP entry without writing to the live data tree.
     * This catches late traversal entries, duplicate names, CRC/read failures and
     * expanded-size violations before restoreLatest starts replacing any file.
     */
    private fun preflightArchive(archive: File) {
        val base = root.canonicalFile.path + File.separator
        val seen = HashSet<String>()
        var entryCount = 0
        var total = 0L
        val archivedFiles = HashSet<String>()

        ZipInputStream(FileInputStream(archive)).use { zin ->
            var entry = zin.nextEntry
            while (entry != null) {
                val name = entry.name
                val normalizedName = if (entry.isDirectory) name.removeSuffix("/") else name
                val allowed = isAllowedEntry(normalizedName) ||
                    (entry.isDirectory && normalizedName in BACKUP_DIRS)
                require(allowed) { "Архив содержит недопустимый путь" }
                require(seen.add(normalizedName)) { "Архив содержит повторяющийся путь" }
                val pathParts = normalizedName.split('/')
                for (index in 1 until pathParts.size) {
                    val ancestorName = pathParts.take(index).joinToString("/")
                    require(ancestorName !in archivedFiles) {
                        "Файл архива одновременно используется как каталог"
                    }
                }
                if (!entry.isDirectory) {
                    require(seen.none { it.startsWith("$normalizedName/") }) {
                        "Файл архива конфликтует с вложенным путём"
                    }
                    archivedFiles += normalizedName
                }
                entryCount++
                require(entryCount <= maxEntries) { "В архиве слишком много элементов" }

                val target = File(root.canonicalFile, normalizedName).canonicalFile
                require(target.path.startsWith(base)) { "Путь архива выходит за пределы хранилища" }
                val lexicalTarget = File(root.canonicalFile, normalizedName).absoluteFile
                require(target.toPath().normalize() == lexicalTarget.toPath().normalize()) {
                    "Путь восстановления содержит символическую ссылку"
                }
                if (entry.isDirectory) {
                    require(!target.exists() || target.isDirectory) {
                        "Каталог архива конфликтует с существующим файлом"
                    }
                } else {
                    require(!target.exists() || target.isFile) {
                        "Файл архива конфликтует с существующим каталогом"
                    }
                }

                var ancestor = lexicalTarget.parentFile
                while (ancestor != null && ancestor.toPath().normalize().startsWith(root.canonicalFile.toPath())) {
                    if (ancestor.exists()) {
                        require(ancestor.canonicalFile.toPath().normalize() == ancestor.absoluteFile.toPath().normalize()) {
                            "Путь восстановления содержит символическую ссылку"
                        }
                        require(ancestor.isDirectory) {
                            "Родительский путь восстановления не является каталогом"
                        }
                    }
                    if (ancestor == root.canonicalFile) break
                    ancestor = ancestor.parentFile
                }

                // Drain every entry during preflight. ZIP directory entries should
                // never carry payload; otherwise they could bypass expanded-size
                // accounting because restore does not materialize directory bytes.
                var copied = 0L
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val read = zin.read(buffer)
                    if (read < 0) break
                    require(!entry.isDirectory) { "Запись каталога в архиве содержит данные" }
                    copied += read
                    total += read
                    require(copied <= maxEntryBytes) { "Файл в архиве слишком большой" }
                    require(total <= maxTotalBytes) { "Распакованный архив слишком большой" }
                }
                zin.closeEntry()
                entry = zin.nextEntry
            }
        }
    }

    private fun isAllowedEntry(name: String): Boolean {
        if (name.isBlank() || name.startsWith('/') || '\\' in name || '\u0000' in name) return false
        if (name.split('/').any { it.isBlank() || it == "." || it == ".." }) return false
        return name.substringBefore('/') in BACKUP_DIRS && name.contains('/')
    }

    companion object {
        private val BACKUP_DIRS = setOf("memory", "knowledge")
        private const val KEEP_BACKUPS = 5
        const val DEFAULT_MAX_ENTRIES = 1_000
        const val DEFAULT_MAX_TOTAL_BYTES = 100L * 1024L * 1024L
        const val DEFAULT_MAX_ENTRY_BYTES = 10L * 1024L * 1024L
    }
}
