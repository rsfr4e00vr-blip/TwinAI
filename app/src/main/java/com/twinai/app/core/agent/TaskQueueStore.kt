package com.twinai.app.core.agent


import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Minimal local task journal. Stores status summaries, not executable commands. */
class TaskQueueStore(context: Context) {
    private val prefs = context.getSharedPreferences("twinai_task_journal", Context.MODE_PRIVATE)
    @Synchronized fun save(task: AgentTask) {
        val current = tasks().filterNot { it.id == task.id }.toMutableList()
        current.add(task)
        val json = JSONArray()
        current.takeLast(100).forEach { t ->
            json.put(JSONObject().put("id", t.id).put("prompt", t.userPrompt).put("created", t.createdAtEpochMs)
                .put("status", t.status.name).put("summary", t.finalSummary ?: "").put("error", t.error ?: ""))
        }
        prefs.edit().putString("tasks", json.toString()).apply()
    }
    fun tasks(): List<AgentTask> {
        val array = runCatching { JSONArray(prefs.getString("tasks", "[]")) }.getOrElse { JSONArray() }
        return (0 until array.length()).mapNotNull { i -> runCatching {
            val o = array.getJSONObject(i)
            AgentTask(id=o.optString("id"), userPrompt=o.optString("prompt"), createdAtEpochMs=o.optLong("created"),
                status=runCatching { TaskStatus.valueOf(o.optString("status")) }.getOrDefault(TaskStatus.QUEUED),
                finalSummary=o.optString("summary").takeIf { it.isNotBlank() }, error=o.optString("error").takeIf { it.isNotBlank() })
        }.getOrNull() }
    }
}
