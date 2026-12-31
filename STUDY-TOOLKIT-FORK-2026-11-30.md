# STUDY — Toolkit Fork: Powers Tattoo → THE FORGE (2026-11-30)

Zachary's order (Omni side chat, 2026-11-30 ~12:31 CST): "The tattoo
power needs name and functionality changes where it's actually a
personalization custom interactive editor-like, and should do the
same thing as every ADB/root toolkit / Essentials / 80bee / and any
other thing found in the corpus, with actual forked code."

Study-before-code: this map was written BEFORE the Forge code.
Every function below names (a) the corpus app, (b) its function,
(c) the exact corpus source files used as the fork base, (d) the
Omni module that carries the fork, (e) the execution rung and the
readback that verifies it. Functions are re-implemented natively
inside Omnidevient (REBUILD = ABSORPTION) — the corpus code is the
working reference, never pasted smali.

## The rename

- OLD: "Powers" layer / "the tattoo" — a read-only registry listing
  each power with its proof state (src/face/Powers.kt, rendered by
  MainActivity.renderPowers; probe ACTION_POWERS → powers.json).
- NEW: **THE FORGE** — the personalization & toolkit editor. The
  layer becomes interactive: every row edits, applies, or runs
  something real, with its rung shown and its result read back.
  The Powers registry data survives as the Forge's evidence strip
  (proof states still published by the POWERS probe to powers.json;
  the registry itself is evidence, not a control surface).
