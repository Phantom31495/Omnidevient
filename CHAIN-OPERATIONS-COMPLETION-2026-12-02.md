# CHAIN OPERATIONS + WORKSPACE/SYSTEM MAP — COMPLETION (2026-12-02)

Zachary's order, 2026-12-02 ~03:19 CST, two parts. Both done.
Full reasoning + outcome: DREAM-STATE-LOG entry 015.

## Part A — Workspace ↔ system cross-use audit (recommend-only)

File: `WORKSPACE-SYSTEM-MAP-2026-12-02.md` (firsthand audit; nothing moved).

Key verdicts:
- `~/workspace/custom-skills` is runtime-loaded from that exact path — moving it breaks skill loading. It belongs where it is, whatever it looks like.
- `~/workspace/tools/hub-sync/` is production infrastructure: the hub's service definition points into the workspace. Moving it is a migration project with downtime, not a tidy-up.
- `~/workspace/tools/reasoning/` gates (self_review and friends) are cited by AGENTS.md and the build flow — system in function, workspace by address.
- `~/bin` (99 entries): the bare names are an API — cron jobs and skills call them by name. Per-project scripts (quest-*, apk gates) live there because everything else expects them there.
- System locations holding project data: `~/.ssh/ziggy_ssh.sh` (called by absolute path everywhere), the agent-vscreen env under `~/.config`, project keystores.
- Toolchains (`~/android`, `~/jdk`, `~/dl/kotlinc`, Unity, Blender) are hardcoded in build scripts (`$HOME/dl/kotlinc`, `$HOME/android/build-tools/35.0.0`) — any relocation is a coordinated edit across every build script, per the canonical-locations record in AGENTS.md.
- Hygiene flag (open since 2026-10-08): `~/.config/xrwrist-store.pass` is a plaintext keystore password. Rotate/relocate is Zachary's call.

## Part B — 100 multi-chain linked operations

Design: `CHAIN-OPERATIONS-100-2026-12-02.md` (written before code).
Engine: `src/chains/Chains.kt`, wired into the voice dispatcher, the
notification listener (package name only), the engine supervisor tick,
boot, the Forge, and the probe dispatch.

- **100 chains, 10 families × 10** (Voice, Morning & Evening, Battery & Load, App Control, Comms, Device Care, Hub-Linked, Quest-Linked, Focus & Quiet, Safety & Watch). **96 runnable; 4 held at rung** with reasons: `quest-direct-adb`, `quest-cast-start` (no phone-side ADB/cast lane to the Quest — the hub relay chains cover the need), `safety-hide-app` (rung C/root), `safety-backup-app-data` (root).
- Every chain: trigger (MANUAL / VOICE exact phrase / TIME / INTERVAL / NOTIF / BOOT tick), ordered steps forked from existing organs (~40-verb library), per-step rung check, apply → readback → verify, failure in human language, result to the EventOutbox plus a record through the Routines durable queue.
- Approval posture: chains containing ask-first actions (force-stop, debloat-disable, shell, screen-off) run only with approval — Forge two-step confirm or probe dispatch. Any other source gets ASK and nothing changes. Proven on-device (postureAsk row).
- Personalization: parameters (phrases, times, target apps, values) and on/off flags persist in `files/chains/prefs.json`, all editable in the Forge's Chain operations section with Run buttons. Defaults: MANUAL/VOICE chains on; TIME/INTERVAL/NOTIF off.

### Build + proof

- Shipped from this run as **v2.4.2 (242)** — phone-built; dex sweep (12,338 classes, 0 missing), apk-preflight, apk-build-gate all PASS; installed first attempt. Two proof-forced fixes on the way: SPEAK_LAST readback cap (v2.4.1), READ_FOREGROUND settled readback (v2.4.2).
- **On-device CHAINS probe: allOk=true, 25/25** — catalog integrity counted on the device, 21 chains end-to-end (≥2 per family), posture ASK + HELD rows. Evidence: `proof/chains-v242.json`, write-up `proof/CHAINS-PROOF.md`.
- A parallel build line carried the same source tree to v2.5.0/v2.5.1 the same night. The CHAINS probe re-fired against the installed v2.5.0: **allOk=true, 25/25 again** (`proof/chains-v250.json`). The chains work is live in the phone's current build.
- `PROOF-LEDGER.json` regenerated **on the phone** (2026-12-02 04:29, versionName 2.5.1): chains entry allOk=true.

### Suite state (honest)

Healthy-legs suite run: E2, DASH, XAPP, FOLD, RESOURCE, VOICEACT, CALL, HEALTH, FORGE, CHAINS, CROWN rows PASS. DOOR and POWERS read false by their designed strict parsers (unchanged since v2.2.1 — not regressions). SYSTEM completed its cycle reading self at v2.4.2 (242).

One real red row: **A11Y**. Its probe hunted the pre-redesign face's layer tabs; the face is now two doors (Zachary's 2026-12-02 order). The probe was re-pointed at the doors — the Hands door click verified PASS on the installed build — and the return step exposed a contains-match bug (the conversation input's hint starts "Talk to Omni —"). The fix (`A11yEngine.clickExactText`) is in the source tree on both sides and rides the next build; code-reviewed, not yet device-proven. A v2.4.3 carrying the door fix passed all gates but was not installed — the phone was already on versionCode 250 and the downgrade was correctly refused; nothing was forced. `SweepProbe.kt` carries the same stale layer labels from the redesign — flagged for the face's owning line, not touched here.

### Hard lines held

Crown untouched — Ziggster Assist v3.9.2 remains Device Owner. Q3 response-mode weights untouched. Q23/H4 untouched. No money actions in any chain. No VM-side proofs — every verdict above comes from Omni's own on-device probe files. Install failures treated as permanent-class; the one refusal (version downgrade) was accepted, not retried.
