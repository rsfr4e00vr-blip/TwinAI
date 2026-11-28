package com.twinai.app.core.tools

import android.content.Context
import com.twinai.app.DeviceDiagnostics
import com.twinai.app.core.agent.AgentTool
import com.twinai.app.core.agent.ToolResult
import com.twinai.app.core.memory.LocalMemoryStore
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.net.Proxy
import java.net.URL
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** All file tools are confined to this root (the projects folder). Symlink/.. escapes are rejected. */
class Sandbox(root: File) {
    val root: File = root.apply { mkdirs() }.canonicalFile
    fun resolve(rel: String): File {
        val f = File(root, rel).canonicalFile
        require(f.path == root.path || f.path.startsWith(root.path + File.separator)) { "Путь вне песочницы" }
        return f
    }
}

private fun args(input: String): JSONObject = runCatching { JSONObject(input) }.getOrElse { JSONObject() }

class ListFilesTool(private val sb: Sandbox) : AgentTool {
    override val name = "list_files"
    override val description = """list_files {"path":"."} — список файлов проекта"""
    override val requiresApproval = false
    override suspend fun execute(input: String): ToolResult {
        val dir = sb.resolve(args(input).optString("path", "."))
        if (!dir.isDirectory) return ToolResult(false, "Не папка")
        val lines = dir.listFiles().orEmpty().sortedBy { it.name }.take(200)
            .map { (if (it.isDirectory) "[dir] " else "") + it.name + (if (it.isFile) " (${it.length()} B)" else "") }
        return ToolResult(true, "${lines.size} элементов", lines.joinToString("\n"))
    }
}

class ReadFileTool(private val sb: Sandbox) : AgentTool {
    override val name = "read_file"
    override val description = """read_file {"path":"a/b.kt"} — прочитать текстовый файл"""
    override val requiresApproval = false
    override suspend fun execute(input: String): ToolResult {
        val f = sb.resolve(args(input).optString("path"))
        if (!f.isFile) return ToolResult(false, "Файл не найден")
        val content = f.inputStream().use { stream ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (total <= 1_000_000) {
                val read = stream.read(buffer, 0, minOf(buffer.size, 1_000_001 - total))
                if (read < 0) break
                out.write(buffer, 0, read)
                total += read
            }
            if (total > 1_000_000) return ToolResult(false, "Файл больше 1 МБ. Для больших файлов используй импорт документа в базу знаний.")
            out.toByteArray().toString(Charsets.UTF_8)
        }
        return ToolResult(true, "Прочитано не более 1 МБ (" + content.length + " символов)", content)
    }
}

class WriteFileTool(private val sb: Sandbox) : AgentTool {
    override val name = "write_file"
    override val description = """write_file {"path":"a/b.kt","content":"..."} — создать/перезаписать файл (нужно подтверждение)"""
    override val requiresApproval = true
    override suspend fun execute(input: String): ToolResult {
        val a = args(input)
        val content = a.optString("content")
        if (content.length > 200_000) return ToolResult(false, "Файл слишком большой")
        val f = sb.resolve(a.optString("path"))
        f.parentFile?.mkdirs()
        f.writeText(content)
        return ToolResult(true, "Записано ${content.length} символов в ${f.name}")
    }
}

class ZipProjectTool(private val sb: Sandbox) : AgentTool {
    override val name = "zip_project"
    override val description = """zip_project {"path":"myproject"} — упаковать папку в ZIP в _exports (нужно подтверждение)"""
    override val requiresApproval = true
    override suspend fun execute(input: String): ToolResult {
        val dir = sb.resolve(args(input).optString("path"))
        if (!dir.isDirectory || dir == sb.root || dir == sb.resolve("_exports")) return ToolResult(false, "Укажите обычную подпапку проекта, не корень и не _exports")
        val out = sb.resolve("_exports/${dir.name}.zip")
        out.parentFile?.mkdirs()
        val files = dir.walkTopDown().filter { it.isFile }.take(1001).toList()
        if (files.size > 1000) return ToolResult(false, "В архиве допускается не более 1000 файлов")
        val totalBytes = files.sumOf { it.length() }
        if (totalBytes > 100L * 1024L * 1024L) return ToolResult(false, "Размер исходных файлов превышает лимит архива 100 МБ")
        val tempOut = File(out.parentFile, out.name + ".tmp")
        var count = 0
        var writtenBytes = 0L
        try {
            ZipOutputStream(tempOut.outputStream()).use { zip ->
                files.forEach { file ->
                    zip.putNextEntry(ZipEntry(file.relativeTo(dir).path.replace(File.separatorChar, '/')))
                    file.inputStream().use { input ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            writtenBytes += read
                            if (writtenBytes > 100L * 1024L * 1024L) error("Исходные файлы изменились и превысили лимит 100 МБ")
                            zip.write(buffer, 0, read)
                        }
                    }
                    zip.closeEntry()
                    count++
                }
            }
            if (out.exists() && !out.delete()) error("Не удалось заменить старый ZIP")
            if (!tempOut.renameTo(out)) error("Не удалось завершить сохранение ZIP")
        } catch (error: Throwable) {
            tempOut.delete()
            throw error
        }
        return ToolResult(true, "Создан _exports/${dir.name}.zip, файлов: $count, исходный размер: $writtenBytes байт")
    }
}

