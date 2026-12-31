# FULL RELEASE — SKIN PROOF (F2 dashboard + face sweep + tattoo)

Build under test: **v0.5.1 (versionCode 37)**, built ON THE PHONE
(Termux kotlinc/d8/aapt2/apksigner; android.jar + d8.jar staged
md5-verified from the VM's build-tools 35). Gates on the pulled APK:
apk-preflight PASS · apk-build-gate GATE PASS · dex reference sweep
PASS (12,125 defined classes, 5,496 watched references, 0 missing).
Installed via rish `pm install -r` from /data/local/tmp → Success;
dumpsys confirms versionName 0.5.1.
Run date: 2026-11-28 23:03–23:37 CST. Full reasoning trail:
FULL-RELEASE-LOG.md entries 005–009.

## Broker (the lane every skin proof rides) — VERIFIED LIVE
Restarted after install by the documented standing route (rish
app_process from /data/local/tmp/omni.apk). Two independent witnesses:
- `ps -A`: pid 8053 (later 14616 after a deliberate restart), uid 2000,
  name `omnidevient_broker`.
- E2 probe JSON: binderPresent=true, alive=true, serverPid matches ps,
  attachedGranted=true, serverUid=2000, `id` exec exit 0
  (uid=2000(shell) … context=u:r:shell:s0), settings exec exit 0 with
  the device's real accessibility-services list.
This closes the long-owed broker verification on the current build.

## F2 — the full tweak registry (DASH probe, dash.json read back via rish)
**allCyclesOk = TRUE — 21 rows, 6 pages, 14 writable, every writable
row CYCLE_OK; every read-only row returned its live device value.**
Pages: System · Display & windowing · Developer & ADB · Per-app ·
Hidden settings · Experimental.
Real values applied and reverted EXACTLY (before → test → after):
- device_name: "Ziggster" → "Omnidevient" → "Ziggster"
- screen_off_timeout: 1800000 → 600000 → 1800000
- window/transition/animator scales: 1 → 0.5 → 1 (×3)
- font_scale: 0.8 → 0.85 → 0.8
- stay_on_while_plugged_in: 15 → 3 → 15
- show_touches: null → 1 → null
- probe keys (global/secure/system + experimental ×2): null → on → null
- per-app MOCK_LOCATION op (own package): default → ignore → default
Read-only evidence rows: adb_enabled=1, development_settings_enabled=1,
POST_NOTIFICATION op="allow" (permission-linked — see below),
RECORD_AUDIO op="foreground", default_input_method=Samsung HoneyBoard,
enabled_accessibility_services and enabled_notification_listeners read
live (Omni's own listener confirmed enabled).
One honest failure on the v0.5.0 run, fixed in v0.5.1: the first
writable per-app row used POST_NOTIFICATION, whose standing is
permission-linked on modern Android (appops set exits 0, standing
stays "allow"). The registry law caught it; the writable row moved
to MOCK_LOCATION and POST_NOTIFICATION became a labeled read-only
row. The v0.5.1 run above includes the fix — allCyclesOk=true.

## Tattoo (POWERS probe, powers.json read back via rish)
18 powers republished from the device: 14 PROVEN · 3 PROVEN WITH
LIMITS · 1 UNPROVEN (H4 real-display dispatch — gated behind his word
for the real screen, Q23, by design). The registry's citations were
corrected to the proof files this release actually produces.

## Hands re-proof (H1/H2, hands.json) — after the diagnosis below
framesReceived=9,651 on the session; fusion cases classified exactly
as designed: control-own-face PIXEL_ONLY_CANVAS (38 OCR elements,
ink 0.137), gpu-black-case GPU_BLACK_BOTH, reader-miss-case
PIXEL_ONLY_CANVAS (81 OCR elements), canvas-text-case
PIXEL_ONLY_CANVAS (6 OCR elements).

## The sweep — honest state, diagnosed to the root
First v0.5.1 sweep: 32/34 buttons UNEXERCISED, frames read ocr=0.
Diagnosis (FULL-RELEASE-LOG entries 007–008, each step evidenced):
1. The device was DOZING (mWakefulness=Dozing) — the compositor does
   not feed an off-screen virtual display in doze; the first session
   starved. Woken per his standing phone-work session setup.
2. The fused reader hard-gates on the D1 accessibility service; D1
   was NOT in the device's enabled list tonight (it was on Day 2/3).
   Re-fitted through the app's own DOORFIT act (d1Append ok,
   d1EnableFlag ok, d5Allow ok); DOOR probe then reported D1 LIVE
   (connected=true, 125 window events).
3. With frames flowing, the sweep's second run exercised
   "Send message to the being" end-to-end (typed line sent, reply
   rendered — see the filed frame), but layer buttons still read
   "not in frame" at ocr=38. A pulled frame
   (proof/sweep-convo-after-2026-11-28.png, eyeballed) shows why:
   the face renders perfectly, but Android buttons ALL-CAPS their
   labels and the narrow strip buttons wrap mid-word ("SHOW
   DASHBOA / RD LAYER"), so the sweep's single-element
   `contains(needle)` oracle can never match. A sweep-oracle
   defect, not a face defect.
Fix (in the release build): SweepProbe.find() gained a second pass —
squashed-text accumulation in reading order across wrapped lines.
The re-sweep runs against v1.0.0 as part of the release smoke and
its result is reported in FULL-RELEASE-REPORT.md; until then the
skin power keeps its PROVEN WITH LIMITS state for the sweep leg,
while the face itself is visually proven by the filed frame and
the DASH/POWERS/HANDS proofs above.

## Door state after fitting (DOOR probe)
D1 LIVE · D2 FUNCTION_PRESENT (recognizer available, RECORD_AUDIO
granted) · D3 DECLARED_NOT_DEFAULT (his current default assistant
is another app — reported, not seized) · D5 listener enabled ·
D4/D6 as the board states. Full door.json read back via rish.
