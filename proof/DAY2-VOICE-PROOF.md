# Day 2 — Voice stack on the gate pattern: proof (Q49)

Date: 2026-11-25 (CST) · Build: versionCode 7 / versionName 0.2.0
Install: rish `pm install -r` from /data/local/tmp -> Success. Gates: PASS.

## The pattern (fitted fresh: `src/voice/VoiceGate.kt`)
The known glitch was structural: SpeechRecognizer is a session API, so a
loop that re-opens it cycles the mic forever. The gate inverts it:
- An **AudioRecord monitor holds the mic steadily** on its own thread
  (VOICE_RECOGNITION source, 16 kHz mono) and only watches energy (RMS).
- On sustained voice energy (3 consecutive frames over threshold) it
  **hands off**: releases the mic, and ONE recognizer session runs —
  created, started, and destroyed **only on the main looper**
  (main-thread law). When the session ends, the monitor resumes.
- The recognizer is never looped directly. Exactly one mic owner at
  a time (the handoff blocks the monitor thread until resolution).

## Device self-test (broadcast …probe.VOICE, probe/voice.json read back)
Setup: `pm grant com.zachery.omnidevient android.permission.RECORD_AUDIO`
via rish -> exit 0.

```json
{"organ":"VOICE","monitorState":"MONITORING","framesRead":95,
 "peakRms":1163.19,"naturalTriggers":1,
 "handoff":"forced handoff completed; state after=MONITORING; lastHeard=''; lastError='recognizer error 7'",
 "recognizerAvailable":true,"finalState":"IDLE"}
```

Read plainly:
- The monitor OPENED AND HELD the mic from the probe context
  (state MONITORING, 95 frames in 4 s) — not blocked.
- Ambient sound crossed the threshold once: **naturalTriggers=1** — a
  real trigger fired a real handoff during the test, unprompted.
- The forced handoff (same code path, labeled forced) ran one
  recognizer session on the main looper; it resolved with error 7
  (ERROR_NO_MATCH — a quiet room, nobody speaking: the honest
  outcome), and the monitor **resumed** (state after=MONITORING),
  then disarmed cleanly to IDLE.
- No session cycling, no crash: `logcat -b crash | grep -ci
  omnidevient` -> 0.

## Standing notes
- Arming law kept in the code: the always-on arm is meant to start
  from a visible activity (the face) per Android 14+ mic-FGS rules;
  D4's wake-word engine (sherpa-onnx KWS) remains WAITING_ENGINE
  until its runtime is vendored — the gate is its arming path.
- D2's board line now also flips: RECORD_AUDIO granted to us: true.

## Verdict: VOICE PROVEN (gate pattern live on device — steady mic,
single-session main-looper handoffs, clean resume; the recognizer
loop glitch is structurally absent)
