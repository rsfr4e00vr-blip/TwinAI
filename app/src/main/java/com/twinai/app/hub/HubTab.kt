package com.twinai.app.hub

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.content.Context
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
    var active by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Голосовой помощник выключен") }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val mic = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (mic) startVoice(context).also {
            active = true
            status = "Джарвис запущен. Можешь заблокировать экран."
        } else {
            status = "Без доступа к микрофону я не смогу слушать команды."
        }
    }

    val pm = context.packageManager
    val apps = remember {
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL)
            .map { it.loadLabel(pm).toString() }.distinct().sorted()
    }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("TWINAI HUB", style = MaterialTheme.typography.titleLarge)
        Text("Голосовой помощник Джарвис", style = MaterialTheme.typography.titleMedium)
        Text(status, color = MaterialTheme.colorScheme.primary)
        Button(onClick = {
            if (active) {
                context.stopService(Intent(context, HubVoiceService::class.java))
                active = false
                status = "Голосовой помощник остановлен"
            } else {
                val needed = mutableListOf(Manifest.permission.RECORD_AUDIO)
                if (Build.VERSION.SDK_INT >= 33) needed += Manifest.permission.POST_NOTIFICATIONS
                permission.launch(needed.toTypedArray())
            }
        }, modifier = Modifier.fillMaxWidth()) {
            Text(if (active) "■ Остановить Джарвиса" else "🎙 Запустить Джарвиса")
        }
        Text("После запуска появится постоянное уведомление. Нажми «Остановить» в нём, чтобы выключить прослушивание.")
        OutlinedButton(onClick = {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }, modifier = Modifier.fillMaxWidth()) {
            Text("1. Разрешить управление другими приложениями")
        }
        OutlinedButton(onClick = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:" + context.packageName)
                }
                context.startActivity(intent)
            } else status = "Для этой версии Android настройка не требуется."
        }, modifier = Modifier.fillMaxWidth()) {
            Text("2. Разрешить работу без ограничений батареи")
        }
        Text("Команды: «открой YouTube», «назад», «домой», «уведомления», «нажми Поиск», «прокрути вниз».")
        Divider()
        Text("Приложения на телефоне · нажми для запуска")
        LazyColumn(modifier = Modifier.heightIn(max = 260.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(apps) { name ->
                TextButton(onClick = {
                    val launch = pm.getLaunchIntentForPackage(
                        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL)
                            .firstOrNull { it.loadLabel(pm).toString() == name }?.activityInfo?.packageName ?: ""
                    )
                    if (launch != null) context.startActivity(launch)
                }, modifier = Modifier.fillMaxWidth()) { Text(name) }
            }
        }
        Text("Ограничения: микрофон в фоне работает через foreground-службу и постоянное уведомление. Android может ограничивать распознавание речи в зависимости от системного сервиса, производителя и режима энергосбережения. При выключенном питании телефона помощник не работает.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun startVoice(context: Context) {
    val intent = Intent(context, HubVoiceService::class.java)
    ContextCompat.startForegroundService(context, intent)
}
