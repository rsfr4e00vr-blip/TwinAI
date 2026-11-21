# Advanced Android system control

TwinAI provides two control layers:

1. Android AccessibilityService for screen navigation, taps, text fields, reading accessible screen text, scrolling, quick settings and system dialogs. The user must explicitly enable it in Android Settings.
2. Optional Shizuku UserService for a small allowlisted set of shell-identity operations. TwinAI never accepts or executes arbitrary model-generated shell strings.

## Setup

1. Install Shizuku from https://shizuku.rikka.app/download/.
2. On Android 11+, start Shizuku using Developer options → Wireless debugging → Pair device / Start. A rooted device can use the root start method.
3. Open TwinAI → Hub → Advanced Android control.
4. Grant TwinAI permission in the Shizuku prompt.
5. Tap Connect advanced control. The status should change to connected.

On non-rooted devices, Shizuku started with Wireless debugging normally must be restarted after reboot. Android 11+ allows this directly on the phone; older Android versions may require a computer/ADB.

## Allowlisted actions

- Read basic device model and Android version properties.
- Read and set screen brightness (0–255).
- Set screen timeout (15 seconds–30 minutes).
- Set all three animation scales (0–2).
- Force-stop an app by validated package name.

Hub exposes controls for reading device information, setting brightness, screen timeout and animation scales, and stopping an explicitly named app. The same allowlisted operations can be requested by voice after owner-speaker similarity checking: «яркость 50%», «таймаут экрана 60», «скорость анимации 0.5», «останови приложение Telegram». Inputs are range-checked and package names are validated before shell commands are constructed. Force-stop is destructive and should only be used when explicitly requested.

## Limits

Shizuku gives the app the permissions of the Shizuku server, usually ADB shell or root. ADB permissions vary by Android version and are not equivalent to root. Some protected operations remain blocked; OEM firmware may add further restrictions. The bridge is not a way to bypass Android security or control a powered-off phone.

For broader operations, a dedicated signed system image or root/Sui integration may be required. The Shizuku bridge is optional; TwinAI's regular Accessibility and app-launch controls continue to work without it.

## Upstream

- Shizuku API and developer guide: https://github.com/RikkaApps/Shizuku-API
- Shizuku application: https://github.com/RikkaApps/Shizuku
