package com.twinai.app.core.memory

import com.twinai.app.core.agent.AgentTask
import com.twinai.app.core.agent.TaskStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskMemoryRankerTest {
    @Test
    fun ranksRelevantCompletedTasksAboveIncidentalMatches() {
        val unrelated = AgentTask(
            id = "unrelated",
            userPrompt = "Проверь заряд аккумулятора телефона",
            status = TaskStatus.SUCCEEDED,
            finalSummary = "Состояние батареи проверено"
        )
        val relevant = AgentTask(
            id = "relevant",
            userPrompt = "Создай резервную копию проекта TwinAI",
            status = TaskStatus.SUCCEEDED,
            finalSummary = "Архив проекта создан и проверен"
        )

        val result = TaskMemoryRanker.rank(
            tasks = listOf(unrelated, relevant),
            query = "резервная копия проекта",
            limit = 5
        )

        assertEquals("relevant", result.first().id)
    }

    @Test
    fun excludesFailedAndCancelledTasksFromReusableHistory() {
        val failed = AgentTask(
            id = "failed",
            userPrompt = "Подключи склад к телефону",
            status = TaskStatus.FAILED,
            finalSummary = null,
            error = "Connection timeout"
        )
        val cancelled = AgentTask(
            id = "cancelled",
            userPrompt = "Подключи склад к телефону",
            status = TaskStatus.CANCELLED
        )
        val completed = AgentTask(
            id = "completed",
            userPrompt = "Подключи склад к телефону",
            status = TaskStatus.SUCCEEDED,
            finalSummary = "Склад подключён"
        )

        val result = TaskMemoryRanker.rank(
            tasks = listOf(failed, cancelled, completed),
            query = "подключи склад",
            limit = 5
        )

        assertEquals(listOf("completed"), result.map { it.id })
    }

    @Test
    fun blankOrStopWordOnlyQueriesReturnNoTaskMemories() {
        val task = AgentTask(
            id = "1",
            userPrompt = "Создай резервную копию",
            status = TaskStatus.SUCCEEDED
        )
        assertTrue(TaskMemoryRanker.rank(listOf(task), "   ").isEmpty())
        assertTrue(TaskMemoryRanker.rank(listOf(task), "это как для", 5).isEmpty())
    }
}
