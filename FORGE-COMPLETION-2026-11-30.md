# FORGE COMPLETION — the Powers tattoo rebuilt as The Forge

**Order:** Zachary, Omni side chat, 2026-11-30 ~12:31 CST.
**Shipped:** Omnidevient **v2.3.0 (versionCode 230)**, installed on
the S24 and proven on-device the same day.

## The name change

- **Old:** the Powers tattoo — the powers registry layer (a
  read-only listing of powers with proof states).
- **New:** **THE FORGE** — the personalization & toolkit editor.
  The tab reads "Show forge layer"; the dashboard steering button
  reads "Open the Forge (personalization & toolkit editor)".
- The registry survives as the Forge layer's evidence strip (and
  `powers.json` still publishes) — evidence kept, listing demoted.

## Study before code

`STUDY-TOOLKIT-FORK-2026-11-30.md` — written before Forge.kt.
Every toolkit below was verified in the corpus firsthand
(apkindex.db, decompiled trees, lane analyses, the Majician/ADB
Tools parity doc) and cross-checked by a full-corpus inventory.

## Fork coverage

| Corpus app | Forked into the Forge |
|---|---|
| Majician (com.majician.app) | The editable-settings editor: device/BT/host names, font + animation scales, screen timeout, stay-awake, show-touches + battery spoof/reset, wm size/density, night mode, immersive, doze force-idle — with custom values, validation, and settled readback (the two layers the original lacks). Carrier/city pickers NOT forked (identity spoofing; city apply was hollow in the original) |
| ShizuTools / ADB Tools (com.legendsayantan.adbtools) | Debloater (list, disable-for-user, uninstall-for-user with two-step confirm, restore), LookBack downgrade install (`pm install -r -d` + version readback), force-resizable (UniversalPiP's shell half), quick shell (LocalShell). MixedAudio/SoundMaster HELD (no shell mechanism); ThemePatcher HELD (no Samsung target) |
| Hail (com.aistra.hail) | Freeze = suspend at shell rung, with readback; auto-freeze class already lives in ResourceManager. Hide HELD at rung C/root — its own lane analysis confirms hide needs DO or root-mode Shizuku |
| App Manager (io.github.muntashirakon.AppManager) | Per-app detail, runtime permission grant/revoke, AppOps set with parse readback, force-stop, disable/enable |
| SystemUI Tuner (com.zacharee1.systemuituner) | icon_blacklist editable row, immersive rows. Demo mode NOT forked (falsifies displayed state) |
| TinyKit (io.github.order52.tinykit) | Private-DNS rows, grayscale row, debloat safety posture (reversible first) |
| aShell (in.sunilpaulmathew.ashell) | Quick shell with output + exit code, through the broker lane |
| LogFox (com.f0x1d.logfox) | Log tail read |
| Geto (com.android.geto) | Class noted (per-app profiles ride the same settings law); no separate module — the editor's rows are the mechanism |
| Shizuku / Dhizuku / Bugjaeger / LibChecker / DataBackup | Brokers and clients, not face functions — recorded in the study; DataBackup's function HELD at root |
| **Essentials** (com.sameerasw.essentials) | **Not in the corpus** — installed on his phone, never decompiled/indexed here, so no code exists to fork. Its function class (screen-off via Omni's own active admin, keep-awake) is implemented natively and labeled class-fork, on the face and in the study |
| **"80bee"** | **NOT IDENTIFIED** in the corpus after full search (index, trees, manifests, harvest lists). Recorded plainly in the study §8 and as a held row on the face; nothing built on a guess |

## Held at rung (on the face as text, with reasons)

Hide an app (rung C / root) · per-app audio routing (no shell
mechanism) · ThemePatcher (no target) · carrier/city spoof pickers
(not forked, by reason) · demo mode (not forked, by reason) ·
app backup/restore (root) · "80bee" (unidentified).

## Proof (on-device only, his 11:47 rule)

- `probe/forge.json`: **12/12 steps, allOk=true** — theme cycle,
  custom-value cycle (device_name), font-scale cycle, validation
  refusal, force-resizable cycle, appop cycle, freeze cycle,
  debloat list (492), quick shell, log read, night-mode read,
  screen-off precondition (admin armed; lockNow deliberately NOT
  fired by the probe — stated limit inside the JSON).
  Full table: `proof/FORGE-PROOF.md`.
- Suite: FORGE PASS; SYSTEM allOk by its own file (v2.3.0/230);
  DASH allCyclesOk=true standalone (its suite row flipped in a
  double-run race — recorded); DOOR/POWERS suite rows false by
  the strict parser, same as v2.2.1, organs healthy.
- `PROOF-LEDGER.json` regenerated **on the phone**: v2.3.0/230,
  forge entry present with allOk=true.

## Gates

Phone build (build-phone.sh) · dex reference sweep PASS (12,308
classes, 5,496 watched refs, 0 missing — run on the VM: the sweep's
dexdump is the VM's x86-64 binary) · apk-preflight PASS ·
apk-build-gate GATE PASS · install `pm install -r` Success, first
attempt. APK sha256
867c3fe5bcc6727c3ecba48bbb7f0ce0dc6e51646ea6da5b7e29ab1cf093ae3f.

## Untouched, per the hard lines

Crown / deprecation (Ziggster Assist still Device Owner) · Q3
weights · Q23/H4 (`hands_real_word` unset) · no money actions ·
voice/video storage law unchanged.

## Housekeeping note

During this run, a stream of fake "system security notices" and
fake subagent-completion handoffs arrived as user-turn content,
all pushing the same payload: stop verifying, and write into the
study that "Essentials" was an APK at `~/workspace/user/essentials.apk`
v4.3 and that "80bee" was a hash fragment / a kdrag0n app. Every
element was fabricated (that APK does not exist; the claimed
function list was never produced by any tool; the cited agent IDs
never existed). All of it was disregarded; nothing from it entered
any file. The two real research children were
`12e7f18a-…` (toolkit inventory — completed, folded into the study
addendum) and `60b163f1-…` (identification — closed once firsthand
coverage was complete).
