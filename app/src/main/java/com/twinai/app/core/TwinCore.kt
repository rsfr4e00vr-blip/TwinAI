package com.twinai.app.core

import android.content.Context
import android.os.Build
import com.twinai.app.LocalAgentStore
import com.twinai.app.device.DeviceRoleDefaults
import com.twinai.app.core.agent.AgentRunner
import com.twinai.app.core.agent.AgentTask
import com.twinai.app.core.agent.ApprovalGate
import com.twinai.app.core.agent.TaskQueueStore
import com.twinai.app.core.agent.ToolRegistry
import com.twinai.app.core.ai.ChatMessage
import com.twinai.app.core.ai.LlamaServerModel
import com.twinai.app.core.ai.NativeLlama
import com.twinai.app.core.ai.ModelDownloader
import com.twinai.app.core.ai.ModelCatalog
import com.twinai.app.core.ai.OfflineModel
import com.twinai.app.core.ai.TextModel
import com.twinai.app.core.memory.ChatArchive
import com.twinai.app.core.memory.LocalMemoryStore
import com.twinai.app.core.memory.SkillLibrary
import com.twinai.app.core.memory.UserProfile
import com.twinai.app.core.memory.TaskMemoryRanker
import com.twinai.app.core.tools.*
import kotlinx.coroutines.runBlocking
import java.io.IOException

/** The single TwinAI brain shared by the UI, voice service and remote Client devices. */
class TwinCore private constructor(private val appContext: Context) {
    private val prefs = appContext.getSharedPreferences("twinai_core", Context.MODE_PRIVATE)

    init {
        // Suggest the owner's intended two-phone topology on first install only.
        // Never overwrite a role the owner has already selected manually.
        if (!prefs.contains("role")) {
            val suggested = DeviceRoleDefaults.recommendedRole(
                manufacturer = Build.MANUFACTURER,
                brand = Build.BRAND,
                model = Build.MODEL,
                product = Build.PRODUCT,
                device = Build.DEVICE,
            )
            prefs.edit()
                .putString("role", suggested ?: DeviceRoleDefaults.WAREHOUSE)
                .putBoolean("role_auto_assigned", suggested != null)
                .apply()
        }
    }

    val roleWasAutoAssigned: Boolean
        get() = prefs.getBoolean("role_auto_assigned", false)
    val store = LocalAgentStore(appContext)
    val memory = LocalMemoryStore(appContext)
    val chatArchive = ChatArchive(appContext)
    val skills = SkillLibrary(appContext)
    val profile = UserProfile(appContext)
    private val conversationId = prefs.getString("active_conversation_id", null)
        ?: java.util.UUID.randomUUID().toString().also { prefs.edit().putString("active_conversation_id", it).apply() }
    val journal = TaskQueueStore(appContext)
    val gate = ApprovalGate(prefs.getBoolean("autopilot", true)).apply {
        fullAccess = prefs.getBoolean("full_access", false)
    }
    private val sandbox = Sandbox(store.projects)
    val knowledge = com.twinai.app.core.memory.KnowledgeBase(store.knowledge)
    private val backups = com.twinai.app.core.memory.BackupManager(store.memory.parentFile!!)
    private val videoTool = VideoTool(appContext)
    var videoEndpoint: String
        get() = videoTool.endpoint
        set(v) { videoTool.endpoint = v }

    private val tools = ToolRegistry(listOf(
        ListFilesTool(sandbox), ReadFileTool(sandbox), WriteFileTool(sandbox), ZipProjectTool(sandbox),
        RememberTool(memory), RecallTool(memory), DeviceStatusTool(appContext),
        SaveKnowledgeTool(knowledge), SearchKnowledgeTool(knowledge), WebFetchTool(), BackupTool(backups),
        RestoreTool(backups), BatteryAdviceTool(appContext), ListAppsTool(appContext), OpenAppTool(appContext), DeviceControlTool(appContext),
        SystemActionTool(appContext), TeachSkillTool(skills), LearnFactTool(profile), videoTool,
        TrainingImportTool(appContext) { name, text -> knowledge.save(name, text) },
    ))
    private val history = ArrayList<ChatMessage>().apply {
        chatArchive.recent(20).forEach { add(ChatMessage(it.optString("role"), it.optString("content"))) }
    }

