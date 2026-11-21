# Changelog\n\n## 0.9.0 — PocketPal companion backend (development)\n- Add a two-option inference selector in Warehouse: embedded TwinAI Local or separate PocketPal AI.\n- Connect to PocketPal's loopback OpenAI-compatible API (/v1/models and /v1/chat/completions), with optional bearer key.\n- Add setup instructions and security/feature limitations.\n- PocketPal remains separately installed; TwinAI does not redistribute its APK or unlock PocketPal Plus.\n- Android CI and real-device integration tests are required before calling the update release-ready.\n\n

## 0.8.0 — Local model library (development)
- Select Qwen2.5 0.5B Instruct or Qwen2.5-Coder 1.5B GGUF.
- Staged DownloadManager downloads, storage preflight, GGUF header/size validation and rollback-safe replacement.
- Import local GGUF via Android document picker.
- Track active native model path and serialize model switching/inference.
- Add official install links for PocketPal AI as a separate companion app.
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
- Added optional Shizuku UserService with user-approved, allowlisted system settings and app force-stop operations.
- Added editable memory/profile/history/knowledge/skill management and Warehouse API v2 endpoints.
- Full Gradle build and real-device verification are still release gates; do not treat this development branch as device-certified.