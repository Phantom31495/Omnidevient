# Toolbox-inside-Omni — mechanism plan (2026-12-15 late evening CST)

Doctrine (Zachary, tonight): Omni like ADB/Root Toolbox but better, including
every other app's functions; building = reverse-engineer the mechanism,
synthesize fresh house code behaving identically, parity-proven on device.
Not design resemblance, not verbatim third-party code.

Evidence labels, per section, honestly:
- **RECORD** = tonight's live rundown (`adb-root-toolbox-rundown-2026-12-15.md`,
  UI/tree read 22:39–23:05 CST) + census/xray/parity audit 2026-12-15.
- **PLATFORM** = Android platform mechanism (settings keys / shell commands /
  APIs) that the observed UI must be driving; not code-verified in Toolbox.
- **CODE** = house source read tonight, or census decompiles of other apps.
- No decompile of `com.bloatware.bingblop` 7.22.1-Pro exists on disk
  (only a Nov rea-batch APK, version unproven — not used). No APK pulled
  tonight: live call, silent lane. A read-only pull+decompile is a queued
  verification step (§9), not a blocker — every mechanism below is a
  platform surface, and parity is proven against the phone's behavior,
  not against Toolbox's internals.

## 0. The two transferable mechanisms (build these first, everything rides them)

### 0.1 Readback gate — stage → explain → Apply → read phone back → show chosen-vs-actual
[RECORD: Toolbox house style; power-profile mismatch printed, not hidden]
House form: every Forge/DevTools write returns a `WriteResult(chosen, actual,
match)`; UI shows actual, mismatch is a first-class state, never "success".
Forge already half-does this (`src/forge/Forge.kt`: pm disable/uninstall/
restore and dumpsys battery/night/deviceidle all read back and print
OK/UNVERIFIED) [CODE]. Slice: extract that habit into one gate type in
`src/forge/ReadbackGate.kt` (pure core + broker adapter), retrofit Forge
rows onto it, all new slices below are born on it.
Parity proof: pick a setting, write via Omni, read via independent rish
`settings get`; force a mismatch (write a value Samsung overrides) and
confirm UI prints mismatch, not success. Headless: gate logic tests
(match/mismatch/unreadable) red-first.

### 0.2 Approval UX — read-free, write/command gated, exact preview + dry-run
[RECORD: Console agent Run/Skip/Always-allow; batch-command preview+dry-run]
House form: Hands/Console destructive tier (existing ShizukuGate word-gate,
`src/shizuku/ShizukuGate.kt` [CODE]) gains: exact-command preview, dry-run
(list what would run, run nothing), per-item results, Always-allow scoped
to session+verb-class only (never blanket). Parity proof: batch command
dry-run lists N exact commands and phone state is unchanged after; real run
results match preview line-for-line.

Privilege ladder used throughout: **app-uid** (PackageManager reads,
own-data) < **Shizuku uid 2000** (shell: pm/cmd/settings/appops/dumpsys —
Toolbox's route, Omni broker + bridge) < **Device Owner crown** (DPM:
hide/suspend/uninstall-block/lock — Omni only, Toolbox has none) <
**uid 1000/0** (kernel rules, component toggles for other apps, Monet
writes — nobody on this phone; locked stays locked, by design).

---

## 1. Application Manager [RECORD UI; PLATFORM mechanism]

