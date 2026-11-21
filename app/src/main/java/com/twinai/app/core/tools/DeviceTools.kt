package com.twinai.app.core.tools

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import com.twinai.app.core.agent.AgentTool
import com.twinai.app.core.agent.ToolResult
import com.twinai.app.hub.HubAccessibilityService
import com.twinai.app.shizuku.ShizukuDeviceController
import org.json.JSONObject

private fun jsonArgs(input: String): JSONObject = runCatching { JSONObject(input) }.getOrElse { JSONObject() }

class OpenAppTool(private val context: Context) : AgentTool {
    override val name = "open_app"
    override val description = """open_app {"name":"Telegram"} — открыть установленное приложение по названию (нужно подтверждение)"""
    override val requiresApproval = true
    override suspend fun execute(input: String): ToolResult {
        val label = jsonArgs(input).optString("name").trim()
        if (label.isBlank()) return ToolResult(false, "Не указано название приложения")
        val pm = context.packageManager
        val matches = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL
        )
        val target = matches.firstOrNull { it.loadLabel(pm).toString().equals(label, ignoreCase = true) }
            ?: matches.firstOrNull { it.loadLabel(pm).toString().contains(label, ignoreCase = true) }
            ?: return ToolResult(false, "Приложение «$label» не найдено")
        val launch = pm.getLaunchIntentForPackage(target.activityInfo.packageName)
            ?: return ToolResult(false, "Не удалось получить Intent")
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launch)
        return ToolResult(true, "Открываю ${target.loadLabel(pm)}")
    }
}

    private fun executeShizukuAction(action: String, args: JSONObject): ToolResult = runCatching {
        val result = when (action) {
            "system_info" -> ShizukuDeviceController.getDeviceInfo()
            "system_brightness_read" -> {
                val value = ShizukuDeviceController.getScreenBrightness()
                if (value < 0) "Не удалось прочитать яркость" else "Текущая яркость: $value/255"
            }
            "system_brightness_set" -> ShizukuDeviceController.setScreenBrightness(args.optInt("value", -1))
            "system_timeout_set" -> ShizukuDeviceController.setScreenTimeout(args.optInt("milliseconds", -1))
            "system_animation_scale" -> ShizukuDeviceController.setAnimationScale(args.optDouble("scale", -1.0).toFloat())
            "system_force_stop_app" -> ShizukuDeviceController.forceStopApp(args.optString("package"))
            else -> return ToolResult(false, "Неизвестное действие расширенного управления: $action")
        }
        ToolResult(true, result)
    }.getOrElse { ToolResult(false, it.message ?: "Shizuku-команда не выполнена") }

class DeviceControlTool(private val context: Context) : AgentTool {
    override val name = "device_control"
    override val description = """device_control {"action":"tap","x":540,"y":1200} — Accessibility: back, home, recents, notifications, lock_screen, click_text, long_click_text, set_text, read_screen, find_text, quick_settings, power_dialog, split_screen, volume_up, volume_down, scroll_up, scroll_down, tap, swipe. Расширенное Shizuku: system_info, system_brightness_read, system_brightness_set {"value":120}, system_timeout_set {"milliseconds":60000}, system_animation_scale {"scale":0.5}, system_force_stop_app {"package":"com.example.app"}. Все изменения требуют подтверждения пользователя."""
    override val requiresApproval = true
    override suspend fun execute(input: String): ToolResult {
        val a = jsonArgs(input)
        val action = a.optString("action")
        if (action.isBlank()) return ToolResult(false, "Не указано действие")
        if (action.startsWith("system_")) return executeShizukuAction(action, a)
        val service = HubAccessibilityService.instance
            ?: return ToolResult(false, "Служба специальных возможностей TwinAI не включена",
                "Включи: Настройки → Специальные возможности → TwinAI. Без неё Android запрещает управлять экраном.")
        val args = buildMap {
            a.optString("text").takeIf { it.isNotBlank() }?.let { put("text", it) }
            listOf("x", "y", "x1", "y1", "x2", "y2", "duration_ms").forEach { key ->
                if (a.has(key)) put(key, a.optDouble(key).toString())
            }
        }
        val result = service.performAction(action, args)
            ?: return ToolResult(false, "Неизвестное действие «$action»")
        val failed = result.contains("не дал", true) || result.startsWith("Не ") || result.startsWith("Android отклонил")
        return ToolResult(!failed, result)
    }
}

class SystemActionTool(private val context: Context) : AgentTool {
    override val name = "system_action"
    override val description = """system_action {"action":"wifi_settings|settings|open_url","url":"..."} — открыть системный экран или ссылку (нужно подтверждение)"""
    override val requiresApproval = true
    override suspend fun execute(input: String): ToolResult {
        val a = jsonArgs(input)
        val intent: Intent = when (a.optString("action")) {
            "wifi_settings" -> Intent(Settings.ACTION_WIFI_SETTINGS)
            "bluetooth_settings" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            "display_settings" -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
            "sound_settings" -> Intent(Settings.ACTION_SOUND_SETTINGS)
            "accessibility_settings" -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            "settings" -> Intent(Settings.ACTION_SETTINGS)
            "open_url" -> {
                val url = a.optString("url")
                if (!url.startsWith("http://") && !url.startsWith("https://")) return ToolResult(false, "Нужен http(s) адрес")
                Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))
            }
            else -> return ToolResult(false, "Неизвестное действие. Доступны: wifi_settings, bluetooth_settings, display_settings, sound_settings, accessibility_settings, settings, open_url")
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(intent)
            ToolResult(true, "Открываю ${a.optString("action")}")
        }.getOrElse { ToolResult(false, "Не удалось открыть: ${it.message}") }
    }
}