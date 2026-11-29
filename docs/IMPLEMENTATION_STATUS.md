## 0.18.0 hardening candidate — source update, release not verified
- Backup restore now fully preflights the archive before writing: every entry path, duplicate, symlink ancestor, filesystem type conflict and expanded-size limit is checked in a read-only pass. Directory entries are drained and must contain no payload, preventing hidden bytes from bypassing expanded-size accounting. This prevents a malformed late ZIP entry from leaving earlier files already restored; a regression test covers preservation of an existing file.
- Added public-web URL checks for the agent fetch tool and a custom OkHttp DNS resolver that validates the exact address list used for the direct socket route; system proxies and automatic redirects are disabled, and each redirect is revalidated.
- Expanded IPv4/IPv6 filtering, including IPv4-mapped IPv6 and documentation/transition ranges; response MIME allowlisting, bounded reads and connection cleanup remain enabled.
- Bounded file reads (1 MB), training imports (100 KB), ZIP export (1000 files / 100 MB) and Warehouse HTTP server client concurrency. The Warehouse authenticates ordinary requests before reading request bodies and rejects duplicate/malformed headers, invalid Content-Length and unsupported Transfer-Encoding.
- BackupManager backup/restore now enforces 1,000-entry / 100 MB total / 10 MB per-entry limits, canonical-path and symlink checks, duplicate-entry rejection, and per-file staged replacement; thirteen JVM regression tests cover the backup pipeline, including preflight rejection before any live file is changed.
- AgentRunner now rejects oversized model responses (64 KB), oversized tool arguments (24 KB) and excessively long tool names; tool execution has a 45-second default cooperative deadline, and coroutine cancellation is represented as CANCELLED; pending approval waits are interruptible, so cancelling a task also releases the serialized approval slot.
- Added 28 new regression tests across URL/DNS, file/ZIP limits, model-response/argument bounds, tool timeouts and cancellation.
- Added comprehensive QA audit and explicit CI/device release gates in `docs/QA_AUDIT_0.18.0.md`.
- Latest PR #27 Actions runs on the current source: APK build run 46191734268 and emulator smoke run 46191734210. Both jobs report runner_id=0, empty runner_name and zero steps; no build or test command ran. Both have runner_id=0, empty runner_name and zero steps. No Gradle/Kotlin/CMake task or JVM/instrumentation test execution is confirmed. APK build and tests remain unverified; no versionCode bump or release claim.
- Remaining risks: local Master/Client HTTP is unencrypted; Full Access bypasses the app's own approval gate when explicitly enabled; Android platform restrictions and real-device validation remain.

## 0.17.2 agent and sync update
- Bumped app version to 0.17.2-agent-sync / versionCode 23.

## 0.17.1 usability update
- Added conservative fuzzy matching for voice and Autopilot app launch. It normalizes punctuation/case, supports Russian-to-Latin app-name transliteration, tolerates small edit distances, and refuses ambiguous matches.
- Bumped app version to 0.17.1-usability / versionCode 22.
- Mobile-data access is supported through the existing user-deployed HTTPS/WSS Cloudflare relay; the Worker is not provisioned automatically. Direct Bluetooth transport/discovery is not implemented.
- Screen analysis currently reads visible text/content descriptions from Android Accessibility and sends that text to the language model. It is not screenshot-based visual understanding.
- Local pure-Kotlin matcher checks passed. Full Android/NDK build and physical-device validation remain required.

## 0.13.0 stability work
- Native llama.cpp JNI generation now invokes the Kotlin chat callback with completed UTF-8 chunks while generation is in progress; the final response is returned as before. JNI/NDK compilation and device timing still require CI and physical-device verification.
- Removed source references to a missing ShizukuDeviceController. Voice and agent brightness/screen-timeout commands now use NativeDeviceController and Android's public Settings API after user-granted Modify system settings access.
- System animation-scale changes and force-stopping arbitrary apps are explicitly reported as unavailable without privileged access; TwinAI does not claim these operations succeeded.
- Bumped app version to 0.13.0-stability / versionCode 17.
- ApprovalGate now serializes concurrent risky tool requests and stores each decision in a request-local state object, preventing one approval from accidentally authorizing another task.
- Imported GGUF validation now uses the selected model profile's minimum size instead of a generic 50 MB threshold.
- Added JVM tests for approval serialization and autopilot behavior; the Android workflow now runs `:app:testDebugUnitTest` before `:app:assembleDebug`.
- Updated the dashboard's visible version label to 0.13.0.