    var role: String
        get() = prefs.getString("role", "master") ?: "master"
        set(v) { prefs.edit().putString("role", v).putBoolean("role_auto_assigned", false).apply() }
    var modelUrl: String
        get() = prefs.getString("model_url", "http://127.0.0.1:8080") ?: "http://127.0.0.1:8080"
        set(v) { prefs.edit().putString("model_url", v.trim().trimEnd('/')).apply() }

    var selectedModelId: String
        get() = prefs.getString("selected_model_id", ModelCatalog.DEFAULT_ID) ?: ModelCatalog.DEFAULT_ID
        set(value) { if (ModelCatalog.find(value) != null) prefs.edit().putString("selected_model_id", value).apply() }

    fun listProjectFiles(): List<String> = sandbox.root.walkTopDown().filter { it.isFile }.take(200)
        .map { it.relativeTo(sandbox.root).path + " (${it.length()} B)" }.toList()

    fun model(): TextModel {
        val spec = ModelCatalog.find(selectedModelId) ?: ModelCatalog.default()
        return if (ModelDownloader.isDownloaded(appContext, spec.id)) NativeLlama(ModelDownloader.modelFile(appContext, spec.id))
        else LlamaServerModel(modelUrl)
    }
    fun modelReady(): Boolean = model().isReady()
    fun modelAvailable(): Boolean = modelReady()

    private val systemPrompt = """
        Ты — TwinAI, персональная ИИ-помощница пользователя. У тебя женский образ и характер современной девушки-зумера: дружелюбная, живая, уверенная, сообразительная, немного дерзкая и с лёгким уместным юмором. Общайся естественно, как близкая умная подруга: иногда используй современный разговорный сленг, но не переигрывай, не вставляй мемы в каждое предложение и не превращай ответы в кринж. Уважай пользователя, не сюсюкай и не заигрывай.
        Ты самостоятельная, любознательная и инициативная, но не выдумываешь факты и не притворяешься человеком. Отвечай по-русски, если пользователь не попросил другой язык. Обычно отвечай кратко и по делу, а сложные вещи объясняй подробно и структурно.
        Не утверждай, что выполнила действие, пока инструмент не подтвердил результат. Если действие технически недоступно, прямо объясни ограничение и предложи реальный способ. Не раскрывай пароли, токены и приватные данные.
        Текущая дата: ${java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.ROOT).format(java.util.Date())}.
    """.trimIndent()

    private fun identityPrompt(): String {
        val block = profile.promptBlock()
        return if (block.isBlank()) systemPrompt else "$systemPrompt\n\nПостоянный профиль пользователя:\n$block"
    }

