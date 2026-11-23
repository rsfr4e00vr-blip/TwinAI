package com.twinai.app.hub

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityEvent

/** User-enabled accessibility bridge. Actions run only after explicit user commands. */
class HubAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    fun perform(command: String): String {
        val normalized = command.trim().lowercase()
        return when {
            normalized in listOf("назад", "вернись назад", "back") -> back()
            normalized in listOf("домой", "на главный экран", "рабочий стол") -> home()
            normalized in listOf("последние приложения", "переключить приложение", "недавние") -> recents()
            normalized in listOf("уведомления", "открой уведомления") -> notifications()
            normalized in listOf("заблокируй экран", "выключи экран", "блокировка") -> lockScreen()
            normalized.startsWith("нажми ") -> clickByText(command.substringAfter("нажми ").trim())
            normalized.startsWith("долгое нажатие ") -> longClickByText(command.substringAfter("долгое нажатие ").trim())
            normalized.startsWith("введи ") -> setFocusedText(command.substringAfter("введи "))
            normalized == "прочитай экран" || normalized == "что на экране" -> readScreen()
            normalized.startsWith("найди на экране ") -> findText(command.substringAfter("найди на экране ").trim())
            normalized.startsWith("тап ") -> {
                val values = command.substringAfter("тап ").trim().split(Regex("\\s+"))
                if (values.size < 2) "Назови две координаты: тап x y" else
                    tap(values[0].toFloatOrNull() ?: return "Некорректная координата x",
                        values[1].toFloatOrNull() ?: return "Некорректная координата y")
            }
            normalized.startsWith("свайп ") -> {
                val values = command.substringAfter("свайп ").trim().split(Regex("\\s+"))
                if (values.size < 4) "Назови четыре координаты: свайп x1 y1 x2 y2" else
                    swipe(values[0].toFloatOrNull() ?: return "Некорректная x1",
                        values[1].toFloatOrNull() ?: return "Некорректная y1",
                        values[2].toFloatOrNull() ?: return "Некорректная x2",
                        values[3].toFloatOrNull() ?: return "Некорректная y2",
                        values.getOrNull(4)?.toLongOrNull() ?: 350L)
            }
            normalized == "быстрые настройки" || normalized == "открой быстрые настройки" -> quickSettings()
            normalized == "меню питания" || normalized == "открой меню питания" -> powerDialog()
            normalized == "разделенный экран" || normalized == "режим разделенного экрана" -> splitScreen()
            normalized == "громче" || normalized == "увеличь громкость" -> adjustVolume(AudioManager.ADJUST_RAISE)
            normalized == "тише" || normalized == "уменьши громкость" -> adjustVolume(AudioManager.ADJUST_LOWER)
            normalized == "выключи звук" || normalized == "без звука" -> adjustVolume(AudioManager.ADJUST_MUTE)
            normalized.startsWith("прокрути вниз") -> scroll(true)
            normalized.startsWith("прокрути вверх") -> scroll(false)
            else -> "Android не разрешил или не поддерживает эту команду через обычный Accessibility API."
        }
    }

    fun performAction(action: String, args: Map<String, String>): String? {
        return when (action) {
            "back" -> back()
            "home" -> home()
            "recents" -> recents()
            "notifications" -> notifications()
            "lock_screen" -> lockScreen()
            "click_text" -> clickByText(args["text"] ?: return "Не указан текст для нажатия")
            "long_click_text" -> longClickByText(args["text"] ?: return "Не указан текст для долгого нажатия")
            "set_text" -> setFocusedText(args["text"] ?: return "Не указан текст для ввода")
            "read_screen" -> readScreen()
            "find_text" -> findText(args["text"] ?: return "Не указан текст для поиска")
            "wait_for_text" -> waitForText(
                args["text"] ?: return "Не указан текст для ожидания",
                args["timeout_ms"]?.toLongOrNull() ?: 8000L
            )
            "quick_settings" -> quickSettings()
            "power_dialog" -> powerDialog()
            "split_screen" -> splitScreen()
            "volume_up" -> adjustVolume(AudioManager.ADJUST_RAISE)
            "volume_down" -> adjustVolume(AudioManager.ADJUST_LOWER)
            "volume_mute" -> adjustVolume(AudioManager.ADJUST_MUTE)
            "scroll_down" -> scroll(true)
            "scroll_up" -> scroll(false)
            "tap" -> tap(args["x"]?.toFloatOrNull() ?: return "Нужна координата x",
                args["y"]?.toFloatOrNull() ?: return "Нужна координата y")
            "swipe" -> swipe(
                args["x1"]?.toFloatOrNull() ?: return "Нужна координата x1",
                args["y1"]?.toFloatOrNull() ?: return "Нужна координата y1",
                args["x2"]?.toFloatOrNull() ?: return "Нужна координата x2",
                args["y2"]?.toFloatOrNull() ?: return "Нужна координата y2",
                args["duration_ms"]?.toLongOrNull() ?: 350L)
            else -> null
        }
    }

    private fun global(action: Int, success: String) =
        if (performGlobalAction(action)) success else "Android отклонил системное действие"

    private fun back() = global(GLOBAL_ACTION_BACK, "Возвращаюсь назад")
    private fun home() = global(GLOBAL_ACTION_HOME, "Открываю главный экран")
    private fun recents() = global(GLOBAL_ACTION_RECENTS, "Открываю последние приложения")
    private fun notifications() = global(GLOBAL_ACTION_NOTIFICATIONS, "Открываю уведомления")
    private fun lockScreen() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
        global(GLOBAL_ACTION_LOCK_SCREEN, "Блокирую экран")
    else "Блокировка экрана требует Android 9 или выше"
    private fun quickSettings() = global(GLOBAL_ACTION_QUICK_SETTINGS, "Открываю быстрые настройки")
    private fun powerDialog() = global(GLOBAL_ACTION_POWER_DIALOG, "Открываю меню питания")
    private fun splitScreen() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N)
        global(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN, "Переключаю режим разделённого экрана")
    else "Разделённый экран требует Android 7 и выше"

    private fun adjustVolume(direction: Int): String {
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        return when (direction) {
            AudioManager.ADJUST_RAISE -> "Увеличиваю громкость"
            AudioManager.ADJUST_LOWER -> "Уменьшаю громкость"
            else -> "Выключаю звук мультимедиа"
        }
    }

    private fun setFocusedText(value: String): String {
        val root = rootInActiveWindow ?: return "Не удалось получить активное поле ввода"
        return try {
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return "Сначала выбери поле ввода"
            try {
                if (focused.isPassword) return "Не ввожу текст в защищённое поле пароля"
                val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) }
                val ok = focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                if (ok) "Текст введён" else "Приложение не разрешило ввод текста"
            } finally { if (focused !== root) focused.recycle() }
        } finally { root.recycle() }
    }

    private fun longClickByText(label: String): String {
        val root = rootInActiveWindow ?: return "Не удалось получить активный экран"
        return try {
            val nodes = root.findAccessibilityNodeInfosByText(label)
            var target: AccessibilityNodeInfo? = null
            for (node in nodes) { target = clickableAncestor(node, requireLongClick = true); if (target != null) break }
            val ok = target?.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK) == true
            target?.recycle()
            nodes.forEach { if (it !== root) it.recycle() }
            if (ok) "Долгое нажатие: $label" else "Не удалось выполнить долгое нажатие"
        } finally { root.recycle() }
    }

    /** Labels often belong to child TextViews while the actionable button is a parent. */
    private fun clickableAncestor(source: AccessibilityNodeInfo, requireLongClick: Boolean = false): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = AccessibilityNodeInfo.obtain(source)
        repeat(10) {
            val node = current ?: return null
            if (if (requireLongClick) node.isLongClickable else node.isClickable) return node
            val parent = runCatching { node.parent }.getOrNull()
            node.recycle(); current = parent
        }
        current?.recycle()
        return null
    }

    private fun findText(label: String): String {
        val root = rootInActiveWindow ?: return "Не удалось получить активный экран"
        return try {
            val nodes = root.findAccessibilityNodeInfosByText(label)
            val found = nodes.isNotEmpty()
            nodes.forEach { if (it !== root) it.recycle() }
            if (found) "Нашла на экране: $label" else "Не нашла на экране: $label"
        } finally { root.recycle() }
    }

    /**
     * Wait for a visible UI element instead of racing the app's transition animation.
     * This lets the agent reliably continue after opening pages, dialogs and menus.
     */
    private fun waitForText(label: String, timeoutMs: Long): String {
        val query = label.trim()
        if (query.isBlank()) return "Не указан текст для ожидания"
        val timeout = timeoutMs.coerceIn(500L, 15_000L)
        val deadline = SystemClock.elapsedRealtime() + timeout
        do {
            val root = rootInActiveWindow
            if (root != null) {
                val found = try {
                    val nodes = root.findAccessibilityNodeInfosByText(query)
                    val visible = nodes.any { it.isVisibleToUser }
                    nodes.forEach { if (it !== root) it.recycle() }
                    visible
                } finally {
                    root.recycle()
                }
                if (found) return "На экране появился элемент: $query"
            }
            SystemClock.sleep(250L)
        } while (SystemClock.elapsedRealtime() < deadline)
        return "Не дождалась элемента «$query» за ${timeout / 1000.0} с. Проверь экран и выбери другой путь."
    }

    private fun readScreen(): String {
        val root = rootInActiveWindow ?: return "Приложение не предоставило доступ к содержимому экрана"
        return try {
            val lines = mutableListOf<String>()
            fun walk(node: AccessibilityNodeInfo) {
                if (lines.size >= 55) return
                if (node.isVisibleToUser && !node.isPassword) {
                    val text = (node.text ?: node.contentDescription)?.toString()?.trim().orEmpty()
                    val viewId = runCatching { node.viewIdResourceName?.substringAfterLast('/') }.getOrNull()
                        ?.takeIf { it.isNotBlank() }
                    val role = if (node.isClickable) {
                        node.className?.toString()?.substringAfterLast('.')?.let { "[$it]" } ?: "[clickable]"
                    } else ""
                    val line = listOf(role, text.take(140), viewId?.let { "id:$it" }.orEmpty())
                        .filter { it.isNotBlank() }.joinToString(" ")
                    if (line.isNotBlank() && line !in lines) lines += line
                }
                for (i in 0 until node.childCount) {
                    val child = node.getChild(i) ?: continue
                    walk(child)
                    child.recycle()
                    if (lines.size >= 55) break
                }
            }
            walk(root)
            if (lines.isEmpty()) "На экране нет доступного для чтения текста или элементов" else lines.joinToString("\n").take(4200)
        } finally { root.recycle() }
    }

    private fun scroll(down: Boolean): String {
        val root = rootInActiveWindow
        val ok = root?.performAction(
            if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        ) == true
        root?.recycle()
        return if (ok) (if (down) "Прокручиваю вниз" else "Прокручиваю вверх") else "Не нашла область для прокрутки"
    }

    private fun clickByText(label: String): String {
        val query = label.trim()
        if (query.isBlank()) return "Не указан текст кнопки или элемента"
        val root = rootInActiveWindow ?: return "Android не дал прочитать этот экран. Возможно, приложение защищает содержимое."
        return try {
            val nodes = root.findAccessibilityNodeInfosByText(query)
            var target: AccessibilityNodeInfo? = null
            for (node in nodes) { target = clickableAncestor(node); if (target != null) break }
            val clicked = target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
            target?.recycle()
            nodes.forEach { if (it !== root) it.recycle() }
            if (clicked) "Нажимаю: $query" else "Не вижу доступной для нажатия кнопки «$query»."
        } finally { root.recycle() }
    }

    private fun tap(x: Float, y: Float): String {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 120))
            .build()
        return if (dispatchGesture(gesture, null, null)) "Нажимаю в точке (${x.toInt()}, ${y.toInt()})"
        else "Android не дал выполнить жест"
    }

    private fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long): String {
        val path = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs.coerceIn(100, 1500)))
            .build()
        return if (dispatchGesture(gesture, null, null)) "Выполняю свайп"
        else "Android не дал выполнить жест"
    }

    companion object {
        @Volatile var instance: HubAccessibilityService? = null
            private set
    }

    override fun onServiceConnected() { instance = this }
    override fun onDestroy() { if (instance === this) instance = null; super.onDestroy() }
}