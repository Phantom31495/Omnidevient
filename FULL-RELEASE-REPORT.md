# OMNIDEVIENT — FULL RELEASE REPORT

**Shipped: v1.0.2 (versionCode 102)** — installed on the S24 and
verified live, 2026-11-29 ~01:35 CST.
APK: `build/omnidevient-v1.0.2.apk` (17,049,901 bytes), built ON
THE PHONE (Termux kotlinc/d8/aapt2/apksigner; android.jar and the
d8 jar staged md5-verified from the VM's build-tools 35).
Gates on the shipped APK: apk-preflight PASS · apk-build-gate
GATE PASS · dex reference sweep PASS (0 missing).
The release line ran v0.5.0 → v0.5.1 → v1.0.0 → v1.0.1 → v1.0.2;
each delta and its reason is in FULL-RELEASE-LOG.md (entries
001–014), which was written as the work happened, per his order.
**Crash buffer for the entire release: 0 omnidevient entries.**

## The three owed items — all closed
1. **Master shutoff LIVE PRESS TEST — PASS.**
   proof/FULL-RELEASE-SHUTOFF-PROOF.md. Pressed on the real face:
   engine stopped, process ended, hub heart froze (103.6 s stale
   vs a 30 s interval), keyboard setting identical before/after,
   relaunch restored the being (heart beating, typed line
   answered). The broker survives by design (separate shell
   process) — stated in the proof, not hidden.
2. **Voice gate full minute — PASS.**
   proof/FULL-RELEASE-VOICE60-PROOF.md (+ voice60-v1.0.0.json).
   61,505 ms live, 1,376 frames advancing at every sample, two
   natural handoffs out and back, mic released at the end
   (finalState IDLE). RMS only; no audio stored or sent.
3. **Broker verification — CONFIRMED LIVE**, repeatedly: on the
   shipped build, E2 probe reports binder present, alive,
   attachedGranted, server pid 12521, **uid 2000**, exec exit 0.

## Per stage (design synthesis Part 7 build order)
- **Phase 0–1 (skeleton, hub heart, job board face): PROVEN.**
  Heart verified from the hub's own registry (node `omnidevient`
  last_seen seconds old at final check) and on the face ("Hub
  heart LIVE · 6 beats home"). Jobs board rendered live hub data
  on the release build (proof/face-final2.png).
- **Phase 2 (organs): PROVEN on the shipped build.** E3 authority
  (13 steps OK, 3 WAITING_CROWN — the crown rungs, honest by
  design) · E2 broker (above) · Door D1–D6 (D1 LIVE after the
  being fitted its own door via DOORFIT; D3 declared-not-default,
  reported not seized) · Voice gate (above) · S1 pipeline
  (weights NOT_SET — by design, awaiting his Q3 voice deep-dive;
  the skeleton classifies and gates exactly as proven Day 2).
- **Phase 3 (hands): PROVEN.** Fused reading re-proven on the
  release line: frames flowing (9,651 on v0.5.1; all four fusion
  cases classifying as designed on v1.0.0). H5 routines and the
  F4 editor re-proven on v1.0.0 (editor ran a real javac build in
  his Termux: OMNI-F4-BUILD-OK). H4 gestures: compiler proven;
  **real-display dispatch remains UNPROVEN by design** — gated
  behind his word for the real screen (Q23).
- **Phase 4 (skin): PROVEN WITH LIMITS, stated plainly.**
  proof/FULL-RELEASE-SKIN-PROOF.md. The F2 registry grew 3 → 21
  rows (6 Q35 pages, 14 writable) and cycles clean on the shipped
  build: **allCyclesOk=true**, including the font-scale row whose
  async-propagation race the sweep caught and v1.0.2 fixed
  (readSettled; his font_scale was restored by hand the moment
  the failure was found). The face sweep, after two oracle fixes
  (wrap accumulation, then column grouping — the face itself was
  never broken), exercised 10 of 34 entries end-to-end on
  v1.0.1, including layer switches and six organ probes fired
  from the face's own buttons; every remaining entry carries its
  reason in sweep.json, and every function behind them is proven
  headlessly. The tattoo (POWERS) republishes 19 powers from the
  device: 15 proven, 3 proven-with-limits, 1 unproven (H4 real
  display, above).
- **Phase 5 (handover): PREPARED, NOT EXECUTED — blocked on his
  word, as designed.** The crown transfer (Device Owner) is his
  alone (Q10/Q13/Q50); Ziggster Assist still holds Device Owner,
  untouched, per the release rules.
- **E1 Brain / E6 Memory: unbuilt, unscheduled** — no phase in
  the design's build order claims them; the conversation layer
  answers with true state and the hub heart is the escalation
  channel. Recorded here so nothing is dressed up.

## Side effects, all restored
The sweep's Paper theme was reverted to his Midnight; the
font_scale its failing cycle left at 0.85 was restored to 0.8
before the fix shipped; the F5 console the sweep opened on the
main display was closed. Final phone state: face up on the
conversation layer, Midnight skin, heart LIVE, broker live,
crash buffer clean.

## What remains owed (his moves, not the build's)
- Q3 response-mode deep-dive → sets the S1 pipeline weights.
- His word → H4 real-display dispatch proof; Phase 5 crown
  transfer (Device Owner) whenever he chooses.
- The broker's NO_ENDPOINT self-start leg stands as Day 2 left
  it: the broker is started by the documented rish route after
  each install; an unattended self-start endpoint was never
  proven and is not claimed.
