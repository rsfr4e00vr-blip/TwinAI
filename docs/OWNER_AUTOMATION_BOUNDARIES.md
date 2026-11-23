# TwinAI owner-controlled phone automation

TwinAI starts in Agent mode by default (the setting is remembered) and is designed to carry out owner-requested actions through registered tools and Android's public APIs. It is not an Android root exploit and cannot become literally unrestricted.

## Available when the corresponding Android access is enabled

- Launch installed apps; inspect the accessibility text exposed by the current screen; use visible labels, ordinary text fields, scrolling, gestures, navigation, volume and supported system dialogs.
- Read device diagnostics, manage TwinAI's own projects and knowledge files, learn procedures, and retrieve saved memory.
- Change brightness and screen timeout after the owner grants Android's **Modify system settings** access.
- Keep the Warehouse service active with a visible foreground notification, subject to Android and the device manufacturer's background-service rules.
- Send learned data to a paired Warehouse through the current network route: Wi-Fi, hotspot, Bluetooth PAN, VPN, mobile data or the configured HTTPS relay. The client sync uses a stable per-install namespace for imported knowledge documents, so re-sync updates that client copy rather than creating a new filename each time.

## Owner confirmation and platform limits

- File writes/exports, consequential UI changes, messages or purchases, restore operations and external requests require an approval request unless the particular action is explicitly listed as routine. Autopilot does not bypass the approval gate for file writes.
- TwinAI cannot read password fields, defeat another app's protected screens, bypass app sandboxing, silently grant itself Android permissions, force-stop arbitrary apps, change protected global settings as an ordinary app, or operate a powered-off phone.
- Accessibility only exposes information that the foreground app makes available to Android Accessibility. It is not full visual computer vision and will not work in every app.
- Bluetooth sync in this version uses Android Bluetooth tethering (PAN) as an IP network path. Automatic RFCOMM discovery/file transfer is not implemented.
- The agent has a 40-step ceiling per task and at most two retries to repair malformed model tool-call JSON. These bounds prevent runaway execution; they do not guarantee that every natural-language request can be completed.

The model must report unavailable capabilities and failed tool results honestly. A model's statement is never proof that an action happened; the tool result is the source of execution status.


## Explicit Full Access mode

The separate persistent **Full Access** switch is off by default. When the owner turns it on on the phone being controlled, TwinAI skips its own per-action approval dialog for registered tools, including file changes and consequential UI actions. This is a broad owner opt-in and should only be enabled while the owner is in control. It does not grant Android permissions, bypass protected app screens/password fields, defeat app sandboxing, or unlock privileged system APIs. Android may still show its own permission and confirmation dialogs.
