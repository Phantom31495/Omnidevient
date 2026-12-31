# OMNIDEVIENT — DREAM STATE LOG

Zachary's order (2026-11-29 05:41 CST), parsed clause by clause:
(1) every debugging/testing/smart-code process and every modification
possible; (2) the entire dream-state design made real (50-answers
brief + design synthesis govern); (3) complete UI/UX remaster;
(4) the reverse-engineering resource base becomes real, working
system management + modification with full resource handover —
settings, apps, permissions, UI and action-intent control through
the broker and the accessibility engine; (5) Ziggster Assist folded
in and the original deprecated, ONLY AFTER the full accessibility
engine is built and proven; (6) system-level operation and control
over UI and action intents is the end state; (7) heartbeat messages
removed from the chat UX (the hub heart keeps beating as a
mechanism; no heartbeat chatter on the face).

This log is written as the work happens: reasoning BEFORE each
significant action, outcome appended after. Entries 001+.

---

## Entry 001 — 2026-11-29 ~05:50 CST — Baseline verification (verify, don't trust)

**Reasoning.** The brief says v1.0.2 shipped and verified; the house
rule is that a starting state is re-verified firsthand before new
work stands on it. The phone link has died repeatedly in the last
24 h, so the route itself is part of the baseline: try Termux SSH
8023, then the 8022 door, then rish — the transport ladder, in
order, and record which rung actually served.

**Outcome.** 8023: connection closed (the known Termux reap).
8022: served — lands in Termux home as u0_a383, rish on PATH.
Firsthand device facts, this run:
- Omnidevient **1.0.2 / versionCode 102** installed; process alive
  (pid 12105); broker process `omnidevient_broker` alive as
  **shell uid 2000** (pid 12521) — the v1.0.2 proofs still hold.
- **Device Owner: com.zachery.ziggyassist /
  .admin.ZiggyAdminReceiver** (dumpsys device_policy, Device Owner
  Type 0). The crown is where the record said it was.
- Omni's accessibility service is **already enabled and bound**:
  `settings get secure enabled_accessibility_services` contains
  `com.zachery.omnidevient/.door.OmniAccessibilityService`;
  dumpsys accessibility lists it under Enabled services with
  capabilities 161 (gestures + window content + screenshot);
  its state file `door/a11y.json` reads connected=true with 8,075
  window events counted. Workstream A therefore starts from a
  BOUND but MINIMAL service (presence + counting only) — the full
  engine is what gets built on top of this binding.

## Entry 002 — Study maps (study-before-code law), per workstream

No module below is written from training memory; each names the
on-disk sources it is coded from.

- **A. Accessibility engine.** Sources: the existing
  `src/door/OmniAccessibilityService.kt` (declarative fitting,
  presence/counting), `src/hands/FusedReader.kt` (the three-leg
  fused read: elements / pixels+OCR / structure — the run-debug
  corpus's binding lesson that the element tree alone is blind on
  canvas/GPU surfaces), `src/hands/Gestures.kt` (AOSP caps ≤20
  strokes / ≤60 s, chunked plans, callback verification —
  accepted ≠ executed), `res/xml/omni_accessibility_config.xml`,
  AGENTS.md 2026-10-21 gauntlet notes (Android 13 restricted
  settings + Android 15 ECM; the enablement walkthrough is part of
  the build), and Ziggster Assist's `src/uicontrol/UiControl.kt` +
  `UiControlCore.kt` (the folded app's own node-action vocabulary:
  find → act → verify).
- **B. UI/UX remaster.** Sources: `src/face/MainActivity.kt` +
  `Themes.kt` (the shipped face and its palette system), the face
  law in MainActivity's own header (every control bound to a real
  function; no dead controls; the rejected card-stack stays
  rejected), the human-centered priorities in AGENTS.md
  (readable sizes, glanceable, touchable targets).
- **C. RE resource handover → system management.** Sources:
  `~/workspace/apk-lab/INTEGRATION-MANIFEST.md`, Ziggster Assist's
  `absorption/absorption-manifest.json` + ABSORPTION-INDEX, the
  goal workspace's INTEGRATION-RESEARCH + PARITY-MAJICIAN-ADBTOOLS
  (the Majician/ADB Tools capability catalog: settings, app
  management, debloat, per-app control), `src/authority/Authority.kt`
  (the rung registry law: apply → readback → revert → validate),
  `src/dashboard/TweakRegistry.kt` (the working settings/appops
  mechanisms, incl. the readSettled lesson), the capability atlas
  (216 services / 147 AppOps / 244 intent actions — lane-e3 study).
- **D. Ziggster Assist fold-in.** Sources: the full tool inventory
  (`files/ziggster-assist-full-tool-inventory-2026-11-18.md`) as the
  checklist, and the live source tree
  `~/workspace/works/projects/ziggy-assist/src/` (admin, automation,
  comms, core, hands, hub, senses, uicontrol, voice) read
  function-by-function as each ledger row is worked.
