# TwinAI phone autopilot

TwinAI can run bounded multi-step tasks through Android Accessibility after the owner enables its Accessibility service. The agent reads visible text/content descriptions plus available clickable roles and view IDs exposed by Accessibility, then reasons over that structured text with the configured language model.

## Execution loop

1. Read the active screen with `device_control { "action": "read_screen" }`.
2. Open an installed app with `open_app`.
3. Navigate using accessible text labels (`click_text`), ordinary fields (`set_text`), and scrolling.
4. Wait for a screen transition with `wait_for_text` (500–15000 ms).
5. Read the screen again and verify the expected result before continuing.
6. Stop on a missing element, denied action, tool error, or the 40-step task limit. Never claim an unverified action succeeded.

## Autopilot boundary

Autopilot may run routine navigation, reading, waiting, ordinary text entry, and non-consequential option selection without interrupting the owner for every step. Actions whose visible labels indicate sending, payment, purchase, deletion, reset, publishing, permissions, login, password, or consequential system changes still require owner approval. Coordinate taps, swipes, and unclassified device actions remain approval-gated.

The accessibility bridge refuses to enter Android password fields. The agent must not try to bypass that restriction.

## Android setup

- Install TwinAI.
- The Chat tab starts in Agent mode by default; its switch is remembered. Turn it off only when you want a text-only conversation rather than tool execution.
- Open Android Settings → Accessibility → TwinAI and enable the service.
- Keep Autopilot enabled in TwinAI if you want routine actions to proceed without repeated prompts.
- Android may hide protected content or controls from Accessibility. In that case TwinAI must stop rather than pretend it can see them.

## Current limitations

This is accessibility-driven automation, not unrestricted remote control. Screen analysis currently uses the Accessibility node tree, not screenshot-based computer vision; image-only and canvas-rendered content may not be understood. It does not solve captchas, bypass app security, or guarantee that every third-party app exposes its controls. Physical microphone/speaker behavior and cross-phone networking require separate device testing.

## Paired Warehouse / Client voice execution (API v3)
On a paired Client, the Warehouse provides model inference, but the Client runs the agent tool loop locally. Accessibility actions, local app launches, and owner approval prompts therefore apply to the phone whose microphone heard the command. The Client must have its own Accessibility service enabled and the relevant Android permissions granted. If the Warehouse model/API is unavailable, the task fails visibly instead of silently executing against the Warehouse phone.
