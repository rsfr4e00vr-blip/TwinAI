# TwinAI 0.17.6 — battery diagnostics reliability

This is an additive source update to the current GitHub main branch (0.17.5 baseline).

## Changes
- Missing/invalid Android battery level or scale values are now represented as unknown (`-1`), not false 0%.
- Battery history skips unknown readings and ignores malformed/out-of-range records.
- Battery screen reports discharge rate and estimated remaining time from the latest uninterrupted discharge window only when valid samples span at least 20 minutes.
- Agent status and Warehouse diagnostics report unknown battery as JSON null.
- Added battery reading and trend regression tests.

## Validation limits
The GitHub Actions Android build and device acceptance are still required. The trend is advisory and depends on samples captured while TwinAI is active or manually refreshed. It is not a background battery monitor.