## 0.12.0 usability update
- Added an in-app opt-in immersive fullscreen toggle in the main dashboard. The preference is persisted, it hides Android system bars and can be reversed from the app; transient bars remain available via system edge swipe. The selected dashboard tab is restored after Activity recreation.
- Updated app version to 0.12.0 / versionCode 16.
- Warehouse and Client are roles in the same TwinAI APK; no separate companion app, Shizuku, ADB or PocketPal is required. Android still requires the user to grant runtime permissions and manually enable Accessibility where used.
- Validation pending: GitHub Actions Android/NDK build and physical-device checks for fullscreen enter/exit, rotation, status/navigation bar restoration, local model download/load, voice permissions, Warehouse service, pairing and Client chat.

## 0.11.1 standalone architecture
- No Shizuku API/provider/AIDL/service or Shizuku package visibility query remains.
- No PocketPal app backend or install/detection UI remains. Local inference uses TwinAI's embedded engine.
- Microphone, notification, accessibility and Modify system settings permissions are granted directly to TwinAI through Android.
- AccessibilityService must still be explicitly enabled in Android Accessibility settings; Android does not let apps silently enable it.
- Ordinary Android app sandbox restrictions remain: force-stopping arbitrary apps and changing protected global settings are unavailable without privileged system/root access.

## Validation status
- Android CI and real-device checks are required before release.
- Verify fresh install, app permissions, accessibility activation, brightness/timeout controls, embedded model download/load and Warehouse pairing between two phones.

# TwinAI implementation status (0.8.0 development)

## 0.11.0 stability update
- Voice enrollment permission flow now resumes enrollment after Android grants microphone access.
- Sherpa T-one remains the preferred command recognizer. If it is absent or fails to initialize, an unrestricted Vosk recognizer now handles spoken commands offline; this fallback is not guaranteed to match T-one accuracy.
- Voice launch intents accept Russian forms «открой», «запусти» and «включи», plus common aliases for YouTube, Telegram, Chrome, WhatsApp, Instagram and TikTok.
- Warehouse Client clears a bearer token after HTTP 401 and explains that the device must be paired again. Status checks are disabled until a token exists; streamed chat always disconnects its HTTP connection.
- Model download state is polled and reflected after Android DownloadManager finishes. A downloaded GGUF file is distinguished from a model loaded into memory.
- VersionCode 14 / versionName 0.11.0-stability.

## Validation status
- GitHub Actions Android build must pass for this branch before merging.
- Physical Android checks are still required for microphone permission/enrollment, speaker verification thresholds, Vosk fallback accuracy, T-one recognition, Android system TTS, background service survival, actual app launching, model download/load, and pairing/chat between two phones.
- A successful APK build does not prove voice recognition, speaker matching, Wi-Fi discovery or network pairing work on the user's device.
- Twin Connect still uses plain HTTP on the local network. Use trusted Wi-Fi only; TLS is not implemented.

This status distinguishes source implementation from a verified Android runtime.

| Area | Status |
|---|---|
| Android Compose UI / dashboard | Existing source retained; Android build pending CI |
| Warehouse chat archive, notes, knowledge and skills | Implemented in Android host storage/API source |
| Agent and file tools | Existing implementation retained; real-device workflow tests pending |
| Local model engine | JNI integration source added against llama.cpp tag `b4513`; native build/runtime not yet verified |
| Model library | Qwen2.5 0.5B + Qwen2.5-Coder 1.5B selector, staged downloads, GGUF checks, local import; physical-device test pending |
| External llama-server backend | Existing HTTP-compatible fallback retained |
| Warehouse foreground service | Existing sticky foreground service retained; OEM/background survival requires device testing |
| Same-Wi-Fi discovery | Android NSD/mDNS source present; real-device verification pending |
| Bluetooth discovery | Not implemented |
| Android Client | Pairing, chat, tasks, history, projects and skills API present; live device test pending |
| PC Master | Python CLI source present; syntax check passes; live Warehouse integration test pending |
| Session persistence | Pair token stored; GET retries once; POST not retried to avoid duplicate task execution |
| Voice | Vosk Russian grammar-constrained «Твин» wake detector + Sherpa T-one streaming CTC command ASR + ERes2Net owner-speaker verification; Android system TTS uses the voice selected in system settings. Full Android build/device calibration pending |
| Wake word / always-listening | Vosk Russian model uses a constrained grammar containing «твин»/«твинь» for local wake spotting; Sherpa T-one performs command transcription. If T-one is unavailable, voice commands fail closed rather than falling back to incomplete Vosk grammar recognition. This is grammar-KWS, not a tiny standalone neural KWS model; device tests pending |
| Battery optimization | Diagnostics and recommendations only; no privileged OS tuning |
| Network security | Pairing code + token; API still plain HTTP, LAN testing only; do not expose to internet |
| APK / native build | Not verified in this authoring environment; GitHub Actions workflow added to produce debug APK |

