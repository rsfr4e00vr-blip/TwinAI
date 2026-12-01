package com.twinai.app.core.agent

import com.twinai.app.core.ai.ChatMessage
import com.twinai.app.core.ai.TextModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class AgentRunnerTest {
    private class ScriptedModel(private val responses: MutableList<String>) : TextModel {
        override val label = "test-model"
        var calls = 0
        override fun isReady() = true
        override fun complete(messages: List<ChatMessage>, onToken: (String) -> Unit): String {
            calls++
            return responses.removeAt(0)
        }
    }

    private class FailingTool(override val requiresApproval: Boolean = false) : AgentTool {
        override val name = "failing_tool"
        override val description = "Test tool that returns a failure."
        override suspend fun execute(input: String) = ToolResult(false, "simulated tool failure")
    }

    private class SlowTool : AgentTool {
        override val name = "slow_tool"
        override val description = "Test tool that deliberately exceeds the deadline."
        override val requiresApproval = false
        override suspend fun execute(input: String): ToolResult {
            delay(250)
            return ToolResult(true, "unexpected completion")
        }
    }

    private class CancellingTool : AgentTool {
        override val name = "cancelling_tool"
        override val description = "Test tool that reports coroutine cancellation."
        override val requiresApproval = false
        override suspend fun execute(input: String): ToolResult {
            throw CancellationException("cancelled by test")
        }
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

    @Test
    fun slowToolTimesOutAndCannotBeReportedAsSuccess() = runBlocking {
        val model = ScriptedModel(mutableListOf(
            """{"tool":"slow_tool","args":{}}""",
            """{"final":"Всё выполнено"}"""
        ))
        val runner = AgentRunner(
            model = model,
            tools = ToolRegistry(listOf(SlowTool())),
            gate = ApprovalGate(),
            context = { "" },
            toolTimeoutMs = 100L
        )

        val task = runner.run("Запусти медленный тест")

        assertEquals(TaskStatus.FAILED, task.status)
        assertTrue(task.error.orEmpty().contains("100 мс"))
        assertEquals(StepStatus.FAILED, task.steps.single().status)
    }

    @Test
    fun cancellationFromToolProducesCancelledTaskState() = runBlocking {
        val model = ScriptedModel(mutableListOf("""{"tool":"cancelling_tool","args":{}}"""))
        val runner = AgentRunner(
            model = model,
            tools = ToolRegistry(listOf(CancellingTool())),
            gate = ApprovalGate(),
            context = { "" }
        )

        val task = withContext(NonCancellable) {
            runner.run("Отмени тест")
        }

        assertEquals(TaskStatus.CANCELLED, task.status)
        assertTrue(task.error.orEmpty().contains("отменено"))
    }

    private class FlakyModel : TextModel {
        override val label = "flaky-test-model"
        var calls = 0
        override fun isReady() = true
        override fun complete(messages: List<ChatMessage>, onToken: (String) -> Unit): String {
            calls++
            if (calls < 3) throw IOException("Connection reset")
            return """{"final":"Выполнено после восстановления связи"}"""
        }
    }

    private class CountingTool : AgentTool {
        override val name = "counting_tool"
        override val description = "Counts actual tool executions."
        override val requiresApproval = false
        var calls = 0
        override suspend fun execute(input: String): ToolResult {
            calls++
            return ToolResult(true, "tool executed once")
        }
    }

    private class FlakyToolModel : TextModel {
        override val label = "flaky-tool-test-model"
        var calls = 0
        override fun isReady() = true
        override fun complete(messages: List<ChatMessage>, onToken: (String) -> Unit): String {
            calls++
            return when (calls) {
                1, 2 -> throw IOException("Connection reset")
                3 -> """{"tool":"counting_tool","args":{}}"""
                else -> """{"final":"Действие подтверждено"}"""
            }
        }
    }

    private class BadRequestModel : TextModel {
        override val label = "bad-request-test-model"
        var calls = 0
        override fun isReady() = true
        override fun complete(messages: List<ChatMessage>, onToken: (String) -> Unit): String {
            calls++
            throw IOException("llama-server HTTP 400")
        }
    }

    @Test
    fun retriesTransientModelConnectionBeforeAnyToolCanRun() = runBlocking {
        val model = FlakyModel()
        val policy = AgentModelRetryPolicy(jitter = { 0.0 })
        val runner = AgentRunner(
            model = model,
            tools = ToolRegistry(emptyList()),
            gate = ApprovalGate(),
            context = { "" },
            modelRetryPolicy = policy
        )

        val task = runner.run("Ответь после восстановления связи")

        assertEquals(TaskStatus.SUCCEEDED, task.status)
        assertEquals(3, model.calls)
        assertEquals("Выполнено после восстановления связи", task.finalSummary)
    }

    @Test
    fun transientModelRetryDoesNotExecuteToolMoreThanOnce() = runBlocking {
        val model = FlakyToolModel()
        val tool = CountingTool()
        val runner = AgentRunner(
            model = model,
            tools = ToolRegistry(listOf(tool)),
            gate = ApprovalGate(),
            context = { "" },
            modelRetryPolicy = AgentModelRetryPolicy(jitter = { 0.0 })
        )

        val task = runner.run("Выполни действие один раз")

        assertEquals(TaskStatus.SUCCEEDED, task.status)
        assertEquals(4, model.calls)
        assertEquals(1, tool.calls)
        assertEquals("Действие подтверждено", task.finalSummary)
    }

    @Test
    fun doesNotRetryPermanentModelHttpClientErrors() = runBlocking {
        val model = BadRequestModel()
        val runner = AgentRunner(
            model = model,
            tools = ToolRegistry(emptyList()),
            gate = ApprovalGate(),
            context = { "" },
            modelRetryPolicy = AgentModelRetryPolicy(jitter = { 0.0 })
        )

        val task = runner.run("Не повторяй ошибочный запрос")

        assertEquals(TaskStatus.FAILED, task.status)
        assertEquals(1, model.calls)
        assertTrue(task.error.orEmpty().contains("HTTP 400"))
    }

}
