package com.twinai.app.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.twinai.app.connect.client.MasterClient
import com.twinai.app.connect.client.WarehouseTextModel
import com.twinai.app.connect.client.WarehouseDiscovery
import com.twinai.app.connect.master.MasterServer
import com.twinai.app.connect.master.MasterService
import com.twinai.app.connect.master.WarehouseRelayClient
import com.twinai.app.core.TwinCore
import com.twinai.app.core.agent.ApprovalGate
import com.twinai.app.core.ai.ModelManager
import com.twinai.app.core.ai.ModelDownloader
import com.twinai.app.core.ai.ModelCatalog
import com.twinai.app.core.ai.LlamaServerModel
import java.io.File
import java.util.Locale
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val mainHandler = Handler(Looper.getMainLooper())
private fun ui(block: () -> Unit) { mainHandler.post(block) }
private val card = Color(0xFF182630)
private val accent = Color(0xFF67DCA3)
private val muted = Color(0xFFB7C7D5)

private data class Msg(val mine: Boolean, val text: String)

@Composable
private fun Bubble(m: Msg) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (m.mine) Arrangement.End else Arrangement.Start) {
        Box(
            Modifier.widthIn(max = 300.dp)
                .background(if (m.mine) Color(0xFF1F4E79) else Color(0xFF22313D), RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) { Text(m.text, color = Color.White) }
    }
}

