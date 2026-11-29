# Current Chat Summary (English)

## User goal

The user wants TwinAI to become a highly capable owner-controlled Android assistant: understand natural-language requests, open and use installed apps, control available phone functions, learn procedures and preferences, retain what it learns, and transfer learned material to the central "Warehouse" phone through available connectivity. The user explicitly requires an English summary when the conversation approaches its context/usage limit.

## Work performed in this update

1. Inspected the uploaded `TwinAI-fixed.zip` project and its Android, agent, memory, client/server, and cloud-relay code.
2. Added idempotent Client → Warehouse transfer for learned notes, knowledge documents, skills, and profile facts/identity. It uses the existing authenticated TwinAI API and never clears unrelated Warehouse data.
3. Added an automatic initial sync attempt after the Client verifies the paired Warehouse connection, plus a manual **Sync learned data to Warehouse** button in the Devices screen.
4. The sync uses a stable per-install Client namespace for knowledge documents. Re-sync updates the same imported document copy; it does not create a new filename each time. Profile facts also merge without duplicate timestamp churn.
5. The sync uses the currently configured connection route: Wi-Fi, hotspot, Bluetooth PAN (the Warehouse's `bnep` IP), VPN, mobile data, or HTTPS Cloudflare relay. Direct Bluetooth RFCOMM discovery/file transfer remains unimplemented; Bluetooth support here is network tethering.
6. Made note and skill imports repeatable without duplicating them. Conflicting Warehouse content is preserved rather than overwritten.
7. Enabled Agent mode by default in Chat and persisted the owner's toggle choice.
8. Raised the agent's per-task ceiling from 24 to 40 steps and added up to two retries when the local model returns malformed tool-call JSON.
9. Tightened Autopilot so local file writes still require owner approval.
10. Updated README and implementation/boundary documentation. Added or updated tests for JSON correction and file-write approvals.

## Important limits and unverified work

- TwinAI cannot be literally unrestricted on Android. It cannot bypass Android permissions, app sandboxing, protected screens, password fields, or privileged system APIs. Accessibility only exposes UI that an app makes available.
- The local model's ability to plan and execute depends on which GGUF model is installed; a small 0.5B model may fail at complicated instructions. The 40-step cap is intentionally finite. Agent mode does not remove Android-level permission boundaries.
- Bluetooth is currently Bluetooth PAN networking, not direct RFCOMM transfer.
- Cloudflare relay must be deployed by the owner. Wi-Fi/mobile/VPN/Bluetooth-PAN routes need live two-device testing.
- This environment has no Gradle wrapper, installed Gradle, or Android SDK/NDK configured. A full Android APK build and physical-device validation were not possible here. Run the Android GitHub Actions workflow and test on the actual phones before release.
- Static checks passed for the Android manifest XML, all GitHub Actions workflow YAML files, the Cloudflare Worker JavaScript syntax, and the PC Master Python syntax. A Kotlin parser scan reported no syntax diagnostics, but full Kotlin compilation remains blocked by missing Android and `org.json` dependencies in this environment.

## Recommended next steps

1. Run the Android CI build and fix any compiler/test failures.
2. Install the same APK on the Warehouse and Client phones; validate pairing, app control permissions, and the 40-step agent flow.
3. Test sync repeatedly with duplicate and conflicting notes/documents/skills to confirm there is no data loss.
4. Test Bluetooth tethering by pairing the phones, enabling Bluetooth PAN on the Warehouse, and connecting the Client to the visible `bnep` IP and port 8765.
5. Deploy the Cloudflare Worker and verify a Client can sync over mobile data using the HTTPS relay.
6. Consider a future dedicated Bluetooth RFCOMM transport and periodic change-based background sync if the owner wants true direct Bluetooth transfer and automatic sync after every local learning event.


## 2026-11-29 — Android TTS voice picker integration
- Added a selectable Russian Android TTS voice list in TwinAI Hub. The owner can preview installed voices, save a choice, change speech rate/pitch, and return to automatic selection.
- Connected the saved voice preferences to the foreground voice controller before each spoken assistant reply; changes apply without restarting the wake-word service. If the saved voice is missing, TwinAI falls back to an available Russian voice from the active Android TTS engine.
- Added JVM selector tests for Russian-language filtering, offline-first ordering, saved voice fallback, and unknown voice identifiers.
- Added `docs/VOICE_SELECTION.md` and README instructions. Bumped Android versionCode to 28 and versionName to `0.18.2-voice-picker`.
- Work was made in a separate branch and merged into the existing `feat/voice-screen-recording` branch through PR #28, preserving the existing PR #27 work. PR #27 remains open against `main`.
- GitHub Actions runs triggered for commit `d5a9ff35e468497258fbee431b48930e4359a610` (APK build, emulator smoke test, and source package) all failed before executing any steps; job step lists are null. This is a runner/infrastructure failure, not a Kotlin compile or test result. No APK or source-package artifact is confirmed.
- Still outstanding: run Android Gradle/JVM tests and assemble APK on an available runner; test TTS playback and installed voice packs on the target Android 13 phone; integrate the separate OpenRing bridge source package into the repository after its actual files are available for inspection; deploy and test real OpenRing calls; run two-device and Warehouse/Client regression tests. Do not claim release readiness until these pass.

- Follow-up CI retry on the updated branch also failed before any step ran: APK run `46266803251`, source package run `46266803237`, emulator run `46266803228`. Each job reports `steps: null` and no job logs, confirming the current blocker is GitHub Actions runner provisioning rather than a reported compiler or test failure. Re-run after a runner becomes available.
