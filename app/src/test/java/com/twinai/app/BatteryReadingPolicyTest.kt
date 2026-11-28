package com.twinai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BatteryReadingPolicyTest {
    @Test fun calculatesValidPercentage() {
        assertEquals(50, BatteryReadingPolicy.percent(50, 100))
        assertEquals(100, BatteryReadingPolicy.percent(5000, 5000))
        assertEquals(0, BatteryReadingPolicy.percent(0, 100))
    }

    @Test fun missingOrInvalidBatteryValuesRemainUnknown() {
        assertEquals(-1, BatteryReadingPolicy.percent(-1, 100))
        assertEquals(-1, BatteryReadingPolicy.percent(10, -1))
        assertEquals(-1, BatteryReadingPolicy.percent(101, 100))
        assertEquals(-1, BatteryReadingPolicy.percent(1, 0))
    }

    @Test fun convertsTemperatureOnlyWhenSensorValueIsValid() {
        assertEquals(32f, BatteryReadingPolicy.temperatureC(320)!!, 0.001f)
        assertNull(BatteryReadingPolicy.temperatureC(-1))
    }
}