@Composable
fun ChatTab(context: Context) {
    val core = remember { TwinCore.get(context) }
    val client = remember { MasterClient(context) }
    val isClient = core.role == "client"
    val agentModePrefs = remember { context.getSharedPreferences("twinai_chat_ui", Context.MODE_PRIVATE) }
    val msgs = remember { mutableStateListOf<Msg>() }
    var skillName by remember { mutableStateOf("") }
    var skillBody by remember { mutableStateOf("") }
    var skillStatus by remember { mutableStateOf("") }
    LaunchedEffect(isClient) {
        if (msgs.isEmpty()) runCatching {
            val archived = withContext(Dispatchers.IO) {
                if (isClient && client.paired) client.history(60) else if (!isClient) core.chatArchive.recent(60) else emptyList()
            }
            archived.forEach { item ->
                val role = item.optString("role")
                if (role == "user" || role == "assistant") msgs.add(Msg(role == "user", item.optString("content")))
            }
        }
    }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    // Agent mode is the default so a command is treated as an action request, not merely chat.
    var agentMode by remember { mutableStateOf(agentModePrefs.getBoolean("agent_mode", true)) }
    var speak by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<ApprovalGate.Request?>(null) }
    val tts = remember { mutableStateOf<TextToSpeech?>(null) }

    DisposableEffect(Unit) {
        core.gate.onPending = { r -> ui { pending = r } }
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                // Keep the voice selected by Android; TwinAI does not force a named voice.
                engine?.setLanguage(Locale("ru", "RU"))
            }
        }
        tts.value = engine
        onDispose { core.gate.onPending = null; engine?.shutdown() }
    }

    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val list = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
        if (r.resultCode == Activity.RESULT_OK && !list.isNullOrEmpty()) input = list[0]
    }

    Card(colors = CardDefaults.cardColors(containerColor = card), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (isClient) "Мастер → Склад" else "Склад (локально)", color = accent, fontWeight = FontWeight.Bold)
            if (msgs.isEmpty()) Text("Напишите сообщение или команду «запомни …». История сохраняется на Складе.", color = Color(0xFF9EADBD))
            msgs.forEach { Bubble(it) }
            Text("Обучить навыку", color = accent, fontWeight = FontWeight.Bold)
            OutlinedTextField(value = skillName, onValueChange = { skillName = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Название методики") })
            OutlinedTextField(value = skillBody, onValueChange = { skillBody = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Инструкции и правила") }, minLines = 2)
            Button(enabled = skillName.isNotBlank() && skillBody.isNotBlank(), onClick = {
                val n = skillName.trim(); val b = skillBody.trim()
                thread {
                    val result = runCatching { if (isClient) client.teachSkill(n, b) else core.teachSkill(n, b) }
                    ui { skillStatus = result.fold({ "Навык сохранён в Warehouse" }, { "Ошибка: ${it.message}" }); if (result.isSuccess) { skillName = ""; skillBody = "" } }
                }
            }) { Text("Сохранить навык на Складе") }
            if (skillStatus.isNotBlank()) Text(skillStatus, color = muted)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = agentMode, onCheckedChange = {
                    agentMode = it
                    agentModePrefs.edit().putBoolean("agent_mode", it).apply()
                })
                Spacer(Modifier.width(8.dp)); Text("Режим агента (инструменты)", color = muted)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = speak, onCheckedChange = { speak = it })
                Spacer(Modifier.width(8.dp)); Text("Озвучивать ответы", color = muted)
            }
            OutlinedTextField(value = input, onValueChange = { input = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Сообщение") })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    runCatching {
                        speech.launch(
                            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                        )
                    }
                }) { Text("Голос") }
                Button(enabled = !busy && input.isNotBlank(), modifier = Modifier.weight(1f), onClick = {
                    val text = input.trim(); input = ""; busy = true
                    msgs.add(Msg(true, text))
                    val idx = msgs.size
                    msgs.add(Msg(false, "…"))
                    TwinState.mode.value = AvatarMode.THINKING
                    thread {
                        val acc = StringBuilder()
                        val result = try {
                            if (agentMode) {
                                val t = if (isClient) core.runTask(text, modelOverride = WarehouseTextModel(client)) else core.runTask(text)
                                if (t.status == com.twinai.app.core.agent.TaskStatus.SUCCEEDED) t.finalSummary ?: "Задача выполнена."
                                else "Не выполнено: " + (t.error ?: t.status.name)
                            } else {
                                val onTok = { tok: String ->
                                    acc.append(tok)
                                    val s = acc.toString()
                                    ui { TwinState.mode.value = AvatarMode.ANSWERING; msgs[idx] = Msg(false, s) }
                                }
                                if (isClient) client.chat(text, onTok) else core.chat(text, onTok)
                            }
                        } catch (e: Exception) { "Ошибка: ${e.message}" }
                        ui {
                            msgs[idx] = Msg(false, result.ifBlank { "(пустой ответ)" })
                            busy = false
                            TwinState.mode.value = AvatarMode.IDLE
                            if (speak) tts.value?.speak(result, TextToSpeech.QUEUE_FLUSH, null, "twin")
                        }
                    }
                }) { Text(if (busy) "Думаю…" else "Отправить") }
            }
        }
    }
    pending?.let { r ->
        AlertDialog(
            onDismissRequest = { core.gate.answer(false) },
            title = { Text("Разрешить действие агента?") },
            text = { Text("${r.tool}\n${r.args}") },
            confirmButton = { TextButton(onClick = { core.gate.answer(true) }) { Text("Разрешить") } },
            dismissButton = { TextButton(onClick = { core.gate.answer(false) }) { Text("Отклонить") } },
        )
    }
}

@Composable
fun ProjectsTab(context: Context) {
    val core = remember { TwinCore.get(context) }
    val client = remember { MasterClient(context) }
    val isClient = core.role == "client"
    var files by remember { mutableStateOf<List<String>>(emptyList()) }
    var note by remember { mutableStateOf("") }
    Card(colors = CardDefaults.cardColors(containerColor = card), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Проекты на Складе", color = accent, fontWeight = FontWeight.Bold)
            Button(modifier = Modifier.fillMaxWidth(), onClick = {
                thread {
                    try {
                        val list = if (isClient) client.projects() else core.listProjectFiles()
                        ui { files = list; note = if (list.isEmpty()) "Проектов пока нет. Попросите агента создать файл." else "" }
                    } catch (e: Exception) { ui { note = "Не удалось: ${e.message}" } }
                }
            }) { Text("Обновить список") }
            if (note.isNotBlank()) Text(note, color = Color(0xFF9EADBD))
            files.forEach { Text(it, color = Color.White) }
        }
    }
}

