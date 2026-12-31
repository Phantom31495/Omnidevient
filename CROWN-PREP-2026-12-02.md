# CROWN PREP — Ziggster Assist transfer-capable update (v3.10.1)

**Date:** 2026-12-02 · **Lane:** Ziggster Assist side only. **The transfer was NOT attempted.**
Design source: `CROWN-TRANSFER-STUDY-2026-12-02.md` (same folder).

## Verdict

Ziggster Assist **v3.10.1 (versionCode 3101)** is built, gated, installed over
v3.9.2, and the crown is verified intact after the update: `dumpsys
device_policy` names `com.zachery.ziggyassist/.admin.ZiggyAdminReceiver` as
Device Owner, `isOrganizationOwnedDevice=true`, before AND after (captures
below). The guarded transfer action is in the installed build. Its preflight
reads the installed Omni live and, with Omni still at v2.5.1, the correct
verdict is **NOT READY** (installed Omni lacks `<support-transfer-ownership/>`)
— that element lands in the parallel Omni v2.6.0 build. The in-app preflight
readout itself is **HELD, not yet exercised**: at ~06:31 CST Zachary ordered
no new app launches from this lane (he was watching the phone), so the
status-screen / Owner Controls smoke was paused before it started. No app or
screen was opened by this lane at any point in this run (device work was
dumpsys / pm / file transfer via rish only).

## Patch summary (ZA tree: ~/workspace/works/projects/ziggy-assist/)

1. **NEW `src/admin/CrownTransfer.kt`** — the whole mechanism, no UI.
   - `preflight(context)`: read-only, all live — (1) ZA is Device Owner +
     admin active; (2) target `com.zachery.omnidevient` installed (+version);
     (3) target receiver resolves via the DEVICE_ADMIN_ENABLED intent;
     (4) `DeviceAdminInfo(context, resolveInfo).supportsTransferOwnership()`
     read from the **installed** Omni APK; (5) target signing-cert SHA-256
     (live, via GET_SIGNING_CERTIFICATES) equals the build-time pin;
     (6) pin non-blank / non-placeholder.
   - `transfer(context)`: re-runs preflight and refuses (persisting the
     refusal) unless READY; otherwise calls
     `dpm.transferOwnership(ownAdmin, TARGET_ADMIN, bundle)` with a
     PersistableBundle {from, reason, at_epoch_ms}, catches any exception,
     and judges success **only** by readback (own admin inactive, Omni
     device owner = true, ZA device owner = false).
   - Result persistence mirrors DeviceOwnerPolicy's report pattern:
     `files/device_owner/crown-transfer-result.txt` (timestamp, preflight
     lines, exception if any, readback lines); `readLastResult()` for the UI.
   - Cert pin: `5acf085176497ffeadcfeefc5050340ad3bf0b3c3dbddb7b7817b478f894f710`
     — verified firsthand from the **installed** Omni v2.5.1 APK pulled from
     the phone (APK Sig Block v2 signer cert parsed on-device; parser itself
     validated against apksigner on a known APK) and matching the
     `omnidevient.keystore` cert (CN=Zachery Lowman, OU=Omnidevient).
2. **EDIT `src/admin/OwnerControlsActivity.kt`** — Device & Privileges gains
   a final "Device Owner crown" section: live preflight `StateText`
   (`PanelData.crownText`, filled in `refreshState()`), last-result block,
   and the button "Transfer Device Owner to Omnidevient…". Guard sequence
   (three deliberate acts, tap-only): button → Dialog 1 (consequences,
   target component, short cert pin, live preflight lines, reversibility
   warning; Cancel/Continue) → Dialog 2 (arm switch "I understand —
   Ziggster Assist gives up Device Owner", default OFF; final button
   "Transfer the crown now" disabled until armed). Dismissal at any point
   notes "nothing happened". `CrownTransfer.transfer()` has exactly **one**
   call site in the codebase (grep-verified). Status & About gains a
   "Crown transfer" section showing the same preflight + last result.
