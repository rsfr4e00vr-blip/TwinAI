## Unreleased — 0.18.0 hardening candidate (not released)

- Corrected foreground-service type selection across Android versions: API 29 screen recording now requests only `mediaProjection`, while the microphone foreground-service type is used only from API 30; Android 9 keeps the legacy overload. Added API-level policy regression tests.
- Hardened agent web fetching with HTTP(S) URL validation, public DNS address checks at the actual OkHttp socket-route resolution, disabled proxy use, manual redirect revalidation, content-type allowlisting and bounded response reads.
- Expanded IPv4/IPv6 filtering, including IPv4-mapped IPv6, documentation and transition ranges. Added connection-time DNS regression tests for changing answers and IPv6 edge cases.
- Bounded sandbox file reads to 1 MB, training imports to 100 KB, and ZIP exports to 1000 files / 100 MB; ZIP output is staged before finalization.
- Added 28 new regression tests across URL/DNS safety, path traversal, symlink escape, oversized reads/archives, ZIP integrity, oversized model responses/tool arguments, tool timeouts and cancellation handling.
- Replaced the Warehouse HTTP server's unbounded cached thread pool with bounded concurrency, header count/size limits and overload rejection.
- Added a broad source audit report and an explicit CI/device release checklist.
- BackupManager now bounds backup/restore to 1,000 ZIP entries, 100 MB total and 10 MB per file by default, rejects traversal and symlinked roots/directories, counts directory entries against limits, stages each restored file and atomically finalizes uniquely named backups.
- Restore now performs a complete read-only preflight pass over the ZIP before replacing live files; late traversal/duplicate/path/size/read failures are rejected before any earlier entry can be applied. Added a regression test proving an existing file remains unchanged when a later ZIP entry is malicious.
- ChatArchive now rejects malformed or oversized history without replacing it with an empty archive; writes use a temporary file and atomic replacement, with 20,000-record / 32 MB storage bounds and bounded search results.
- LocalMemoryStore, SkillLibrary and UserProfile now use bounded fail-closed JSON persistence with atomic writes; KnowledgeBase adds canonical-path/symlink checks, file/count/storage limits, bounded search and rejects oversized text rather than silently truncating it.
- Added regression tests for persistent memory, skills, profile and knowledge-base CRUD, corruption preservation, size/count limits and path escapes.
- Added `.github/workflows/source-package.yml` to build and validate `TwinAI_VIP.zip` as a downloadable Actions artifact when a runner is available.
- Local note memory, SkillLibrary and UserProfile now share fail-closed bounded JSON persistence; corrupted source files are preserved, writes are staged and atomically replaced, and skills/notes/profile facts have explicit capacity limits.
- Added six regression tests for note CRUD/search and corruption preservation, skill capacity/import idempotence, and profile merge/corruption preservation.
- Added four ChatArchive regression tests for CRUD/search, corruption preservation, oversized-file rejection and result-limit clamping.
- Added ten backup/restore regression tests for round-trip, Zip Slip in file/directory entries, ZIP entry-count limits, expanded-size limits, oversized source files, symlinked backup paths and full-archive preflight.
- AgentRunner now limits model responses to 64 KB, tool arguments to 24 KB and tool names to 80 characters; each tool call has a 45-second default cooperative deadline, and coroutine cancellation is represented as CANCELLED rather than an ordinary tool failure; pending approval waits are interruptible and release the approval queue when cancelled.
- No versionCode bump or release claim: latest Actions APK run 46190790211 and emulator run 46190790260 have runner_id=0 and zero steps, so Gradle/Kotlin/CMake and unit/instrumentation tests have not run.

## 0.17.6 — Battery diagnostics reliability and trend intelligence

- Missing/invalid Android battery readings are now represented as unknown, never as 0%.
- Battery history skips unknown percentages and ignores malformed/out-of-range records.
- Battery screen estimates discharge rate and approximate remaining time from the latest uninterrupted discharge window, only when enough valid samples exist.
- Device status and Warehouse diagnostics preserve unknown battery values as JSON null rather than a false 0%.
- Added pure Kotlin regression tests for battery reading and trend edge cases.

