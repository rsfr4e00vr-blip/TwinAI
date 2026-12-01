package com.twinai.app.core.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupManagerTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun createsAndRestoresMemoryAndKnowledgeFiles() {
        val root = temporary.newFolder("warehouse")
        val memory = File(root, "memory/notes.json").apply {
            parentFile!!.mkdirs()
            writeText("memory-data")
        }
        val knowledge = File(root, "knowledge/readme.md").apply {
            parentFile!!.mkdirs()
            writeText("knowledge-data")
        }
        val manager = BackupManager(root)

        val archive = manager.create()
        memory.delete()
        knowledge.delete()

        assertEquals(2, manager.restoreLatest())
        assertEquals("memory-data", memory.readText())
        assertEquals("knowledge-data", knowledge.readText())
        assertTrue(archive.isFile)
    }

    @Test
    fun rejectsZipSlipEntryAndDoesNotWriteOutsideRoot() {
        val root = temporary.newFolder("zip-slip-root")
        val outside = File(root.parentFile, "escaped-backup.txt")
        val backups = File(root, "backups").apply { mkdirs() }
        writeZip(File(backups, "backup-malicious.zip"), "../escaped-backup.txt" to "owned")
        val manager = BackupManager(root)

        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            manager.restoreLatest()
        }
        assertFalse(outside.exists())
    }

    @Test
    fun validatesEntireArchiveBeforeReplacingAnyExistingFile() {
        val root = temporary.newFolder("preflight-restore")
        val existing = File(root, "memory/keep.txt").apply {
            parentFile!!.mkdirs()
            writeText("original")
        }
        val backups = File(root, "backups").apply { mkdirs() }
        writeZip(
            File(backups, "backup-late-malformed.zip"),
            "memory/keep.txt" to "replacement",
            "memory/../escaped.txt" to "must-not-write"
        )
        val manager = BackupManager(root)

        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            manager.restoreLatest()
        }
        assertEquals("original", existing.readText())
        assertFalse(File(root, "escaped.txt").exists())
    }

    @Test
    fun rejectsFileAndDescendantPathCollisionBeforeApplyingEarlierEntries() {
        val root = temporary.newFolder("archive-prefix-conflict")
        val existing = File(root, "memory/keep.txt").apply {
            parentFile!!.mkdirs()
            writeText("original")
        }
        val backups = File(root, "backups").apply { mkdirs() }
        writeZip(
            File(backups, "backup-prefix-conflict.zip"),
            "memory/keep.txt" to "replacement",
            "memory/tree" to "file",
            "memory/tree/child.txt" to "child"
        )
        val manager = BackupManager(root)

        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            manager.restoreLatest()
        }
        assertEquals("original", existing.readText())
        assertFalse(File(root, "memory/tree").exists())
    }

    @Test
    fun enforcesMaximumEntryCountDuringRestore() {
        val root = temporary.newFolder("entry-limit")
        val backups = File(root, "backups").apply { mkdirs() }
        writeZip(File(backups, "backup-many.zip"),
            "memory/one.txt" to "1",
            "knowledge/two.txt" to "2")
        val manager = BackupManager(root, maxEntries = 1, maxTotalBytes = 100, maxEntryBytes = 100)

        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            manager.restoreLatest()
        }
    }

    @Test
    fun enforcesExpandedSizeDuringRestore() {
        val root = temporary.newFolder("expanded-limit")
        val backups = File(root, "backups").apply { mkdirs() }
        writeZip(File(backups, "backup-large.zip"), "memory/large.txt" to "x".repeat(200))
        val manager = BackupManager(root, maxEntries = 10, maxTotalBytes = 100, maxEntryBytes = 50)

        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            manager.restoreLatest()
        }
        assertFalse(File(root, "memory/large.txt").exists())
    }

    @Test
    fun rejectsDirectoryEntriesThatContainHiddenPayload() {
        val root = temporary.newFolder("directory-payload")
        val existing = File(root, "memory/keep.txt").apply {
            parentFile!!.mkdirs()
            writeText("original")
        }
        val backups = File(root, "backups").apply { mkdirs() }
        ZipOutputStream(File(backups, "backup-directory-payload.zip").outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("memory/"))
            zip.write("hidden-payload".toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        val manager = BackupManager(root)

        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            manager.restoreLatest()
        }
        assertEquals("original", existing.readText())
    }

    @Test
    fun rejectsRestoreWhenExistingParentIsAFile() {
        val root = temporary.newFolder("restore-parent-conflict")
        val conflictingParent = File(root, "memory").apply { writeText("keep-me") }
        val backups = File(root, "backups").apply { mkdirs() }
        writeZip(File(backups, "backup-parent-conflict.zip"), "memory/new.txt" to "replacement")
        val manager = BackupManager(root)

        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            manager.restoreLatest()
        }
        assertEquals("keep-me", conflictingParent.readText())
    }

    @Test
    fun rejectsSymlinkedBackupSourceDirectory() {
        val root = temporary.newFolder("symlink-source-root")
        val outside = temporary.newFolder("outside-memory")
        File(outside, "private.txt").writeText("must not be included")
        java.nio.file.Files.createSymbolicLink(File(root, "memory").toPath(), outside.toPath())
        val manager = BackupManager(root)

        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            manager.create()
        }
        assertTrue(File(root, "backups").listFiles().orEmpty().none { it.extension == "zip" })
    }

    @Test
    fun rejectsOversizedFileBeforeCreatingBackup() {
        val root = temporary.newFolder("source-limit")
        File(root, "memory").mkdirs()
        File(root, "memory/large.bin").writeText("x".repeat(100))
        val manager = BackupManager(root, maxEntries = 10, maxTotalBytes = 100, maxEntryBytes = 10)

        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            manager.create()
        }
        assertTrue(File(root, "backups").listFiles().orEmpty().none { it.extension == "zip" })
    }

    @Test
    fun rejectsZipSlipDirectoryEntry() {
        val root = temporary.newFolder("zip-slip-directory")
        val backups = File(root, "backups").apply { mkdirs() }
        val outside = File(root.parentFile, "escaped-directory")
        writeZip(File(backups, "backup-directory.zip"), "../escaped-directory/" to "")
        val manager = BackupManager(root)

        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            manager.restoreLatest()
        }
        assertFalse(outside.exists())
    }

    @Test
    fun countsDirectoryEntriesTowardArchiveLimit() {
        val root = temporary.newFolder("directory-entry-limit")
        val backups = File(root, "backups").apply { mkdirs() }
        writeZip(File(backups, "backup-directories.zip"),
            "memory/" to "",
            "memory/one.txt" to "1")
        val manager = BackupManager(root, maxEntries = 1, maxTotalBytes = 100, maxEntryBytes = 100)

        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            manager.restoreLatest()
        }
        assertFalse(File(root, "memory/one.txt").exists())
    }

    @Test
    fun rejectsSymlinkedBackupRoot() {
        val outside = temporary.newFolder("outside-backup-root")
        val link = File(temporary.root, "linked-backup-root")
        java.nio.file.Files.createSymbolicLink(link.toPath(), outside.toPath())

        org.junit.Assert.assertThrows(IllegalStateException::class.java) {
            BackupManager(link)
        }
    }

    private fun writeZip(file: File, vararg entries: Pair<String, String>) {
        ZipOutputStream(file.outputStream()).use { zip ->
            entries.forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
    }
}
