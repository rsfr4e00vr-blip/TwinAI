# TwinAI Warehouse / Master protocol — implemented subset

Warehouse is the single source of truth for model inference, long-term memory, conversation archive, skills, projects and task execution. A Master is a remote controller (Android or PC), not a second data warehouse.

## Implemented API (v1)
- `POST /v1/pairing/request` — exchange a short-lived six-digit pairing code for a bearer token.
- `GET /v1/status` — model endpoint label and model readiness.
- `POST /v1/chat/stream` — stream assistant text using server-sent events.
- `POST /v1/tasks` — submit a task and receive its final status/summary/steps.
- `GET /v1/history` — retrieve the Warehouse conversation archive.
- `GET/POST /v1/skills` — list or teach a skill on Warehouse.
- `GET/POST /v1/memory` — list or idempotently import Warehouse memory notes.
- `GET /v1/knowledge` and `POST /v1/knowledge/add` — list and import knowledge documents.
- `GET /v1/profile`, `POST /v1/profile`, and `POST /v1/profile/add_fact` — read or non-destructively merge identity and profile facts.
- `GET /v1/projects` — list project files.
- `GET /v1/device/diagnostics` — read approved Warehouse device diagnostics.
- Android Warehouse advertises `_twinai._tcp.` through NSD/mDNS; Android Master can discover it on the same local Wi-Fi.

## Implemented controller clients
- Android app's Master mode.
- `pc_master/twinai_pc.py` — Python 3.10+ CLI for Windows/Linux/macOS; uses only the standard library.

## Not yet implemented
- QR pairing, automatic Bluetooth discovery/RFCOMM transport, per-device token revocation, API request IDs, task progress/cancellation endpoints, file upload/download, PC graphical interface, and certificate pinning. Public internet relay is implemented in 0.14.0; the direct local-LAN endpoint remains plain HTTP.
- On compatible Android devices, Bluetooth tethering (PAN) may provide an IP network path: enable Bluetooth tethering on the Warehouse, pair/connect the Client in Android settings, then enter the Warehouse's Bluetooth-PAN IP and port 8765 manually. This is network tethering, not native TwinAI Bluetooth pairing/discovery, and requires physical-device verification.
- Android bearer token currently uses app preferences; PC token is saved in the user's config directory. These are not yet backed by Android Keystore / OS credential vault.

## Security
The direct LAN API uses plain HTTP and should be limited to a trusted local network. For cross-network use, route through the HTTPS/WSS Cloudflare relay; never port-forward the raw HTTP port to the public internet. Pairing codes expire after five minutes and repeated failures temporarily lock pairing. Tokens can currently be revoked together from the Warehouse UI.

## Data placement
Permanent conversations, memory, skills, projects, knowledge and model weights belong on Warehouse. Controllers retain only connection settings/credentials and short-lived UI state. Device diagnostics are read from the device being queried and are not a general-purpose copy of the Warehouse database.


## Learned-data sync (current Client)
- Paired Client sync sends notes, documents, skills and profile facts over the selected authenticated transport.
- Knowledge files use a persisted per-install namespace. A later upload from the same Client updates the same Warehouse copy; it does not replace an unrelated Warehouse document with the same original filename.
- Imports merge and do not clear existing Warehouse data.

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


## Multiple network paths (0.13.0)
- Client endpoint accepts a LAN IPv4 address, VPN/private-network IP, DNS hostname, or a full `http://` / `https://` URL.
- Automatic NSD/mDNS discovery remains a convenience for the same local Wi-Fi/LAN only; it is not expected to cross mobile networks or the public internet.
- A paired Client can use the same Warehouse over Wi-Fi, mobile data (4G/5G), a phone hotspot, or a VPN, provided the selected endpoint is routable from the Client.
- For public-internet access, deploy a TLS-terminating HTTPS reverse proxy/gateway in front of the Warehouse, or use a private VPN such as a trusted mesh VPN. Do not expose the current plain-HTTP Warehouse port directly to the public internet.
- The app does not provision a cloud relay or VPN automatically. A relay service, TLS gateway, or VPN network must exist and be configured separately. The pairing code remains short-lived and the bearer token authenticates paired requests.


## 0.14.0 — Cloud relay transport
- The Warehouse opens an outbound TLS WebSocket to the owner's Cloudflare Worker Durable Object.
- The Client sends its existing API requests to `https://<worker>/api/<warehouse-id>/v1/...`; the relay forwards them live to the Warehouse's loopback HTTP listener.
- The Warehouse tunnel is authenticated with a random 256-bit relay key; the API still validates the existing one-time pairing code and per-device bearer token.
- mDNS remains local Wi-Fi discovery only. The cloud relay is the cross-network option for mobile data, Wi-Fi, and hotspots.
- Deploy from `cloud-relay/` using `npm install`, `npx wrangler login`, and `npm run deploy`. Full steps and limitations are in `cloud-relay/README.md`.
- The relay forwards request/response bodies live; it does not persist model files, chat history, memory or request payloads. HTTPS/WSS encrypts transport, but the Worker can see request contents and bearer tokens while forwarding; this is not end-to-end encryption. The Warehouse phone must remain online and its foreground service must stay alive.
- A deployed Worker and two physical Android devices are still required to validate end-to-end behaviour. Do not describe the cloud relay as operational until those tests pass.

## API v3 — Warehouse inference, Client-side device execution
- `POST /v1/model/complete` accepts 1–64 system/user/assistant messages, capped at 60,000 characters, and returns a model completion. Requests require the paired bearer token.
- A paired Client uses the Warehouse model for planning while executing Android Accessibility/device tools and owner approvals on the Client phone.
- The endpoint is inference-only; it does not accept shell commands or arbitrary remote tool execution.
