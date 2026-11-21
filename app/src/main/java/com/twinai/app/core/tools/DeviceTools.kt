package com.twinai.app.core.tools

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import com.twinai.app.core.agent.AgentTool
import com.twinai.app.core.agent.ToolResult
import com.twinai.app.hub.HubAccessibilityService
import com.twinai.app.hub.NativeDeviceController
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

private fun executeNativeAction(context: Context, action: String, args: JSONObject): ToolResult {
    return runCatching {
        val result = when (action) {
            "system_info" -> NativeDeviceController.deviceInfo()
            "system_brightness_read" -> "Текущая яркость: ${NativeDeviceController.brightness(context)}/255"
            "system_brightness_set" -> {
                NativeDeviceController.setBrightness(context, args.optInt("value", -1))
                "Яркость изменена."
            }
            "system_timeout_set" -> {
                NativeDeviceController.setScreenTimeout(context, args.optInt("milliseconds", -1))
                "Таймер экрана изменён."
            }
            "system_animation_scale", "system_force_stop_app" ->
                return ToolResult(false, "Эта защищённая операция недоступна обычному приложению Android. Дополнительные приложения не требуются и не будут запрашиваться.")
            else -> return ToolResult(false, "Неизвестное действие системного управления: $action")
        }
        ToolResult(true, result)
    }.getOrElse { ToolResult(false, it.message ?: "Системная команда не выполнена") }
}

class DeviceControlTool(private val context: Context) : AgentTool {
    override val name = "device_control"
    override val description = """device_control {"action":"tap","x":540,"y":1200} — Accessibility: back, home, recents, notifications, lock_screen, click_text, long_click_text, set_text, read_screen, find_text, quick_settings, power_dialog, split_screen, volume_up, volume_down, scroll_up, scroll_down, tap, swipe. Системные настройки Android: system_info, system_brightness_read, system_brightness_set {"value":120}, system_timeout_set {"milliseconds":60000}. Защищённые shell-операции недоступны обычному приложению."""
    override val requiresApproval = true
    override suspend fun execute(input: String): ToolResult {
        val a = jsonArgs(input)
        val action = a.optString("action")
        if (action.isBlank()) return ToolResult(false, "Не указано действие")
        if (action.startsWith("system_")) return executeNativeAction(context, action, a)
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