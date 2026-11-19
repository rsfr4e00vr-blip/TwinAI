package com.twinai.app.core.agent

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Blocks the agent thread until the Master phone's owner approves or denies a risky tool call. */
class ApprovalGate {
    data class Request(val tool: String, val args: String)

    @Volatile var autopilot: Boolean = false
    @Volatile var onPending: ((Request?) -> Unit)? = null
    @Volatile private var latch: CountDownLatch? = null
    @Volatile private var granted = false

    fun request(tool: String, args: String): Boolean {
        if (autopilot) return true
        val l = CountDownLatch(1)
        granted = false
        latch = l
        onPending?.invoke(Request(tool, args.take(1500)))
        val answered = l.await(120, TimeUnit.SECONDS)
        onPending?.invoke(null)
        latch = null
        return answered && granted
    }

    fun answer(allow: Boolean) {
        granted = allow
        latch?.countDown()
    }
}
