package com.twinai.app.core.agent

/** Guardrails for bounded agent execution; dangerous tools must request user approval. */
object AgentSafety {
    const val MAX_STEPS_PER_TASK = 24
    const val MAX_TOOL_OUTPUT_CHARS = 20_000
    const val MAX_PROMPT_CHARS = 30_000
    fun validatePrompt(prompt: String): String = prompt.trim().take(MAX_PROMPT_CHARS)
    fun sanitizeToolOutput(output: String): String = output.take(MAX_TOOL_OUTPUT_CHARS)
    fun requiresApproval(tool: AgentTool): Boolean = tool.requiresApproval
}