@Composable
fun DevicesTab(context: Context) {
    val core = remember { TwinCore.get(context) }
    val client = remember { MasterClient(context) }
    var role by remember { mutableStateOf(core.role) }
    var fullAccess by remember { mutableStateOf(core.gate.fullAccess) }
    var info by remember { mutableStateOf("") }
    var anim by remember { mutableStateOf(TwinState.animations.value) }
    Card(colors = CardDefaults.cardColors(containerColor = card), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Twin Connect", color = Color.White, style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = role == "master", onClick = { role = "master"; core.role = "master" }, label = { Text("Склад") })
                FilterChip(selected = role == "client", onClick = { role = "client"; core.role = "client" }, label = { Text("Мастер") })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = fullAccess, onCheckedChange = {
                    fullAccess = it
                    core.gate.fullAccess = it
                    context.getSharedPreferences("twinai_core", Context.MODE_PRIVATE)
                        .edit().putBoolean("full_access", it).apply()
                })
                Spacer(Modifier.width(8.dp))
                Text("Полный доступ: выполнять действия без отдельных подтверждений", color = if (fullAccess) Color(0xFFE0B86B) else muted)
            }
            Text("Включай только если сам управляешь телефоном. Это снимает подтверждения TwinAI, но не обходит разрешения Android, защищённые экраны и системные ограничения.", color = muted, style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = anim, onCheckedChange = { anim = it; TwinState.animations.value = it })
                Spacer(Modifier.width(8.dp)); Text("Анимация аватара (расходует батарею)", color = muted)
            }
            if (role == "master") MasterPanel(context, core) { info = it } else ClientPanel(context, client) { info = it }
            if (info.isNotBlank()) Text(info, color = muted)
            Text("Можно подключаться через Wi-Fi, мобильный интернет 4G/5G, точку доступа или VPN. Для доступа через интернет укажи HTTPS-адрес шлюза либо VPN-IP Склада. Не открывай обычный HTTP-порт в публичный интернет.", color = Color(0xFFE0B86B), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun MasterPanel(context: Context, core: TwinCore, say: (String) -> Unit) {
    var url by remember { mutableStateOf(core.modelUrl) }
    var autopilot by remember { mutableStateOf(core.gate.autopilot) }
    var code by remember { mutableStateOf<String?>(MasterServer.current?.pairingCode) }
    var serverAddress by remember { mutableStateOf(MasterServer.localAddresses().joinToString("\n") { "$it:8765" }.ifBlank { "Поиск адреса…" }) }
    var selectedId by remember { mutableStateOf(core.selectedModelId) }
    var installed by remember { mutableStateOf(ModelDownloader.isDownloaded(context, selectedId)) }
    var downloadBusy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var serverStatus by remember { mutableStateOf("") }
    var relayUrl by remember { mutableStateOf(WarehouseRelayClient.savedBase(context)) }
    var relayClientAddress by remember { mutableStateOf(if (relayUrl.isNotBlank()) WarehouseRelayClient.clientEndpoint(context, relayUrl) else "") }
    var relayConnected by remember { mutableStateOf(WarehouseRelayClient.isConnected()) }

    LaunchedEffect(Unit) {
        while (true) {
            relayConnected = WarehouseRelayClient.isConnected()
            delay(1200)
        }
    }

    LaunchedEffect(selectedId) {
        while (true) {
            MasterServer.current?.let { server ->
                code = server.pairingCode
                serverAddress = MasterServer.localAddresses().joinToString("\n") { "$it:${server.port}" }.ifBlank { "Адрес пока не определён" }
                serverStatus = when {
                    server.running -> "● Склад работает на порту ${server.port}"
                    server.isStarting -> "Склад запускается…"
                    server.startupError != null -> server.startupError!!
                    else -> "Склад остановлен"
                }
            } ?: run {
                code = null
                serverStatus = ""
            }
            if (!installed && !downloadBusy) {
                val check = withContext(Dispatchers.IO) {
                    runCatching { ModelDownloader.refreshDownload(context, selectedId) }
                        .getOrElse { ModelDownloader.DownloadCheck(false, "Проверка загрузки: ${it.message}") }
                }
                if (check.complete) {
                    installed = true
                    status = "Модель скачана и проверена. Нажми «Загрузить ИИ в память»."
                }
            }
            delay(1800)
        }
    }
    val advice = remember { ModelManager.advise(context) }
    val knowledgePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) thread {
            val result = try {
                val name = context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (c.moveToFirst() && i >= 0) c.getString(i) else null
                } ?: "document.txt"
                val text = context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
                "Добавлено в базу знаний: ${core.knowledge.save(name, text)}"
            } catch (e: Exception) { "Не удалось: ${e.message}" }
            ui { say(result) }
        }
    }
    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) thread {
            val result = runCatching { ModelDownloader.importModel(context, selectedId, uri); "GGUF импортирован. Нажми проверку для загрузки в движок." }
                .getOrElse { "Импорт не выполнен: ${it.message}" }
            val found = ModelDownloader.isDownloaded(context, selectedId)
            ui { installed = found; status = result }
        }
    }
    Text("RAM ${advice.ramMb} МБ · ${advice.suggestedParams}. ${advice.note}", color = muted)
    Text("Выбери локальную нейросеть", color = Color.White, fontWeight = FontWeight.Bold)
    ModelCatalog.candidates.forEach { spec ->
        FilterChip(
            selected = selectedId == spec.id,
            onClick = {
                selectedId = spec.id
                core.selectedModelId = spec.id
                installed = ModelDownloader.isDownloaded(context, spec.id)
                status = if (installed) "Файл найден." else "Модель не скачана."
            },
            label = { Text(spec.displayName) },
            modifier = Modifier.fillMaxWidth()
        )
    }
    val spec = ModelCatalog.find(selectedId) ?: ModelCatalog.default()
    Text(spec.notes, color = muted, style = MaterialTheme.typography.bodySmall)
    Text("Лицензия ${spec.license} · около ${spec.approximateBytes / 1_000_000_000.0} ГБ · рекомендуется RAM от ${spec.minSuggestedRamGb} ГБ.", color = muted, style = MaterialTheme.typography.bodySmall)
    if (advice.ramMb < spec.minSuggestedRamGb * 1024L)
        Text("ВНИМАНИЕ: RAM может не хватить. Установка не гарантирует запуск.", color = Color(0xFFE0B86B))
    Text(
        when {
            installed -> "✓ Файл GGUF установлен на Складе"
            downloadBusy -> "Загрузка модели выполняется…"
            else -> "Модель ещё не установлена"
        },
        color = if (installed) accent else muted
    )
    Button(
        enabled = !downloadBusy && !installed,
        modifier = Modifier.fillMaxWidth(),
        onClick = {
            downloadBusy = true
            thread {
                val result = runCatching { ModelDownloader.enqueue(context, selectedId) }
                ui {
                    downloadBusy = false
                    status = result.fold(
                        { "Загрузка запущена через Android Download Manager (ID $it). Статус обновится автоматически после завершения." },
                        { "Ошибка загрузки: ${it.message}" }
                    )
                }
            }
        }
    ) { Text(if (installed) "Нейросеть скачана ✓" else if (downloadBusy) "Запуск загрузки…" else "Скачать выбранную нейросеть") }
    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
        thread {
            val check = runCatching { ModelDownloader.refreshDownload(context, selectedId) }
                .getOrElse { ModelDownloader.DownloadCheck(false, "Ошибка проверки: ${it.message}") }
            val found = ModelDownloader.isDownloaded(context, selectedId)
            val ready = if (found) runCatching { core.modelReady() }.getOrDefault(false) else false
            ui {
                installed = found
                status = if (ready) "${check.message} Движок загрузил: ${core.model().label}" else check.message
            }
        }
    }) { Text(if (installed) "Загрузить ИИ в память" else "Проверить загрузку и загрузить ИИ") }
    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
        modelPicker.launch(arrayOf("application/octet-stream", "application/x-gguf", "*/*"))
    }) { Text("Импортировать GGUF с телефона") }
    Divider(color = Color(0xFF40515F))
    Text("Встроенная нейросеть TwinAI", color = accent, fontWeight = FontWeight.Bold)
    Text(
        "Генерация выполняется встроенным движком TwinAI на этом телефоне. Устанавливать отдельное приложение для работы нейросети не требуется.",
        color = muted,
        style = MaterialTheme.typography.bodySmall
    )
    if (status.isNotBlank()) Text(status, color = muted, style = MaterialTheme.typography.bodySmall)

    OutlinedTextField(value = url, onValueChange = { url = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Адрес резервного llama-server") })
    Button(modifier = Modifier.fillMaxWidth(), onClick = {
        core.modelUrl = url
        thread {
            val ok = LlamaServerModel(url.trim().trimEnd('/')).isReady()
            ui { say(if (ok) "Резервный llama-server отвечает" else "llama-server не отвечает. См. docs/RUN_MODEL.md") }
        }
    }) { Text("Проверить резервный сервер") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(checked = autopilot, onCheckedChange = {
            autopilot = it
            core.gate.autopilot = it
            context.getSharedPreferences("twinai_core", Context.MODE_PRIVATE)
                .edit().putBoolean("autopilot", it).apply()
        })
        Spacer(Modifier.width(8.dp)); Text("Autopilot: безопасные действия без подтверждения", color = muted)
    }
    Text("Autopilot автоматически выполняет только безопасные действия: чтение экрана, поиск, ожидание, прокрутку и запуск приложений. Запись файлов и чувствительные действия требуют подтверждения, пока не включён отдельный переключатель «Полный доступ».", color = muted, style = MaterialTheme.typography.bodySmall)
    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { knowledgePicker.launch(arrayOf("text/*", "application/json")) }) {
        Text("Добавить документ в базу знаний (txt, md, код)")
    }
    Button(modifier = Modifier.fillMaxWidth(), onClick = {
        serverStatus = "Склад запускается…"
        context.startForegroundService(Intent(context, MasterService::class.java))
        say("Запускаю Склад. Покажу результат запуска здесь и в уведомлении.")
    }) { Text("Запустить Склад и создать код автоматически") }
    if (serverStatus.isNotBlank()) {
        Text(serverStatus, color = if (serverStatus.startsWith("●")) accent else muted, style = MaterialTheme.typography.bodySmall)
    }
    Divider(color = Color(0xFF40515F))
    Text("Облачное подключение TwinAI", color = accent, fontWeight = FontWeight.Bold)
    Text("Разверни Worker из папки cloud-relay в своём Cloudflare-аккаунте. После этого телефоны смогут соединяться через интернет без белого IP и проброса портов.", color = muted, style = MaterialTheme.typography.bodySmall)
    OutlinedTextField(
        value = relayUrl,
        onValueChange = { relayUrl = it.trim() },
        modifier = Modifier.fillMaxWidth(),
        label = { Text("Cloud relay URL") },
        placeholder = { Text("https://twinai-relay.example.workers.dev") }
    )
    Button(
        enabled = relayUrl.startsWith("https://", true),
        modifier = Modifier.fillMaxWidth(),
        onClick = {
            thread {
                val result = runCatching {
                    check(MasterServer.current?.running == true) { "Сначала запусти Склад, затем включай облачное подключение." }
                    WarehouseRelayClient.start(context, relayUrl)
                }
                ui {
                    result.onSuccess {
                        relayClientAddress = it
                        say("Облачный туннель запускается. Адрес для второго телефона: $it")
                    }.onFailure { say("Не удалось запустить облачный туннель: ${it.message}") }
                }
            }
        }
    ) { Text("Включить облачное подключение") }
    if (relayClientAddress.isNotBlank()) {
        Text(if (relayConnected) "● Облачный туннель подключён" else "○ Облачный туннель подключается или ждёт сеть", color = if (relayConnected) accent else muted)
        Text("Адрес для второго телефона:", color = muted)
        Text(relayClientAddress, color = Color.White)
        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("TwinAI Client endpoint", relayClientAddress))
            say("Облачный адрес скопирован.")
        }) { Text("Скопировать адрес для Клиента") }
        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
            WarehouseRelayClient.disable(context)
            relayUrl = ""
            relayClientAddress = ""
            say("Облачный туннель отключён.")
        }) { Text("Отключить облачный туннель") }
    }
    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
        context.startService(Intent(context, MasterService::class.java).setAction(MasterService.ACTION_STOP)); say("Сервер остановлен")
    }) { Text("Остановить") }
    Button(modifier = Modifier.fillMaxWidth(), onClick = {
        val server = MasterServer.current
        if (server == null || !server.running) say("Сначала запустите сервер") else {
            code = server.newPairingCode()
            say("Адреса: ${MasterServer.localAddresses().joinToString(", ").ifBlank { "?" }} · порт ${server.port} · код действует 5 минут · устройств: ${server.pairedCount()}")
        }
    }) { Text("Показать код привязки") }
    if (MasterServer.current?.running == true) {
        Text("Адреса Склада (интерфейс сети и IP):\n$serverAddress", color = Color.White, fontWeight = FontWeight.Medium)
        Text("Для Bluetooth tethering подключи второй телефон через Bluetooth-модем Android и используй адрес интерфейса bnep/bt-pan, если он появился в списке. На Клиенте укажи этот IP и порт 8765.", color = muted, style = MaterialTheme.typography.bodySmall)
        code?.let { activeCode ->
            Text("Одноразовый код привязки · действует 5 минут", color = muted, style = MaterialTheme.typography.bodySmall)
            Text(activeCode, color = accent, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
        } ?: Text("Создаю код привязки…", color = muted)
        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("TwinAI Warehouse", "$serverAddress\nКод: ${code ?: "обновляется"}"))
            say("Адрес и код скопированы.")
        }) { Text("Скопировать адрес и код") }
    }
    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { MasterServer.current?.revokeAll(); say("Все привязанные устройства отключены") }) {
        Text("Отозвать все устройства")
    }
}

