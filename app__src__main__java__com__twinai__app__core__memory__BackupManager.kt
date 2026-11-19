package com.twinai.app.core.memory

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Backs up memory + knowledge into app-private zips on the Warehouse phone (keeps the 5 newest). */
class BackupManager(private val root: File) {
    private val dir = File(root, "backups").apply { mkdirs() }

    fun create(): File {
        val out = File(dir, "backup-${System.currentTimeMillis()}.zip")
        ZipOutputStream(out.outputStream()).use { zip ->
            for (sub in listOf("memory", "knowledge")) {
                File(root, sub).walkTopDown().filter { it.isFile }.forEach { f ->
                    zip.putNextEntry(ZipEntry(f.relativeTo(root).path.replace(File.separatorChar, '/')))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
        dir.listFiles().orEmpty().filter { it.extension == "zip" }.sortedByDescending { it.lastModified() }.drop(5).forEach { it.delete() }
        return out
    }

    fun latest(): File? = dir.listFiles().orEmpty().filter { it.extension == "zip" }.maxByOrNull { it.lastModified() }

    /** Returns restored file count, or -1 when no backup exists. Guards against path traversal. */
    fun restoreLatest(): Int {
        val zip = latest() ?: return -1
        val base = root.canonicalPath + File.separator
        var count = 0
        ZipInputStream(zip.inputStream()).use { zin ->
            var e = zin.nextEntry
            while (e != null) {
                val target = File(root, e.name).canonicalFile
                val allowed = e.name.startsWith("memory/") || e.name.startsWith("knowledge/")
                if (!e.isDirectory && allowed && target.path.startsWith(base)) {
                    target.parentFile?.mkdirs()
                    target.outputStream().use { zin.copyTo(it) }
                    count++
                }
                e = zin.nextEntry
            }
        }
        return count
    }
}
