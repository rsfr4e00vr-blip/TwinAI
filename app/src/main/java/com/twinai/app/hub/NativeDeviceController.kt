package com.twinai.app.hub

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Built-in Android controls that work without Shizuku.
 * Android still requires the user to grant the special "Modify system settings" access.
 */
object NativeDeviceController {
    fun canModifySettings(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.System.canWrite(context)

    fun settingsPermissionIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))

    fun deviceInfo(): String = buildString {
        appendLine("Производитель: ${Build.MANUFACTURER}")
        appendLine("Модель: ${Build.MODEL}")
        appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
    }.trim()

    fun brightness(context: Context): Int =
        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)

    fun setBrightness(context: Context, value: Int) {
        require(value in 0..255) { "Яркость должна быть от 0 до 255" }
        check(canModifySettings(context)) { "Разреши TwinAI изменять системные настройки Android" }
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, value)
    }

    fun screenTimeout(context: Context): Int =
        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, 60_000)

    fun setScreenTimeout(context: Context, milliseconds: Int) {
        require(milliseconds in 15_000..1_800_000) { "Таймаут должен быть от 15 секунд до 30 минут" }
        check(canModifySettings(context)) { "Разреши TwinAI изменять системные настройки Android" }
        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, milliseconds)
    }
}
