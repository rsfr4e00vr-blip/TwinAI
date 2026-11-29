package com.twinai.app.hub

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.twinai.app.voice.SpeechVoiceApplier
import com.twinai.app.voice.SpeechVoiceInfo
import com.twinai.app.voice.SpeechVoicePrefs
import com.twinai.app.voice.SpeechVoiceSelector
import com.twinai.app.voice.VoiceGender

@Composable
fun SpeechVoiceCard(context: Context) {
    val prefs = remember { SpeechVoicePrefs(context) }
    var voices by remember { mutableStateOf<List<SpeechVoiceInfo>>(emptyList()) }
    var selected by remember { mutableStateOf(prefs.voiceName) }
    var rate by remember { mutableStateOf(prefs.rate) }
    var pitch by remember { mutableStateOf(prefs.pitch) }
    var status by remember { mutableStateOf("Загружаю голоса Android…") }
    val engineState = remember { mutableStateOf<TextToSpeech?>(null) }

    fun refresh() {
        val engine = engineState.value
        if (engine == null) {
            status = "Синтез речи Android ещё запускается."
            return
        }
        voices = SpeechVoiceSelector.candidates(SpeechVoiceApplier.listVoices(engine), "ru")
        status = if (voices.isEmpty()) {
            "Русские голоса не найдены. Установи русский голос или другой TTS-движок."
        } else {
            "Доступно русских голосов: ${voices.size}. Ирина не обязательна."
        }
    }

    DisposableEffect(Unit) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context.applicationContext) { result ->
            if (result == TextToSpeech.SUCCESS) {
                engineState.value = engine
                refresh()
            } else {
                status = "Системный синтез речи Android недоступен."
            }
        }
        onDispose {
            runCatching { engine?.stop() }
            runCatching { engine?.shutdown() }
            engineState.value = null
        }
    }

    val activeName = SpeechVoiceSelector.choose(voices, "ru", selected)?.name
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("ГОЛОС ТВИНА", style = MaterialTheme.typography.titleMedium)
            Text("Выбирай любой установленный русский голос Android. Можно прослушать образец, сохранить выбор и настроить скорость и высоту. Дополнительные голоса устанавливаются через движок синтеза речи телефона.", style = MaterialTheme.typography.bodySmall)
            Text(status, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
            voices.forEach { voice ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (voice.name == activeName) "${voice.name}  ✓" else voice.name)
                        val gender = when (SpeechVoiceSelector.guessGender(voice.name)) {
                            VoiceGender.FEMALE -> "женский голос (предположение)"
                            VoiceGender.MALE -> "мужской голос (предположение)"
                            VoiceGender.UNKNOWN -> "тип голоса не определён"
                        }
                        Text("$gender · ${if (voice.requiresNetwork) "нужен интернет" else "офлайн"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = {
                        val ok = engineState.value?.let { SpeechVoiceApplier.preview(it, voice.name, rate, pitch) } == true
                        status = if (ok) "Воспроизвожу образец: ${voice.name}" else "Не удалось воспроизвести этот голос."
                    }) { Text("Слушать") }
                    TextButton(onClick = {
                        prefs.voiceName = voice.name
                        selected = voice.name
                        status = "Сохранён голос: ${voice.name}. Он будет применён к следующим ответам."
                    }) { Text("Выбрать") }
                }
            }
            Text("Скорость: ${"%.2f".format(rate)}")
            Slider(value = rate, onValueChange = { rate = it }, onValueChangeFinished = { prefs.rate = rate }, valueRange = SpeechVoicePrefs.RATE_MIN..SpeechVoicePrefs.RATE_MAX)
            Text("Высота: ${"%.2f".format(pitch)}")
            Slider(value = pitch, onValueChange = { pitch = it }, onValueChangeFinished = { prefs.pitch = pitch }, valueRange = SpeechVoicePrefs.PITCH_MIN..SpeechVoicePrefs.PITCH_MAX)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { refresh() }) { Text("Обновить") }
                TextButton(onClick = {
                    prefs.voiceName = ""
                    selected = ""
                    status = "Включён автоматический выбор лучшего русского голоса."
                }) { Text("Авто") }
            }
            Button(onClick = {
                val opened = runCatching {
                    context.startActivity(Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.isSuccess
                if (!opened) runCatching {
                    context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.onFailure { status = "Не удалось открыть настройки синтеза речи." }
            }, modifier = Modifier.fillMaxWidth()) { Text("Установить другие голоса Android") }
        }
    }
}
