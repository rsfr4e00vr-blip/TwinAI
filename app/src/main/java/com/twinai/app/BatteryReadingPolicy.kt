package com.twinai.app

/** Converts Android battery sticky-broadcast values without inventing a 0% reading. */
object BatteryReadingPolicy {
    const val UNKNOWN_PERCENT = -1

    fun percent(level: Int, scale: Int): Int {
        if (level < 0 || scale <= 0 || level > scale) return UNKNOWN_PERCENT
        return ((level.toDouble() / scale.toDouble()) * 100.0).toInt().coerceIn(0, 100)
    }

    fun temperatureC(rawTenthsC: Int): Float? =
        rawTenthsC.takeIf { it >= 0 }?.div(10f)
}
