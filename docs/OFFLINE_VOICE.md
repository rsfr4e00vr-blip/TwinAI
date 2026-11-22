# Offline voice pipeline

## Components

- Speech output: Android TextToSpeech using the Russian voice selected in Android system settings. TwinAI does not bundle or download a named TTS voice.
- Wake phrase: Vosk small Russian model with a constrained grammar containing «твин» and «твинь» only. Full command transcription: Sherpa-ONNX T-one streaming CTC Russian model (138 MB). As soon as the wake word appears in partial recognition, the buffered audio prefix is passed to T-one, so «Твин, открой…» can be spoken in one phrase. Microphone audio is captured as 16 kHz mono PCM and downsampled to T-one's 8 kHz input.
- Owner voice check: ERes2Net speaker embedding model. The user enrolls three four-second samples. A normalized profile vector is stored as AES-GCM ciphertext; the key is generated in Android Keystore and is not exported.
- Background audio: microphone foreground service plus a partial CPU wake lock while listening.

## First start

1. Grant microphone permission and start TwinAI from the Hub tab.
2. The service downloads the Russian Vosk wake archive (about 45 MB), the T-one streaming command ASR model (about 138 MB) and the speaker embedding model to app-private storage.
3. The installer checks required model files, minimum archive sizes and the speaker model SHA-256 before loading.
4. Select «Записать мой голос · 3 образца» and speak for the full duration of all three sample windows.
5. Say «Твин», then give a complete command. Very short phrases are rejected because they do not contain enough speech for speaker verification.

The Vosk Russian archive is about 45 MB and the T-one command model about 138 MB. Vosk may use about 300 MB RAM while loaded; T-one adds further working memory. T-one is required for full command recognition; if its download or model initialization fails, TwinAI keeps wake detection available but does not execute a voice command. The ERes2Net speaker model adds further storage. Model downloads require network access once. The Vosk publisher does not provide an official archive SHA-256; TwinAI checks the ZIP CRC while extracting and validates the required model files and their minimum sizes. Recognition is local after successful installation. Speech synthesis uses the Android system TTS engine and its configured voice.

## Important limits

- The «Твин» detector is Vosk grammar-constrained keyword recognition, not a tiny standalone neural KWS network. Full commands are transcribed by the separate streaming T-one CTC model. Grammar spotting can still miss pronunciations or false-trigger; command accuracy and real-time speed need device testing.
- The ERes2Net model is trained on VoxCeleb speech and may be less sharp across languages; the threshold (0.62) is a starting value, not a calibrated biometric threshold. It must be tested with the owner's voice and other speakers on the target phone.
- No certified liveness or replay-attack defence is implemented. Do not use voice similarity as a banking-grade or security-grade authenticator.
- The foreground service and partial wake lock improve screen-off continuity but increase battery consumption. Android versions and OEM power managers may still stop or restrict the service. It cannot run when the phone is powered off.
- Speech output depends on the Android system TTS engine and availability of a Russian voice. The voice selected in Android settings is used.
- The local voice pipeline does not make the language model itself offline. The chat model still follows the selected local GGUF or configured llama-server backend.
- User teaching stores notes, profile facts, documents and reusable procedures (retrieval-augmented context). It does not fine-tune neural-network weights or grant arbitrary new capabilities automatically.
- Accessibility APIs cannot bypass Android's application sandbox, secure settings, permission dialogs, or firmware protections. Full privileged control needs a separately signed system build or root-level integration.

## Upstream references

- Sherpa-ONNX Android/JitPack setup (v1.13.5): https://k2-fsa.github.io/sherpa/onnx/java-api/android.html
- Sherpa-ONNX pretrained ASR/TTS/speaker models: https://k2-fsa.github.io/sherpa/onnx/pretrained_models/index.html
- Sherpa-ONNX TTS model package: https://github.com/k2-fsa/sherpa-onnx/releases/tag/tts-models
- Vosk Android runtime: https://alphacephei.com/vosk/install
- Official Russian Vosk model: https://alphacephei.com/vosk/models
- Sherpa-ONNX speaker model and official checksum manifest: https://github.com/k2-fsa/sherpa-onnx/releases/tag/speaker-recongition-models

## Verification status

Source integration and static inspection are complete for this development branch. A full Gradle build, APK install, real-device audio test, speaker-threshold calibration, and screen-off/OEM battery tests are not yet confirmed. Do not describe this as a certified or universally working release.
