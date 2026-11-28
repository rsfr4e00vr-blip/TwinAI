package com.twinai.app.core.agent

/** Guardrails for bounded agent execution; dangerous tools must request user approval. */
object AgentSafety {
    const val MAX_STEPS_PER_TASK = 40
    const val MAX_TOOL_OUTPUT_CHARS = 20_000
    const val MAX_PROMPT_CHARS = 30_000
    const val MAX_MODEL_RESPONSE_CHARS = 64_000
    const val MAX_TOOL_ARGUMENT_CHARS = 24_000
    const val MAX_TOOL_NAME_CHARS = 80
    const val TOOL_TIMEOUT_MS = 45_000L

    fun validatePrompt(prompt: String): String = prompt.trim().take(MAX_PROMPT_CHARS)
    fun sanitizeToolOutput(output: String): String = output.take(MAX_TOOL_OUTPUT_CHARS)
    fun requiresApproval(tool: AgentTool): Boolean = tool.requiresApproval
}
