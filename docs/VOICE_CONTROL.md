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

## Setup

1. Grant microphone permission and start the voice foreground service.
2. Enable TwinAI under Android Settings → Accessibility if screen interaction is wanted.
3. Grant Modify system settings only if brightness/screen-timeout controls are wanted.
4. Optional: enroll the owner's voice for an additional voice-match check.
5. Keep the phone powered on and allow the foreground service to run. Android/OEM battery policies may still stop it.

## Validation still required

Unit/parser tests do not prove that the device's microphone, wake word, speaker model, TTS, Accessibility service, or individual third-party apps work reliably. Test on the target phone and Android version before relying on voice automation.
