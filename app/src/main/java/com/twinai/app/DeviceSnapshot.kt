package com.twinai.app


data class DeviceSnapshot(
    /** 0..100 when available; -1 when Android did not provide a valid reading. */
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
