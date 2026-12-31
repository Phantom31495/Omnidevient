# SENSE RADIAL — PROOF — Omnidevient v2.7.0 (270), 2026-12-02

On-device evidence only (his 11:47 rule): `probe/sense.json` on the
phone, mirrored at `proof/sense-v270.json`; PROOF-LEDGER.json
regenerated ON THE PHONE (versionName 2.7.0, sense entry present).

**SENSE probe: allOk=true, 11/11 steps.**

| Step | Verdict | Evidence (from the probe JSON) |
|---|---|---|
| overlayAttached | PASS | TYPE_ACCESSIBILITY_OVERLAY window live on the accessibility service |
| radialRings | PASS | inner=4 senses; middle=8 usage-ordered shortcuts; outer=5 categories; intents=17; codeLibrary=120 entries (catalogue + 100 chains + snippets) |
| firePerRing | PASS | inner look: foreground=com.zachery.omnidevient, elements=75, fusion=AGREE, labels read; middle 'Battery chain': ran end-to-end, readbacks verified; outer libraries resolve |
| macroEndToEnd | PASS | macro saved (readback 2 steps), ran end-to-end: launch Omni ok, wait ok |
| scriptRun | PASS | shell script: exit=0 with output `sense-script-ok`; failing script honestly reported exit=3 with its output |
| intentWithExtras | PASS | ACTION_WEB_SEARCH fired with the EDITED extra `query=sense probe edited extra`; resumed-activity readback returned |
| codeLibraryRun | PASS | 'Uptime + load' entry ran on the broker rung: real uptime/load output |
| forgeConfigCycle | PASS | size 56 → 64 (readback) → restored 56; opacity 0.92 → 0.75 → 0.92 |
| spotPersistence | PASS | spot (123,456,left) saved; fresh attach-time config read returns it; original spot restored |
| usageLearning | PASS | a fire counted on-device in usage.json (0 → 1); learned entries untouched; erase read back empty |
| askFirstGate | PASS | macro with an unapproved shell step parked as ASK FIRST — nothing ran |

**Regression posture (the v2.6.0 lane's suite, re-fired on 2.7.0):**
BRAIN allOk=true (llama.cpp NPU runtime up) · SPLITBRAIN allOk=true ·
CONVO allOk=true · CHAINS allOk=true (25/25 class run) · FORGE
allOk=true · E2 attachedGranted=true, broker uid 2000. Crash buffer:
no Omnidevient entries after the 06:57 install (the one FATAL in the
buffer is the Android `monkey` tool itself at 06:07, pre-install).

**Build record:** v2.6.0's 06:31 phone build was queried first —
its log ends mid-kotlinc, no dex, no APK, no process: it never
completed, nothing was blind-restarted. Sense was folded into a
fresh build as **v2.7.0 (270)** on top of the 2.6.0 sources.
sha256 `fe1dc48b9d2c5b50c7b46e1e053e6bd687c221ed5a3116d6f4afb526979c0fd7`.
Phone-side dex sweep failed on a `dexdump` exec-format error
(environment); the same sweep ran clean as part of the VM
apk-build-gate. VM gates: apk-preflight PASS; apk-build-gate GATE
PASS (12,483 classes, 19 components, reference sweep clean).
Install: `pm install -r` from /data/local/tmp → Success first
attempt; dumpsys readback versionName=2.7.0 / versionCode=270.

**Held / not claimed:**
- The radial's *visual* interaction (drag, snap animation, swipe-out
  release) is proven at the window level (overlay attached, rings
  built, fires route through the same SenseActions the probe drove)
  but has not yet been exercised by Zachary's own thumb — that is
  his first-use check, not a probe claim.
- Macro *recording* from live taps is wired (accessibility click /
  foreground events → steps while recording) and the macro library
  round-trip is proven; a full record-a-real-flow-then-replay cycle
  awaits his first recorded macro.
- ZA's Sense pill untouched, as ordered. Crown untouched (ZA
  v3.10.1 remains Device Owner). Q3 weights, Q23/H4 untouched.
