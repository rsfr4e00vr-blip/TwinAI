package com.twinai.app.connect.client

import com.twinai.app.core.ai.ChatMessage
import com.twinai.app.core.ai.TextModel

/** Warehouse provides inference; this phone keeps its own device tools and approval gate. */
class WarehouseTextModel(private val client: MasterClient) : TextModel {
    override val label = "TwinAI Warehouse remote model"

    // Let the authenticated request return the precise server error (model not loaded, old API,
    // expired token, or network loss) instead of showing the unrelated local llama-server notice.
    override fun isReady(): Boolean = client.paired

    override fun complete(messages: List<ChatMessage>, onToken: (String) -> Unit): String =
        client.complete(messages).also(onToken)
}
