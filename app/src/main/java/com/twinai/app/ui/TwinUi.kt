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
import com.twinai.app.connect.client.WarehouseDiscovery
import com.twinai.app.connect.master.MasterServer
import com.twinai.app.connect.master.MasterService
import com.twinai.app.core.TwinCore
import com.twinai.app.core.agent.ApprovalGate
import com.twinai.app.core.ai.ModelManager
import com.twinai.app.core.ai.ModelDownloader
import com.twinai.app.core.ai.ModelCatalog
import com.twinai.app.core.ai.LlamaServerModel
import com.twinai.app.core.ai.PocketPalModel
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
    var agentMode by remember { mutableStateOf(false) }
    var speak by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<ApprovalGate.Request?>(null) }
    val tts = remember { mutableStateOf<TextToSpeech?>(null) }

    DisposableEffect(Unit) {
        core.gate.onPending = { r -> ui { pending = r } }
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                engine?.setLanguage(Locale("ru", "RU"))
                val russian = engine?.voices.orEmpty().filter { it.locale.language == "ru" }
                val preferred = russian.firstOrNull { it.name.contains("female", true) || it.name.contains("woman", true) }
                    ?: russian.firstOrNull()
                if (preferred != null) engine?.voice = preferred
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
                Switch(checked = agentMode, onCheckedChange = { agentMode = it })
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
                                if (isClient) client.task(text) else {
                                    val t = core.runTask(text)
                                    t.finalSummary ?: ("Не выполнено: " + (t.error ?: ""))
                                }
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
                Switch(checked = anim, onCheckedChange = { anim = it; TwinState.animations.value = it })
                Spacer(Modifier.width(8.dp)); Text("Анимация аватара (расходует батарею)", color = muted)
            }
            if (role == "master") MasterPanel(context, core) { info = it } else ClientPanel(context, client) { info = it }
            if (info.isNotBlank()) Text(info, color = muted)
            Text("Связь идёт по HTTP в локальной сети без шифрования — используйте только домашний/доверенный Wi-Fi.", color = Color(0xFFE0B86B), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun MasterPanel(context: Context, core: TwinCore, say: (String) -> Unit) {
    var url by remember { mutableStateOf(core.modelUrl) }
    var autopilot by remember { mutableStateOf(core.gate.autopilot) }
    var code by remember { mutableStateOf<String?>(MasterServer.current?.pairingCode) }
    var selectedId by remember { mutableStateOf(core.selectedModelId) }
    var backend by remember { mutableStateOf(core.aiBackend) }
    var pocketUrl by remember { mutableStateOf(core.pocketPalUrl) }
    var pocketKey by remember { mutableStateOf(core.pocketPalApiKey) }
    var installed by remember { mutableStateOf(ModelDownloader.isDownloaded(context, selectedId)) }
    var downloadBusy by remember { mutableStateOf(false) }
    var pocketPalInstalled by remember {
        mutableStateOf(runCatching { context.packageManager.getLaunchIntentForPackage("com.pocketpalai") != null }.getOrDefault(false))
    }
    var status by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        while (true) {
            pocketPalInstalled = runCatching {
                context.packageManager.getLaunchIntentForPackage("com.pocketpalai") != null
            }.getOrDefault(false)
            delay(2500)
        }
    }

    LaunchedEffect(selectedId) {
        while (true) {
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
    Text("Выбор ИИ для Склада", color = accent, fontWeight = FontWeight.Bold)
    Text("TwinAI остаётся главным приложением. Выбери, где будет выполняться генерация ответов:", color = muted)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = backend == "twinai", onClick = {
            backend = "twinai"; core.aiBackend = "twinai"; status = "Выбран встроенный движок TwinAI."
        }, label = { Text("TwinAI Local") })
        FilterChip(selected = backend == "pocketpal", onClick = {
            backend = "pocketpal"; core.aiBackend = "pocketpal"; status = "Выбран PocketPal. Проверь его Local API."
        }, label = { Text("PocketPal AI") })
    }
    if (backend == "pocketpal") {
        Text("1. Установи PocketPal отдельно и загрузи в нём модель. 2. В PocketPal открой Settings → Local API server и включи Serve the loaded model. 3. Вернись сюда и проверь подключение.", color = muted, style = MaterialTheme.typography.bodySmall)
        Text("Адрес API PocketPal", color = Color.White, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(value = pocketUrl, onValueChange = { pocketUrl = it }, modifier = Modifier.fillMaxWidth(), label = { Text("http://127.0.0.1:8080") }, singleLine = true)
        OutlinedTextField(value = pocketKey, onValueChange = { pocketKey = it }, modifier = Modifier.fillMaxWidth(), label = { Text("API-ключ (если задан в PocketPal)") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
        Button(modifier = Modifier.fillMaxWidth(), onClick = {
            core.pocketPalUrl = pocketUrl
            core.pocketPalApiKey = pocketKey
            thread {
                val ok = PocketPalModel(pocketUrl, pocketKey).isReady()
                ui { status = if (ok) "PocketPal подключён: модель найдена через /v1/models." else "Нет связи. Проверь, что в PocketPal загружена модель и включён Local API server. Если задан ключ — введи тот же ключ." }
            }
        }) { Text("Сохранить и проверить PocketPal") }
        OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
            runCatching {
                val launch = context.packageManager.getLaunchIntentForPackage("com.pocketpalai")
                if (launch != null) context.startActivity(launch)
                else context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://play.google.com/store/apps/details?id=com.pocketpalai")))
            }.onFailure { say("Не удалось открыть PocketPal: ${it.message}") }
        }) { Text(if (pocketPalInstalled) "Открыть PocketPal ✓" else "Установить PocketPal") }
        Text("Важно: Local API должен быть включён в самом PocketPal. В официальной сборке функция может требовать PocketPal Plus. TwinAI подключается к серверу только на этом телефоне через 127.0.0.1; не включай доступ по локальной сети без необходимости.", color = Color(0xFFE0B86B), style = MaterialTheme.typography.bodySmall)
    } else {
        Text("Встроенная модель TwinAI работает отдельно от PocketPal. Выбранная GGUF-модель запускается внутри приложения.", color = muted, style = MaterialTheme.typography.bodySmall)
    }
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
        Switch(checked = autopilot, onCheckedChange = { autopilot = it; core.gate.autopilot = it })
        Spacer(Modifier.width(8.dp)); Text("Autopilot: выполнять запись файлов без вопросов", color = muted)
    }
    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { knowledgePicker.launch(arrayOf("text/*", "application/json")) }) {
        Text("Добавить документ в базу знаний (txt, md, код)")
    }
    Button(modifier = Modifier.fillMaxWidth(), onClick = {
        context.startForegroundService(Intent(context, MasterService::class.java)); say("Сервер запускается на порту 8765…")
    }) { Text("Запустить сервер Склада (работа с выключенным экраном)") }
    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
        context.startService(Intent(context, MasterService::class.java).setAction(MasterService.ACTION_STOP)); say("Сервер остановлен")
    }) { Text("Остановить") }
    Button(modifier = Modifier.fillMaxWidth(), onClick = {
        val server = MasterServer.current
        if (server == null || !server.running) say("Сначала запустите сервер") else {
            code = server.newPairingCode()
            say("Адрес: ${MasterServer.localIp() ?: "?"}:${server.port} · код действует 5 минут · устройств: ${server.pairedCount()}")
        }
    }) { Text("Показать код привязки") }
    code?.let { Text(it, color = accent, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold) }
    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = { MasterServer.current?.revokeAll(); say("Все привязанные устройства отключены") }) {
        Text("Отозвать все устройства")
    }
}

