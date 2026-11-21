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
import com.twinai.app.shizuku.ShizukuDeviceController

@Composable
fun HubTab() {
    val context = LocalContext.current
    var active by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Голосовая помощница выключена") }
    var permissionRefresh by remember { mutableIntStateOf(0) }
    var shizukuStatus by remember { mutableStateOf(ShizukuDeviceController.status) }
    DisposableEffect(Unit) {
        ShizukuDeviceController.setStateListener {
            shizukuStatus = it
            permissionRefresh++
        }
        onDispose { ShizukuDeviceController.setStateListener(null) }
    }
    val shizukuAvailable = remember(permissionRefresh) { ShizukuDeviceController.isBinderAvailable() }
    val shizukuPermission = remember(permissionRefresh) { ShizukuDeviceController.hasPermission() }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) permissionRefresh++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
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

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        permissionRefresh++
        val mic = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (mic) {
            startVoice(context)
            active = true
            status = "TwinAI запущена. При первом старте скачает локальные модели."
        } else status = "Без доступа к микрофону я не смогу слушать команды."
    }

    val pm = context.packageManager
    val apps = remember {
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL)
            .map { it.loadLabel(pm).toString() }.distinct().sorted()
    }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("TWINAI HUB", style = MaterialTheme.typography.titleLarge)
        Text("Голосовая помощница TwinAI", style = MaterialTheme.typography.titleMedium)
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
        Text("Расширенное управление Android", style = MaterialTheme.typography.titleMedium)
        Text(shizukuStatus)
        OutlinedButton(onClick = {
            runCatching {
                when {
                    !shizukuAvailable -> {
                        val launch = context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
                        if (launch != null) context.startActivity(launch)
                        else context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/")))
                    }
                    !shizukuPermission -> ShizukuDeviceController.requestPermission()
                    else -> ShizukuDeviceController.bind(context)
                }
            }.onFailure { shizukuStatus = it.message ?: "Не удалось подключить Shizuku" }
            permissionRefresh++
        }, modifier = Modifier.fillMaxWidth()) {
            Text(
                when {
                    !shizukuAvailable -> "Установить / запустить Shizuku"
                    !shizukuPermission -> "Разрешить TwinAI через Shizuku"
                    ShizukuDeviceController.isConnected() -> "Системное управление подключено"
                    else -> "Подключить расширенное управление"
                }
            )
        }
        if (ShizukuDeviceController.isConnected()) {
            OutlinedButton(onClick = { ShizukuDeviceController.unbind(); permissionRefresh++ }, modifier = Modifier.fillMaxWidth()) {
                Text("Отключить Shizuku")
            }
        }

        var shizukuBrightness by remember { mutableFloatStateOf(128f) }
        var shizukuTimeout by remember { mutableFloatStateOf(60_000f) }
        var shizukuAnimation by remember { mutableFloatStateOf(1f) }
        var shizukuPackage by remember { mutableStateOf("") }
        var shizukuResult by remember { mutableStateOf("") }
        if (ShizukuDeviceController.isConnected()) {
            OutlinedButton(onClick = {
                runCatching {
                    shizukuBrightness = ShizukuDeviceController.getScreenBrightness().coerceIn(0, 255).toFloat()
                    shizukuResult = ShizukuDeviceController.getDeviceInfo()
                }.onFailure { shizukuResult = it.message ?: "Не удалось прочитать параметры устройства" }
            }, modifier = Modifier.fillMaxWidth()) { Text("Считать параметры устройства") }

            Text("Яркость экрана: ${shizukuBrightness.toInt()}/255")
            Slider(value = shizukuBrightness, onValueChange = { shizukuBrightness = it }, valueRange = 0f..255f)
            OutlinedButton(onClick = {
                runCatching { shizukuResult = ShizukuDeviceController.setScreenBrightness(shizukuBrightness.toInt()) }
                    .onFailure { shizukuResult = it.message ?: "Не удалось изменить яркость" }
            }, modifier = Modifier.fillMaxWidth()) { Text("Применить яркость") }

            Text("Автовыключение экрана: ${(shizukuTimeout / 1000).toInt()} сек.")
            Slider(value = shizukuTimeout, onValueChange = { shizukuTimeout = it }, valueRange = 15_000f..1_800_000f)
            OutlinedButton(onClick = {
                runCatching { shizukuResult = ShizukuDeviceController.setScreenTimeout(shizukuTimeout.toInt()) }
                    .onFailure { shizukuResult = it.message ?: "Не удалось изменить таймаут" }
            }, modifier = Modifier.fillMaxWidth()) { Text("Применить таймаут экрана") }

            Text("Скорость системной анимации: ${"%.2f".format(java.util.Locale.US, shizukuAnimation)}")
            Slider(value = shizukuAnimation, onValueChange = { shizukuAnimation = it }, valueRange = 0f..2f, steps = 19)
            OutlinedButton(onClick = {
                runCatching { shizukuResult = ShizukuDeviceController.setAnimationScale(shizukuAnimation) }
                    .onFailure { shizukuResult = it.message ?: "Не удалось изменить анимацию" }
            }, modifier = Modifier.fillMaxWidth()) { Text("Применить скорость анимации") }

            OutlinedTextField(
                value = shizukuPackage,
                onValueChange = { shizukuPackage = it.trim() },
                label = { Text("Пакет приложения для остановки") },
                placeholder = { Text("com.example.app") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(onClick = {
                runCatching { shizukuResult = ShizukuDeviceController.forceStopApp(shizukuPackage) }
                    .onFailure { shizukuResult = it.message ?: "Не удалось остановить приложение" }
            }, enabled = shizukuPackage.matches(Regex("[A-Za-z0-9_]+(\\\\.[A-Za-z0-9_]+)+")), modifier = Modifier.fillMaxWidth()) {
                Text("Остановить указанное приложение")
            }
            if (shizukuResult.isNotBlank()) Text(shizukuResult, style = MaterialTheme.typography.bodySmall)
        }
        Text(
            "Нужен отдельный Shizuku: запусти его через Wireless debugging на Android 11+ или через root. ADB-права всё равно ограничены Android.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        OutlinedButton(onClick = {
            val enroll = Intent(context, HubVoiceService::class.java).setAction(HubVoiceService.ACTION_ENROLL_OWNER)
            if (active) context.startService(enroll)
            else if (micGranted) {
                ContextCompat.startForegroundService(context, enroll)
                active = true
            } else permission.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
            status = "Запись образцов голоса: говори непрерывно на каждом из трёх четырёхсекундных этапов."
        }, modifier = Modifier.fillMaxWidth()) { Text("Записать мой голос · 3 образца") }

        Text("Скажи «Твин, открой YouTube» одной фразой или отдельно «Твин», затем команду: «назад», «домой», «уведомления», «быстрые настройки», «громче», «введи текст», «прочитай экран» или задай вопрос нейросети. С подключённым Shizuku доступны команды «яркость 50%», «таймаут экрана 60», «скорость анимации 0.5», «останови приложение Telegram». Команды выполняются только после локальной проверки голоса владельца.")
        Text("Irina ONNX, русское распознавание и проверка голоса работают локально после первой загрузки моделей. Голосовой профиль хранится в зашифрованном виде в Android Keystore.")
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