# CROWN TRANSFER STUDY — Ziggster Assist → Omnidevient Device Owner handover

**Date:** 2026-12-02 · **Type:** STUDY ONLY — no source was edited, nothing was built, the phone was not touched.
**Commission:** Design the minimal Ziggster Assist change that lets it pass the Device Owner crown to Omnidevient via `DevicePolicyManager.transferOwnership`, after the 2026-11-30 attempt was refused with `SecurityException: Attempt to remove non-test admin`.
**Parties:**
- Losing owner: Ziggster Assist — `com.zachery.ziggyassist`, admin `com.zachery.ziggyassist/.admin.ZiggyAdminReceiver`, v3.9.2 installed and holding Device Owner (per the commissioning brief, verified today via `dumpsys device_policy`).
- Gaining owner: Omnidevient — `com.zachery.omnidevient`, admin `com.zachery.omnidevient/.admin.OmniAdminReceiver`, v2.5.1 installed on the same S24 (Android 17).

**Headline verdict:** The route is sound and the patch is small. Exactly **one platform-blocking defect** exists today, and it is on the *Omni* side: Omni's device-admin XML does **not** declare `<support-transfer-ownership/>`, and the platform hard-refuses a transfer to a target that doesn't (`IllegalArgumentException: Provided target does not support ownership transfer`). Fix that one element (plus a receive callback), add one guarded transfer action to ZA, and the crown can move — and, if ZA's own XML gets the same element, it can move **back** the same way.

---

## 1. Verified Ziggster Assist source identity

Read firsthand on 2026-12-02 from `~/workspace/works/projects/ziggy-assist/`:

| Check | Result |
|---|---|
| Package name | `com.zachery.ziggyassist` — `AndroidManifest.xml` root `package=` attribute ✓ |
| SDK levels | `minSdkVersion="29"`, `targetSdkVersion="34"` in the manifest `<uses-sdk>` ✓ |
| Admin receiver | `.admin.ZiggyAdminReceiver` declared as a `<receiver>` with `android:permission="android.permission.BIND_DEVICE_ADMIN"`, `exported="true"`, meta-data `android.app.device_admin` → `@xml/device_admin_policies`, intent actions `DEVICE_ADMIN_ENABLED` + `PROFILE_PROVISIONING_COMPLETE` ✓ — full component name matches the brief's `com.zachery.ziggyassist/com.zachery.ziggyassist.admin.ZiggyAdminReceiver` |
| Receiver source | `src/admin/ZiggyAdminReceiver.kt` — extends `DeviceAdminReceiver`; `onEnabled` / `onProfileProvisioningComplete` run `DeviceOwnerPolicy.applyIfOwner` async via `goAsync`; `onDisableRequested` returns a warning string. **No transfer-related override or call anywhere in it.** |
| Device-admin policies XML | `res/xml/device_admin_policies.xml` declares: `limit-password, watch-login, reset-password, force-lock, wipe-data, expire-password, encrypted-storage, disable-camera, disable-keyguard-light`. **No `<support-transfer-ownership/>` element** (matters for the return trip — §5). |
| Transfer code present? | **None.** `grep -rn "transferOwnership\|TransferOwnership" src/` → zero hits. Confirms the 2026-11-30 finding (DREAM-STATE-LOG entry 003/011): the current owner app has no fitted transfer path. |
| Build script | `build.sh` — house manual pipeline (aapt2 → javac R → kotlinc → d8 → zip → STORED-entry alignment rewrite → apksigner → `~/bin/apk-preflight`), build-tools 35.0.0, `android-35/android.jar`, signed with `ziggy-assist.keystore`. Contains the dex-definition gate (every manifest component must be DEFINED in the dex) — any new class added under `src/` is compiled and gated automatically. |
| Installed-version record | `STATUS.json`: v3.9.2 (versionCode 392) built + installed 2026-11-18, Device Owner intact; `build/ziggster-assist-v3.9.2.apk` present on disk. |
| Owner UI home | `src/admin/OwnerControlsActivity.kt` (Compose/Material3, v3.9.0 UI) — data-driven category menu (`CATEGORIES`): Assistant / Connections / **Device & Privileges** / System / Voice & Commands / Automation / Developer (console + GODMODE) / Status & About. Has the patterns the patch reuses: `bg {}` background executor, `note()` status line, `refreshState()` live read-back into a `PanelData` snapshot, `AlertDialog` already imported and used. Manifest: `.admin.OwnerControlsActivity`, `exported="false"`, opened from the status screen only. |

### ⚠ Version discrepancy the build run must reconcile first

