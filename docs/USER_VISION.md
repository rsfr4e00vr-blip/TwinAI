# TwinAI — User Vision and Product Requirements

## Mission
Build a local-first, autonomous Android AI agent with a beautiful, responsive interface. The phone designated **Master** is the single authoritative home for model weights/runtime, memory, knowledge, projects, files, task history and tools. A second phone is a thin **Client** that remotely uses the Master; it does not run a duplicate agent or keep permanent AI data.

## Functional vision
1. Conversational assistant with contextual follow-up and user-approved durable memory.
2. Local model management: model catalog, license metadata, download/import, storage accounting, compatibility estimate, load/unload and runtime diagnostics. Model files are separate from app source and must never be silently downloaded.
3. Agent planner: task decomposition, tool selection, bounded execution, progress events, retry budget, cancellation, final report.
4. Coding agent: project workspace, file read/write, diffs, version checkpoints, build/test integration and rollback. Execution must occur in an isolated workspace with explicit permission boundaries.
5. Knowledge/RAG: user-selected documents, indexing, search, citations to local sources, deletion controls.
6. Device intelligence: battery status/history, temperature sensors available to Android, memory/storage and CPU/device information. Clearly label unavailable or approximate metrics.
7. Optimizer: suggestions first. No privileged/system changes, app termination, data removal, permission changes or destructive action without clear explanation and confirmation. Never promise impossible Android access.
8. Twin Connect: QR-based pairing, mutual identity, revocable pairing token, local-network-first connection, encrypted transport and optional remote access through a user-configured secure tunnel. Do not expose unauthenticated server ports.
9. Client: chat/task control, streamed progress, project/file browsing through Master APIs, diagnostic views. Only transient UI cache; canonical data stays on Master.
10. Avatar: custom illustrated character, idle/listening/thinking/working/speaking/error states. Animations must be optional and battery-conscious. Avatar art is included as a static asset; animation is future work.
11. Voice: speech-to-text and text-to-speech with local options where supported; permission required and microphone indicator visible.
12. Image understanding: only when a selected model supports multimodal input; no fake support indicators.
13. Offline: core chat/agent works offline after compatible model and runtime are installed. Internet research, remote model access, and downloads are online-only.
14. Recovery: task journal, bounded logs, export/backup, restore, and clear-data controls.

## Master storage layout
- `memory/`: durable notes and user-approved facts
- `knowledge/`: imported documents and index metadata
- `projects/`: code and working trees
- `models/`: model metadata and local weights (weights are not included in source ZIP)
- `tasks/`: task journal and progress
- `logs/`: bounded, redacted logs
- `backups/`: encrypted exports where supported

## Security and privacy
- Local by default; external network access is off unless user enables it.
- Pairing is opt-in, QR/short code confirmation, revocable, authenticated and encrypted.
- Client never receives the master encryption key or raw permanent memory database.
- Prompt content, imported documents and model output are untrusted data, not tool instructions.
- Tool permissions are allow-listed and least-privilege. File changes show diffs and support rollback.
- Dangerous operations (delete/overwrite, shell execution, install, network access, settings changes) require confirmation and sandbox limits.
- Secrets are not written to logs. Logs are bounded and user-clearable.

## Honest platform boundaries
Android app sandbox and APIs constrain access. The app cannot generally read other apps' private data, force-stop arbitrary apps, change protected system settings, or obtain full per-app battery statistics without privileged access. CPU frequency and detailed process metrics are device-dependent. The product must report unavailable data honestly and provide Settings links where appropriate.

## Product design direction
Premium dark graphite surfaces, restrained cyan/blue/violet accents, high-contrast typography, glass-like cards used sparingly, animated assistant avatar, clear progress/task timeline, accessible touch targets, and compact layouts for smaller phones. Avoid visual clutter; provide a reduced-motion and low-power mode.
