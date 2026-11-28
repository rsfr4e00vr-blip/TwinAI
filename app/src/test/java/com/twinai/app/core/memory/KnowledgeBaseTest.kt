package com.twinai.app.core.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class KnowledgeBaseTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun saveReadSearchAndDeleteRemainAvailable() {
        val base = KnowledgeBase(temporary.newFolder("knowledge"))
        val saved = base.save("android-notes.md", "Kotlin Android project notes and build steps")

        assertEquals("android-notes.md", saved)
        assertEquals("Kotlin Android project notes and build steps", base.read(saved))
        assertEquals(1, base.search("Kotlin Android").size)
        assertTrue(base.delete(saved))
        assertNull(base.read(saved))
    }

    @Test
    fun rejectsTraversalAndNestedPaths() {
        val dir = temporary.newFolder("safe-knowledge")
        val base = KnowledgeBase(dir)

        assertThrows(IllegalArgumentException::class.java) {
            base.save("../outside.txt", "must not escape")
        }
        assertNull(base.read("../outside.txt"))
        assertFalse(File(dir.parentFile, "outside.txt").exists())
    }

    @Test
    fun rejectsOversizedUtf8FileBeforeWriting() {
        val dir = temporary.newFolder("utf8-limit")
        val base = KnowledgeBase(dir)
        val tooLarge = "я".repeat((KnowledgeBase.MAX_FILE_BYTES / 2L).toInt() + 1)

        assertThrows(IllegalArgumentException::class.java) {
            base.save("large.txt", tooLarge)
        }
        assertTrue(base.files().isEmpty())
    }

    @Test
    fun enforcesTotalStorageAndFileCountLimits() {
        val dir = temporary.newFolder("storage-limits")
        val base = KnowledgeBase(dir)
        repeat(KnowledgeBase.MAX_FILES) { index ->
            base.save("file-$index.txt", "x")
        }
        assertEquals(KnowledgeBase.MAX_FILES, base.files().size)
        assertThrows(IllegalArgumentException::class.java) {
            base.save("one-too-many.txt", "x")
        }
    }

    @Test
    fun rejectsSymlinkedKnowledgeDirectory() {
        val root = temporary.newFolder("symlink-knowledge")
        val outside = temporary.newFolder("outside-knowledge")
        java.nio.file.Files.createSymbolicLink(File(root, "linked").toPath(), outside.toPath())

        assertThrows(IllegalStateException::class.java) {
            KnowledgeBase(File(root, "linked"))
        }
    }
}
