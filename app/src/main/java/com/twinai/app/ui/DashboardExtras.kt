package com.twinai.app.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Composable
fun SetupCard(context: Context, onNavigate: (String) -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF182630))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Быстрый запуск TwinAI", style = MaterialTheme.typography.titleMedium, color = Color.White)
            Text(
                "Настрой голос, подключи Склад или начни общаться с локальной нейросетью.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFFB7C7D5)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onNavigate("Hub") }) { Text("Голос") }
                Button(onClick = { onNavigate("Chat") }) { Text("Чат") }
                Button(onClick = { onNavigate("Devices") }) { Text("Склад") }
            }
        }
    }
}

@Composable
fun CharacterTab(context: Context) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF182630))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Характер TwinAI", style = MaterialTheme.typography.titleLarge, color = Color.White)
            Text(
                "TwinAI общается дружелюбно, уверенно и по делу. Она старается отвечать кратко, объяснять сложные задачи понятными шагами и честно сообщать, если Android или приложение не разрешили выполнить действие.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFFB7C7D5)
            )
            Text(
                "Голосовой стиль и произношение используют голос, выбранный в системных настройках Android.",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF9EADBD)
            )
        }
    }
}
