package com.twinai.app.core.agent

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** Blocks the agent thread until the Master phone's owner approves or denies a risky tool call. */
class ApprovalGate {
    data class Request(val tool: String, val args: String)
    private data class Pending(
        val latch: CountDownLatch = CountDownLatch(1),
        val decision: AtomicReference<Boolean?> = AtomicReference(null)
    )

    @Volatile var autopilot: Boolean = false
    @Volatile var onPending: ((Request?) -> Unit)? = null

    // A single approval surface is shared by the UI, so serialize concurrent requests.
    private val requestLock = ReentrantLock()
    @Volatile private var active: Pending? = null

    fun request(tool: String, args: String): Boolean {
        if (autopilot) return true
        return requestLock.withLock {
            if (autopilot) return@withLock true
            val pending = Pending()
            active = pending
            try {
                onPending?.invoke(Request(tool, args.take(1500)))
                pending.latch.await(120, TimeUnit.SECONDS) && pending.decision.get() == true
            } finally {
                try {
                    onPending?.invoke(null)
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
