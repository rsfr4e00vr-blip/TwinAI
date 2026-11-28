package com.twinai.app.core.memory

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class MemoryPersistenceTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun localMemoryCrudAndSearchRemainAvailable() {
        val file = File(temporary.newFolder("local-memory"), "memory.json")
        val memory = LocalMemoryStore(file)
        memory.add("Important project note", "project")
        memory.add("Another saved item", "personal")

        assertEquals(2, memory.list(10).size)
        assertEquals(1, memory.search("project").size)
        assertEquals(1, memory.deleteByTag("project"))
        assertEquals(1, memory.clear())
        assertTrue(memory.list().isEmpty())
    }

    @Test
    fun localMemoryRejectsCorruptionWithoutReplacingOriginal() {
        val file = File(temporary.newFolder("bad-memory"), "memory.json")
            .apply { writeText("[broken") }
        val before = file.readBytes()
        val memory = LocalMemoryStore(file)

        assertThrows(IllegalStateException::class.java) {
            memory.add("new note")
        }
        assertTrue(before.contentEquals(file.readBytes()))
    }

    @Test
    fun skillLibraryUpdatesByNameAndEnforcesCapacity() {
        val file = File(temporary.newFolder("skills"), "skills.json")
        val skills = SkillLibrary(file)
        val id = skills.teach("Build project", "First procedure")
        assertEquals(id, skills.teach("build project", "Updated procedure"))
        assertEquals(1, skills.list().size)
        assertEquals("Updated procedure", skills.list().single().getString("instructions"))

        repeat(SkillLibrary.MAX_SKILLS - 1) { index ->
            skills.teach("Skill $index", "Procedure $index")
        }
        assertEquals(SkillLibrary.MAX_SKILLS, skills.list().size)
        assertThrows(IllegalArgumentException::class.java) {
            skills.teach("One too many", "Must not be dropped")
        }
    }

    @Test
    fun skillImportIsIdempotentAndCorruptionIsPreserved() {
        val file = File(temporary.newFolder("skill-import"), "skills.json")
        val skills = SkillLibrary(file)
        val incoming = JSONObject()
            .put("id", "remote-1")
            .put("name", "Imported")
            .put("instructions", "Do a safe operation")
        assertTrue(skills.importSkill(incoming))
        assertFalse(skills.importSkill(incoming))

        file.writeText("{broken")
        val before = file.readBytes()
        assertThrows(IllegalStateException::class.java) {
            skills.teach("New", "Content")
        }
        assertTrue(before.contentEquals(file.readBytes()))
    }

    @Test
    fun profileMergesFactsAndKeepsIdentityOnBlankImport() {
        val file = File(temporary.newFolder("profile"), "user_profile.json")
        val profile = UserProfile(file)
        profile.setIdentity("Alex", "на вы")
        assertEquals(1, profile.mergeFrom("", "", listOf("work" to "Uses Android Kotlin")))
        assertEquals("Alex", profile.identity().first)
        assertEquals(1, profile.facts().size)
        assertEquals(0, profile.mergeFrom("", "", listOf("work" to "Uses Android Kotlin")))
        assertTrue(profile.promptBlock().contains("Uses Android Kotlin"))
    }

    @Test
    fun profileCorruptionFailsClosedAndPreservesSourceFile() {
        val file = File(temporary.newFolder("bad-profile"), "user_profile.json")
            .apply { writeText("{invalid") }
        val before = file.readBytes()
        val profile = UserProfile(file)

        assertThrows(IllegalStateException::class.java) {
            profile.addFact("Do not overwrite profile")
        }
        assertTrue(before.contentEquals(file.readBytes()))
    }
}
