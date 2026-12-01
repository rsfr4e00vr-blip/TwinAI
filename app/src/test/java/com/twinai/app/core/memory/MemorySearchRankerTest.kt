package com.twinai.app.core.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemorySearchRankerTest {
    @Test
    fun ranksNotesByQueryRelevanceInsteadOfRawWordCount() {
        val relevant = MemoryNote("1", 100L, "project", "Kotlin Android project uses Gradle")
        val unrelated = MemoryNote("2", 200L, "personal", "Android battery health and background apps")
        val result = MemorySearchRanker.rank(
            notes = listOf(unrelated, relevant),
            query = "Kotlin Gradle project",
            limit = 5
        )

        assertEquals("1", result.first().id)
    }

    @Test
    fun phraseAndTagMatchesImproveRetrieval() {
        val exact = MemoryNote("exact", 10L, "preferences", "Люблю крепкий кофе без сахара")
        val broad = MemoryNote("broad", 20L, "напитки", "Кофе и чай")
        val warehouse = MemoryNote("warehouse", 30L, "warehouse", "Склад хранит резервные копии")
        val result = MemorySearchRanker.rank(
            notes = listOf(broad, warehouse, exact),
            query = "крепкий кофе",
            limit = 5
        )

        assertEquals("exact", result.first().id)
        assertTrue(result.any { it.id == "broad" })
    }

    @Test
    fun blankOrStopWordOnlyQueryReturnsNoResults() {
        val notes = listOf(MemoryNote("1", 1L, "note", "Текст заметки"))
        assertTrue(MemorySearchRanker.rank(notes, "   ", 5).isEmpty())
        assertTrue(MemorySearchRanker.rank(notes, "это как для", 5).isEmpty())
    }

    @Test
    fun preservesExistingMemoryNoteSchema() {
        val note = MemoryNote("id", 123L, "project", "TwinAI Warehouse")
        assertEquals(note, MemorySearchRanker.rank(listOf(note), "Warehouse", 5).single())
    }
}
