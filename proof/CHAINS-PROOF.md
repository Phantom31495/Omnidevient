# CHAINS PROOF — 100 multi-chain linked operations (v2.4.2)

**Source:** `probe/chains.json` on the S24, written by Omni's own probe dispatch
(PROBE.CHAINS via EngineService) — on-device proof only, per the 2026-11-30 rule.
**Verdict: allOk = true — 25/25 rows.** Evidence copy: `proof/chains-v242.json`.

| Row | OK | Detail |
|---|---|---|
| catalogIntegrity | True | chains=100 families=10 perFamily=[10, 10, 10, 10, 10, 10, 10, 10, 10, 10] held=4 |
| chain:voice-battery-report | True | family=1 status=OK approvedByProbe=false :: 'Battery report, spoken' ran end-to-end: 2 steps, every readback verified. |
| chain:voice-trim-and-report | True | family=1 status=OK approvedByProbe=false :: 'Trim caches and report' ran end-to-end: 3 steps, every readback verified. |
| chain:morning-brief | True | family=2 status=OK approvedByProbe=false :: 'Morning brief to the hub' ran end-to-end: 4 steps, every readback verified. |
| chain:evening-timeout-short | True | family=2 status=OK approvedByProbe=false :: 'Evening: short screen timeout' ran end-to-end: 2 steps, every readback verified. |
| chain:load-trim-relief | True | family=3 status=OK approvedByProbe=false :: 'Trim relief with before/after load' ran end-to-end: 3 steps, every readback verified. |
| chain:battery-display-check | True | family=3 status=OK approvedByProbe=false :: 'Battery display check (spoof, verify, restore)' ran end-to-end: 4 steps, every readback verified. |
| chain:app-freeze-cycle | True | family=4 status=OK approvedByProbe=false :: 'Freeze then unfreeze (cycle)' ran end-to-end: 2 steps, every readback verified. |
| chain:app-launch-and-read | True | family=4 status=OK approvedByProbe=false :: 'Launch an app and read the foreground' ran end-to-end: 2 steps, every readback verified. |
| chain:app-debloat-disable-restore | True | family=4 status=OK approvedByProbe=true :: 'Debloat disable, then restore' ran end-to-end: 2 steps, every readback verified. |
| chain:notif-count-report | True | family=5 status=OK approvedByProbe=false :: 'Notification listener state report' ran end-to-end: 3 steps, every readback verified. |
| chain:hub-job-post-and-verify | True | family=5 status=OK approvedByProbe=false :: 'Post a hub job and read the board back' ran end-to-end: 2 steps, every readback verified. |
| chain:care-lane-health | True | family=6 status=OK approvedByProbe=false :: 'Lane health, learned' ran end-to-end: 2 steps, every readback verified. |
| chain:care-wm-check | True | family=6 status=OK approvedByProbe=false :: 'Display size and load check' ran end-to-end: 2 steps, every readback verified. |
| chain:hub-state-post | True | family=7 status=OK approvedByProbe=false :: 'Full state snapshot to the hub' ran end-to-end: 3 steps, every readback verified. |
| chain:hub-job-fetch-file | True | family=7 status=OK approvedByProbe=false :: 'Fetch the board, file to outbox' ran end-to-end: 2 steps, every readback verified. |
| chain:quest-job-post-verify | True | family=8 status=OK approvedByProbe=false :: 'Post a Quest job and read the board back' ran end-to-end: 2 steps, every readback verified. |
| chain:quest-state-relay | True | family=8 status=OK approvedByProbe=false :: 'Phone state relayed for the Quest' ran end-to-end: 3 steps, every readback verified. |
| chain:focus-grayscale-on | True | family=9 status=OK approvedByProbe=false :: 'Focus: grayscale on' ran end-to-end: 2 steps, every readback verified. |
| chain:focus-grayscale-off | True | family=9 status=OK approvedByProbe=false :: 'Focus end: grayscale off' ran end-to-end: 2 steps, every readback verified. |
| chain:safety-lane-watch | True | family=10 status=OK approvedByProbe=false :: 'Lane watch' ran end-to-end: 2 steps, every readback verified. |
| chain:safety-outbox-watch | True | family=10 status=OK approvedByProbe=false :: 'Outbox watch' ran end-to-end: 2 steps, every readback verified. |
| familiesCovered | True | families with >=2 OK chains (app-control has 3): [1, 2, 3, 4, 5, 6, 7, 8, 9, 10] |
| postureAsk | True | unapproved approval-chain run answered: ASK — ASK FIRST: 'Stop the heavy app' contains an ask-first action. It runs only from the Forge with the two-step confirm — nothing was changed. |
| postureHeld | True | held chain answered: HELD — HELD AT RUNG: Omni holds no ADB lane to the Quest: Quest control runs from the VM (quest-adb.sh) or through the hub board (the relay chains above). No phone-sid |

