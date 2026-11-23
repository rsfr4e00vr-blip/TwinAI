package com.twinai.app.core.agent

import com.twinai.app.core.ai.ChatMessage
import com.twinai.app.core.ai.TextModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentRunnerTest {
    private class ScriptedModel(private val responses: MutableList<String>) : TextModel {
        override val label = "test-model"
        override fun isReady() = true
        override fun complete(messages: List<ChatMessage>, onToken: (String) -> Unit): String =
            responses.removeAt(0)
    }

    private class FailingTool(override val requiresApproval: Boolean = false) : AgentTool {
        override val name = "failing_tool"
        override val description = "Test tool that returns a failure."
        override suspend fun execute(input: String) = ToolResult(false, "simulated tool failure")
    }

    @Test
    fun failedToolCannotBeHiddenByLaterFinalAnswer() = runBlocking {
        val model = ScriptedModel(mutableListOf(
            """{"tool":"failing_tool","args":{}}""",
            """{"final":"Всё выполнено"}"""
        ))
        val runner = AgentRunner(
            model = model,
            tools = ToolRegistry(listOf(FailingTool())),
            gate = ApprovalGate(),
            context = { "" }
        )

        val task = runner.run("Выполни тестовую задачу")

        assertEquals(TaskStatus.FAILED, task.status)
        assertTrue(task.error.orEmpty().contains("simulated tool failure"))
        assertFalse(task.finalSummary == "Всё выполнено")
        assertEquals(StepStatus.FAILED, task.steps.single().status)
    }

    @Test
    fun deniedApprovalCannotBeReportedAsSuccess() = runBlocking {
        val gate = ApprovalGate()
        gate.addPendingListener { request -> if (request != null) gate.answer(false) }
        val model = ScriptedModel(mutableListOf(
            """{"tool":"failing_tool","args":{}}""",
            """{"final":"Всё выполнено"}"""
        ))
        val runner = AgentRunner(
            model = model,
            tools = ToolRegistry(listOf(FailingTool(requiresApproval = true))),
            gate = gate,
            context = { "" }
        )

        val task = runner.run("Выполни тестовую задачу")

        assertEquals(TaskStatus.FAILED, task.status)
        assertTrue(task.error.orEmpty().contains("отклонил"))
        assertEquals(StepStatus.FAILED, task.steps.single().status)
    }

    @Test
    fun retriesMalformedJsonBeforeStopping() = runBlocking {
        val model = ScriptedModel(mutableListOf(
            "это не json",
            """{"final":"Готово."}"""
        ))
        val runner = AgentRunner(model, ToolRegistry(emptyList()), ApprovalGate(), { "" })
        val task = runner.run("Ответь на вопрос")
        assertEquals(TaskStatus.SUCCEEDED, task.status)
        assertEquals("Готово.", task.finalSummary)
    }

    @Test
    fun malformedModelJsonIsRetriedAndCanRecover() = runBlocking {
        val model = ScriptedModel(mutableListOf("Это не JSON", """{"final":"Готово"}"""))
        val events = mutableListOf<String>()
        val runner = AgentRunner(model, ToolRegistry(emptyList()), ApprovalGate(), context = { "" })
        val task = runner.run("Ответь коротко") { events += it }
        assertEquals(TaskStatus.SUCCEEDED, task.status)
        assertEquals("Готово", task.finalSummary)
        assertTrue(events.any { it.contains("исправ", ignoreCase = true) })
    }

    @Test
    fun malformedModelJsonStopsAfterTwoRepairAttempts() = runBlocking {
        val model = ScriptedModel(mutableListOf("bad-1", "bad-2", "bad-3"))
        val runner = AgentRunner(model, ToolRegistry(emptyList()), ApprovalGate(), context = { "" })
        val task = runner.run("Ответь коротко")
        assertEquals(TaskStatus.FAILED, task.status)
        assertTrue(task.error.orEmpty().contains("2"))
    }

    @Test
    fun contextFailureReturnsFailedTaskInsteadOfThrowing() = runBlocking {
        val runner = AgentRunner(
            model = ScriptedModel(mutableListOf()),
            tools = ToolRegistry(emptyList()),
            gate = ApprovalGate(),
            context = { error("memory unavailable") }
        )

        val task = runner.run("Проверь память")

        assertEquals(TaskStatus.FAILED, task.status)
        assertTrue(task.error.orEmpty().contains("memory unavailable"))
    }

}
