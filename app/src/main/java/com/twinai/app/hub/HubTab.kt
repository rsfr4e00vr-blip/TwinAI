package com.twinai.app.hub

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay

@Composable
fun HubTab() {
    val context = LocalContext.current
    var active by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Голосовой модуль выключен") }
    var voiceStatus by remember { mutableStateOf("Голос ещё не зарегистрирован") }
    var voiceActive by remember { mutableStateOf(false) }
    var permissionRefresh by remember { mutableIntStateOf(0) }
    var enrollAfterPermission by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) permissionRefresh++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) {
        val prefs = context.getSharedPreferences("twinai_voice_state", Context.MODE_PRIVATE)
        while (true) {
            voiceStatus = prefs.getString("status", "Голос ещё не зарегистрирован") ?: "Голос ещё не зарегистрирован"
            val heartbeatAge = System.currentTimeMillis() - prefs.getLong("heartbeat_at", 0L)
            voiceActive = prefs.getBoolean("active", false) && heartbeatAge in 0L..15_000L
            // A stale heartbeat means Android killed the service; do not leave the button stuck on.
            active = voiceActive
            delay(500)
        }
    }
    val micGranted = remember(permissionRefresh) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
    val notificationsGranted = remember(permissionRefresh) {
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    val accessibilityGranted = remember(permissionRefresh) {
        val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        enabled.split(':').any { it.equals("${context.packageName}/${HubAccessibilityService::class.java.name}", true) }
    }
    val batteryExempt = remember(permissionRefresh) {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
            (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(context.packageName)
    }
    val allReady = micGranted && notificationsGranted && accessibilityGranted && batteryExempt
    val nativeWriteAccess = remember(permissionRefresh) { NativeDeviceController.canModifySettings(context) }
    val privilegedControls = remember(permissionRefresh) { NativeDeviceController.canWriteSecureSettings(context) }
    var animationScale by remember { mutableFloatStateOf(1f) }
    var nativeBrightness by remember { mutableFloatStateOf(128f) }
    var nativeTimeout by remember { mutableFloatStateOf(60_000f) }
    var nativeResult by remember { mutableStateOf("") }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        permissionRefresh++
        val mic = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (mic) {
            val intent = Intent(context, HubVoiceService::class.java)
            if (enrollAfterPermission) {
                intent.action = HubVoiceService.ACTION_ENROLL_OWNER
                ContextCompat.startForegroundService(context, intent)
                active = true
                status = "Начинаю запись трёх образцов голоса. Говори непрерывно во время каждого этапа."
                enrollAfterPermission = false
            } else {
                startVoice(context)
                active = true
                status = "TwinAI запущена. При первом старте скачает локальные модели."
            }
        } else {
            enrollAfterPermission = false
            status = "Без доступа к микрофону я не смогу слушать команды."
        }
    }

    val pm = context.packageManager
    val apps = remember {
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL)
            .map { it.loadLabel(pm).toString() }.distinct().sorted()
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("TWINAI HUB", style = MaterialTheme.typography.titleLarge)
        Text("Голосовой модуль TwinAI", style = MaterialTheme.typography.titleMedium)
        Text(status, color = MaterialTheme.colorScheme.primary)
        Button(onClick = {
            if (active) {
                context.stopService(Intent(context, HubVoiceService::class.java))
                active = false
                status = "Голосовая помощница остановлена"
            } else {
                val needed = mutableListOf(Manifest.permission.RECORD_AUDIO)
                if (Build.VERSION.SDK_INT >= 33) needed += Manifest.permission.POST_NOTIFICATIONS
                permission.launch(needed.toTypedArray())
            }
        }, modifier = Modifier.fillMaxWidth()) {
            Text(if (active) "■ Остановить TwinAI" else "🎙 Запустить TwinAI")
        }
        Text("После запуска появится постоянное системное уведомление. Нажми «Остановить» в нём, чтобы выключить прослушивание.")
        Text("Доступы TwinAI", style = MaterialTheme.typography.titleMedium)
        if (!micGranted) OutlinedButton(
            onClick = { permission.launch(arrayOf(Manifest.permission.RECORD_AUDIO)) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Разрешить микрофон") }
        if (!notificationsGranted) OutlinedButton(
            onClick = { permission.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Разрешить уведомления") }
        if (!accessibilityGranted) OutlinedButton(
            onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Разрешить управление приложениями") }
        if (!batteryExempt && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) OutlinedButton(
            onClick = {
                context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:" + context.packageName)
                })
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Разрешить фоновую работу без оптимизации батареи") }
        if (allReady) Text("✓ Все запрошенные доступы предоставлены.", color = MaterialTheme.colorScheme.primary)

        Divider()
        Text("Управление Android", style = MaterialTheme.typography.titleMedium)
        Text(
            "TwinAI самостоятельно меняет доступные системные настройки через встроенные средства Android. Дополнительные приложения для этого не нужны.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!nativeWriteAccess) {
            OutlinedButton(
                onClick = { runCatching { context.startActivity(NativeDeviceController.settingsPermissionIntent(context)) }
                    .onFailure { nativeResult = it.message ?: "Не удалось открыть настройки разрешения" } },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Разрешить TwinAI изменять системные настройки") }
        } else {
            OutlinedButton(onClick = {
                runCatching {
                    nativeBrightness = NativeDeviceController.brightness(context).coerceIn(0, 255).toFloat()
                    nativeTimeout = NativeDeviceController.screenTimeout(context).coerceIn(15_000, 1_800_000).toFloat()
                    nativeResult = NativeDeviceController.deviceInfo()
                }.onFailure { nativeResult = it.message ?: "Не удалось прочитать настройки" }
            }, modifier = Modifier.fillMaxWidth()) { Text("Считать параметры телефона") }
            Text("Яркость экрана: ${nativeBrightness.toInt()}/255")
            Slider(value = nativeBrightness, onValueChange = { nativeBrightness = it }, valueRange = 0f..255f)
            OutlinedButton(onClick = {
                runCatching {
                    NativeDeviceController.setBrightness(context, nativeBrightness.toInt())
                    nativeResult = "Яркость изменена."
                }.onFailure { nativeResult = it.message ?: "Не удалось изменить яркость" }
            }, modifier = Modifier.fillMaxWidth()) { Text("Применить яркость") }
            Text("Автовыключение экрана: ${(nativeTimeout / 1000).toInt()} сек.")
            Slider(value = nativeTimeout, onValueChange = { nativeTimeout = it }, valueRange = 15_000f..1_800_000f)
            OutlinedButton(onClick = {
                runCatching {
                    NativeDeviceController.setScreenTimeout(context, nativeTimeout.toInt())
                    nativeResult = "Таймер экрана изменён."
                }.onFailure { nativeResult = it.message ?: "Не удалось изменить таймер" }
            }, modifier = Modifier.fillMaxWidth()) { Text("Применить таймер экрана") }
        }
        if (nativeResult.isNotBlank()) Text(nativeResult, style = MaterialTheme.typography.bodySmall)

        if (privilegedControls) {
            Text("Системная скорость анимации: $animationScale")
            Slider(value = animationScale, onValueChange = { animationScale = it }, valueRange = 0f..2f)
            OutlinedButton(onClick = {
                runCatching {
                    NativeDeviceController.setAnimationScale(context, animationScale)
                    nativeResult = "Скорость всех системных анимаций изменена."
                }.onFailure { nativeResult = it.message ?: "Не удалось изменить анимацию" }
            }, modifier = Modifier.fillMaxWidth()) { Text("Применить скорость анимации") }
        } else {
            Text(
                "Системная скорость анимации станет доступна после установки TwinAI как привилегированного системного приложения в TwinAI OS.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Divider()
        Text("Управление телефоном без дополнительных приложений", style = MaterialTheme.typography.titleMedium)
        Text(
            "TwinAI работает самостоятельно. Для управления экраном и нажатий включи встроенную службу специальных возможностей TwinAI в настройках Android. Для яркости и таймера экрана выдай TwinAI системное разрешение «Изменение системных настроек». Устанавливать другие приложения-помощники не нужно. Некоторые защищённые системные операции Android не разрешает обычным приложениям — TwinAI сообщит об ограничении, а не будет требовать установить ещё одну программу.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Divider()
        Text("Голосовой разговор", style = MaterialTheme.typography.titleLarge)
        Text("Дополнительная защита · Голос владельца", style = MaterialTheme.typography.titleMedium)
        Text("Регистрация голоса необязательна: TwinAI может принимать команды и без неё. Если запишешь три образца, распознанные команды будут дополнительно сверяться с твоим голосом. При включённой проверке чужой голос будет отклонён.", style = MaterialTheme.typography.bodyMedium)
        Button(
            onClick = {
                val enroll = Intent(context, HubVoiceService::class.java).setAction(HubVoiceService.ACTION_ENROLL_OWNER)
                if (micGranted) {
                    runCatching { ContextCompat.startForegroundService(context, enroll) }
                        .onSuccess {
                            active = true
                            status = "Запрос регистрации голоса отправлен. Следи за этапами ниже."
                        }
                        .onFailure { status = "Не удалось начать регистрацию: ${it.message ?: "ошибка Android"}" }
                } else {
                    enrollAfterPermission = true
                    permission.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
         ) { Text("🎙 Дополнительно защитить команды моим голосом — 3 этапа") }
        Text(voiceStatus, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
        Text("Запусти прослушивание", style = MaterialTheme.typography.titleMedium)
        Text(
            if (voiceActive || active) "TwinAI сейчас работает в фоне. Чтобы остановить, нажми «Остановить TwinAI» выше или кнопку в уведомлении."
            else "Нажми «Запустить TwinAI» вверху этого раздела. Регистрация голоса для старта не требуется.",
            style = MaterialTheme.typography.bodyMedium
        )
        Text("Начни разговор", style = MaterialTheme.typography.titleMedium)
        Text("Скажи: «Твин, привет». Дождись ответа. Затем можешь задавать вопросы без повторного слова «Твин» в течение двух минут. Чтобы закончить, скажи: «заверши разговор».", style = MaterialTheme.typography.bodyMedium)
        Text("Примеры команд: «Твин, открой YouTube», «Твин, открой настройки Wi-Fi», «Твин, прочитай экран», «Твин, сделай громче».", style = MaterialTheme.typography.bodySmall)
        Text("Важно: распознавание речи выполняется локально. Голосовой профиль, если ты его зарегистрировал, хранится в Android Keystore и используется как дополнительная проверка. Для сложных задач нужна загруженная локальная модель или подключённый Склад. Android всё равно требует системные разрешения для микрофона и управления экраном.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Divider()
        SpeechVoiceCard(context)
        Divider()
        Text("Приложения на телефоне · нажми для запуска")
        LazyColumn(modifier = Modifier.heightIn(max = 240.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(apps) { name ->
                TextButton(onClick = {
                    val packageName = pm.queryIntentActivities(
                        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL
                    ).firstOrNull { it.loadLabel(pm).toString() == name }?.activityInfo?.packageName
                    packageName?.let { pm.getLaunchIntentForPackage(it) }?.let { context.startActivity(it) }
                }, modifier = Modifier.fillMaxWidth()) { Text(name) }
            }
        }
        Text("Фоновое прослушивание работает через foreground-службу и частичный wake lock. Android и производитель телефона всё равно могут ограничить её работу; при полном выключении питания TwinAI не работает.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun startVoice(context: Context) {
    ContextCompat.startForegroundService(context, Intent(context, HubVoiceService::class.java))
}