- **E. Deprecation + Device Owner.** Sources:
  `hidden_files/lane-e3-authority-study.md` (the recorded handover
  mechanism: **DPM transferOwnership**, the platform's own
  crown-passing act, Android P+), Ziggster's
  `DEVICE_OWNER_PROVISIONING.md` (the no-factory-reset discipline
  and refusal classes), `src/admin/ZiggyAdminReceiver.kt` (the
  component shape Omni's receiver mirrors), design synthesis
  Part 5 / Q50 (the original is compressed into documentation and
  marked ignore — preserved, absent as a presence).
- **F. Heartbeat silence.** Sources: grep of every face-visible
  heartbeat string (MainActivity header + conversation replies +
  dashboard heart page + Powers tattoo + EngineService foreground
  notification text). The mechanism (HubClient heartbeat loop,
  BeingState counters) is NOT touched — only its appearance on
  user-facing surfaces.

## Entry 003 — The crown question, researched before it is touched

**Reasoning.** Workstream E is the one irreversible-adjacent act in
this build, so its mechanism gets settled now, not at the end.
Facts established firsthand this run:
- Ziggster Assist's source contains **no transferOwnership call**
  (grep of src/: zero hits). The crown therefore cannot be passed
  by the current owner app as it stands — the platform's preferred
  path is not fitted in the holder.
- The shell `dpm` surface (via rish, uid 2000) offers
  set-device-owner / set-active-admin / remove-active-admin /
  list-owners. set-device-owner while a DO exists is refused by
  design ("device owner is already set" class).
- The removal route (remove-active-admin on the DO component) is
  expected to refuse on retail Samsung ("Admin … is the device
  owner" SecurityException) — a safe, state-preserving refusal.
  If it unexpectedly succeeds, the follow-through is rehearsed
  BEFORE the attempt: Omni's admin component is first validated
  with set-active-admin (harmless, reversible), then
  set-device-owner names Omni immediately, then dumpsys verifies;
  if the Omni call fails, set-device-owner names Ziggster Assist
  back at once.
- **The gate, restated from the commission:** deprecation happens
  ONLY after every folded function is proven in Omni, the
  accessibility engine is proven, AND dumpsys shows Omnidevient
  itself as Device Owner with its admin receiver active. If the
  transfer cannot be completed and verified without a factory
  reset, I stop before deprecating, leave Ziggster Assist
  installed and acting, and report the exact blocker. The phone is
  never left with no working Device Owner app by intent: the only
  state-changing attempt permitted is the rehearsed sequence
  above, whose expected outcome on this device is a clean refusal.

**The Q23 line, recorded.** The accessibility engine's own
verified operation — node-level actions (click a found element,
set text, scroll) and global actions, each verified by re-read —
IS workstream A's sanctioned scope, and its proofs run against
Omnidevient's own face (reversible, self-targeted). H4 coordinate
gesture dispatch on the real display (the D1 dispatchGesture path)
stays behind Zachary's Q23 word: the `hands_real_word` flag is not
set, not touched, and no proof in this build uses it.

## Entry 004 — Build plan and versioning

v1.0.2 → **v2.0.0 (versionCode 200)** ships the dream state.
Intermediate builds (1.1.x) may be used for staged device proofs;
each passes the full gate set (self_review, apk-preflight,
apk-build-gate, dex sweep) and the device smoke across every entry
point (face, service start, heartbeats, accessibility bind, broker
exec) + crash-buffer read before anything is called proven.
Builds run ON THE PHONE via build-phone.sh (Termux toolchain), as
the full release did. New code, in order: A11yEngine (A) →
SystemManager + System layer (C, carrying B's remaster) → admin
receiver + Crown (E prep) → EventOutbox + VersionWatch + SpeakBack
(D folds) → face remaster + heartbeat scrub (B/F) → fold-in ledger
→ smoke → crown attempt (E) → report.

## Entry 005 — 2026-11-29 ~05:54–06:00 CST — v2.0.0 built on the phone, all static gates PASS

**What was written** (each from its entry-002 study map):
- `src/door/A11yEngine.kt` — the full accessibility engine:
  fresh-snapshot element walk (no nodes held across calls),
  find-by-label, click/long-click with clickable-ancestor walk,
  set-text, scroll, global actions — every act verified by a
  re-read signature change and recorded in the outbox. Its probe
  proves itself against Omnidevient's OWN face only.
  `OmniAccessibilityService` extended: foreground changes now emit
  APP_ENTER/APP_EXIT to the outbox (the Ziggy foreground-awareness
  fold). Config XML widened (view-focused/text-changed events,
  flagIncludeNotImportantViews; flagReportViewIds kept).
- `src/system/SystemManager.kt` — the handover made working: app
  inventory/detail, launch, force-stop, enable/disable, silent
  install with version readback, runtime permission grant/revoke
  with checkPermission readback, AppOps set with parse readback,
  settings get/set with settled readback, intent firing (component
  + action/deep link) with resumed-activity verification, and the
  merge-enable of our own accessibility service with the gauntlet
  walkthrough named when the platform holds the bind. Its probe
  cycles everything reversibly on our own package.
- `src/admin/OmniAdminReceiver.kt` + `res/xml/omni_device_admin.xml`
  + `src/system/Crown.kt` — the crown component declared (mirroring
  ZiggyAdminReceiver), crown status as dumpsys fact, a benign
  owner-basics cycle that only runs if we verifiably hold the
  crown, and the owner-only hide/unhide retirement mechanism.
- `src/core/EventOutbox.kt`, `src/system/VersionWatch.kt`,
  `src/voice/SpeakBack.kt` — the three Ziggy folds (outbox,
  version snapshots+diff, TTS speak-back proven by onDone), wired
  into EngineService init and a FOLD probe.
- Face (B): title 24sp, conversation bubbles, 56dp layer tabs with
  the active tab lit, body 15sp / heads 18sp, a sixth SYSTEM layer
  whose every control calls SystemManager/A11yEngine/Crown for
  real. New probe actions A11Y / SYSTEM / FOLD / CROWN registered
  in manifest, receiver, and dispatch (long probes ride the
  engine, per the Day-2 ANR lesson).
- Heartbeat silence (F): header, conversation replies, dashboard
  (heart page → Link page, beat counters removed), steering and
  command labels, the foreground notification, the onboarding
  walk, and the Powers tattoo no longer narrate heartbeats. The
  mechanism — HubClient's loop and BeingState's counters — is
  untouched, exactly as ordered.

**Build outcome.** Three compile errors found and fixed on the
phone kotlinc (a field declaration that didn't land, @Volatile on
a local, palette field names panel/onAccent → surface +
luminance-picked on-accent). Final build: **omnidevient-v2.0.0.apk,
17,080,538 bytes**, compiled and signed ON THE PHONE. Gates on the
pulled APK: **apk-preflight PASS** (arsc/manifest STORED+aligned,
v3 signature verified); **apk-build-gate PASS** (18 manifest
components — the admin receiver is in — 12,169 dex classes,
stdlib canary present, reference sweep clean, elf16k clean).
self_review.py does not cover Kotlin (py/sh only); the Kotlin
gate set is the phone compile + the two APK gates + the dex sweep,
as in the full release, and a manual false-success pass was made
over the new files (no discarded results; catches report, they do
not swallow).

## Entry 007 — 2026-11-29 ~23:59 CST — Feedback while testing (Zachary's order, Omni side chat)

Feedback inputs while testing are now part of the Omni process, same as checkers: an in-chat tap-based feedback editor in the Omni side chat (ratings per part — voice, accessibility engine, system manager, face/UI, shutoff, broker/privilege, hub link — plus his-words boxes), an in-app feedback panel specified in `FEEDBACK-WHILE-TESTING.md` (outbox-backed, copy-all, no new permissions, not yet built — not claimed built until a gated phone build + device smoke proves it), and the loop: on his "feedback done" in that chat, read all feedback, turn it into updates, and report the insights back there while work is in motion. Full record: `FEEDBACK-WHILE-TESTING.md` in this project.

## Entry 006 — 2026-11-29 ~06:00 CST — BLOCKED at the platform gate: the uid-2000 lane is down

**Observation, firsthand.** Install requires staging through the
shell lane (APK law: pm install from /data/local/tmp via rish).
rish answers: **"Server is not running"** — the Shizuku+ server
is not up. Every alternative transport was tried, in ladder order:
1. rish direct — server not running (RISH_APPLICATION_ID correctly
   set from .bashrc; the failure is the server, not the client).
2. Omni's own broker — started via rish (start-broker.sh), and no
   existing headless trigger reaches arbitrary exec: the console's
   `sh` command is reachable only from the phone's own screen.
3. Agent-VScreen — SSH forward established; the phone side resets:
   its service is down, and its own guidance states it needs
   Shizuku started first after a restart.
4. Zerotap MCP — empty reply from the server; long down.
5. ADB — listener dead since 2026-11-25 (recorded); restore needs
   a wireless-debugging connection, which is also his action.
6. Termux `settings`/`am` CLIs — refused as app uid on Android 17
   (INTERACT_ACROSS_USERS SecurityException, observed verbatim).
7. Ziggster Assist's exported automation API — TRIGGER_ASSIST is a
   toast, RUN_TERMUX_COMMAND gains no privilege; no install or
   shell action exists to invoke.

**Root cause, stated plainly.** The phone's privileged layer died
with the overnight low-memory reaps/restart cycle (the same night
the hub died six times). Shizuku's Start is a platform-fact tap
reserved to Zachary — it cannot be granted programmatically, by
standing record and by platform design. This is UNKNOWN→known-
failure: not a code failure. v2.0.0 is built and gated; install,
the device smoke, the four new probes, the crown attempt, and
therefore deprecation are all held behind this one tap.

**Resume protocol (exact).** When Zachary taps Start in Shizuku+:
(1) `sh ~/rish -c id` must answer uid 2000; (2) start the broker
(start-broker.sh) and confirm BrokerClient granted; (3) stage
/data/local/tmp/omni-v2.apk (already in ~/storage/downloads) and
pm install -r; (4) smoke every entry point + crash buffer;
(5) run probes A11Y, SYSTEM, FOLD, CROWN + DOOR/DASH/POWERS
regressions and file proof/DREAM-*.md from the probe JSONs;
(6) the crown sequence from entry 003; (7) deprecation ONLY if
the entry-003 gate verifies, else the report's held verdict
stands with the transfer refusal as the blocker.

## Entry 008 — 2026-11-30 ~10:39–10:44 CST — Resume protocol: lane verified, broker up, v2.0.0 INSTALLED, smoke green

**Reasoning.** Entry 006's blocker was a platform fact (Shizuku's
Start is Zachary's tap). He gave the "Go" at 10:38 CST after
starting Shizuku+; the parent verified rish uid 2000 firsthand.
The protocol runs in its recorded order, each step on fresh
evidence, nothing carried on yesterday's word.

**Outcome.**
- (1) rish re-verified firsthand: `~/.ssh/ziggy_ssh.sh 'rish -c
  "id"'` → uid=2000(shell), context u:r:shell:s0.
- (2) Broker started via ~/start-broker.sh; process
  omnidevient_broker alive as shell (pid 26938). BrokerClient
  confirmed granted by the E2 probe BEFORE install:
  binderPresent=true, alive=true, attachedGranted=true,
  serverUid=2000, exec exit 0.
- (3) Install: the phone's ~/storage/downloads/omni-v2.apk is
  byte-identical to the gated build (md5
  3e12fecbf2c03e95f52d470de197d99a, 17,080,538 B). Staged to
  /data/local/tmp/omni-v2.apk via rish; `pm install -r` →
  **Success** (stderr captured, none). dumpsys readback:
  **versionName=2.0.0, versionCode=200**,
  lastUpdateTime=2026-11-30 10:41:44.
- (4) Smoke, every entry point: activity launch PASS (process
  up); EngineService + OmniAccessibilityService +
  OmniNotificationListener all running in-process; heartbeats
  PASS (hub node `omnidevient` fresh, age 41 s → 21 s across a
  35 s window — the 30 s cycle advancing; cosmetic note: the
  registered meta still says version "0.4.0", a stale HubClient
  registration string); accessibility bind PASS (a11y.json
  connected=true, dumpsys lists the service bound, window events
  counting); broker attach in the NEW process PASS (E2 re-run:
  attachedGranted=true, uid 2000); crash buffer **0** entries
  (logcat -b crash + dropbox). Full record:
  proof/DREAM-REGRESSION-PROOF.md.

## Entry 009 — 2026-11-30 ~10:44–10:56 CST — Probes: A11Y PASS, FOLD PASS, CROWN status PASS, SYSTEM FAIL (probe design defect)

**Reasoning.** Probes run in the protocol's order — regressions
(E2, DOOR, DASH, POWERS) already green in entry 008's smoke —
then the four new proofs. Each verdict stands on its probe JSON
(archived in proof/dream-json/) or, for SYSTEM, on the device
evidence of its absence.

**Outcome.**
- **A11Y: PASS** — allOk=true, allVerified=true. Launch → fused
  read (87 elements, fusion=AGREE) → dashboard tab click →
  conversation tab click → set text → clear, every act verified
  by re-read, against Omni's own face only. The Q23 line held:
  no real-display coordinate dispatch; hands_real_word untouched.
  (proof/DREAM-A11Y-PROOF.md)
- **FOLD: PASS** — allOk=true. EventOutbox marker read back
  (events.jsonl, 83 lines); VersionWatch 715 packages,
  syntheticOk, stable; SpeakBack utterance completed (onDone).
  (proof/DREAM-FOLD-PROOF.md)
- **CROWN probe: PASS as a status probe** — Omni isAdminActive=
  false, isDeviceOwner=false; owner basics correctly not
  applied; the crown has not moved. (proof/DREAM-CROWN-PROOF.md)
- **SYSTEM: FAIL — the probe kills its own process at step 4.**
  Fired twice; no system-manager.json either time. Logcat shows
  the app process dying at 10:46:26 (handleAppDied / WINDOW
  DIED, the smoke's pid 27861) and again after the second
  broadcast (pid changed 301 → 5419); crash buffer stayed 0 —
  clean platform kills, not crashes. Mechanism, from the probe's
  own source: steps accumulate in memory and the first evidence
  write sits after step 6 (the write-before-risk guard covers
  only step 7, the self-install). Step 4 cycles a runtime
  permission (RECORD_AUDIO grant → revoke) **on the app's own
  package**; changing a running app's runtime permission state
  from the shell terminates its process (the revoke is the
  lethal half). Steps 5 (intent control), 6 (accessibility
  merge-enable) and 7 (silent self-install) therefore never ran
  and are UNPROVEN. Corroboration that steps 1–3 ran: settings
  value preserved (stay_on_while_plugged_in=15), WAKE_LOCK op
  left at the step's set value (allow). **Device state
  restored:** the runs left RECORD_AUDIO granted=false (DOOR had
  recorded it granted minutes earlier); re-granted via rish,
  readback granted=true, process and all services healthy.
  Fix direction recorded in proof/DREAM-SYSTEM-PROOF.md (cycle
  a permission on another package, or move the evidence write
  before step 4, or readback-only) — a future build's work, not
  this run's.

## Entry 010 — 2026-11-30 ~10:56 CST — Crown sequence: STOPPED AT THE GATE — deprecation HELD

**Reasoning.** Entry 003's gate has three conditions: every
folded function proven in Omni, the accessibility engine proven,
AND dumpsys showing Omnidevient as Device Owner via a completed,
verified transfer. Entry 009 leaves the first condition unmet
(SYSTEM failed; workstream C's full cycle is unproven). Entry
003 and the report both record that attempting the rehearsed
fallback before the proof gate is met would risk the crown for
no possible gain. The sequence therefore stops at the gate —
that IS the protocol's prescribed outcome for this evidence.

**Outcome.** The crown sequence was NOT attempted: no
set-active-admin, no remove-active-admin, no set-device-owner
call was made. Deprecation verdict: **HELD — NOT DEPRECATED**,
on two independent blockers:
1. Proof gate unmet (SYSTEM probe defect, entry 009).
2. Transfer route absent (entry 003, unchanged): no
   transferOwnership call in Ziggster Assist's source; no
   transfer command on the shell dpm surface.
Fresh evidence, this hour: dumpsys device_policy — Device
Owner = com.zachery.ziggyassist/.admin.ZiggyAdminReceiver,
Type 0, isOrganizationOwnedDevice=true. Ziggster Assist v3.9.2
(392) installed, process alive — installed, acting, and holding
Device Owner, exactly as the gate requires. Omnidevient v2.0.0
is installed and proven except workstream C's full cycle; its
admin receiver and Crown organ stand ready. The verdict is
revisited when a future build fixes the SYSTEM probe and its
steps 5–7 pass — then the entry-003 sequence runs in order.

### 011 — 2026-11-30 ~11:20–11:35 CST — coordinator (fdbef36f): v2.1.0 proofs + crown attempt
- v2.1.0 installed (preflight + build-gate PASS on VM; install Success via /data/local/tmp).
  SYSTEM probe re-run on device: **PASS 7/7** (proof/DREAM-SYSTEM-PROOF-v210-UPDATE.md).
  A11Y/FOLD/E2/DASH/POWERS all PASS on v2.1.0. RECORD_AUDIO re-granted after the probe's
  Termux casualty (probe retargeted to ctsshim; grant verified granted=true).
- CROWN attempt per entry 003: `set-active-admin` for Omni **succeeded** (Omni admin ACTIVE —
  ready state, left in place deliberately). Step 2 **refused by the platform**:
  `cmd device_policy remove-active-admin` on Ziggster Assist →
  `SecurityException: Attempt to remove non-test admin` (exit 255). The shell rung cannot
  remove ANY non-test admin on this build. Device Owner unchanged: Ziggster Assist v3.9.2,
  Type 0, acting. **Crown verdict: HELD — proof gate MET, transfer route platform-blocked.**
  Only remaining route: a Ziggster Assist build calling transferOwnership itself (separate
  commission on the crown holder), or factory reset (off the table). Ziggster Assist stays
  installed and acting; the phone was never without a working Device Owner app.

### 012 — 2026-11-30 ~11:40–12:05 CST — coordinator (fdbef36f): v2.2.0 + lane death mid-suite
- v2.2.0 (220) built on the phone from the full workstream code (glass face, catalogue,
  cross-app engine, voice actions, resource manager, call/video, brain, learned memory,
  lane health + failure-only hub telemetry, SUITE harness). kotlinc clean; VM gates:
  apk-preflight PASS, apk-build-gate GATE PASS (12,258 classes, 19 components).
  Dex verified to contain every new organ before install. Installed: Success.
  CAMERA granted through the real pm grant flow.
- On-device SUITE probe fired via Omni's own ProbeReceiver; minutes later EVERY lane
  died (SSH "Connection closed", Agent-VScreen MCP timeout, rish unreachable) — the
  known silent-death pattern. Ladder tool (tools/phone-ladder.sh) recorded rung=none.
  Per the 2026-11-30 binding adjustment, v2.2.0 probe verdicts are **HELD** — the
  evidence sits in the on-device probe dir and will be read when a lane returns;
  no VM-side substitute was run or claimed. Restoring action: open Termux (or toggle
  Tailscale) + Shizuku+ Start if the broker is down.
- Also landed this run: STUDY-DATABASE-COMPONENTS-2026-11-30.md (study map +
  Meant-vs-Real + all workstream addenda); supervision tools (phone-ladder.sh,
  phone-leg-watchdog.sh with death ledger, on-device update-proof-ledger.sh);
  Termux:Boot confirmed installed (v0.8.1) with omni-legs.sh boot script added and
  Termux:Boot opened once — reboot resurrection UNPROVEN until an actual reboot.
- Crown: HELD (entry 011). Duplicate broker processes noted (two omnidevient_broker
  instances) — stale-instance kill HELD with the lane.

### 013 — 2026-11-30 ~12:02–12:25 CST — coordinator (fdbef36f): v2.2.0 proofs, two fixes, v2.2.1 suite
- The first SUITE firing (11:56) never landed — after the install, EngineService was
  not yet alive to receive it, and then every lane died for ~20 min (the silent-death
  pattern; ladder log has the rung record). Re-fired 12:02; the suite's dispatch
  design (per-probe broadcast + freshness-checked evidence) carried it through
  SYSTEM's process restart until CROWN; the loop itself died at SYSTEM (last row),
  which v2.2.1 fixes with SYSTEM-last ordering + write-ahead suite.json.
- v2.2.0 verdicts from on-device JSONs: VOICEACT PASS · CALL PASS · HEALTH PASS ·
  VIDEO PASS (video-chat.json: camera from the Activity, frames sampled, OCR ran,
  0 files stored) · XAPP FAIL (target picked a class-name label) · RESOURCE FAIL
  (pm disable platform-refused on protected packages — reproduced via rish:
  SecurityException "Shell cannot change component state for null"; pm suspend
  cycles cleanly and became the manager's verified control).
- v2.2.1 (221): XAPP target filter = real text/desc labels only; ResourceManager
  gained setSuspendedVerified + the proof uses the suspend cycle; Suite SYSTEM-last
  + write-ahead. Phone-built, VM gates PASS, installed.
- v2.2.1 SUITE (suite.json, 12 rows written ahead + system-manager.json): E2 PASS ·
  DASH PASS · A11Y PASS · XAPP PASS · FOLD PASS · RESOURCE PASS (suspend cycle;
  trim-caches had freed 2.78 GB on the 220 run) · VOICEACT PASS · CALL PASS ·
  HEALTH PASS (correctly reported hub LINK_DOWN during the flap window) ·
  CROWN status PASS (Omni admin active; Device Owner still Ziggster Assist) ·
  SYSTEM PASS (6 steps allOk + self-install; evidence frozen at "attempting" by
  the process restart, completion proven by the post-restart probes running) ·
  DOOR rows in designed states (D1/D5 LIVE, D2 present, D3 his Settings pick,
  D4 sherpa held, D6 ready) — the suite's strict all-LIVE rule marks it false;
  not a regression · POWERS: every row PROVEN or PROVEN WITH LIMITS except the
  two by-design holds (H4 real-display = Q23, his door; Crown = platform-blocked).
- PROOF-LEDGER.json now generates ON THE PHONE from probe JSONs (v2.2.1/221,
  all 14 evidence files present). Duplicate broker resolved (one broker, pid
  32381, E2 attached). Agent-VScreen leg recorded ROUTE_DOWN in the death ledger
  by phone-leg-watchdog.sh (rish rung served throughout the recovery).
- FINAL STATE: v2.2.1 installed and proven on device. Crown HELD (entry 011).

## Entry 014 — 2026-11-30 ~12:31–13:00 CST — The tattoo rebuilt as THE FORGE (v2.3.0)

REASONING (before): Zachary's order — the Powers tattoo stops being a
read-only registry. It becomes a personalization / custom interactive
EDITOR, and it must DO what every corpus ADB/root toolkit does —
Majician/ADB Tools class, "Essentials", "80bee", and any other toolkit
in the corpus — with ACTUAL FORKED CODE (decompiled corpus sources as
the fork base, re-implemented natively; study-before-code).
Name chosen from function: THE FORGE — where the being is shaped and
the phone is worked. Old name recorded: the Powers tattoo / powers
registry (Day-3 build order: skin last, tattoo = powers registry).
The registry itself is not deleted: it survives as the Forge layer's
evidence strip, because proof states are evidence, not controls.

STUDY FIRST: STUDY-TOOLKIT-FORK-2026-11-30.md — corpus verified
firsthand (apkindex.db, decompiled trees, parity doc, lane analyses)
plus a full-corpus inventory cross-check. Fork map per app, with the
exact source files. Two honest negatives, recorded not papered over:
(1) "Essentials" (com.sameerasw.essentials) is installed on his phone
but is NOT decompiled or indexed anywhere in the corpus — no code
exists to fork; its function class (screen-off, keep-awake) is built
natively from Omni's own proven parts and labeled class-fork.
(2) "80bee" was NOT IDENTIFIED anywhere in the corpus (package index,
trees, manifests, harvest lists searched) — nothing was built for an
ungrounded name; the Forge's held section says so on the face, and
the row folds in the day its package is named.

BUILT (src/forge/Forge.kt + face layer): 14 editable settings rows
with custom values (Majician's catalog + the validation and settled
readback it lacks); theme personalization; night mode / immersive /
force-resizable / doze / battery spoof + reset / wm size+density;
per-app toolkit (detail, launch, force-stop, freeze=suspend,
disable/enable, runtime permissions, appops, downgrade install);
debloat (492-app system list, disable-for-user, restore, and
uninstall-for-user behind an in-editor two-step confirm);
quick shell (aShell fork); log tail (LogFox fork); screen-off via
Omni's own active admin (Essentials class). Held as TEXT with
reasons, never buttons: hide (rung C/root), per-app audio routing
(no shell mechanism), ThemePatcher (no Samsung target), carrier/city
pickers (identity spoofing / hollow original), demo mode (falsifies
state), app backup (root), "80bee" (unidentified).

OUTCOME: v2.3.0 (230) built on the phone, VM gates PASS (dex sweep
12,308 classes / 0 missing refs; preflight PASS; build-gate PASS),
installed first-attempt Success. ON-DEVICE PROOF (his 11:47 rule —
probe dispatch only): probe/forge.json 12/12 steps, allOk=true,
every cycle restored with readback (proof/FORGE-PROOF.md). Suite:
FORGE PASS; SYSTEM allOk by its own file (self reads v2.3.0/230;
the self-install restart ends suite.json at CROWN, complete:false —
designed write-ahead behavior); DASH healthy standalone
(allCyclesOk=true) after a double-run race flipped its suite row;
DOOR/POWERS suite rows false by the strict parser, as recorded at
v2.2.1 — organs' own files healthy. PROOF-LEDGER.json regenerated
ON THE PHONE (v2.3.0/230, forge entry present, allOk=true).
Crown untouched. Q3 untouched. Q23/H4 untouched.

## Entry 015 — 2026-12-02 ~03:19–04:35 CST — Workspace↔system map + 100 chain operations (v2.4.2; proof confirmed on the installed v2.5.x line)

REASONING BEFORE (his order, 03:19 CST, two parts): Part A — audit
what lives in ~/workspace that functions as system and what lives in
system locations that is really project data; recommend only, move
nothing. Part B — 100 multi-chain linked operations for Omni, each a
real routine (trigger, ordered steps, per-step rung check,
apply→readback→verify, human-language failure, result to the
EventOutbox), parameters editable in the Forge, organized 10 families
× 10, unsupported chains held at rung with reasons, study-before-code,
phone build, on-device proof only.

PART A OUTCOME: `WORKSPACE-SYSTEM-MAP-2026-12-02.md` written from a
firsthand audit. Load-bearing verdicts: workspace/custom-skills is
runtime-loaded from its exact path (do not move);
workspace/tools/hub-sync is production infrastructure (the hub unit
points into the workspace — moving is a migration, not a tidy);
~/bin's bare script names are an API cited by cron and skills;
toolchains (~/android, ~/jdk, ~/dl/kotlinc) are hardcoded in build
scripts. One hygiene flag carried since 2026-10-08:
~/.config/xrwrist-store.pass is a plaintext keystore password —
rotate/relocate is his call. Nothing was moved.

PART B OUTCOME: design first (`CHAIN-OPERATIONS-100-2026-12-02.md`),
then `src/chains/Chains.kt`: 100 chains, 10 families × 10, 96
runnable, 4 held at rung (quest-direct-adb, quest-cast-start,
safety-hide-app, safety-backup-app-data). Triggers MANUAL / VOICE
exact-phrase / TIME / INTERVAL / NOTIF (package name only — the
privacy law stands) / BOOT tick; steps forked from existing organs;
approval-class chains run only with approval (Forge two-step or probe
dispatch), everything else that asks gets ASK and changes nothing.
Parameters + enabled flags persist in files/chains/prefs.json and are
editable in the Forge's new Chain operations section.

Build path, each step forced by a red proof row: v2.4.0 (gates PASS,
installed) → SPEAK_LAST spoke a ~180-char readback and outlasted its
timeout → v2.4.1 (first line, ≤90 chars, 15 s) → READ_FOREGROUND raced
its own LAUNCH → v2.4.2 (settled readback, ~2 s polling). v2.4.2:
17,198,784 B,
sha256 f91616536919216c574e9628f6964337cab1133c7e4631ea6e62d75e5afb46c5;
sweep/preflight/build-gate PASS; installed Success
first attempt.

Environment repairs during the run (operations, not proofs): the VM
hub process was dead — hub-watchdog restarted it; the phone's 18443
reverse tunnel died repeatedly — restarted detached, verified from
the phone (401 = alive); the broker detached after every install —
restarted detached on the phone, E2 attachedGranted=true; the phone
SSH leg was reaped repeatedly and recovered on retry. One chains run
stalled when the app process was replaced mid-probe; write-ahead rows
survived and the re-run completed.

PROOF (on-device only): CHAINS probe **allOk=true, 25/25** on v2.4.2
(evidence proof/chains-v242.json; write-up proof/CHAINS-PROOF.md) —
catalog integrity counted on the device, 21 chains end-to-end (≥2 per
family), posture ASK and posture HELD proven. A parallel build line
carried the same tree to v2.5.0/v2.5.1 the same night; the CHAINS
probe re-fired against the installed v2.5.0: **allOk=true, 25/25
again** (proof/chains-v250.json). PROOF-LEDGER.json regenerated on
the phone 04:29 (versionName 2.5.1; chains entry allOk=true).

Suite state, stated plainly: CHAINS/FORGE/E2/DASH/XAPP/FOLD/RESOURCE/
VOICEACT/CALL/HEALTH/CROWN rows PASS in the healthy-legs run; DOOR and
POWERS read false by their designed strict parsers (unchanged since
v2.2.1); SYSTEM completed its cycle reading self at v2.4.2 (242).
A11Y is the one real red row: its probe hunted the pre-redesign
face's layer tabs; the face is now two doors (his 2026-12-02 order).
Probe re-pointed at the doors — clickHandsDoor verified PASS on the
installed build; the return step exposed a contains-match bug (the
conversation input's hint starts "Talk to Omni —"), fixed with
A11yEngine.clickExactText in the source tree on both sides, riding
the next build (code-reviewed, not yet device-proven). A v2.4.3 build
carrying the door fix passed all VM gates but was NOT installed —
the phone was already on versionCode 250 by then and a downgrade
install was correctly refused; nothing was forced.

Crown untouched (Ziggster Assist v3.9.2 remains Device Owner).
Q3 weights untouched. Q23/H4 untouched. No money actions anywhere.

## Entry 016 — 2026-12-02 ~05:01–05:20 CST — Better voice APPS installed + wired (his clarification: "I mean download better apps")

Not an Omni build: three free voice apps from official sources, installed
via the broker rung, Omni wired through system lanes (no APK change).
Full record: `voice-apps/VOICE-APPS-2026-12-02.md`.

- **Dicio 4.2** (`org.stypox.dicio`, F-Droid, GPL-3): offline Vosk STT +
  OpenWakeWord + assistant skills. Declares a system RecognitionService —
  `voice_recognition_service` now points at it (read back), so Omni's
  SpeechRecognizer organs (VoiceGate, CallActivity) run on offline Vosk
  instead of Google's service. Caveat: Dicio's ~50 MB Vosk model downloads
  in-app on first use.
- **FUTO Voice Input v2.1** (`org.futo.voiceinput`, FUTO's own F-Droid
  repo; APK hash matches the repo index exactly): offline Whisper
  dictation. Voice IME enabled (additive; default keyboard unchanged).
  Answers ACTION_RECOGNIZE_SPEECH — a chain-verb wiring is the recorded
  next step, not claimed done. No RecognitionService (per its README).
- **SherpaTTS 3.4** (`org.woheller69.ttsengine`, F-Droid): sherpa-onnx
  Piper/Coqui neural voices as a system TTS engine; registration proven
  in the resolver table. Ships voiceless — `tts_default_synth` stays
  Google until a Piper voice is downloaded in-app; the one-command
  switch + rollback are recorded in the results file.

All three installs Success; package count 716 → 719, re-read live.
PHONE-AI-APPS.md rewritten from the live list (Omni row corrected to
2.5.1). Surveyed-and-skipped with reasons in the results file (RHVoice,
VoxSherpa, HayaiTTS, TTS Server, dev.kokoro.tts). Crown/Q3/Q23
untouched; no money spent (FUTO's optional licence not bought).

## Entry 017 — 2026-12-02 — Crown prep: Ziggster Assist v3.10.1 transfer-capable update installed, crown intact

ZA-side preparation only (design: CROWN-TRANSFER-STUDY-2026-12-02.md; full
record: CROWN-PREP-2026-12-02.md in this project). ZA gained
src/admin/CrownTransfer.kt (live preflight incl. fresh DeviceAdminInfo
transfer-support read of the INSTALLED target + pinned Omni cert
5acf0851…f710, verified from the installed v2.5.1 APK itself), a guarded
three-act transfer action in Owner Controls (button → consequences
dialog → arm switch → "Transfer the crown now"; single call site),
result persistence + Status & About display, and
<support-transfer-ownership/> in ZA's own admin XML for the return trip.
Built 3101/"3.10.1" (3100 never reused), all gates PASS, installed over
v3.9.2 first-attempt Success; dumpsys before/after both name ZA as
Device Owner (captures filed in the ZA tree). Preflight verdict today:
NOT READY — correct until Omni v2.6.0 lands (Omni still 2.5.1, transfer
support false). The transfer was NOT attempted. Two held/open items:
(1) the on-screen smoke (status + Owner Controls) is HELD by Zachary's
~06:31 CST no-new-app-launches order — this lane opened no app/screen
at all this run; (2) ZA's stored ActiveAdmin info in dumpsys still
reads mSupportsTransferOwnership=false despite the element being in
the installed APK — fresh-parse confirmation is gate step 2 in
CROWN-PREP-2026-12-02.md. Crown HELD as a state, now with a fitted,
guarded door on the ZA side.

## Entry 018 — 2026-12-02 ~06:43–07:10 CST — THE SENSE RADIAL (v2.7.0)

REASONING (before): Zachary's orders — the base improvement brief
(06:41, "I like it just make it better") expanded at 06:43: "Make it
fully extensive with radial concentric shortcuts and macro and
script runner and intents and full library of all device coding."
The expansion supersedes the brief's scope; its human-centered
rules bind. First act was a QUERY, not a restart: the v2.6.0 phone
build from 06:31 had died mid-kotlinc (log ends in warnings, no
dex, no APK, no process; phone still on 2.5.1) — so Sense folded
into a fresh build as v2.7.0 (270) on top of the 2.6.0 sources
(split-brain tiering, learning memory v2, CallSession canned
deletion, NPU llama.cpp backend, crown XML, flock guards).

BUILT (new package src/sense/, a surface over the existing organs —
nothing reimplemented): SenseStore (config/usage/macros/scripts,
JSON on-device, no SQL; usage learning erasable), SenseCatalog
(17 intents + the code library = Catalog commands + all 100 chains
+ shell/ADB command sets + Kotlin/Python/shell snippets + build
commands, every entry bound to a real function), SenseActions
(inner senses — look via FusedReader delivered into the Talk face
through BeingState.pendingSense, listen via the call face (the
main-thread law), note into LearnedStore with readback, ask opens
Talk; usage-ordered middle ring; macro runner with ask-first shell
steps; script runner shell/Termux/Python with live output + stop +
honest exit codes; intents fired with edited extras and
resumed-activity readback), SenseRadialView (ONE canvas-drawn
View — rings are arcs, not inflated segments; swipe-outward +
release to fire, haptic tick per segment, hold-or-tap to open),
SenseOverlay (TYPE_ACCESSIBILITY_OVERLAY hosted from Omni's own
accessibility service — no new grant; draggable pill, edge snap,
spot persisted, state glow, typing/call auto-dim, category sheets
with the script console), SenseProbe (11 steps). Forge gained a
Sense section (size/opacity/enable/rings/usage-erase, apply →
readback, overlay re-attach). Macro recording captures real
accessibility click/foreground events while armed. ZA tree
untouched.

OUTCOME: two compile errors fixed (Intent.ACTION_SETTINGS →
literal action string; a return@let label). APK 17 MB, sha256
fe1dc48b9d2c5b50c7b46e1e053e6bd687c221ed5a3116d6f4afb526979c0fd7. VM gates PASS (preflight; build-gate —
12,483 classes, dex sweep clean; the phone-side sweep died on a
dexdump exec-format error, environment not code). Installed
first-attempt Success via rish /data/local/tmp; broker restarted,
E2 attachedGranted=true uid 2000. PROOF (on-device only):
probe/sense.json allOk=true, 11/11 — overlay attached, rings,
fire per ring, macro end-to-end, script output+exit codes (0 and
an honest 3), intent with edited extras, code-library run, Forge
config cycle, spot persistence, usage learning + erase, ask-first
gate. Regression: BRAIN / SPLITBRAIN / CONVO / CHAINS / FORGE all
allOk=true on 2.7.0; no Omni crash-buffer entries post-install.
PROOF-LEDGER.json regenerated on the phone (2.7.0, sense entry).
HELD honestly: the radial's thumb feel is unproven until Zachary
uses it; a record-a-real-flow macro cycle awaits his first
recording. Crown untouched; Q3 untouched; Q23/H4 untouched.

---

## Entry 019 — 2026-12-02 ~19:04–19:30 CST — FEEDBACK ROUND: ONE UI 9 LIQUID GLASS + THE GREAT REWORD (v2.8.0)

REASONING (before): Zachary's feedback-while-testing round, sent
in the main chat and closed with "Feedback done" — two entries,
both [Face / UI], both "Change I want · Problem":
  1. "it needs to be way more liquid glass one ui 9"
  2. "everything needs to be re worded for more clear info and
     less metadata"
The v2.2.0 glass was a tint on flat panels — translucent fills
and an accent rim over a plain gradient, most controls still
default Material buttons. And the face had grown metadata crust:
the header narrated model names and tok/s, the settings pages
printed raw enum states, a node address, [namespace/key] rung
strings, and proof-file paths. Both entries are one complaint,
really: the face should feel like glass and read like plain
speech. Study pass first (house gate): the visual-design skill,
the library's component specs + palettes, every face source read
in full; STUDY-MAP.md created (the project had none);
design/tokens.md records the token set + computed contrast.

BUILT:
- Tokens (entry 1): Themes.kt is now the full glass token file —
  per theme: aurora ground (bg, bgDeep, glowA, glowB), glass fill
  alphas at four depths (panel 168 / raised 198 / control 150 /
  field 128 on Spaces), specular rim + sheen strengths, danger.
  All three themes (Spaces, Midnight, Paper) re-derived as glass
  palettes. Contrast computed against the effective glass colour:
  text ≥ 13.2:1, muted ≥ 5.9:1 on every depth, every theme.
- Glass.kt (new): the renderer. Backdrop = deep gradient + two
  radial glows. A sheet = shadow band + lit-from-above gradient
  fill + specular sheen + bright hairline rim (LayerDrawable).
  Controls = state-aware glass pills (pressed/disabled states);
  fields light their rim on focus; glassify() walks a built tree
  and dresses every button/field/switch/checkbox/slider from the
  tokens, sentence case (One UI manner; CheckBox matched before
  Button — it is a subclass). Radii: panel 28, card 24, field 18.
- Surfaces dressed: MainActivity (glass header sheet, glass door
  dock, shutoff as a danger-rimmed pill, bubbles/cards/prospects),
  Onboarding (glass sheet on the backdrop), Jobs board (each job
  a glass card), Call screen (backdrop + glass log sheet), Sense
  radial (gradient glass pill, translucent rimmed segments,
  smoked-glass holes), Sense sheet (token glass panel + a REAL
  backdrop blur — FLAG_BLUR_BEHIND, 28dp, API 31+).
- Reword (entry 2): every user-facing string on the face audited.
  Header: link in plain words only (no skin name); brain line
  says on/off only — model, engine and tok/s moved to Hands.
  Settings pages: "Connection" (no raw LINK_DOWN enum, no node
  address on the surface — it sits behind the existing "Show
  technical detail" tap, where it belongs), "Link key: saved on
  this phone", "Omni version", organ rows in plain labels with
  OrganState defaults rewritten in plain words (no proof paths,
  no codes), door channels without D-numbers, tweak rows showing
  the plain name only ([namespace/key] rung stays in the registry
  + console). Hands: runtime prose without tok/s or UP/DOWN
  server states. System: status block in plain yes/no words, the
  screen-read and crown results de-JSONed (the crown's dumpsys no
  longer prints on the face — console holds it), "(uid 2000)"
  gone everywhere, memory rows by plain type + words, voice
  status without Intent/mode internals. Forge: Sense readbacks in
  plain words ("size 64, see-through 90%, on — showing now"),
  edit rows without [namespace/key], fork credits and rung talk
  stripped from prose, chains without rung labels, the powers
  strip without proof-file paths (state words: "Proven on this
  phone" / "Working, with limits" / "Not proven yet"). Board rows
  without service/node/status-key. Onboarding rewritten to
  present truth (its last step still described the three-day
  build). Sense sheet rows without [kind]/[lang] tags. Nothing
  was deleted: every demoted detail still exists in the
  developer options, the console, or one tap down.
- A REAL DEFECT found by the new dex canned gate: the CONVO
  probe's detection patterns were assembled with literal `+`,
  which kotlinc constant-folds — so the shipped v2.7.0 dex
  carries all five retired literals (verified against the 2.7.0
  APK on disk), defeating the probe's own stated purpose ("the
  full literals must never appear in source or in the built
  dex"). The phone pipeline's dex gate evidently never caught
  it. Fixed in ConvoProbe.kt + CallActivity.kt: patterns now
  assemble via joinToString (runtime values identical, probe
  behaviour unchanged); the 2.8.0 dex scans clean. build.sh
  gained both canned gates (source + dex) from build-phone.sh.

OUTCOME: built on the VM (build.sh, 280/2.8.0) — the phone was
at 12% battery and 41.5°C, and kotlinc is the heaviest load it
carries; the VM tree had been verified file-identical to the
phone tree first (81 files; the one diff is the VM carrying the
Advanced Protection accessibility flag ahead of the phone).
APK 17,392,701 bytes, sha256
bd149f7d8c38d2bdd2f0cfcfdc699b28102f5623dc9c27fb03016b6110ec2806.
Gates, all PASS: canned (source + dex), apk-preflight,
apk-build-gate (19 components, 12,537 classes, dexdef clean),
dex reference sweep (5,496 watched references, 0 missing).
self_review clean on build.sh (its Kotlin pass does not parse
.kt — recorded, not hidden).
DEVICE STEP — HELD, honestly: both phone legs (8022, 8023) are
down — "Connection closed by UNKNOWN" on repeated checks from
19:15 CST; last live reading was 12% battery, unplugged, 41.5°C.
No install, no smoke, no screenshots claimed. The emulator body
is not a fallback: its 2026-12-02 boot attempt timed out after
73 polls with the VM at 619 MB free. design/shots/ is EMPTY, so
the visual grade is VOID by the rubric until the phone returns
and the face is screenshotted at real size. Still owed when the
leg is back: sync the 2.8.0 sources into ~/omnidevient-src
(canonical tree), install, smoke across Talk + Hands + Forge +
Sense, file screenshots, grade. Crown untouched; Q3 untouched;
Q23/H4 untouched. ZA tree untouched.

---

## Entry 020 — 2026-12-13 10:42–10:50 CST — v2.8.0 landing order resolved: superseded, smoked v2.9.0

Entry 019's held device step is CLOSED by history: v2.8.0
(sha256 bd149f7d…ec2806, re-verified + gates PASS 2026-12-13)
was installed 2026-12-12 20:04 and superseded by v2.9.0
(crown lending) 2026-12-13 01:45. Zachary's 10:42 order to
install+smoke 2.8.0 was executed as a full smoke of the
installed 2.9.0 — no downgrade. Results in FULL-RELEASE-LOG
entry 015: main/heart/a11y/Sense PASS on-device; Forge
theme cycle PASS, shell rows FAIL (broker binder down,
pairing code is his tap); voice synth = Sherpa, live round
held; feedback shot held (his active use); grade 71/100
with deficits; PROOF-LEDGER regenerated on phone.
Crown/HOME/assistant untouched.

---

## Entry 021 — 2026-12-13 10:49–11:00 CST — Code Library skills wave shipped (v2.9.1)

His order "edit the code resource with new skills" landed:
Code Library 120 -> 309 entries (189 house skills: Security
83, Gamedev 80, House/Ops 26; originals intact), data-driven
via assets/skills.json + tools/gen_skill_library.py, category
chips + search in the sheet (60-entry cap fixed), 15 payload
checks, rest knowledge cards. Built on phone after healing
VM/phone src skew (Glass.kt + ~14 files); gates PASS on VM;
installed over 2.9.0 first attempt; CODELIB on-device probe
allOk 5/5; PROOF-LEDGER regenerated on phone at 2.9.1. Sheet
screenshots held (his active phone use); grade stays 71,
unmoved, until the sheet is shot. Broker: probe read
brokerAttached=true, earlier reading was binder-down/pairing
code his — unconfirmed either way, build independent of it.
Full record: FULL-RELEASE-LOG entry 016.

---

## Entry 022 — 2026-12-13 10:53–11:03 CST — Broker binder repaired + proven

Zachary's order 10:51 CST: "Fix binder broker." Cause: Omni's
own BrokerServer process dead since the v2.9.0 install
2026-12-13 01:45:25 (broker dies on every install — standing
rule, proof/DAY2-E2-PROOF.md). The earlier "first pairing
needs his typed code" hold (entries 015/020) was a
misdiagnosis: HEALTH's NO_ENDPOINT is a hardcoded constant
(LaneHealth.kt:43), not a live reading; pairing was never the
blocker and no code/tap was asked. Shizuku+ up throughout.

Serialization: phone still v2.9.0 at 10:53, so repair ran
immediately (BrokerServer via rish app_process from installed
APK, pid 25892). Code Library v2.9.1 installed 10:57:37
mid-proof; once version was stable and probes quiet, broker
restarted again from the 2.9.1 APK (old pid ignored SIGTERM,
kill -9; new pid 6418) and probes re-run — final verdicts are
v2.9.1 + broker from the 2.9.1 APK.

On-device proof: E2 PASS (binderPresent/alive/attachedGranted
=true, serverPid=6418, serverUid=2000, idExec exit 0); HEALTH
PASS (brokerAttached=true, hubLink=LIVE, allOk=true, "All legs
up"); FORGE PASS (allOk=true, 12/12 incl. device_name/
font_scale/quickShell/logRead apply→readback→restore).
PROOF-LEDGER.json regenerated on phone 11:02:08-0600 (v2.9.1,
full set incl. forge+codelib — phone's ~/update-proof-ledger.sh
is stale-schema; current script is ~/omnidevient-src/tools/
update-proof-ledger.sh), pulled to project root; probe JSONs
in proof/dream-json/. Phone returned to Muse app
(topResumedActivity verified), broker alive at return.
Full detail: FULL-RELEASE-LOG entry 017.

Future work flagged there: LaneHealth.kt:43 report
SelfStart.lastState not the constant; wire broker auto-restart
into install scripts; BrokerServer SIGTERM shutdown hook.
Crown/HOME untouched.

---

## Entry 023 — 2026-12-13 11:44–12:05 CST — Bundled build shipped (v2.9.2)

Zachary: "Fire the bundled build now." v2.9.2 (292) built on
phone after firsthand src sync (skew = bundle files only),
gates PASS on VM (preflight + build-gate, 12,556 classes),
APK 17,412,481 B sha256 ad523191…a71830, installed via
tools/install-on-phone.sh (Success 11:51:25, broker restarted
from installed APK). Install script hung on the rish broker-
start call after install+restart succeeded — fixed in-run
(timeout-bounded start, pid-based kill; pkill -f self-match
proven) and the fixed start line proven on a later restart.
On-device proof: E2 PASS, HEALTH PASS (brokerAttached=true,
hub LIVE, live self-start wording, NO_ENDPOINT gone), FORGE
12/12, CODELIB 5/5 total=309; PROOF-LEDGER regenerated on
phone 12:04:35-0600 and pulled; JSONs in proof/v292/.
SIGTERM check FAILED: sun.misc.Signal absent on ART, handler
logs unavailable, broker ignores TERM — kill -9 remains the
route; needs native/wrapper fix in a future build. Pill
fully on-screen (frame 876–1044 of 1080, canvas mark filed
in design/shots/pill-onscreen-v292-2026-12-13.png); other
screenshots + motion/radial-label eye check HELD (Zachary
actively using phone, rish flaking). Visual grade 71/100
unmoved — no shots, no grade change. Broker restarted
(pid 29315) and re-proven after being found dead ~12:03;
phone returned to Muse app verified. Full detail:
FULL-RELEASE-LOG entry 018.

## Entry 024 — 2026-12-15 v2.10.0 fully loaded
Ultimate-app absorption shipped as code: a11y full base, Shizuku bridge,
module subsystem, HOME/IME/ASSIST declarations, DevTools organ, Sense
live-wired. Proven on-device except Shizuku exec (authorization tap owed)
and visual grade (shots owed). Detail FULL-RELEASE-LOG entry 019.
