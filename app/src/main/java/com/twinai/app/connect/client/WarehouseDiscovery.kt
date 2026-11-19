package com.twinai.app.connect.client

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build

/** Discovers a TwinAI Warehouse advertised on the same local network via Android NSD/mDNS. */
class WarehouseDiscovery(context: Context) {
    private val manager = context.applicationContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    @Volatile private var listener: NsdManager.DiscoveryListener? = null

    fun start(onFound: (host: String, port: Int, name: String) -> Unit, onError: (String) -> Unit = {}) {
        stop()
        val discovery = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                onError("Не удалось начать поиск Склада (код $errorCode)")
                stop()
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (serviceInfo.serviceType.trimEnd('.') != "_twinai._tcp") return
                @Suppress("DEPRECATION")
                manager.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        val address = if (Build.VERSION.SDK_INT >= 34) info.hostAddresses.firstOrNull()?.hostAddress else info.host?.hostAddress
                        if (!address.isNullOrBlank() && info.port > 0) {
                            onFound(address, info.port, info.serviceName)
                            stop()
                        }
                    }
                })
            }
        }
        listener = discovery
        runCatching { manager.discoverServices("_twinai._tcp.", NsdManager.PROTOCOL_DNS_SD, discovery) }
            .onFailure { onError(it.message ?: "Ошибка поиска") }
    }

    fun stop() {
        val current = listener ?: return
        listener = null
        runCatching { manager.stopServiceDiscovery(current) }
    }
}
