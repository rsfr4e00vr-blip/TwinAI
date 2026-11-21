# PocketPal AI as a second TwinAI engine

PocketPal remains a separate Android application. TwinAI remains the main app and the Warehouse settings offer two inference choices:

1. **TwinAI Local** — loads a GGUF model inside TwinAI with its JNI llama.cpp runtime.
2. **PocketPal AI** — sends OpenAI-compatible chat-completion requests to PocketPal's local API server on the same Android device.

## Setup

1. Install PocketPal from its official Google Play listing: https://play.google.com/store/apps/details?id=com.pocketpalai
2. Open PocketPal, download a compatible GGUF model, and load it in PocketPal.
3. In PocketPal open Settings → Local API server and enable **Serve the loaded model**.
4. Leave the server bound to loopback (default). The usual address is `http://127.0.0.1:8080`.
5. In TwinAI → Warehouse → Devices, select **PocketPal AI**, confirm the URL, enter the same API key only if one is configured in PocketPal, then press **Save and check PocketPal**.
6. A successful check means TwinAI can query `GET /v1/models` and sees a loaded model. TwinAI sends chats to `POST /v1/chat/completions`.

PocketPal's Local API server is documented as a PocketPal Plus feature in the official source. Depending on the distribution/build, enabling it may require PocketPal Plus. TwinAI cannot unlock or bypass PocketPal's purchase gate.

## Security and limits

- The default PocketPal server binds to `127.0.0.1`, which is appropriate for two apps on one phone. Keep LAN access disabled unless you understand the exposure.
- If an API key is configured in PocketPal, enter the same key in TwinAI. The key is stored in TwinAI's private app preferences; do not share device backups or app data.
- PocketPal must remain installed, have a model loaded, and have its Local API server enabled. TwinAI cannot start or load PocketPal's internal model automatically.
- PocketPal's current local API exposes model listing and chat completions. This integration does not make PocketPal's own voice wake-word, speaker verification, or Talents directly available inside TwinAI.
- TwinAI sends its own agent prompts as text; PocketPal's local API does not accept tool/function calls. TwinAI can still process its own tool loop when the model emits the expected agent response format, but the quality depends on the chosen model.
- The API server may serialize generation with PocketPal's own chat and is subject to PocketPal's request/model limits.

## Official sources

- Source: https://github.com/a-ghorbani/pocketpal-ai
- Local API server implementation: `src/store/LocalApiServerStore.ts` and `src/services/localApiServer/`
- Releases: https://github.com/a-ghorbani/pocketpal-ai/releases
