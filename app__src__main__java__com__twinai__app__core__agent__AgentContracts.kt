package com.twinai.app.core.agent

/** Model provider contract. Implementations may use local inference or an explicitly enabled remote provider. */
interface LanguageModel {
    suspend fun generate(prompt: String, systemPrompt: String = ""): String
}


/** Planner creates a bounded, reviewable plan; execution is handled by tools, never raw model output. */
interface TaskPlanner {
    suspend fun plan(userPrompt: String): AgentPlan
}

interface AgentTool {
    val name: String
    val description: String
    val requiresApproval: Boolean
    suspend fun execute(input: String): ToolResult
}

data class ToolResult(val success: Boolean, val summary: String, val output: String? = null)


/** Registry intentionally exposes only explicitly registered tools. */
class ToolRegistry(tools: List<AgentTool> = emptyList()) {
    private val entries = tools.associateBy { it.name }
    fun find(name: String): AgentTool? = entries[name]
    fun descriptions(): List<String> = entries.values.map { "${it.name}: ${it.description}" }
}
