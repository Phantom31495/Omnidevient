# BUNDLE — SHIPPED as v2.9.2 (292) 2026-12-13 (FULL-RELEASE-LOG entry 018)

Zachary's decision 2026-12-13 11:37 CST: "Hold it and bundle it
with the visual fixes in one build." Fired 11:44 CST, shipped
v2.9.2 (292) same day: gates PASS, installed via
tools/install-on-phone.sh, E2/HEALTH/FORGE/CODELIB green
on-device, ledger regenerated on phone. Still owed: SIGTERM
route (sun.misc.Signal absent on ART — check FAILED, kill -9
remains), remaining screenshots + motion/radial eye check
(held: Zachary actively using phone), visual re-grade from
71/100 once shots land. Record below is the bundle as built.

## What the one build contains

1. **LaneHealth hardcoded-string fix** (already in source before
   this bundle; verified still present 2026-12-13):
   `src/system/BrokerHealthText.kt` + `LaneHealth.kt` deriving
   broker wording from live readings; 7-case
   `tests/BrokerHealthTextTest.kt`.
2. **Sense pill fully on-screen** — `src/sense/SenseGeometry.kt`
   (new, pure): 12dp edge margin, 28dp top/bottom safe insets;
   `SenseOverlay` clamps on restore (persisted spot), every drag
   delta, snap, and radial placement through the one gate. Root
   cause of the half-off-screen shot also fixed: snap read
   `v.width` (stale radial size after shrink); it now uses the
   config size. Snap glides (dur-fast, ease-out).
3. **"Shut off Omni" demoted** — wrap-width, right-aligned quiet
   destructive action (48dp target, surface glass, danger rim +
   words, body-sm type) in `MainActivity`; `Glass.control`
   danger variant no longer fills red anywhere (Crown included).
4. **Real Omni mark on the pill** — canvas-drawn orbit ring +
   core + satellite from palette tokens in `SenseRadialView`
   (stock "◉" glyph gone; no stock Android/J glyph anywhere).
5. **Face text hierarchy** — `src/face/FaceText.kt` (new, pure)
   + `convoBubble`: who-overline, headline state in ink, full
   detail behind "Show the rest" tap; accent-coloured text
   walls gone. Header lines up to body-sm token size.
6. **Radial segments labelled** — every segment: drawn icon
   (15-kind canvas vector set, `SenseGeometry.iconFor`) + short
   label fitted to its arc, token ring colours per palette
   (`senseInner/Middle/Outer/Highlight` in `Themes.kt`), full
   plain-word label in the centre while highlighted. Haptic
   tick per segment kept.
7. **Motion** — radial expand (dur-med 220ms) / collapse
   (exit 150ms), press acknowledge (dur-instant, scale 0.96),
   dim fade (dur-fast), snap glide; durations/easing from new
   `OmniTokens` (motion + type scales in `Themes.kt`);
   reduced-motion (animator scale 0) = instant. **Motion proof
   still owes the on-device run** — code is in, smoothness is
   unverified until seen on the S24.
8. **Broker auto-restart wired into install** — new canonical
   `tools/install-on-phone.sh` (there was no install script):
   rish fd-passing `pm install -r -S`, restart BrokerServer
   from the installed APK (`pm path`), then E2 + HEALTH
   re-probe with verdicts from on-device JSON; any red step
   fails the install loudly. SIGTERM first, kill -9 only as
   fallback for the old build.
9. **BrokerServer SIGTERM hook** — done (small/safe):
   reflective `sun.misc.Signal` TERM handler + shutdown hook
   releasing the hands display, fully guarded so failure
   degrades to today's behaviour. In `BrokerServer.main`.

Headless suite at bundle time: **52 checks green**
(LendingTest 25, BrokerHealthTextTest 7, SenseGeometryTest 15,
FaceTextTest 5) via `tests/run-tests.sh`. Android-side source
was NOT compiled in this run (hold order) — first compile is
the bundled build itself; treat any kotlinc error there as
bundle work, not a surprise.

## Proof the build still owes ON-DEVICE

- HEALTH probe green (incl. brokerSelfStart live wording, no
  hardcoded NO_ENDPOINT) and E2 probe green after broker restart.
- FORGE probe green; CODELIB probe green.
- Screenshots filed in `design/shots/`: main face, Sense radial
  open (labels visible), code-library sheet, skill card,
  feedback panel, Forge.
- Visual re-grade against the 100-point rubric from those
  screenshots (71/100 is the number to beat; deficits named).
- Motion check by eye: radial expand/collapse, pill press/dim,
  snap glide — smooth and purposeful, or it goes back.
- Pill check: fully on-screen with margin after restore, drag
  to both edges, and over the face headings (no overlap).
- SIGTERM check: `pkill -TERM -f omnidevient_broker` stops the
  new broker without kill -9.

## Exact ship sequence (when Zachary says go)

