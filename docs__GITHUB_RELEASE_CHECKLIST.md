# GitHub upload and release checklist

1. Create an empty public/private repository on GitHub.
2. Extract this archive and upload the contents of `TwinAI_Stage5_0.5.0` to the repository root.
3. Commit and push to the default branch.
4. Open **Actions → Android build**. The workflow downloads Android SDK/NDK, fetches llama.cpp tag `b4513`, compiles the app and uploads `TwinAI-debug-apk` as an artifact.
5. Download the APK artifact and install it on an arm64 Android phone.
6. Test the release gate in `IMPLEMENTATION_STATUS.md` on the actual phone and on a second client device.
7. Do not publish as a stable/release build until the workflow passes and device tests pass.

The model weights are not in the source archive. The app downloads Qwen GGUF to the Warehouse device after installation. Do not commit the downloaded 491 MB model file to Git.

**Security:** the Master/Client API is still plain HTTP. Use a trusted private LAN only. Do not expose TCP port 8765 to the public internet or claim production-grade security until TLS/pinning is implemented.