## 0.17.5 — device-specific Warehouse / Client setup\n- First-install device detection suggests Redmi 10C as Warehouse and OPPO Reno5 Lite (CPH2205) as Client.\n- Automatic role suggestion runs only when no role has previously been saved; manual owner selection is preserved across restarts and upgrades.\n- Added pure Kotlin unit tests for supported device identifiers and unknown-device fallback.\n- Updated device topology documentation and app versionCode 26 / versionName 0.17.5-device-profiles.\n- Android CI, installation on both named phones, and actual voice/network tests remain release gates.\n\n## 0.17.3 — voice control reliability and Android actions
- Voice owner enrollment is optional for basic use. If a voice profile exists, recognized commands are checked against it; otherwise voice commands remain available and sensitive Agent tools still use approval.
- Expanded spoken-action classification for calling, messaging, alarms, timers, camera, screenshots, connectivity, app settings and common modal requests such as “can you…”.
- Normalizes spoken punctuation before matching command intent, fixing phrases such as “Проверь, что на экране”.
- Added Android intents for dialer, SMS drafts, camera, alarm/timer creation, calendar event creation, contacts, and app/notification/network settings. Sending, calling, and saving are not silently performed.
- Agent JSON correction retries remain capped at two; bounded task limit remains 40 steps.
- Added parser and agent recovery regression tests.
- Added a Warehouse server watchdog that retries an unexpectedly stopped local server every 15 seconds while the owner keeps the foreground service active.
- Android versionCode 24 / versionName 0.17.3-voice-control. Full Android build and physical-device validation remain required.

## 0.17.2 — owner-controlled agent and learned-data sync
- Chat starts in Agent mode by default and remembers the owner's choice.
- Added repeatable Client → Warehouse sync for notes, knowledge documents, skills and profile facts.
- Knowledge sync uses a stable per-install namespace; edits update the same imported document copy.
- Profile imports merge without duplicate entries or needless timestamp updates.
- The agent now allows up to 40 steps per task and retries malformed tool JSON up to twice.
- File writes/exports always require owner approval, including with Autopilot enabled.
- Added an English continuation summary and clarified Android/Bluetooth platform boundaries.
- Android versionCode 23 / versionName 0.17.2-agent-sync. Full Android CI and device verification still pending.

## 0.17.1 — safer app-name matching and capability clarity
- Voice and Autopilot app launch now tolerate small transcription/typing mistakes in installed app names.
- Russian app-name transliteration is supported for Latin-labelled apps.
- Ambiguous fuzzy matches are rejected rather than opening the wrong application.
- Documented existing mobile-data relay support and the Bluetooth tethering (PAN) network option; direct RFCOMM discovery remains unimplemented.
- Warehouse now lists active private IPv4 interface names and addresses to help select Wi-Fi, hotspot or Bluetooth-PAN routes.
- Screen context includes clickable Accessibility roles and available view IDs.
- Clarified that screen understanding currently uses Android Accessibility text, not general screenshot-based vision.
- Android versionCode 22 / versionName 0.17.1-usability.

## 0.16.0 — safe Autopilot and approval controls
- Autopilot preference persists across app restarts.
- With Autopilot enabled, routine actions no longer interrupt the user: reading/searching the screen, basic navigation, opening apps, and sandboxed project file writing/export.
- Screen taps, text entry, external web requests, backup restoration, video generation, and other sensitive actions still require explicit approval.
- Added regression tests for the Autopilot allowlist, sensitive-action prompts, concurrent approvals, and persistent initialization.
- CI unit tests and debug APK build must pass; physical-device behavior still needs validation.

## 0.15.0 — voice and agent integration
- Removed the bundled Irina Piper/VITS speech output and its first-run downloads. Voice replies now use the Russian TTS voice selected in Android system settings.
- Voice requests that are not handled by explicit built-in shortcuts now enter the existing AgentRunner task executor on the Warehouse; paired Client devices submit voice tasks through the remote task API.
- Added notification actions to approve or reject agent tool calls initiated from the voice service.
- Agent instructions now require reading the current screen before multi-step UI actions and verifying the screen after each action. Android build and physical-device verification are still pending.

