# OMNIDEVIENT — DAY 2 · E3 AUTHORITY CORE PROOF (2026-11-25, Q49 law)

## The organ
- New code, truly zero: `src/authority/Authority.kt` (+ `src/core/OrganState.kt`,
  `src/probe/` harness). Registry of 9 operations, each declaring its rung:
  A1–A3 own-UID, B1–B3 shell, C1–C3 crown-waiting. Every row carries the
  registry law: apply → readback → revert → validate.
- Build: `./build.sh` -> `build/omnidevient-v0.2.0.apk` (750,048 B).
  apk-preflight PASS; apk-build-gate GATE PASS (dexdef: 5 manifest
  components, 1,125 classes defined, stdlib canary present, sweep clean).
  (One compile fix en route: `OPSTR_POST_NOTIFICATION` is not in the public
  android.jar — the literal op string `android:post_notification` is used.)
- Install on the S24: APK staged Termux → /sdcard/Download → rish
  `cp` to /data/local/tmp → `pm install -r` -> **Success** (exit 0).
  dumpsys: versionCode=2, versionName=0.2.0.

## Device test — one op per rung state (the study's Day-2 test)

Probe fired headless (real screen untouched):
`am broadcast -a com.zachery.omnidevient.probe.E3 -n com.zachery.omnidevient/.probe.ProbeReceiver`
-> "Broadcast completed: result=0"; process 20159 started for the broadcast;
results written to `files/probe/e3.json` (read back via rish) and logged
under tag `Omnidevient/E3`.

### Rung A — executes (own UID)
- A1 battery capacity: apply read #1 = 67, readback read #2 = 67,
  revert n/a (read-only), validate OK (both within 0..100).
- A3 own AppOps: POST_NOTIFICATION standing = MODE_ALLOWED, all steps OK.

### Rung B — executes via the broker lane (standing rish lane, per the study)
The in-app lane honestly reported LANE_NOT_FITTED (E2 not yet fitted at
E3 test time), so the shell-side proof executed the registry's declared
B1 command sequence verbatim through Shizuku+ rish:
- `settings put global omnidevient_probe day2-e3` -> put_exit=0
- `settings get global omnidevient_probe` -> `day2-e3` (readback match)
- `settings delete global omnidevient_probe` -> "Deleted 1 rows", del_exit=0
- `settings get global omnidevient_probe` -> `null` (revert validated)
B1 will be re-run through Omnidevient's own broker as part of the E2
differential proof; this file gets an addendum line when it lands.

### Rung C — waiting, honestly
- C1 apply/readback/revert = WAITING_CROWN ("awaits the crown —
  Omnidevient is not Device Owner until the handover (Q50)"),
  validate = OK (waiting state declared; not faked, not routed around).

## Crash buffer
`logcat -b crash -d | grep -i omnidevient` -> no entries after install.

## Notes from the run
- `am start-foreground-service` on EngineService from shell is refused
  ("Requires permission not exported from uid 10632") — the service is
  exported=false by design; the probe broadcast starts the process on
  its own, and the engine start path stays the Activity/boot route as
  in Day 1. Recorded, not worked around.
- Termux cannot see other apps' Android/data dirs (scoped storage);
  probe files are read via rish. Expected platform behaviour.

## Verdict: E3 PROVEN (A executes · B executes via the declared lane · C waits honestly)

## Addendum (same session, after E2 fitted)
B1 re-executed end-to-end through Omnidevient's OWN broker (see
DAY2-E2-PROOF.md): apply OK exit=0 · readback 'day2-e3' · revert OK ·
validate OK (key gone after revert). Rung B is now served by the
being's own lane; the rish route above remains the historical record
of the first fitting.
