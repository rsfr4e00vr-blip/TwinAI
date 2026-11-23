package com.twinai.app.connect.master

/** Versioned API shared by Warehouse and remote controller devices. */
object MasterServiceContract {
    const val API_VERSION = 3
    const val PAIRING_ROUTE = "/v1/pairing/request"
    const val STATUS_ROUTE = "/v1/status"
    const val CHAT_ROUTE = "/v1/chat/stream"
    const val TASK_ROUTE = "/v1/tasks"
    const val MODEL_COMPLETE_ROUTE = "/v1/model/complete"
    const val PROJECTS_ROUTE = "/v1/projects"
    const val MEMORY_ROUTE = "/v1/memory"
    const val HISTORY_ROUTE = "/v1/history"
    const val SKILLS_ROUTE = "/v1/skills"
    const val DIAGNOSTICS_ROUTE = "/v1/device/diagnostics"
    const val NSD_SERVICE_TYPE = "_twinai._tcp."
    const val NSD_SERVICE_NAME = "TwinAI-Warehouse"
}