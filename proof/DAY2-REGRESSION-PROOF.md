# Day 2 — Day 1 surface regression check (Q49)

Date: 2026-11-25 (CST) · Final Day 2 build: versionCode 9 / versionName 0.2.0
(APK 2,577,951 B; apk-preflight PASS; apk-build-gate GATE PASS)

After all five organs were fitted and the final build installed, the
Day 1 surface was re-verified end to end:

- **Hub heart fresh:** `nodes.json` node `omnidevient` last_seen
  18.1 s before the check (60 s cadence), vitals live:
  `{battery_pct: 60, charging: true, app_version: "0.2.0",
  device_uptime_s: 175695, link: "skeleton"}`.
- **EngineService running:** dumpsys shows
  `ServiceRecord{… com.zachery.omnidevient/.engine.EngineService}`.
- **Face alive on the background display:** `vscreen launch
  Omnidevient` rendered the layered surface with header "Hub heart
  LIVE · beats home · skin: Spaces" (Day 1 look, post-Day-2) —
  screenshot `proof/day2-regression-face-live.jpg` (earlier same-day
  look: `proof/day2-face-conversation-live.jpg`). Display released
  with `vscreen done`. The real screen was never touched.
- **No new crashes:** `logcat -b crash -d | grep -ci omnidevient`
  -> 0 across every Day 2 install (builds 2–9).
- **All organs re-probed on the final build:** E3 registry + rungs
  OK; E2 broker live (single server pid 22315, attach granted, exec
  uid=2000); D1 still LIVE (75+ window events counted); pipeline
  cases re-ran with identical structural outcomes.

## Verdict: Day 1 surface INTACT under the Day 2 organs.
