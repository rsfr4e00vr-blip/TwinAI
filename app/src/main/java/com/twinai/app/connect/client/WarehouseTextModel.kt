package com.twinai.app.connect.client

import com.twinai.app.core.ai.ChatMessage
import com.twinai.app.core.ai.TextModel

/** Uses Warehouse inference while keeping device automation and approvals on the Client phone. */
class WarehouseTextModel(private val client: MasterClient) : TextModel {
    override val label: String = "TwinAI Warehouse remote model"
    override fun isReady(): Boolean = runCatching {
        if (!client.paired) return false
        val status = client.status()
        status.optInt("api", 0) >= 3 && status.optBoolean("modelReady", false)
    }.getOrDefault(false)
    override fun complete(messages: List<ChatMessage>, onToken: (String) -> Unit): String =
        client.complete(messages).also(onToken)
}