@Composable
private fun ClientPanel(context: Context, client: MasterClient, say: (String) -> Unit) {
    var host by remember { mutableStateOf(client.host) }
    var code by remember { mutableStateOf("") }
    var discoveryStatus by remember { mutableStateOf("Можно подключиться локально по Wi-Fi или через облачный адрес https://...workers.dev/api/ID. Облачный адрес работает через мобильный интернет, hotspot и Wi-Fi.") }
    var paired by remember { mutableStateOf(client.paired) }
    var syncStatus by remember { mutableStateOf("") }
    var autoSyncAttempted by remember { mutableStateOf(false) }
    var connectionStatus by remember {
        mutableStateOf(if (client.paired) "Привязка сохранена · проверяю доступность Склада…" else "Не привязано")
    }
    val discovery = remember { WarehouseDiscovery(context) }
    val startDiscovery = {
        discoveryStatus = "Ищу TwinAI Warehouse в локальной Wi-Fi-сети…"
        discovery.start(onFound = { address, foundPort, name ->
            host = address
            client.host = address
            client.port = foundPort
            ui { discoveryStatus = "Найден $name · $address:$foundPort" }
        }, onError = { error -> ui { discoveryStatus = error } })
    }
    LaunchedEffect(discovery, paired) {
        if (!paired) {
            startDiscovery()
            delay(7000)
            if (discoveryStatus == "Ищу TwinAI Warehouse в локальной Wi-Fi-сети…") {
                discoveryStatus = "Автопоиск не нашёл Склад. Если телефоны в разных сетях, введи VPN-IP или внешний HTTPS-адрес."
            }
        }
    }
    DisposableEffect(discovery) { onDispose { discovery.stop() } }
    LaunchedEffect(paired, host) {
        if (paired) {
            if (host.trim().trimEnd('/') != client.host.trim().trimEnd('/')) {
                connectionStatus = "Адрес изменён. Для безопасности проверь адрес и привяжи Мастер заново."
            } else {
                while (paired) {
                    val result = withContext(Dispatchers.IO) { runCatching { client.status() } }
                    connectionStatus = result.fold(
                        { status ->
                            if (!autoSyncAttempted) {
                                autoSyncAttempted = true
                                val sync = withContext(Dispatchers.IO) {
                                    runCatching { client.syncLearnedDataToWarehouse(TwinCore.get(context)).summary() }
                                }
                                syncStatus = sync.getOrElse { "Автосинхронизация обучения не удалась: ${it.message}" }
                            }
                            val model = status.optString("model", "модель неизвестна")
                            val ready = if (status.optBoolean("modelReady")) "готова" else "не загружена"
                            "● Склад на связи · ИИ: $model · $ready · проверено сейчас"
                        },
                        { error -> "○ Нет связи со Складом: ${error.message ?: "ошибка сети"}" }
                    )
                    paired = client.paired
                    delay(10_000)
                }
            }
        } else {
            connectionStatus = "Не привязано"
        }
    }
    Text(connectionStatus, color = if (connectionStatus.startsWith("●")) accent else muted, style = MaterialTheme.typography.bodySmall)
    OutlinedTextField(value = host, onValueChange = { host = it.trim() }, modifier = Modifier.fillMaxWidth(), label = { Text("IP, VPN-IP или HTTPS-адрес Склада") }, placeholder = { Text("192.168.1.10 или https://...workers.dev/api/ID") })
    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { startDiscovery() }) { Text("Найти Склад автоматически в Wi-Fi") }
    Text(discoveryStatus, color = muted, style = MaterialTheme.typography.bodySmall)
    Text("Bluetooth: сначала создай пару телефонов в системных настройках. На телефоне-Складе включи Bluetooth-модем/тетеринг. Затем подключись к адресу интерфейса bnep на Складе (его видно в списке IP в панели Склада), порт 8765. Автоматический поиск по Bluetooth здесь пока не реализован.", color = muted, style = MaterialTheme.typography.bodySmall)
    OutlinedTextField(
        value = code,
        onValueChange = { code = it.filter(Char::isDigit).take(6) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text("Код привязки (6 цифр)") }
    )
    Text(
        if (paired) "✓ Мастер привязан к этому Складу" else "Устройство не привязано. Сначала запусти сервер на Складе и получи новый код.",
        color = if (paired) accent else muted,
        style = MaterialTheme.typography.bodySmall
    )
    Button(
        enabled = host.isNotBlank() && code.length == 6,
        modifier = Modifier.fillMaxWidth(),
        onClick = {
            client.host = host
            thread {
                val result = runCatching { client.pair(code.trim(), android.os.Build.MODEL ?: "client") }
                ui {
                    paired = client.paired
                    say(result.fold({ "Привязка успешна. Теперь нажми «Проверить связь»." }, { "Не удалось привязать: ${it.message}" }))
                    if (result.isSuccess) code = ""
                }
            }
        }
    ) { Text("Привязаться") }
    Button(
        enabled = paired,
        modifier = Modifier.fillMaxWidth(),
        onClick = {
            client.host = host
            thread {
                val result = runCatching {
                    val s = client.status()
                    "Склад на связи. Модель: ${s.optString("model")} · готова: ${s.optBoolean("modelReady")}"
                }
                ui {
                    paired = client.paired
                    say(result.getOrElse { "Проверка связи не пройдена: ${it.message}" })
                }
            }
        }
    ) { Text("Проверить связь") }
    Button(
        enabled = paired,
        modifier = Modifier.fillMaxWidth(),
        onClick = {
            syncStatus = "Передаю обучение на Склад…"
            thread {
                val result = runCatching { client.syncLearnedDataToWarehouse(TwinCore.get(context)).summary() }
                ui { syncStatus = result.getOrElse { "Синхронизация не завершена: ${it.message ?: "ошибка сети"}" } }
            }
        }
    ) { Text("Синхронизировать обучение на Склад") }
    if (syncStatus.isNotBlank()) Text(syncStatus, color = muted, style = MaterialTheme.typography.bodySmall)
    Text("Передаются заметки, документы базы знаний, обученные навыки и факты профиля. Ничего на Складе не удаляется. Повторная синхронизация безопасна.", color = muted, style = MaterialTheme.typography.bodySmall)
    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
        client.unpair()
        paired = false
        say("Устройство отвязано.")
    }) { Text("Отвязаться") }
}
