# Android system control in TwinAI

TwinAI has a built-in control layer that does not require installing Shizuku for everyday supported actions.

## Built-in controls (no Shizuku app)

The Hub uses Android's public `Settings.System` API to:
- Read and set screen brightness (0–255).
- Read and set screen-off timeout (15 seconds–30 minutes).
- Read basic device manufacturer, model and Android version information.

The user must explicitly grant TwinAI Android's special **Modify system settings** access. Open Hub → **Управление Android без Shizuku** → **Разрешить TwinAI изменять системные настройки**. Android displays its own system permission screen; TwinAI cannot grant this permission silently.

Android/OEM firmware may ignore brightness writes while automatic brightness is active or apply vendor-specific limits. This built-in path does not grant shell/root privileges.

## Accessibility controls

The separately enabled Android AccessibilityService supports screen navigation, taps, text fields, reading accessible screen text, scrolling, quick settings and system dialogs. The user must explicitly enable it in Android Settings.

## Optional Shizuku advanced controls

Shizuku is now optional. It is only needed for additional ADB-shell-level operations not exposed by the public Android APIs used by TwinAI:
- Set all three system animation scales (0–2).
- Force-stop an explicitly named app.
- Other future allowlisted shell operations.

If these advanced actions are not needed, do not install Shizuku. TwinAI's built-in brightness/timeout controls and AccessibilityService continue to work without it.

To use the optional advanced layer:
1. Install Shizuku from https://shizuku.rikka.app/download/.
2. On Android 11+, start it using Developer options → Wireless debugging → Pair device / Start. A rooted device can use the root start method.
3. Open TwinAI → Hub → Advanced controls.
4. Grant TwinAI permission in the Shizuku prompt and connect.

Shizuku started with Wireless debugging normally must be restarted after reboot. ADB permissions vary by Android version and are not equivalent to root. Some protected operations remain blocked. TwinAI never executes arbitrary model-generated shell text.

## Upstream
- Shizuku API and developer guide: https://github.com/RikkaApps/Shizuku-API
- Shizuku application: https://github.com/RikkaApps/Shizuku
