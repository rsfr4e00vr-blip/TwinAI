# Voice-triggered screen recording

The `feat/voice-screen-recording` implementation adds a two-stage, owner-confirmed screen recording flow.

1. Say `Твин, включи запись экрана`.
2. TwinAI asks aloud: `Записать экран со звуком микрофона? Скажи «да» или «нет».`
3. Say `да` to arm the recording action, or `нет` to cancel.
4. After `да`, tap `Разрешить запись` in the persistent TwinAI notification. Android then shows its own MediaProjection consent dialog. This tap is required by Android; the app does not bypass or hide the system prompt.
5. If permission is granted, TwinAI records the display and microphone audio into an MP4 file in the shared Movies/TwinAI gallery folder on Android 10+. Android 9 uses the app-specific Movies/TwinAI folder. The recording notification contains an `Остановить` action.
6. On stop, TwinAI releases the projection and microphone recorder and attempts to resume its voice listener.

## Scope and platform limits

- This first implementation records screen video plus microphone/ambient audio. It does **not** yet capture internal playback audio from other apps.
- A fresh Android screen-capture consent is required for every session. The user must tap the notification action and accept Android's system dialog. If microphone permission is missing, TwinAI requests it before opening the screen-capture dialog; denial or cancellation clears the pending request.
- The microphone listener is paused while recording to avoid two audio recorders competing for the microphone.
- The phone must remain powered on. Android/OEM process management and microphone/privacy indicators remain in force.
- A successful compile or CI run cannot prove that MediaProjection and microphone capture work on every device; test on the target Android phone before relying on it.
