# TwinAI Jarvis Edition — implementation notes

## Product model
- **Warehouse** is the authoritative phone and the only persistent store for conversations, skills, knowledge, projects and model files.
- **Master/Client devices** are remote control surfaces. They keep only connection endpoint, pairing token and transient UI state.
- Current Android project still uses the app-private storage of the Warehouse phone. It does not yet provide a standalone PC Warehouse daemon.

## Added in this increment
- Durable conversation archive at `files/twinai/warehouse/conversations.json`.
- User skill library at `files/twinai/warehouse/skills.json`.
- Chat and agent context can retrieve relevant past messages and taught skills.
- Chat UI restores recent archived messages from the Warehouse.
- Client API exposes history retrieval and skill teaching; data is written on Warehouse.
- Russian TTS prefers a voice whose installed voice name identifies as female, when the device exposes one; otherwise Android's default Russian voice is used.

## Voice and background limits
- The current microphone action is push-to-talk via Android speech recognition. Always-on wake-word listening is not implemented.
- Screen-off operation requires a user-started foreground service, microphone permission and a persistent notification. Android/OEM battery policies may still stop background work.
- A powered-off phone cannot listen or execute commands. No app can provide voice control while the device is fully shut down.
- The Master server is a foreground service with `START_STICKY`; it is not guaranteed to survive force-stop, reboot, vendor task killers or revoked permissions.
- User can stop the service explicitly in the Devices screen.

## Connectivity
- Current pairing/server is a small HTTP service over local Wi-Fi. It is not encrypted (TLS not implemented).
- Bluetooth discovery, nearby-device name discovery, Wi-Fi Direct and automatic reconnect are not implemented in this increment.
- Do not expose the current HTTP server to the public internet. Use a trusted LAN only.

## Battery
- Current app reads battery/thermal/RAM/storage telemetry and provides advice. It cannot safely force Android to kill arbitrary apps, overclock/underclock hardware, or bypass OS power management. Android controls those privileged operations.
- Future optimizer should be advisory and permission-based: identify drains, suggest user-approved settings, and never silently disable essential system functions.

## DeepSeek Harness source archive assessment
The supplied `deepseek-harness-master.zip` is the DeepSeek Harness developer-preview agent runtime, licensed MIT at repository level. Its README requires Node.js >=24.9 and pnpm, and describes a web/desktop host with a plugin-oriented architecture. It is not an Android/Kotlin library, not a language model, and does not contain model weights. It is therefore not copied into the Android APK. It may be evaluated later as an optional PC-side agent host, subject to its developer-preview compatibility changes, safety notice and third-party notices. TwinAI's current Android AgentRunner remains the mobile agent runtime.

## Remaining work
- Native llama.cpp Android NDK/JNI integration and model lifecycle.
- TLS, device discovery and robust pairing/revocation.
- Session grouping, search UI, export/import and retention controls.
- Wake-word / screen-off voice mode with foreground-service UX and battery tests.
- Dedicated PC Master client and/or Warehouse host.
- Device-specific tests, full Android build and APK verification.
