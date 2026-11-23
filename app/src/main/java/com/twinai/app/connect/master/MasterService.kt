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
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import androidx.core.app.NotificationCompat
import com.twinai.app.core.TwinCore
import com.twinai.app.core.agent.ApprovalGate

/** Keeps the Master server alive in the background (foreground service with a visible notification). */
class MasterService : Service() {
    private var cpuWakeLock: PowerManager.WakeLock? = null
    private val relayLifecycleLock = Any()
    private val relayScheduler = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "TwinAI-Warehouse-relay-start").apply { isDaemon = true } }
    @Volatile private var serviceActive = false
    @Volatile private var relayStartTask: ScheduledFuture<*>? = null
    private var relayGeneration = 0L
    @Volatile private var approvalRequest: ApprovalGate.Request? = null
    private var approvalListenerRegistered = false
    private val approvalListener: (ApprovalGate.Request?) -> Unit = { request ->
        approvalRequest = request
        val status = if (request == null) "Подтверждение завершено" else "Ожидается разрешение: ${request.tool}"
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, masterNotification(status))
    }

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

    private fun masterNotification(status: String): Notification {
        val builder = NotificationCompat.Builder(this, "twinai_master")
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("TwinAI — Склад")
            .setContentText(status)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        if (approvalRequest != null) {
            val approve = android.app.PendingIntent.getService(
                this, 31, Intent(this, MasterService::class.java).setAction(ACTION_APPROVE),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            )
            val deny = android.app.PendingIntent.getService(
                this, 32, Intent(this, MasterService::class.java).setAction(ACTION_DENY),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(android.R.drawable.ic_menu_view, "Разрешить", approve)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Отклонить", deny)
        }
        return builder.build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            synchronized(relayLifecycleLock) {
                serviceActive = false
                relayGeneration++
                relayStartTask?.cancel(false)
                relayStartTask = null
                WarehouseRelayClient.stopActive()
            }
            TwinCore.get(this).gate.removePendingListener(approvalListener)
            approvalListenerRegistered = false
            WarehouseRelayClient.stopActive()
            MasterServer.current?.stop(); MasterServer.current = null
            releaseCpuLock()
            stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_APPROVE) {
            TwinCore.get(this).gate.answer(true)
            approvalRequest = null
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, masterNotification("Действие разрешено"))
            return START_STICKY
        } else if (intent?.action == ACTION_DENY) {
            TwinCore.get(this).gate.answer(false)
            approvalRequest = null
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, masterNotification("Действие отклонено"))
            return START_STICKY
        }
        synchronized(relayLifecycleLock) { serviceActive = true; relayGeneration++ }
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("twinai_master", "TwinAI Master", NotificationManager.IMPORTANCE_LOW))
        val core = TwinCore.get(this)
        if (!approvalListenerRegistered) {
            core.gate.addPendingListener(approvalListener)
            approvalListenerRegistered = true
        }
        val n: Notification = masterNotification(
            if (approvalRequest == null) "Работает в фоне; активный режим расходует батарею"
            else "Ожидается разрешение: ${approvalRequest?.tool}"
        )
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)
        holdCpuWhileServerRuns()
        val server = MasterServer.current ?: MasterServer(applicationContext, TwinCore.get(this)).also { MasterServer.current = it }
        runCatching {
            server.start { state ->
                getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, masterNotification(state))
            }
            // Create a short-lived one-time code automatically so pairing needs no extra
            // "generate code" step after starting the Warehouse.
            if (server.pairingCode == null) server.newPairingCode()
        }
        synchronized(relayLifecycleLock) {
            relayStartTask?.cancel(false)
            val generation = relayGeneration
            relayStartTask = relayScheduler.schedule({
                synchronized(relayLifecycleLock) {
                    if (serviceActive && relayGeneration == generation) runCatching { WarehouseRelayClient.startSaved(applicationContext) }
                }
            }, 1200, TimeUnit.MILLISECONDS)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        synchronized(relayLifecycleLock) {
            serviceActive = false
            relayGeneration++
            relayStartTask?.cancel(false)
            relayStartTask = null
            WarehouseRelayClient.stopActive()
        }
        relayScheduler.shutdownNow()
        TwinCore.get(this).gate.removePendingListener(approvalListener)
        approvalListenerRegistered = false
        WarehouseRelayClient.stopActive()
        MasterServer.current?.stop()
        MasterServer.current = null
        releaseCpuLock()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.twinai.app.STOP_MASTER"
        const val ACTION_APPROVE = "com.twinai.app.APPROVE_AGENT_ACTION"
        const val ACTION_DENY = "com.twinai.app.DENY_AGENT_ACTION"
        private const val NOTIFICATION_ID = 1
    }
}
