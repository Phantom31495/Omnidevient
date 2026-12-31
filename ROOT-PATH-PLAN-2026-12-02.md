# Root Path Plan — Second-Device Jarvis Body for Omnidevient

**Date:** 2026-12-02
**Status:** PREPARATION ONLY — no unlock, root, flash, or purchase has been executed. This document prepares a decision; it does not make it.
**Author rule honored:** Zachary's standing rule — *never break what he cannot yet fix; exploration is not a decision.*
**Scope:** His Galaxy S24 (SM-S921U) is his ONLY phone and is **not** the experiment. The sanctioned shape is: a cheap second device becomes the rooted Jarvis body; the S24 stays stock and safe.

> **How to read prices:** All used prices below are *search findings* from Swappa/eBay-class listings crawled in late Nov–Dec 2026 (sold listings, not live-verified current stock). Treat them as ranges to budget against, not quotes. Verify the exact listing, model number, and the OEM-unlocking toggle on the physical unit before any money moves.

---

## 0. The fact that shapes everything: the S24 (SM-S921U) cannot be officially unlocked

**Claim: SM-S921U (US Snapdragon S24) has no official bootloader-unlock path. The OEM unlocking toggle does not exist on it.**

Evidence:

- TheCustomDroid's Samsung unlock guide states it directly: *"Samsung Galaxy devices with a Snapdragon chipset that are sold in the USA and Canada come with a non-unlockable bootloader"* and *"the OEM unlocking option does not exist on such devices."* — https://www.thecustomdroid.com/samsung-galaxy-bootloader-unlock-guide/
- Samsung Community (official forum) summary of the same point: *"Samsung's North American Snapdragon devices do not have an Unlockable Bootloader, and that includes the S24 series."* — https://stg-r1.community.samsung.com/t5/galaxy-s/unlock-the-bootloader/m-p/29194990/highlight/true
- Magisk's own official install documentation makes the same diagnostic: if no OEM Lock value is shown in Download mode, *"your device is probably not unlockable due to market limitations (USA/Canada devices)."* — https://github.com/topjohnwu/Magisk/blob/master/docs/install.md
- A 2026 de-Google guide, citing owner/developer reports and firmware analysis: *"US models (bought from carriers or Samsung US), and Canadian Snapdragon models: the bootloader is locked permanently. There is no OEM unlocking toggle and no workaround."* — https://thecustomrom.com/guides/de-google-samsung-2026

**Two further Samsung facts that close the door even on other Galaxy models:**

1. **One UI 8 removed unlocking everywhere else too.** Multiple 2026 guides report that starting with One UI 8.0 (mid-2025), Samsung removed the OEM unlocking option / unlock code in all regions — international models updated to One UI 8 lose the ability they previously had, and downgrade is normally blocked by bootloader version checks. Sources: https://unloky.com/unlock-guide/unlock-the-bootloader-of-samsung-galaxy-phone and https://www.droidrooter.com/blog/unlock-bootloader-android-guide (status table checked 2026-11-05: Samsung — "Removed from One UI 8.0, all regions; US and Canada Snapdragon models were already excluded"). *Caveat:* Samsung has not published an official statement confirming the One UI 8 removal that these sources could find; this is community/firmware-analysis confirmed, not Samsung-confirmed. It does not affect the SM-S921U verdict, which rests on the older, well-documented US-Snapdragon exclusion.
2. **Paid "unlock services" are not an official path.** TheCustomDroid notes the only claimed route for US Snapdragon devices is a paid third-party service (it names UNSAMLOCK). That is not manufacturer-supported, not verifiable in advance, and out of scope for this plan. Do not pursue it for the S24.

**Conclusion:** Rooting the S24 is not a "risky option" — it is not an available option through any official path. Any plan that starts with the S24 is dead on arrival. The second-device route is not the cautious alternative; it is the *only* route. This also conveniently matches the safety requirement: even if it were unlockable, experimenting on his only phone would violate his own rule.

---

## 1. Device candidates — officially unlockable, cheap used in the US

### The bar for the Omni stack

- **RAM: ≥8 GB is the floor; 12 GB+ is the real target.** A 7B-class local model at 4-bit quantization needs roughly 4–5 GB just for weights, plus KV cache, plus Android itself, plus Omnidevient, plus the ASR/TTS stack (sherpa-onnx class). On an 8 GB device that is a tight squeeze with constant memory pressure — the exact low-memory reaping problem this project already fights. On 12 GB it breathes. On 16 GB it is comfortable and leaves room for a second model or larger context.
- **SoC:** Snapdragon 8 Gen 2 class or better is preferred for CPU inference speed and for llama.cpp Vulkan/Hexagon paths. Tensor G3 (Pixel 8 family) is weaker for raw LLM tokens/sec than Snapdragon 8 Gen 2 but has a strong TPU/NPU story for Google's own LiteRT paths. Dimensity mid-range (Moto Edge 2024) is adequate for the agent *plumbing* but slow for a 7B brain.
- **Storage:** 256 GB preferred (models are 4–8 GB each; a small model zoo plus backups eats 128 GB fast). 128 GB is workable if disciplined.
- **Unlock must be the factory-unlocked / Google-store / retail variant.** Carrier variants (especially Verizon Pixels, T-Mobile OnePlus, carrier Moto) frequently have OEM unlocking permanently disabled even when the model line is unlockable. The model name alone proves nothing — the toggle on the actual unit proves it.

### Candidate table

| # | Candidate | SoC / RAM / Storage | Official unlock path | Used price range (search findings) | Knox/eFuse equivalent? | Verdict |
|---|-----------|--------------------|----------------------|-----------------------------------|------------------------|---------|
| 1 | **Google Pixel 8 Pro** | Tensor G3 / **12 GB** / 128–256 GB | Google/AOSP official: OEM unlocking + `fastboot flashing unlock` | **~$275–$350** (Swappa sold: $274–$350) | **No.** No permanent fuse. Relock restores full attestation state (see §4 caveat on anti-rollback) | **TOP PICK** — best restore story in Android |
| 2 | **Google Pixel 8** | Tensor G3 / 8 GB / 128–256 GB | Same as above | **~$250–$295** (Swappa sold: $237–$297) | No | Good budget pick; 8 GB is the floor, not the comfort zone |
| 3 | **OnePlus 11 (CPH2451, factory unlocked)** | Snapdragon 8 Gen 2 / **16 GB** (256 GB model) / 256 GB | Fastboot unlock on global/US retail variants; no wait, no approval gate | **~$250–$375** (Swappa sold 16/256: $284–$309; broader used ~$300–$375) | No Knox equivalent | **Best silicon per dollar** — fastest brain, most RAM; weaker restore path than Pixel |
| 4 | **Motorola Edge (2024) — retail unlocked only** | Snapdragon 7s Gen 2 / 8 GB / 256 GB | Motorola official unlock portal (code by email) for eligible retail models | **~$110–$245** (Swappa avg sale ~$131–$192) | No Knox equivalent | Cheapest body; weakest brain. Agent plumbing yes, 7B brain marginal |
| 5 | **International Exynos Galaxy S23 / S24 (SM-S91xB / SM-S92xB) — DO NOT BUY BLIND** | Exynos 2200/2400 / 8–12 GB | *Was* OEM-unlockable on One UI ≤7 via Developer options + Download mode | Varies; import pricing + band risk | **YES — Knox eFuse, permanent** (see below) | **Not recommended.** One UI 8 reportedly removed unlock; US band/support mismatch; Knox trips forever. Listed only because it was in the brainstorm — the evidence argues against it |

### Candidate notes with sources

#### 1. Google Pixel 8 Pro — TOP PICK

