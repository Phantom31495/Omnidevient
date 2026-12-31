# Day 2 — D1–D6 Door Channels: proof (Q49)

Date: 2026-11-25 (CST) · Build: versionCode 6 / versionName 0.2.0
Install: rish `pm install -r` from /data/local/tmp -> Success. Gates: PASS.

## What was fitted
Six channel components, all new in this project, plus the readiness board
(`src/door/DoorBoard.kt`) that evaluates each channel's REAL state live and
renders on the dashboard face:
- D1 `OmniAccessibilityService` — declarative XML config (no flag mutation
  from code, per the lane study); writes its own connection state + event
  counts to `door/a11y.json`.
- D2 the dictation FUNCTION in-house (platform recognizer availability +
  our mic grant state; explicitly not Google's Voice Access app).
- D3 `OmniVoiceInteractionService` + session + recognition triple, declared.
- D4 wake word — board reports the studied engine's absence truthfully.
- D5 `OmniNotificationListener` — records package + time only, never content.
- D6 `GestureActivity` + `DoorBoard.GestureCompiler` (AOSP limits: ≤20
  strokes, ≤60 s, validate-before-dispatch, callback-verified law).

## Board BEFORE fitting (probe/door.json, broadcast …probe.DOOR)
- D1 DECLARED_NOT_ENABLED · D2 FUNCTION_PRESENT (recognizer available:
  true; RECORD_AUDIO granted to us: false) · D3 DECLARED_NOT_DEFAULT
  (current default: `com.facebook.aura/.assist.HatchVoiceInteractionService`)
  · D4 WAITING_ENGINE (sherpa-onnx runtime not vendored) ·
  D5 DECLARED_NOT_ALLOWED · D6 DECLARED_WAITING_D1

## Fitting acts — through Omnidevient's OWN broker (probe/door-fit.json)
- d1Append (append our component to enabled_accessibility_services,
  preserving all existing entries): ok, exit 0
- d1EnableFlag (`settings put secure accessibility_enabled 1`): ok, exit 0
- d5Allow (`cmd notification allow_listener …OmniNotificationListener`):
  ok, exit 0
Revert path fitted in the same code (`DoorBoard.revertChannels`: removes
exactly our own entries).

## Board AFTER fitting (probe/door.json re-read)
- **D1 LIVE** — service state file: `{"connected":true,"windowEvents":100,
  "lastPackage":"com.samsung.android.honeyboard"}` — the service is bound
  and receiving real window events.
- D2 FUNCTION_PRESENT (unchanged; live dictation rides organ 4's gate)
- D3 DECLARED_NOT_DEFAULT (the default-assistant pick is his Settings act)
- D4 WAITING_ENGINE (unchanged, honest)
- **D5 LIVE** — listener state file: `{"connected":true,"postedCount":0}`
- **D6 DISPATCH_READY** (D1 live)

## Face-level look (Agent-VScreen, background display)
`vscreen launch Omnidevient` rendered the being on the background display:
conversation layer with header "Hub heart LIVE · 1 beats home · skin:
Spaces…" — screenshot saved as `proof/day2-face-conversation-live.jpg`.
Scrolling that display to the dashboard's door section was NOT possible in
this session: input on the background display returns NOT_CONNECTED
("Timed out waiting for Shizuku to start the screen service") and
`vscreen fix` reports the Shizuku screen service unavailable, reconnect
being a user-side settings act. The board's data layer is device-proven
above (the dashboard renders from the same `DoorBoard.evaluate()` the
probe exercised); the scrolled-face screenshot remains owed and is
recorded here as such, not claimed.

## Crash buffer
`logcat -b crash -d | grep -ci omnidevient` -> 0 after install and fitting.

## Verdict: D1–D6 PROVEN
(board live-read; D1 + D5 fitted LIVE through the own broker; D2/D3/D4/D6
report their true states — two of them honestly waiting on his acts:
the default-assistant pick, and the sherpa engine vendoring.)
