# WORKSPACE ↔ SYSTEM MAP — 2026-12-02

**Question (Zachary, Omni side chat, 2026-12-02 ~03:19 CST):** "What do you
use from workspace that could be in your system files, and vice versa?"

**Method:** firsthand audit of `~/workspace`, `~/bin`, `~/.ssh`, `~/.config`,
`~/` toolchain dirs, and the hardcoded paths inside the build scripts and
skills that consume them. **This run recommends only — nothing was moved.**
Every "belongs on the other side" verdict below is a recommendation for a
separate decision; several moves would break live machinery and are flagged.

**The one-line answer:** the split today is historical, not principled.
The workspace holds things that behave like *system* (always-loaded skills,
the hub server code, the reasoning gates, saved device state the agent
consults before declaring anything blocked), and system locations hold
things that are really *one project's work product* (per-project bin
scripts, per-project keystores' companion files, one app's tunnel helpers).
The load-bearing fact: **the runtime finds things where they are** —
skills load from `~/workspace/custom-skills`, the hub's systemd unit runs
code out of `~/workspace/tools/hub-sync`, build scripts hardcode
`$HOME/dl/kotlinc` and `$HOME/android`. Any move is a path migration with
consumers to update, not a tidy-up.

---

## A. In the workspace, functioning as SYSTEM

