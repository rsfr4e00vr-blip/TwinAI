package com.twinai.app.core.agent

/** Serializable-ready domain models for TwinAI's planner/task UI. */
enum class TaskStatus { QUEUED, PLANNING, RUNNING, WAITING_FOR_APPROVAL, SUCCEEDED, FAILED, CANCELLED }
enum class StepStatus { PENDING, RUNNING, SUCCEEDED, FAILED, SKIPPED }

data class AgentStep(
    val id: String,
    val title: String,
    val description: String = "",
    val toolName: String? = null,
    val status: StepStatus = StepStatus.PENDING,
    val resultSummary: String? = null
)

data class AgentTask(
    val id: String,
    val userPrompt: String,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val status: TaskStatus = TaskStatus.QUEUED,
    val steps: List<AgentStep> = emptyList(),
    val finalSummary: String? = null,
    val error: String? = null
)

data class AgentPlan(val title: String, val rationale: String, val steps: List<AgentStep>)
