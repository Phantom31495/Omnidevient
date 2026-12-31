# FULL RELEASE — VOICE GATE FULL-MINUTE PROOF (owed item 2, closed)

Build under test: **v1.0.0 (versionCode 100)** on the S24.
Probe: ACTION_VOICE60 → VoiceGate.runMinuteProof() — the gate armed
in dev mode for a full minute, sampled every 5 seconds, NO forced
handoff (the Day-2 short test forced one; this proof lets the gate
live its real life). Raw JSON filed beside this note:
proof/voice60-v1.0.0.json. Run: 2026-11-29 ~00:21 CST.

## Result — PASS
- **durationMs = 61,505** — a true full minute of live voice.
- **framesTotal = 1,376; frames advanced at every single sample**
  (31 → 156 → 281 → 406 → 531 → 656 → 781 → 906 → 1031 → 1108 →
  1200 → 1251 → 1376). continuityOk = true, allSamplesLive = true.
  The mic stream never stalled, never strobed: one continuous
  monitor holding the microphone for the whole minute.
- **The gate also did its job unprompted:** at ~43 s, room sound
  crossed the trigger threshold (triggers 0 → 1 → 2), control
  handed to the recognizer (state LISTENING at t=46 and t=51),
  the recognizer reported error 7 (ERROR_NO_MATCH — nothing
  intelligible was said in a quiet room, the correct outcome),
  and control returned to MONITORING with frames still advancing.
  handoffs = 2 (out and back), exactly the designed cycle.
- **peakRms = 3826.7** — real acoustic energy measured: a live mic
  in a real room, not a dead stream.
- **finalState = IDLE** — the probe disarmed the gate at the end
  of the minute; the microphone is released. Mic discipline held:
  open only for the proof minute, RMS levels only — the gate
  stores and sends no audio, by design (VoiceGate.kt read in
  full during the release; frames are RMS numbers, nothing else).

This closes owed item 2 from the release order: the mic change is
installed (it ships in v1.0.0) and one full minute of live voice
in dev mode is proven with the mic held open and no strobe,
evidenced above.
