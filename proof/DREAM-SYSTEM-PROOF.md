# DREAM — SYSTEM MANAGER PROBE (v2.0.0, 2026-11-30)

**Verdict: FAIL — probe design defect. The probe kills its own
process at step 4, before its first evidence write, so no probe
JSON exists. Device state was inspected and restored by hand;
nothing was left changed except the probe's own intended AppOp
set (WAKE_LOCK=allow, see below).**

## What happened, with evidence

The probe (`com.zachery.omnidevient.probe.SYSTEM` →
`SystemManager.runProbe`) was fired twice (2026-11-30 ~10:45 and
~10:51 CST). Neither run produced `system-manager.json`.

- After the first broadcast, logcat shows the app process dying
  at **10:46:26**: `WindowProcessController.handleAppDied`,
  `WINDOW DIED … MainActivity` (surface `$_27861` — the pid the
  smoke had launched). The process restarted under a new pid;
  after the second broadcast the pid changed again (301 → 5419).
- The crash buffer stayed **0** throughout (logcat -b crash and
  dropbox, checked before and after): these were clean platform
  kills, not crashes.

## Mechanism (read from the probe's own source)

`runProbe` accumulates steps in memory and writes its first
evidence file only **after step 6** (the write-before-risk guard
was placed before step 7, the self-install). Step 4 is the
runtime-permission cycle **on the app's own package**:
`setRuntimePermission(self, RECORD_AUDIO, grant)` then
`(…, revoke)`. Changing a running app's runtime permission state
from the shell is a platform kill: Android terminates the app
process when its permissions change (the revoke is the lethal
half). The process dies mid-step-4, the in-memory steps die with
it, and steps 5–7 never execute:

- Step 1 (app inventory) and step 2 (settings cycle) ran before
  the kill — corroborated on device: `stay_on_while_plugged_in`
  still reads **15** (the cycle writes the same value back).
- Step 3 (AppOp cycle) ran: `cmd appops get
  com.zachery.omnidevient WAKE_LOCK` reads **allow** — the value
  the step sets (the step has no revert by design).
- Step 4's revoke landed: after the runs, `dumpsys package`
  showed `RECORD_AUDIO: granted=false`, where the DOOR probe
  minutes earlier had recorded "RECORD_AUDIO granted to us:
  true".

## Restoration

`pm grant com.zachery.omnidevient android.permission.RECORD_AUDIO`
via rish; readback **granted=true**; app process alive with all
three services (EngineService, OmniAccessibilityService,
OmniNotificationListener) running. The device was left in its
pre-probe state.

## Fix direction (for a future build — NOT done in this run)

Any one of: (a) cycle the runtime permission on a *different*
package (e.g. a sacrificial house app) instead of self; (b) move
the evidence write to before step 4, like the existing
write-before-step-7 guard; (c) replace the self permission cycle
with a grant-state readback + a grant/revoke cycle on an op that
is not permission-linked. Until one of those ships in a new
build, workstream C's full cycle — intent control (5),
accessibility merge-enable (6), silent self-install (7) — is
UNPROVEN, and the SystemManager's individual mechanisms stand on
steps 1–3's device evidence plus the DASH registry cycles.
