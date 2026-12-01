package com.twinai.app.connect.master

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.twinai.app.DeviceDiagnostics
import com.twinai.app.core.TwinCore
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Minimal HTTP/1.1 server for the paired Client phone. Plain HTTP: use only on a trusted local Wi-Fi.
 * TLS is NOT implemented yet (see docs/MASTER_CLIENT_PROTOCOL.md).
 */
class MasterServer(private val context: Context, private val core: TwinCore, val port: Int = 8765) {
    private val tokens = context.getSharedPreferences("twinai_master_tokens", Context.MODE_PRIVATE)
    private val rng = SecureRandom()
    // Bound concurrent clients: an unbounded cached pool lets a noisy LAN peer create
    // an arbitrary number of blocked request threads.
    private val pool = ThreadPoolExecutor(
        2, 8, 30, TimeUnit.SECONDS,
        ArrayBlockingQueue(32),
        ThreadPoolExecutor.AbortPolicy()
    )
    @Volatile private var server: ServerSocket? = null
    @Volatile var pairingCode: String? = null; private set
    @Volatile private var pairingExpires = 0L
    @Volatile private var failedPairings = 0
    @Volatile private var lockedUntil = 0L

    val running: Boolean get() = server?.isClosed == false
    fun pairedCount(): Int = tokens.all.size

    fun newPairingCode(): String {
        val code = (100000 + rng.nextInt(900000)).toString()
        pairingCode = code
        pairingExpires = System.currentTimeMillis() + 5 * 60_000
        failedPairings = 0
        return code
    }

    fun revokeAll() { tokens.edit().clear().apply() }

    private val lifecycleLock = Any()
    private var lifecycleGeneration = 0L
    @Volatile var isStarting: Boolean = false
        private set
    @Volatile var startupError: String? = null
        private set
    @Volatile private var nsdManager: NsdManager? = null
    @Volatile private var nsdRegistration: NsdManager.RegistrationListener? = null

