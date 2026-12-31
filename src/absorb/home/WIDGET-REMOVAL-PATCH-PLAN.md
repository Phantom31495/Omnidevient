# Widget-removal + unified-Home patch plan — Lane D, 2026-12-23

Order (Zachary): Nexus OS Home + Omnidevient Home = ONE app; Sense pill +
MousePad floating widgets REMOVED (cursor didn't move). No phone work in
this lane. **This plan is NOT applied to existing files** — coordinator
integrates. New disjoint files only: `src/absorb/home/HomeCore.kt`,
`src/absorb/home/HomeView.kt`, `tests/HomeCoreTest.kt`, this plan.
Line numbers verified against the working tree 2026-12-23 (concurrent
lanes already landed attach choke-point gates today; this plan audits
what remains and finishes the removal so no path can resurrect either
widget).

Grade: **PARTIAL** — HomeCore host-proven (72 checks), HomeView
host-compiled; on-phone HOME/visual proof MISSING, HOME pick is
Zachary's tap. Nothing here requests a role or writes a default.

## 0. Current state found (read-only audit)

Already landed today (keep, do not revert):
- `src/sense/SenseOverlay.kt:96-110` — `attach()` detaches, forces
  persisted `enabled=false`, returns; body at 111-163 unreachable.
- `src/sense/SenseOverlay.kt:171-174` — `reattach()` = detach only.
- `src/sense/MousePad.kt:198-215` — `toggle/attachIfEnabled/attach`
  force `pad_enabled=false` + detach; body at 216-262 unreachable.
- `src/sense/MousePad.kt:112,127` — `PadCfg.enabled` default false.
- `src/sense/SenseStore.kt:34,63` — Sense config `enabled` default false.
- `src/face/MainActivity.kt:159-172,1740-1784` — deep link + Forge rows
  already say REMOVED and only detach.

Still resurrectable / misleading (this plan removes):
1. Callers still *call* attach on every service connect / deep link —
   harmless only while the gates hold; one gate edit resurrects both.
2. ~1,700 lines of unreachable overlay code still compile into the APK
   (`SenseOverlay.kt` 484 lines, `MousePad.kt` 1,238, `SenseRadialView.kt`
   732) — dead weight, and `build.sh:93` (`find src -name '*.kt'`)
   compiles all of it.
3. `cat:mouse` still in the outer ring (`SenseGeometry.kt:105,123`) and
   `SenseOverlay.kt:275-279` still routes it to `MousePad.toggle`.
4. Forge still offers dormant size/opacity/ring config
   (`MainActivity.kt:1745-1784`) — a settings surface for a removed
   widget invites re-enabling.
5. Probes still grade "overlay attached" as health
   (`SenseProbe.kt:50-58`, `A11yFullProbe.kt:123-129`) — after removal,
   attached=true is the FAILURE, not the pass.

## 1. Unified Home integration (one app)

No manifest change needed for the component: `AndroidManifest.xml:224-239`
already declares the single HOME activity `.roles.HomeActivity`
(MAIN+HOME+DEFAULT, singleTask, excludeFromRecents). Nexus
(`com.nexusos.home`) gets NO component in this APK — it is absorbed as
a face, per `HomeCore.HOME_COMPONENT` / `HomeCore.NEXUS_PKG`.

| # | File:line | Change |
|---|---|---|
| H1 | `src/roles/HomeActivity.kt:44-199` (whole class body) | Replace clock/doors/list rendering with `setContentView(HomeView.build(this, host))`. Host impl: `catalog()` = PackageManager LAUNCHER query (existing `loadApps()` at 155-168, mapped to `HomeCore.AppItem`, merged via `HomeCore.mergeCatalogs(nexusRead, omniRead)` + `Codec.apply`); `launch()` = existing intent code at 183-193 + `recordLaunch` persist; `fireRing(id)` = `SenseActions.fireById` on a thread (same as `SenseOverlay.kt:282-287`); `middleRing()` = `SenseActions.middleRing(this)` mapped to `RingDrawer.Segment(id,label,1)`; `liveToggles()` = live wifi/bt/airplane/dnd reads; `toggleInApp()` = torch/omni-watch. Keep `onResume` reload (175-180). |
| H2 | `src/roles/HomeActivity.kt:24-42` (doc comment) | Rewrite: Nexus face + Omni doors = one Home; delete "Nexus OS Home remains the Dec 13 pick" / "Nexus-face-ready" wording. |
| H3 | `AndroidManifest.xml:224` comment | "HOME face (Nexus-face-ready minimal launcher)" → "HOME — the one unified Home (Nexus face + Omni), Zachary 2026-12-23". No attribute changes. |
| H4 | `src/roles/RoleLogic.kt:38-47` | Home RoleDef label/tapWords: "Home app (Nexus + Omni, one app)"; component unchanged (`$PKG/.roles.HomeActivity`). |
| H5 | `tests/run-tests.sh` (append) | Add HomeCore suite: `"$KOTLINC" src/absorb/home/HomeCore.kt tests/HomeCoreTest.kt -include-runtime -d "$OUT/home-core-test.jar"` + `java -jar`. (Lane D did not edit run-tests.sh — disjoint rule.) |
| H6 | Nexus retirement (separate, his tap) | After unified Home passes on-phone parity: Zachary picks Omnidevient in Settings → Default apps → Home app, then Nexus APK uninstall is his pick. No retirement before parity (insides doctrine). |

Home state file: face owns `filesDir/home/state.txt` written with
`HomeCore.Codec.encode` on pin/folder/launch, read with `Codec.decode`
+ `Codec.apply` at catalog load. No new permission.

## 2. Widget removal — exact changes, in order

### 2a. Stop calling attach (callers first, so gates become belt-and-braces)
| # | File:line | Change |
|---|---|---|
| W1 | `src/door/OmniAccessibilityService.kt:57-67` | Delete both attach calls + stale comment 57-61; keep one line: `try { SenseOverlay.detach() } catch…; try { MousePad.detach() } catch…` with REMOVED comment. Keep Lightspeed line 71 and HandsWatch line 74 untouched (separate lanes/orders). |
| W2 | `src/door/OmniAccessibilityService.kt:129-140` | Delete `SenseOverlay.noteTyping()` (135) and `noteForeground(pkg)` (139) calls; keep SenseActions macro capture (140-150) — macros survive, pill doesn't. |
| W3 | `src/door/OmniAccessibilityService.kt:190-203` | `pushSenseState()`: keep health computation for state file/probe, delete `SenseOverlay.noteA11yState(...)` call (198-201); or delete function + its callers at 75,88,110,166,174 if coordinator prefers. |
| W4 | `src/face/MainActivity.kt:163-172` | `handleDeepLink`: replace body with `HomeCore.FloatingWidgetPolicy.deepLinkTarget(host)` routing — `pad/watch/home/ring` → start `.roles.HomeActivity`; delete MousePad/SenseOverlay calls at 168-169. |
| W5 | `AndroidManifest.xml:56-57` comment | "(watch/home/pad)" → note pad/watch now land on unified Home, attach nothing. No intent-filter change (scheme handler stays). |

### 2b. Delete the dead overlay bodies (after 2a compiles)
| # | File:line | Change |
|---|---|---|
| W6 | `src/sense/SenseOverlay.kt:111-163` | Delete unreachable attach body. Then delete now-unused privates: `clamped` 88-94, `snapAndSave` 195-225, `buildRings` 229-239, `prepareOpen` 243-256, `restorePill` 258-269, `onFire` 271-288, sheet code 290-484, `noteTyping/noteForeground/refreshDim/setGlow` 176-193, fields 43-52. End state: ~40-line tombstone object with `attached=false`, `attach()=detach()+force-off`, `detach()`, `reattach()=detach()` — or delete file entirely once W1-W4 + W9 land and grep shows zero callers. Coordinator picks; tombstone is safer for one release. |
| W7 | `src/sense/MousePad.kt:216-262` | Delete unreachable attach body. Then the pad/cursor Compose surfaces + `PadCfg` (95-141) + `applyWindowShape` (174-187) are dead: delete file once W8 lands. `cursorX/cursorY/leftClick/rightClick` are the only live exports (see W8). |
| W8 | `src/sense/FocusTraversal.kt:150-153` | Replace MousePad cursor-lane fallback with direct accessibility gesture dispatch (`OmniAccessibilityService.instance.dispatchGesture` at e.cx/e.cy) — traversal must not depend on the removed pad. This is the one functional (not just cosmetic) dependency. |
| W9 | `src/sense/SenseRadialView.kt` (732 lines, whole file) | Delete after W6 (only SenseOverlay referenced it; `src/viewpoint/ComposeSurfaces.kt:45,94` mentions are comments — update wording). Ring drawing now lives in `HomeView.RingDrawerView`. |
| W10 | `src/sense/SenseGeometry.kt:105,123` | Remove `SegmentSpec("cat:mouse","Mouse")` from OUTER and its icon mapping. Keep INNER/OUTER/clamp code if ring drawer reuses labels; `HomeCore.RingDrawer` already drops cat:mouse defensively. |
| W11 | `tests/SenseGeometryTest.kt` | Update any OUTER-size/cat:mouse expectations to match W10. (Not edited by Lane D.) |

### 2c. Forge + probes tell the truth
| # | File:line | Change |
|---|---|---|
| W12 | `src/face/MainActivity.kt:1740-1784` | Replace dormant Sense config block (size/opacity fields 1746-1755, apply 1756-1764, ring toggle 1773-1779) with one read-only row: "Sense pill + MousePad: REMOVED 2026-12-23 — rings live in Home (long-press). Sense enabled=… attached=… MousePad attached=…" + keep erase-usage act (1780-1784, still valid) and confirm-off act (1765-1772) for one release, then delete. |
| W13 | `src/sense/SenseProbe.kt:50-58` | Invert step: pass iff `!SenseOverlay.attached && !cfg.enabled`, label `overlayRemoved`. Rings/macros/scripts steps unchanged. |
| W14 | `src/door/A11yFullProbe.kt:123-129` | `senseHosted` → `senseRemoved`: pass iff `!senseAttached`; detail says removed 2026-12-23, rings in Home. |
| W15 | `src/face/Powers.kt:55` | Update liquid-glass power text: Sense radial → Home ring drawer; remove pill claim. |
| W16 | `src/appsense/AppSense.kt:30,142,165` + `AppSenseCore.kt:6,18,202` | Comment-only: pill → Home ring drawer as proposal surface. No logic change. |

### 2d. Persisted-state cleanup (one-time, on first run after integration)
- Sense `config.json` `enabled` and prefs `pad_enabled`: already forced
  false by gates; after W6/W7 delete the keys instead of writing them.
- Do NOT delete Sense usage/macros/scripts stores — ring drawer +
  SenseActions still consume them.
- `HomeCore.FloatingWidgetPolicy.decide(...)` is the permanent choke
  point if any future attach path is proposed: answer stays no until
  Zachary re-orders a floating widget.

## 3. Verification gate for coordinator
1. `grep -rn "SenseOverlay\.\|MousePad\.\|SenseRadialView" src/ --include=*.kt`
   → only tombstone/detach/probe-removed lines remain.
2. `tests/run-tests.sh` green incl. new HomeCore suite (72 checks).
3. Full `build.sh` green (note: `build.sh:93` auto-compiles
   `src/absorb/home/*` — intended; HomeCore+HomeView already
   host-compiled by Lane D).
4. On-phone (his tap / phone lane, NOT this lane): install, confirm no
   pill/pad on boot/service-connect/deep-link `omnidevient://pad`,
   long-press Home opens ring drawer, HOME pick in Settings.
5. Differential: same ring segment fired from Home drawer vs old pill
   → same SenseActions result/log. Until then grade stays PARTIAL.

## 4. Explicitly NOT touched
Lightspeed overlay (`src/sense/LightspeedOverlay.kt`, default-off,
separate order), HandsWatch flash overlay, accessibility service
itself, SenseActions/SenseStore data, Nexus APK on phone, HOME holder.
