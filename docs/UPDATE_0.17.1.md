# TwinAI usability update — 0.17.1 work

## Implemented in this branch

- Voice app launching now resolves installed application names conservatively. It supports exact names, substring matches, Russian-to-Latin transliteration, and a small edit-distance tolerance for speech recognition mistakes.
- Agent `open_app` uses the same resolver, so a task can tolerate a minor typo in an app name.
- Ambiguous matches are rejected. TwinAI does not pick an arbitrary app when two installed apps are equally plausible.
- Added JVM regression tests for exact matches, Russian names, small transcription mistakes, unrelated names, short queries, and ambiguous candidates.

## Connectivity status

- **Mobile data / Internet:** already supported by the existing Cloudflare HTTPS/WSS relay. The owner must deploy the Worker in their own Cloudflare account, start the Warehouse relay, and pair the Client using the generated HTTPS endpoint and six-digit code. The Warehouse phone must stay online with its foreground service alive.
- **Bluetooth:** Android Bluetooth tethering (PAN) may carry the existing IP connection if the Warehouse exposes a PAN address. TwinAI now lists active private IPv4 interfaces with their interface names, so the owner can look for `bnep` / `bt-pan`, pair/connect the Client in Android settings, and enter that IP plus port 8765 on the Client. This is not native TwinAI Bluetooth pairing/discovery or an RFCOMM implementation, and it still needs testing on both phones.
- Do not expose the Warehouse's plain-HTTP LAN port directly to the public Internet. Use the HTTPS/WSS relay or a private VPN.

## Screen understanding status

- TwinAI reads visible text/content descriptions and now includes clickable element roles and available view IDs from Android Accessibility, then passes this structured context to its configured language model for reasoning.
- This is useful screen-context analysis, but it is not screenshot-based visual understanding. Protected screens, image-only interfaces, and canvas-rendered controls may not expose readable information.
- Accessibility must be explicitly enabled by the owner. Android security restrictions remain in force.

## Validation

- Pure Kotlin matcher checks passed locally, including ambiguity rejection.
- Python PC Master syntax check passed.
- Cloud relay JavaScript syntax check passed.
- Android manifest and Accessibility XML parse checks passed.
- A full Android/NDK Gradle build could not be run in this environment: this source archive has no Gradle wrapper and Gradle is not installed. GitHub Actions is the required build/test gate; physical testing on both Android phones is still required.
