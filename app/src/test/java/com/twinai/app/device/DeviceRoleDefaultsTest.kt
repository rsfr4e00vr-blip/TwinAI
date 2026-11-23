package com.twinai.app.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceRoleDefaultsTest {
    @Test fun redmi10cIsSuggestedAsWarehouse() {
        assertEquals(DeviceRoleDefaults.WAREHOUSE,
            DeviceRoleDefaults.recommendedRole("Xiaomi", "Redmi", "220333QAG", "fog", "fog"))
        assertEquals(DeviceRoleDefaults.WAREHOUSE,
            DeviceRoleDefaults.recommendedRole("Xiaomi", "Redmi", "Redmi 10C", "fog", "fog"))
    }

    @Test fun oppoReno5LiteIsSuggestedAsClient() {
        assertEquals(DeviceRoleDefaults.CLIENT,
            DeviceRoleDefaults.recommendedRole("OPPO", "OPPO", "CPH2205", "CPH2205", "OP4F2F"))
        assertEquals(DeviceRoleDefaults.CLIENT,
            DeviceRoleDefaults.recommendedRole("OPPO", "OPPO", "Reno5 Lite", "CPH2205", "op4f2f"))
    }

    @Test fun unknownPhonesDoNotGetAnInventedRole() {
        assertNull(DeviceRoleDefaults.recommendedRole("Samsung", "Samsung", "SM-A546B", "a54x", "a54x"))
    }
}