1. Sync source to the phone tree; build ON THE PHONE
   (builds-on-phone law): `build-phone.sh` with the next
   VERSION_CODE/VERSION_NAME.
2. Pull APK; run `~/bin/apk-preflight` + apk-build-gate on the
   VM. Any gate red = stop, fix, rebuild.
3. Install via `tools/install-on-phone.sh <apk>` on the phone
   (rish fd-passing install → broker restart from installed
   APK → E2/HEALTH re-probe). No hand installs.
4. On-device probes only — HEALTH, FORGE, CODELIB (+ E2 from
   the install script). No VM-side verdicts.
5. Screenshots (list above) filed in `design/shots/`; visual
   re-grade recorded with top deficits.
6. Motion + pill + SIGTERM checks (above).
7. Return the phone to the Muse app as the final step:
   relaunch `com.facebook.aura/.main.AuraMainActivity`.

## Ring-button readability fix — APPLIED IN SOURCE 2026-12-15 (his live order)
SenseRadialView.kt only; build lane: include as-is, do not revert.
DIM_ALPHA 0.38→0.72 (call/typing dim was ~3.2:1, unreadable);
segment ground 168-alpha mid-tone → 238-alpha darkened 0.28;
labels bold + dark halo, band*0.26→0.32, shrink floor 8→12px;
centre label maxR*0.085→0.105 bold, floor 13px; pill glow
stroke 5→7px. Haptics unchanged. Proof owed at install:
before/after pill + radial screenshots in design/shots/.
Study: RINGSIDE-RING-STUDY-2026-12-15.md (ring pattern learned
from Ringside, house ring standard adopted, contrast computed).

## Addendum 2026-12-15 — v2.10.0 shipped (entry 019)
Next owed: his Shizuku+ Allow tap for Omnidevient → SHIZUKU probe green;
module signer tooling + first signed module; screenshots + visual
re-grade (Forge roles/devtools/modules, home face, keyboard); SIGTERM
native route still owed; gated-command face prompt.

## Function-parity reformat queue (2026-12-15, his doctrine correction)
Audit: ~/workspace/your_files/function-parity-audit-2026-12-15.md — 95 features: EXACT 1, PARTIAL 52, DESIGN-ONLY 14, MISSING 28. Design-only is a miss; parity = same function/behavior/computing, proven on device.
P0: Nexus binds lending service (allow-path proof); broker multi-client persisted grants + prompt/revoke + argv process API + BrokerProvider manifest guard.
P1: Hands prototype filed to works/projects; 7 spec-only tools implemented; all 17 proven on S24 before any retirement.
P2: Sense sensor organ (SensorManager/TileService: altitude/compass/clinometer/GNSS/dB); module signer tooling + first module loaded.
P3: Nexus TileServices; Ziggster Assist absorption functional layer; Ringside ring behavior parity.

## Debug-harness lane 2026-12-15 (launcher+keyboard unification)
Additive only, no edits to build-lane files: tools/debug-harness/
(UNIFICATION-FORMAT.md spec, parity-registry.json, parity_gate.py,
classify_log.py, crash_buffer_gate.sh, run-harness.sh) + slice U-L1
src/unify/UnifiedSearch.kt (Nexus Search score bands -> Omni HOME,
pure, unwired) + tests/UnifiedSearchTest.kt (14 checks, red-first).
Build lane wiring owed when convenient: add UnifiedSearchTest line to
tests/run-tests.sh; HomeActivity adoption = separate gated slice.
No install tonight (live call). Report:
~/workspace/your_files/.debug-harness-lane-2026-12-15.md

## AppSense organ slice — STAGED 2026-12-15 (sense-all-apps, his order)
New: src/appsense/AppSenseCore.kt (pure: structured log, privacy
sanitize — typed text never stored, password redaction, own-package
excluded; query/dwell; JSONL codec; shortcut mining n-gram 2-5,
freq>=3, subsumption prune, rank freq x time-saved; destructive
word-gate) + src/appsense/AppSense.kt (adapter: a11y event stream +
window changes + UsageStats feed; internal filesDir/appsense/
events.jsonl, privacy-local, no network path; one-tap replay via
launch intent + A11yEngine.clickText, stop-on-failure, gate
re-checked). Wiring: 1-line ingest in OmniAccessibilityService;
SenseActions.middleRing takes up to 3 non-destructive learned
shortcuts into the pill; manifest PACKAGE_USAGE_STATS (grant = his
Settings tap, Special app access > Usage access — never self-granted).
Tests: tests/AppSenseCoreTest.kt 26 checks red-first then green,
wired into tests/run-tests.sh; parity registry AS-1 (surface
"sense" added to parity_gate.py). Android-side compile zero errors
vs android-35 + classes.jar. NOT installed (live call).
Proof owed at install: use 2-3 apps -> log grows; repeat a flow 3x
-> learned shortcut appears in pill middle ring; tap replays
end-to-end; usage-access tap -> usage feed on; destructive flow
absent from ring.
Rollback: delete src/appsense/ + tests/AppSenseCoreTest.kt; revert
ingest line, middleRing learned block, manifest permission +
run-tests/registry lines. No data migration; events.jsonl is
deletable app data.
Report: ~/workspace/your_files/appsense-organ-slice-2026-12-15.md