Mechanism: `PackageManager.getInstalledPackages(GET_PERMISSIONS|…)` +
`getPackageInfo` per app (version, installer via `getInstallSourceInfo`,
first/last install times, split APK paths/sizes via `sourceDir`/
`splitSourceDirs`, data/cache via `StorageStatsManager.queryStatsForUid`);
classification badges = UAD-NG dataset (GPL-3.0, cached JSON) joined on
package; tracker count = Exodus Privacy signature list matched against
declared components/packages; Permissions tab = requested vs granted
(`requestedPermissionsFlags`) + protection level from `PermissionInfo`;
App Ops tab = `cmd appops get <pkg>` / AppOpsManager uid modes, write
`cmd appops set <pkg> <op> allow|ignore|deny|foreground|default` (uid 2000);
Activities = `getPackageInfo(GET_ACTIVITIES)`, exported flag, launch via
explicit component intent; Control: Force Stop `am force-stop <pkg>`,
Freeze `pm disable-user --user 0`, Suspend `pm suspend --user 0`
(or DPM `setPackagesSuspended` via crown — stronger, survives), Standby
`am set-standby-bucket <pkg> <bucket>`, Optimize `cmd package compile -m
speed -f <pkg>` / `cmd activity idle-maint`, Clear Data `pm clear`,
Extract APK = copy base+splits to Download, Logs = `logcat --pid=` filter,
Uninstall `pm uninstall --user 0` (system) / full (user). Batch = loop the
single ops with per-item results; Batch AppOps and Command-on-selected
(`$package` substitution) per §0.2. Backup = APKs + permission/appops
snapshot JSON (data needs root — honest label).

Omni now: **PARTIAL**. DevTools (`src/devtools/DevTools.kt` 601L +
`DevToolsCore.kt` 376L pure core + view) inventories 749, audits
permissions (356 dangerous-granted), special-access holders, intent
playground w/ guard [CODE + parity audit]. Forge has freeze/debloat-list/
downgrade rows [CODE]. MISSING sub-functions: AppOps editor, activities
browser+launch, tracker count, UAD badges, suspend/standby/optimize/
extract/logs, batch layer, saved lists (§7).

Slice: `src/devtools/AppDetail.kt` (tabs: Permissions/AppOps/Activities
over existing inspector) + `src/devtools/Classify.kt` (UAD-NG + Exodus
data, attribution in-file, cached, refreshable) + batch in DevToolsView
behind §0.2. Crown path preferred for suspend/hide (DPM), shell fallback
labeled. Parity proof: same app (1Password) in Toolbox and Omni —
permission/appop/activity counts match; set an appop, read back via rish
`cmd appops get`; freeze→restore cycle readback; tracker count matches
Exodus list version pinned in test fixture. Risks: clear-data/uninstall =
destructive word-gate + Zachary's pick for removals, always; batch command
is the loaded gun — preview+dry-run mandatory, no Always-allow for it.

## 2. Extra Settings incl. Private DNS [RECORD; PLATFORM]

Mechanisms, each stage→Apply→readback (§0.1):
- **Private DNS**: `settings put global private_dns_mode
  off|opportunistic|hostname` + `private_dns_specifier <host>` (uid 2000;
  WRITE_SECURE_SETTINGS-class). Readback: `settings get global …` both keys.
  Speed test: resolve host, time ≤3 DNS-over-TLS connections (port 853,
  TLS+SNI=host, query example.com) per service, median, sort. Service
  catalog = data table (15 hosts from rundown [RECORD]).
  ⚠ Live fact: Private DNS read **Off** 22:39 CST vs 2026-12-13 Cloudflare
  record — Zachary's call, plan changes nothing.
- **Animation scales**: `settings put global window_animation_scale /
  transition_animation_scale / animator_duration_scale <float>`.
- **Brightness bias**: `settings put system screen_brightness_adj <−1..1>`
  + `screen_brightness_mode` (adaptive on/off); warn when adaptive off.
- **Telemetry**: ActivityManager.MemoryInfo, StatFs, BatteryManager/
  `dumpsys battery`, Build fields, uptime — app-uid reads, no privilege.
- **Power/reboot**: `svc power reboot [recovery|bootloader]`, `reboot -p`
  variants via uid 2000 where permitted; Restart SystemUI = `killall
  com.android.systemui` (shell may be denied on Samsung — readback =
  SystemUI pid changed, else honest failure). Soft reboot = root, locked.
- **Doze**: `dumpsys deviceidle get deep|light`, `force-idle`, `step`,
  `unforce`, `simulate motion`; constants via `settings put global
  device_idle_constants <k=v,…>` (light_after_inactive_to, inactive_to,
  idle_after_inactive_to, max_idle_to, min_time_to_alarm…) — presets are
  named constant-sets; readback = `settings get` + deviceidle state.
- **Governor/profiles**: read `/sys/devices/system/cpu/cpu*/cpufreq/
  scaling_governor` + `cmd power` / power-profile state; write = root,
  locked with the exact-UID explanation. Chosen-vs-actual line mandatory.
