# Omnidevient — STUDY MAP

Module → the exact on-disk sources the code was written from.
Created 2026-12-02 with the v2.8.0 feedback round (the project
had study *documents* per feature but no single map; this is it,
face scope first, extended as other modules are touched).

## Face / UI (v2.8.0 — liquid glass + reword round)

| Module | Governing sources read before coding |
|---|---|
| Design system (method) | `~/workspace/custom-skills/local-visual-design/SKILL.md` — tokens-before-screens, HCD law, rubric §10 |
| Component specs | `~/workspace/goals/tool-and-app-documentation-library/files/visual-design/component-specs.md` — button/sheet/card sizes, radii, states |
| Palettes & contrast method | `~/workspace/goals/tool-and-app-documentation-library/files/visual-design/color-palettes.md` — role-built palettes, recorded ratios |
| Tokens (this project) | `src/face/Themes.kt` (Palette) + `design/tokens.md` (record + computed contrast) |
| Glass rendering | `src/face/Glass.kt` — framework GradientDrawable / LayerDrawable / StateListDrawable layering; window backdrop blur via `WindowManager.LayoutParams.FLAG_BLUR_BEHIND` + `setBlurBehindRadius` (API 31+, android.jar on disk at `~/android/platforms/android-35/android.jar`) |
| Face surface | `src/face/MainActivity.kt` (read in full before editing), `src/face/OnboardingActivity.kt`, `src/face/Prospects.kt` |
| Jobs board face | `src/board/BoardView.kt` |
| Call face | `src/call/CallActivity.kt` |
| Sense overlay | `src/sense/SenseRadialView.kt` (canvas), `src/sense/SenseOverlay.kt` (sheet window), `src/sense/SenseCatalog.kt` |
| Face-visible state strings | `src/core/OrganState.kt` (defaults), `src/brain/Brain.kt` (`health()`), `src/face/Powers.kt` (evidence strip display) |
| One UI 9 language | Zachary's order itself (2026-12-02 feedback round: "way more liquid glass one ui 9") + the house token discipline. No external One UI document is on disk; the language was implemented as: aurora backdrop, translucent layered sheets, specular rim + sheen, large continuous radii, floating pill controls, sentence case. Recorded honestly as order-derived, not doc-derived. |

## Build pipeline

| Step | Source |
|---|---|
| Phone pipeline (canonical) | `build-phone.sh` — aapt2 → kotlinc → d8 → STORED-gate packaging → sign → dex sweep + canned gates; flock singleton; VERSION_CODE/VERSION_NAME passed in |
| VM pipeline | `build.sh` — same stages with VM tool paths + `~/bin/apk-preflight` and `~/bin/apk-build-gate` on the finished APK |
| Packaging law | `~/AGENTS.md` — manifest/arsc STORED + 4-aligned, zipalign before signing, preflight gate, dex definition gate |

## Crown lending proxy + transfer-back (v2.9.0, 2026-12-13)

| Module | Governing sources read before coding |
|---|---|
| Crown state (fact) | `CROWN-TRANSFER-2026-12-13.md` — crown verified live with Omni v2.8.0; ZA admin inactive |
| Transfer mechanism | `CROWN-PREP-2026-12-02.md` + `CROWN-TRANSFER-STUDY-2026-12-02.md`; ZA's proven `~/workspace/works/projects/ziggy-assist/src/admin/CrownTransfer.kt` (preflight lines, cert pin, readback judging, guard sequence) mirrored Omni-side in `src/crown/CrownTransferBack.kt` |
| ZA cert pin | Installed ZA base.apk pulled from S24 2026-12-13, sha256 a4f33af6… (byte-identical to gated v3.10.1), apksigner cert f46f155d…c55 — re-verified, not doc-trusted |
| Lending design | Q13 ruling (2026-11-19, memory): case-by-case lending on Zachary's word, Dhizuku pattern only, no GPL code. Op surface checked against `android.jar` (android-35) DevicePolicyManager via javap: no public uninstallPackage → setUninstallBlocked lent instead |
| IPC pattern | Raw Binder + onTransact (Binder.getCallingUid identity), client copy-in at `client/LendingClient.kt`; Omni tree has no AIDL convention (broker is ContentProvider-based) |
| Crown UI | `src/face/Themes.kt` + `src/face/Glass.kt` tokens/renderers; Hands door in `src/face/MainActivity.kt` renderHands() |
| Pure auth core + tests | `src/crown/Lending.kt` (no Android imports) + `tests/LendingTest.kt` / `tests/run-tests.sh` |