    /** Binds off the main thread; stale start attempts cannot overwrite a newer start/stop. */
    fun start(onState: (String) -> Unit = {}) {
        val generation = synchronized(lifecycleLock) {
            if (running || isStarting) return
            lifecycleGeneration += 1
            startupError = null
            isStarting = true
            lifecycleGeneration
        }
        pool.execute {
            val socket = try {
                ServerSocket(port)
            } catch (e: Exception) {
                val message = "Не удалось запустить Склад на порту $port: ${e.message ?: e.javaClass.simpleName}"
                val shouldReport = synchronized(lifecycleLock) {
                    if (lifecycleGeneration == generation) {
                        startupError = message
                        isStarting = false
                        true
                    } else false
                }
                if (shouldReport) runCatching { onState(message) }
                return@execute
            }

            val accepted = synchronized(lifecycleLock) {
                if (lifecycleGeneration != generation) {
                    false
                } else {
                    server = socket
                    isStarting = false
                    true
                }
            }
            if (!accepted) {
                runCatching { socket.close() }
                return@execute
            }

            val stillCurrent = synchronized(lifecycleLock) {
                lifecycleGeneration == generation && server === socket
            }
            if (!stillCurrent) {
                runCatching { socket.close() }
                return@execute
            }
            runCatching { onState("● Склад запущен на порту $port") }
            advertiseOnLocalNetwork()
            while (!socket.isClosed) {
                val client = try { socket.accept() } catch (e: Exception) { break }
                try {
                    pool.execute { runCatching { handle(client) }; runCatching { client.close() } }
                } catch (_: java.util.concurrent.RejectedExecutionException) {
                    // Under overload, reject and close the socket instead of spawning more threads.
                    runCatching { client.close() }
                }
            }
        }
    }
    private fun advertiseOnLocalNetwork() {
        val manager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        val info = NsdServiceInfo().apply {
            serviceName = MasterServiceContract.NSD_SERVICE_NAME
            serviceType = MasterServiceContract.NSD_SERVICE_TYPE
            port = this@MasterServer.port
        }
        val registration = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        nsdManager = manager
        nsdRegistration = registration
        runCatching { manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, registration) }
    }

    fun stop() {
        synchronized(lifecycleLock) {
            lifecycleGeneration += 1
            isStarting = false
            runCatching { server?.close() }
            server = null
        }
        val manager = nsdManager
        val registration = nsdRegistration
        nsdRegistration = null
        nsdManager = null
        if (manager != null && registration != null) runCatching { manager.unregisterService(registration) }
    }

    private fun sha(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun authorized(headers: Map<String, String>): Boolean {
        val bearer = headers["authorization"]?.removePrefix("Bearer ")?.trim() ?: return false
        val h = sha(bearer).toByteArray()
        return tokens.all.keys.any { MessageDigest.isEqual(it.toByteArray(), h) }
    }

    private fun readLine(input: BufferedInputStream): String? {
        val sb = StringBuilder()
        while (sb.length < 8192) {
            val b = input.read()
            if (b < 0) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(b.toChar())
        }
        return null
    }

    private fun handle(sock: Socket) {
        sock.soTimeout = 15_000
        val input = BufferedInputStream(sock.getInputStream())
        val out = sock.getOutputStream()
        val first = readLine(input) ?: return
        val parts = first.split(" ")
        if (parts.size < 2) return
        val method = parts[0]
        val path = parts[1].substringBefore('?')
        val headers = HashMap<String, String>()
        var headerCount = 0
        var headerBytes = 0
        while (true) {
            val line = readLine(input) ?: return
            if (line.isEmpty()) break
            headerCount++
            headerBytes += line.length
            if (headerCount > 64 || headerBytes > 32_768) {
                return respond(out, 413, JSONObject().put("error", "too many request headers"))
            }
            val i = line.indexOf(':')
            if (i <= 0) return respond(out, 400, JSONObject().put("error", "malformed header"))
            val name = line.substring(0, i).trim().lowercase()
            if (name.isBlank() || headers.containsKey(name)) {
                return respond(out, 400, JSONObject().put("error", "duplicate or empty header"))
            }
            headers[name] = line.substring(i + 1).trim()
        }
        val isPairingRequest = method == "POST" && path == MasterServiceContract.PAIRING_ROUTE
        // Authenticate ordinary requests before accepting their bodies. This prevents
        // unauthenticated LAN peers from making the server buffer up to 1 MB per socket.
        if (!isPairingRequest && !authorized(headers)) {
            return respond(out, 401, JSONObject().put("error", "unauthorized"))
        }
        if (headers.containsKey("transfer-encoding")) {
            return respond(out, 400, JSONObject().put("error", "transfer-encoding is not supported"))
        }
        val rawLength = headers["content-length"]
        val len = when {
            rawLength == null -> 0
            rawLength.toIntOrNull() == null -> return respond(out, 400, JSONObject().put("error", "invalid content-length"))
            else -> rawLength.toInt()
        }
        if (len < 0 || len > 1_000_000) return respond(out, 413, JSONObject().put("error", "too large"))
        val buf = ByteArray(len)
        var off = 0
        while (off < len) { val n = input.read(buf, off, len - off); if (n < 0) return; off += n }
        val body = try {
            JSONObject(String(buf, Charsets.UTF_8).ifBlank { "{}" })
        } catch (_: Exception) {
            return respond(out, 400, JSONObject().put("error", "invalid JSON body"))
        }

        if (isPairingRequest) return pair(out, body)

        sock.soTimeout = 0
        when {
            method == "GET" && path == MasterServiceContract.STATUS_ROUTE -> respond(out, 200, JSONObject()
                .put("api", MasterServiceContract.API_VERSION).put("model", core.model().label)
                .put("modelReady", core.modelAvailable()))
            method == "GET" && path == MasterServiceContract.DIAGNOSTICS_ROUTE -> {
                val s = DeviceDiagnostics.read(context)
                val batteryValue: Any = s.batteryPercent.takeIf { it in 0..100 } ?: JSONObject.NULL
                respond(out, 200, JSONObject().put("battery", batteryValue).put("charging", s.isCharging)
                    .put("tempC", s.temperatureC?.toDouble() ?: JSONObject.NULL)
                    .put("ramFreeMb", s.ramAvailableMb).put("ramTotalMb", s.ramTotalMb).put("storageFreeGb", s.storageFreeGb))
            }
            method == "POST" && path == MasterServiceContract.CHAT_ROUTE -> stream(out, body.optString("message"))
            method == "POST" && path == MasterServiceContract.MODEL_COMPLETE_ROUTE -> {
                val source = body.optJSONArray("messages") ?: return respond(out, 400, JSONObject().put("error", "messages array required"))
                if (source.length() !in 1..128) return respond(out, 400, JSONObject().put("error", "invalid message count"))
                val messages = ArrayList<com.twinai.app.core.ai.ChatMessage>(source.length())
                var totalChars = 0
                for (i in 0 until source.length()) {
                    val item = source.optJSONObject(i) ?: return respond(out, 400, JSONObject().put("error", "invalid message"))
                    val role = item.optString("role"); val content = item.optString("content")
                    if (role !in setOf("system", "user", "assistant")) return respond(out, 400, JSONObject().put("error", "invalid role"))
                    totalChars += content.length
                    if (totalChars > 200_000) return respond(out, 413, JSONObject().put("error", "context too large"))
                    messages += com.twinai.app.core.ai.ChatMessage(role, content)
                }
                val model = core.model()
                if (!model.isReady()) return respond(out, 503, JSONObject().put("error", "Warehouse model is not ready"))
                val generated = runCatching { model.complete(messages) }
                    .getOrElse { return respond(out, 500, JSONObject().put("error", it.message ?: "model generation failed")) }
                respond(out, 200, JSONObject().put("text", generated))
            }
            method == "POST" && path == MasterServiceContract.TASK_ROUTE -> {
                val t = core.runTask(body.optString("prompt"))
                val steps = JSONArray()
                t.steps.forEach { steps.put(JSONObject().put("title", it.title).put("status", it.status.name).put("result", it.resultSummary ?: "")) }
                respond(out, 200, JSONObject().put("status", t.status.name).put("summary", t.finalSummary ?: "")
                    .put("error", t.error ?: "").put("steps", steps))
            }
            method == "GET" && path == MasterServiceContract.HISTORY_ROUTE -> {
                val arr = JSONArray()
                core.chatArchive.recent(500).forEach { arr.put(it) }
                respond(out, 200, JSONObject().put("messages", arr))
            }
            method == "POST" && path == "${MasterServiceContract.HISTORY_ROUTE}/delete" ->
                respond(out, 200, JSONObject().put("deleted", core.deleteConversationEntry(body.optString("id"))))
            method == "POST" && path == "${MasterServiceContract.HISTORY_ROUTE}/clear" ->
                respond(out, 200, JSONObject().put("deleted", core.clearConversationHistory()))
            method == "GET" && path == MasterServiceContract.SKILLS_ROUTE -> {
                val arr = JSONArray()
                core.skills.list().forEach { arr.put(it) }
                respond(out, 200, JSONObject().put("skills", arr))
            }
            method == "POST" && path == "${MasterServiceContract.SKILLS_ROUTE}/delete" ->
                respond(out, 200, JSONObject().put("deleted", core.skills.delete(body.optString("id"))))
            method == "POST" && path == "${MasterServiceContract.SKILLS_ROUTE}/clear" ->
                respond(out, 200, JSONObject().put("deleted", core.skills.clear()))
            method == "POST" && path == MasterServiceContract.SKILLS_ROUTE -> {
                val name = body.optString("name")
                val instructions = body.optString("instructions")
                if (name.isBlank() || instructions.isBlank()) respond(out, 400, JSONObject().put("error", "name and instructions required"))
                else {
                    val imported = core.skills.importSkill(body)
                    val id = body.optString("id").ifBlank { core.teachSkill(name, instructions, body.optString("tags")) }
                    respond(out, 200, JSONObject().put("id", id).put("imported", imported))
                }
            }
            method == "GET" && path == MasterServiceContract.PROJECTS_ROUTE -> {
                val arr = JSONArray(); core.listProjectFiles().forEach { arr.put(it) }
                respond(out, 200, JSONObject().put("files", arr))
            }
            method == "GET" && path == MasterServiceContract.MEMORY_ROUTE -> {
                val arr = JSONArray()
                core.memory.list(500).forEach { n ->
                    arr.put(JSONObject().put("id", n.id).put("text", n.text).put("tag", n.tag).put("createdAt", n.createdAt))
                }
                respond(out, 200, JSONObject().put("notes", arr))
            }
            method == "POST" && path == "${MasterServiceContract.MEMORY_ROUTE}/delete" ->
                respond(out, 200, JSONObject().put("deleted", core.memory.delete(body.optString("id"))))
            method == "POST" && path == "${MasterServiceContract.MEMORY_ROUTE}/clear" ->
                respond(out, 200, JSONObject().put("deleted", core.memory.clear()))
            method == "POST" && path == MasterServiceContract.MEMORY_ROUTE -> {
                val imported = core.memory.importNote(body)
                respond(out, 200, JSONObject().put("ok", true).put("imported", imported))
            }
            method == "GET" && path == "/v1/knowledge" -> {
                val arr = JSONArray(); core.knowledge.files().forEach { arr.put(it) }
                respond(out, 200, JSONObject().put("files", arr))
            }
            method == "POST" && path == "/v1/knowledge/add" -> {
                val name = core.knowledge.save(body.optString("name"), body.optString("text"))
                respond(out, 200, JSONObject().put("ok", true).put("name", name))
            }
            method == "POST" && path == "/v1/knowledge/delete" ->
                respond(out, 200, JSONObject().put("deleted", core.knowledge.delete(body.optString("name"))))
            method == "POST" && path == "/v1/knowledge/clear" ->
                respond(out, 200, JSONObject().put("deleted", core.knowledge.clear()))
            method == "POST" && path == "/v1/profile" -> {
                val added = core.profile.mergeFrom(body.optString("name"), body.optString("howToAddress"), emptyList())
                respond(out, 200, JSONObject().put("ok", true).put("factsAdded", added))
            }
            method == "POST" && path == "/v1/profile/add_fact" -> {
                val added = core.profile.mergeFrom("", "", listOf(
                    body.optString("category", "общее") to body.optString("text")
                ))
                respond(out, 200, JSONObject().put("ok", true).put("imported", added > 0))
            }
            method == "GET" && path == "/v1/profile" -> {
                val (name, howToAddress) = core.profile.identity()
                val facts = JSONArray()
                core.profile.facts().forEachIndexed { index, fact ->
                    facts.put(JSONObject().put("index", index).put("category", fact.first).put("text", fact.second))
                }
                respond(out, 200, JSONObject().put("name", name).put("howToAddress", howToAddress).put("facts", facts))
            }
            method == "POST" && path == "/v1/profile/delete_fact" ->
                respond(out, 200, JSONObject().put("deleted", core.profile.removeFact(body.optInt("index"))))
            method == "POST" && path == "/v1/profile/clear_facts" ->
                respond(out, 200, JSONObject().put("deleted", core.profile.clearFacts()))
            method == "POST" && path == "/v1/profile/clear_identity" -> {
                core.profile.clearIdentity()
                respond(out, 200, JSONObject().put("deleted", true))
            }
            else -> respond(out, 404, JSONObject().put("error", "not found"))
        }
    }

    private fun pair(out: OutputStream, body: JSONObject) {
        val now = System.currentTimeMillis()
        if (now < lockedUntil) return respond(out, 429, JSONObject().put("error", "locked"))
        val code = pairingCode
        if (code == null || now > pairingExpires || body.optString("code") != code) {
            if (++failedPairings >= 5) { lockedUntil = now + 60_000; failedPairings = 0; pairingCode = null }
            return respond(out, 403, JSONObject().put("error", "bad code"))
        }
        val raw = ByteArray(32).also { rng.nextBytes(it) }.joinToString("") { "%02x".format(it) }
        tokens.edit().putString(sha(raw), body.optString("device", "client").take(60)).apply()
        pairingCode = null
        respond(out, 200, JSONObject().put("token", raw))
    }

    private fun stream(out: OutputStream, message: String) {
        out.write("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nCache-Control: no-cache\r\nConnection: close\r\n\r\n".toByteArray())
        out.flush()
        fun send(o: JSONObject) { out.write(("data: $o\n\n").toByteArray(Charsets.UTF_8)); out.flush() }
        try {
            var streamed = false
            val answer = core.chat(message) { tok -> streamed = true; send(JSONObject().put("t", tok)) }
            if (!streamed && answer.isNotEmpty()) send(JSONObject().put("t", answer))
        } catch (e: Exception) { send(JSONObject().put("error", e.message ?: "error")) }
        send(JSONObject().put("done", true))
    }

    private fun respond(out: OutputStream, code: Int, json: JSONObject) {
        val data = json.toString().toByteArray(Charsets.UTF_8)
        val status = when (code) { 200 -> "OK"; 401 -> "Unauthorized"; 403 -> "Forbidden"; 404 -> "Not Found"; 413 -> "Payload Too Large"; 429 -> "Too Many Requests"; else -> "Error" }
        out.write("HTTP/1.1 $code $status\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: ${data.size}\r\nConnection: close\r\n\r\n".toByteArray())
        out.write(data); out.flush()
    }

    companion object {
        @Volatile var current: MasterServer? = null

        /** All active private IPv4 interfaces, including Wi-Fi, hotspot and Bluetooth PAN when exposed by Android. */
        fun localAddresses(): List<String> = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { network -> runCatching { network.isUp && !network.isLoopback }.getOrDefault(false) }
                .flatMap { network ->
                    network.inetAddresses.toList()
                        .filter { address ->
                            !address.isLoopbackAddress && address is java.net.Inet4Address && address.isSiteLocalAddress
                        }
                        .map { address -> "${network.name}: ${address.hostAddress}" }
                }
                .distinct()
                .sorted()
        }.getOrDefault(emptyList())

        fun localIp(): String? = localAddresses().firstOrNull()?.substringAfter(": ")
    }
}
