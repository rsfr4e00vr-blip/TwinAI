# Third-party model and runtime notices

TwinAI downloads model weights at first run into app-private storage instead of bundling large weights in the APK.

| Component | Source | Notes |
|---|---|---|
| Piper/Sherpa runtime | Sherpa-ONNX 1.13.5 and official TTS model release | Keep the upstream Sherpa license and the model archive's own notices. |
| Irina Russian voice | `ru_RU-irina-medium` | The public voice card does not state a clear per-model license. The app does not redistribute the weights in the repository/APK; it downloads the upstream archive. Review the upstream voice/model terms before redistributing the weights or using them commercially. |
| eSpeak-NG phoneme data | Sherpa-ONNX TTS release | Preserve the upstream license/notice files extracted with the data. |
| T-one Russian streaming ASR | Sherpa-ONNX ASR release, converted from VoiceKit T-one | The upstream archive includes its own LICENSE file; preserve it with the downloaded model. |
| Vosk Android + Russian small model | Alpha Cephei | Vosk and the small Russian model are published under Apache 2.0. Preserve their notices. |
| ERes2Net speaker model | Sherpa-ONNX speaker-recognition release | Preserve the upstream license/notice from the model package. |
| PDF text extraction | PDFBox Android | Apache License 2.0. |
| Advanced system bridge | Shizuku API/provider | Follow the Shizuku-API license and user-service requirements. |

Sources:
- Piper voice model listing: https://huggingface.co/rhasspy/piper-voices/tree/main/ru/ru_RU/irina/medium
- Vosk model catalogue: https://alphacephei.com/vosk/models
- Sherpa-ONNX T-one model documentation: https://k2-fsa.github.io/sherpa/onnx/pretrained_models/online-ctc/t-one-ctc-models.html
- Shizuku API: https://github.com/RikkaApps/Shizuku-API

Do not remove upstream LICENSE/NOTICE files from model archives. The app's own source license does not automatically relicense downloaded model weights or voice data.
