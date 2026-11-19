# Local AI Runtime Integration Plan

## Runtime decision
Evaluate llama.cpp Android/JNI integration and Kotlin-friendly wrappers such as Llamatik before choosing a production dependency. Favor a maintained upstream runtime, permissive/compatible license, reproducible build and on-device performance. Avoid vendoring a whole upstream repository before license, build size and API review.

## Model strategy
- Small quantized instruct model as baseline for phones with limited memory.
- Coding-oriented model as optional profile for devices with enough RAM/storage.
- Optional multimodal model only on supported devices; feature gating must be explicit.
- Weights are separate downloads/imports and are not placed in Git or project ZIP.
- Model card, exact revision, checksum, license, tokenizer and quantization are tracked for every selectable model.

## Runtime milestones
1. Add runtime abstraction and capability interface.
2. Test JNI/native packaging on a representative Android ABI.
3. Implement model file selection/import, checksum and storage validation.
4. Add model load/unload lifecycle, RAM estimation and graceful failure.
5. Add token streaming and stop/cancel.
6. Connect prompt templates and conversation context.
7. Add planner output schema validation; model output is never executed directly.
8. Add tool registry, approval gates, sandbox and bounded loops.
9. Benchmark latency, RAM, thermal behavior and battery on target devices.

## Open source candidates (license/revision review required)
- llama.cpp (runtime; upstream license/release reviewed at integration time)
- Qwen family instruct/coder models (exact model card and license checked per variant)
- DeepSeek coder family (exact model card/license checked per release)
- Microsoft Phi family (exact model card/license checked per release)
- Kotlin Android wrapper candidates such as Llamatik (API stability, native binaries, license checked)

This list is research, not an assertion that all candidates are integrated or legally interchangeable.
