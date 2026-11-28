package com.twinai.app

import android.os.Bundle
import android.app.Activity
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.twinai.app.hub.HubTab

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LocalAgentStore(this)
        if (android.os.Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        setContent { TwinAITheme { Dashboard(this) } }
    }
}


@Composable
private fun TwinAITheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme(
        primary = Color(0xFF67DCA3), secondary = Color(0xFF79B9FF),
        background = Color(0xFF0D1117), surface = Color(0xFF151C24)
    ), content = content)
}


@Composable
private fun Dashboard(context: android.content.Context) {
    var snapshot by remember { mutableStateOf(DeviceDiagnostics.read(context)) }
    val historyStore = remember { BatteryHistoryStore(context) }
    historyStore.record(snapshot)
    var tab by rememberSaveable { mutableStateOf("Overview") }
    val uiPrefs = remember { context.getSharedPreferences("twinai_ui", android.content.Context.MODE_PRIVATE) }
    var immersiveMode by remember { mutableStateOf(uiPrefs.getBoolean("immersive_mode", false)) }
    SideEffect {
        (context as? Activity)?.window?.let { window ->
            WindowCompat.setDecorFitsSystemWindows(window, !immersiveMode)
            WindowInsetsControllerCompat(window, window.decorView).let { controller ->
                if (immersiveMode) {
                    controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                } else {
                    controller.show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
    }
    Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF0D1117)) {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                com.twinai.app.ui.AvatarOrb()
                Column {
                    Text("TwinAI", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = Color.White)
                    Text("Personal Local AI Agent", color = Color(0xFF9EADBD))
                }
                }
                TextButton(onClick = {
                    immersiveMode = !immersiveMode
                    uiPrefs.edit().putBoolean("immersive_mode", immersiveMode).apply()
                }) {
                    Text(if (immersiveMode) "Обычный вид" else "На весь экран", color = Color(0xFF67DCA3))
                }
            }
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Overview", "Hub", "Battery", "Chat", "Характер", "Memory", "Projects", "Devices").forEach { label ->
                    FilterChip(selected = tab == label, onClick = { tab = label }, label = { Text(label) })
                }
            }
            when (tab) {
                "Hub" -> HubTab()
                "Battery" -> BatteryDetails(snapshot, historyStore, onRefresh = {
                    snapshot = DeviceDiagnostics.read(context)
                    historyStore.record(snapshot, force = true)
                })
                "Chat" -> com.twinai.app.ui.ChatTab(context)
                "Характер" -> com.twinai.app.ui.CharacterTab(context)
                "Memory" -> com.twinai.app.ui.MemoryTab(context)
                "Projects" -> com.twinai.app.ui.ProjectsTab(context)
                "Devices" -> com.twinai.app.ui.DevicesTab(context)
                else -> {
                    com.twinai.app.ui.SetupCard(context) { target -> tab = target }
                    BatteryCard(snapshot)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetricCard("RAM", "${snapshot.ramAvailableMb} MB", "available", Modifier.weight(1f))
                        MetricCard("Storage", "${snapshot.storageFreeGb.fmt()} GB", "free", Modifier.weight(1f))
                    }
                    MetricCard("Device temperature", snapshot.temperatureC?.let { "${it}°C" } ?: "Unavailable", "Battery sensor", Modifier.fillMaxWidth())
                    OptimizerCard(snapshot)
                }
            }
            Text("TwinAI 0.17.4 · голосовое управление · Склад и Клиент", color = Color(0xFF647586), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun BatteryCard(s: DeviceSnapshot) {
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF182630)), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("BATTERY", color = Color(0xFF9EB3C5))
            Text(s.batteryPercent.takeIf { it in 0..100 }?.let { "$it%" } ?: "N/A", style = MaterialTheme.typography.displayMedium, color = Color.White, fontWeight = FontWeight.Bold)
            if (s.batteryPercent in 0..100) {
                LinearProgressIndicator(progress = { s.batteryPercent / 100f }, modifier = Modifier.fillMaxWidth(), color = Color(0xFF67DCA3), trackColor = Color(0xFF2C3B46))
            } else {
                Text("Android battery percentage is unavailable", color = Color(0xFF9EADBD))
            }
            Text(when {
                s.batteryPercent !in 0..100 -> "Battery reading unavailable"
                s.isCharging -> "Charging / plugged in"
                else -> "On battery"
            }, color = Color(0xFF67DCA3))
        }
    }
}
@Composable
private fun MetricCard(title: String, value: String, subtitle: String, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = Color(0xFF151C24)), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, color = Color(0xFF9EADBD))
            Text(value, style = MaterialTheme.typography.titleLarge, color = Color.White, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = Color(0xFF67DCA3), style = MaterialTheme.typography.bodySmall)
        }
    }
}
@Composable
private fun OptimizerCard(s: DeviceSnapshot) {
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF1B3027)), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("TwinAI · Диагностика", color = Color(0xFF67DCA3), fontWeight = FontWeight.Bold)
            Text(
                when {
                    s.batteryPercent !in 0..100 -> "Android не предоставил уровень заряда. Обновите диагностику."
                    s.batteryPercent < 15 -> "Заряд критически низкий. Включите энергосбережение Android."
                    s.batteryPercent < 25 -> "Заряд низкий. Рекомендуется подключить зарядку."
                    s.temperatureC != null && s.temperatureC!! > 40 -> "Температура батареи повышена (${s.temperatureC}°C). Избегайте тяжёлых задач."
                    else -> "Состояние в норме. Рекомендации только консультативные — настройки системы не меняются."
                },
                color = Color.White
            )
            Text("Battery AI не изменяет системные настройки автоматически.", color = Color(0xFFADC4B7), style = MaterialTheme.typography.bodySmall)
        }
    }
}
private fun Double.fmt() = String.format(java.util.Locale.US, "%.1f", this)