class RememberTool(private val memory: LocalMemoryStore) : AgentTool {
    override val name = "remember"
    override val description = """remember {"text":"..."} — сохранить факт в долговременную память"""
    override val requiresApproval = false
    override suspend fun execute(input: String): ToolResult {
        val t = args(input).optString("text")
        if (t.isBlank()) return ToolResult(false, "Пустой текст")
        memory.add(t, "agent")
        return ToolResult(true, "Сохранено")
    }
}

class RecallTool(private val memory: LocalMemoryStore) : AgentTool {
    override val name = "recall"
    override val description = """recall {"query":"..."} — поиск по памяти"""
    override val requiresApproval = false
    override suspend fun execute(input: String): ToolResult {
        val hits = memory.search(args(input).optString("query"), 5)
        return ToolResult(true, "Найдено ${hits.size}", hits.joinToString("\n") { "- ${it.text}" })
    }
}

class DeviceStatusTool(private val context: Context) : AgentTool {
    override val name = "device_status"
    override val description = "device_status {} — батарея, температура, RAM, память телефона"
    override val requiresApproval = false
    override suspend fun execute(input: String): ToolResult {
        val s = DeviceDiagnostics.read(context)
        val battery = s.batteryPercent.takeIf { it in 0..100 }?.let { "$it%" } ?: "неизвестно"
        val text = "Батарея $battery, зарядка=${s.isCharging}, температура=${s.temperatureC ?: "н/д"}°C, " +
            "RAM свободно ${s.ramAvailableMb}/${s.ramTotalMb} МБ, хранилище свободно ${"%.1f".format(s.storageFreeGb)} ГБ"
        return ToolResult(true, text, text)
    }
}

class SaveKnowledgeTool(private val kb: com.twinai.app.core.memory.KnowledgeBase) : AgentTool {
    override val name = "save_knowledge"
    override val description = """save_knowledge {"name":"notes.md","text":"..."} — сохранить документ в базу знаний"""
    override val requiresApproval = false
    override suspend fun execute(input: String): ToolResult {
        val a = args(input)
        if (a.optString("text").isBlank()) return ToolResult(false, "Пустой текст")
        val n = kb.save(a.optString("name", "note.txt"), a.optString("text"))
        return ToolResult(true, "Сохранено в базе знаний: $n")
    }
}

class SearchKnowledgeTool(private val kb: com.twinai.app.core.memory.KnowledgeBase) : AgentTool {
    override val name = "search_knowledge"
    override val description = """search_knowledge {"query":"..."} — поиск по базе знаний (документы, код)"""
    override val requiresApproval = false
    override suspend fun execute(input: String): ToolResult {
        val hits = kb.search(args(input).optString("query"), 3)
        return ToolResult(true, "Найдено ${hits.size}", hits.joinToString("\n---\n") { "[${it.file}]\n${it.snippet}" })
    }
}

/**
 * Fetches public web pages only. DNS checks are repeated by the OkHttp resolver at the
 * socket-routing boundary, with redirects disabled and revalidated manually.
 */
class WebFetchTool : AgentTool {
    override val name = "web_fetch"
    override val description = """web_fetch {"url":"https://..."} — загрузить текст публичной веб-страницы (нужно подтверждение, без доступа к локальным сетям)"""
    override val requiresApproval = true

