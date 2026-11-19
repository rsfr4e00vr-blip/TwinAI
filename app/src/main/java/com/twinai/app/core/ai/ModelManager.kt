package com.twinai.app.core.ai

import android.app.ActivityManager
import android.content.Context

/** Hardware-based advice. Does not download anything; exact files/licences must be checked by the owner. */
object ModelManager {
    data class Advice(val ramMb: Long, val suggestedParams: String, val suggestedFamily: List<String>, val note: String)

    fun totalRamMb(context: Context): Long {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        return mi.totalMem / (1024 * 1024)
    }

    fun advise(context: Context): Advice {
        val ram = totalRamMb(context)
        return when {
            ram >= 11_000 -> Advice(ram, "7B–8B, Q4", listOf("Qwen instruct", "DeepSeek Coder"), "Хватит для 7B в Q4, но будет горячо и медленно.")
            ram >= 7_000 -> Advice(ram, "3B–4B, Q4", listOf("Qwen instruct", "Phi mini"), "Разумный баланс для телефона.")
            ram >= 5_000 -> Advice(ram, "1.5B–3B, Q4", listOf("Qwen small", "Phi mini"), "Крупнее брать не стоит.")
            else -> Advice(ram, "≤1.5B, Q4", listOf("Qwen small"), "Мало RAM: только очень маленькие модели.")
        }
    }
}