- **Zram/memory**: `/proc/meminfo`, `/sys/block/zram0/mm_stat`,
  pressure `/proc/pressure/memory`; Trim caches = `pm trim-caches <bytes>`
  (uid 2000); drop caches / zram size / swappiness = root, locked;
  LMK = `settings put global activity_manager_constants` /
  `device_config` — verify key on-device before claiming.

Omni now: **PARTIAL** (rundown said MISSING — corrected by source):
Forge already carries private_dns_mode/specifier + window_animation_scale
edit rows, deviceidle force/unforce with readback, battery/night rows
[CODE Forge.kt:69–177]. MISSING: the card UX (catalog, speed test,
presets, sliders), telemetry, Doze constants/presets, zram readout,
brightness bias, power menu.
Slice: `src/forge/ExtraSettings.kt` + pure `ExtraSettingsCore.kt`
(catalog, presets, DoT timing math) — first slice candidate (§10).
Parity proof: set animation 0.5×/DNS hostname/brightness in Omni, verify
via rish `settings get` + Toolbox card agrees; reset restores; speed-test
ordering reproducible within noise vs Toolbox same minute. Risks: DNS
write changes whole-phone resolution — word-gate + show prior value +
one-tap restore; reboot actions hold-to-confirm.

## 3. Console [RECORD; PLATFORM]

Two planes: (a) **ADB shell** = persistent uid-2000 process (Shizuku
UserService / broker app_process), stdin/stdout streaming, cd/exports
stick because one process; cheat sheet = data; history/saved = local store.
(b) **Terminal+agent** = Termux bash (uid 10383) via RUN_COMMAND intent /
Termux service, local Ollama (`qwen2.5-coder:1.5b`) chat, agent steps
(run/read/write/edit) gated per §0.2, MCP button = client config.
Omni now: **PARTIAL**. Console engine (`src/console/Console.kt`, command
registry over broker+probes) + ShizukuBridge raw-binder (authorized=false,
his Allow tap owed) + broker uid-2000 exec proven [CODE, parity audit].
Hands 0/17 on-phone. MISSING: persistent interactive shell session,
Termux plane, agent loop, cheat-sheet/saved/history.
Slice: `src/console/ShellSession.kt` (persistent broker process, streamed
I/O — needs broker argv/streaming API, parity P0) then Termux plane via
RUN_COMMAND, then agent steps over Hands tools with §0.2 gates. Parity
proof: `cd /sdcard; pwd` persists across commands; `id` = uid 2000 in
shell plane, Termux uid in terminal plane; agent write step parks for
approval, decline = no file change (hash check). Risks: shell = full
uid-2000 — destructive word-gate stays; agent Always-allow never covers
gated verbs.

## 4. Installer / Updater [RECORD; PLATFORM]

Mechanism: PackageInstaller session API (`createSession`, add base+splits,
commit) — silent when installer-of-record/update or uid-2000 `pm install
-S` fd-passing (house pipeline already); APKS/APKM/XAPK = zip of splits
(+OBB copy to `Android/obb/<pkg>/`); find-APKs = MediaStore/files scan;
updater = source fetch (APKMirror/GitHub/F-Droid) + signature-continuity
check (`getPackageArchiveInfo` cert vs installed cert) before install;
self-update = GitHub release + same-key/newer gates.
Omni now: **MISSING** as organ (house install pipeline exists VM/Termux-side).
Slice, deliberately narrow: `src/installer/Installer.kt` — install
house-signed or Zachary-picked files only, cert+hash shown pre-install,
readback = installed versionCode+installer attribution after. **No store,
no silent third-party updates** — blueprint forbidden combination
(store+crown+silent-update) stands; updater limited to check-and-report
for apps Zachary names, install = his tap. Parity proof: install a split
APK set, `pm list packages -i` attribution + version readback; wrong-cert
update refused with reason. Risks: highest authority surface — word-gate
every install until track record, rollback APK retained.

## 5. More / gear — remaining 15 sections, one line each mechanism→grade→slice

