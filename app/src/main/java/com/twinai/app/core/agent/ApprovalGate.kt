package com.twinai.app.core.agent

import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** Blocks the agent thread until the Master phone's owner approves or denies a risky tool call. */
class ApprovalGate(initialAutopilot: Boolean = false) {
    data class Request(val tool: String, val args: String)
    private data class Pending(
        val latch: CountDownLatch = CountDownLatch(1),
        val decision: AtomicReference<Boolean?> = AtomicReference(null)
    )

    @Volatile var autopilot: Boolean = initialAutopilot
    /** Explicit owner opt-in: skip TwinAI's per-action approval gate for all registered tools. */
    @Volatile var fullAccess: Boolean = false
    @Volatile var onPending: ((Request?) -> Unit)? = null

    // Approval requests are serialized; UI and foreground-service listeners can all observe them.
    private val requestLock = ReentrantLock()
    @Volatile private var active: Pending? = null
    private val pendingListeners = CopyOnWriteArrayList<(Request?) -> Unit>()

    fun addPendingListener(listener: (Request?) -> Unit) { pendingListeners.addIfAbsent(listener) }
    fun removePendingListener(listener: (Request?) -> Unit) { pendingListeners.remove(listener) }

    private fun publishPending(request: Request?) {
        runCatching { onPending?.invoke(request) }
        pendingListeners.forEach { listener -> runCatching { listener(request) } }
    }

    /**
     * Autopilot skips prompts only for routine, reversible or read-only actions.
     * Screen taps/text entry, external requests, backup restore and other changes
     * still require an explicit owner decision.
     */
    private fun autopilotCanRunWithoutPrompt(tool: String, args: String): Boolean {
        if (tool == "open_app") return true
        // File mutations remain owner-approved even while Autopilot is enabled.

        val json = runCatching { JSONObject(args) }.getOrNull() ?: return false
        val action = json.optString("action")
        if (tool == "system_action" && action == "open_url") {
            val uri = runCatching { java.net.URI(json.optString("url")) }.getOrNull() ?: return false
            return uri.scheme in setOf("http", "https") && !uri.host.isNullOrBlank() && uri.userInfo == null
        }
        if (tool != "device_control") return false
        return when (action) {
            "read_screen", "find_text", "wait_for_text", "system_info", "system_brightness_read",
            "back", "home", "recents", "notifications", "scroll_up", "scroll_down" -> true
            // Typing into a normal field is reversible; the accessibility bridge blocks password fields.
            "set_text" -> json.optString("text").length <= 4000
            // Allow ordinary navigation/choice buttons, but keep consequential actions owner-approved.
            "click_text" -> {
                val label = json.optString("text").trim()
                label.isNotBlank() && !AUTOPILOT_SENSITIVE_LABEL.containsMatchIn(label.lowercase(Locale.ROOT))
            }
            else -> false
        }
    }

    private companion object {
        val AUTOPILOT_SENSITIVE_LABEL = Regex(
            "(отправ|send|оплат|pay|купить|buy|заказ|order|delete|удал|очист|clear|сброс|reset|publish|публи|пост|подпис|subscribe|разреш|allow|grant|transfer|перевод|confirm|подтверд|сохранить|save|войти|login|sign.?in|парол|password|банк|карт|включ|выключ|enable|disable|activate|deactivate|установить|install|uninstall|подключ|disconnect|connect)"
        )
    }

    /** Cancellable bridge for AgentRunner; interruption releases the serialized approval slot. */
    suspend fun requestCancellable(tool: String, args: String): Boolean =
        runInterruptible(Dispatchers.IO) { request(tool, args) }

    fun request(tool: String, args: String): Boolean {
        if (fullAccess) return true
        if (autopilot && autopilotCanRunWithoutPrompt(tool, args)) return true
        return requestLock.withLock {
            if (autopilot && autopilotCanRunWithoutPrompt(tool, args)) return@withLock true
            val pending = Pending()
            active = pending
            try {
                publishPending(Request(tool, args.take(1500)))
                pending.latch.await(120, TimeUnit.SECONDS) && pending.decision.get() == true
            } finally {
                try {
                    publishPending(null)
                } finally {
                    if (active === pending) active = null
                }
            }
        }
    }

    fun answer(allow: Boolean) {
        val pending = active ?: return
        pending.decision.set(allow)
        pending.latch.countDown()
    }
}
