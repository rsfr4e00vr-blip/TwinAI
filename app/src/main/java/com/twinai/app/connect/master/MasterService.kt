package com.twinai.app.connect.master

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.twinai.app.core.TwinCore

/** Keeps the Master server alive in the background (foreground service with a visible notification). */
class MasterService : Service() {
    private var cpuWakeLock: PowerManager.WakeLock? = null

    private fun holdCpuWhileServerRuns() {
        if (cpuWakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        cpuWakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TwinAI:WarehouseServer").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    private fun releaseCpuLock() {
        runCatching { if (cpuWakeLock?.isHeld == true) cpuWakeLock?.release() }
        cpuWakeLock = null
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            WarehouseRelayClient.stopActive()
            MasterServer.current?.stop(); MasterServer.current = null
            releaseCpuLock()
            stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
            return START_NOT_STICKY
        }
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("twinai_master", "TwinAI Master", NotificationManager.IMPORTANCE_LOW))
        val n: Notification = NotificationCompat.Builder(this, "twinai_master")
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("TwinAI Master работает")
            .setContentText("Работает в фоне; активный режим расходует батарею")
            .setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)
        holdCpuWhileServerRuns()
        val server = MasterServer.current ?: MasterServer(applicationContext, TwinCore.get(this)).also { MasterServer.current = it }
        runCatching {
            server.start()
            // Create a short-lived one-time code automatically so pairing needs no extra
            // "generate code" step after starting the Warehouse.
            if (server.pairingCode == null) server.newPairingCode()
        }
        Thread {
            try { Thread.sleep(1200) } catch (_: InterruptedException) { return@Thread }
            runCatching { WarehouseRelayClient.startSaved(applicationContext) }
        }.start()
        return START_STICKY
    }

    override fun onDestroy() { WarehouseRelayClient.stopActive(); MasterServer.current?.stop(); MasterServer.current = null; releaseCpuLock(); super.onDestroy() }

    companion object { const val ACTION_STOP = "com.twinai.app.STOP_MASTER" }
}
