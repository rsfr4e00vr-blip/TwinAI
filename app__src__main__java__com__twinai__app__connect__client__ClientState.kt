package com.twinai.app.connect.client

enum class MasterConnectionState { DISCONNECTED, DISCOVERING, PAIRING, CONNECTED, AUTH_REQUIRED, ERROR }
data class MasterEndpoint(val displayName: String, val host: String, val port: Int, val pairedAtEpochMs: Long? = null)
/** Client is a remote UI/controller; it must not own model weights or canonical memory. */
object ClientStoragePolicy {
    const val PERSISTENT_AI_MEMORY = false
    const val PERSISTENT_MODEL_STORAGE = false
    const val PERSISTENT_PROJECT_STORAGE = false
    const val ALLOWED_LOCAL_CACHE_BYTES = 2L * 1024L * 1024L
}
