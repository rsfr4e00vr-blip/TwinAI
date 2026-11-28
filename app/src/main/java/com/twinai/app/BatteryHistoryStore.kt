package com.twinai.app

import android.content.Context

/** Lightweight local history. Data is stored only on this device in app-private preferences. */
class BatteryHistoryStore(context: Context) {
    private val prefs = context.getSharedPreferences("battery_history_stage2", Context.MODE_PRIVATE)


    fun record(snapshot: DeviceSnapshot, force: Boolean = false) {
        if (snapshot.batteryPercent !in 0..100) return
        val now = System.currentTimeMillis()
        val last = prefs.getLong("last_record", 0L)
        // Keep records at least 15 minutes apart unless explicitly requested; also retain state changes.
        val lastPercent = prefs.getInt("last_percent", -1)
        val lastCharging = prefs.getBoolean("last_charging", false)
        if (!force && now - last < 15 * 60 * 1000 && lastPercent == snapshot.batteryPercent && lastCharging == snapshot.isCharging) return
        val old = prefs.getString("points", "") ?: ""
        val row = listOf(now, snapshot.batteryPercent, snapshot.temperatureC ?: -1f, if (snapshot.isCharging) 1 else 0).joinToString(",")
        val rows = (old.split(";").filter { it.isNotBlank() } + row).takeLast(240)
        prefs.edit().putString("points", rows.joinToString(";"))
            .putLong("last_record", now).putInt("last_percent", snapshot.batteryPercent)
            .putBoolean("last_charging", snapshot.isCharging).apply()
    }

    fun points(): List<BatteryPoint> = (prefs.getString("points", "") ?: "").split(";")
        .mapNotNull { row ->
            val parts = row.split(",")
            if (parts.size != 4) null else runCatching {
                val timestamp = parts[0].toLong()
                val percent = parts[1].toInt()
                val temperature = parts[2].toFloat().takeIf { it.isFinite() && it in 0f..100f }
                require(timestamp > 0L && percent in 0..100)
                BatteryPoint(timestamp, percent, temperature, parts[3] == "1")
            }.getOrNull()
        }
}

data class BatteryPoint(val timeMs: Long, val percent: Int, val tempC: Float?, val charging: Boolean)