## 0.14.0 — Cloud relay (deployment and device validation pending)
- Added a Cloudflare Worker + Durable Object relay that forwards HTTPS requests to an outbound WSS connection from the Warehouse phone. No public IP or inbound port forwarding is required.
- Added Android Warehouse tunnel client with reconnect, random per-Warehouse ID/key, local API forwarding, and Client endpoint display/copy UI.
- Added Cloudflare deployment instructions, Worker syntax/bundle CI, and an optional GitHub Actions deploy workflow (requires the owner's Cloudflare API token and account ID secrets).
- Relay code is not a hosted service: the owner must deploy it to a Cloudflare account. Android build, live deployment and two-phone mobile-data tests are release gates.

# Changelog

## 0.13.0 — Stability and native streaming (development)
- Added incremental UTF-8 token callbacks from the embedded llama.cpp JNI generator.
- Replaced dangling Shizuku controller references with supported Android Settings APIs for brightness and screen timeout; user-granted Modify system settings access is still required.
- Explicitly report privileged-only operations (system animation scale and force-stop) as unavailable instead of returning false success.
- Serialize agent approval prompts and isolate each decision to its own pending request to prevent concurrent tasks from sharing or stealing approvals.
- Validate imported GGUF files against the selected model profile's minimum size and header.
- Add JVM regression tests for approval serialization and autopilot behavior; CI runs tests before assembling the APK.
- Android debug APK build and device-level validation remain separate release gates.

## 0.11.1 — Standalone Android app
- Removed Shizuku API/provider, privileged service, AIDL bridge, package query and setup UI.
- Removed the PocketPal companion backend and all companion-app install/detection UI. TwinAI uses its embedded inference engine.
- Use Android's built-in permission screens for microphone, notifications, accessibility and Modify system settings.
- Document platform limits for privileged shell operations; no secondary app is requested.

# Changelog

## 0.11.0 — Voice, pairing and download-state stability
- Preserve owner voice enrollment when microphone permission is requested for the first time.
- Add an offline Vosk command-recognition fallback when Sherpa T-one is unavailable or fails to initialize; process a command spoken together with the wake phrase.
- Accept Russian voice launch forms «открой», «запусти» and «включи», with common app-name aliases including YouTube.
- Clear expired Warehouse bearer tokens after HTTP 401, return re-pair guidance, validate pairing codes and guard remote chat/task calls when not paired.
- Disconnect streaming client connections on every exit path.
- Poll and reflect completed model downloads in the UI; distinguish an installed model file from a model loaded into memory.
- Real-device voice calibration and two-phone network tests remain release gates.

## 0.8.0 — Local model library (development)
- Select Qwen2.5 0.5B Instruct or Qwen2.5-Coder 1.5B GGUF.
- Staged DownloadManager downloads, storage preflight, GGUF header/size validation and rollback-safe replacement.
- Import local GGUF via Android document picker.
- Track active native model path and serialize model switching/inference.
- CI and physical-device checks remain release gates.



## 0.5.0 — Jarvis Native Runtime
- Added llama.cpp JNI inference source (pinned upstream tag b4513, Android arm64-v8a).
- Added first-run Qwen2.5-0.5B-Instruct GGUF downloader on the Warehouse.
- TwinCore prefers the native local model when downloaded; external llama-server remains fallback.
- Added GitHub Actions Android/NDK build workflow and PC Master syntax check.
- Added release checklist and third-party license notices.

## 0.4.3
- Warehouse mDNS discovery, reconnect handling and PC Master CLI.


## 0.7.0 — Offline voice and editable learning (development)
- Added Sherpa-ONNX Android runtime and first-run download/install of Russian Irina Piper/VITS + eSpeak-NG, Vosk Russian grammar-constrained «Твин» wake detector, Sherpa T-one streaming CTC command ASR and ERes2Net speaker embedding model.
- Replaced Android SpeechRecognizer as the primary voice input with local streaming Russian recognition and «Твин» phrase gating.
- Added three-sample owner voice enrollment, encrypted embedding storage with Android Keystore and speaker similarity checks before command execution.
- Added partial CPU wake lock while the microphone foreground service is active; Android/OEM background restrictions still apply.
- Expanded AccessibilityService with explicit text input, screen text reading, long-press, gestures, quick settings, power dialog, split-screen and media volume controls.
- Added editable memory/profile/history/knowledge/skill management and Warehouse API v2 endpoints.
- Full Gradle build and real-device verification are still release gates; do not treat this development branch as device-certified.
## 0.17.4 — local phone execution and voice parser fixes
- Added Warehouse inference API v3 and local Client-side tool execution.
- Improved compound voice routing, Accessibility clicks, and error reporting.
- Prevented delayed relay startup after an explicit Warehouse Stop.
- VersionCode 25 / 0.17.4-voice-execution.


## Full Access owner opt-in
- Added a persistent Full Access switch, disabled by default, to bypass TwinAI's per-action approval prompts after the owner explicitly enables it on the device being controlled.
- Android runtime permissions, protected screens, password fields and privileged system APIs remain enforced.

- Backup restore preflight now also rejects archive-internal file/directory prefix collisions (for example, a file and a child path under the same name) before any live file is replaced; added a regression test for a late conflicting entry.