- **Unlock method (official):** AOSP's own "Flash with Fastboot" documentation: enable OEM unlocking + USB debugging in Developer options, `adb reboot bootloader`, then `fastboot flashing unlock` (Pixel/Nexus devices manufactured 2015 or later), confirm the on-device prompt — which warns that user data will be erased. Relock with `fastboot flashing lock`. Source: https://source.android.com/docs/setup/build/running?hl=en&%3Bauthuser=2&authuser=2
- **Carrier trap (official):** The same AOSP page warns: if OEM unlocking remains unavailable after connecting to the internet and checking in, *"your device might be SIM locked by your carrier and the bootloader can't be unlocked."* Verizon-model Pixels are the classic US example. **Buy only a listing that says factory/Google unlocked, and verify the toggle moves before the return window closes.**
- **Specs:** 12 GB RAM, Tensor G3, 5050 mAh — per Swappa's Pixel 8 Pro spec/listing pages (multiple sold listings at $274–$350, 128 GB and 256 GB). Examples: https://swappa.com/listing/view/LABY97990 ($315, unlocked), https://swappa.com/listing/view/LALP75862 ($334, 256 GB unlocked).
- **Why it wins despite Tensor being slower than Snapdragon for llama.cpp:** it is the only candidate line with (a) a Google-published factory image for every build, (b) a Google browser-based Android Flash Tool, (c) a Magisk install path with a Pixel-specific shortcut in Magisk's official docs ("Download latest Pixel factory image"), and (d) full reversibility — relock after a factory flash and the device is stock again, attestation included. For a first root experiment under the rule *never break what he cannot yet fix*, the recovery story matters more than a few tokens/sec.
- **No eFuse equivalent.** Unlocking a Pixel does not burn anything. The permanent-ish risks on Pixel are different: anti-rollback (see §2.6) and the unlocked-bootloader warning state, both manageable.

#### 2. Google Pixel 8 (non-Pro)

