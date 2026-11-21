package com.twinai.app.hub

import android.Manifest
import android.content.Intent
import android.provider.Settings
import android.content.pm.PackageManager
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

@Composable
fun HubTab() {
    val context = LocalContext.current
    var status by remember { mutableStateOf("Готова к разговору") }
    var heard by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf("Нажми «Начать разговор» один раз. Для управления экраном включи специальное разрешение Android.") }
    var continuous by remember { mutableStateOf(false) }
    var controller by remember { mutableStateOf<HubVoiceController?>(null) }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            continuous = true
            controller?.startContinuous()
        } else status = "Без микрофона я не услышу команду"
    }

    DisposableEffect(Unit) {
        controller = HubVoiceController(context, { phrase ->
            heard = phrase
            val service = HubAccessibilityService.instance
            val normalized = phrase.trim().lowercase()
            val result = when {
                normalized.startsWith("открой ") -> {
                    val appName = phrase.substringAfter(" ", "")
                    if (controller?.launchApp(appName) == true) "Уже открываю $appName." else "Чел, я не нашла приложение «$appName». Проверь название."
                }
                service == null -> "Ой, тут Android пока не дал мне доступ к управлению экраном. Включи TwinAI в специальных возможностях — и попробуем ещё раз."
                else -> service.perform(phrase)
            }
            feedback = result
            controller?.speak(result)
        }, { status = it })
        onDispose { controller?.destroy(); controller = null; continuous = false }
    }

    val pm = context.packageManager
    val apps = remember {
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL)
            .map { it.loadLabel(pm).toString() }.distinct().sorted()
    }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("TWINAI HUB", style = MaterialTheme.typography.titleLarge)
        Text("Твой голосовой помощник", style = MaterialTheme.typography.titleMedium)
        Text(status, color = MaterialTheme.colorScheme.primary)
        Button(onClick = {
            if (continuous) {
                controller?.stopContinuous()
                continuous = false
            } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                continuous = true
                controller?.startContinuous()
            } else permission.launch(Manifest.permission.RECORD_AUDIO)
        }, modifier = Modifier.fillMaxWidth()) {
            Text(if (continuous) "■ Завершить разговор" else "🎙 Начать разговор")
        }
        Text(if (continuous) "Разговор активен: после ответа я снова слушаю." else "Разговор остановлен")
        Text("Ты сказала: $heard")
        Text(feedback)
        OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }, modifier = Modifier.fillMaxWidth()) {
            Text("Разрешить управление другими приложениями")
        }
        Text("Попробуй: «открой YouTube», «назад», «домой», «уведомления», «нажми Поиск», «прокрути вниз».")
        Divider()
        Text("Приложения на телефоне · нажми для запуска")
        LazyColumn(modifier = Modifier.heightIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(apps) { name -> TextButton(onClick = { controller?.launchApp(name) }, modifier = Modifier.fillMaxWidth()) { Text(name) } }
        }
        Text("Важно: непрерывный разговор работает, пока открыт этот экран и Android не ограничивает микрофон. При сворачивании/закрытии приложения или блокировке экрана прослушивание может остановиться.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