## Ring BEHAVIOUR parity — APPLIED IN SOURCE 2026-12-15 (his 22:16 order)
SenseRadialView.kt + SenseGeometry.kt + tests/SenseGeometryTest.kt;
build lane: include as-is, do not revert. Drag-turn 1:1, fling
v/4.62 + snap-to-slot, release-after-turn settles (tap launches),
hold-open Finger Control release-launches, velocity-scaled slot
ticks, double-tap centre collapse, ACTION_CANCEL never fires.
Headless SenseGeometryTest green; RadialView compiles android-35.
Proof owed at install: behaviour checklist in
RINGSIDE-RING-STUDY-2026-12-15.md, every row PARTIAL until
on-device. No install tonight (live call).

## Toolbox-insides plan — FILED 2026-12-15 late evening (lane worker)
Plan: TOOLBOX-INSIDES-PLAN-2026-12-15.md (same dir). Per-section mechanism
(RECORD rundown + PLATFORM keys/commands; no bingblop decompile on disk,
none pulled during live call), grades EXACT 0 / PARTIAL 7 / MISSING 12
(stores deliberate, Morphe refused, firewall locked), unique-app queue
ordered slot-watch → Shizuku+ watchdog → quarantine gate → Ramblr →
Kinetica IME → Shevery modules → AutoJs6 → DroidPod → VScreen ladder →
Ringside ring → Pulse defensive. Recommended first slice: Extra Settings
card organ on a Readback Gate (Forge already has DNS/animation/deviceidle
rows); second Hidden Settings; third AppDetail AppOps/Activities.

## Insides doctrine — GOVERNS every item above (2026-12-15 late, his correction)
Read first: INSIDES-DOCTRINE-2026-12-15.md in this project. Omni is
built from the insides out (ADB/Root Toolbox but better, every other
app's functions included): backward-first history, code review of the
original, mechanism extraction record per feature before synthesis,
fresh house code behaving identically, parity checklist defined
before the build. Grades EXACT (on-device proof only) / PARTIAL
(host-simulated caps here) / DESIGN-ONLY (a miss, never absorbed) /
MISSING; no source app retires before parity passes on-phone; surface
rounds never raise a grade. The P0–P3 queue above closes item by item
only at its parity proof. Baseline EXACT 1 / PARTIAL 52 / DESIGN-ONLY
14 / MISSING 28 of 95.

## Toolbox first insides slice — Private DNS organ core STAGED 2026-12-15
Doctrine: Omni like ADB/Root Toolbox but better; mechanism
reverse-engineered from rundown §1 (Toolbox 7.22.1-Pro Extra
Settings > Private DNS, read 2026-12-15 22:39 CST, state Off),
fresh house code, no third-party code copied.
New: src/toolbox/PrivateDnsCore.kt (pure: state parse incl.
unset=Automatic-default marked not-explicit, 15-service catalog
with filtering flags/notes, hostname validation refusing
scheme/port/path/IP-literal/metachars before any write, ordered
write plan specifier-before-mode, chosen-vs-actual readback
verify, speed-test median ranking unreachable-last, DoT wire
format) + src/toolbox/PrivateDns.kt (adapter: read/apply via
SystemManager broker shell lane uid 2000 with settled readback,
stop-on-first-failure; speedTest resolve-once + up to 3 TLS:853
SNI+hostname-verified example.com probes). Not wired to a face
card yet (bones before skin; card = next slice); build globs
src/**/*.kt so it ships in next build automatically.
Tests: tests/PrivateDnsCoreTest.kt 38 checks red-first then
green, wired into tests/run-tests.sh; adapter compiles zero
errors vs android-35 + classes.jar; parity registry TB-1
(surface "toolbox" added to parity_gate.py), gate PASS.
Grade PARTIAL until on-device proof. NOT installed (live call).
Proof owed at install: organ line matches Settings state;
apply Cloudflare -> readback hostname one.one.one.one + DNS
resolves; apply Off -> readback Off, specifier retained; speed
test ranks catalog, unreachable last, shape vs Toolbox's own;
invalid custom host refused zero writes; broker-down fails
loudly chosen-vs-actual.
Rollback: delete src/toolbox/ + tests/PrivateDnsCoreTest.kt;
revert run-tests lines, TB-1 entry, toolbox surface. No phone
setting changed by staging.
Report: ~/workspace/your_files/omni-toolbox-first-slice-2026-12-15.md
