# Brain + Redesign — on-device proof (2026-12-02, S24 SM-S921U)

**Shipped: Omnidevient v2.5.1 (versionCode 251), phone-built, installed.**
Gates on the pulled phone-built APKs: apk-preflight PASS, apk-build-gate
PASS (both 2.5.0 and 2.5.1). The phone build's own last stage still fails
on the known x86-64 dexdump in the phone's build-tools (Exec format
error) — the sweep runs in the VM gate instead, same as v0.5.0.

## BRAIN probe (in-app, v2.5.0) — allOk: true
- serverUp: UP — 2 model(s) on this phone: qwen2.5-coder:1.5b, qwen3-vl:4b
- answerCheck: model=qwen2.5-coder:1.5b, **evalTps=8.6 measured in-app**,
  totalMs=21004, answer exactly "ONLINE"
- plannerRoutesToBrain: an unknown question was answered by the brain
  through the Planner. The model proposed a fanciful DO: line ("Look up
  at the night sky…"); the Planner refused it (not an organ command) and
  said so plainly — the delegation guard working as designed.

## Regressions on the new build
- E2 (v2.5.0 and re-read on v2.5.1): binderPresent, alive,
  attachedGranted=true, serverUid=2000, id exec exit 0.
- VOICEACT (v2.5.0): allOk=true — actCommand, askFirstParks,
  askCancelDrops, and the rewritten unknownHonest step (brain answer or
  plain nothing-done; his phrase is never quoted back).
- Crash buffer after all runs: 0 omnidevient entries.

## Face (screenshots in proof/)
- face-talk-v250.png — Talk with the live prospect strip (storage 13%
  free → cache-trim card at top; night-mode and grayscale switches with
  current + suggested states). Also exposed the unbounded-strip layout
  defect fixed in 2.5.1.
- face-talk-v251.png — Talk on 2.5.1: input row, SEND and SPEAK visible;
  screen-timeout slider prospect pre-filled at its current value.
- Hands on 2.5.1 (screenshot reviewed in session): Brain section live —
  "UP — 2 model(s)", wake/re-check button, brain on/off checkbox, model
  spinner populated from the server's own list; workbench doors below.

## Held / open, honestly
- qwen3-vl:4b benchmark runs: not completed (leg reaped mid-bench; the
  model is excluded as default on size anyway — 3.34 GB beside a 2.2 GB
  free-RAM working set — and stays selectable in the picker).
- Zachary took the phone over during the final screenshot pass and
  opened the Call screen himself — screen driving stopped at that
  point, per his standing rule. His hands-on use is the acceptance
  test now running.
- The brain answers at ~5–9 tok/s under load on this phone: fine for
  short answers and intent routing, slow for essays. The model picker
  is his lever; a faster runtime (LiteRT-LM/Gemma or llama.cpp Hexagon)
  remains a benchmark-first future step, not a claim made tonight.
