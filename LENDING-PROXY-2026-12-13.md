# LENDING PROXY + TRANSFER-BACK — 2026-12-13 (Zachary's tap 01:35 CST)

## Verdict

**Built, gated, installed: Omnidevient v2.9.0 (290). Crown still
with Omni, verified after install. Transfer NOT executed.
Allowlist ships EMPTY. Default-deny proven on-device.**

## What was built

New package `src/crown/` (study map updated before code):

1. **Transfer-back path** (`CrownTransferBack.kt`) — mirror of
   ZA's proven CrownTransfer: live preflight (Omni owner+active;
   ZA installed; receiver resolves; `supportsTransferOwnership()`
   from installed ZA APK; cert pin), refusal unless READY,
   readback-judged, result persisted to
   `files/crown/transfer-back-result.txt`. ZA cert pin
   `f46f155d…c55` re-verified firsthand 2026-12-13 from the
   installed ZA APK pulled off the S24 (sha256 `a4f33af6…`,
   byte-identical to the gated v3.10.1 build) — not doc-trusted.
   Guarded UI in CrownActivity: consequences dialog → arm switch
   (default OFF) → final button. Exactly one call site,
   grep-verified. **Not executed.**
2. **Lending proxy** (`Lending.kt` pure core, `LendingStore.kt`,
   `LendingService.kt`) — bound Binder service
   (`com.zachery.omnidevient.crown.LENDING`), identity from
   `Binder.getCallingUid()` (never payload), caller cert read
   live, allowlist persisted in `files/crown/`, re-read per call
   (revoke = instant), every allow AND deny ledgered.
   Op catalog (each scope-gated, all reversible):
   query status · hide/unhide · suspend/unsuspend · lock now ·
   camera toggle · uninstall-block toggle.
   Deliberately excluded forever: wipe, password reset,
   uninstall (no public DPM API — block is the reversible
   neighbour), crown transfer, device-posture policy bundles.
   Protected targets (Omni, ZA, android, SystemUI, Settings)
   refused whoever asks.
3. **Crown screen** (`CrownActivity.kt`, Hands → Crown) —
   preflight readout, guarded transfer-back, allowlist
   add (cert captured live, confirm dialog) / one-tap revoke,
   ledger view, default-deny self-test. Liquid-glass tokens only.
4. **Client library** `client/LendingClient.kt` — copy-in, no
   deps, for Nexus OS Home / ZA to bind later.

## Proof

- **Tests: 25 passed, 0 failed** (`tests/run-tests.sh`, pure
  auth core: default-deny, cert mismatch, scope deny, protected
  targets, codec, ledger).
- **Gates:** apk-preflight PASS, apk-build-gate GATE PASS
  (21 components, 12,581 classes, reference sweep clean),
  apksigner v3 verify PASS, canned gate clean, dex sweep PASS.
  self_review clean on shell files (tool covers .py/.sh).
- **APK:** `build/omnidevient-v2.9.0.apk`, 17,427,154 bytes,
  MD5 `de7dd76ff7c14ffb3085a4b3dd7e76df` (phone copy MD5-matched
  before install).
- **Install:** fd-passing `pm install -S` via rish → Success.
  Readback: versionName 2.9.0; `list-owners` still
  `OmniAdminReceiver,DeviceOwner`; HOME still One UI;
  OmniAccessibilityService still in enabled roster; Omni alive
  (new pid); exit-info only PACKAGE UPDATED; crash buffer newest
  Dec 7, unrelated. [verified 2026-12-13, rish readback]
- **Lending default-deny, on-device:** AutoJs6 (unlisted caller)
  bound the service and transacted QUERY →
  `allowed=0 detail=not on the allowlist (default-deny)`
  (`crown-lending-2026-12-13/proof-readback.txt`). No grant was
  created for anyone; allowlist remains empty.
- **Preflight:** every line externally evidenced live tonight
  (owner/active via dumpsys, ZA 3.10.1 installed, XML element in
  the byte-identical gated build, cert pin firsthand) →
  expected READY. The in-app readout screenshot is pending a
  free screen — Zachary was actively in another app, so the
  screen was not taken.

## Visual grade

**76/100 provisional (70–84 band — ships with deficits)**,
graded from `design/shots/02-crown-preview-390.png` (rendered
preview at 390×844 from the exact token palette; Chrome headless
refused on this host, PIL render). Deficits: 1) no real-device
capture yet; 2) preflight mono block is dense at 12.5sp;
3) add-client scope checkboxes unshot. Re-grade from a device
capture when the screen is free.

## Zachary's next choices

- Open Hands → Crown once to see the live preflight + run the
  self-test in-app (or say the word and a lane screenshots it
  when the screen is free).
- Add a first lending client (e.g. Nexus OS Home, query-only)
  — his act in the Crown screen, cert pinned live.
- ZA deprecation remains a separate decision; ZA untouched.
- Transfer-back is armed but inert until he walks the guard.