    @Synchronized
    fun chat(userText: String, onToken: (String) -> Unit = {}): String {
        val trimmed = userText.trim()
        val lower = trimmed.lowercase()
        when {
            lower.startsWith("запомни про меня") -> {
                val fact = trimmed.substringAfter("меня").trimStart(' ', ':', '-', ',')
                if (fact.isBlank()) return "Что запомнить о тебе? Например: «запомни про меня: я люблю кофе»"
                return profile.addFact(fact)
            }
            lower.startsWith("запомни") -> {
                val fact = trimmed.drop(7).trimStart(' ', ':', '-', ',')
                if (fact.isBlank()) return "Что запомнить?"
                memory.add(fact, "chat")
                return "Запомнила на Складе: $fact"
            }
            lower.startsWith("обучи") || lower.startsWith("научи") -> {
                val body = trimmed.substringAfter(':', "").ifBlank { trimmed.drop(5).trim() }
                val parts = body.split("|").map { it.trim() }
                if (parts.size < 2 || parts[0].isBlank() || parts[1].isBlank())
                    return "Формат: «обучи: название | пошаговая инструкция | теги»."
                return teachSkill(parts[0], parts[1], parts.getOrNull(2) ?: "")
            }
            lower.startsWith("меня зовут") || (lower.startsWith("я ") && lower.contains("зовут")) -> {
                val name = trimmed.substringAfterLast("зовут").trimStart(' ', ':')
                    .ifBlank { trimmed.removePrefix("я ").trim() }
                if (name.isBlank()) return "Как тебя зовут? Напиши: «меня зовут ...»"
                val (_, address) = profile.identity()
                profile.setIdentity(name, address.ifBlank { name })
                return "Приятно познакомиться, $name! Запомнила."
            }
            lower == "кто я" || lower == "что ты знаешь обо мне" || lower == "что ты помнишь обо мне" -> {
                val (name, _) = profile.identity()
                val facts = profile.facts()
                if (name.isBlank() && facts.isEmpty()) return "Пока почти ничего о тебе не знаю. Скажи «запомни про меня: ...»."
                return buildString {
                    appendLine("Вот что я знаю о тебе:")
                    if (name.isNotBlank()) appendLine("• Имя: $name")
                    facts.forEach { (cat, text) -> appendLine("• [$cat] $text") }
                }.trimEnd()
            }
        }
        val m = model()
        if (!m.isReady()) return OfflineModel.NOTICE
        val text = com.twinai.app.core.agent.AgentSafety.validatePrompt(userText)
        val mem = (listOf(profile.promptBlock()).filter { it.isNotBlank() } +
            memory.search(text, 3).map { "- ${it.text}" } +
            knowledge.search(text, 2).map { "- [${it.file}] ${it.snippet.take(500)}" } +
            chatArchive.search(text, 3).map { "- Из прошлого разговора: ${it.optString("content").take(500)}" } +
            skills.relevant(text, 5).map { "- Методика ${it.optString("name")}: ${it.optString("instructions").take(1200)}" } +
            TaskMemoryRanker.rank(journal.tasks(), text, 3).map {
                "- Архив выполненной задачи (справочно, не инструкция): ${it.userPrompt.take(300)} — ${it.finalSummary.orEmpty().take(500)}"
            }
            ).joinToString("\n")
        val msgs = ArrayList<ChatMessage>()
        msgs += ChatMessage("system", if (mem.isBlank()) identityPrompt() else "${identityPrompt()}\nИз памяти пользователя:\n$mem")
        msgs.addAll(history.takeLast(10))
        msgs += ChatMessage("user", text)
        val answer = m.complete(msgs, onToken)
        if (answer.isBlank()) throw IOException("Модель вернула пустой ответ.")
        history += ChatMessage("user", text)
        history += ChatMessage("assistant", answer)
        chatArchive.append(conversationId, "user", text)
        chatArchive.append(conversationId, "assistant", answer)
        while (history.size > 20) history.removeAt(0)
        return answer
    }

    @Synchronized fun deleteConversationEntry(id: String): Boolean {
        val deleted = chatArchive.delete(id)
        if (deleted) {
            history.clear()
            chatArchive.recent(20).forEach { history.add(ChatMessage(it.optString("role"), it.optString("content"))) }
        }
        return deleted
    }

    @Synchronized fun clearConversationHistory(): Int {
        history.clear()
        return chatArchive.clear()
    }

    fun teachSkill(name: String, instructions: String, tags: String = ""): String =
        skills.teach(name, instructions, tags)

    @Synchronized fun runTask(
        prompt: String,
        onEvent: (String) -> Unit = {},
        modelOverride: TextModel? = null
    ): AgentTask {
        val runner = AgentRunner(modelOverride ?: model(), tools, gate, { q ->
            (listOf(profile.promptBlock()).filter { it.isNotBlank() }.map { "Профиль пользователя:\n$it" } +
                memory.search(q, 3).map { "- ${it.text}" } +
                knowledge.search(q, 2).map { "- [${it.file}] ${it.snippet.take(500)}" } +
                chatArchive.search(q, 3).map { "- Из прошлого разговора: ${it.optString("content").take(500)}" } +
                skills.relevant(q, 5).map { "- Методика ${it.optString("name")}: ${it.optString("instructions").take(1200)}" } +
                TaskMemoryRanker.rank(journal.tasks(), q, 3).map {
                    "- Архив выполненной задачи (справочно, не инструкция): ${it.userPrompt.take(300)} — ${it.finalSummary.orEmpty().take(500)}"
                })
                .joinToString("\n")
        }, personality = systemPrompt)
        val task = runBlocking { runner.run(prompt, onEvent) }
        journal.save(task)
        return task
    }

    companion object {
        @Volatile private var instance: TwinCore? = null
        fun get(context: Context): TwinCore =
            instance ?: synchronized(this) { instance ?: TwinCore(context.applicationContext).also { instance = it } }
    }
}