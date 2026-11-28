package com.twinai.app

/** Estimates discharge from the latest uninterrupted, non-charging sample window. */
object BatteryTrendAnalyzer {
    private const val MIN_WINDOW_MS = 20L * 60L * 1000L
    private const val MAX_WINDOW_MS = 24L * 60L * 60L * 1000L

    data class Trend(val percentPerHour: Double?, val estimatedHoursRemaining: Double?, val description: String)

    fun analyze(points: List<BatteryPoint>, nowMs: Long = System.currentTimeMillis()): Trend {
        val valid = points.asSequence()
            .filter { it.timeMs > 0L && it.percent in 0..100 && it.timeMs <= nowMs }
            .sortedBy { it.timeMs }
            .distinctBy { it.timeMs }
            .filter { nowMs - it.timeMs <= MAX_WINDOW_MS }
            .toList()
        val lastChargingIndex = valid.indexOfLast { it.charging }
        val discharge = valid.drop(lastChargingIndex + 1).filterNot { it.charging }
        if (discharge.size < 2) return unavailable("Недостаточно данных для оценки разряда. Продолжайте пользоваться TwinAI и обновите измерения позже.")
        val first = discharge.first()
        val last = discharge.last()
        val elapsed = last.timeMs - first.timeMs
        val drop = first.percent - last.percent
        if (elapsed < MIN_WINDOW_MS || drop <= 0) {
            return unavailable("Пока нет устойчивого участка разряда для прогноза. Оценка появится после накопления измерений.")
        }
        val rate = drop.toDouble() / (elapsed.toDouble() / 3_600_000.0)
        if (!rate.isFinite() || rate <= 0.0) return unavailable("Не удалось надёжно оценить скорость разряда.")
        val remaining = (last.percent / rate).takeIf { it.isFinite() && it >= 0.0 }
        val rateText = String.format(java.util.Locale.US, "%.1f", rate)
        val remainingText = remaining?.let { String.format(java.util.Locale.US, "%.1f ч", it) } ?: "н/д"
        return Trend(rate, remaining, "Наблюдаемый разряд: $rateText%/ч · ориентировочно до 0%: $remainingText. Это оценка по редким замерам, не прогноз системы Android.")
    }

    private fun unavailable(message: String) = Trend(null, null, message)
}
