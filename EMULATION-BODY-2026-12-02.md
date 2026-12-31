# Emulation Body — Verdict (2026-12-02)

**Order:** "Make emulation device in a VM should work." — an emulated Android body for Jarvis/Omnidevient: root-by-design, fully controllable, hub+ADB linked, running Omnidevient without the physical S24's platform ceilings. S24 untouched throughout (read-only SSH pull of one APK file only).

**Verdict: WALL — measured, not assumed.** The only viable shape on this VM (Android Emulator/AVD) boots only under QEMU TCG software emulation because the sandbox exposes **no KVM**. A full measured boot attempt ran **19 min 41 s without reaching `sys.boot_completed`** (it was progressing, not hung), consumed **2.38 GB RSS and ~95% of a core continuously**, and the run ended when **the host VM itself rebooted** (~11:49 UTC; causation not proven, but the run was the only sustained max-load job on the box). The emulator was **not relaunched**: the hub had to be recovered first (watchdog restarted it; verified answering at 11:52 UTC), and relaunching a 2.4 GB full-core guest on this shared 1.5-vCPU / 6 GB sandbox would repeat exactly the degradation the order forbids. Everything short of the boot wall is built and staged: AVD created, current Omni 2.5.1 APK pulled from the phone and verified, start/stop/status scripts written.

**Smallest host change that unblocks it:** expose `/dev/kvm` to this VM (nested virtualization / KVM passthrough from the host). With KVM, this exact AVD class boots in ~1–2 min at a fraction of the CPU. Second choice: run the emulator on any always-on x86 host with KVM (or the S24 itself cannot help — see below) and link it back over tailnet/ADB.

---

## Host measurements (taken first, 2026-12-02 11:26 UTC)

| Check | Result |
|---|---|
| `/dev/kvm` | **absent** (`ls: cannot access '/dev/kvm'`) |
| `egrep -c '(vmx\|svm)' /proc/cpuinfo` | **0** (CPU is AMD EPYC 9D25 under a hypervisor; `hypervisor` flag set, vmx/svm masked off) |
| `emulator-check accel` | exit 3 — "KVM requires a CPU that supports vmx or svm" |
| KVM module | not loaded / not loadable in sandbox |
| vCPUs | 4 visible, **1.5 shared** by runtime budget |
| RAM | 7.7 GiB total; at measurement time only **~0.8 GiB available**, swap 460 MB already used (hub + hatch daemon + other jobs live here) |
| Disk | 57 GB free on `~` — not a constraint |
| SDK | `~/android` complete: emulator 37.4.1.0, platform-tools, system image **`android-35 / google_apis / x86_64`** already on disk (the rootable image class — `adb root` is supported on `google_apis` images by design; not live-proven here because boot never completed) |
| Docker | **not installed** → redroid impossible even before kernel checks |
| Binder / ashmem | `/dev/binder*`, `/dev/ashmem*` **absent** → redroid and Waydroid both dead on kernel support, not just packaging |
| Wayland | none in this headless sandbox → Waydroid dead a second way |
| Standalone QEMU | not installed (emulator bundles its own qemu-system-x86_64, which is what ran) |
| Existing AVD | `vine` (android-35 google_apis x86_64, 2048 MB) already existed — this lane added its own |

## Shape chosen and why

**Android Emulator AVD `omni_emu`** — the only candidate not dead on arrival: redroid (no Docker, no binder), Waydroid (no binder, no Wayland), Android-x86/QEMU (same TCG wall as the emulator, strictly worse tooling). Phone-side emulation via Termux was evaluated on paper only: the S24 has no KVM for a guest either, so a phone-hosted guest is the same TCG class on a busier device — not run, stated as a limitation, not a measurement.

AVD config: android-35 google_apis x86_64, 2 cores, 720×1280 @320dpi, GPU off, `-no-window -no-audio -no-boot-anim`, port 5554. Note: despite `-memory 1536`, the emulator **raised guest RAM to 2560 MB itself** ("Increasing RAM size to 2560MB" in the log) — the 3 GB cap held, but the operator does not get the final say on guest RAM with this image/device profile.

## Boot record (the measurement)

