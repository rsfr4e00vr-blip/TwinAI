# TwinAI Warehouse / Master protocol — implemented subset

Warehouse is the single source of truth for model inference, long-term memory, conversation archive, skills, projects and task execution. A Master is a remote controller (Android or PC), not a second data warehouse.

## Implemented API (v1)
- `POST /v1/pairing/request` — exchange a short-lived six-digit pairing code for a bearer token.
- `GET /v1/status` — model endpoint label and model readiness.
- `POST /v1/chat/stream` — stream assistant text using server-sent events.
- `POST /v1/tasks` — submit a task and receive its final status/summary/steps.
- `GET /v1/history` — retrieve the Warehouse conversation archive.
- `GET/POST /v1/skills` — list or teach a skill on Warehouse.
- `GET/POST /v1/memory` — list or add Warehouse memory notes.
- `GET /v1/projects` — list project files.
- `GET /v1/device/diagnostics` — read approved Warehouse device diagnostics.
- Android Warehouse advertises `_twinai._tcp.` through NSD/mDNS; Android Master can discover it on the same local Wi-Fi.

## Implemented controller clients
- Android app's Master mode.
- `pc_master/twinai_pc.py` — Python 3.10+ CLI for Windows/Linux/macOS; uses only the standard library.

## Not yet implemented
- TLS/HTTPS, QR pairing, Bluetooth discovery, internet/VPN relay, per-device token revocation, API request IDs, task progress/cancellation endpoints, file upload/download, PC graphical interface, and certificate pinning.
- Android bearer token currently uses app preferences; PC token is saved in the user's config directory. These are not yet backed by Android Keystore / OS credential vault.

## Security
The current API uses plain HTTP. Use only on a trusted local network, never port-forward it to the public internet, and do not send confidential information until TLS is implemented. Pairing codes expire after five minutes and repeated failures temporarily lock pairing. Tokens can currently be revoked together from the Warehouse UI.

## Data placement
Permanent conversations, memory, skills, projects, knowledge and model weights belong on Warehouse. Controllers retain only connection settings/credentials and short-lived UI state. Device diagnostics are read from the device being queried and are not a general-purpose copy of the Warehouse database.