- Same unlock path, same restore story, 8 GB RAM. Swappa sold range roughly $237–$297 (e.g. https://swappa.com/listing/view/LZDH32780 at $260; 256 GB at $273–$297).
- Honest assessment: it meets the ≥8 GB bar exactly and no more. A 7B Q4 model + Android + Omni + voice stack will live on the edge of the low-memory killer. Choose it only if the budget is hard-capped; the 8 Pro's extra 4 GB is worth the ~$40–$60 delta.

#### 3. OnePlus 11 — best silicon per dollar

- **Unlock:** Global/US retail variants unlock by fastboot with no waiting period and no approval gate; newer models use `fastboot flashing unlock`, OnePlus 11 included per LineageOS device pages as summarized at https://thecustomrom.com/guides/unlock-bootloader-oneplus. T-Mobile US variants are the exception — they need a OnePlus unlock token after SIM unlock, and some carrier variants have OEM unlock disabled entirely (see https://www.droidrooter.com/blog/oneplus-12-13-root-guide).
- **Specs/prices:** Snapdragon 8 Gen 2, 16 GB RAM on the 256 GB model (CPH2451). Swappa sold: $284 (good) and $309 (mint) for 16/256 — https://swappa.com/listing/view/LAJT18932, http://Swappa.com/listing/view/LALP57256. Android Authority's used-market summary puts OnePlus 11 typically at $300–$375.
- **Trade-offs:** Snapdragon 8 Gen 2 is materially faster than Tensor G3 for CPU/Vulkan LLM inference and 16 GB is the most RAM in this table. But: no Google-style factory-image portal (firmware comes via OxygenUpdater / OnePlus support packages), the MSM download tool era is over for newer models so deep-brick recovery is harder than Pixel, and Widevine drops from L1 to L3 on unlock (streaming quality), which relocking may not fully restore on all models — treat that as unverified per-unit. If the brain's speed becomes the bottleneck after the Pixel proves the concept, a OnePlus 11/12-class device is the logical *second* second-device.

#### 4. Motorola Edge (2024) — cheapest eligible body

- **Unlock (official program):** Motorola runs an official bootloader unlock portal: get the device ID via `fastboot oem get_unlock_data`, submit it on Motorola's unlock site, receive a unique unlock key by email, then `fastboot oem unlock <KEY>`. Motorola's support position is that "most of our latest devices" are supported, with carrier-exclusive models (Verizon, AT&T, Tracfone) excluded; eligibility is checked per-device on the portal. Summary with portal mechanics: https://droid-developers.com/bootloader-unlock-brands-2026/ and https://www.droidrooter.com/blog/motorola-moto-root-guide-2026 (which also notes: no waiting period, no discretionary approval, and *no Knox-equivalent permanent warranty fuse*).
- **Specs/prices:** 8 GB / 256 GB, Snapdragon 7s Gen 2. Swappa: average list ~$192 / average sale ~$131 for unlocked 256 GB, individual sold listings $109–$243 — https://swappa.com/prices/motorola-edge-2024.
- **Honest assessment:** Fine as a *remote-control body* (sensors, hands, voice I/O with the brain elsewhere). As a self-contained 7B-brain Jarvis it is underpowered — the SoC, not just the RAM, is the limit. Also verify the exact unit is a retail unlocked model: many cheap Edge 2024 listings are TracFone/Metro/T-Mobile variants that Motorola's portal will refuse.
- **Warranty note:** Motorola's unlock agreement states unlocking voids warranty coverage for that device. On a ~$150 used device that cost is already priced in.

#### 5. International Exynos Galaxy — why it fell off the list

- Historically unlockable (One UI ≤7): Developer options → OEM unlocking → Download mode → long-press Volume Up, then complete setup online so VaultKeeper releases the bootloader (Magisk's Samsung section documents this flow, including the VaultKeeper step: https://github.com/topjohnwu/Magisk/blob/master/docs/install.md).
- **Knox eFuse — the irreversible consequence, from Samsung's own documentation:** Samsung Knox Platform for Enterprise FAQ: the Knox Warranty Bit *"is a one-time programmable bit e-fuse, which can only be turned from 0X0 to 0X1 (i.e. tripped)"* when a non-Knox bootloader or kernel is installed; once tripped, existing Workspaces are permanently locked, new ones cannot be created, and *"other Samsung services that utilize Knox security stop working (Samsung Pay, Secure Folder)."* — https://docs.samsungknox.com/admin/knox-platform-for-enterprise/faq/. Samsung's Knox support article adds that a tripped bit *"can't be reverted"* and restoring Knox services requires *"a hardware replacement of the device's Printed Board Assembly."* — https://docs.samsungknox.com/admin/knox-admin-portal/kbas/kba-360039680233/. Magisk's docs say the same in one line: *"Installing Magisk WILL trip your Knox Warranty Bit, this action is not reversible in any way."*
- Add the One UI 8 unlock removal (§0), US band mismatches on Exynos imports, and no US warranty, and this candidate fails on every axis the Pixel passes. **Excluded from recommendation.**

---

## 2. Exact unlock + root procedure — TOP candidate: Pixel 8 Pro (factory-unlocked variant)

> **PREPARATION ONLY.** This is the ready-to-execute script for *if and when* Zachary says go. Nothing below has been run. Steps are sourced from AOSP/Google and Magisk's official documentation only. Version note: Magisk's docs are a living document (the `master` install.md was crawled 2026-11-10 for this plan); re-open it on execution day and follow the then-current text if it differs.

### 2.0 Prerequisites

| Item | Detail | Verify by |
|------|--------|-----------|
| The right unit | Pixel 8 Pro, **factory/Google unlocked** (model G1MNW unlocked variant in US listings). NOT a Verizon-carrier model | OEM unlocking toggle actually toggles (Step 1) — this is the gate |
| Host computer | His VM or the phone-side Termux is **not** sufficient for fastboot flashing — use a PC-class host with a USB data cable. Google SDK Platform-Tools (`adb`, `fastboot`) from Google's official distribution | `adb --version` and `fastboot --version` print versions (AOSP doc's own check) |
| Battery | Charge to ≥60% before starting | On-device battery indicator |
| Backup | The second device starts empty by design — keep it that way. No accounts that matter, no data that matters, until root is proven | Nothing to back up = the plan working as intended |
| Downloads staged in advance | (1) Latest Magisk APK **only** from the official GitHub: https://github.com/topjohnwu/Magisk (releases). Magisk has no official download website — the app itself warns that files from other sources can be malicious. (2) The factory image for the device's *exact current build* from Google: https://developers.google.com/android/images?hl=en&authuser=002 | Build number on device (Settings → About phone) matches the factory image build string character-for-character |
| Time blocked | 2–3 hours uninterrupted for a first run (see §5) | — |

### 2.1 Step 1 — Prove unlockability before touching anything irreversible

1. Settings → About phone → tap **Build number** seven times → Developer options unlocks. *(AOSP doc, "Enable your USB connection.")*
2. Settings → System → Developer options → enable **OEM unlocking** and **USB debugging**.
   - If OEM unlocking is greyed out: connect the device to the internet and let it check in; AOSP suggests forcing a check-in via the dialer code `*#*#CHECKIN#*#*` (`*#*#2432546#*#*`).
   - If it *still* won't enable: per AOSP, the device is likely carrier/SIM-locked and **the bootloader can't be unlocked. STOP. Return/exchange the unit.** This is a no-cost stop — nothing has been modified.
3. **Verification that proves this step:** the OEM unlocking toggle is on and stays on after a reboot, and `adb devices` lists the device from the host.

### 2.2 Step 2 — Unlock the bootloader (⚠️ this is the data-wipe step)

Per AOSP "Flash with Fastboot" (https://source.android.com/docs/setup/build/running?hl=en&%3Bauthuser=2&authuser=2):

1. `adb reboot bootloader` (or power off, then hold Volume Down + Power).
2. Confirm the host sees it: `fastboot devices`.
3. Run: `fastboot flashing unlock`
4. On the device screen, use Volume keys to select the unlock option and Power to confirm. AOSP: *"Confirm that you want to erase all user data and unlock the device."*
5. The device factory-resets and reboots. Complete minimal setup, re-enable Developer options + USB debugging.

**Data wipe reality:** Unlocking erases *all* user data — this is by AOSP design ("the device should perform a factory data reset to prevent unauthorized data access"). It is not optional and not partial. On a dedicated second device bought empty, the cost is zero — which is the entire point of the second-device shape.

**Verification:** Bootloader screen shows the unlocked state; boot shows Google's unlocked-bootloader warning splash (expected, permanent while unlocked); `fastboot getvar unlocked` returns `unlocked: yes` in fastboot mode.

**Point of no return?** **No.** On Pixel, unlocking alone burns nothing. You can flash stock and relock (§2.5) and return to a fully stock, attestation-passing device. The commitment is real but reversible.

### 2.3 Step 3 — Root with Magisk (official patch method)

Per Magisk's official install documentation (https://github.com/topjohnwu/Magisk/blob/master/docs/install.md):

1. Install the Magisk APK (from the official GitHub only) on the Pixel. Open it and read the **Ramdisk** value on the home screen — it determines which image holds the ramdisk. Pixel 8 Pro launched with Android 14: devices launched on Android 13+ keep the generic ramdisk in **`init_boot.img`** — that is the image to patch. (If Magisk's Pixel shortcut is offered — "Download latest Pixel factory image" — it fetches the image matching the current build from Google's servers; that is an official-docs path, not a third-party mirror.)
2. Get the stock image from the **exact build the device is running**: download the factory image from Google's factory images page, extract `init_boot.img` from it. *A mismatched build is the most common cause of a bootloop* — build strings must match exactly.
3. In the Magisk app: **Install → "Patch firmware / image"** → select the factory image `.zip` (or the extracted `init_boot.img`) → let it patch. Output lands in Download as `magisk_patched-[version]_[random].img`.
   - Magisk's warning, verbatim in substance: **NEVER** flash a patched image shared by someone else, and **ALWAYS** patch the image on the same device where Magisk will be installed.
4. Pull it to the host: `adb pull /sdcard/Download/magisk_patched-[version]_[random_strings].img`
5. Flash it to the partition it came from:
   ```
   adb reboot bootloader
   fastboot flash init_boot magisk_patched-[version]_[random_strings].img
   fastboot reboot
   ```
6. On reboot, open Magisk. It will prompt for an environment/additional setup fix — accept it and let it reboot.

**Verification that proves root:**
- Magisk app home screen shows Magisk *Installed* with a version number (not "N/A").
- From a shell (`adb shell` or Termux): `su -c id` returns `uid=0(root)`. That line — uid 0, not 2000 — is the whole objective of this plan, and it is checkable in one command.
- Omnidevient's own probe suite is then installed and run on-device (per his rule: proofs run on the device, produced by the device).

### 2.4 Brick-risk points and their recoveries

| # | Risk point | What goes wrong | Recovery | Severity |
|---|-----------|-----------------|----------|----------|
| B1 | Wrong-build `init_boot.img` patched/flashed | Bootloop (device reaches bootloader, never Android) | Boot to fastboot (Volume Down + Power), flash the **stock** `init_boot.img` from the correct factory image: `fastboot flash init_boot init_boot.img`, reboot. No data loss beyond the unlock wipe already done | Low — routine, documented |
| B2 | Bad Magisk module (post-root) | Bootloop after a module install | Boot to Safe Mode (Magisk auto-disables modules in Safe Mode), remove the module, reboot. Or `adb wait-for-device shell magisk --remove-modules` from the host while it bootloops | Low |
| B3 | Corrupted flash / wrong partition | Device boots only to fastboot, or "no valid operating system" | Full factory restore: download the factory image, run its `flash-all` script (or use Google's Android Flash Tool at flash.android.com in Chrome/Edge over WebUSB). Google: factory images *"allow you to restore your Nexus or Pixel device to its original factory firmware"* — https://developers.google.com/android/images?hl=en&authuser=002. **This wipes data** (the script's `-w` behavior / tool default) | Medium — device recovers, data does not. Acceptable on an empty experiment device |
| B4 | Anti-rollback trap | Flashing a build *older* than the anti-rollback floor after certain updates leaves the fallback slot unbootable | Prevention, not cure: Google's factory-images page carries per-release special instructions (e.g. the May 2025 / May 2026 notes: after booting the new build once, sideload the matching full OTA so **both slots** hold a bootable image with the incremented bootloader). **Rule for this project: never downgrade. Only ever flash the current build or newer.** | High if ignored; zero if the rule is kept |
| B5 | Relocking with anything non-stock still on the device | **Hard brick risk.** Relocking a bootloader over a modified boot image can make the device refuse to boot with no fastboot path back | Prevention: §2.5 order is absolute — factory flash first, boot stock fully, verify, *then* relock. Never relock as a shortcut to "undo root" | **The one genuinely dangerous step in the whole plan. It is optional and not part of the root path** |
| B6 | USB disconnect / power loss mid-flash | Partial partition write | Re-enter fastboot (it is ROM-resident and survives), reflash the affected image or run the full factory restore (B3) | Low on Pixel; this is why Pixel was chosen |

There is no Samsung-style Download Mode / Odin on Pixel — fastboot *is* the recovery environment, and it lives below everything that can be flashed wrong in B1–B3. A true hard brick on a Pixel (fastboot itself unreachable) is not a documented outcome of any step in this procedure; it generally requires bootloader-partition corruption, which this procedure never writes to.

### 2.5 Rollback / unroot / restock — full exit procedure

Any of these can be executed at any time Zachary wants the experiment over:

**Exit A — Unroot only (keep unlock):** In the Magisk app, use its built-in uninstall ("Uninstall Magisk → Restore Images" / complete uninstall per the app's current UI). Magisk's docs: *"The easiest way to uninstall Magisk is directly through the Magisk app."* Verification: Magisk app gone / shows not installed; `su` no longer exists.

**Exit B — Full restock + relock (device returns to as-sold state):**
1. Flash the complete factory image for the current build (`flash-all` or Android Flash Tool). Let it boot into stock Android and complete setup. **Verify:** no Magisk, no root, build number matches the factory image.
2. `adb reboot bootloader`
3. `fastboot flashing lock` (AOSP's relock command for 2015+ devices) and confirm on-device. This wipes data again — expected.
4. **Verify:** bootloader shows locked; boot warning splash gone; a Play Integrity checker reports MEETS_STRONG_INTEGRITY again; Google Wallet / banking apps install and run. That verification set is the proof the exit was complete.

**Exit C — Sell/discard prep:** Exit B, plus factory reset from Settings, plus remove the Google account. The device carries no Knox-style scar — a restocked Pixel is indistinguishable in attestation from a never-unlocked one.

### 2.6 What verification proves each stage (summary gate list)

| Stage | Proof |
|-------|-------|
| Unlockable unit | OEM unlocking toggle on, persists across reboot |
| Unlocked | `fastboot getvar unlocked` → `yes`; warning splash present |
| Rooted | Magisk app shows Installed + version; `su -c id` → `uid=0(root)` |
| Omni-ready | Omnidevient installed, its on-device probe suite passes, root grant visible in Magisk's Superuser tab |
| Restocked | Locked bootloader + MEETS_STRONG_INTEGRITY + Wallet works |

---

## 3. What root unblocks for Omnidevient — and what it does not

### 3.1 What root genuinely unblocks (mapped to the known walls)

| Known wall on the S24 today | What uid 0 changes | Honest mechanism |
|-----------------------------|--------------------|------------------|
| **Low-memory reaping** — Termux, Tailscale, Shizuku and Omni's own processes get killed overnight; the hub link and SSH die with them (root cause recorded 2026-11-18: low-memory kills, not sleep settings) | Root can pin processes out of the LMK's reach: adjust `oom_adj`/`oom_score_adj`, whitelist in the kernel's lowmemorykiller, set persistent process priorities, and restart-on-death from a root daemon that itself cannot be reaped by app-level policy | This is the single biggest win. On stock, every survival trick is a request the OS may refuse. As root, survival is a configuration the OS obeys |
| **Broker at uid 2000, not 0** — Shizuku/rish gives shell (uid 2000). Real root-only operations are refused; Android 17 already refused rish's attempt to restore the ADB-TCP listener ("must be root") | A Magisk root daemon *is* uid 0. `su` from Omni = actual root shell: iptables, service control, partition-level reads, `cmd` internals, SELinux-context operations that shell cannot do | The privilege ceiling stops being negotiated per-operation |
| **Device Owner / crown irrelevance** — the crown is HELD: Ziggster Assist v3.9.2 holds Device Owner; the platform refused transfer (`SecurityException: Attempt to remove non-test admin`); the only route is a special Ziggster Assist build needing his separate word | Root makes the entire Device Owner question moot on the second device. DevicePolicyManager restrictions exist to constrain *apps*; root operates below that layer. Policies can be read, set, or bypassed directly; no crown, no transfer, no special build | An entire multi-week blocked workstream simply evaporates — on the Jarvis body. (The S24's crown question remains exactly as it is, untouched) |
| **True always-on mic** — Android 14+ throws SecurityException creating a microphone foreground service from the background; voice sessions must start from a visible Activity | Root can grant/keep RECORD_AUDIO without the FGS-type gauntlet, whitelist the voice process from battery and mic-privacy gating, and run the wake-word listener as a persistent system-level service. (The mic *privacy indicator/toggle* is still hardware/OS-surfaced to the user — root configures policy, it does not make recording invisible, and on his own device with his own agent that is the correct shape anyway) | Wake-word → ASR → brain can finally be a daemon, not an activity that must be babysat |
| **App-data backup** — stock Android sandboxes every app's data; backups are whatever each app deigns to export | Root reads `/data/data/<package>` directly: full-fidelity backup/restore of any app's data, databases, tokens and state (Swift Backup / Neo Backup class tools, or plain `tar` as root) | The Jarvis body can snapshot and restore its whole software state — including Omnidevient's own |
| **System-level hooks** — LSPosed/Zygisk-class instrumentation, system_server hooks, `app_process` injection are root-only frameworks | Zygisk (built into Magisk) + LSPosed enable hooks into any process: notification interception below the listener API, input injection below the accessibility layer, per-app network control, sensor spoofing for tests | Omni stops asking APIs for permission and starts instrumenting the system it lives in |
| **Accessibility fragility** — restricted-settings gates, Enhanced Confirmation Mode, services unbound by the OS | Root can enable/bind accessibility services via settings DB writes, protect them from being killed, and — more importantly — make them a *fallback* instead of the only hand: root input injection (`input` as root, `/dev/input` writes) does not depend on an accessibility service staying alive | The hand stops falling off |
| **Boot survival** — Termux:Boot is the one fragile boot leg; force-stop = stopped state suppresses everything until manual launch | A Magisk `service.d` / `post-fs-data` script runs at every boot as root, before user unlock completes its app phase: start sshd, start the hub client, start Omni, set the survival configuration — no Termux:Boot dependency, no stopped-state trap for root daemons | Reboot stops being an outage |
| **Network control** — VPN slot contention, no firewall, Tailscale reaped | Root: iptables/nftables firewall, per-app routing, run Tailscale in a protected context, bind listeners on privileged ports directly | The phone↔hub↔VM mesh gets a leg that stays up |

### 3.2 What root does NOT fix (honest split)

| Non-fix | Why |
|---------|-----|
| **Brain speed** | Inference speed is silicon + RAM + thermals. Root does not add a faster NPU. A Pixel 8 Pro's Tensor G3 will run a 7B Q4 model at modest tokens/sec whether rooted or not — root only stops the OS from *killing* the brain, it does not make the brain faster. If tokens/sec disappoints, the fix is the OnePlus 11's Snapdragon 8 Gen 2 / 16 GB (§1), or keeping the brain on the S24's Ollama/qwen3-vl and using the rooted body as senses+hands — an architecture root makes *easy*, not one it forces |
| **Hub deaths** | The hub broker lives on the VM (`hub_server.py`, port 8443, watchdog/flock history). Its deaths were VM-side (supervisor never switched on; /tmp cleared on recycle). A rooted phone keeps its *tunnel leg* alive better, but if the VM-side hub is down, the rooted phone is a healthy client of a dead server. Separate problem, separate fix — already largely addressed VM-side |
| **Play Integrity / banking** | Root makes this *worse*, not better (§4). The Jarvis body should be assumed to fail STRONG integrity permanently while rooted. That is acceptable only because the S24 remains the money phone |
| **Samsung-specific losses** | Irrelevant on Pixel — but note the inverse: nothing about this plan recovers Samsung Pay, Secure Folder, or Galaxy Watch pairing *on the Jarvis body* if a Samsung body had been chosen. On Pixel the equivalents (Wallet tap-to-pay) are lost while rooted/unlocked (STRONG fails) and restored on restock (§2.5) |
| **Physical/platform consent taps** | Fingerprint enrollment, SIM/eSIM carrier activation, and anything requiring a human on a carrier's system remain human steps. Root is not a carrier |
| **The Q3 response-mode doctrine and other open design questions** | Root changes what Omni *can* do, not what Zachary has decided it *should* do. His open doors stay his doors |

---

## 4. Risk register

| # | Risk | Likelihood / Impact | Mitigation | Limit of the mitigation |
|---|------|--------------------|------------|------------------------|
| R1 | **Play Integrity failure** — unlocked bootloader fails MEETS_DEVICE_INTEGRITY and MEETS_STRONG_INTEGRITY (hardware attestation honestly reports `verifiedBootState: UNLOCKED`). Banking apps, Google Wallet tap-to-pay, some games refuse | Certain while rooted / High *if* the Jarvis body were asked to do money — by design it never is | **Architectural mitigation: the S24 stays the money phone.** On the Jarvis body: Magisk DenyList + Zygisk hiding can restore BASIC and often DEVICE integrity for apps that only check those tiers (PlayIntegrityFork/TrickyStore class modules are the current ecosystem) | **STRONG is not honestly obtainable** on an unlocked device — it requires hardware-signed attestation of a locked bootloader. Module ecosystems that chase STRONG rely on leaked keyboxes that Google revokes in waves; treat any STRONG pass as temporary and borrowed. Any app that hard-requires STRONG (some banks, Wallet pay) must live on the S24. Full stop |
| R2 | **Payment/watch pairing equivalents** — Pixel: Google Wallet pay fails under R1. Pixel Watch pairing itself works, but Wallet on watch inherits the phone's integrity problem. (Samsung equivalents — Samsung Pay/Secure Folder — are Knox-fuse permanent losses, but only on a Samsung body, which this plan rejects) | Certain (Wallet pay) / Low impact by design | Keep all payment instruments on the S24 only. Do not enroll cards on the Jarvis body at all — then there is nothing to lose | None needed beyond the split |
| R3 | **Warranty** — Pixel: Google's position is that unlocking/rooting may void warranty for damage attributed to modification; the used device's warranty is mostly expired anyway. Motorola explicitly voids on unlock; OnePlus historically tolerant on hardware faults but the used market makes it moot | Low / Low | Buy used, price assumes no warranty. Restock (Exit B) before any service interaction | A restocked Pixel passes attestation again, but Google can still see unlock history on their side for Google-store devices — assume no warranty from day one and the math still works at ~$300 |
| R4 | **Update path after root** — OTA updates will not apply cleanly over a patched `init_boot`; accepting an OTA naively can unroot or bootloop | Certain on first OTA / Medium | Magisk's documented A/B flow: install OTA to the inactive slot via Magisk's "Install to Inactive Slot (After OTA)" method, *or* the manual monthly ritual: download the new factory image, patch its `init_boot`, flash update + patched image together. Never take an OTA without doing this deliberately. Security patches therefore arrive days late, by hand | This is a permanent tax on rooted devices: updates become a scheduled 20-minute manual procedure instead of automatic. Budget for it (§5) or accept falling behind on patches — do not accept OTAs blind |
| R5 | **Security posture change** — an unlocked, rooted device has no verified boot: any app granted root, and anyone with physical access + fastboot, owns the device. Malware that gains root is total | Structural / High if the device holds real accounts — by design it holds none | Jarvis body holds **no banking, no primary email, no password vault, no personal messages**. Dedicated Google account (or none). Magisk superuser prompts: grant root only to Omni and named system tools; DenyList everything else. Keep the bootloader warning as a feature: it announces the state honestly | Root is a deliberate security downgrade traded for capability. The trade is only sound because of the two-device split. If Zachary ever wants the Jarvis body to carry personal data, this register must be re-read first |
| R6 | **Brick** | Low on Pixel (see §2.4) / Medium impact (device cost) | Pixel factory images + fastboot recovery cover every documented failure of this procedure except the self-inflicted relock-over-modified (B5), which the procedure forbids | The residual risk is human error under fatigue — hence the time-box and the "no relock" rule |
| R7 | **Wrong-unit purchase** — a Verizon/carrier Pixel that can never unlock (the #1 way this plan wastes money) | Medium / Cost of return shipping at worst | Buy from a seller with returns (Swappa/BackMarket class); on arrival, Step 1 (§2.1) is performed **before** the return window closes; if the toggle is grey after check-in, return it as not-as-described (carrier-locked vs factory-unlocked is a listing fact) | Requires Zachary to run Step 1 promptly on arrival — it takes 5 minutes and touches nothing irreversible |
| R8 | **Anti-rollback / slot trap** after a monthly update (B4) | Low if the never-downgrade rule holds / High if hit | Always flash current-or-newer; after a major update, sideload the matching full OTA once so both slots are bootable, per Google's factory-image page notes | Rule-based, not tool-based — it lives in the runbook, §2.4 |
| R9 | **Module supply chain** — Magisk modules run as root; a malicious or sloppy module is a total compromise of the Jarvis body | Medium / Medium (contained by R5's no-real-accounts rule) | Modules only from their official GitHub repos, pinned versions, one at a time with a boot test between each; keep a known-good module list in the project folder | No store review exists for root modules. Discipline is the control |
| R10 | **Scope creep back onto the S24** — success on the second device tempts "just do the S24 too" | — / Critical | Recorded here in advance: **the S24 cannot be unlocked anyway (§0), and would not be if it could.** Its Knox fuse, its role as the money/comms phone, and his only-phone status each independently forbid it | This line is the plan protecting itself |

---

## 5. Decision page — the one page Zachary acts on

### Recommendation

**Buy a factory-unlocked Google Pixel 8 Pro (12 GB RAM, 256 GB preferred, 128 GB acceptable), used, from a returns-friendly seller. Root it with Magisk per §2. The S24 is not touched, at any point, for any reason.**

Runner-up if Pixel stock/pricing fails: factory-unlocked OnePlus 11 16/256 (CPH2451) — faster brain, harder recovery. Budget fallback: retail-unlocked Motorola Edge (2024) — accept a slower brain.

### Expected total cost (search-finding ranges, Dec 2026 — verify at purchase)

| Item | Range |
|------|-------|
| Pixel 8 Pro used (Swappa sold $274–$350) | **$275–$350** |
| USB-C data cable (if none spare) + basic case | $0–$25 |
| Shipping / tax variance | $0–$30 |
| Software (Platform-Tools, Magisk, factory images) | $0 — all official and free |
| **Total** | **≈ $275–$405, one time. No subscriptions. No paid unlock services.** |

### Time required

| Phase | Time | Who |
|-------|------|-----|
| Arrival check — Step 1 unlockability proof (§2.1) | ~5 min, same day it arrives (return window!) | Zachary or agent-guided |
| Unlock + root (§2.2–§2.3), first run, unhurried | **2–3 hours** one sitting | Agent-guided, Zachary present |
| Omnidevient install + on-device probe suite | Half a day of project work, separate session | Agent |
| Monthly update ritual thereafter (R4) | ~20 min/month | Agent-guided |

### The exact sequence if he says go

1. **Purchase** the Pixel 8 Pro per the spec above (his tap — money is always his tap).
2. **On arrival:** Step 1 only — enable Developer options, prove the OEM unlocking toggle works. If it doesn't: return the unit, stop, lose nothing.
3. **Staging (agent, no device touched):** download Platform-Tools, the official Magisk APK, and the factory image matching the unit's build; verify build strings match; write the session runbook.
4. **Execution session:** §2.2 unlock → verify → §2.3 Magisk patch/flash → verify `su -c id` returns `uid=0(root)`.
5. **Hardening:** dedicated account only, DenyList configured, root granted only to Omnidevient + named tools, boot scripts for Omni/hub/SSH survival installed and tested by rebooting.
6. **Proof:** Omnidevient's probe suite runs on-device; results filed in this project folder. Reboot-survival test: reboot the phone cold and confirm Omni + hub link return with no human touch — the test the S24 has never passed.
7. **Only then:** migrate Jarvis duties to the rooted body in stages, S24 Omni stays running until each duty proves out on the new body.

### The point of no return — clearly marked

> **On the Pixel 8 Pro path, there is no hardware point of no return.**
> - Unlocking: reversible (restock + relock, §2.5, restores STRONG integrity).
> - Rooting: reversible (Magisk uninstall / factory flash).
> - Data wipe: certain, twice over (unlock wipes; factory restore wipes) — but the device starts empty *by design*, so nothing of Zachary's is ever on it to lose.
> - The only step in the entire procedure that can create an unrecoverable state is **relocking the bootloader while modified images are still installed (§2.4, B5)** — and that step is *not part of this plan*. It is listed only so it is never done by accident.
>
> **Contrast, for the record:** on any Samsung body the point of no return is real and physical — flashing unofficial images trips the Knox eFuse from 0x0 to 0x1 permanently (Samsung's own docs: it *"can't be reverted"*; only a main-board replacement restores Knox). That is one of the reasons the Samsung candidate was rejected and the S24 was never a candidate at all.

### What Zachary is actually deciding

Not "should the S24 be rooted" — it can't be, and it shouldn't be. The decision is only: **spend ~$275–$405 and one guided afternoon to give Omnidevient a body it fully owns, while the phone his life runs on stays exactly as safe as it is today.** If the experiment fails at any point, Exit B (§2.5) returns a stock Pixel that can be resold at close to its purchase price — the search ranges above suggest the net cost of a failed experiment is roughly the shipping.

---

## Sources (per claim, collected)

**S24 / Samsung lock status**
- TheCustomDroid, Samsung bootloader unlock guide (US/Canada Snapdragon non-unlockable; OEM toggle absent): https://www.thecustomdroid.com/samsung-galaxy-bootloader-unlock-guide/
- Samsung Community thread summary: https://stg-r1.community.samsung.com/t5/galaxy-s/unlock-the-bootloader/m-p/29194990/highlight/true
- Unloky 2026 Samsung unlock guide (One UI 8 removal; Knox counter 0x0→0x1): https://unloky.com/unlock-guide/unlock-the-bootloader-of-samsung-galaxy-phone
- TheCustomRom, De-Google Samsung 2026 (US models permanently locked; One UI 8 reports; Knox disables Wallet/Secure Folder): https://thecustomrom.com/guides/de-google-samsung-2026
- DroidRooter, Unlock Bootloader 2026 guide + brand status table (checked 2026-11-05): https://www.droidrooter.com/blog/unlock-bootloader-android-guide

**Knox eFuse (Samsung official)**
- Samsung Knox Platform for Enterprise FAQ: https://docs.samsungknox.com/admin/knox-platform-for-enterprise/faq/
- Samsung Knox Admin Portal KB (tripped bit can't be reverted; PBA replacement): https://docs.samsungknox.com/admin/knox-admin-portal/kbas/kba-360039680233/

**Pixel unlock / restore (Google official)**
- AOSP, Flash with Fastboot (OEM unlocking, `fastboot flashing unlock`, relock, carrier-lock warning): https://source.android.com/docs/setup/build/running?hl=en&%3Bauthuser=2&authuser=2
- Google, Factory Images for Nexus and Pixel Devices (restore to factory firmware; relock after; anti-rollback slot instructions): https://developers.google.com/android/images?hl=en&authuser=002

**Magisk (official)**
- Magisk install documentation, topjohnwu/Magisk `master` (patch method, Pixel factory-image option, Samsung/Knox/VaultKeeper section, uninstall, OTA-to-inactive-slot guidance): https://github.com/topjohnwu/Magisk/blob/master/docs/install.md

**OnePlus / Motorola unlock**
- TheCustomRom, OnePlus unlock commands by model (LineageOS-sourced): https://thecustomrom.com/guides/unlock-bootloader-oneplus
- DroidRooter, OnePlus 12/13 root guide (no wait/gate on retail; T-Mobile exception): https://www.droidrooter.com/blog/oneplus-12-13-root-guide
- Droid Developers, Bootloader Unlock in 2026 by brand (Motorola portal; carrier exclusions): https://droid-developers.com/bootloader-unlock-brands-2026/
- DroidRooter, Motorola Moto G & Edge root guide 2026 (official portal, no Knox-equivalent fuse): https://www.droidrooter.com/blog/motorola-moto-root-guide-2026

**Play Integrity**
- Play Integrity verdict analysis (BASIC/DEVICE/STRONG matrix; rooted+PIF passes DEVICE, fails STRONG): https://github.com/zahidaz/awake/blob/HEAD/docs/platform-abuse/play-integrity.md
- Engadget summary (rooting triggers Play Integrity failures; Strong disappears): https://www.engadget.com/2317775/never-do-these-things-on-android-phone/

**Used prices (search findings, sold listings, Nov–Dec 2026 crawls — not live-verified)**
- Pixel 8 Pro, Swappa: https://swappa.com/listing/view/LABY97990 · https://swappa.com/listing/view/LALP75862 · https://swappa.com/listing/view/LABV47542
- Pixel 8, Swappa: https://swappa.com/listing/view/LZDH32780 · https://swappa.com/listing/view/LABI41109
- OnePlus 11 16/256, Swappa: https://swappa.com/listing/view/LAJT18932 · http://Swappa.com/listing/view/LALP57256
- Motorola Edge (2024), Swappa price index: https://swappa.com/prices/motorola-edge-2024

---

*End of plan. Preparation only — no device was touched, no account was used, nothing was purchased in the making of this document.*

---

## 6. Verizon conditions — verified (added 2026-12-02)

**Zachary's conditions, verbatim (2026-12-02 ~05:24 CST):** *"Long as Verizon doesn't stop working and I can still use their service and they don't make it where I have to pay off the phone, then I'll let you do everything to backup and setup new device."*

**Top-line verdict: BOTH CONDITIONS PASS on official Verizon sources. Nothing in the verification below came back negative.** One honest limit, stated up front: Verizon compatibility for a *specific used unit* can only be finally confirmed by running that unit's IMEI through Verizon's own checker once the unit is identified — but that check only matters for the optional future line-move in §6.1(b). The plan as written never moves the line, so it does not depend on it.

### 6.1 Service continuity

#### (a) Buying a separate factory-unlocked phone elsewhere and using it as a Wi-Fi / tailnet device — does it touch his Verizon account at all?

**Verdict: NO. Proven by the structure of Verizon's own terms, not just by absence of a rule.**

- The purchase is a retail transaction with a third-party seller (Swappa / BackMarket / eBay class). Verizon is not a party to it. No Verizon agreement is signed, no line is added, no device is activated.
- Verizon's Device Payment FAQ defines what a device payment agreement *is*: an installment agreement entered when you buy a device *through Verizon's device payment program*, paired with the Verizon Customer Agreement for "your data, text and calling plan." A device bought elsewhere, never activated, creates neither. Source: https://www.verizon.com/support/device-payment-faqs/
- Verizon's own BYOD page shows the only door through which an outside device ever touches a Verizon account: the owner *chooses* to start the BYOD flow — check compatibility, set up a number, choose a plan. Nothing in that flow is automatic; a device that is never put through it is never registered. Source: https://www.verizon.com/business/products/mobile/plans/bring-your-own-device/
- Verizon's Device Locking FAQ states the mirror-image fact: *"Verizon's device locking policy doesn't apply when you bring your own device"* — and a fortiori it does not apply to a device that is never brought at all. Source: http://verizon.com/support/device-locking-faqs/
- In this plan the Pixel runs on home Wi-Fi and the tailnet only. **No SIM is inserted, no eSIM profile is downloaded, no IMEI is submitted to Verizon, no activation is started.** There is no mechanism in any Verizon source found by which Verizon would even learn the device exists, let alone change his service. His S24 keeps his line, his number, and his plan, untouched, and keeps working exactly as it does today.

#### (b) If he later chose to move his line: is the factory-unlocked Pixel 8 Pro Verizon-compatible?

**Verdict: YES by model and bands — subject to the per-unit IMEI check, which is Verizon's own final gate.**

- **Bands (US model G1MNW):** LTE bands include **13** (Verizon's core 700 MHz coverage layer), 2, 4, 5, **66**; 5G bands include **n77** (Verizon C-band), **n260 / n261** (Verizon mmWave), n2, n5, n66, n70. That covers every band Verizon uses for LTE and 5G service. Spec source: https://m.gsmarena.com/google_pixel_8_pro-ampp-12545.php (G1MNW band list); band-role cross-check: https://www.phonescoop.com/phones/phone.php?p=6983 (labels LTE band 13 "USA (Verizon)" and n77-C 3700 MHz C-Band).
- **CDMA-less is not a barrier — it is the current network.** Verizon retired its 3G CDMA network on December 31, 2022; its network is now LTE/5G with VoLTE voice, which the Pixel 8 Pro supports. A phone with no CDMA radio is the normal case on Verizon today, not an exception. Source (Verizon official): https://www.verizon.com/business/support/services-and-apps/cdma-network-retire/
- **Certification:** Verizon does not publish a static "certified unlocked Pixel" list to cite; its certification test *is* the IMEI checker in its BYOD flow — Verizon's BYOD page: a device is eligible if it "is unlocked and its hardware and software must be compatible with our mobile network," confirmed by entering the device ID (IMEI). US factory-unlocked Pixel 8 Pros are built for this network (bands above), but a specific used unit's IMEI could still fail for unit-level reasons (e.g. reported lost/stolen, or the unit is actually a different variant than listed). **Procedure if a line move is ever wanted:** run the candidate unit's IMEI through Verizon's checker *before* relying on it — and, for a purchase, prefer a seller whose return window covers a failed check.
- **Cost note for that hypothetical:** Verizon's eSIM FAQ states there is **no charge** to move a line to another device via the My Verizon app, and its activation support page treats "Activate or switch device" on an existing line as a device change, distinct from an upgrade. Sources: https://www.verizon.com/support/my-verizon-app-esim-faqs/ · https://www.verizon.com/support/how-to-activate-device-video/ — **This plan does not do this. It is recorded only so a future choice is informed.**

#### (c) The Verizon-branded Pixel trap — the purchase-screening check, restated exactly

**A Pixel sold by Verizon is bootloader-locked permanently, and SIM-unlocking it does not change that.** Two different locks, two different systems:

- Verizon's locking policy governs the **SIM/carrier lock** only. Its FAQ: all devices sold by Verizon or its authorized retailers follow that policy, and (for standard monthly devices activated before 1/27/2026) they unlocked automatically after 60 days; under the policy from 1/27/2026 they unlock when paid in full. Source: http://verizon.com/support/device-locking-faqs/
- The **bootloader lock** is separate and survives SIM unlock. Swappa's GrapheneOS buying guide states it plainly: on carrier-branded Pixels, "particularly Verizon models," the **OEM unlocking** toggle is "greyed out permanently… You cannot enable it by paying off the device, by getting a carrier unlock for SIM purposes, or by any software trick," and listings that say "unlocked" often mean SIM-unlocked only. Source: https://swappa.com/blog/grapheneos-guide-which-pixel-to-buy/
- AOSP's own warning (already cited in §1): if OEM unlocking stays unavailable after the device connects to the internet and checks in, "your device might be SIM locked by your carrier and the bootloader can't be unlocked." Source: https://source.android.com/docs/setup/build/running?hl=en&%3Bauthuser=2&authuser=2

**SCREENING CHECK — a unit is buyable only if ALL of these hold:**

1. The listing says **factory unlocked / Google Store unlocked / unlocked by Google** — not merely "unlocked," and **not** "Verizon unlocked," "carrier unlocked," or "SIM unlocked." Those last three can all describe a Verizon-variant unit whose bootloader will never open.
2. The listing's carrier field is **Unlocked**, not Verizon (on Swappa, carrier and unlocked versions are listed separately — filter to Unlocked *before* browsing).
3. Model is the US factory-unlocked Pixel 8 Pro, **G1MNW**, 12 GB RAM.
4. No Verizon branding in listing photos, description, or boot screen.
5. Ask the seller, before purchase where the platform allows it, to confirm: *Developer options → OEM unlocking can be toggled on.* A seller who cannot or will not check is a pass, not a maybe.
6. **On arrival, before the return window closes (§2.1, Step 1):** enable Developer options, connect to Wi-Fi, let the device check in, and move the **OEM unlocking** toggle. If it is greyed out and stays greyed out after check-in, the unit is a carrier variant regardless of what the listing said — **return it as not-as-described and stop.** Nothing irreversible has been done at that point; the only cost is return shipping.

### 6.2 Payoff — does anything make him pay off the S24 early?

**Verdict: NO. Nothing in this plan is a payoff trigger, and every trigger Verizon names is a thing this plan provably does not do.**

#### (a) How the agreement behaves when he buys an unrelated unlocked device elsewhere

Verizon's Device Payment FAQ describes a closed system: the agreement bills monthly installments over its 36-month term; "you can pay off your entire device payment agreement balance at any time" — payoff is presented as the customer's *option*, never as something a third-party purchase imposes. The FAQ's list of reasons a remaining balance gets billed out is exhaustive in the source and is quoted in (b) below; buying a phone from someone else is not on it, and there is no Verizon mechanism connecting a Swappa/BackMarket/eBay purchase to his account (see §6.1(a)). Source: https://www.verizon.com/support/device-payment-faqs/

**Therefore: the S24's installments continue on their normal monthly schedule, unchanged in amount and end date. No acceleration, no lump sum, no new agreement.**

#### (b) What WOULD trigger payoff — the full list, and how the plan avoids each

From Verizon's Device Payment FAQ, *"Why am I being billed for the remaining balance of my device payment agreement?"* — the remaining balance is billed when:

| # | Trigger (Verizon's own list + related FAQ rulings) | In this plan? |
|---|------------------------------------------------------|---------------|
| T1 | **You disconnected the line of service** associated with the device payment agreement | **NO** — the line is never disconnected. It stays live on the S24 |
| T2 | The device bought under the agreement **was never active** on a line of service | **NO** — the S24 is his active phone today and stays so |
| T3 | **Early upgrade** through Verizon, and the old smartphone **wasn't returned** | **NO** — no upgrade of any kind is made through Verizon |
| T4 | **Disconnecting a mobile number with an active agreement** — "the remaining balance of that agreement is due on your next bill" (same FAQ); the disconnect FAQ adds the final bill "will include any applicable outstanding device balance" and remaining promotional balances are charged in full, credits stop | **NO** — no line is disconnected, ported, or closed. Sources: https://www.verizon.com/support/device-payment-faqs/ · https://www.verizon.com/support/disconnect-cancel-mobile/ |
| T5 | **Voluntarily paying it off** (his own choice — e.g. to trigger a SIM unlock) | **NO** — nobody pays anything off. Note the side-effect Verizon states: paying off stops any monthly promotional credits for that device. Another reason to leave the agreement alone |
| T6 | **Upgrading through Verizon** into a new device payment agreement on that line (requires the old agreement be 100% paid off or an eligible early upgrade — same FAQ, "Can I do a device upgrade when I'm on device payments?") | **NO** — the Pixel is bought outright, elsewhere, with cash-equivalent payment to the seller. It is never a Verizon "upgrade," never financed, never attached to his line |

Adjacent traps the plan also avoids, for completeness:

- **Plan changes:** the same FAQ warns a line may need to stay on its plan for the full 36 months to keep promotional discounts, and changing plans can forfeit remaining promotional value. **This plan changes no plan.**
- **Suspension is not a trigger and is not used either:** Verizon states installments continue during a voluntary suspension. Nothing is suspended in this plan.
- **A new line is not created:** adding a line would start new obligations; this plan adds none.

#### (c) SIM / eSIM facts for this plan — stated plainly

- **His S24 line stays on the S24.** Its SIM/eSIM profile is not removed, not transferred, not duplicated, and not re-provisioned.
- **No SIM move, no line change, no plan change, no account change of any kind is part of the new-device setup.** The Pixel is set up SIM-less, on Wi-Fi.
- The only Verizon-visible events in the entire project: **none.** Purchase, unlock, root, and Omnidevient setup on the Pixel (§5 sequence) all happen outside Verizon's systems entirely.

### 6.3 Backup coordination note (safety net — owned by a separate commission)

A separate phone-cleanup / Google Drive commission from the same chat is already producing a backup of the S24 to Google Drive. **This plan references that backup as its safety net and starts no uploads of its own.** (Note: a full-system-to-Drive backup goal also exists on file — `~/workspace/goals/full-system-backup-zip-to-drive/GOAL.md` — the S24-specific status is the cleanup/Drive commission's record to give, not this plan's to assert.)

**Gate — new-device setup does not begin until "backup complete" means ALL of the following:**

1. The cleanup/Drive commission reports the S24 backup **finished uploading** (not merely started or queued).
2. The Drive copy is **verified**: the backup is present in Drive, its file set / size matches what the commission recorded as sent, and a spot-check of files from the Drive copy opens correctly.
3. That verified status is **recorded in writing** — in the cleanup/Drive commission's own record **and** noted against this §6.3 gate in this plan (date + who verified) — before anyone treats the safety net as real.

**Status at the time of writing (2026-12-02): backup in production by the separate commission; verified-complete status NOT yet recorded here. The §5 setup sequence stays gated until it is.**

Why the gate exists even though the Pixel starts empty and the S24 is never modified: Zachary's condition names backup-and-setup in one breath ("I'll let you do everything to backup and setup new device") — the backup being *proven* done is part of the authorization's shape, so it is honored as a hard precondition, not a formality.

### 6.4 DECISION BOX — for Zachary's tap

> **THE PICK:** Factory-unlocked **Google Pixel 8 Pro, 12 GB RAM** (model **G1MNW**; 256 GB preferred, 128 GB acceptable) — the §1 top pick, unchanged.
>
> **YOUR TWO CONDITIONS — VERIFIED 2026-12-02:**
> - ✅ **Verizon keeps working:** the Pixel is bought elsewhere and runs SIM-less on Wi-Fi/tailnet. Your line, number, plan, and S24 are untouched; Verizon is never contacted and has no mechanism to change your service (§6.1).
> - ✅ **No forced payoff:** your S24 installments continue on their normal schedule. Verizon's own payoff triggers are disconnecting the line, an unreturned Verizon early upgrade, or you choosing to pay off — none of which this plan does (§6.2).
>
> **WHERE TO BUY (class of seller):** Swappa, BackMarket, or eBay refurbished — sellers with a return window. **Listing wording to look for:** "Factory Unlocked," "Google Store Unlocked," carrier field = **Unlocked** (never "Verizon"). Run the §6.1(c) screening checklist before paying, and the on-arrival OEM-unlocking toggle test before the return window closes.
>
> **PRICE (search findings, NOT live-verified):** ~**$275–$350** for the phone; **≈$275–$405 total** with cable/case/shipping variance (§5 table). Confirm the exact listing price at purchase time.
>
> **WHAT HAPPENS AFTER YOUR TAP, in order:**
> 1. The §6.3 backup gate is confirmed recorded as verified-complete.
> 2. You purchase the Pixel (money is always your tap).
> 3. On arrival: the 5-minute OEM-unlocking toggle test (§2.1 Step 1). Grey toggle → return, stop, lose nothing but return shipping.
> 4. The §5 execution sequence: staging → guided unlock + Magisk root session (2–3 hours) → hardening → on-device Omnidevient probe proof → staged migration of Jarvis duties, S24 untouched throughout.
>
> **STOP CONDITIONS:** This lane was authorized to proceed to this decision box *only if* both Verizon verdicts verified clean. **They did** — service continuity (§6.1) and no-payoff (§6.2) both pass on official Verizon sources, so no stop condition is tripped. Had either verdict come back negative or unverifiable on official sources, this section would have said so at its top and the lane would have stopped before any purchase was proposed. The remaining per-unit checks (IMEI checker for a hypothetical future line move; OEM toggle on the actual unit) are purchase-time gates built into the sequence above, not open risks to your Verizon service or your S24 agreement.

---

*§6 added 2026-12-02 by research only. No purchase was made, no Verizon account was accessed or changed, and no device was modified in the making of this section.*

**§6 sources (collected)**
- Verizon, Device payment agreement FAQs (agreement structure; payoff/balance-billing triggers; disconnect = balance due; promo credits stop on payoff; upgrade rules): https://www.verizon.com/support/device-payment-faqs/
- Verizon, How to disconnect a mobile line / close account FAQs (final bill includes outstanding device balance; pay off balances before disconnecting): https://www.verizon.com/support/disconnect-cancel-mobile/
- Verizon, Device Unlocking FAQs (locking policy applies to Verizon-sold devices; "doesn't apply when you bring your own device"; pre-1/27/2026 60-day automatic unlock): http://verizon.com/support/device-locking-faqs/
- Verizon, Bring Your Own Device (BYOD eligibility = unlocked + compatible hardware/software; compatibility confirmed by device ID/IMEI check; BYOD is an opt-in flow): https://www.verizon.com/business/products/mobile/plans/bring-your-own-device/
- Verizon, Move your line to an eSIM device FAQs (no charge to move a line via My Verizon app — recorded for the hypothetical only): https://www.verizon.com/support/my-verizon-app-esim-faqs/
- Verizon, How to activate your device (Activate or switch device on an existing line — device change ≠ upgrade): https://www.verizon.com/support/how-to-activate-device-video/
- Verizon, 3G CDMA Network Retirement (CDMA retired Dec 31, 2022; network is LTE/5G VoLTE): https://www.verizon.com/business/support/services-and-apps/cdma-network-retire/
- GSMArena, Pixel 8 Pro full specifications (G1MNW LTE 13/2/4/5/66; 5G n77/n260/n261/n2/n5/n66): https://m.gsmarena.com/google_pixel_8_pro-ampp-12545.php
- Phone Scoop, Pixel 8 Pro specs (LTE band 13 labelled Verizon; n77 C-band detail): https://www.phonescoop.com/phones/phone.php?p=6983
- Swappa, GrapheneOS / which Pixel to buy (Verizon-variant Pixels: OEM unlocking greyed out permanently; SIM unlock ≠ bootloader unlock; buy Google Store/unlocked retail, filter Swappa to Unlocked): https://swappa.com/blog/grapheneos-guide-which-pixel-to-buy/
- AOSP, Flash with Fastboot (OEM unlocking; carrier-locked devices can't be bootloader-unlocked): https://source.android.com/docs/setup/build/running?hl=en&%3Bauthuser=2&authuser=2
