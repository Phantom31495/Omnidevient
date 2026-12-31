# OMNIDEVIENT — DAY 1 PROOF (2026-11-19 evening, Q49 law)

## The bones stand
- New project `~/workspace/works/projects/omnidevient/`, new package
  `com.zachery.omnidevient`, own keystore. Truly zero (Q6): no code
  carried from Ziggster Assist; framework-only, no Compose.
- Build: `./build.sh` -> `build/omnidevient-v0.1.0.apk` (737,760 B).
  apk-preflight PASS; apk-build-gate GATE PASS (dexdef: 4 manifest
  components, 1,110 classes defined, stdlib canary present,
  reference sweep clean).
- Install on the S24 via rish: `pm install` -> Success.
  versionCode=1, versionName=0.1.0 (dumpsys).

## The heart beats
- Hub secret provisioned phone-side only (44 B, stdin pipe through
  rish into the app's files dir; never printed, never left the phone).
- GOTCHA FOUND + FIXED: a shell-written file lands mode 660 owned by
  shell; the app's read failed silently (permission denied on FUSE).
  Fix: chmod 666 inside the app's own private directory. The client's
  catch-and-report path held — the face showed the plain state
  ("Heart waiting for its secret") instead of a crash.
- Hub /nodes (verified from the VM): node `omnidevient` registered,
  vitals {battery_pct: 100, charging: false, app_version: "0.1.0",
  device_uptime_s: 146179, link: "skeleton"}. Face header, fresh
  screenshot: "Hub heart LIVE · 2 beats home · skin: Spaces".

## The face renders (background display, his real screen untouched)
- proof/day1-onboarding-step0.jpg — the guided walk, step 1.
- proof/day1-main-surface.jpg — the layered surface (conversation).
- proof/day1-dashboard-live.jpg — header LIVE with beats counting.
- Crash buffer: no FATAL EXCEPTION for this package today; process
  alive (u0_a632), EngineService running (dumpsys activity services).

## Fitted on Day 1
F7 onboarding · F1 layered surface (conversation/dashboard/tools) ·
F3 themes (Spaces/Midnight/Paper, switchable, persisted) ·
E5 hub heart (register + 60 s heartbeat, 404 re-register, 401 hard
stop, UNPROVISIONED plain-reason state) · engine service + boot
receiver.

## Next: Day 2 — organs
E3 authority core (no crown) · E2 broker beside Shizuku+ ·
D1–D6 door channels · voice gate · S1/S2 pipeline skeleton.
