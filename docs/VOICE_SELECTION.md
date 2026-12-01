# TwinAI voice selection

## What the owner can select

The Hub now includes a **ГОЛОС ТВИНА** section backed by Android's installed Text-to-Speech (TTS) engines. It lists installed Russian voices reported by the active Android TTS engine. The owner can:

- preview each listed voice;
- save a voice for future spoken assistant replies;
- use automatic selection if the saved voice is no longer available;
- adjust speech rate and pitch;
- open Android TTS settings to install voice data or switch engines.

The selected voice is applied by the foreground voice controller before each spoken reply. This means a saved choice takes effect without restarting the wake-word/voice service.

## Important distinction: engine vs voice package

TwinAI does not bundle a proprietary Russian voice model in this feature. The available names depend on the TTS engine installed and selected in Android settings, the language packs installed for that engine, and the device firmware. TwinAI displays the voices Android actually reports; it must not promise a voice name that the device does not provide.

To add more options, install or enable another Android-compatible TTS engine and its Russian voice data, then open **TwinAI Hub → Голос Твина → Установить другие голоса Android** (or Android Settings → Text-to-speech output). Reopen the Hub and tap **Обновить**.

RHVoice and Google's speech services are examples of engines users may encounter, but their Russian voice catalogs, availability, and offline behavior vary by version and device. Network-required voices are labelled as requiring internet; offline voices are preferred in automatic selection.

## Fallback behavior

- A saved voice is used only while it is still installed and available for Russian.
- If it disappears or cannot be applied, TwinAI falls back to the best available Russian voice from the active engine.
- If the engine reports no Russian voices, TwinAI leaves Android's language fallback in place and reports that Russian TTS is unavailable. Install a Russian voice pack or select another engine in Android settings.
- Voice gender is not guaranteed by a provider's internal voice identifier. Any gender hint shown by TwinAI is a best-effort label derived from the identifier, not verified metadata.

## Validation still required

The selector's pure JVM tests cover language filtering, offline-first ordering, saved-choice fallback, and unknown voice identifiers. Android compilation, Compose rendering, actual playback, voice-pack installation, and OPPO/Android 13 behavior must still pass CI and physical-device checks before release.
