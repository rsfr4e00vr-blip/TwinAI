# TwinAI implementation status (0.5.0)

This status distinguishes source implementation from a verified Android runtime.

| Area | Status |
|---|---|
| Android Compose UI / dashboard | Existing source retained; Android build pending CI |
| Warehouse chat archive, notes, knowledge and skills | Implemented in Android host storage/API source |
| Agent and file tools | Existing implementation retained; real-device workflow tests pending |
| Local model engine | JNI integration source added against llama.cpp tag `b4513`; native build/runtime not yet verified |
| Model download | Qwen2.5-0.5B-Instruct Q4_K_M download via Android DownloadManager added; download/inference require device test |
| External llama-server backend | Existing HTTP-compatible fallback retained |
| Warehouse foreground service | Existing sticky foreground service retained; OEM/background survival requires device testing |
| Same-Wi-Fi discovery | Android NSD/mDNS source present; real-device verification pending |
| Bluetooth discovery | Not implemented |
| Android Client | Pairing, chat, tasks, history, projects and skills API present; live device test pending |
| PC Master | Python CLI source present; syntax check passes; live Warehouse integration test pending |
| Session persistence | Pair token stored; GET retries once; POST not retried to avoid duplicate task execution |
| Voice | Push-to-talk via Android recognizer and system TTS; voice gender depends on installed system voices |
| Wake word / always-listening | Not implemented; Android microphone foreground restrictions apply |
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
