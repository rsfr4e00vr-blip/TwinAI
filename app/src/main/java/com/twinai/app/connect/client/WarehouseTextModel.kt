package com.twinai.app.connect.client

import com.twinai.app.core.ai.ChatMessage
import com.twinai.app.core.ai.TextModel

/** Warehouse provides inference; this phone keeps its own device tools and approval gate. */
class WarehouseTextModel(private val client: MasterClient) : TextModel {
    override val label = "TwinAI Warehouse remote model"
    override fun isReady(): Boolean = runCatching {
        client.paired && client.status().optBoolean("modelReady", false)
    }.getOrDefault(false)
    override fun complete(messages: List<ChatMessage>, onToken: (String) -> Unit): String =
        client.complete(messages).also(onToken)
}
