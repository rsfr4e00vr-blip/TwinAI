# Stage 2 — Battery diagnostics

## Implemented
- Android battery percentage and charging state (Stage 1 foundation)
- Battery temperature sensor value when exposed by Android
- Voltage, health status, and battery technology when exposed by the device
- App-private local history in SharedPreferences; no cloud upload
- History sampling is throttled to 15 minutes unless values/state change or user forces a refresh
- Simple percentage trend line based on collected samples
- Advisory warnings for high reported battery temperature and low charge

## Limits
- Android does not expose accurate battery capacity/health percentage to ordinary apps on all devices.
- Battery temperature is a sensor value, not an estimate of CPU/device surface temperature.
- Per-app battery usage details are restricted; this module links users to system-level diagnosis in its guidance rather than pretending it can read restricted data.
- History accumulates while the app is opened/refreshed. Stage 2 does not yet implement an always-on background collector.
- Recommendations are informational; no settings are modified automatically.