- **Hidden Settings** [RECORD/PLATFORM]: `settings list global|secure|system`
  (1,581 keys), described catalog (curated + guessed-labeled), edit
  `settings put/delete`, history+restore. Omni **MISSING** (Forge edit rows
  are a subset). Slice `src/forge/SettingsOrgan.kt`; proof: edit→rish
  readback→restore cycle; edited-keys filter matches history. Risk:
  unknown keys can break SystemUI — described-only writes by default,
  undescribed = word-gate + prior-value capture. **Second slice candidate.**
- **Saved Applications** [RECORD]: named package lists + profiles
  (disabled/suspended/uninstalled state snapshot, re-apply). Omni
  **MISSING**. Slice `src/devtools/SavedLists.kt`; proof: save removal-board
  22 as list, re-apply dry-run = exact diff. Directly serves his tap picks.
- **File Manager** [RECORD]: app-uid + MANAGE_EXTERNAL_STORAGE browse;
  protected paths = root, locked. Omni **MISSING**. Low priority (Termux/
  Material Files cover); slice only if Hands file tool (B2) needs a face.
- **App Stores** [RECORD]: F-Droid repo protocol + GitHub releases +
  ShizuStore catalog. Omni **MISSING by design** — do not build. Absorb
  only the inverted mechanism: installer-attribution trust tiers (landed,
  census.py 21/21 [CODE]) + quarantine gate (§8.3).
- **UAD-NG Debloater** [RECORD]: UAD dataset + §1 ops + undo history.
  Omni **MISSING** (Forge debloat list truncates 80). Folds into §1
  Classify + SavedLists; removals = his picks, undo = install-existing.
- **Live Logcat** [RECORD/PLATFORM]: `logcat` stream via uid 2000
  (READ_LOGS), level/tag/package filters, record to file. Omni **PARTIAL**
  (diagnostic log reads; VM-side live logcat lane exists). Slice
  `src/devtools/LogcatOrgan.kt`; proof: counts by level match rish
  `logcat -d` same window; crash event surfaces <2s.
- **RRO/Monet** [RECORD]: `cmd overlay list/enable/disable` (uid 2000 for
  some, system for others); Monet color writes = uid 0, locked. Omni
  **MISSING**. Slice: overlay browser read+toggle-where-allowed with
  readback; theme writes stay locked-labeled. Low priority.
- **Task Manager** [RECORD/PLATFORM]: `ps -A`/`/proc/<pid>/stat` sampling,
  CPU% = jiffies delta, kill = `am force-stop`/`kill` own-uid only.
  Omni **PARTIAL/MISSING** (Sense health only). Slice
  `src/devtools/TaskOrgan.kt`; proof: top-5 CPU matches `top` same minute
  within sampling noise; sampler excludes itself honestly.
- **Connected Devices** [RECORD]: wireless-debugging pairing + ADB to
  other devices. Omni **MISSING, out of scope** (mesh federation is the
  house answer; Quest via existing routes).
- **Morphe Patcher** [RECORD]: patch bundles applied to APKs, re-sign.
  Omni **MISSING, do not absorb** (third-party code modification; house
  law = read-only third-party APKs). Note only.
