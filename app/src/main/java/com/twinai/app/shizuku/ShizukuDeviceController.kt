package com.twinai.app.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import rikka.shizuku.Shizuku

/** Optional, user-authorized ADB/root bridge. It never executes arbitrary model-generated shell text. */
object ShizukuDeviceController {
    private const val REQUEST_CODE = 1701

    @Volatile private var remote: ITwinAIPrivilegedService? = null
    @Volatile private var args: Shizuku.UserServiceArgs? = null
    @Volatile var status: String = "Shizuku не подключён"
        private set
    @Volatile private var stateListener: ((String) -> Unit)? = null

    init {
        Shizuku.addBinderReceivedListenerSticky {
            updateStatus("Shizuku запущен. Проверь разрешение TwinAI.")
        }
        Shizuku.addBinderDeadListener {
            remote = null
            updateStatus("Shizuku остановлен или потерял связь")
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            remote = ITwinAIPrivilegedService.Stub.asInterface(service)
            updateStatus("Расширенное управление Android подключено через Shizuku")
        }

        override fun onServiceDisconnected(name: ComponentName) {
            remote = null
            updateStatus("Связь с Shizuku потеряна")
        }
    }

    fun setStateListener(listener: ((String) -> Unit)?) {
        stateListener = listener
        listener?.invoke(status)
    }

    fun isBinderAvailable(): Boolean =
        runCatching { Shizuku.pingBinder() && !Shizuku.isPreV11() }.getOrDefault(false)

    fun hasPermission(): Boolean =
        runCatching { isBinderAvailable() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }
            .getOrDefault(false)

    fun requestPermission() {
        check(isBinderAvailable()) { "Сначала запусти приложение Shizuku" }
        Shizuku.requestPermission(REQUEST_CODE)
        updateStatus("Ожидаю разрешение Shizuku")
    }

    fun bind(context: Context) {
        check(hasPermission()) { "Нет разрешения Shizuku. Подтверди его в приложении Shizuku." }
        if (remote != null) return
        val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        val isDebuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        val serviceArgs = Shizuku.UserServiceArgs(
            ComponentName(context.packageName, TwinAIPrivilegedService::class.java.name)
        ).daemon(false)
            .processNameSuffix("twinai-system")
            .debuggable(isDebuggable)
            .version(packageInfo.longVersionCode.toInt())
        args = serviceArgs
        Shizuku.bindUserService(serviceArgs, connection)
        updateStatus("Подключаю системный сервис…")
    }

    fun unbind() {
        val serviceArgs = args ?: return
        runCatching { Shizuku.unbindUserService(serviceArgs, connection, true) }
        args = null
        remote = null
        updateStatus("Расширенное управление отключено")
    }

    fun getDeviceInfo(): String = service().getDeviceInfo()
    fun getScreenBrightness(): Int = service().getScreenBrightness()
    fun setScreenBrightness(value: Int): String = service().setScreenBrightness(value)
    fun setScreenTimeout(milliseconds: Int): String = service().setScreenTimeout(milliseconds)
    fun setAnimationScale(scale: Float): String = service().setAnimationScale(scale)
    fun forceStopApp(packageName: String): String = service().forceStopApp(packageName)

    fun isConnected(): Boolean = remote != null

    private fun service(): ITwinAIPrivilegedService =
        remote ?: error("Shizuku-сервис не подключён. Запусти Shizuku, выдай TwinAI разрешение и нажми «Подключить».")

    private fun updateStatus(value: String) {
        status = value
        stateListener?.invoke(value)
    }
}