package com.twinai.app.core.agent

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.CopyOnWriteArrayList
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
        if (tool == "write_file" || tool == "zip_project" || tool == "open_app") return true
        if (tool != "device_control") return false
        val action = args.substringAfter("\"action\"", "").substringAfter(':', "").trim()
            .removePrefix("\"").substringBefore('"').takeIf { it.isNotBlank() } ?: return false
        return action in setOf(
            "read_screen", "find_text", "system_info", "system_brightness_read",
            "back", "home", "recents", "notifications", "scroll_up", "scroll_down"
        )
    }

    fun request(tool: String, args: String): Boolean {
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
