# TwinAI setup for the owner's two phones

## Redmi 10C — Warehouse / Склад
- Canonical role: `master`.
- Holds the selected local GGUF model, long-term memory, skills, knowledge, project data and the Warehouse API.
- Start the Warehouse foreground service and keep the phone powered and connected to a network route.
- A relay/VPN is needed for reliable cross-network access over mobile data. Direct Bluetooth RFCOMM is not implemented; Bluetooth PAN can provide an IP route where supported by both Android builds.

## OPPO Reno5 Lite — Client / Мастер
- Android commonly reports this device as model `CPH2205`.
- Canonical role: `client`.
- This is the user's everyday phone: microphone, voice wake/recognition, Android Accessibility service, screen interaction and registered device tools run here.
- When paired, the Warehouse supplies model inference; the OPPO executes its own local device tools and presents approval prompts on the OPPO.

## First-install role selection
TwinAI detects the Android build identifiers on first launch:
- Redmi 10C retail name, known `220333Q...` model variants, or Xiaomi/Redmi `fog` codename → Warehouse.
- OPPO `CPH2205` / Reno5 Lite → Client.
- Unknown devices retain the existing default role and can be selected manually.

This auto-detection only runs if the role preference is absent. A role manually selected by the owner is never silently overwritten by app restart or update. Reinstalling the app clears app preferences, so the first-install suggestion runs again.

## Device and OS limitations
Exact background microphone behavior, battery management, notification permissions, Accessibility exposure and vendor power-management behavior vary by firmware version. TwinAI cannot silently grant Android permissions or guarantee survival after force-stop, reboot without boot-start permission, low-memory kill, or power loss. Validate the actual two phones after installing the APK.