@Composable
private fun ClientPanel(context: Context, client: MasterClient, say: (String) -> Unit) {
    var host by remember { mutableStateOf(client.host) }
    var code by remember { mutableStateOf("") }
    var discoveryStatus by remember { mutableStateOf("Поиск доступен в одной Wi-Fi-сети") }
    var paired by remember { mutableStateOf(client.paired) }
    val discovery = remember { WarehouseDiscovery(context) }
    DisposableEffect(discovery) { onDispose { discovery.stop() } }
    OutlinedTextField(value = host, onValueChange = { host = it }, modifier = Modifier.fillMaxWidth(), label = { Text("IP или имя телефона-Склада") })
    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
        discoveryStatus = "Ищу TwinAI Warehouse в локальной сети…"
        discovery.start(onFound = { address, foundPort, name ->
            host = address
            client.host = address
            client.port = foundPort
            ui { discoveryStatus = "Найден $name · $address:$foundPort" }
        }, onError = { error -> ui { discoveryStatus = error } })
    }) { Text("Найти Склад автоматически по Wi-Fi") }
    Text(discoveryStatus, color = muted, style = MaterialTheme.typography.bodySmall)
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
    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
        client.unpair()
        paired = false
        say("Устройство отвязано.")
    }) { Text("Отвязаться") }
}
