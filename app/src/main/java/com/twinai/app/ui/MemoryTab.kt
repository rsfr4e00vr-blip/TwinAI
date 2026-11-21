package com.twinai.app.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.twinai.app.connect.client.MasterClient
import com.twinai.app.core.TwinCore
import kotlin.concurrent.thread

private val memoryMainHandler = Handler(Looper.getMainLooper())
private fun memoryUi(block: () -> Unit) { memoryMainHandler.post(block) }
private data class MemoryRow(val id: String, val title: String, val detail: String)
private data class MemorySnapshot(
    val notes: List<MemoryRow>, val history: List<MemoryRow>, val profile: List<MemoryRow>,
    val documents: List<MemoryRow>, val skills: List<MemoryRow>
)

@Composable
fun MemoryTab(context: Context) {
    val core = remember { TwinCore.get(context) }
    val client = remember { MasterClient(context) }
    val remote = core.role == "client"
    var section by remember { mutableStateOf("Память") }
    var snapshot by remember { mutableStateOf(MemorySnapshot(emptyList(), emptyList(), emptyList(), emptyList(), emptyList())) }
    var status by remember { mutableStateOf("Данные хранятся на устройстве-Складе. Записи можно удалять по отдельности.") }
    var busy by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    fun refresh() {
        busy = true
        thread {
            val result = runCatching {
                if (remote) {
                    val profileJson = client.profile()
                    val facts = profileJson.optJSONArray("facts")
                    val profileRows = mutableListOf<MemoryRow>()
                    if (profileJson.optString("name").isNotBlank()) profileRows += MemoryRow("identity", profileJson.optString("name"), "Имя владельца")
                    if (facts != null) for (i in 0 until facts.length()) {
                        val f = facts.getJSONObject(i)
                        profileRows += MemoryRow(f.optInt("index").toString(), f.optString("text"), f.optString("category"))
                    }
                    MemorySnapshot(
                        client.memory().map { MemoryRow(it.optString("id"), it.optString("text"), "${it.optString("tag")} · ${it.optLong("createdAt")}") },
                        client.history(500).map { MemoryRow(it.optString("id"), it.optString("content"), "${it.optString("role")} · ${it.optLong("createdAt")}") },
                        profileRows,
                        client.knowledgeFiles().map { MemoryRow(it, it, "Документ базы знаний") },
                        client.skills().map { MemoryRow(it.optString("id"), it.optString("name"), it.optString("tags")) }
                    )
                } else {
                    val (name, _) = core.profile.identity()
                    val profileRows = mutableListOf<MemoryRow>()
                    if (name.isNotBlank()) profileRows += MemoryRow("identity", name, "Имя владельца")
                    core.profile.facts().forEachIndexed { index, fact -> profileRows += MemoryRow(index.toString(), fact.second, fact.first) }
                    MemorySnapshot(
                        core.memory.list(500).map { MemoryRow(it.id, it.text, "${it.tag} · ${it.createdAt}") },
                        core.chatArchive.recent(500).map { MemoryRow(it.optString("id"), it.optString("content"), "${it.optString("role")} · ${it.optLong("createdAt")}") },
                        profileRows,
                        core.knowledge.files().map { MemoryRow(it, it, "Документ базы знаний") },
                        core.skills.list().map { MemoryRow(it.optString("id"), it.optString("name"), it.optString("tags")) }
                    )
                }
            }
            memoryUi {
                result.onSuccess {
                    snapshot = it
                    status = "Загружено: ${it.notes.size} заметок · ${it.history.size} сообщений · ${it.documents.size} документов · ${it.skills.size} навыков"
                }.onFailure { status = "Не удалось загрузить данные: ${it.message}" }
                busy = false
            }
        }
    }

    LaunchedEffect(remote) { refresh() }
    val sections = listOf("Память", "История", "Профиль", "Документы", "Навыки")
    val rows = when (section) {
        "Память" -> snapshot.notes
        "История" -> snapshot.history
        "Профиль" -> snapshot.profile
        "Документы" -> snapshot.documents
        else -> snapshot.skills
    }

    fun deleteRow(row: MemoryRow) {
        if (busy) return
        busy = true
        thread {
            val ok = runCatching {
                when (section) {
                    "Память" -> if (remote) client.deleteMemory(row.id) else core.memory.delete(row.id)
                    "История" -> if (remote) client.deleteHistory(row.id) else core.deleteConversationEntry(row.id)
                    "Профиль" -> if (row.id == "identity") {
                        if (remote) client.clearProfileIdentity() else { core.profile.clearIdentity(); true }
                    } else if (remote) client.deleteProfileFact(row.id.toInt()) else core.profile.removeFact(row.id.toInt())
                    "Документы" -> if (remote) client.deleteKnowledge(row.id) else core.knowledge.delete(row.id)
                    else -> if (remote) client.deleteSkill(row.id) else core.skills.delete(row.id)
                }
            }.getOrDefault(false)
            memoryUi { status = if (ok) "Запись удалена со Склада" else "Не удалось удалить запись"; busy = false; refresh() }
        }
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (remote) "Память удалённого Склада" else "Память TwinAI · Склад", style = MaterialTheme.typography.titleLarge)
        Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            sections.forEach { name -> FilterChip(selected = section == name, onClick = { section = name }, label = { Text(name) }) }
        }
        if (rows.isEmpty()) Text("В этом разделе пока нет записей.")
        LazyColumn(Modifier.heightIn(max = 430.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(rows, key = { "${section}:${it.id}" }) { row -> MemoryCard(row, enabled = !busy) { deleteRow(row) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { refresh() }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(if (busy) "Загрузка…" else "Обновить") }
            Button(onClick = { confirmClear = true }, enabled = !busy && rows.isNotEmpty(), modifier = Modifier.weight(1f)) { Text("Очистить раздел") }
        }
    }

    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Удалить данные раздела?") },
        text = { Text("Удаление необратимо. Будут удалены данные раздела «$section» на Складе.") },
        confirmButton = {
            TextButton(onClick = {
                confirmClear = false
                busy = true
                thread {
                    val count = runCatching {
                        when (section) {
                            "Память" -> if (remote) client.clearMemory() else core.memory.clear()
                            "История" -> if (remote) client.clearHistory() else core.clearConversationHistory()
                            "Профиль" -> if (remote) {
                                val n = client.clearProfileFacts()
                                if (client.clearProfileIdentity()) n + 1 else n
                            } else {
                                val n = core.profile.clearFacts()
                                val hadName = core.profile.identity().first.isNotBlank()
                                core.profile.clearIdentity()
                                n + if (hadName) 1 else 0
                            }
                            "Документы" -> if (remote) client.clearKnowledge() else core.knowledge.clear()
                            else -> if (remote) client.clearSkills() else core.skills.clear()
                        }
                    }.getOrDefault(-1)
                    memoryUi { status = if (count >= 0) "Удалено элементов: $count" else "Ошибка удаления"; busy = false; refresh() }
                }
            }) { Text("Удалить") }
        },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Отмена") } }
    )
}

@Composable
private fun MemoryCard(row: MemoryRow, enabled: Boolean, onDelete: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(row.title, style = MaterialTheme.typography.bodyMedium)
            Text(row.detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = onDelete, enabled = enabled, contentPadding = PaddingValues(0.dp)) { Text("Удалить") }
        }
    }
}