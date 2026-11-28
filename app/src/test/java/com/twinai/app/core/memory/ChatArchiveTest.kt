package com.twinai.app.core.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ChatArchiveTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun appendRecentSearchDeleteAndClearWork() {
        val file = File(temporary.newFolder("archive"), "conversations.json")
        val archive = ChatArchive(file)

        archive.append("chat-1", "user", "Привет, TwinAI")
        archive.append("chat-1", "assistant", "Здравствуйте!")

        assertEquals(2, archive.recent(20).size)
        assertEquals("user", archive.recent(2).first().getString("role"))
        assertEquals(1, archive.search("TwinAI").size)

        val firstId = archive.recent(2).first().getString("id")
        assertTrue(archive.delete(firstId))
        assertFalse(archive.delete(firstId))
        assertEquals(1, archive.clear())
        assertTrue(archive.recent().isEmpty())
    }

    @Test
    fun corruptArchiveIsNotSilentlyReplacedOnAppend() {
        val file = File(temporary.newFolder("corrupt"), "conversations.json")
            .apply { writeText("{not-json") }
        val before = file.readBytes()
        val archive = ChatArchive(file)

        assertThrows(IllegalStateException::class.java) {
            archive.append("chat-1", "user", "new message")
        }
        assertTrue(before.contentEquals(file.readBytes()))
    }

    @Test
    fun oversizedArchiveIsRejectedWithoutModification() {
        val file = File(temporary.newFolder("oversized"), "conversations.json")
            .apply {
                writeText("x".repeat(ChatArchive.MAX_ARCHIVE_BYTES.toInt() + 1))
            }
        val beforeLength = file.length()
        val archive = ChatArchive(file)

        assertThrows(IllegalStateException::class.java) {
            archive.recent()
        }
        assertEquals(beforeLength, file.length())
    }

    @Test
    fun recentAndSearchLimitsAreClamped() {
        val file = File(temporary.newFolder("limits"), "conversations.json")
        val archive = ChatArchive(file)
        repeat(1_005) { archive.append("chat", "user", "common-token item-$it") }

        assertEquals(1_000, archive.recent(Int.MAX_VALUE).size)
        assertEquals(100, archive.search("common-token", Int.MAX_VALUE).size)
        assertEquals(1, archive.recent(Int.MIN_VALUE).size)
    }
}
