# FORGE PROOF — the personalization & toolkit editor (v2.3.0)

On-device proof only (his 2026-11-30 11:47 rule): fired through
Omni's own probe dispatch (`com.zachery.omnidevient.probe.FORGE`,
long-action via EngineService), verdict read from the device's own
`probe/forge.json`. No VM-side proof pass was run or used.

## forge.json — 12/12 steps ok, allOk=true (2026-11-30 ~12:40 CST)

| Step | Result | Evidence (from the JSON) |
|---|---|---|
| themeCycle | OK | theme Paper → set Paper → readback Paper → restored Paper (his current theme was already Paper; the cycle set and restored it) |
| customValueCycle | OK | device_name 'Ziggster' → ForgeProbe (readback 'ForgeProbe') → restored 'Ziggster' |
| fontScaleCycle | OK | font_scale 0.8 → 0.9 (readback 0.9) → restored 0.8 |
| validationRefuses | OK | 'banana' REFUSED as a font-scale value; nothing written |
| forceResizableCycle | OK | force_resizable_activities 1 → 1 (readback 1) → restored 1 |
| appOpCycle | OK | WAKE_LOCK on self: allow → ignore (readback ignore) → restored allow |
| freezeCycle | OK | CTS shim suspend readback=true, unsuspend readback=false |
| debloatList | OK | 492 system apps listed |
| quickShell | OK | echo readback 'forge-shell-ok' (uid 2000 broker lane) |
| logRead | OK | logcat tail read |
| nightModeRead | OK | `cmd uimode night` readback: "Night mode: yes" |
| screenOffArmed | OK (precondition) | Omni admin active=true. Stated limit, in the JSON itself: the probe does NOT fire lockNow (it would lock his screen mid-proof); the face button is the act, the probe proves the precondition |

Net effect of the proof on the device: zero — every mutation was
restored and the restorations read back.

## Suite context (same device, same day)

- FORGE row in the on-device suite: PASS.
- SYSTEM (system-manager.json): allOk=true, self-inventory reads
  "self v2.3.0 (230)"; its silent self-install restarted the
  process, so the suite's write-ahead suite.json ends at CROWN
  with complete:false — the designed behavior, same as v2.2.1.
- DASH: the suite snapshot caught a false row during a
  double-run race (first read PASS, later snapshot false);
  fired standalone immediately after: dash.json
  allCyclesOk=true, 21 rows, 14 writable. Not a regression.
- DOOR / POWERS suite rows read false by the suite's strict
  parser (their JSONs carry states, not an allOk field) — the
  same recorded behavior as v2.2.1 (entry 013); the organs' own
  files are healthy (door channels in designed states; powers
  registry re-published with the new Forge row).

## Build gates (VM, against the pulled APK — gates, not proofs)

- Phone build (build-phone.sh): kotlinc → d8 → STORED-gate
  packaging → apksigner. The script's final dex sweep cannot run
  on the phone (its hardcoded dexdump is the VM's x86-64 binary);
  the sweep ran on the VM against the pulled APK + classes.jar.
- Dex reference sweep: PASS — 12,308 classes defined, 5,496
  watched references, 0 missing.
- apk-preflight: PASS. apk-build-gate: GATE PASS (dex, dexdef —
  19 manifest components, stdlib canary present — preflight,
  align, sign v3, manifest, elf16k).
- APK: build/omnidevient-v2.3.0.apk, 17,163,227 B,
  sha256 867c3fe5bcc6727c3ecba48bbb7f0ce0dc6e51646ea6da5b7e29ab1cf093ae3f.
- Install: staged /data/local/tmp, `pm install -r` → Success
  (first attempt; no failure class encountered).
