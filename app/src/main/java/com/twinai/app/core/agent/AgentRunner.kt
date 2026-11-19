package com.twinai.app.core.agent

import com.twinai.app.core.ai.ChatMessage
import com.twinai.app.core.ai.OfflineModel
import com.twinai.app.core.ai.TextModel
import org.json.JSONObject
import java.util.UUID

/** Parsed model action: either a tool call or a final answer. */
sealed class AgentAction {
    data class Call(val tool: String, val args: String) : AgentAction()
    data class Final(val text: String) : AgentAction()
}

object AgentJson {
    /** Extracts the first top-level JSON object from model text. Small models often wrap JSON in prose. */
    fun parse(raw: String): AgentAction {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start >= 0 && end > start) {
            val obj = runCatching { JSONObject(raw.substring(start, end + 1)) }.getOrNull()
            if (obj != null) {
                if (obj.has("tool")) {
                    val args = obj.optJSONObject("args")?.toString() ?: "{}"
                    return AgentAction.Call(obj.optString("tool"), args)
                }
                if (obj.has("final")) return AgentAction.Final(obj.optString("final"))
            }
        }
        return AgentAction.Final(raw.trim())
    }
}

class AgentRunner(
    private val model: TextModel,
    private val tools: ToolRegistry,
    private val gate: ApprovalGate,
    private val context: (String) -> String,
) {
    private fun systemPrompt(): String = """
Ты — TwinAI, локальный агент на телефоне. Отвечай ТОЛЬКО одним JSON-объектом, без другого текста.
Вызов инструмента: {"tool":"имя","args":{...}}
Финальный ответ пользователю: {"final":"текст"}
Инструменты:
${tools.descriptions().joinToString("\n")}
Правила: не выдумывай результаты инструментов; делай не более ${AgentSafety.MAX_STEPS_PER_TASK} шагов; если инструмент вернул ошибку — объясни её честно.
""".trimIndent()

    suspend fun run(prompt: String, onEvent: (String) -> Unit = {}): AgentTask {
        val clean = AgentSafety.validatePrompt(prompt)
        val id = UUID.randomUUID().toString()
        if (!model.isReady()) {
            return AgentTask(id, clean, status = TaskStatus.FAILED, error = OfflineModel.NOTICE)
        }
        val steps = mutableListOf<AgentStep>()
        val ctx = context(clean)
        val msgs = mutableListOf(
            ChatMessage("system", systemPrompt()),
            ChatMessage("user", if (ctx.isBlank()) clean else "Из памяти:\n$ctx\n\nЗадача: $clean"),
        )
        try {
            for (i in 1..AgentSafety.MAX_STEPS_PER_TASK) {
                val raw = model.complete(msgs)
                when (val action = AgentJson.parse(raw)) {
                    is AgentAction.Final ->
                        return AgentTask(id, clean, status = TaskStatus.SUCCEEDED, steps = steps, finalSummary = action.text)
                    is AgentAction.Call -> {
                        val tool = tools.find(action.tool)
                        val stepId = "s$i"
                        if (tool == null) {
                            steps += AgentStep(stepId, "Неизвестный инструмент ${action.tool}", status = StepStatus.FAILED)
                            msgs += ChatMessage("assistant", raw)
                            msgs += ChatMessage("user", "Ошибка: инструмента '${action.tool}' нет. Доступны: ${tools.descriptions().size} шт., см. список.")
                            continue
                        }
                        onEvent("→ ${tool.name} ${action.args.take(120)}")
                        val allowed = !AgentSafety.requiresApproval(tool) || gate.request(tool.name, action.args)
                        val result = if (allowed) {
                            runCatching { tool.execute(action.args) }.getOrElse { ToolResult(false, "Сбой: ${it.message}") }
                        } else ToolResult(false, "Пользователь отклонил действие.")
                        steps += AgentStep(stepId, tool.name, toolName = tool.name,
                            status = if (result.success) StepStatus.SUCCEEDED else StepStatus.FAILED, resultSummary = result.summary)
                        msgs += ChatMessage("assistant", raw)
                        msgs += ChatMessage("user", "Результат ${tool.name}: ${AgentSafety.sanitizeToolOutput(result.output ?: result.summary)}")
                    }
                }
            }
            return AgentTask(id, clean, status = TaskStatus.FAILED, steps = steps, error = "Достигнут лимит шагов.")
        } catch (e: Exception) {
            return AgentTask(id, clean, status = TaskStatus.FAILED, steps = steps, error = e.message ?: e.javaClass.simpleName)
        }
    }
}
