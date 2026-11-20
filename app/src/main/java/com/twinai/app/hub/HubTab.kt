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
    var status by remember { mutableStateOf("Готов к команде") }
    var heard by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf("Нажми микрофон и произнеси команду") }
    var controller by remember { mutableStateOf<HubVoiceController?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) controller?.listen() else status = "Нужен доступ к микрофону"
    }
    DisposableEffect(Unit) {
        controller = HubVoiceController(context, { phrase ->
            heard = phrase
            val service = HubAccessibilityService.instance
            val result = when {
                phrase.startsWith("открой ", true) -> {
                    val appName = phrase.substringAfter(" ", "")
                    if (controller?.launchApp(appName) == true) "Открываю $appName" else "Не нашла приложение $appName"
                }
                service != null -> service.perform(phrase)
                else -> "Включи службу TwinAI в настройках специальных возможностей"
            }
            feedback = result
            controller?.speak(result)
        }, { status = it })
        onDispose { controller?.destroy(); controller = null }
    }
    val pm = context.packageManager
    val apps = remember {
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL)
            .map { it.loadLabel(pm).toString() }.distinct().sorted()
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("TWINAI HUB", style = MaterialTheme.typography.titleLarge)
        Text("Голосовое управление телефоном", style = MaterialTheme.typography.titleMedium)
        Text(status, color = MaterialTheme.colorScheme.primary)
        Button(onClick = {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) controller?.listen()
            else permission.launch(Manifest.permission.RECORD_AUDIO)
        }, modifier = Modifier.fillMaxWidth()) { Text("🎙 Сказать команду") }
        Text("Распознано: $heard")
        Text(feedback)
        OutlinedButton(onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }, modifier = Modifier.fillMaxWidth()) {
            Text("Включить управление экраном (Специальные возможности)")
        }
        Text("Команды: «открой YouTube», «назад», «домой», «последние приложения», «уведомления», «нажми Поиск», «прокрути вниз».")
        Divider()
        Text("Приложения на телефоне · нажми для запуска")
        LazyColumn(modifier = Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(apps) { name -> TextButton(onClick = { controller?.launchApp(name) }, modifier = Modifier.fillMaxWidth()) { Text(name) } }
        }
    }
}