## Local checks performed
- `NativeLlama.kt` compiled with Kotlin compiler against its TextModel contract stubs; JNI method descriptors checked with `javap`.
- JNI C++ wrapper passed `g++ -fsyntax-only` against the llama.cpp b4513 public API signatures.
- CMake project configuration passed a smoke test using a stub llama target.
- PC Master passed `python -m py_compile`.
- AndroidManifest.xml parsed successfully; GitHub workflow YAML parsed successfully.
- These checks do not replace a full Android SDK/NDK build or real-device inference test.

## 0.5.0 changes
- Added JNI wrapper for llama.cpp using upstream tag `b4513`.
- Added Android CMake/NDK configuration for `arm64-v8a`.
- Added first-run Qwen2.5-0.5B-Instruct Q4_K_M model download to app-private Warehouse storage.
- TwinCore selects the in-process native model when the GGUF file is present; otherwise it retains the configured llama-server backend.
- Added GitHub Actions Android/native build and PC Python syntax workflow.

## Release gate
Do not label this a tested release until GitHub Actions completes successfully and a real arm64 Android phone completes: model download, model load, two-turn chat, app restart, Warehouse pairing, remote Client chat, remote task, and history restore. TLS is required before exposing the network API outside a trusted LAN.


## 0.7.0 offline voice and memory implementation
- Historical 0.7.0 implementation used Piper/VITS Irina TTS. The current voice pipeline no longer bundles, downloads or invokes that voice; speech output uses Android system TTS.
- Russian speech input and activation phrase: local Vosk small Russian model with a grammar limited to «твин»/«твинь» while waiting, plus a separate 138 MB T-one CTC streaming model for command transcription. T-one expects 8 kHz; 16 kHz microphone audio is downsampled locally. If T-one cannot be downloaded or loaded, the wake detector reports the failure and does not execute commands.
- Owner voice: ERes2Net embeddings from three enrollment samples; stored embedding is encrypted using AES-GCM with an Android Keystore key. A cosine-similarity threshold is currently a starting value and requires device calibration.
- Screen-off: microphone foreground service and partial CPU wake lock are implemented. Android 14/15 foreground-service policy, permissions, battery settings and OEM process management still apply.
- Anti-spoof: no certified liveness or replay-attack detection. A convincing replay may still pass speaker similarity checks; do not use this as a security authenticator.
- Learning: the assistant stores notes, profile facts, documents and user-taught procedures, then retrieves relevant content into the prompt. This is not model-weight fine-tuning or guaranteed learning of arbitrary new capabilities.
- Android control: AccessibilityService plus Android public Settings APIs for brightness and screen timeout. No Shizuku or companion application is required. Broader privileged firmware control still requires root/Sui or a signed system build.
- Release gate: full Gradle build, APK install, model downloads, Russian recognition accuracy, speaker false-accept/false-reject calibration, audio playback, screen-off battery behaviour, and remote Warehouse/Client memory API tests on a physical Android device.


## 0.8.0 model library
- Selected model ID is stored in Warehouse preferences; the existing 0.5B model remains the default and keeps its original filename.
- Coder 1.5B is a separate file; it does not overwrite the 0.5B profile.
- DownloadManager writes to a staging file. Promotion occurs only after successful Android status plus minimum-size and GGUF magic checks.
- Import uses a temporary file and rollback-safe replacement. GGUF header validation does not guarantee architecture/template compatibility; llama.cpp must successfully load and answer.
- Native runtime serializes model switching and inference; only one model is resident.
- Not verified in this environment: CI for this update, actual Coder model download/inference, device RAM/thermal behaviour, and screen-off tests.




## 2026-11-23 — TwinAI 0.17.2 agent and learned-data sync

- Chat opens in Agent mode by default and remembers the owner-selected mode.
- Imported knowledge documents use a stable per-install Client namespace: repeated sync updates the same Warehouse copy and does not rename/duplicate it on subsequent runs. Profile facts use merge semantics and do not refresh duplicate timestamps.
- Added idempotent Client → Warehouse merge for saved notes, knowledge documents, skills, and profile facts/identity. Existing Warehouse content is not cleared by sync.
- Client attempts one automatic initial sync after it verifies the paired Warehouse connection; a manual sync control remains available in Devices.
- The same API path is used over Wi-Fi/hotspot, Bluetooth PAN (`bnep` IP), VPN, mobile data, or the HTTPS Cloudflare relay. Direct Bluetooth RFCOMM discovery/transport is still not implemented.
- Increased the per-task agent step ceiling from 24 to 40 and added up to two JSON-format correction attempts. The ceiling remains finite to prevent runaway tasks.
- Autopilot no longer skips owner approval for file writes. Android permissions and protected OS operations remain enforced by the platform.
- Android build and physical two-phone testing are not confirmed in this environment; run the GitHub Actions Android workflow and validate on the actual device before treating the release as production-ready.


