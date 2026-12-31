# DREAM — INSTALL, SMOKE + REGRESSION PROOF (v2.0.0, 2026-11-30)

**Install: SUCCESS.** `pm install -r /data/local/tmp/omni-v2.apk`
via rish (APK law: staged from /sdcard/Download to
/data/local/tmp first; stderr captured). The staged file's md5
(3e12fecbf2c03e95f52d470de197d99a) is byte-identical to the gated
`build/omnidevient-v2.0.0.apk` (17,080,538 bytes).
**Version readback (dumpsys package): versionName=2.0.0,
versionCode=200, lastUpdateTime=2026-11-30 10:41:44.**

## Device smoke — every entry point, none claimed from one alone

- **Activity launch: PASS.** `am start .face.MainActivity`;
  process up (pid 27861 at launch).
- **Service start: PASS.** dumpsys activity services shows
  EngineService, OmniAccessibilityService and
  OmniNotificationListener all running in the app process.
- **Heartbeats: PASS.** Hub registry node `omnidevient` fresh
  (age 41 s, then 21 s on re-check — the 30 s cycle advancing);
  vitals flowing (battery 64%). Cosmetic note: the node's
  registered meta still says version "0.4.0" — a stale
  registration string in HubClient, not a heartbeat failure.
- **Accessibility bind: PASS.** door/a11y.json connected=true in
  the new process; dumpsys accessibility lists
  OmniAccessibilityService bound; window events counting
  (775 by the DOOR probe, 2400 minutes later).
- **Broker attach (new process): PASS.** E2 probe post-install:
  binderPresent=true, attachedGranted=true, serverPid=26938,
  serverUid=2000, exec exit 0 (device evidence:
  `proof/dream-json/e2.json`). The broker had been started
  pre-install per the resume protocol (start-broker.sh) and
  survived the install, as designed.
- **Crash buffer: PASS — 0 entries** for com.zachery.omnidevient
  in logcat -b crash and in dropbox, checked after install and
  again after all probes. (The SYSTEM probe's two process deaths
  were platform permission-kills, not crashes — see
  DREAM-SYSTEM-PROOF.)

## Regression probes (JSONs in proof/dream-json/)

- **E2 (broker): PASS** — above.
- **DOOR: PASS** — D1 LIVE (connected, counting), D5 LIVE,
  D2 FUNCTION_PRESENT (RECORD_AUDIO granted at probe time),
  D3 DECLARED_NOT_DEFAULT, D4 WAITING_ENGINE, D6 DISPATCH_READY
  — the designed board, unchanged.
- **DASH: PASS** — allCyclesOk=true, 21 rows, 14 writable rows
  all CYCLE_OK with exact reverts (device name back to
  "Ziggster", font scale back to 0.8, screen timeout back to
  60000).
- **POWERS: PASS** — the tattoo registry republishes on the new
  build: 23 powers listed with their states and proof citations.
