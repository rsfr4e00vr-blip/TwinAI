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


## API version 2 — editable Warehouse data

The paired Client can now list and manage the Warehouse's:
- notes: GET /v1/memory, POST /v1/memory/delete, POST /v1/memory/clear
- conversation entries: GET /v1/history, POST /v1/history/delete, POST /v1/history/clear
- skills: GET /v1/skills, POST /v1/skills, POST /v1/skills/delete, POST /v1/skills/clear
- knowledge documents: GET /v1/knowledge, POST /v1/knowledge/delete, POST /v1/knowledge/clear
- user profile: GET /v1/profile, POST /v1/profile/delete_fact, POST /v1/profile/clear_facts, POST /v1/profile/clear_identity

The Client only sends an item identifier or index. The Warehouse remains the source of truth and performs the mutation locally. API version is reported through GET /v1/status.

## Easier first-time connection (0.13.0)
- Start the Warehouse foreground service. It generates a short-lived six-digit pairing code automatically.
- The Warehouse screen shows its LAN address and current code and can copy both together.
- When an unpaired Client opens the connection panel, it automatically searches for the Warehouse over Android NSD/mDNS on the same Wi-Fi network. The manual search button remains available.
- If no server is found after the discovery window, the UI tells the user to check that both phones are on the same Wi-Fi.
- After pairing, the Client stores its endpoint and token locally. Re-pairing is required if the Warehouse revokes that token.