## 0.17.3 voice control update (2026-11-23)
- Voice owner enrollment is optional. If a profile exists, it is checked; without one, voice commands remain available while sensitive Agent tools still require owner approval.
- Voice intent parsing routes a wider set of spoken actions to AgentRunner and normalizes punctuation.
- SystemActionTool opens Android dialer, SMS draft, camera, alarm/timer, calendar, contacts, and settings screens. These are Android UI hand-offs, not silent call/message/payment execution.
- Warehouse foreground service checks the local HTTP server every 15 seconds and attempts restart after unexpected socket closure. Explicit owner Stop disables the watchdog; Android/OEM policies can still stop services.
- Parser tests and agent JSON recovery tests added. Full Android CI and target-device microphone, voice, Accessibility, and two-phone tests remain release gates.
- Android versionCode 24 / versionName 0.17.3-voice-control.


## Voice-triggered screen recording — draft implementation
- Added a two-stage voice flow: a screen-recording command asks for spoken yes/no confirmation; `да` arms a notification action.
- The notification action opens Android's MediaProjection system consent UI. Recording is not started invisibly from the background.
- Added a foreground MediaProjection + microphone service that writes MP4 video to the shared Movies/TwinAI gallery folder on Android 10+ (app-specific Movies folder on Android 9) and provides a stop action.
- Foreground-service type selection now follows Android API availability: API 29 uses `mediaProjection` only, API 30+ uses `mediaProjection|microphone` for screen recording, and the voice service requests the microphone type only from API 30. Two JVM policy tests cover API 28–30.
- The wake-word listener is paused before the recording service opens the microphone and is asked to resume after recording stops.
- The first implementation captures microphone/ambient audio only; internal playback audio from other apps is not yet captured.
- Unit/parser test added. The activity now requests microphone permission before opening the system screen-capture prompt and clears stale consent when permission is denied. The recorder uses the MediaProjection foreground-service type on Android 10+ and adds the microphone type only on Android 11+, validates that MediaRecorder actually stopped, and publishes completed files to the shared gallery on Android 10+. GitHub Actions build and emulator attempts for PR #27 report failure but expose no job steps or downloadable logs, so the cause is still unknown. Physical OPPO/Android device testing is required. Internal audio playback from other apps is not captured in this first version. Do not treat this feature as verified until CI and device checks pass.


## Chat archive integrity hardening (unreleased)
- `ChatArchive` no longer converts malformed JSON to an empty array; corrupt and oversized files fail closed and remain untouched.
- Archive writes use a unique staging file and atomic replacement, with a compatibility fallback when atomic moves are unavailable.
- Added explicit bounds: 20,000 records, 100,000 characters per message, 32 MB serialized archive, 1,000 recent results and 100 search results.
- Four JVM regression tests added. Execution remains pending until a GitHub Actions runner is assigned.

## Local JSON memory hardening (unreleased)
- Added `BoundedJsonFile` for size/format-checked reads and staged atomic writes.
- `LocalMemoryStore` is capped at 500 notes / 8 MB; `SkillLibrary` at 300 skills / 16 MB; `UserProfile` at 150 facts / 1 MB. Per-entry text limits are enforced.
- Corrupt JSON is no longer silently replaced by empty data. Six regression tests cover CRUD/import/merge, limits and preservation of damaged originals.
- Tests remain unexecuted until GitHub Actions assigns a runner.


## KnowledgeBase and reproducible VIP source package (unreleased)
- KnowledgeBase validates plain file names before sanitization, rejects path separators and canonical-path/symlink escapes, and caps storage at 500 files / 50 MB total / 2 MB per file.
- Search is bounded by per-file and aggregate scan limits. Oversized input text is rejected instead of silently truncated.
- Added five JVM regression tests for CRUD/search, traversal rejection, oversized text, file-count limits and symlinked directories. Test execution is still pending CI runner availability.
- Added `.github/workflows/source-package.yml`: `git archive` creates `TwinAI_VIP.zip`, validates it with `unzip -t`, and uploads it as `TwinAI_VIP-source` artifact for 30 days. Latest package runs still fail before steps because no GitHub runner was assigned; no artifact is available yet.
