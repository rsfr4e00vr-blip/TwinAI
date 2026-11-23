package com.twinai.app.core.tools

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import com.twinai.app.core.agent.AgentTool
import com.twinai.app.core.agent.ToolResult
import com.twinai.app.hub.AppNameMatcher
import com.twinai.app.hub.HubAccessibilityService
import com.twinai.app.hub.NativeDeviceController
import org.json.JSONObject

private fun jsonArgs(input: String): JSONObject = runCatching { JSONObject(input) }.getOrElse { JSONObject() }


class ListAppsTool(private val context: Context) : AgentTool {
    override val name = "list_apps"
    override val description = """list_apps {} — показать установленные приложения, которые можно открыть на телефоне (только чтение, без подтверждения)"""
    override val requiresApproval = false

    override suspend fun execute(input: String): ToolResult = runCatching {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        val apps = activities
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }
            .take(100)
        if (apps.isEmpty()) ToolResult(false, "Не удалось получить список запускаемых приложений")
        else ToolResult(true, apps.joinToString("\n") { (pkg, label) -> "$label ($pkg)" })
    }.getOrElse { ToolResult(false, "Не удалось получить список приложений: ${it.message}") }
}

class OpenAppTool(private val context: Context) : AgentTool {
    override val name = "open_app"
    override val description = """open_app {"name":"Telegram"} — открыть установленное приложение по названию, допуская небольшую ошибку распознавания; неоднозначные совпадения отклоняются"""
    override val requiresApproval = false
    override suspend fun execute(input: String): ToolResult {
        val label = jsonArgs(input).optString("name").trim()
        if (label.isBlank()) return ToolResult(false, "Не указано название приложения")
        val pm = context.packageManager
        val matches = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL
        )
        val candidates = matches.mapNotNull { info ->
            val appLabel = info.loadLabel(pm)?.toString()?.trim().orEmpty()
            val packageName = info.activityInfo?.packageName.orEmpty()
            if (appLabel.isBlank() || packageName.isBlank()) null
            else AppNameMatcher.Candidate(appLabel, packageName)
        }.distinctBy { it.packageName }
        val match = AppNameMatcher.find(label, candidates)
            ?: return ToolResult(false, "Не найдено однозначное совпадение для «$label». Уточни название приложения.")
        val launch = pm.getLaunchIntentForPackage(match.packageName)
            ?: return ToolResult(false, "Не удалось получить Intent для ${match.label}")
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launch)
        return ToolResult(true, "Открываю ${match.label}")
    }
}

private fun executeNativeDeviceAction(context: Context, action: String, args: JSONObject): ToolResult {
    return runCatching {
        val result = when (action) {
            "system_info" -> NativeDeviceController.deviceInfo()
            "system_brightness_read" -> "Текущая яркость: ${NativeDeviceController.brightness(context)}/255"
            "system_brightness_set" -> {
                val value = args.optInt("value", -1)
                NativeDeviceController.setBrightness(context, value)
                "Яркость установлена: $value/255"
            }
            "system_timeout_set" -> {
                val milliseconds = args.optInt("milliseconds", -1)
                NativeDeviceController.setScreenTimeout(context, milliseconds)
                "Таймаут экрана установлен: ${milliseconds / 1000} секунд"
            }
            "system_animation_scale" -> {
                val scale = args.optDouble("value", -1.0).toFloat()
                NativeDeviceController.setAnimationScale(context, scale)
                "Системная скорость анимации установлена: $scale"
            }
            "system_force_stop_app" -> error("Android запрещает обычным приложениям принудительно останавливать другие приложения. Используй системные настройки или меню последних приложений.")
            else -> error("Неизвестное действие управления устройством: $action")
        }
        ToolResult(true, result)
    }.getOrElse { error ->
        val message = error.message ?: "Команда не выполнена"
        if (message.contains("Разреши TwinAI изменять системные настройки")) {
            ToolResult(false, message, "Открой Android → Настройки → Специальный доступ → Изменение системных настроек → TwinAI и разреши изменение настроек.")
        } else ToolResult(false, message)
    }
}

class DeviceControlTool(private val context: Context) : AgentTool {
    override val name = "device_control"
    override val description = """device_control {"action":"tap","x":540,"y":1200} — Accessibility: back, home, recents, notifications, lock_screen, click_text, long_click_text, set_text, read_screen, find_text, wait_for_text {\"text\":\"...\",\"timeout_ms\":8000}, quick_settings, power_dialog, split_screen, volume_up, volume_down, scroll_up, scroll_down, tap, swipe. Встроенное управление Android: system_info, system_brightness_read, system_brightness_set {"value":120}, system_timeout_set {"milliseconds":60000}. Яркость и таймаут используют публичный Android Settings API; требуется разрешение Modify system settings. Изменение системной анимации и force-stop недоступны обычному приложению."""
    override val requiresApproval = true
    override suspend fun execute(input: String): ToolResult {
        val a = jsonArgs(input)
        val action = a.optString("action")
        if (action.isBlank()) return ToolResult(false, "Не указано действие")
        if (action.startsWith("system_")) return executeNativeDeviceAction(context, action, a)
        val service = HubAccessibilityService.instance
            ?: return ToolResult(false, "Служба специальных возможностей TwinAI не включена",
                "Включи: Настройки → Специальные возможности → TwinAI. Без неё Android запрещает управлять экраном.")
        val args = buildMap {
            a.optString("text").takeIf { it.isNotBlank() }?.let { put("text", it) }
            listOf("x", "y", "x1", "y1", "x2", "y2", "duration_ms", "timeout_ms").forEach { key ->
                if (a.has(key)) put(key, a.optDouble(key).toString())
            }
        }
        val result = service.performAction(action, args)
            ?: return ToolResult(false, "Неизвестное действие «$action»")
        val failed = listOf("не дал", "не разрешил", "не поддерживает", "не удалось", "не нашла", "не вижу", "не дождалась", "не указан", "некоррект", "ошибка", "отклонил", "сначала выбери", "нужна координата", "назови две координаты", "назови четыре координаты").any { result.contains(it, ignoreCase = true) }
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
