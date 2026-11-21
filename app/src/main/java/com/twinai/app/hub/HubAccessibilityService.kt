package com.twinai.app.hub

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityEvent

/**
 * User-enabled accessibility bridge for explicit voice commands.
 * It does not monitor or transmit screen content; it only acts after a command.
 */
class HubAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    fun perform(command: String): String {
        val normalized = command.trim().lowercase()
        return when {
            normalized in listOf("назад", "вернись назад", "back") -> {
                performGlobalAction(GLOBAL_ACTION_BACK); "Возвращаюсь назад"
            }
            normalized in listOf("домой", "на главный экран", "рабочий стол") -> {
                performGlobalAction(GLOBAL_ACTION_HOME); "Открываю главный экран"
            }
            normalized in listOf("последние приложения", "переключить приложение", "недавние") -> {
                performGlobalAction(GLOBAL_ACTION_RECENTS); "Открываю последние приложения"
            }
            normalized in listOf("уведомления", "открой уведомления") -> {
                performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS); "Открываю уведомления"
            }
            normalized.startsWith("нажми ") -> clickByText(command.substringAfter("нажми ").trim())
            normalized.startsWith("прокрути вниз") -> {
                val root = rootInActiveWindow
                val ok = root?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) == true
                root?.recycle()
                if (ok) "Прокручиваю вниз" else "Не нашла область для прокрутки"
            }
            normalized.startsWith("прокрути вверх") -> {
                val root = rootInActiveWindow
                val ok = root?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) == true
                root?.recycle()
                if (ok) "Прокручиваю вверх" else "Не нашла область для прокрутки"
            }
            else -> "Чел, я пока не умею делать именно это через Android. Дай мне нужное разрешение или выбери поддерживаемую команду — не буду делать вид, что получилось."
        }
    }

    private fun clickByText(label: String): String {
        val root = rootInActiveWindow ?: return "Ой, Android не дал мне прочитать этот экран. Возможно, приложение защищает своё содержимое."
        return try {
            val nodes = root.findAccessibilityNodeInfosByText(label)
            val target = nodes.firstOrNull { it.isClickable } ?: nodes.firstOrNull()
            val clicked = target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
            nodes.forEach { it.recycle() }
            if (clicked) "Нажимаю: $label" else "Хм, не вижу на экране «$label». Может, он называется немного иначе?"
        } finally { root.recycle() }
    }

    companion object {
        @Volatile var instance: HubAccessibilityService? = null
            private set
    }

    override fun onServiceConnected() { instance = this }
    override fun onDestroy() { if (instance === this) instance = null; super.onDestroy() }
}
