package com.twinai.app

import org.junit.Assert.*
import org.junit.Test

class BatteryTrendAnalyzerTest {
    private val now = 10_000_000L

    @Test fun estimatesOnlyFromLatestDischargeWindow() {
        val points = listOf(
            BatteryPoint(now - 3_600_000L, 90, 30f, false),
            BatteryPoint(now - 1_800_000L, 80, 31f, false),
            BatteryPoint(now, 70, 32f, false),
        )
        val trend = BatteryTrendAnalyzer.analyze(points, now)
        assertEquals(20.0, trend.percentPerHour!!, 0.001)
        assertEquals(3.5, trend.estimatedHoursRemaining!!, 0.001)
    }

    @Test fun chargingResetsPreviousDischargeWindow() {
        val points = listOf(
            BatteryPoint(now - 7_200_000L, 90, null, false),
            BatteryPoint(now - 3_600_000L, 80, null, true),
            BatteryPoint(now - 1_800_000L, 85, null, false),
            BatteryPoint(now, 84, null, false),
        )
        assertEquals(2.0, BatteryTrendAnalyzer.analyze(points, now).percentPerHour!!, 0.001)
    }

    @Test fun ignoresInvalidAndFutureSamples() {
        val points = listOf(
            BatteryPoint(now - 3_600_000L, 90, null, false),
            BatteryPoint(now, 101, null, false),
            BatteryPoint(now + 60_000L, 80, null, false),
        )
        assertNull(BatteryTrendAnalyzer.analyze(points, now).percentPerHour)
    }

    @Test fun requiresEnoughElapsedTimeAndActualDrop() {
        val points = listOf(
            BatteryPoint(now - 5 * 60_000L, 90, null, false),
            BatteryPoint(now, 89, null, false),
        )
        assertNull(BatteryTrendAnalyzer.analyze(points, now).percentPerHour)
    }
}
