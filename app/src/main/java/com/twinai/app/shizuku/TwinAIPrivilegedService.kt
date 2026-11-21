package com.twinai.app.shizuku

import androidx.annotation.Keep
import java.util.Locale

/** Runs a small, validated set of device settings as the Shizuku-approved shell user. */
@Keep
class TwinAIPrivilegedService : ITwinAIPrivilegedService.Stub() {
    override fun destroy() {
        System.exit(0)
    }

    override fun getDeviceInfo(): String = listOf(
        "Manufacturer: ${readProp("ro.product.manufacturer")}",
        "Model: ${readProp("ro.product.model")}",
        "Android: ${readProp("ro.build.version.release")}",
        "SDK: ${readProp("ro.build.version.sdk")}"
    ).joinToString(10.toChar().toString())

    private fun readProp(key: String): String = runCommand("getprop $key")

    override fun getScreenBrightness(): Int =
        runCommand("settings get system screen_brightness").trim().toIntOrNull() ?: -1

    override fun setScreenBrightness(value: Int): String {
        require(value in 0..255) { "Яркость должна быть от 0 до 255" }
        return runCommand("settings put system screen_brightness $value")
    }

    override fun setScreenTimeout(milliseconds: Int): String {
        require(milliseconds in 15_000..1_800_000) { "Таймаут должен быть от 15 секунд до 30 минут" }
        return runCommand("settings put system screen_off_timeout $milliseconds")
    }

    override fun setAnimationScale(scale: Float): String {
        require(scale.isFinite() && scale in 0f..2f) { "Масштаб анимации должен быть от 0 до 2" }
        val value = String.format(Locale.US, "%.2f", scale)
        return runCommand(
            "settings put global window_animation_scale $value && " +
                "settings put global transition_animation_scale $value && " +
                "settings put global animator_duration_scale $value"
        )
    }

    override fun forceStopApp(packageName: String): String {
        require(packageName.matches(Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+"))) {
            "Некорректное имя пакета приложения"
        }
        return runCommand("am force-stop $packageName")
    }

    private fun runCommand(command: String): String {
        val process = ProcessBuilder("sh", "-c", command).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }.trim()
        val exitCode = process.waitFor()
        if (exitCode != 0) error("Shell завершился с кодом $exitCode: ${output.take(800)}")
        return output.ifBlank { "OK" }
    }
}