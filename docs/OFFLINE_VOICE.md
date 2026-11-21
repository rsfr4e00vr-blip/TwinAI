# Offline voice pipeline

## Components

- Speech output: Sherpa-ONNX OfflineTts with the Piper/VITS Russian voice ru_RU-irina-medium.onnx.
- Speech input and wake phrase: Sherpa-ONNX streaming T-one Russian model. The microphone is captured as 16 kHz mono PCM and resampled to the T-one model's 8 kHz input before local recognition; the recognizer detects the normalized Russian token «твин».
- Owner voice check: ERes2Net speaker embedding model. The user enrolls three four-second samples. A normalized profile vector is stored as AES-GCM ciphertext; the key is generated in Android Keystore and is not exported.
- Background audio: microphone foreground service plus a partial CPU wake lock while listening.

## First start

1. Grant microphone permission and start TwinAI from the Hub tab.
2. The service downloads the Piper voice package, Russian streaming ASR archive (about 138 MB model, 8 kHz input) and speaker embedding model to app-private storage.
3. The installer checks required model files, minimum archive sizes, the Irina ONNX MD5 and the speaker model SHA-256 before loading.
4. Select «Записать мой голос · 3 образца» and speak for the full duration of all three sample windows.
5. Say «Твин», then give a complete command. Very short phrases are rejected because they do not contain enough speech for speaker verification.

The Russian T-one model alone is about 138 MB; the Piper voice and speaker model add further storage. Model downloads require network access once. The Irina package and eSpeak-NG phonemizer data are installed separately. Recognition and synthesis are local after successful installation.

## Important limits

- The «Твин» detector is currently ASR-based local phrase detection, not a compact dedicated KWS neural network. It is heavier than a specialized wake-word model and may have false detections or misses.
- The ERes2Net model is trained on VoxCeleb speech and may be less sharp across languages; the threshold (0.62) is a starting value, not a calibrated biometric threshold. It must be tested with the owner's voice and other speakers on the target phone.
- No certified liveness or replay-attack defence is implemented. Do not use voice similarity as a banking-grade or security-grade authenticator.
- The foreground service and partial wake lock improve screen-off continuity but increase battery consumption. Android versions and OEM power managers may still stop or restrict the service. It cannot run when the phone is powered off.
- Text-to-speech falls back to Android TTS if the Piper models are not ready or ONNX playback fails.
- The local voice pipeline does not make the language model itself offline. The chat model still follows the selected local GGUF or configured llama-server backend.
- User teaching stores notes, profile facts, documents and reusable procedures (retrieval-augmented context). It does not fine-tune neural-network weights or grant arbitrary new capabilities automatically.
- Accessibility APIs cannot bypass Android's application sandbox, secure settings, permission dialogs, or firmware protections. Full privileged control needs a separately signed system build or root-level integration.

## Upstream references

- Sherpa-ONNX Android/JitPack setup (v1.13.5): https://k2-fsa.github.io/sherpa/onnx/java-api/android.html
- Sherpa-ONNX pretrained ASR/TTS/speaker models: https://k2-fsa.github.io/sherpa/onnx/pretrained_models/index.html
- Sherpa-ONNX TTS model package: https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models
- Sherpa-ONNX Russian streaming ASR model: https://github.com/k2-fsa/sherpa-onnx/releases/tag/asr-models
- Sherpa-ONNX speaker model and official checksum manifest: https://github.com/k2-fsa/sherpa-onnx/releases/tag/speaker-recongition-models

## Verification status

Source integration and static inspection are complete for this development branch. A full Gradle build, APK install, real-device audio test, speaker-threshold calibration, and screen-off/OEM battery tests are not yet confirmed. Do not describe this as a certified or universally working release.
