# Omnidevient — completion report, 2026-11-30 (coordinator fdbef36f)

## Studied
`STUDY-DATABASE-COMPONENTS-2026-11-30.md` — full study map (module → exact files) and
Meant-vs-Real for the data layer, plus addenda for every added workstream (glass UI,
catalogue, voice/resource, call/video, brain/resilience/learning/harness, supervision).
Headline: Omni has no SQL database by design — JSONL outbox (64 KB write-ahead segments),
single-JSON snapshots, per-organ JSON evidence files, SharedPreferences, volatile state.
Divergences fixed: HubClient's stale hardcoded version (now read from PackageManager);
the SYSTEM probe's in-memory evidence (now flushed after every step); the Powers tattoo
claiming "System manager PROVEN" while its proof was FAIL (corrected on evidence).

## Probe verdicts (on-device evidence only, per the 2026-11-30 binding adjustment)
Main-chat run (read from its proof files, not re-run): A11Y PASS · FOLD PASS ·
regressions (E2/DOOR/DASH/POWERS) PASS · SYSTEM FAIL on v2.0.0 · CROWN status PASS.
This run, on v2.1.0: **SYSTEM PASS 7/7** (proof/DREAM-SYSTEM-PROOF-v210-UPDATE.md),
A11Y 5/5 PASS, FOLD ok, E2 ok, DASH ok, POWERS 11 rows ok.
v2.2.0 (evidence read after the lane returned): VOICEACT PASS · CALL PASS ·
HEALTH PASS · VIDEO PASS · XAPP FAIL (class-name target) · RESOURCE FAIL
(pm disable platform-refused). Both defects fixed in **v2.2.1**, whose on-device
SUITE reads: E2 PASS · DASH PASS · A11Y PASS · XAPP PASS · FOLD PASS ·
RESOURCE PASS · VOICEACT PASS · CALL PASS · HEALTH PASS · CROWN status PASS ·
SYSTEM PASS — DOOR in designed states (D4 sherpa held, D3 his pick), POWERS all
PROVEN / PROVEN WITH LIMITS except the two by-design holds (H4 real-display,
Crown). Crash verdict: not instrumented on-device; no VM-side crash proof was
run under the binding adjustment (stated plainly, not substituted).

## Crown / deprecation verdict: HELD — proof gate met, platform-blocked
Every probe passed (v2.1.0 set), so the entry-003 sequence was attempted: Omni set as
active admin OK; removing Ziggster Assist's admin refused by the platform —
`SecurityException: Attempt to remove non-test admin`. Device Owner is unchanged:
Ziggster Assist v3.9.2, acting. The only remaining transfer route is a Ziggster Assist
build calling `transferOwnership` itself — a separate commission on the crown holder.
The phone was never left without a working Device Owner app.

## Built and improved
- **v2.1.0 (210)** — in-app feedback panel per FEEDBACK-WHILE-TESTING.md (face entry +
  SYSTEM-layer panel, part/kind/rating/words, outbox-backed, copy-all; no new
  permissions); SYSTEM-probe redesign; HubClient version fix. Phone-built; VM gates
  PASS; installed; proven on device (above).
- **v2.2.0 (220)** — liquid-glass face (framework-only gradients/translucency, 56dp
  tabs, readable sizes, rejected card-stack stays rejected); command catalogue
  (10 detailed commands: details + rung + readback, shell and CLI/API routes);
  cross-app element/input engine controls (node actions only — hands_real_word
  unset, Q23/H4 untouched); voice actions (catalogue-routed, ASK-first on
  irreversible, Q3 weights untouched — shipped defaults are OPERATOR defaults under
  Zachary's delegation); resource/load manager (live gauges + verified app-control
  manipulations); call mode (two-stage endpointing shape, barge-in) + live video
  chat (Camera2 sampled frames → OCR verdicts to outbox, nothing stored);
  brain/planner (known steps execute locally, unknown steps post to the hub job
  board under the shared contract); learned-flow memory (reviewable/erasable on
  the face); lane health + failure-only hub telemetry; SUITE probe harness +
  `tools/run-all-probes.sh`; supervision tools (ladder, leg watchdog + death
  ledger); on-device proof-ledger generator; Termux:Boot verified installed with
  a full-logging boot script. Phone-built; VM build gates PASS (preflight +
  build-gate, 12,258 classes); installed successfully; CAMERA granted.
  Cleanup: HubClient dead version constant removed; stale "being paused" face copy
  removed; no unbound controls shipped (face law).

## Still open — exact blockers
1. **Agent-VScreen route** — recorded ROUTE_DOWN by the leg watchdog (MCP not
   answering); rish/SSH rungs served. Its phone-side service likely needs
   re-opening on the phone. Not blocking: the ladder served via rish.
2. **Crown transfer** — needs a Ziggster Assist build with transferOwnership
   (Zachary's separate word; it is the crown holder's own code change).
3. **On-device LLM runtime** — not integrated; the study's rule is benchmark the
   prebuilt llama.cpp Snapdragon binary on the S24 first. Brain depth today
   routes to the hub job board (contract live in code).
4. **sherpa-onnx ASR** — held; the platform recognizer is the proven leg
   (full-minute voice hold proven on v1.0.2). Call-mode live proof held with #1.
5. **Termux:Boot resurrection** — installed + scripted + opened once; unproven
   until an actual reboot.
6. **Self-start leg first pairing** — code entry on the phone is Zachary's only.
8. **Q3 response-mode weights** — untouched; await Zachary's voice deep-dive.
   Q23/H4 and the root rung — not opened (his doors).