    private val httpClient by lazy {
        OkHttpClient.Builder()
            .dns(PublicWebUrlPolicy.connectionDns())
            .proxy(Proxy.NO_PROXY)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    override suspend fun execute(input: String): ToolResult {
        val requested = args(input).optString("url")
        return runCatching {
            var current = PublicWebUrlPolicy.validate(requested)
            var redirects = 0
            while (true) {
                val request = Request.Builder()
                    .url(current.toString())
                    .header("User-Agent", "TwinAI/0.18")
                    .header("Accept", "text/html,text/plain,application/json,application/xhtml+xml,text/xml")
                    .get()
                    .build()
                val response = httpClient.newCall(request).execute()
                try {
                    if (response.code in 300..399) {
                        if (redirects >= 5) return ToolResult(false, "Слишком много перенаправлений")
                        val location = response.header("Location")
                            ?: return ToolResult(false, "Сервер вернул перенаправление без адреса")
                        val redirected = runCatching { URL(current, location).toString() }
                            .getOrElse { return ToolResult(false, "Некорректный адрес перенаправления") }
                        current = PublicWebUrlPolicy.validate(redirected)
                        redirects++
                        continue
                    }
                    if (!response.isSuccessful) return ToolResult(false, "HTTP ${response.code}")
                    val body = response.body ?: return ToolResult(false, "Пустой ответ сайта")
                    val mime = body.contentType()?.let { it.toString().substringBefore(';').trim().lowercase() }.orEmpty()
                    if (mime !in setOf("text/html", "text/plain", "application/json", "application/xhtml+xml", "text/xml")) {
                        return ToolResult(false, "TwinAI не загружает этот тип содержимого: " + mime.ifBlank { "не указан" })
                    }
                    val rawBytes = body.byteStream().use { stream ->
                        val out = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        var total = 0
                        while (total < 300_000) {
                            val read = stream.read(buffer, 0, minOf(buffer.size, 300_000 - total))
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            total += read
                        }
                        out.toByteArray()
                    }
                    val charset = body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
                    val raw = rawBytes.toString(charset)
                    val text = raw.replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ")
                        .replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim().take(8000)
                    return ToolResult(true, "Загружено до 300 КБ с публичного сайта: " + text.length + " символов", text)
                } finally {
                    response.close()
                }
            }
            @Suppress("UNREACHABLE_CODE")
            ToolResult(false, "Не удалось завершить перенаправление")
        }.getOrElse { ToolResult(false, it.message ?: "Не удалось загрузить страницу") }
    }
}

class BackupTool(private val backup: com.twinai.app.core.memory.BackupManager) : AgentTool {
    override val name = "backup"
    override val description = "backup {} — резервная копия памяти и базы знаний на Складе"
    override val requiresApproval = false
    override suspend fun execute(input: String): ToolResult {
        val f = backup.create()
        return ToolResult(true, "Создана копия ${f.name} (${f.length()} B)")
    }
}

class RestoreTool(private val backup: com.twinai.app.core.memory.BackupManager) : AgentTool {
    override val name = "restore_latest"
    override val description = "restore_latest {} — восстановить память и знания из последней копии (нужно подтверждение)"
    override val requiresApproval = true
    override suspend fun execute(input: String): ToolResult {
        val n = backup.restoreLatest()
        return if (n < 0) ToolResult(false, "Резервных копий нет") else ToolResult(true, "Восстановлено файлов: $n")
    }
}

class BatteryAdviceTool(private val context: Context) : AgentTool {
    override val name = "battery_advice"
    override val description = "battery_advice {} — анализ батареи, температуры, RAM и эвристика подозрительных «ускорителей» (только советы, удаление вручную)"
    override val requiresApproval = false
    override suspend fun execute(input: String): ToolResult {
        val s = DeviceDiagnostics.read(context)
        val a = com.twinai.app.BatteryAdvisor.analyze(context, s)
        val body = buildString {
            appendLine(a.summary)
            a.actions.forEach { appendLine("• $it") }
            if (a.suspectPackages.isNotEmpty()) {
                appendLine("Подозрительные по имени приложения:")
                a.suspectPackages.forEach { appendLine("- $it") }
            }
            appendLine("Удаление приложений — только через системный экран Android с вашего согласия.")
        }
        return ToolResult(true, a.summary, body)
    }
}
