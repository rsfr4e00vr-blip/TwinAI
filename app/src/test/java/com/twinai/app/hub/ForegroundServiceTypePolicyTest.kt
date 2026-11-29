package com.twinai.app.hub

import android.content.pm.ServiceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ForegroundServiceTypePolicyTest {
    @Test
    fun microphoneTypeStartsAtAndroid11() {
        assertNull(ForegroundServiceTypePolicy.microphone(28))
        assertNull(ForegroundServiceTypePolicy.microphone(29))
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE, ForegroundServiceTypePolicy.microphone(30))
    }

    @Test
    fun screenRecordingUsesOnlySupportedTypesForEachApi() {
        assertNull(ForegroundServiceTypePolicy.screenRecording(28))
        assertEquals(
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
            ForegroundServiceTypePolicy.screenRecording(29)
        )
        assertEquals(
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            ForegroundServiceTypePolicy.screenRecording(30)
        )
    }
}