@Composable
private fun BatteryDetails(snapshot: DeviceSnapshot, store: BatteryHistoryStore, onRefresh: () -> Unit) {
    val points = store.points()
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF182630)), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("BATTERY AI", color = Color(0xFF67DCA3), fontWeight = FontWeight.Bold)
            Text(snapshot.batteryPercent.takeIf { it in 0..100 }?.let { "$it%" } ?: "N/A", style = MaterialTheme.typography.displayLarge, color = Color.White, fontWeight = FontWeight.Bold)
            if (snapshot.batteryPercent in 0..100) {
                LinearProgressIndicator(progress = { snapshot.batteryPercent / 100f }, modifier = Modifier.fillMaxWidth(), color = Color(0xFF67DCA3), trackColor = Color(0xFF2C3B46))
            } else {
                Text("Android battery percentage is unavailable", color = Color(0xFF9EADBD))
            }
            Text(when {
                snapshot.batteryPercent !in 0..100 -> "Battery reading unavailable"
                snapshot.isCharging -> "Charging or full"
                else -> "Discharging"
            }, color = Color(0xFFB7C7D5))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricCard("Battery temp", snapshot.temperatureC?.let { "%.1f°C".format(it) } ?: "N/A", "Current sensor", Modifier.weight(1f))
                MetricCard("Voltage", snapshot.batteryVoltageMv?.let { "${it} mV" } ?: "N/A", "Battery voltage", Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricCard("Health", snapshot.batteryHealth, "Android-reported", Modifier.weight(1f))
                MetricCard("Technology", snapshot.batteryTechnology ?: "N/A", "Battery type", Modifier.weight(1f))
            }
            Text("History · local only", color = Color.White, fontWeight = FontWeight.SemiBold)
            if (points.size >= 2) {
                BatteryHistoryChart(points, Modifier.fillMaxWidth().height(130.dp))
                Text(BatteryTrendAnalyzer.analyze(points).description, color = Color(0xFFB7C7D5))
                Text("Saved samples: ${points.size} · history is collected while TwinAI is used and on manual refresh; no hidden background tracking.", color = Color(0xFF9EADBD), style = MaterialTheme.typography.bodySmall)
            } else {
                Text("History will form as measurements are collected. Press Refresh to save a sample.", color = Color(0xFF9EADBD))
            }
            Button(onClick = onRefresh, modifier = Modifier.fillMaxWidth()) { Text("Refresh and save sample") }
        }
    }
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF1B3027)), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Battery recommendations", color = Color(0xFF67DCA3), fontWeight = FontWeight.Bold)
            val recommendation = when {
                snapshot.temperatureC != null && snapshot.temperatureC >= 42f -> "Battery temperature is high. Pause heavy tasks and move the phone away from heat."
                snapshot.batteryPercent in 0..15 && !snapshot.isCharging -> "Charge soon. Consider Android Battery Saver to reduce background use."
                snapshot.batteryPercent !in 0..100 -> "Battery level is unavailable from Android. Refresh the reading and check the system battery indicator."
                snapshot.isCharging && snapshot.temperatureC != null && snapshot.temperatureC >= 38f -> "Charging while warm. Avoid intensive games or navigation until temperature falls."
                else -> "No urgent battery warning from the available readings. Avoid heat and review apps with unusually high battery usage in Android Settings."
            }
            Text(recommendation, color = Color.White)
            Text("Recommendations are advisory. TwinAI does not change system settings or claim battery health/capacity beyond what Android exposes.", color = Color(0xFFADC4B7), style = MaterialTheme.typography.bodySmall)
        }
    }
}


@Composable
private fun BatteryHistoryChart(points: List<BatteryPoint>, modifier: Modifier = Modifier) {
    val recent = points.takeLast(48)
    Canvas(modifier) {
        if (recent.size < 2) return@Canvas
        // Reference lines at 25%, 50%, 75% to make the trend easier to read.
        listOf(0.25f, 0.5f, 0.75f).forEach { fraction ->
            val y = size.height * fraction
            drawLine(Color(0xFF33424E), Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
        }
        val path = Path()
        val xStep = size.width / (recent.size - 1).toFloat()
        recent.forEachIndexed { index, point ->
            val y = size.height * (1f - point.percent / 100f)
            val x = index * xStep
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color = Color(0xFF67DCA3), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx()))
    }
}
