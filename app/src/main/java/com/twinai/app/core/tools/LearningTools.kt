package com.twinai.app.core.tools

import android.content.Context
import com.twinai.app.core.agent.AgentTool
import com.twinai.app.core.agent.ToolResult
import com.twinai.app.core.memory.SkillLibrary
import com.twinai.app.core.memory.UserProfile
import org.json.JSONObject
import java.io.File

private fun learnArgs(input: String): JSONObject = runCatching { JSONObject(input) }.getOrElse { JSONObject() }

/** Stores user-taught procedures as reusable skills; this is RAG/skill learning, not weight fine-tuning. */
class TeachSkillTool(private val skills: SkillLibrary) : AgentTool {
    override val name = "teach_skill"
    override val description = """teach_skill {"name":"готовка пасты","instructions":"шаги...","tags":"еда,кухня"} — выучить новую методику от пользователя"""
    override val requiresApproval = false
    override suspend fun execute(input: String): ToolResult {
        val a = learnArgs(input)
        val name = a.optString("name").trim()
        val instructions = a.optString("instructions").trim()
        if (name.isBlank() || instructions.isBlank()) return ToolResult(false, "Нужны name и instructions")
        return runCatching {
            skills.teach(name, instructions, a.optString("tags"))
            ToolResult(true, "Выучила навык «$name» — буду использовать, когда это уместно")
        }.getOrElse { ToolResult(false, it.message ?: "Ошибка сохранения навыка") }
    }
}

class LearnFactTool(private val profile: UserProfile) : AgentTool {
    override val name = "learn_fact"
    override val description = """learn_fact {"fact":"пользователь любит кофе без сахара","category":"предпочтения"} — запомнить факт о пользователе"""
    override val requiresApproval = false
    override suspend fun execute(input: String): ToolResult {
        val a = learnArgs(input)
        val fact = a.optString("fact").trim()
        if (fact.isBlank()) return ToolResult(false, "Пустой факт")
        return ToolResult(true, profile.addFact(fact, a.optString("category", "общее")))
    }
}

/** Video generation is routed only to a user-configured endpoint; no fake local generation claims. */
class VideoTool(context: Context) : AgentTool {
    private val prefs = context.getSharedPreferences("twinai_core", Context.MODE_PRIVATE)
    override val name = "make_video"
    override val description = """make_video {"prompt":"кот в космосе, 5 сек"} — создать видео через подключённый внешний сервис"""
    override val requiresApproval = true

    var endpoint: String
        get() = prefs.getString("video_endpoint", "") ?: ""
        set(v) { prefs.edit().putString("video_endpoint", v.trim().trimEnd('/')).apply() }

    override suspend fun execute(input: String): ToolResult {
        val prompt = learnArgs(input).optString("prompt").trim()
        if (prompt.isBlank()) return ToolResult(false, "Нужен prompt — что должно быть в видео")
        val ep = endpoint
        if (ep.isBlank()) return ToolResult(false,
            "Видеогенерация не подключена",
            "Локальная GGUF-модель генерирует текст, а не видео. Укажи endpoint ComfyUI или другого сервиса; без него видео не создаётся.")
        return runCatching {
            val conn = java.net.URL(ep).openConnection() as java.net.HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 15_000
            conn.readTimeout = 120_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(JSONObject().put("prompt", prompt).toString().toByteArray()) }
            if (conn.responseCode !in 200..299) return ToolResult(false, "Сервис вернул HTTP ${conn.responseCode}")
            val body = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }.take(20_000)
            val url = runCatching { JSONObject(body).optString("url") }.getOrDefault("")
            if (url.isBlank()) ToolResult(true, "Сервис принял задачу", body.take(2000))
            else ToolResult(true, "Видео готово", url)
        }.getOrElse { ToolResult(false, "Сбой обращения к сервису: ${it.message}") }
    }
}

/** Imports user-provided text files into the Warehouse knowledge base. */
class TrainingImportTool(context: Context, private val onImport: (name: String, text: String) -> String) : AgentTool {
    private val inbox = File(context.getExternalFilesDir(null) ?: context.filesDir, "training_inbox").apply { mkdirs() }
    override val name = "import_training"
    override val description = """import_training {} — импортировать .txt/.md/.csv/.json из папки training_inbox в базу знаний"""
    override val requiresApproval = false

    override suspend fun execute(input: String): ToolResult {
        val files = inbox.listFiles { f ->
            f.isFile && f.extension.lowercase() in listOf("txt", "md", "csv", "json")
        }.orEmpty()
        if (files.isEmpty()) return ToolResult(false, "Папка обучения пуста",
            "Положи туда .txt/.md/.csv файлы — я импортирую их в базу знаний и буду использовать при ответах.")
        val ok = mutableListOf<String>()
        val fail = mutableListOf<String>()
        files.take(50).forEach { f ->
            runCatching {
                val text = f.inputStream().use { stream ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    var total = 0
                    while (total <= 100_000) {
                        val read = stream.read(buffer, 0, minOf(buffer.size, 100_001 - total))
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        total += read
                    }
                    require(total <= 100_000) { "Файл больше 100 КБ: ${f.name}" }
                    out.toByteArray().toString(Charsets.UTF_8)
                }
                onImport(f.name, text)
            }.onSuccess { ok += f.name }.onFailure { fail += f.name }
        }
        return ToolResult(ok.isNotEmpty(), "Импортировано: ${ok.size}, ошибок: ${fail.size}",
            (ok.map { "+ $it" } + fail.map { "- $it" }).joinToString("\n"))
    }
}