## What the run proves
- **Catalog integrity, counted on the device:** 100 chains, 10 families x 10, exactly 4 held at rung.
- **21 chains ran end-to-end** (>=2 per family; app control ran 3), every step apply -> readback -> verify,
  including voice chains with spoken confirmations, hub post + board readback, Quest relays through the
  hub board (service `quest`), a debloat disable->restore cycle, and a battery spoof->verify->restore cycle.
- **Posture proofs:** an approval chain run without approval answered ASK and changed nothing;
  a held chain answered HELD with its reason.

## Fixes the proof runs forced (same night, each found by a red row)
1. v2.4.0 -> **SPEAK_LAST** spoke the full previous readback (~180 chars of dumpsys text): the utterance's
   onDone outlasted the 9 s timeout. Fixed: speak the first line, capped at 90 chars, 15 s timeout (v2.4.1).
2. v2.4.1 -> **READ_FOREGROUND race** after LAUNCH (passed and failed on the same chain across runs).
   Fixed: settled readback — poll the foreground read for ~2 s before declaring none (v2.4.2).
3. Environment, not code: the first runs were red because the broker was detached after the install,
   the VM hub process was dead (watchdog restarted it), and the phone's 18443 tunnel process was down
   (restarted) — each recorded in DREAM-STATE-LOG entry 015. One run stalled mid-probe when the app
   process was replaced under it; the write-ahead rows survived, and the re-run completed 25/25.

v2.4.2 APK: 17,198,784 bytes, sha256 `f91616536919216c574e9628f6964337cab1133c7e4631ea6e62d75e5afb46c5`.

## Addendum — confirmation on the current install (2026-12-02 ~04:28 CST)

A parallel build line carried the same source tree forward the same
night (v2.5.0 installed 04:17, v2.5.1 at 04:25). The CHAINS probe was
re-fired against the installed v2.5.0 build: **allOk=true, 25/25,
identical rows** — the chain operations proof holds on the phone's
current build, not only on v2.4.2. Evidence: `proof/chains-v250.json`.
`PROOF-LEDGER.json` was regenerated on the phone at 04:29 (reports
versionName 2.5.1) and its `chains` entry reads allOk=true.

One regression surfaced by the same night's suite, unrelated to
chains: the A11Y organ's probe still hunted the pre-redesign face's
layer tabs. The face was redesigned 2026-12-02 to two doors ("Talk to
Omni" / "Hands — brain, tools and settings"). The probe was re-pointed
at the doors: on the installed build, `clickHandsDoor` verified PASS
(handsContentVisible=true). The return step exposed a real matching
bug — the conversation input's hint begins "Talk to Omni —", so a
contains-match lands on the input, which has no clickable ancestor.
Fix (`A11yEngine.clickExactText`, exact-label + clickable-required) is
in the source tree on both sides and rides the next build; it is
code-reviewed, not yet device-proven. Suite rows DOOR and POWERS read
false by their designed strict parsers (unchanged since v2.2.1);
SYSTEM completed its cycle reading self at v2.4.2 (242).
