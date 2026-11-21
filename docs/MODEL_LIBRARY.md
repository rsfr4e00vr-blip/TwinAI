# TwinAI model library 0.8.0

| Profile | Approximate file | Suggested RAM | License |
|---|---:|---:|---|
| Qwen2.5 0.5B Instruct Q4_K_M | 491 MB | 3 GB+ | Apache-2.0 |
| Qwen2.5-Coder 1.5B Instruct Q4_K_M | 1.12 GB | 6 GB+ | Apache-2.0 |

Official model cards:
- https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF
- https://huggingface.co/Qwen/Qwen2.5-Coder-1.5B-Instruct-GGUF

RAM recommendations are estimates, not guarantees. Android and other apps also consume memory. The JNI runtime currently uses a 2048-token context and 512-token output cap, so a larger parameter count does not guarantee better long-context performance.

## Safe download
TwinAI checks free storage before download. Android DownloadManager writes to a temporary `.download` file; the current installed model is not overwritten while downloading. After Android reports success, TwinAI checks minimum size and the four-byte GGUF magic header before promoting the staged file. Replacement uses a backup file and attempts rollback if rename fails.

## Import
Use the system document picker to import a local GGUF. The file is copied in a streaming manner to a temporary file and checked for GGUF magic and a minimum size before replacement. A valid header does not guarantee that llama.cpp supports that architecture or that the device has enough RAM; the actual native load is still required.

## Model switching
The selected model ID is stored in Warehouse app preferences. Each profile has a separate file. The JNI runtime tracks the currently loaded file and serializes model load and generation. Only one native model is resident at a time. If a selected local file is absent, TwinAI retains the configured llama-server fallback.

## PocketPal AI
PocketPal is a separate Android application, not a model. Install it beside TwinAI from:
- Google Play: https://play.google.com/store/apps/details?id=com.pocketpalai
- Official GitHub releases: https://github.com/a-ghorbani/pocketpal-ai/releases
- Source: https://github.com/a-ghorbani/pocketpal-ai

TwinAI does not bundle PocketPal APK or third-party model weights. Use the publisher's official channel for signature and updates.

## Limitations
- One-click downloads are limited to the two catalog profiles. Other GGUF files may be imported, but architecture and chat-template compatibility are not guaranteed.
- No pinned SHA-256 checksum is supplied for remote model weights in this update. HTTPS, file size and GGUF signature checks catch obvious incomplete/wrong files but are not a cryptographic authenticity guarantee.
- Native ABI is arm64-v8a only.
- Physical-device tests for memory pressure, thermals, speed, and repeated model switching remain required.