`build.sh` in the current tree declares **VERSION_CODE=3100 / VERSION_NAME="3.10.0"**, and `build/ziggster-assist-v3.10.0.apk` exists (built 2026-11-20) — but `STATUS.json` records **v3.9.2 as the last installed/verified** build, and the brief confirms the phone runs v3.9.2 today. So the source tree is **one uninstalled version ahead** of the phone. Consequences for the later build run:

- The patch lands on the 3.10.0-line tree and must bump to **3101 / "3.10.1"** (never reuse 3100 — the 3.10.0 APK already exists with unknown on-phone status).
- Installing 3.10.1 over the phone's 3.9.2 is a normal same-signature upgrade (same `ziggy-assist.keystore`); Device Owner survives an owner app's own update.
- Before building, the later run should diff what 3.10.0 changed vs 3.9.2 (build logs `build/build-*.log` are on disk) so the crown build isn't silently carrying an unreviewed delta onto the owner app.

---

## 2. The `transferOwnership` API — requirements, with citations

### 2.0 Source situation (stated plainly, per commission)

On-disk sources were checked first and are **insufficient for semantics**:

- The documentation library (`~/workspace/goals/tool-and-app-documentation-library/`) has **no** DevicePolicyManager/transferOwnership coverage (grep hits were unrelated files). `~/workspace/quest-docs/` has none either.
- The Android SDK on disk (`~/android/platforms/android-34/35/36/android.jar`) contains only stub jars — no Javadoc, no sources. They *do* verify the API surface mechanically (via `javap`, 2026-12-02):
  - `DevicePolicyManager.transferOwnership(ComponentName, ComponentName, android.os.PersistableBundle)` — present in android-34, android-35 **and android-36** jars.
  - `DevicePolicyManager.getTransferOwnershipBundle()` — present in all three.
  - `DeviceAdminReceiver.onTransferOwnershipComplete(Context, PersistableBundle)` and the constant `EXTRA_TRANSFER_OWNERSHIP_ADMIN_EXTRAS_BUNDLE` — present.
  - `DeviceAdminInfo.supportsTransferOwnership()` — present.
  - `android.app.admin.DeviceAdminService` — present; `onBind` is `final`.
  - **There is no `TransferOwnershipBundle` class** in any of the three jars. The bundle in this API is a plain `android.os.PersistableBundle`. (The name in the commission maps to `getTransferOwnershipBundle()` / the bundle parameter, not a class.)

Everything semantic below therefore comes from the official developer.android.com reference and guide, fetched 2026-12-02, plus AOSP `DevicePolicyManagerService` (DPMS) source excerpts returned by search. URLs are given verbatim in §8.

### 2.1 API level

- `transferOwnership` and `getTransferOwnershipBundle` were **added in API level 28 (Android 9)** — developer.android.com API-diff for API 28 lists both as added methods on `DevicePolicyManager`, and the Android 9 enterprise guide ("Migrate DPCs") is the feature's launch documentation.
- Both apps are `minSdk 29 / targetSdk 34`; the device runs Android 17. The method is present in the android-36 stub jar, i.e. **not removed or deprecated through the Android 16/API 36 surface**, and nothing in the official reference marks it deprecated. No targetSdk 34/35 behaviour change affecting this call was found in the official docs. (Android 17 itself is beyond the on-disk SDKs — the API's presence on the *device* is proven differently: it will be proven by the transfer attempt's own readback, and a missing/changed API would surface as a caught exception in ZA's readback, not as a silent state change. See risk R6.)

### 2.2 The call

```kotlin
dpm.transferOwnership(admin: ComponentName, target: ComponentName, bundle: PersistableBundle?)
```

- **Caller authority:** the `admin` component must be the *current* Device Owner (for a device transfer) or Profile Owner (for a profile transfer). Called by anyone else → `SecurityException`. No manifest permission exists for this — being the owner *is* the permission.
- **No user confirmation UI.** The official guide's step list is entirely programmatic: source checks target → source calls `transferOwnership()` → system makes target the active admin and owner → target receives `onTransferOwnershipComplete()`. There is no system dialog, no consent screen, nothing for the user to tap. **Any deliberateness must be built into ZA's own UI** — which is exactly what §3 specifies. (Contrast: *adding* a device admin via `ACTION_ADD_DEVICE_ADMIN` does show a system consent screen; a transfer does not, because the current owner is already the trusted authority.)
- **No "persistent intent" requirement exists in this API.** Nothing in the reference, the guide, or the DPMS code paths surfaced mentions `PersistentIntent`/persistent activities as a transfer prerequisite. That requirement does not apply here and the patch must not invent one.

### 2.3 What the LOSING admin (ZA) must do

From the official guide ("What's in Android 9 for enterprise — Migrate DPCs"), the source DPC's steps:

1. **Check the target supports migration:** build a `DeviceAdminInfo` for the target receiver and call `supportsTransferOwnership()`. This is not advisory — DPMS enforces it server-side: `Preconditions.checkArgument(incomingDeviceInfo.supportsTransferOwnership(), "Provided target does not support ownership transfer.")` → the call throws `IllegalArgumentException` if the target's admin XML lacks the element.
2. **Verify the target's app signature:** "it's the source DPC's responsibility to verify the target DPC by comparing app signatures" via `PackageManager`. Platform does **not** do this for you. (ZA and Omni are signed with *different* keystores — `ziggy-assist.keystore` vs `omnidevient.keystore` — so the check must pin Omni's expected certificate, not "same signer as me". See §3.2.)
3. **Call `transferOwnership(ownAdmin, targetAdmin, bundle)`.** The bundle is optional custom data (key-value `PersistableBundle`) passed through unchanged to the new owner.
4. **Confirm success afterwards:** "call `isAdminActive()` to check that the source DPC is no longer the active admin."