| Item | Where it lives | What it actually is | Belongs | Move risk |
|---|---|---|---|---|
| Custom skills (186 dirs: `local-*` playbooks — apk-lab, distilled mastery, privileged access, gamedev library, CBH security set…) | `~/workspace/custom-skills/` | Runtime-loaded skill library, on par with `/opt/muse/skills` (system skills). Consulted before deep work in a domain. | System in function; workspace by runtime design | **DO NOT MOVE.** The runtime loads custom skills from this exact path. Moving them breaks skill loading entirely. The correct "system" treatment is what already exists: they are versioned, on disk, and loaded — the path IS the system contract. |
| Custom connector docs + helpers (legacy-anthropic etc.) | `~/workspace/custom-connectors/` | Connector definitions the runtime reads like the system set at `/opt/hatch/connectors` | System in function | **DO NOT MOVE** — same reason: documented load path. |
| Hub broker server code | `~/workspace/tools/hub-sync/` (`hub_server.py`, `hub_server_v2.py`, `hub_client_v2.py`, `hub-sync.service`, `deaths.jsonl`, watchdog lock/log) | The production hub: a systemd-supervised service (port 8443) that the phone heartbeats into every 60 s. The `.service` unit points INTO the workspace. | System (it is infrastructure, not a project) | **HIGH.** Moving means editing the systemd unit, the watchdog (`~/bin/hub-watchdog.sh`), and the `hub-liveness-watchdog` cron together, with the hub down in between. Possible, but it is a migration project, not a cleanup. |
| Reasoning / verification gates | `~/workspace/tools/reasoning/` (`self_review.py` per AGENTS.md, `EXECUTIVE_PROTOCOL.md`, `PRE_DELIVERY.md`, delegation SOP, retry library at `~/workspace/tools/retry/`) | Standing operating procedure — AGENTS.md (a system-injected file) names `self_review.py` as a hard delivery gate. | System in function | **MEDIUM-HIGH.** AGENTS.md and project build scripts reference these paths. A move must update AGENTS.md in the same commit or the gate silently stops existing — the exact failure class the gate exists to prevent. |
| Saved device data (`.jarvis`) | `~/workspace/.jarvis/` (phone Termux inventory, phone package list, bin/config archives, Quest clone data) | The agent's first recourse before declaring any device task blocked (standing lesson, 2026-10-14). Operational state, not project output. | System-adjacent (agent state) | **MEDIUM.** Referenced from MEMORY.md/CAPABILITIES.md prose and habit, not code. Movable with a doc sweep; low value in moving — it is already in one known place. |
| Integrated-base registry | `~/workspace/integrated-base/` (`REGISTRY.md`, `STATUS.md`, repos/) | The governing capability map (CAPABILITIES.md's own supersession note points here) + local mirrors of his 7 GitHub repos. | System in function | **MEDIUM.** CAPABILITIES.md at `~/` references it by absolute path. The repo mirrors are working copies — moving them is safe for git, confusing for every doc that cites them. |
| Rollback / trash conventions | `~/.nexus/rollback/`, `~/.nexus/trash/` (system side) fed by workspace work | The v5 ship-first safety net: every mutation snapshots here. | Already system-side | None — this is the one convention already on the "right" side, listed so the map is complete. |
| Project records that act as memory | `~/workspace/works/projects/omnidevient/*.md` (DREAM-STATE-LOG, PROOF-LEDGER.json, studies), `~/workspace/goals/*/files/` | The durable record the agent reads to know Omni's true state — functionally long-term memory, stored as project files. | Correctly placed | **LOW value in moving.** MEMORY.md (system) deliberately points INTO these files rather than duplicating them. The pointer pattern is the design; keep it. |
| Omni's own build/proof tooling | `~/workspace/works/projects/omnidevient/tools/` (`dex_ref_sweep.py`, `run-all-probes.sh`, `phone-ladder.sh`, `update-proof-ledger.sh`) | Mixed: the dex sweep and gates are house-standard machinery reused by every APK project; the ladder/ledger are Omni-specific. | Split verdict | The sweep pattern already exists system-side as `~/bin/apk-build-gate`; the project copy is a second implementation. Consolidation candidate (see §C), not a move. |

## B. In system locations, really PROJECT / WORK data

| Item | Where it lives | What it actually is | Belongs | Move risk |
|---|---|---|---|---|
| Per-project bin scripts (~99 entries in `~/bin`) | `~/bin/quest-adb.sh`, `quest-power.sh`, `quest-link.sh`, `quest-unity-build.sh`, `xr-push.sh`, `xrwrist.sh`, `ziggy_ssh.sh` (in `~/.ssh`), `hub-phone-tunnel.sh`, `vscreen-tunnel.sh`, `autojs-mcp-tunnel.sh`, `phone-*-tunnel.sh`… | Working tools of specific projects (Quest stack, XR Wrist, Omni phone lanes), promoted to `~/bin` for PATH convenience. | Workspace (with their projects) in principle | **HIGH if moved naively.** Cron jobs, skills, AGENTS.md and muscle memory call them as bare names via PATH (`~/bin/quest-adb.sh` is cited verbatim in MEMORY.md). Moving breaks scheduled jobs silently. If ever consolidated: leave symlink shims in `~/bin` — the names are the API. |
| The APK gates | `~/bin/apk-preflight`, `~/bin/apk-build-gate`, `~/bin/pm-error-decode`, `~/bin/with-retry`, `~/bin/verify-run`, `~/bin/cb` | House-standard build/ops machinery used by ALL projects (wired into 15+ build scripts, 2026-11-08). | Correctly system-side | None — listed as the counter-example: genuinely shared tooling already lives in the right place. |
| SSH helpers + keys | `~/.ssh/ziggy_ssh.sh`, `~/.ssh/termux_ziggy`, `id_ed25519` | `ziggy_ssh.sh` is Omni/phone-project work product (hardcodes the S24's tailnet IP + Termux user); the keys are system credentials. | Split: keys system (correct — `~/.ssh` is their only sane home, 600 perms); the helper script is project data wearing a system path | **HIGH.** Dozens of scripts/tools call `~/.ssh/ziggy_ssh.sh` by absolute path (incl. Omni's `tools/run-all-probes.sh`, `phone-ladder.sh`). It stays, or every caller changes. |
| Agent-VScreen credential env | `~/.config/agent-vscreen/env` (600) | One integration's OAuth tokens — project/integration data. | Correctly placed | None. `~/.config` with 600 is exactly where a secret belongs; MEMORY.md records the path, never the value. Moving it gains nothing and risks exposure in the move. |
| Toolchains | `~/android` (SDK), `~/jdk` (Temurin 17), `~/dl/kotlinc` (2.1.21 live; 2.4.20 staged), `~/Unity/Hub/Editor/{2022.3.76f1,6000.3.29f1}`, `~/blender/{5.2,4.2}`, `~/godot`, `~/goroot`, `~/.cargo` | Shared build infrastructure for every project. | Correctly system-side | **HIGH if touched casually.** Omni's VM `build.sh` hardcodes `$HOME/dl/kotlinc` and `$HOME/android/build-tools/35.0.0`; AGENTS.md's canonical-locations table exists precisely because duplicate toolchains caused real damage (2026-10-08 audit). The phone build (`build-phone.sh`) hardcodes the phone-side equivalents (`$HOME/kotlinc`, `$HOME/omni-build`). |
| Per-app keystores | In the projects: `~/workspace/works/projects/omnidevient/omnidevient.keystore`, `ziggy-assist/`, `xr-wrist-display/xrwrist-release.keystore`, + 8 more found in `works/projects/*` | Signing identity per app — project data, correctly WITH its project. | Correctly placed | One inconsistency, flagged not fixed: `~/.config/xrwrist-store.pass` — a plaintext keystore password sitting in system config while its keystore lives in the workspace. AGENTS.md already flags it "report-only: rotate". Recommendation: move the secret into the project's own protected store or rotate it; do not leave a password in `~/.config` long-term. |
| Downloads / build scratch | `~/dl/` (staging), `~/tmp/` (build scratch), `~/workspace/sets/downloads/dl-wave/` | Ephemeral work product. | Fine where they are | The durable-scratch rule (2026-10-21) already governs: multi-step job state lives under `~/workspace/<job>/`, never `/tmp`. |

## C. Recommendations (for Zachary's separate decision — nothing moved)

1. **Leave the load paths alone.** Skills, connectors, hub code, and the
   `~/.ssh/ziggy_ssh.sh` helper are where the runtime and the scripts
   look for them. The workspace/system boundary that matters is not
   tidiness — it is *which files are load-bearing*, and those are
   already documented (AGENTS.md canonical locations, CAPABILITIES.md,
   the integrated-base registry).
2. **If consolidation is ever wanted, the safe order is:** (a) the dex
   sweep duplication (project copy vs `~/bin/apk-build-gate`) — one
   implementation, project keeps a wrapper; (b) per-project `~/bin`
   scripts gain symlink shims and their real homes move beside their
   projects — names never change; (c) hub code to a system dir ONLY
   bundled with the systemd-unit + watchdog + cron update in one
   maintenance window. Each is its own commissioned job with a
   rollback snapshot, per house law.
3. **One real hygiene item:** `~/.config/xrwrist-store.pass` (plaintext
   keystore password) — rotate or relocate under proper protection.
   Flagged in AGENTS.md since the 2026-10-08 audit; still open.
4. **What NOT to do:** do not "move system-like workspace files into
   system dirs" as a bulk tidy. The 2026-10-08 home-dir audit found
   ~3.3 GB of duplicates created by exactly that instinct; the
   canonical-locations table in AGENTS.md is the standing cure.

*Audit basis: directory listings of `~/workspace` (incl. `custom-skills`
186 dirs, `tools/hub-sync`, `tools/reasoning`, `.jarvis`,
`integrated-base`), `~/bin` (99 entries), `~/.ssh`, `~/.config`,
keystore sweep of `works/projects/*`, and the hardcoded paths in
`build.sh` / `build-phone.sh` / `tools/run-all-probes.sh` — all read
firsthand 2026-12-02.*
