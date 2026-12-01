package com.twinai.app.core.memory

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillSearchRankerTest {
    @Test
    fun ranksNameAndTagMatchesAboveIncidentalInstructionMatches() {
        val incidental = JSONObject()
            .put("name", "Общие настройки")
            .put("tags", "телефон")
            .put("instructions", "Открой экран и проверь Bluetooth соединение")
            .put("updatedAt", 300L)
        val relevant = JSONObject()
            .put("name", "Подключение Bluetooth")
            .put("tags", "сеть устройство")
            .put("instructions", "Проверь состояние соединения и сообщи результат")
            .put("updatedAt", 100L)

        val result = SkillSearchRanker.rank(
            skills = listOf(incidental, relevant),
            query = "Bluetooth подключение",
            limit = 5
        )

        assertEquals("Подключение Bluetooth", result.first().optString("name"))
    }

    @Test
    fun exactNameAndTagPhraseImprovesRanking() {
        val generic = JSONObject()
            .put("name", "Настройки")
            .put("tags", "android")
            .put("instructions", "Открой приложение и найди нужный раздел")
        val exact = JSONObject()
            .put("name", "Резервная копия")
            .put("tags", "backup экспорт")
            .put("instructions", "Создай резервную копию данных")
        val result = SkillSearchRanker.rank(
            listOf(generic, exact),
            "резервная копия",
            5
        )

        assertEquals("Резервная копия", result.first().optString("name"))
    }

    @Test
    fun blankAndStopWordOnlyQueriesReturnNoSkills() {
        val skill = JSONObject().put("name", "Тест").put("instructions", "Проверка")
        assertTrue(SkillSearchRanker.rank(listOf(skill), " ", 5).isEmpty())
        assertTrue(SkillSearchRanker.rank(listOf(skill), "это как для", 5).isEmpty())
    }

    @Test
    fun doesNotRewriteSavedSkillJson() {
        val skill = JSONObject()
            .put("id", "skill-1")
            .put("name", "Проверка склада")
            .put("instructions", "Проверь связь")
            .put("tags", "warehouse")
            .put("updatedAt", 42L)
        val before = skill.toString()

        val result = SkillSearchRanker.rank(listOf(skill), "склад", 1)

        assertEquals(before, result.single().toString())
    }
}