Argument validation (from the API contract / Robolectric's faithful shadow of it, consistent with DPMS): target must not equal admin, must not be in the same package, and must resolve to an installed `DeviceAdminReceiver` component — violations throw `IllegalArgumentException`/`NameNotFound`-class failures *before* any state changes.

### 2.4 What the GAINING admin (Omni) must declare to RECEIVE

1. **A `DeviceAdminReceiver` component**, declared with `BIND_DEVICE_ADMIN` and the `android.app.device_admin` meta-data — Omni has this (§4).
2. **`<support-transfer-ownership/>` in its device-admin XML** — "A target DPC indicates it can receive ownership by including an element named `<support-transfer-ownership>`" in the `<device-admin>` resource (sibling of `<uses-policies>`). This is the one hard gate. **Omni does not have it today** (§4).
3. **Receive the completion callback (optional but the designed path):** override `DeviceAdminReceiver.onTransferOwnershipComplete(context, bundle)` — "Called on the newly assigned owner … when the ownership transfer has completed successfully." The bundle is also retrievable later via `dpm.getTransferOwnershipBundle()` "as long as the new administrator is the active device or profile owner"; it "is persisted until the profile owner or device owner is removed."
4. **`DeviceAdminService` — OPTIONAL, not required.** The official `DeviceAdminService` reference: "Base class for a service that device owner/profile owners **can optionally have**. The system searches for it with an intent filter with the `DevicePolicyManager.ACTION_DEVICE_ADMIN_SERVICE` action, and tries to keep a bound connection…" DPMS does *start* the new owner's DeviceAdminService after a transfer if one exists (visible in DPMS `transferDeviceOwnershipLocked` → `startServiceForOwner`), but absence is not a failure mode — neither app declares one today, and **the patch must not add one as a "requirement"**. (It remains a legitimate *future* nicety for Omni so its process is kept bound post-crown; out of scope for the minimal patch.)

### 2.5 What happens during and after the transfer

- **Atomicity / failure revert:** DPMS performs the transfer under a journal: it saves a transfer-metadata file + the bundle, performs the swap, then deletes the metadata and broadcasts owner-changed. "If something goes wrong with the transfer, the system reverts ownership to the source DPC." On a later boot/user-start, `revertTransferOwnershipIfNecessaryLocked()` detects leftover metadata and **reverts the transfer** — a mid-transfer reboot lands back on ZA, not in an ownerless state.
- **The swap itself:** the target becomes the active admin and the Device Owner; the source admin is deactivated (its `ActiveAdmin` record is transferred to the target component). Apps on a managed device receive `ACTION_DEVICE_OWNER_CHANGED`.
- **Policies:** "Android maintains the source DPC's system and user policies through an ownership transfer — DPCs don't need to migrate these." So restrictions/settings applied at system/user scope persist across the handover and are thereafter administered by Omni. Two honest caveats:
  - ZA's *own re-assertion machinery* stops: `DeviceOwnerPolicy.applyIfOwner` no-ops once ZA isn't owner (by its design), so any posture ZA was *continuously re-asserting* (rather than setting once in DPMS) will drift unless Omni asserts its own equivalent. Omni's `Crown.applyOwnerBasics()` (§4) is currently only a benign proof cycle — **the post-transfer policy posture is Omni's existing suite's problem, not the transfer's**, and the gate checklist (§6) includes reading back the load-bearing policies (always-on VPN state, accessibility roster, stay-awake) after the move.
  - Per-admin artefacts that belong to ZA-the-admin (e.g. grants ZA made to *itself* via `setPermissionGrantState`, its always-on-VPN choice record in its own override store) do not "become Omni's settings" — the DPMS-level state persists, but only Omni can change it afterwards, using its own UI/logic.
- **ZA after the transfer:** still installed, still a normal app; no longer an active admin, no longer owner. Its `onDisabled`-side logging will record the loss. Nothing uninstalls it; deprecation/retirement remains a separate, later decision (and `Crown.setPackageHidden` exists on Omni's side for that day).

### 2.6 Why the 2026-11-30 refusal does NOT apply to this route

The 2026-11-30 attempt (DREAM-STATE-LOG entry 011, verified record) was: `set-active-admin` for Omni (succeeded — Omni's admin is already active on the device, deliberately left in place), then shell `cmd device_policy remove-active-admin` on ZA → **`SecurityException: Attempt to remove non-test admin`**. That refusal guards the *removal* paths (`removeActiveAdmin` and the shell equivalent): a non-test admin that holds ownership cannot simply be *removed*, because removal would orphan the device.

`transferOwnership` is a different code path with a different invariant: ownership is never dropped, it is *handed* to a validated successor in one journalled transaction. The non-test-admin removal check is not on this path. This is the platform's own sanctioned DPC-migration mechanism (its documented use case is literally "migrate devices from your legacy DPC … to your EMM"). The earlier refusal is therefore evidence *for* this design, not against it: removal is blocked, transfer is the door the platform leaves open.

---

## 3. The minimal ZA patch (spec for the later build run)

Design rules honoured: one deliberate action; cannot be tapped accidentally; every step reads back from the platform; all DPM work off the main thread (house rule — `OwnerControlsActivity` already does all binder work via `bg {}`); no new permissions; no manifest change; new code passes ZA's existing build gates (kotlinc fail-loud + dex-definition gate) unchanged.

### 3.1 File-by-file

**1. NEW — `src/admin/CrownTransfer.kt`** (the whole mechanism, one file, no UI)

```kotlin
package com.zachery.ziggyassist.admin
// CrownTransfer — the one crown act: hand Device Owner to Omnidevient
// via DevicePolicyManager.transferOwnership (API 28+). Called only
// from OwnerControls' guarded crown step. Never called from any
// receiver, service, boot path, or automation rule.
object CrownTransfer {
    const val TARGET_PACKAGE = "com.zachery.omnidevient"
    val TARGET_ADMIN = ComponentName(TARGET_PACKAGE,
        "com.zachery.omnidevient.admin.OmniAdminReceiver")
    // Omni signing-cert SHA-256, pinned at build time from the
    // installed Omni APK (see §3.2). Placeholder until the build run
    // fills it from firsthand evidence — the transfer refuses to run
    // while this is blank.
    const val EXPECTED_TARGET_CERT_SHA256 = ""   // ← build run fills

    data class Preflight(val ready: Boolean, val lines: List<String>)
    data class Result(val transferred: Boolean, val lines: List<String>)

    fun preflight(context: Context): Preflight  // read-only checks, §3.2
    fun transfer(context: Context): Result      // the call + readback, §3.3
}
```

Plus result persistence mirroring the existing policy-report pattern (`DeviceOwnerPolicy.readLastReport`): write the last transfer result (timestamp, preflight lines, exception if any, readback lines) to the same device-protected store the policy report uses, so Status & About can show it and the record survives the crown changing hands mid-UI.

**2. EDIT — `src/admin/OwnerControlsActivity.kt`** (the owner step, in the **Device & Privileges** category)

- Add a final section to `DevicePrivilegesContent()`:

  ```
  Section("Device Owner crown")
  StateText(panel.crownText, mono = true)        // live readback, §3.3
  ActionButton("Transfer Device Owner to Omnidevient…") { crownConfirmStep1() }
  ```

- `PanelData` gains `crownText: String = ""`; `refreshState()` fills it from `CrownTransfer.preflight()` (already runs on a background thread).
- The button opens the two-dialog guard (§3.4). The final confirm calls `bg { CrownTransfer.transfer(...) }` and `note()`s the one-line outcome, then `refreshState()` re-reads the world.

**3. EDIT — `res/xml/device_admin_policies.xml`** (ZA's own admin XML)

Add one element, sibling of `<uses-policies>`:

```xml
<support-transfer-ownership />
```

This changes nothing about ZA as the *source*. It makes ZA a **legal target** — the precondition for the crown ever coming **back** (§5). One line, zero behaviour change while ZA is owner.

**4. EDIT — `build.sh`**: `VERSION_CODE=3101`, `VERSION_NAME="3.10.1"` (see §1 discrepancy note).

**Not changed:** `AndroidManifest.xml` (receiver already declared correctly; the transfer needs no new component, permission, or intent filter), `ZiggyAdminReceiver.kt` (no callback is required on the *source* side; its existing `onDisabled` logging already records the loss), the policy suite, the dex gate (the new class is under `src/`, compiled and swept automatically).

### 3.2 Preflight (all read-only; any failure = the button explains, nothing runs)

`CrownTransfer.preflight()` returns human lines, all read live:

1. `dpm.isDeviceOwnerApp(packageName)` is true and `dpm.getDeviceOwnerComponentOnCallingUser()` (or `isAdminActive(ownAdmin)`) names `ZiggyAdminReceiver` — *we actually hold the crown we're about to give.*
2. Target package installed (`packageManager.getPackageInfo(TARGET_PACKAGE, 0)` doesn't throw).
3. Target receiver resolves and **`DeviceAdminInfo(context, targetReceiverInfo).supportsTransferOwnership()` is true** — the platform's own gate, checked before the platform can throw it. (This is also the line that will read **false** until the Omni-side fix in §4 is installed — by design: ZA's UI will say exactly that.)
4. Target signature: SHA-256 of Omni's signing certificate (API 28+ `GET_SIGNING_CERTIFICATES` / `signingInfo.apkContentsSigners`) equals `EXPECTED_TARGET_CERT_SHA256`. The build run fills the constant from the installed Omni v2.5.1 APK's certificate (read via `apksigner verify --print-certs` on the phone-side APK or PackageManager on device) — never from memory.
5. `EXPECTED_TARGET_CERT_SHA256` is non-blank (build-time completeness check; a blank pin refuses the transfer, so an unfilled build can never fire it).

### 3.3 The transfer + readback

```kotlin
val bundle = PersistableBundle().apply {
    putString("from", "com.zachery.ziggyassist")
    putString("reason", "crown handover to Omnidevient, on Zachary's word 2026-12-02")
    putLong("at_epoch_ms", System.currentTimeMillis())
}
dpm.transferOwnership(ownAdmin, TARGET_ADMIN, bundle)
```

Then the readback ZA shows (this is the success/failure surface — the call returning without exception is **not** treated as proof):

- `dpm.isAdminActive(ownAdmin)` → expected **false** (the guide's own confirmation test).
- `dpm.isDeviceOwnerApp(TARGET_PACKAGE)` → expected **true**.
- `dpm.isDeviceOwnerApp(packageName)` → expected **false**.
- Rendered as one block, e.g. on success:

  ```
  CROWN TRANSFERRED ✓ 2026-… 
  Device Owner now: com.zachery.omnidevient (OmniAdminReceiver)
  Ziggster Assist admin active: NO · device owner: NO
  Policies persist per platform; Omni asserts its own from here.
  ```

- On any exception (`SecurityException`, `IllegalArgumentException`, other): catch, show `TRANSFER REFUSED — <exception class>: <message>` **plus the same three readback lines re-read**, so the UI always states who holds the crown *now*, never who it hoped would. A refused transfer leaves ZA owner (the call validates before it mutates; the journal covers the mutation window) — the readback proves that too.

### 3.4 The accidental-tap guard

No single tap can fire this. Sequence, all inside Owner Controls (itself a non-exported activity reached from the status screen):

1. **Button** "Transfer Device Owner to Omnidevient…" (ellipsis = "this opens a process, it doesn't do it").
2. **Dialog 1 — consequences** (Compose `AlertDialog`, already the panel's idiom): plain-language text naming the target component, the pinned cert hash (short form), the preflight lines, and: "Ziggster Assist will stop being Device Owner. Its owner policies stop being re-asserted. This is reversible only by Omnidevient transferring the crown back." Buttons: **Cancel** / **Continue**.
3. **Dialog 2 — deliberate arm:** a switch row "I understand — Ziggster Assist gives up Device Owner" (default OFF; the confirm button is **disabled** until it's on) + final button labelled **"Transfer the crown now"**. Dismissing at any point = nothing happened, and the note line says so.
4. No other entry point: no console command, no voice command, no automation step, no intent. `CrownTransfer.transfer()` is called from exactly one place in the codebase (grep-verifiable in review).

(Tap-only by design — no typed confirmation phrase; Zachary's hands rule. Two dialogs + an arm switch is three deliberate acts, each reversible until the last.)

---

## 4. Omni side — readiness verdict

Read firsthand: `src/admin/OmniAdminReceiver.kt`, `src/system/Crown.kt`, `src/authority/Authority.kt`, `AndroidManifest.xml`, `res/xml/omni_device_admin.xml` — **in the VM tree** `~/workspace/works/projects/omnidevient/`. ⚠ **Staleness caveat:** that tree's `build.sh` carries an explicit banner — *"STALE — DO NOT BUILD FROM THIS SCRIPT … This VM tree is frozen at v2.2.0/220. The canonical source is the PHONE tree ~/omnidevient-src (Termux) … shipped v2.5.1/251 on 2026-12-02."* The phone tree is not readable from this VM. **Every Omni-side item below is verified against the VM tree only and must be re-verified line-for-line against the phone tree before the transfer attempt** — most importantly item 1, because what matters is the XML inside the *installed* v2.5.1 APK.

| # | Requirement | State in VM tree | Verdict |
|---|---|---|---|
| 1 | `<support-transfer-ownership/>` in admin XML | `res/xml/omni_device_admin.xml` contains only `<uses-policies>` (force-lock, disable-camera, encrypted-storage, watch-login) | ❌ **MISSING — the one hard blocker.** DPMS will throw `IllegalArgumentException: Provided target does not support ownership transfer.` until an Omni build with this element is **installed** (DeviceAdminInfo is parsed from the installed APK). |
| 2 | Admin receiver declared | Manifest: `.admin.OmniAdminReceiver`, `BIND_DEVICE_ADMIN`, `exported="true"`, meta-data → `@xml/omni_device_admin`, `DEVICE_ADMIN_ENABLED` + `PROFILE_PROVISIONING_COMPLETE` filters ✓. Source mirrors ZA's shape; records enable/disable/provisioning to `EventOutbox`. | ✓ Present |
| 3 | Admin active on device | Achieved 2026-11-30 via shell `set-active-admin` (DREAM-STATE-LOG entry 011) and deliberately left in place. Not strictly required — a successful transfer makes the target the active admin itself — but it de-risks the target-resolution check. | ✓ (re-verify in gate) |
| 4 | `onTransferOwnershipComplete` override | **Absent** — `OmniAdminReceiver` overrides only `onEnabled/onDisabled/onProfileProvisioningComplete`. The base-class default is a no-op, so the transfer succeeds without it; but then nothing on Omni's side records the moment or kicks off owner basics. | ⚠ Add (small, recommended): override → `EventOutbox.record("ADMIN", {event:"transferOwnershipComplete"})` + read `dpm.getTransferOwnershipBundle()`. |
| 5 | Post-crown verification organ | `src/system/Crown.kt`: `isAdminActive()`, `isOwner()`, `status()` (incl. `dumpsys device_policy` owner line via the broker lane), and `applyOwnerBasics()` — a benign owner-only proof (sets screen-capture-disabled to its permissive value and reads back; honestly reports "not the Device Owner" pre-crown). Probe action `com.zachery.omnidevient.probe.CROWN` is wired in the manifest. | ✓ Ready to prove the crown the moment it lands |
| 6 | `DeviceAdminService` | Absent in both apps. | ✓ Not required (§2.4.4) — do not add for this transfer |
| 7 | Transfer-*out* (giving the crown back) | `Crown.kt` contains **no** transfer call — its doc comment states plainly: "The transfer itself is an operator act … this class never attempts it." `Authority.kt` row C3 records `transferOwnership` as "recorded now, run only on his word" but is a waiting-state registry row, not an executor. | ❌ No return path exists in Omni code today — see §5 |

**Omni-side additions needed (complete list):**
1. `res/xml/omni_device_admin.xml`: add `<support-transfer-ownership/>` → rebuild → reinstall Omni. *(Required.)*
2. `src/admin/OmniAdminReceiver.kt`: add the `onTransferOwnershipComplete` override. *(Recommended; same build as #1.)*
3. Nothing else. No manifest change, no new component, no permission.

---

## 5. Rollback reality — can the crown come back?

**Yes, by the identical mechanism, with two preconditions — one of which this patch deliberately creates:**

- Once Omni is Device Owner, *Omni* is the only app that can call `transferOwnership(OmniAdmin, ZiggyAdmin, bundle)` — the caller must be the current owner. ZA cannot take the crown back unilaterally; nobody can.
- The target of the return (ZA) must satisfy the same gate Omni must satisfy now: its admin XML must declare `<support-transfer-ownership/>`. ZA's current XML does **not** — which is why §3.1 item 3 adds it to ZA in the same patch. With that one line in the *installed* ZA build, ZA stays a legal target forever.
- Omni has **no transfer-out code today** (§4 item 7). A return trip needs a small Omni-side addition mirroring §3 (a guarded `Crown.transferBack()` + one deliberate UI step), commissioned separately. Until that exists, the honest statement is: **the forward transfer is one-dialog reversible in principle, but not yet one-tap reversible in code.** Zachary should hear that before the attempt, not after.
- The non-return fallbacks if Omni were to malfunction as owner: ZA's Dhizuku/Shizuku rungs are unaffected by who owns; a *broken* Omni that still runs can be fixed by update (same keystore); the terminal fallback is factory reset + re-provision ZA via its `DEVICE_OWNER_PROVISIONING.md` runbook (backup-first discipline already documented there) — destructive, last resort, his call only.

---

## 6. Gate checklist for the transfer attempt (for the later run)

**Before — builds & installs**
- [ ] Omni phone-tree source re-verified (staleness caveat, §4); `<support-transfer-ownership/>` confirmed in the phone tree's `omni_device_admin.xml`, not just the VM tree.
- [ ] Omni rebuilt + reinstalled with the XML fix (+ receive callback); version bumped per its own line.
- [ ] ZA tree reconciled (3.10.0 delta reviewed, §1); patch applied; version 3101/3.10.1; `EXPECTED_TARGET_CERT_SHA256` filled from the installed Omni APK's cert and the filled value eyeballed against `apksigner verify --print-certs`.
- [ ] ZA built through its own `build.sh` — kotlinc clean, dex-definition gate PASS, `apk-preflight` PASS, apksigner verify PASS. Host checks are necessary, never sufficient (house law): DEVICE_SMOKE per `DEVICE_SMOKE.md` after install.
- [ ] ZA 3.10.1 installed over 3.9.2 (same signature); **readback: `dumpsys device_policy` still names ZA as Device Owner** — the upgrade must not disturb the crown before the ceremony.

**Before — device state (fresh, same session)**
- [ ] `dumpsys device_policy` captured to file: Device Owner = `com.zachery.ziggyassist/.admin.ZiggyAdminReceiver`, `isOrganizationOwnedDevice=true`.
- [ ] Omni CROWN probe run → `isDeviceOwner=false`, `isAdminActive=true` (the 2026-11-30 ready state), dumpsys line recorded.
- [ ] ZA Owner Controls → Device & Privileges → crown section preflight shows all five lines green — in particular `supportsTransferOwnership = true` (proves the *installed* Omni build carries the fix) and cert match = true.
- [ ] Load-bearing policy readbacks captured for post-transfer comparison: always-on VPN package/lockdown, `enabled_accessibility_services`, stay-awake settings, ZA's last policy report.
- [ ] Battery/connectivity sane; no reboot mid-attempt (the journal covers it, but don't volunteer for the revert path).

**The attempt**
- [ ] Zachary present / on the word for this specific act; the two-dialog guard walked by hand.
- [ ] ZA result block shows TRANSFERRED with all three readback lines as expected (§3.3).

**After — proof, in this order**
- [ ] `dumpsys device_policy` captured again: Device Owner = `com.zachery.omnidevient/.admin.OmniAdminReceiver`. **This, not the in-app text, is the crown proof.**
- [ ] Omni CROWN probe → `isDeviceOwner=true`; `applyOwnerBasics` → `applied=true`, `dumpsysNamesUs=true`.
- [ ] Omni `onTransferOwnershipComplete` event present in its outbox; `getTransferOwnershipBundle()` returns the ZA-sent bundle.
- [ ] Policy comparison vs the pre-transfer capture: system/user policies persisted; any drift itemised (expected drift source: ZA's re-assertion suite going inert — Omni's equivalents are the fix, itemised for a follow-up, not improvised during the ceremony).
- [ ] ZA still launches; its crown section now reads "not the Device Owner" honestly; ZA's other rungs (Shizuku etc.) verified alive.
- [ ] Both dumpsys captures + probe outputs filed with the run's report; `STATUS.json` (ZA) and Omni's crown records updated from evidence.

---

## 7. Risks & failure modes, each with its fallback

| # | Risk / failure | Likelihood & evidence | Fallback |
|---|---|---|---|
| R1 | **Target-support refusal**: `IllegalArgumentException: Provided target does not support ownership transfer.` | *Certain* if attempted before the Omni XML fix is installed — Omni's XML lacks the element today (§4.1). | The fix *is* the plan: Omni rebuild first; ZA's preflight line 3 catches it in the UI before the call can be attempted. No state changes on this refusal. |
| R2 | **Signature mismatch**: preflight cert check fails. | Low; would mean the installed Omni isn't the build we think it is (e.g. phone-tree/VM-tree drift). | Stop. Identify the installed Omni's actual cert from the device; do not "fix" by blanking the pin — re-pin only from firsthand evidence with Zachary's word. |
| R3 | **The 2026-11-30 refusal class reappears** ("non-test admin"). | Not applicable to this code path (§2.6) — that check guards removal, not transfer. | If any SecurityException does surface, ZA's readback shows ZA still owner (validated-before-mutated + journal); record the exact message; the crown has not moved and nothing is half-done. |
| R4 | **Mid-transfer reboot / process death.** | Very low (the call is a fast binder transaction). | Platform journal reverts to ZA on next boot (`revertTransferOwnershipIfNecessaryLocked`). Verify with dumpsys; if reverted, re-run the gate from the top. |
| R5 | **Transfer succeeds but Omni misbehaves as owner** (policy gaps — its suite is thinner than ZA's re-assertion machinery). | Real, bounded: DPMS-level policies persist (§2.5); the gap is *re-assertion*, not state loss. | Itemise drift from the §6 comparison; Omni update fixes forward. Crown return (§5) available once Omni's transfer-back step is built; ZA's XML already permits it after this patch. Terminal fallback: factory reset + ZA re-provision runbook — his call only. |
| R6 | **Android 17 / Samsung One UI divergence** from AOSP behaviour (OEM DPMS modifications are not publicly documented; on-disk SDKs stop at API 36). | Unknown, unquantifiable from sources — stated as such rather than smoothed over. | The design is fail-closed: every failure surfaces as a caught exception + honest readback with ZA still owner. No step in the sequence can strand the device ownerless (transfer is atomic; removal is never attempted). |
| R7 | **Stale-source trap**: patching the VM Omni tree (frozen 2.2.0) or assuming ZA tree == installed 3.9.2. | Documented in §1 and §4 — both trees differ from what's installed. | Gate checklist forces phone-tree re-verification (Omni) and 3.10.0-delta review (ZA) *before* any build. |
| R8 | **Accidental / unauthorised firing** of the transfer. | Guarded by design (§3.4): non-exported activity, two dialogs, arm switch, no console/voice/intent entry point, blank cert pin refuses to run. | n/a — prevention is the control; grep for the single call site is part of build review. |
| R9 | **ZA update itself disturbs the crown** (installing 3.10.1 over the running owner). | Low: same-signature owner-app updates are routine; ZA has shipped many as owner. | Gate requires post-install dumpsys naming ZA as owner *before* the ceremony is unlocked; if the upgrade alone broke ownership (it should not), stop — that's a different incident with its own runbook. |
| R10 | **Work-profile/affiliated-profile entanglement** (two-stage transfer rules). | Not applicable: this is a personal device, single user, DO only — no affiliated work profile exists in any record read. Gate's dumpsys capture will show if that assumption is wrong. | If a profile owner appears in the before-capture: stop; the two-stage order (profile first, then device) from the official guide applies and this study's patch sequence must be re-cut. |

---

## 8. Sources

**Read firsthand on disk (2026-12-02):**
- `~/workspace/works/projects/ziggy-assist/` — `AndroidManifest.xml`, `build.sh`, `STATUS.json`, `DEVICE_OWNER_PROVISIONING.md`, `src/admin/{ZiggyAdminReceiver,OwnerControlsActivity,DeviceOwnerPolicyCore}.kt`, `res/xml/device_admin_policies.xml`
- `~/workspace/works/projects/omnidevient/` — `AndroidManifest.xml`, `build.sh` (staleness banner), `build-phone.sh`, `src/admin/OmniAdminReceiver.kt`, `src/system/Crown.kt`, `src/authority/Authority.kt`, `res/xml/omni_device_admin.xml`, `DREAM-STATE-LOG.md` (entries 003, 011 — the researched mechanism and the 2026-11-30 refusal record), `BRAIN-PROOF-2026-12-02.md` (v2.5.1 shipped)
- `~/android/platforms/android-{34,35,36}/android.jar` — `javap` surface verification of `DevicePolicyManager`, `DeviceAdminReceiver`, `DeviceAdminInfo`, `DeviceAdminService`
- Documentation library + `~/workspace/quest-docs/` — searched; **no transferOwnership/DevicePolicyManager coverage** (insufficiency stated in §2.0)

**Official web sources (fetched 2026-12-02):**
- Android 9 enterprise guide, "Migrate DPCs" — the transfer procedure, `<support-transfer-ownership/>`, signature-verification duty, policy persistence, revert-on-failure, `isAdminActive` confirmation: https://developer.android.com/work/versions/android-9.0?hl=en
- `DevicePolicyManager` API reference (transferOwnership / getTransferOwnershipBundle): https://developer.android.com/reference/android/app/admin/DevicePolicyManager?authuser=2
- API 28 diff — both methods added in API 28: https://developer.android.com/sdk/api_diff/28/changes/android.app.admin.DevicePolicyManager
- `DeviceAdminReceiver` reference — `onTransferOwnershipComplete`, `EXTRA_TRANSFER_OWNERSHIP_ADMIN_EXTRAS_BUNDLE`: https://developer.android.com/reference/android/app/admin/DeviceAdminReceiver?hl=th
- `DeviceAdminService` reference — "can optionally have": https://developer.android.com/reference/android/app/admin/DeviceAdminService?authuser=10&hl=zh-cn
- AOSP DPMS excerpts via search (journal/revert mechanics, `supportsTransferOwnership` precondition): https://gitlab.e.foundation/e/os/android_frameworks_base/-/blame/167941f3f9359b59599ab450d63aaf8259792755/services/devicepolicy/java/com/android/server/devicepolicy/DevicePolicyManagerService.java?page=19

*End of study. No source files were modified; the only file written is this document.*