- Sweep regression updated to match (SweepProbe taps "Show forge
  layer" and expects the Forge header) — recorded here so the
  rename is a deliberate harness change, not a silent break.

## Corpus verification notes (firsthand, this run)

- apkindex.db (~/workspace/apk-lab/apkindex/) was queried directly:
  24 indexed packages. Toolkit-relevant: com.legendsayantan.adbtools,
  in.sunilpaulmathew.ashell, io.github.muntashirakon.AppManager,
  moe.shizuku.privileged.api, eu.sisik.hackendebug,
  com.coderGtm.yantra.pro, dev.argus, com.llamalab.automate.
  Queries for packages LIKE %bee%, %sameera%, %essential% returned
  ZERO rows.
- Decompiled trees on disk (~/workspace/apk-lab/backups/<pkg>/,
  apktool output): com.aistra.hail, com.zacharee1.systemuituner,
  com.xayah.databackup, com.f0x1d.logfox, com.absinthe.libchecker,
  com.android.geto, com.rosan.dhizuku + everything in the index.
  No directory named for Essentials or any "bee" app exists there.
- com.sameerasw.essentials IS installed on the phone — it appears in
  the on-device proof ledger (PROOF-LEDGER.json, e2 settingsExec:
  its ScreenOffAccessibilityService and SplitScreenShortcutService
  sit in enabled_accessibility_services) — but it is NOT decompiled
  anywhere in the corpus found this run. See the Essentials section
  for what that means for its fork base.
- "80bee": NOT IDENTIFIED in the corpus (see its section).

## 1. Majician — com.majician.app (shell-tweak catalog)

Fork base (exact files):
- ~/workspace/apk-lab/rea-batch-2026-11-18/analysis/majician.md
  (A1–A12 absorb map; source verification §0)
- ~/workspace/apk-lab/rea-batch-2026-11-18/jadx/re-majician/sources/com/majician/app/data/CommandRepository.java
  (the full catalog — command templates extracted firsthand below)
- ~/workspace/goals/ziggy-assist-system-utility-app/files/PARITY-MAJICIAN-ADBTOOLS-2026-11-19.md (M1–M5)

Functions → Forge (all rung B, broker shell; mechanism = settings/wm/cmd
templates with the readback + revert fields Majician lacks — the
TweakRegistry law, now with CUSTOM values from the editor, validated
at the registry layer as the parity plan prescribes):
- M1 tweak rows as an editable registry: device_name, bluetooth_name
  (secure), net_hostname, animation scales ×3, font_scale,
  stay_on_while_plugged_in, show_touches, policy_control (immersive),
  mock_location — FORKED into Forge personalization rows over
  TweakRegistry's proven mechanisms (src/dashboard/TweakRegistry.kt)
  + SystemManager.setSetting's settled readback.
- Battery spoof rows (dumpsys battery set level/plugged/reset):
  Majician carries them; Omni's editor carries them as toolkit
  actions with dumpsys battery readback and a Reset that restores
  real battery state (dumpsys battery reset + unplug).
- Display size/density (wm size/density %s + reset): editor rows
  with wm readback (wm size / wm density print the current value).
- Dark mode (cmd uimode night %s): editor row, readback cmd uimode
  night (prints current mode).
- Doze force-idle (dumpsys deviceidle force-idle): toolkit action,
  readback dumpsys deviceidle get deep + step back out via
  dumpsys deviceidle unforce.
- M2 carrier picker / M3 city picker: NOT forked as datasets —
  carrier spoofing writes telephony identity keys and the city
  picker's original apply was HOLLOW (recorded in the parity plan);
  Omni does not ship hollow or identity-spoofing rows. Recorded as
  a deliberate exclusion, not a silent drop.
- M5 search + category filter: the Forge face groups by section
  (the editor's categories); a search field is face scope creep for
  this build — sections serve the filter role. Recorded.

## 2. ADB Tools = ShizuTools — com.legendsayantan.adbtools

Identity verified firsthand: res/values/strings.xml in its apktool
tree declares app_name = "ShizuTools" (the brief's "ShizuTools-type"
app IS this package; the parity doc's "ADB Tools" is the same app).

Fork base (exact files):
- ~/workspace/apk-lab/backups/com.legendsayantan.adbtools/res/values/strings.xml
  (feature descriptions: desc_adb_shell, desc_debloater,
  desc_lookback, desc_mixedaudio, desc_soundmaster,
  desc_universalpip, desc_themepatcher, desc_intent_shell)
- ~/workspace/goals/ziggy-assist-system-utility-app/files/PARITY-MAJICIAN-ADBTOOLS-2026-11-19.md (A1–A7)

Functions → Forge:
- LocalShell (raw shell execution): already native as the F5
  console; the Forge adds a quick-shell row (type a command → run
  through BrokerLane → output read back on the face). A-shell fork
  (§5) lands in the same row.
- Debloater (A1): per-app editor actions — disable-for-user
  (pm disable-user, readback via pm list/dumpsys enabled state),
  suspend, and uninstall-for-user (pm uninstall --user 0) behind a
  two-step in-editor confirm (his explicit word at the moment of
  use; SystemManager's no-destructive-exposure law is satisfied by
  the confirm + the Restore action: pm install-existing, readback).
- LookBack (A5 in parity = screen/app lookback; strings describe
  app DOWNGRADE — "Seamlessly downgrade apps to older versions"):
  forked as install-with-downgrade (pm install -r -d) over
  SystemManager.installAndVerify's version readback. The probe
  exercises it on Omni's own staged APK (same version: -d accepted,
  readback unchanged version).
- UniversalPiP (A2): force-resizable activities toggle
  (settings put global force_resizable_activities) with settings
  readback — the shell-reachable half; per-app PiP entry still
  depends on the app's own PiP support, stated on the row.
- MixedAudio / SoundMaster (A3/A4): NOT forked this build. The
  decompile's mechanism (per-app audio focus/output routing) has no
  equivalent reachable from the shell rung without the app's own
  audio-service hooks; shipping a settings-shaped imitation would
  be a hollow row. Recorded as held with reason, per the parity
  plan's own rule ("parity means doing the real thing").
- ThemePatcher (A6): Oppo/OnePlus/Realme theme stores only — no
  target exists on his Samsung; the parity plan already records
  this verdict. Not shipped; recorded.
- IntentShell: raw commands through intents behind an access key —
  Omni's equivalent is its exported probe/console surfaces, which
  are already keyed to the app; not duplicated. Recorded.

## 3. Hail — com.aistra.hail (freeze toolkit)

Fork base: ~/workspace/apk-lab/backups/com.aistra.hail/res/values/strings.xml
(action_freeze/unfreeze family; mode_dhizuku_hide/suspend,
mode_island_hide/suspend, mode_owner_hide/suspend — the rung ladder
in its own strings) + the local_android_privileged_access skill's
ladder mapping (hide = Device Owner only; suspend = owner or
privileged; disable = root or shell).

Functions → Forge (per-app editor):
- Freeze = pm suspend (rung B) with suspended-state readback —
  already proven as ResourceManager.setSuspendedVerified; the
  Forge surfaces it per-app beside Unfreeze (pm unsuspend).
- Disable mode = pm disable-user where the platform allows;
  platform refusals on protected packages report the platform's
  own words (proven behaviour from the RESOURCE probe history).
- Hide mode = HELD AT RUNG C (Device Owner): Omni is not the
  owner; the row shows held-at-rung with that reason. Never faked.

## 4. SystemUI Tuner — com.zacharee1.systemuituner

Fork base: ~/workspace/apk-lab/backups/com.zacharee1.systemuituner/
(apktool tree). Its function class is settings-shaped system-UI
control; the forked rows use the platform mechanisms its features
reduce to, executed through Omni's settings law:
- Status-bar icon blacklist: secure icon_blacklist (comma list) —
  editor row: read current list, set a list, read back, clear.
- Immersive mode: global policy_control (shared with Majician M1).
- Night mode: cmd uimode night (shared with Majician).
- Demo mode: settings put global sysui_demo_allowed + broadcasts —
  NOT forked: demo mode is a retail-showcase state; recorded as
  excluded with reason (it falsifies the device's displayed state,
  the opposite of this app's readback honesty law).

## 5. aShell — in.sunilpaulmathew.ashell

Fork base: ~/workspace/apk-lab/backups/in.sunilpaulmathew.ashell/
(app_name "aShell"; a Shizuku/ADB shell terminal). Fork = the
Forge quick-shell row (§2 LocalShell): BrokerLane.exec IS Omni's
grown equivalent of aShell's Shizuku shell session.

## 6. App Manager — io.github.muntashirakon.AppManager

Fork base: ~/workspace/apk-lab/backups/io.github.muntashirakon.AppManager/res/values/strings.xml
(app_ops, block_trackers, block_unblock_components, debloat lists
AOSP/Carrier/Google/OEM, backup_extras).
Functions → Forge:
- App ops per app: the per-app editor's op rows (mode picker over
  SystemManager.setAppOp's parse readback) — App Manager's core.
- Block trackers/components: component disable via pm disable on a
  component is platform-refused for other apps' components from
  the shell rung in the general case; the honest fork is per-app
  level control (suspend/disable) + appops. Component-level rows
  are recorded held-at-rung where the platform refuses, with its
  words — the probe samples one attempt and records the verdict
  either way.
- Debloat lists: the Forge debloat section lists system apps
  (the list IS the function; actions per §2 Debloater).

## 7. Essentials — com.sameerasw.essentials (NOT in corpus)

Status, plainly: installed on his phone (proof-ledger evidence:
its ScreenOffAccessibilityService + SplitScreenShortcutService are
enabled accessibility services) but NO decompiled source, APK, or
index entry exists in the corpus searched this run (apkindex.db
package query: 0 rows; backups/: no directory; INTEGRATION-MANIFEST
grep: no hit). There is therefore no corpus code to fork for it.
Its function CLASS is known from its own on-device components —
quick-settings tile utilities: screen-off, split-screen shortcut,
caffeine-style keep-awake, and tile toggles. The Forge implements
that class natively from Omni's own already-studied mechanisms
(recorded as class-fork, not code-fork — the distinction is kept
honest in the log):
- Screen off now: DevicePolicyManager.lockNow() — Omni's admin
  receiver IS active (crown probe: isAdminActive=true), rung =
  own admin. Verified by the display state readback (dumpsys
  power mWakefulness) after firing... NOTE: firing lockNow in the
  probe would lock his screen mid-proof; the probe verifies the
  admin-active precondition + the call path WITHOUT firing it
  during the suite (the face button fires it on his tap). The
  probe records this as a stated limit, not a pass.
- Keep-awake (caffeine class): stay_on_while_plugged_in cycle via
  settings law (already a TweakRegistry row).
- Split-screen: accessibility global action is not a platform
  global action for split-screen on this build; the working route
  is the intent/activity start in split-screen mode — recorded as
  face-only (opens Settings in split via am start --windowingMode
  is not shell-stable); NOT shipped as a row this build. Recorded.

## 8. "80bee" — NOT IDENTIFIED

Searches run this run (firsthand): apkindex.db package query
(%bee% → 0 rows); backups/ directory listing (no bee-named app);
INTEGRATION-MANIFEST.md grep (no hit); harvest-2026-11-26 files
grep (only com.maybeknott.maybeedgescanner matched "be" — a
different app, an edge scanner, not a toolkit); workspace md/json
grep for "80bee" (no hit). The name matches nothing in the corpus.
Per the brief: recorded plainly as unidentified — nothing was
guessed, nothing was built for it. If Zachary names its package,
its functions fold into the Forge under this same map.

## 9. Other corpus toolkits (from the index + backups)

- Shizuku (moe.shizuku.privileged.api): the privilege engine
  itself — Omni's broker already forks its pattern (E2, proven).
- Dhizuku (com.rosan.dhizuku): crown-lending proxy — rung C,
  held with the crown; recorded, not forked.
- Hack & Debug (eu.sisik.hackendebug): wireless-ADB tooling —
  its function class (ADB over network) is Omni's lane layer, not
  a face editor function. Recorded.
- LogFox (com.f0x1d.logfox): logcat via Shizuku UserService —
  forked as the Forge's read-only "recent log" row (BrokerLane
  logcat -d tail; READ_LOGS-class read at rung B).
- LibChecker (com.absinthe.libchecker): per-app component/lib
  inventory — forked into the per-app editor's Detail view
  (SystemManager.appDetail: permissions + state, already native).
- Geto (com.android.geto): per-app settings profiles — its class
  is covered by the per-app editor's op rows; profile persistence
  not forked this build. Recorded.
- DataBackup (com.xayah.databackup): root-class backup — held at
  rung (root) for real data; not forked. Recorded.
- Yantra (com.coderGtm.yantra.pro): ADB-command launcher —
  command-launcher class already native as the catalogue/console.

## 10. Addendum — full-corpus inventory (research child, disk-verified)

- **TinyKit — io.github.order52.tinykit** (jadx tree:
  ~/workspace/apk-lab/rea-batch-2026-11-18/jadx/re-tinykit/sources/io/github/order52/tinykit/):
  multi-tool toolkit — Bloat (debloat catalog with safety ratings),
  Firewall, PermGuard (AppOps guard), Doze, Channels, Mixer, and a
  Tweak enum (AD_DNS, GRAYSCALE, EXTRA_DIM, MIC_CAM_OFF, HIDE_DEV,
  USB_DEBUG, FREE_HOTSPOT, NO_SCAN...). FORKED into the Forge:
  private-DNS row (settings global private_dns_mode/specifier —
  the AD_DNS class), grayscale row (secure
  accessibility_display_daltonizer_enabled/daltonizer — settings
  law), debloat safety posture (list + reversible actions only).
  Dev/USB-debug visibility rows are NOT shipped as writable:
  adb_enabled is the lane the proof stands on (TweakRegistry
  already declares it read-only for exactly that reason).
- **Canta — io.github.samolego.canta**: no decompile in apk-lab,
  but an upstream SOURCE clone exists at ~/workspace/tools/canta/
  (debloat via Shizuku: uninstall-for-user). Its debloat model
  corroborates the Forge debloat design (§2).
- **SD Maid SE — eu.darken.sdmse**: harvest queue only
  (~/workspace/apk-lab/harvest-2026-11-26/curated.json); no APK or
  tree in the corpus. Recorded; nothing forked (no code to fork).
- **Bugjaeger = eu.sisik.hackendebug** (§9's "Hack & Debug"): an
  ADB/fastboot CLIENT for other devices — not a face function;
  recorded.
- **App Manager** (§6) exact fork base:
  ~/workspace/apk-lab/backups/io.github.muntashirakon.AppManager/smali_classes5/io/github/muntashirakon/AppManager/
  (subpackages adb/ apk/ backup/ batchops/ debloat/ details/
  intercept/ logcat/ permission/ profiles/ …).
- **Hail** (§3) exact fork base (lane-mapped, R8-obfuscated):
  backups/com.aistra.hail/smali/mv0.smali (freeze dispatcher),
  ku1.smali (Shizuku gateway: force-stop, AppOps, suspend),
  qo0.smali (Device Owner holder). The lane confirms: hide via
  Shizuku works ONLY when Shizuku runs as root — at shell rung,
  hide is held (root/DO), exactly as §3 records.
- **ShizuTools** (§2) exact fork base:
  backups/com.legendsayantan.adbtools/smali/com/legendsayantan/adbtools/
  (DebloatActivity, PipStarterActivity, MixedAudioActivity,
  SoundMasterActivity, LookbackActivity, ThemePatcherActivity,
  lib/ShizukuRunner.smali — its shell executor; Omni's BrokerLane
  is the grown equivalent).
- Bottom line from the inventory: every corpus toolkit bottoms out
  in (1) Shizuku shell uid 2000, (2) a WRITE_SECURE_SETTINGS grant,
  (3) Device Owner DPM, or (4) su/root. The Forge executes through
  (1) + Omni's own grants, shows (3) as held-at-rung C, and (4) as
  held-at-root. No fifth mechanism exists in the corpus.

## Omni modules carrying the fork (build v2.3.0)

- src/forge/Forge.kt (NEW): the editor's function registry —
  every row: id, section, name, source app, rung, held state +
  reason, executor. Executors call SystemManager / TweakRegistry /
  ResourceManager / BrokerLane only (the proven lanes).
- src/face/MainActivity.kt: powers layer → Forge layer
  (renderForge): personalization rows with custom-value inputs
  (theme, device name, font scale, animation scales, screen
  timeout, stay-awake, show touches, dark mode, immersive,
  icon blacklist), toolkit sections (per-app editor with package
  input + action buttons; debloat list action; quick shell;
  battery spoof + reset; wm size/density; doze force/unforce;
  log tail), held rows shown as text with reasons (face law),
  evidence strip at the bottom (Powers registry states).
- Probe: ACTION_FORGE → Forge.runProbe → probe/forge.json;
  Suite gains a FORGE row (before SYSTEM, which stays last);
  SweepProbe expectations updated for the rename.
- Powers.kt: header updated (registry = evidence data for the
  Forge); POWERS list gains the Forge row after proof.