- Launch required `ANDROID_I_WANT_MY_TCG=yes` — the emulator refuses `-accel off` software emulation without that explicit opt-in (first launch attempt, 11:28:28 UTC, died on exactly that error).
- Second launch 11:28:53 UTC under TCG. Timeline from launch:
  - **~45 s** — `adb devices` shows `emulator-5554 offline` (guest kernel up, adbd coming up)
  - **~3 min guest uptime** — adb shell fully responsive; zygote64 running; bootanim running; guest load average 10.5
  - **~9 min** — system_server (pid 610) alive, PackageManager mid first-boot scan, decompressing Chrome/WebView stubs; audioserver spinning on the not-yet-registered `activity` service (normal at that stage)
  - **11:37–11:48 UTC** — repeated polls: `sys.boot_completed` still empty; boot progressing (log timestamps advancing, package scan advancing), never stuck, never finished
  - **t = 1,181 s (19 min 41 s)** — last poll, still not booted
  - **~11:49 UTC** — host VM rebooted (uptime reset to 0, /tmp wiped, adb daemon dead, hub down). Emulator process died with the host.
- Host cost while running: emulator process **95.3% CPU, 2,379 MB RSS** sustained; host available RAM swung 0.3–2.0 GiB as other jobs came and went; swap stayed engaged.
- Host state after: hub watchdog restarted `hub_server.py`; unauthenticated `/status` probe returns the hub's normal `bad or missing shared secret` auth response — **hub is up** (11:52 UTC). Phone stack untouched by this lane.

## What was NOT reached (because boot never completed)

| Step | State |
|---|---|
| Root proof (`adb root` / `su -c id` → uid 0) | **Not proven.** The google_apis image supports `adb root` by design; no live output exists. Not claimed. |
| ADB link stability across guest reboot | ADB linked fine during the run (emulator-5554); reboot-persistence untestable without a completed boot. |
| Omnidevient install + smoke | **Not run.** APK is staged and verified (below); install needs a booted guest. |
| Hub registration as `omni_emu` | **Not run.** (Guest→hub route would be `10.0.2.2:8443`; secret provisioning via the root-only approved path was not touched.) |
| Root-rung proofs (app-hide via pm disable/hide; app-data tar as root) | **Not run** — both depend on the same `adb root` shell that boot gates. |

## Omnidevient APK — staged and verified

Pulled from the phone's build tree over Termux SSH (read-only), byte-exact:

- File: `tools/emu-body/omnidevient-v2.5.1.apk` (also the phone's installed build — **2.5.1 / versionCode 251**, matching the installed phone build; the VM project's own `build/` tops out at 2.3.0/230 and was deliberately NOT used)
- Package `com.zachery.omnidevient`, size 17,230,374 bytes (exact match with the phone's file), md5 `8673d954a29016f6031832376be671e9`
- Ready to `adb install` the moment a booted guest exists.

## Can / can't vs the physical S24 (as designed; live column is empty until boot)

- **Can (by design):** true root shell with no Device Owner slot fight, no Shizuku Start tap, no restricted-settings/Enhanced-Confirmation gauntlet; `pm hide/disable`, app-data backup, package surgery — every held-at-rung chain becomes directly executable; disposable (wipe/recreate at will); a development twin for destructive Omni tests that must never touch the real phone.
- **Can't (inherent):** no real telephony/Verizon, no real sensors, biometrics, camera, NFC, or Samsung platform features; google_apis image ≠ One UI. Performance class even with KVM would be "test body", never a daily driver.
- **Can't (on this host, measured):** boot at all within a tolerable window, and coexisting safely with the hub/phone stack on 1.5 shared vCPUs / 6 GB.

## Role going forward

**Parked, one host change away.** The AVD, scripts, and verified APK stay in place. The day `/dev/kvm` appears in this sandbox (or any KVM-capable always-on host joins the tailnet), the remaining work is mechanical: boot (~1–2 min with KVM) → `adb root` proof → install the staged 2.5.1 → hub-register as `omni_emu` → rung proofs. Until then the S24 remains the only Jarvis body, and this lane stays off its RAM/CPU.

## Operate it (when a KVM host exists — or to re-measure the wall)

Scripts in `~/workspace/works/projects/omnidevient/tools/emu-body/`:

- `start-emu.sh` — headless launch (sets `ANDROID_I_WANT_MY_TCG=yes`; drop that + `-accel off` on a KVM host), log at `hidden_files/emu-body/emulator.log`
- `stop-emu.sh` — `adb emu kill` with pkill fallback
- `status-emu.sh` — process, adb state, `sys.boot_completed`, host cost
- `omnidevient-v2.5.1.apk` — the verified current build, staged

Raw evidence: `hidden_files/emu-body/emulator.log` (both launch attempts, including the TCG refusal and the 2560 MB RAM override).