3. **EDIT `res/xml/device_admin_policies.xml`** — added
   `<support-transfer-ownership />` (sibling of `<uses-policies>`), so ZA is
   a legal transfer **target** for the return trip. Verified present in the
   built APK via `aapt2 dump xmltree` (element at line 25).
   ⚠ **Open observation:** the AFTER `dumpsys device_policy` still shows
   ZA's *stored ActiveAdmin* info as `mSupportsTransferOwnership: false`.
   The element is provably in the installed APK; the stored admin info
   appears to date from the admin's original 2026-11-08 activation and was
   not refreshed by the update. The operative check at transfer time is a
   fresh `DeviceAdminInfo` parse (which is what CrownTransfer.preflight and
   DPMS's transfer validation do) — but this must be **confirmed at the
   transfer gate** by reading ZA's preflight line for the return-trip flag
   and, symmetrically, Omni's flag after v2.6.0 lands. Do not re-activate
   the admin to "fix" this without a separate decision — that risks the crown.
4. **EDIT `build.sh`** — VERSION_CODE 3100→**3101**, VERSION_NAME
   "3.10.0"→**"3.10.1"** (3100 never reused).
5. **Incidental build fix `src/legacy/ReplyEngine.kt`** — two
   `arrayOf(...)` calls given explicit type arguments (`arrayOf<Any>` /
   `arrayOf<Any?>`). Under the now-live kotlinc 2.4.20 these were hard
   errors (reified intersection inference) that blocked **any** build of
   the tree; the fix is semantics-identical (SQLite bind args). This was
   the only non-crown change needed; the 3.10.0-line tree otherwise built
   as-is (kotlinc warnings 38, no other errors).

## Build identity

| | |
|---|---|
| APK | `~/workspace/works/projects/ziggy-assist/build/ziggster-assist-v3.10.1.apk` |
| versionCode / versionName | 3101 / "3.10.1" |
| Size | 30,204,277 bytes |
| SHA-256 | `a4f33af692c2b74571e1e3458eb5d9ffd05455a5162f4260f07a854315d4b50d` |
| Signer | ziggy-assist.keystore, cert SHA-256 `f46f155dcb3270906b6085c5fd6547633a02c6925e24d3b7081d741e236edc55` (same as v3.9.2 — normal same-signature upgrade) |
| Build route | Tree's own `build.sh` on the VM — the route the ZA records show for 3.9.2/3.10.0 (build logs on disk in the tree; Omni's phone-build law applies to the Omni tree, whose records show phone builds). Build log: `build/build-3101.log` |
| Gates | build.sh dex-definition gate PASS (20 manifest components, 16,969 classes defined, reference sweep clean) · apk-preflight PASS · **apk-build-gate: GATE PASS** (dex/dexdef/preflight/align/sign all PASS; one pre-existing WARN: MediaPipe .so below 16 KB page alignment — unchanged from v3.9.2, Play-policy note only) |

## Install + crown verification

- Transfer: APK pushed via Termux SSH to `/sdcard/Download/`, on-phone
  sha256 matched the VM build exactly.
- Install: rish (uid 2000) stream install, `pm install -r -S 30204277`
  from `/data/local/tmp/za3101.apk` → **`Success`**, first attempt.
- Captures (full text):
  - BEFORE: `~/workspace/works/projects/ziggy-assist/build/crown-prep-2026-12-02/dumpsys-device_policy-BEFORE.txt`
  - AFTER: `~/workspace/works/projects/ziggy-assist/build/crown-prep-2026-12-02/dumpsys-device_policy-AFTER.txt`
  - Both name Device Owner `ComponentInfo{com.zachery.ziggyassist/com.zachery.ziggyassist.admin.ZiggyAdminReceiver}`,
    `isOrganizationOwnedDevice=true`. AFTER also confirms installed
    versionCode=3101 / versionName=3.10.1.
- Post-install process: ZA alive (pid 18469 at check time); the only new
  exit-info entry is reason 16 PACKAGE UPDATED (the expected update kill),
  no crash entries.

## Preflight verdict (as of this record)

- Omni installed: **v2.5.1 (251)** — v2.6.0 not yet installed at last check.
- Omni admin `mSupportsTransferOwnership` (dumpsys, stored info): **false**.
- Omni cert vs pin: **match** (pin derived from the installed APK itself).
- ZA holds crown + admin active: **true / true**.
- **Overall: NOT READY** — correct and expected until Omni v2.6.0 (with
  `<support-transfer-ownership/>` + `onTransferOwnershipComplete`) is
  installed and the full Omni probe suite is green. The in-app preflight
  readout that displays this verdict is built and installed but its
  on-screen exercise is HELD by Zachary's 06:31 no-launch order.

## Exact remaining sequence for the transfer attempt

1. Omni lane: v2.6.0 installed (admin XML carries
   `<support-transfer-ownership/>`); full Omni probe suite green.
2. Fresh `dumpsys device_policy` capture: owner = ZA; check Omni admin
   section and — per the open observation above — confirm how
   `mSupportsTransferOwnership` reads for Omni (fresh-parse vs stored).
3. On Zachary's word, with him present: open ZA → Owner Controls →
   Device & Privileges → "Device Owner crown": preflight must show all
   lines ✓ incl. "Target supports ownership transfer … true" and cert
   match true. (This step also completes the HELD smoke: status screen +
   Owner Controls open, transfer action visible, preflight truthful.)
4. Walk the guard: button → Dialog 1 Continue → Dialog 2 arm switch →
   "Transfer the crown now". **This lane does not fire it — the attempt
   is decided above this lane, after step 1 is green.**
5. Proof, in order: ZA result block (TRANSFERRED + 3 readback lines) →
   `dumpsys device_policy` naming Omni as Device Owner → Omni CROWN probe
   `isDeviceOwner=true` + `applyOwnerBasics` → Omni
   `onTransferOwnershipComplete` event + `getTransferOwnershipBundle()` →
   policy comparison vs pre-transfer capture → update ZA STATUS.json and
   this file's successor record from that evidence.
