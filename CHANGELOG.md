# Changelog

## 0.5.0 — Jarvis Native Runtime
- Added llama.cpp JNI inference source (pinned upstream tag b4513, Android arm64-v8a).
- Added first-run Qwen2.5-0.5B-Instruct GGUF downloader on the Warehouse.
- TwinCore prefers the native local model when downloaded; external llama-server remains fallback.
- Added GitHub Actions Android/NDK build workflow and PC Master syntax check.
- Added release checklist and third-party license notices.

## 0.4.3
- Warehouse mDNS discovery, reconnect handling and PC Master CLI.
