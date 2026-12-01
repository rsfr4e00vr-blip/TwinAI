package com.twinai.app.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class ApprovalGateTest {
    @Test
    fun autopilotBypassesOnlyRoutineLowRiskPrompts() {
        val gate = ApprovalGate(initialAutopilot = true)
        val requests = ArrayBlockingQueue<ApprovalGate.Request>(2)
        gate.onPending = { request -> if (request != null) requests.offer(request) }

        assertTrue(gate.request("open_app", """{"name":"Maps"}"""))
        assertTrue(gate.request("device_control", """{"action":"read_screen"}"""))
        assertTrue(gate.request("device_control", """{"action":"home"}"""))
        assertNull("routine actions must not request approval", requests.poll(100, TimeUnit.MILLISECONDS))

        val executor = Executors.newSingleThreadExecutor()
        try {
            val pending = executor.submit<Boolean> {
                gate.request("device_control", """{"action":"tap","x":100,"y":200}""")
            }
            assertEquals("device_control", requests.poll(2, TimeUnit.SECONDS)?.tool)
            gate.answer(true)
            assertTrue(pending.get(2, TimeUnit.SECONDS))
        } finally {
            executor.shutdownNow()
        }
    }


    @Test
    fun autopilotStillRequiresApprovalForFileChanges() {
        val gate = ApprovalGate(initialAutopilot = true)
        val requests = ArrayBlockingQueue<ApprovalGate.Request>(1)
        gate.onPending = { request -> if (request != null) requests.offer(request) }
        val executor = Executors.newSingleThreadExecutor()
        try {
            val pending = executor.submit<Boolean> { gate.request("write_file", """{"path":"notes.txt"}""") }
            assertEquals("write_file", requests.poll(2, TimeUnit.SECONDS)?.tool)
            gate.answer(true)
            assertTrue(pending.get(2, TimeUnit.SECONDS))
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun autopilotStillRequiresApprovalForScreenMutations() {
        val gate = ApprovalGate(initialAutopilot = true)
        val requests = ArrayBlockingQueue<ApprovalGate.Request>(1)
        gate.onPending = { request -> if (request != null) requests.offer(request) }
        val executor = Executors.newSingleThreadExecutor()
        try {
            val pending = executor.submit<Boolean> {
                gate.request("device_control", """{"action":"type_text","text":"hello"}""")
            }
            assertEquals("device_control", requests.poll(2, TimeUnit.SECONDS)?.tool)
            gate.answer(true)
            assertTrue(pending.get(2, TimeUnit.SECONDS))
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun autopilotStillRequiresApprovalForExternalAndDestructiveActions() {
        val gate = ApprovalGate(initialAutopilot = true)
        val requests = ArrayBlockingQueue<ApprovalGate.Request>(2)
        gate.onPending = { request -> if (request != null) requests.offer(request) }
        val executor = Executors.newSingleThreadExecutor()
        try {
            val restore = executor.submit<Boolean> { gate.request("restore_latest", "{}") }
            assertEquals("restore_latest", requests.poll(2, TimeUnit.SECONDS)?.tool)
            gate.answer(true)
            assertTrue(restore.get(2, TimeUnit.SECONDS))

            val web = executor.submit<Boolean> { gate.request("web_fetch", """{"url":"https://example.com"}""") }
            assertEquals("web_fetch", requests.poll(2, TimeUnit.SECONDS)?.tool)
            gate.answer(true)
            assertTrue(web.get(2, TimeUnit.SECONDS))
        } finally {
            executor.shutdownNow()
        }
    }
    @Test
    fun autopilotAllowsRoutineUiChoicesButPromptsForConsequentialButtons() {
        val gate = ApprovalGate(initialAutopilot = true)
        val requests = ArrayBlockingQueue<ApprovalGate.Request>(1)
        gate.onPending = { request -> if (request != null) requests.offer(request) }

        assertTrue(gate.request("system_action", """{"action":"open_url","url":"https://example.com"}"""))
        assertTrue(gate.request("device_control", """{"action":"wait_for_text","text":"Маркет"}"""))
        assertTrue(gate.request("device_control", """{"action":"set_text","text":"учебное задание"}"""))
        assertTrue(gate.request("device_control", """{"action":"click_text","text":"Огурец"}"""))
        assertNull("routine navigation should not interrupt the task", requests.poll(100, TimeUnit.MILLISECONDS))

        val executor = Executors.newSingleThreadExecutor()
        try {
            val pending = executor.submit<Boolean> {
                gate.request("device_control", """{"action":"click_text","text":"Отправить"}""")
            }
            assertEquals("device_control", requests.poll(2, TimeUnit.SECONDS)?.tool)
            gate.answer(true)
            assertTrue(pending.get(2, TimeUnit.SECONDS))
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun concurrentRequestsCannotShareOrStealApproval() {
        val gate = ApprovalGate(initialAutopilot = true)
        val events = ArrayBlockingQueue<Any>(8)
        gate.onPending = { request -> events.offer(request ?: "closed") }
        val executor = Executors.newFixedThreadPool(2)

        try {
            val first = executor.submit<Boolean> {
                gate.request("device_control", """{"action":"tap","x":10,"y":20}""")
            }
            assertEquals("device_control", (events.poll(2, TimeUnit.SECONDS) as ApprovalGate.Request).tool)

            val second = executor.submit<Boolean> {
                gate.request("device_control", """{"action":"type_text","text":"hello"}""")
            }
            assertNull("second prompt must wait until the first decision", events.poll(200, TimeUnit.MILLISECONDS))

            gate.answer(true)
            assertTrue(first.get(2, TimeUnit.SECONDS))
            assertEquals("closed", events.poll(2, TimeUnit.SECONDS))
            assertEquals("device_control", (events.poll(2, TimeUnit.SECONDS) as ApprovalGate.Request).tool)

            gate.answer(false)
            assertFalse(second.get(2, TimeUnit.SECONDS))
            assertEquals("closed", events.poll(2, TimeUnit.SECONDS))
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun pendingListenersReceiveRequestsAndCanApproveThem() {
        val gate = ApprovalGate()
        val events = ArrayBlockingQueue<String>(4)
        val listener: (ApprovalGate.Request?) -> Unit = { request ->
            events.offer(if (request == null) "closed" else "pending:${request.tool}")
            if (request != null) gate.answer(true)
        }
        gate.addPendingListener(listener)

        assertTrue(gate.request("device_control", """{"action":"tap","x":10,"y":20}"""))
        assertEquals("pending:device_control", events.poll(2, TimeUnit.SECONDS))
        assertEquals("closed", events.poll(2, TimeUnit.SECONDS))
        gate.removePendingListener(listener)
    }

    @Test
    fun cancellingPendingApprovalReleasesTheQueueForTheNextRequest() = runBlocking {
        val gate = ApprovalGate()
        val events = ArrayBlockingQueue<String>(8)
        gate.addPendingListener { request ->
            events.offer(if (request == null) "closed" else "pending:${request.tool}")
        }

        val first = async(kotlinx.coroutines.Dispatchers.Default) {
            gate.requestCancellable("first_action", "{}")
        }
        assertEquals("pending:first_action", events.poll(2, TimeUnit.SECONDS))
        first.cancelAndJoin()
        assertEquals("closed", events.poll(2, TimeUnit.SECONDS))

        val approveSecond: (ApprovalGate.Request?) -> Unit = { request ->
            if (request?.tool == "second_action") gate.answer(true)
        }
        gate.addPendingListener(approveSecond)
        try {
            assertTrue(withTimeout(2_000) {
                gate.requestCancellable("second_action", "{}")
            })
            assertEquals("pending:second_action", events.poll(2, TimeUnit.SECONDS))
            assertEquals("closed", events.poll(2, TimeUnit.SECONDS))
        } finally {
            gate.removePendingListener(approveSecond)
        }
    }

    @Test
    fun explicitFullAccessSkipsPerActionApproval() {
        val gate = ApprovalGate(initialAutopilot = false)
        gate.fullAccess = true
        assertTrue(gate.request("device_control", """{"action":"tap","x":100,"y":200}"""))
    }
}