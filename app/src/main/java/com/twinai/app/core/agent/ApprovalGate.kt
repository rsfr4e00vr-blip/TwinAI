package com.twinai.app.core.agent

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** Blocks the agent thread until the Master phone's owner approves or denies a risky tool call. */
class ApprovalGate {
    data class Request(val tool: String, val args: String)

    @Volatile var autopilot: Boolean = false
    @Volatile var onPending: ((Request?) -> Unit)? = null

    // Only one approval dialog can be active. Without this lock, concurrent tasks could
    // overwrite the shared latch and let an approval intended for one action approve another.
    private val requestLock = ReentrantLock()
    @Volatile private var activeLatch: CountDownLatch? = null
    @Volatile private var granted = false

    fun request(tool: String, args: String): Boolean {
        if (autopilot) return true
        return requestLock.withLock {
            if (autopilot) return@withLock true
            val latch = CountDownLatch(1)
            granted = false
            activeLatch = latch
            try {
                onPending?.invoke(Request(tool, args.take(1500)))
                latch.await(120, TimeUnit.SECONDS) && granted
            } finally {
                try {
                    onPending?.invoke(null)
                } finally {
                    if (activeLatch === latch) activeLatch = null
                    granted = false
                }
            }
        }
    }

    fun answer(allow: Boolean) {
        val latch = activeLatch ?: return
        granted = allow
        latch.countDown()
    }
}
