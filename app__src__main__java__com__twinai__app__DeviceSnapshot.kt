package com.twinai.app


data class DeviceSnapshot(
    val batteryPercent: Int,
    val temperatureC: Float?,
    val isCharging: Boolean,
    val ramTotalMb: Long,
    val ramAvailableMb: Long,
    val storageTotalGb: Double,
    val storageFreeGb: Double,
    val batteryVoltageMv: Int? = null,
    val batteryHealth: String = "Unknown",
    val batteryTechnology: String? = null,
)
