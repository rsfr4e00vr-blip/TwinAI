# Voice control and Android action coverage

TwinAI uses a local Russian wake-word recognizer and a local command recognizer. Say “Твин” and then give a request. A short conversational window allows follow-up speech without repeating the wake word.

## Voice owner profile

Owner voice enrollment is optional. Without a stored profile, voice commands remain available and sensitive agent tools still request confirmation through the app's approval gate. If the owner records a profile, recognized commands are additionally checked against it. Speaker similarity is not certified biometric authentication and must not replace Android's lock screen or account security.

## Supported execution paths

- Launch installed applications by their visible app label.
- Use Android Accessibility when the owner enables the service: read available screen text, click visible labels, enter ordinary text, scroll, use Back/Home/Recents, notifications, quick settings, volume and supported gestures.
- Open Android system settings and app settings.
- Open the system dialer with a requested phone number; the user completes the call.
- Open an SMS compose draft; the user reviews and sends it.
- Open camera, contacts, alarm/timer creation and calendar event UI.
- Use the agent to plan multi-step work through registered tools. Sensitive tool actions use the approval gate; failures must be reported rather than described as success.

## Warehouse / Master persistence

The Warehouse foreground service uses a visible ongoing notification, a partial CPU wake lock, Android START_STICKY, and a 15-second local-server watchdog. The watchdog attempts to restart the local server after an unexpected socket stop. The owner can stop it from the notification or app. Android and the phone manufacturer can still terminate or restrict services; no ordinary app can guarantee uninterrupted operation after force-stop, reboot, power loss, or OS policy enforcement.

## Not unrestricted

TwinAI cannot bypass Android permissions, app sandboxing, password fields, secure screens, app-level authentication, or system-only APIs. Some apps expose little or no Accessibility information. Calls, messages, payments, publishing, deletion, and other consequential actions remain subject to explicit confirmation in the relevant UI. A command that Android or an app refuses must stop and report the refusal.

## Natural-language task requests

The voice router sends clear work requests to the multi-step agent instead of treating them as ordinary conversation. For example:

- “Твин, задача: найди в интернете актуальные цены на SSD и сравни варианты”.
- “Твин, спланируй поездку на выходные и составь список дел”.
- “Твин, найди в интернете официальные требования и сравни источники”.
- “Твин, включи Wi‑Fi / Bluetooth / фонарик” — если переключатель доступен в быстрых настройках Android и Accessibility включён.
- “Твин, проанализируй документ и сохрани краткий вывод в заметку”.
- “Твин, открой Telegram и найди последнее сообщение от …”.
- “Твин, хочу, чтобы ты проверила свободное место и сообщила результат”.

For system toggles without a public Android API, the agent opens Quick Settings, reads the visible tiles, taps the matching label and reads the screen again to verify the new state. This depends on the device's UI, unlocked state and enabled Accessibility service; not every Android build exposes every tile.

For web research, the agent opens a search page in the phone's browser, reads the visible results through the enabled Accessibility service, and can fetch a known URL directly. Browser search depends on network access and the page exposing readable content; it is not a dedicated search API or a guarantee that every site can be parsed.

The agent plans steps, calls only registered tools, and returns a result. A request that needs a missing tool or Android permission must stop and explain what is missing; it must not claim the action succeeded. Sending messages, deleting data, purchases, publishing, and other consequential actions must remain confirmation-gated.

You can also teach a reusable workflow by voice: “Твин, обучи: подготовка отчёта | открой документы, собери цифры, сравни с прошлым месяцем и сохрани итог | работа, отчёты”. The skill is stored locally and can be retrieved as context for later relevant agent tasks. This teaches a workflow description; it does not retrain model weights or grant new Android permissions.

## Setup

1. Grant microphone permission and start the voice foreground service.
2. Enable TwinAI under Android Settings → Accessibility if screen interaction is wanted.
3. Grant Modify system settings only if brightness/screen-timeout controls are wanted.
4. Optional: enroll the owner's voice for an additional voice-match check.
5. Keep the phone powered on and allow the foreground service to run. Android/OEM battery policies may still stop it.

## Validation still required

Unit/parser tests do not prove that the device's microphone, wake word, speaker model, TTS, Accessibility service, or individual third-party apps work reliably. Test on the target phone and Android version before relying on voice automation.
