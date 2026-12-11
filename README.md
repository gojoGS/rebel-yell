# Rebel Yell

Android-first dictation bubble in the spirit of Wispr Flow, backed by **Soniox STT v6** instead of a proprietary model. Focus a text field, tap the bubble, speak, tap again — the transcript is inserted at the cursor.

This is an MVP scaffold. It builds, runs, and inserts transcripts end to end on an API 34 emulator. It has not been battle-tested across OEMs and apps.

## How it works

```
text field focus
      │
      ▼
DictationAccessibilityService ── shows ──► BubbleView (TYPE_ACCESSIBILITY_OVERLAY)
      │                                          │ tap
      │                                          ▼
      │                                  DictationService (foreground, microphone)
      │                                          │
      │                                   PcmRecorder 16 kHz mono PCM16
      │                                          │
      │                                          ▼
      │                              Soniox wss://stt-rt.soniox.com
      │                                          │ final tokens
      ▼                                          ▼
insert at cursor (ACTION_PASTE, then ACTION_SET_TEXT fallback)
```

- **Bubble**: draggable 56 dp circle, snaps to the nearest edge, sits just above the keyboard, red while recording, amber while connecting/finalizing.
- **Detection**: only editable, non-password fields outside Rebel Yell; the bubble hides when focus moves away.
- **Insertion**: tries clipboard + `ACTION_PASTE` first (preserves undo/composition), then falls back to `ACTION_SET_TEXT` + `ACTION_SET_SELECTION`.
- **Errors**: a failed session sends a "Dictation failed" notification, because Android suppresses toasts from apps without notifications enabled.
- **Audio**: `VOICE_RECOGNITION` source with `MIC` fallback, 100 ms chunks, `pcm_s16le` at 16 kHz.
- **Soniox**: `stt-rt-v6`, endpoint detection off (a pause is the user thinking; the segment ends on `finalize` at stop), `language_hints`, optional `context.terms` from the dictionary, `finalize` followed by the empty text frame on stop.
- **Smart dictation** (optional): after Soniox finalizes, the transcript goes to `gemini-3.5-flash-lite` to remove fillers, stutters and self-corrections. If cleanup fails, the raw transcript is inserted. The idle bubble turns peach while this mode is on.

## Requirements

- Android 8.0+ (API 26), target/compile SDK 36.
- A Soniox API key from <https://console.soniox.com>.
- Accessibility service, microphone, and notification permissions.

## Build and install

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On Windows use `gradlew.bat`.

## Local tokens

Put `soniox.token=<key>` and, for smart dictation, `gemini.token=<key>` in `local.properties` (git-ignored). Debug builds bake them into `BuildConfig.SONIOX_TOKEN` and `BuildConfig.GEMINI_TOKEN` and prefill the setup screen, so a personal build works without pasting the keys. Release builds are unaffected and leave the fields empty.

## First run

The app opens on a three-step onboarding flow and stays locked until every step is done:

1. **Accessibility service** — Android only lets the user enable it, so the flow deep-links to Settings. Returning to the app re-checks it.
2. **Microphone** — runtime permission. If it was denied twice, the step points at app settings instead of a prompt that no longer appears.
3. **Notifications** — runtime permission on Android 13+; required for the recording indicator and error notifications.

After the last step, **Start dictating** unlocks the setup screen. The bubble does not appear and dictation does not start until accessibility, microphone, and notifications are all granted; revoking any of them brings onboarding back at the missing step.

Then paste the Soniox API key, choose one or more dictation languages (Hungarian is the default), and tap **Save settings**. For smart dictation, enable the toggle and paste a Gemini API key. Open any app with a text field, focus it, and tap the bubble.

Long-press the bubble to toggle smart dictation. Drag it anywhere; it snaps to the side.

## Project layout

```
app/src/main/java/com/rebelyell/
  MainActivity.kt                 onboarding gate + setup screen + permissions
  ui/OnboardingScreen.kt          three-step permission flow
  ui/SetupScreen.kt               settings and permission status
  ui/Theme.kt                     Compose theme
  audio/PcmRecorder.kt            AudioRecord → 100 ms PCM chunks
  soniox/SonioxRealtimeClient.kt  WebSocket config, audio, token assembly
  gemini/GeminiCleanupClient.kt   Gemini Flash-Lite transcript cleanup
  service/DictationService.kt     foreground recording service
  service/DictationAccessibilityService.kt  focus detection, bubble, insertion
  service/DictationBus.kt         in-process state/transcript bridge
  overlay/BubbleView.kt           draggable overlay bubble
  settings/                       prefs, language list, permission checks
```

## Known limitations

- **API keys in the client.** The keys live in app-private `SharedPreferences` (or `BuildConfig` in debug builds) and are sent directly to Soniox and Google. Before shipping, put a backend proxy in front of both providers and authenticate users against that.
- **Background microphone starts.** Android 14+ may reject a microphone foreground service started from the background. The code catches this and tells the user to open the app; some OEMs are stricter.
- **Clipboard paste.** Android 13+ may show a clipboard preview when the transcript is inserted. Some apps block `ACTION_PASTE`; the `ACTION_SET_TEXT` fallback can disturb IME composition and undo history.
- **Smart dictation is text-only.** Gemini cleans the transcript after Soniox returns it, so it cannot fix a misheard name. It also adds a Gemini request and a short delay after you stop; turn the toggle off for verbatim dictation.
- **No partial transcript UI.** Partials are tracked in `DictationBus.partial` but the bubble only shows state, not live text.
- **Language handling.** One language per session, chosen in settings. No auto-detect, code-switching, translation, or diarization UI yet.
- **Audio routing.** Bluetooth headsets and wired mics use whatever `AudioRecord` picks by default; no explicit SCO routing.
- **Accessibility policy.** Google Play requires a declared, legitimate accessibility use. Review the policy before publishing a build that uses `BIND_ACCESSIBILITY_SERVICE`.
- **Testing.** No automated tests yet, and only a debug build has been produced.