- **Root Features** [RECORD]: component enable/disable for any app
  (`pm enable/disable <comp>` needs system/root for others' components),
  tracker-component disable, root file manager, ColorBlendr. Omni
  **PARTIAL via crown** (DPM hide/suspend is the legal equivalent for
  whole apps; per-component = locked). No rooting — locked stays locked.
- **Custom Fonts** [RECORD]: build Samsung font APK (ttf/otf+bold+emoji →
  signed package with Samsung font metadata); apply = Samsung/Monotype
  signature gate on One UI 9, else uid 1000/0. Omni **MISSING**. Builder
  slice is self-contained and fun; apply stays honest-locked. Low priority.
- **Android Firewall** [RECORD/PLATFORM]: iptables/netfilter per-uid
  rules = uid 0 (or 1000). Omni **MISSING, correctly locked**. Legal
  partial equivalent: DPM/VPN-based per-app blocking is a different
  mechanism with different behavior — do not fake parity; revisit only
  on his explicit order. Highest blast radius; no chase.
- **SD Maid** [RECORD; GPL-3.0 port]: SystemCleaner/AppCleaner scan rules
  over public storage + app caches, Shizuku reach, a11y clear-cache
  automation. Omni **MISSING**. Slice `src/forge/Cleaner.kt` scan-first,
  list, his picks, 1-tap-delete never; proof: scan totals match SD Maid
  scan same hour within cache churn; delete readback = df delta. Storage
  91% makes this the most immediately useful Toolbox section — but use
  Toolbox's own scan for the immediate need; build ours after §2/§5-settings.
- **About / gear / Shizuku badge** [RECORD]: version+self-update check,
  tab customization, working-mode panel (uid, grant state). Omni
  **PARTIAL** (health/roles surfaces). Absorb: working-mode badge on every
  privileged organ — show live uid/route, never assume. Cheap, do with §0.1.

## 6. Grades summary (Toolbox sections vs Omni today)

EXACT 0 · PARTIAL: Application Manager, Extra Settings, Console, Live
Logcat, Task Manager, Root Features (via crown), About/badge ·
MISSING: Installer/Updater, Hidden Settings, Saved Lists, File Manager,
Stores (deliberate), Debloater, RRO/Monet, Connected Devices (scope),
Morphe (refused), Fonts, Firewall (locked), SD Maid.
Consistent with parity audit baseline (1/52/14/28) — Toolbox is ahead
everywhere except crown + a11y sensing + lending model.

## 7. Queue — every other unique app's insides, ordered

Order = leverage × readiness ÷ risk. Each: mechanism / slice / parity
proof / grade now. Evidence CODE = census decompiles 2026-12-15.

1. **Slot-watch + role-flip alarm** ← Pulse role templates, defensive only
   [CODE: Pulse shell templates add/clear role holders via Shizuku;
   HOME flipped 22:15, ASSISTANT 23:08]. Mechanism: poll/logcat-watch
   `cmd role get-role-holders` HOME/ASSISTANT/IME + installer attribution;
   alert on drift, never auto-restore (his tap). Slice: census.py logic →
   Termux-MCP tool + Omni `src/authority/SlotWatch.kt`. Proof: synthetic
   drift fires, no-change silent; tonight's flips as fixtures. Grade:
   PARTIAL (census/drift EXACT host-side, on-phone wrapper owed).
2. **Shizuku+ resurrection/watchdog** [CODE 8,809 files: WatchdogService,
   AdbProxy, AICorePlus pairing a11y]. Mechanism: server-death detection,
   pairing assistance, authorization roster audit (38 declare API, 12
   authorized — roster is the control point). Slice: Omni broker watchdog
   + roster surface in DevTools; his Allow tap unblocks bridge proof.
   Proof: kill server → detected <10s, plain-words state; reboot drill
   (his Start tap) → attach restored. Grade PARTIAL.
3. **Installer-authority quarantine gate** ← ShizuStore/PunkStore inverted
   [CODE: PunkStore UPDATE_PACKAGES_WITHOUT_USER_ACTION + AutoUpdate,
   installer-of-record ×30; ShizuStore silent-via-broker ×12]. Mechanism
   absorbed: trust tiers (landed) + alert/block on installer-of-record
   change or silent update from quarantine tier; never become a store.
   Slice `src/authority/QuarantineGate.kt`. Proof: fixture install events
   per tier; live attribution readback. Grade PARTIAL (tiers EXACT).
4. **Ramblr dictation** [CODE: ggml/llama+Whisper native, a11y injection +
   IME + QS tile; floating-mic service crashed tonight — half-bound].
   Slice: Omni dictation organ (Sense pill mic → on-device ASR → polish →
   a11y insertion, recovery surface on failure). Proof: same audio fixture
   through Ramblr and Omni, WER+latency filed; airplane-mode works.
   Grade PARTIAL (mechanism understood, organ unbuilt).
5. **Kinetica IME** [CODE: 2 perms, no INTERNET, bigram prediction,
   expansion, chord/edge actions, dictation bar delegating out]. Slice:
   separate slim house keyboard package (permissions belong to package —
   never inside Omni), prose+terminal modes, mic-free Ramblr/Omni hook.
   Proof: manifest = 2 perms; type in 3 apps incl. password field.
   Grade DESIGN-ONLY (OmniImeService exists, never selected).
6. **Shevery module persistence** [CODE 6,342: Magisk-style modules,
   service.sh daemons at shell uid surviving reboot, a11y keep-alive;
   com.rosan.dhizuku = forward-only stub, cannot hold crown]. Absorb
   mechanism house-signed only: Omni module signer + service.sh autostart
   on attach (parity P2). Never run two brokers; Shevery trial = his tap.
   Proof: signed module service restarts after reboot; tampered refused.
   Grade DESIGN-ONLY.
7. **AutoJs6 scripting** [CODE 59,271: Rhino/Node/Python, a11y selectors,
   overlays, MCP plugin]. Slice: Hands recipe runner (capability API =
   Hands tools only, quotas+watchdog) + selector find tool. Proof: his
   AutoJs6 script migrated, same end-state; runaway killed, Omni alive.
   Grade PARTIAL. Retire AutoJs6 only after Hands 17/17 on-phone.
8. **DroidPod** [CODE manifest: a11y tree + notification bridge, native
   layer; public-funnel default — flip before pairing]. Slice: Hands
   pairing/transport + read-tier scopes (phone:read before control).
   Proof: unpaired refused, read-client cannot act, revoke kills session.
   Grade PARTIAL. Retire after Hands proof.
9. **VScreen flag ladder** [RECORD: most-trusted virtual display first,
   degrade rung by rung, record which rung held]. Slice: HandsDisplay
   ladder with labeled degradation + session lifecycle tools. Proof: task
   completes on background display, display 0 untouched; forced degrade
   is labeled degraded in status. Grade PARTIAL (substrate proven).
10. **Ringside ring** [RECORD/code study: icon hoops, AGSL bevel, half-edge
    design; behaviour parity applied in source tonight]. Slice: finish
    icon-hoop + bevel + screenshots/visual re-grade. Proof: behaviour
    checklist on device, his eye verdict. Grade PARTIAL.
11. **Pulse defensive templates** (beyond slot-watch): self-repair via
    secure-settings write + Shizuku auth = role-change authority; embedded
    PunkStore latent silent-update. Absorb as detection rules only
    (grant-drift alarm: a11y/overlay/secure-settings re-added after cut →
    alert). Never absorb fusion. Grade PARTIAL (detection queued).

## 8. Risks / gates (standing)

- Destructive word-gate: uninstall, clear-data, batch command, DNS write,
  reboot, install, settings delete — preview exact, prior value captured,
  restore path named before Apply. Removals/HOME/crown/consent = his tap.
- Forbidden combination never assembled: store + crown + silent-update.
- No root, no uid-1000 chase, no accessibility/Device-Owner grants to
  Toolbox/PunkStore/Pulse. Toolbox stays a visited tool, Shizuku-only.
- GPL data (UAD-NG, SD Maid rules, Exodus): absorb as attributed data /
  reimplemented rules; no verbatim code. AGPL sources ideas-only.
- Readback honesty (§0.1) is a release gate: a write without readback
  does not ship.

## 9. Verification owed

Read-only pull of bingblop 7.22.1-Pro + decompile (apk-lab) on a non-call
lane to upgrade PLATFORM→CODE where mechanisms differ (esp. Doze constants,
LMK key, SystemUI restart route, SD Maid reach). Until then grades above
stand on RECORD+PLATFORM and parity is proven against phone behavior.

## 10. Recommended first slice

**Extra Settings card organ (§2) on the Readback Gate (§0.1)** — Private DNS
catalog+speed test, animation scales, brightness bias, telemetry, Doze
read/presets. Why: Forge already has the write rows [CODE], so this is
card+gate, not new privilege; it proves the readback discipline on
low-blast-radius reversible settings; it answers tonight's live conflict
(DNS Off vs record) with a surface Zachary can tap himself; and every
later slice (Hidden Settings, AppOps, batch) inherits the gate. Second:
Hidden Settings organ. Third: AppDetail AppOps/Activities (§1).
