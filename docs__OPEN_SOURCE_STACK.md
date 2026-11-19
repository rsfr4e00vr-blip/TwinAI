# TwinAI open-source integration plan

This document records candidate upstream projects and integration decisions. It is not a claim that these libraries are already bundled or running.

## Candidate components

- **llama.cpp** — local GGUF inference runtime. Evaluate Android build size, ABI coverage, thermal behavior, and Vulkan/CPU fallback before integration. Upstream: https://github.com/ggml-org/llama.cpp
- **Llamatik** — Kotlin-oriented on-device AI SDK, including local inference, agent framework, RAG, and tools. Evaluate its license, Android compatibility, maintenance, and API before choosing it over direct llama.cpp integration. Upstream: https://github.com/llamatik/Llamatik
- **DeepSeek Coder family** — coding-capable model family candidate. Model weights are separate downloads; verify each model's license and hardware requirements before offering it in-app. Upstream: https://github.com/deepseek-ai/DeepSeek-Coder
- **Qwen Coder family** — second coding model candidate for device-fit and license comparison. Upstream: https://github.com/QwenLM/Qwen3-Coder
- **Git** — version history, diffs, and rollback for AI-edited project files; must be integrated with explicit user confirmation for destructive operations.

## Recommended implementation order

1. Keep the Android app in Kotlin/Compose and establish app/core module boundaries.
2. Add a device capability report (RAM, ABI, Android version, free storage) before model selection.
3. Define `InferenceEngine` abstraction and a model catalog. Runtime must not download weights without user consent.
4. Prototype one small GGUF model on a representative Android device. Measure RAM, tokens/sec, startup time, heat, and battery.
5. Add agent planner, typed tool registry, permission/confirmation gate, task journal, and bounded retry policy.
6. Add a project workspace with diff preview, backups, and rollback. Run code only in a bounded sandbox; never expose unrestricted shell as an agent tool.
7. Add master/client Twin Link using authenticated pairing, encrypted transport, explicit capability scopes, and revocation.
8. Build/test on actual devices; report unavailable Android APIs honestly rather than promising controls Android restricts.

## License and safety review

Before vendoring any upstream source, inspect its license and preserve required notices. Model licenses can differ from runtime-library licenses. Avoid copying entire projects into TwinAI until dependency review and compatibility testing are complete.


## Planned interfaces

- `InferenceEngine`: load/unload model, stream completion, cancel, report capabilities.
- `AgentTask`: id, user goal, plan, status, created/updated times, approval state.
- `ToolSpec`: typed input/output, risk level, required permission, confirmation policy.
- `TaskJournal`: append-only action/results log, recovery after process restart.
- `ProjectWorkspace`: file tree, diff, backup, rollback, and bounded command runner.
- `TwinLink`: pairing, encrypted session, capability scopes, task/result streaming, revoke.

## Honest device limitations

A phone may not have enough RAM, sustained cooling, or compute to run a useful coding model. Local inference can be slow and thermal/battery intensive. Android restricts process background execution, access to other apps, and system settings changes; TwinAI must use supported APIs and user-approved settings screens where direct control is unavailable.
