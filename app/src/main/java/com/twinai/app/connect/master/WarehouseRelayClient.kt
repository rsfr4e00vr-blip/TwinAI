package com.twinai.app.connect.master

import android.content.Context
import android.util.Base64
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Outbound-only Warehouse tunnel. The phone never opens an inbound internet port:
 * it keeps a TLS WebSocket to the user's deployed TwinAI relay.
 */
class WarehouseRelayClient private constructor(
    private val context: Context,
    private val workerBase: String
) {
    private val prefs = context.getSharedPreferences("twinai_warehouse_relay", Context.MODE_PRIVATE)
    private val http = OkHttpClient.Builder()
        .pingInterval(25, TimeUnit.SECONDS)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()
    private val executor = Executors.newCachedThreadPool()
    private val reconnectExecutor = Executors.newSingleThreadScheduledExecutor()
    private val reconnectPending = AtomicBoolean(false)
    private val reconnectAttempts = AtomicInteger(0)
    @Volatile private var socket: WebSocket? = null
    @Volatile private var stopped = false
    @Volatile private var connected = false

    private val warehouseId: String
        get() = prefs.getString("warehouse_id", null) ?: UUID.randomUUID().toString().replace("-", "").also {
            prefs.edit().putString("warehouse_id", it).apply()
        }
    private val relayKey: String
        get() = prefs.getString("relay_key", null) ?: ByteArray(32).also(SecureRandom()::nextBytes)
            .let { Base64.encodeToString(it, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING) }
            .also { prefs.edit().putString("relay_key", it).apply() }

    val clientEndpoint: String get() = "${workerBase.trimEnd('/')}/api/$warehouseId"

    fun start() {
        stopped = false
        connect()
    }

    fun isConnected(): Boolean = connected

    fun stop() {
        stopped = true
        connected = false
        socket?.close(1000, "Warehouse stopped")
        socket = null
        executor.shutdownNow()
        reconnectExecutor.shutdownNow()
        http.dispatcher.executorService.shutdown()
        http.connectionPool.evictAll()
    }

    private fun connect() {
        if (stopped || socket != null) return
        val base = workerBase.trim().trimEnd('/')
        if (!base.startsWith("https://", true)) return
        val wsBase = "wss://" + base.substring(8)
        val request = Request.Builder()
            .url("$wsBase/connect/$warehouseId")
            .header("X-TwinAI-Relay-Key", relayKey)
            .build()
        socket = http.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (stopped) {
                    webSocket.close(1000, "Warehouse stopped")
                    return
                }
                socket = webSocket
                connected = true
                reconnectAttempts.set(0)
                reconnectPending.set(false)
                webSocket.send(JSONObject().put("type", "hello").put("protocol", 1).toString())
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                val message = runCatching { JSONObject(text) }.getOrNull() ?: return
                if (message.optString("type") == "request") {
                    executor.execute { handleRequest(webSocket, message) }
                }
            }
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) = Unit
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (socket === webSocket) {
                    socket = null
                    connected = false
                    scheduleReconnect()
                }
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (socket === webSocket) {
                    socket = null
                    connected = false
                    scheduleReconnect()
                }
            }
        })
    }

    private fun scheduleReconnect() {
        if (stopped || !reconnectPending.compareAndSet(false, true)) return
        val attempt = reconnectAttempts.incrementAndGet().coerceAtMost(7)
        val delayMs = (1_000L shl (attempt - 1)).coerceAtMost(60_000L)
        reconnectExecutor.schedule({
            reconnectPending.set(false)
            if (!stopped && !connected) connect()
        }, delayMs, TimeUnit.MILLISECONDS)
    }

    private fun handleRequest(ws: WebSocket, request: JSONObject) {
        val id = request.optString("id")
        var connection: HttpURLConnection? = null
        try {
            val method = request.optString("method", "GET").uppercase()
            val path = request.optString("path")
            require(path.startsWith("/") && !path.startsWith("//")) { "Invalid relay path" }
            connection = (URL("http://127.0.0.1:8765$path").openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 8000
                readTimeout = if (path.substringBefore('?') == MasterServiceContract.TASK_ROUTE) 610_000 else 190_000
                doInput = true
            }
            val headers = request.optJSONObject("headers") ?: JSONObject()
            headers.keys().forEach { key ->
                if (key.equals("authorization", true) || key.equals("content-type", true) || key.equals("accept", true)) {
                    connection.setRequestProperty(key, headers.optString(key))
                }
            }
            val encoded = request.optString("body")
            if (encoded.isNotEmpty() && method !in listOf("GET", "HEAD")) {
                connection.doOutput = true
                connection.outputStream.use { it.write(Base64.decode(encoded, Base64.DEFAULT)) }
            }
            val status = connection.responseCode
            val responseHeaders = JSONObject()
            connection.getHeaderField("Content-Type")?.let { responseHeaders.put("content-type", it) }
            ws.send(JSONObject().put("type", "responseStart").put("id", id)
                .put("status", status).put("headers", responseHeaders).toString())
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            stream?.use { input ->
                val buffer = ByteArray(12 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (count > 0) {
                        val chunk = Base64.encodeToString(buffer.copyOf(count), Base64.NO_WRAP)
                        if (!ws.send(JSONObject().put("type", "responseChunk").put("id", id).put("body", chunk).toString())) {
                            throw IllegalStateException("Relay WebSocket send queue is full")
                        }
                    }
                }
            }
            ws.send(JSONObject().put("type", "responseEnd").put("id", id).toString())
        } catch (e: Exception) {
            ws.send(JSONObject().put("type", "responseError").put("id", id)
                .put("error", e.message ?: "warehouse relay error").toString())
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        @Volatile private var active: WarehouseRelayClient? = null

        fun start(context: Context, workerBase: String): String {
            require(workerBase.startsWith("https://", true)) {
                "Облачный ретранслятор должен использовать защищённый адрес https://"
            }
            val prefs = context.getSharedPreferences("twinai_warehouse_relay", Context.MODE_PRIVATE)
            prefs.edit().putString("worker_base", workerBase.trim().trimEnd('/')).apply()
            active?.stop()
            return WarehouseRelayClient(context.applicationContext, workerBase.trim().trimEnd('/')).also {
                active = it
                it.start()
            }.clientEndpoint
        }

        fun clientEndpoint(context: Context, workerBase: String): String {
            val prefs = context.getSharedPreferences("twinai_warehouse_relay", Context.MODE_PRIVATE)
            val id = prefs.getString("warehouse_id", null) ?: UUID.randomUUID().toString().replace("-", "").also {
                prefs.edit().putString("warehouse_id", it).apply()
            }
            return "${workerBase.trimEnd('/')}/api/$id"
        }

        fun startSaved(context: Context) {
            val base = context.getSharedPreferences("twinai_warehouse_relay", Context.MODE_PRIVATE)
                .getString("worker_base", null) ?: return
            if (base.isNotBlank()) start(context, base)
        }

        fun disable(context: Context) {
            stopActive()
            context.getSharedPreferences("twinai_warehouse_relay", Context.MODE_PRIVATE)
                .edit().remove("worker_base").apply()
        }

        fun isConnected(): Boolean = active?.isConnected() == true

        fun stopActive() {
            active?.stop()
            active = null
        }

        fun savedBase(context: Context): String =
            context.getSharedPreferences("twinai_warehouse_relay", Context.MODE_PRIVATE)
                .getString("worker_base", "") ?: ""
    }
}
