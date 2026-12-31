# SYSTEM probe — v2.1.0 update (supersedes the v2.0.0 FAIL)

- Date: 2026-11-30 ~11:27 CST. Evidence: on-device `probe/system-manager.json` (versionCode 210).
- Verdict: **PASS** — allOk=true, 7/7 steps: broker shell ✓, screen timeout round trip ✓,
  permission cycle ✓ (target moved to non-running `com.android.cts.priv.ctsshim` — the v2.0.0
  probe revoked a permission from the RUNNING Termux and broke its own transport),
  appops round trip ✓, package disable/enable round trip ✓ (self-healed by design),
  settings round trip ✓, silent self-install ✓ (staged APK + lastUpdateTime/version readback).
- Fix class: evidence is now flushed to disk after EVERY step (write-ahead) — the v2.0.0 probe
  kept evidence in memory and the self-install restarted the process before any write.
- Regressions on v2.1.0 (same JSON set): A11Y 5/5 PASS · FOLD ok · E2 ok · DASH ok ·
  POWERS 11 rows ok.
