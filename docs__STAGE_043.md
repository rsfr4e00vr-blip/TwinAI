# TwinAI 0.4.3 — Warehouse discovery and connection resilience

## Added in this increment

- Fixed malformed Kotlin source in `MasterServiceContract.kt` and imports in `TwinUi.kt` that prevented compilation.
- Warehouse advertises `_twinai._tcp` using Android Network Service Discovery (mDNS/NSD) after its TCP listener binds.
- Client can search for a Warehouse on the same local Wi-Fi network and fill in its IP address and port automatically.
- Client retries idempotent GET requests once after a short transient network failure. POST chat/task calls are deliberately not retried to avoid duplicate execution.
- The foreground Warehouse service remains `START_STICKY`, displays an ongoing notification, and can be stopped explicitly from the app.

## Important limitations

- Automatic discovery is local-network discovery, not Bluetooth discovery and not internet discovery.
- The network API is still plain HTTP. Do not expose port 8765 to the public internet or use it on untrusted Wi-Fi. TLS/pairing hardening is still required before production use.
- A foreground service improves continuity but Android and device vendors may still stop processes. It cannot run when the phone is powered off.
- Wake-word listening with the screen off is not implemented. Android microphone foreground-service restrictions and battery use require a dedicated opt-in design and real-device testing.
- The app currently uses Android's system speech recognizer and TTS; voice availability and gender labels depend on installed speech engines.
- No APK build is claimed: this environment does not contain Gradle/Android SDK tooling. Source and archive integrity checks are performed only.
