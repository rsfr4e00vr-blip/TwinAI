package com.twinai.app.hub

import android.content.pm.ServiceInfo

/** Maps foreground-service types to the Android API level that introduced each type. */
internal object ForegroundServiceTypePolicy {
    /** Microphone foreground-service type was introduced in Android 11 (API 30). */
    fun microphone(apiLevel: Int): Int? =
        if (apiLevel >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else null

    /**
     * Screen capture requires mediaProjection from API 29. The microphone type is
     * added only from API 30; API 28 uses the legacy two-argument startForeground call.
     */
    fun screenRecording(apiLevel: Int): Int? = when {
        apiLevel >= 30 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        apiLevel >= 29 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        else -> null
    }
}
