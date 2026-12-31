# UNIFICATION FORMAT — launchers + keyboards into one (2026-12-15)

Zachary's orders: pull all launchers and all keyboards into one
corresponding whole; "run error checking debugs to where we can
format it in such a way that it works and doesn't break."
Function-parity law: absorbed = works the way it works. Grades:
EXACT (same behavior, proven) / DESIGN_ONLY (looks like it — a
miss) / MISSING / STAGED (coded + parity test green, device proof
owed). Largest proven subset ships; rest coded-but-gated.

## 1. Where slices land

- Launcher slices → Nexus OS Home face + Omni `roles/HomeActivity`
  (declared MAIN+HOME+DEFAULT, v2.10.0). Pure mechanism first in
  `src/unify/` (no Android imports), adopted by the face in a
  separate wiring slice. Becoming default HOME is Zachary's tap in
  Settings — code declares, never seizes. Current holder read live
  (ROLES probe / `cmd role`), never assumed from records.
- Keyboard slices → Omni `roles/OmniImeService` (`:ime` surface),
  state machine in pure logic (`RoleLogic` today, `src/unify/`
  for absorbed mechanisms). Enabling/switching IME is his tap.
  Typed text never stored/logged; password fields: no suggestions.
- One house signing key, manual kotlinc pipeline, direct install.
  Install kills the Omni broker → restart + re-probe is part of
  install (`tools/install-on-phone.sh`), never a hand install.
  No install during a live call.

## 2. Error taxonomy (every slice declares its classes)

| Class | Meaning | Detector |
|---|---|---|
| CRASH | FATAL / native signal / process death | crash-buffer gate |
| ANR | input dispatch timeout, main-thread stall | crash-buffer gate |
| SILENT_FAILURE | swallowed exception, dead button, no-op success claim | `OMNI-SILENT-FAILURE` marker + self_review false-success classes |
| PARITY_DIVERGENCE | absorbed function computes differently from source | parity test (same inputs, same verdicts as source) |
| INPUT_LOSS | key/commit/gesture dropped or reordered | `OMNI-INPUT-LOSS` marker; IME commit return checked |
| ROLE_BREAKAGE | HOME/IME holder broken, no handler, IME death | ROLES probe + crash-buffer gate patterns |

No-silent-failure rule: every failure surfaces in Forge/log with
its mechanism (`OMNI-<CLASS> slice=<id> mechanism=<words>`).
A caught exception that does not surface is itself a
SILENT_FAILURE defect. UNKNOWN (leg down, unreadable) is a
verdict, never dressed as PASS.

## 3. Slice format (one registry entry per absorbed function)

`parity-registry.json` entry: id (U-L<n> launcher / U-K<n>
keyboard), surface, source app+mechanism, function, grade,
test_file + test_check (exact check string), error_classes,
smoke_step, rollback. Gate law, enforced by `parity_gate.py`:
EXACT/STAGED without an existing parity test containing the named
check cannot pass; EXACT additionally requires a device-smoke
step; every slice names rollback before it lands. Test is written
failing first (red recorded), then the slice makes it pass.

## 4. Rollback per slice

Pure-logic slice: delete `src/unify/<Slice>.kt` + its test;
nothing shipped referenced it until the wiring slice. Wiring
slice: revert the face/IME call site to the prior mechanism
(named in the entry); defaults/crown/consents are never part of
rollback because slices never touch them. IME rollback is his
Settings tap back to the prior keyboard — always available,
which is why the incumbent keyboard stays installed until parity
is EXACT and he picks.

## 5. Gates, in order (all fail-loud)

1. `tools/debug-harness/run-harness.sh` — parity gate (+ bite
   selftest), taxonomy classifier selftest, slice parity tests,
   existing headless suites (`tests/run-tests.sh`, 9 suites),
   self_review, apk-preflight on the built APK.
2. Build gates: canned-string gate, kotlinc zero-error + non-zero
   classes, dex reference sweep, apk-preflight + apk-build-gate,
   apksigner verify (existing build.sh chain).
3. Device smoke across entry points (after install, broker
   restarted): HOME face opens + search + app launch; IME type /
   delete / enter / suggestion / switch-back in a real field;
   Sense pill + radial; Forge roles board verdicts vs live
   holders; console; onboarding. Screenshot each surface.
4. Crash-buffer gate immediately after smoke:
   `tools/debug-harness/crash_buffer_gate.sh` (logcat crash+main
   via rish, taxonomy-classified; exit 2 = UNKNOWN, not pass).
5. On-device probes (HEALTH/FORGE/CODELIB/ROLES) green from
   on-device JSON only. No VM-side verdicts.

## 6. Proof-ledger entry format

Per slice, appended to the ledger only from on-device evidence:
`{slice, grade, headless: {suite, checks, result}, device:
{smoke_step, result, screenshot}, crash_buffer: PASS|FAIL|UNKNOWN,
probes: [...], verified: "YYYY-MM-DD", source}`. Grade rises to
EXACT only when headless + smoke + crash-buffer all pass in the
same build. A record without a verification date is a rumor.
