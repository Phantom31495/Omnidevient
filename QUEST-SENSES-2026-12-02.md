# Quest-as-Senses for Omnidevient — Study + Bounded Prototype (2026-12-02)

**Commission:** Zachary's flip brainstorm — "the Quest as senses": Quest 3 cameras/mics
feeding Omni's awareness. Deliverable: a working proof-of-concept data path
(Quest → hub → Omni awareness) for whatever is provable today, plus exact blockers
for the rest. No Omni APK changes; the prototype lives in scripts/Termux/hub.

**Headline verdict:** The data path is **built and proven end-to-end at the hub
layer today** — collector script, reverse-tunnel design, hub record, and readback
all exercised for real, with the test records honestly labeled `dryrun:true`.
The **last leg (Quest hardware → VM) could not be exercised today because the
Quest is unreachable on every lane** — firsthand evidence below. The moment the
headset is awake with Termux up, one command (`deploy-quest-senses.sh`) installs
the prototype on the Quest and re-runs the same proof with real Quest data.
Nothing is left running anywhere; the Quest was never reached, so it is exactly
as found.

---

## 1. Lane verification (firsthand, 2026-12-02 ~05:21–05:30 CST)

| Lane | Result | Evidence |
|---|---|---|
| Termux SSH (`~/bin/quest-termux-ssh.sh`, u0_a193@100.94.95.33:8022) | **DOWN** | Two attempts: `kex_exchange_identification: Connection closed by remote host`, exit 255. Raw proxy probe of 100.94.95.33:8022 returned **zero bytes** (no SSH banner). |
| ADB WiFi (`~/bin/quest-adb.sh status`) | **DOWN** | Cached port file `~/.local/state/quest-adb-port.txt` is **missing** (only its `.meta` sidecar survives, dated Nov 28); live-route port discovery failed (depends on the SSH lane); `adb devices` empty. Raw proxy probe of 100.94.95.33:5555 returned zero bytes. |
| Control experiment (same proxy route, phone 100.80.85.89:8022) | **UP** | Returned banner `SSH-2.0-OpenSSH_10.6` immediately — the VM→tailnet proxy path itself is healthy; the failure is on the Quest side. |
| Tailnet enrollment | Node present | `tailscale status` lists `quest-3-1  100.94.95.33` — enrolled, but no service answers (headset asleep/off, or Termux + sshd reaped; the known overnight-reap pattern, and Termux:Boot is missing on the Quest so sshd does not self-start after reboot). |
| Hub broker (this VM, 127.0.0.1:8443) | **UP** | `hub_server.py` running (v2.3); unauthenticated probe correctly rejected (`bad or missing shared secret`); authenticated register/sync/heartbeat/readback all exercised in §2. |

**Quest OS version: NOT verified today** (lane down) and no OS version for the
Quest was found in the saved records searched (`~/workspace/quest-docs/`,
Omnidevient project docs, `~/workspace/.jarvis/`). Per Zachary's records (not
re-verified today): Termux:API **is** installed on the Quest; Termux:Boot is
**missing**. Both claims get firsthand confirmation from the deploy run's
collector output the first time the lane is up (the collector posts exactly
which Termux:API commands exist).

---

## 2. What was proven today (with hub evidence)

The prototype's own production scripts were run against the real hub from this
VM, under node id `quest_senses_dryrun` with `"dryrun": true` in every payload —
a path test, **not** simulated Quest data. Android-only collectors degraded
exactly as designed (null + an error string naming the wall), and the transport
fields (uptime, memory) populated for real.

1. **Register → sync → heartbeat → readback round trip.**
   `quest_senses.sh --once` posted: hub replied
   `{"ok": true, "ts": 1796210707.9657063, "seq": 35}` (2026-12-02 11:25:07 UTC).
   `quest_senses_readback.py --node quest_senses_dryrun` read it back from
   `GET /nodes` + `GET /sync-log`: node registered, record age 1s, verdict
   **FRESH**, full payload intact (schema `quest-senses/1`).
2. **Staleness logic works in both directions.** The same readback tool against
   the real node id `quest_3` correctly reports `NOT registered` /
   `DEAD (no quest-senses record on the hub)`, exit 2 — Omni will never mistake
   silence for a live feed.
3. **Mic-probe posting path.** `--mic 3` on a host without Termux:API posted a
   `kind=quest-senses-mic` record `{"ok": false, "err": "termux-microphone-record
   not installed (Termux:API missing)"}` and exited non-zero — failures land on
   the hub as data, not just in a local log.
4. **Camera-probe posting path.** `--camera-probe` posted a
   `kind=quest-senses-camera` record with the probe outcome and the PCA note
   (see §4), exit 0.
5. **All four scripts pass the house gate**: `bash -n` / `py_compile` clean and
   `self_review.py` reports **no issues** on every file.

What this proves: the hub record shape, auth, storage, readback, and staleness
semantics Omni will consume are real and working. What it does **not** prove:
any byte originating on the Quest itself. That is §3.

---

## 3. Blockers — the Quest leg (exact walls, in order)

1. **Headset unreachable (the only hard blocker today).** SSH and ADB both dead
   (evidence in §1). Recovery is physical/platform, not code: wake/wear the
   Quest, open Termux, start `sshd` (Termux:Boot is missing, so nothing starts
   it automatically after a reboot), and re-enable Wireless debugging if ADB is
   wanted (port is ephemeral per reboot; the cached port file is gone).
   **Then:** `tools/quest-senses/deploy-quest-senses.sh` does everything else —
   lane check, tunnel, push collector + hub secret, one real state post, mic
   probe, camera probe, VM-side readback.
2. **Foreground app / guardian / controller-hand presence from Termux are
   expected to be permission-walled** — `dumpsys` from an app (Termux) context
   on Horizon OS does not get shell-grade output. The collector attempts it and
   posts the exact outcome either way; the rich route for these fields is the
   ADB-shell lane (VM-side `dumpsys window` / VR input services) when ADB is
   up, merged into the same record shape by a VM-side poster. Unmeasured today
   because both lanes are down. Guardian boundary state has **no app-facing
   API at all**; the nearest honest proxy is the proximity sensor (is the
   headset worn) + passthrough on/off state from the ADB lane.
3. **Mic on-device: untested, plausible.** Termux:API is recorded as installed
   on the Quest, and `termux-microphone-record` needs only the RECORD_AUDIO
   runtime permission granted to the Termux:API app. If the permission was
   never granted, the first probe will fail with that wall and the record will
   say so. One in-headset permission tap may be required — a platform fact,
   flagged here rather than discovered mid-claim.
4. **Quest OS version unknown** → the camera route in §4 gates on Horizon OS
   v74+; the collector's first real post includes `build_display` /
   `build_incremental`, which settles it from data.

---

## 4. Camera — the platform wall, precisely

Three routes, three different walls:

- **Termux:API camera (`termux-camera-photo`)** — scripted as `--camera-probe`.
  Expected wall: Termux:API is an ordinary app that does not declare/hold
  `horizonos.permission.HEADSET_CAMERA`, so Horizon OS passthrough cameras are
  not visible to it. The probe captures the exact on-device result the first
  time it runs on the Quest; until then this is a *predicted* wall, labeled as
  such, not a measured one.
- **Intent-launched capture (`android.media.action.IMAGE_CAPTURE`)** — needs a
  shell/foreground route (ADB or in-headset tap) and a camera app willing to
  answer; on Horizon OS this targets the avatar/selfie camera flow, not the
  passthrough RGB cameras Omni would want. Not attempted (no lane); low value.
- **Passthrough Camera API (the real route)** — per Meta's current developer
  docs (developers.meta.com, Passthrough Camera API overview, updated
  2026-10-30): available on **Horizon OS v74+**, Quest 3/3S, built on Android
  **Camera2**, gated by the **runtime permission
  `horizonos.permission.HEADSET_CAMERA`** (plus `android.permission.CAMERA`
  for both camera sets) and the **Passthrough feature being enabled**. It is
  **not** reachable from Termux and **not** an Omni-APK change (out of scope
  for this commission): it would be a small standalone native Android probe
  app on the Quest that grabs a frame (or frame metadata — brightness /
  motion deltas computed on-device), posts metadata to the same hub key, and
  discards frames. Feasibility hinges on the Quest's OS version (§3.4) and
  Zachary's tap on the in-headset permission prompt. Store-distribution
  restrictions on PCA do not apply to a sideloaded personal probe.

---

## 5. Prototype inventory (all under `tools/quest-senses/`)

Folder: `~/workspace/works/projects/omnidevient/tools/quest-senses/`

| File | Side | Job |
|---|---|---|
| `quest_senses.sh` | Quest Termux (`~/quest_senses.sh`) | Collector + poster. `--once`, `--loop [secs]` (default 60), `--mic [secs]`, `--camera-probe`. Every unreadable field posts as null + an `*_err` string naming the wall. |
| `quest-hub-tunnel.sh` | VM | Reverse tunnel Quest→hub: VM-initiated SSH `-R 18443:127.0.0.1:8443` (same pattern as the phone's hub tunnel — the VM's tailnet node takes no inbound, so the VM must dial out). `start|stop|status`, self-healing supervisor, log carries timestamps/exit codes only. **Not started today** (lane down; `status` correctly reports DOWN — its process matcher is pinned to the Quest's SSH target because the phone tunnel shares the same `-R 18443` forward and initially false-positived during this run; fixed and re-verified). |
| `deploy-quest-senses.sh` | VM | One-command install + proof when the lane returns: lane check → tunnel → push collector and hub secret (streamed over SSH, mode 600, value never printed — the same secret the phone's hub client already holds on-device) → real `--once` post → mic + camera probes → VM readback. Does **not** start the loop daemon. |
| `quest_senses_readback.py` | VM | The consumer-side proof: `/nodes` + `/sync-log` → latest record, age, FRESH/STALE/DEAD verdict, exit code to match. |

**State left behind (loud, per commission):**
- On the **Quest: nothing** — it was never reached; no installs, no files, no loops.
- On the **VM: no daemon and no tunnel running.** The only residue is four
  labeled dry-run entries in the hub's append-only sync log under node
  `quest_senses_dryrun` (1 state + 1 mic-failure + 1 camera-probe record set,
  all `dryrun:true` or naming the dry-run node). They are evidence of the path
  test and cannot be confused with Quest data; the hub log is append-only by
  design, so they stay as the audit trail.
- To run the feed for real later, on the Quest after deploy:
  `nohup ~/quest_senses.sh --loop 60 &` — and stop with `pkill -f quest_senses`.

---

## 6. How Omni consumes the senses feed (design)

- **State key:** hub node **`quest_3`**; state records are sync entries
  **`kind="quest-senses"`** (latest entry wins); mic/camera probes are
  `kind="quest-senses-mic"` / `kind="quest-senses-camera"`. A summary mirror
  (battery pct) rides the node's `vitals` via `/register` + `/heartbeat`, so
  Omni's existing `/nodes` poll sees Quest liveness without a log scan. This
  slots into Omni's existing hub client and chain vocabulary (the F8
  quest-linked chains already post/read service `quest` on the job board;
  senses are state, so they live on `/sync` + `/nodes`, not the job board).
- **Staleness rules (implemented in the readback, specified for Omni):**
  interval 60s → **FRESH** ≤150s (2.5× interval), **STALE** 150–600s (Omni may
  use the value but must treat it as old), **DEAD** >600s or no record (Omni
  must treat the Quest as *not sensed* — never extrapolate). Probe records
  (mic/camera) are events, not state: valid at their timestamp, never
  "current".
- **Field trust:** any field may be null; the sibling `*_err` string says why.
  Omni reads errors as platform facts (e.g. foreground-app wall) and must not
  retry-hammer a walled field more than once per hour.
- **Privacy posture:** metadata only — battery, OS build, foreground app name,
  worn/proximity, Wi-Fi SSID/RSSI, clip/photo **sizes and outcomes, never the
  media** (media files are deleted on-device immediately after stat unless
  Zachary explicitly sets `QUEST_SENSES_KEEP_MEDIA=1`). Everything rides his
  own tailnet + SSH tunnel to his own hub on his own VM; nothing leaves his
  systems, nothing is posted anywhere else. Mic and camera are **on-demand
  probes, never part of the interval loop** — the loop carries state metadata
  only.
- **Next increments when the lane returns:** (a) deploy + first real record;
  (b) ADB-lane merger for foreground/guardian/controller fields; (c) the
  standalone Camera2/PCA metadata probe app (§4) if the OS version allows;
  (d) only then, Omni-side consumption wiring (a separate commission — this
  one changed no Omni code).

---

## Addendum — Lane re-check, 2026-12-02 06:14–06:15 CST (one clean pass per lane, ladder order)

**Verdict: no lane answered. The Quest leg is still down; nothing was deployed,
nothing was installed, and no real Quest data was collected.** The prototype
remains exactly one deploy command away, unchanged from §5.

| Lane | Checked (CST) | Result | Fresh evidence |
|---|---|---|---|
| 1. ADB WiFi (`~/bin/quest-adb.sh status`, incl. live-route discovery) | 2026-12-02 06:14:32 | **DOWN** | Cached port: none — `~/.local/state/quest-adb-port.txt` still missing (only its Nov 28 `.meta` sidecar survives). Live route: `down (Termux SSH unreachable or wireless debugging off)`. Device list empty. |
| 2. Quest Termux SSH (`~/bin/quest-termux-ssh.sh`, u0_a193@100.94.95.33:8022) | 2026-12-02 06:14:42 | **DOWN** | `Connection closed by UNKNOWN port 65535`, exit 255 — same failure signature as the 05:21–05:30 CST pass; no SSH banner, no shell. |
| 3. Tailnet presence (`/opt/hatch/bin/tailscale status`) | 2026-12-02 06:14:53 | **Enrolled, no service answers** | Node `quest-3-1  100.94.95.33, fd7a:115c:a1e0::a736:5f23` still listed in the tailnet. This wrapper does not support `tailscale ping` (`unrecognized subcommand 'ping'`), so presence here is enrollment only — reachability is settled by lanes 1–2 and 4, all down. |
| 4. Companion device channel (`device.list` / `device.describe`, Quest 3) | 2026-12-02 06:15 approx. | **OFFLINE** | `connection_state: offline`, device id `88068fd63889cc33`, 36 commands registered but unreachable. `last_seen_at: 2026-11-28T20:53:54Z` (2026-11-28 14:53 CST) — the Quest has not checked in since Nov 28. |

**VM-side verification (same pass, 2026-12-02 06:15 CST) — all sound:**
- `quest-hub-tunnel.sh status` correctly reports `quest hub tunnel: DOWN` (exit 0) — not started, no false positive.
- `quest_senses_readback.py` runs against the live hub: node `quest_3` → `NOT registered` / `verdict=DEAD (no quest-senses record on the hub)`, exit 2 (correct — no real Quest record exists yet). Node `quest_senses_dryrun` → record intact from 2026-12-02 11:25:07 UTC, now age ~3002s, verdict correctly flipped to `DEAD (record too old)`.
- Hub broker up on this VM (`hub_server.py` running); unauthenticated probe correctly rejected with `bad or missing shared secret`.
- Syntax gates clean: `bash -n` on `quest_senses.sh`, `quest-hub-tunnel.sh`, `deploy-quest-senses.sh`; `py_compile` on `quest_senses_readback.py`.

**The exact single unblock:** Zachary puts the Quest 3 on / wakes it and opens
Termux once (starting `sshd` in Termux if it does not auto-start). That one
physical action restores lane 2, after which
`tools/quest-senses/deploy-quest-senses.sh` does the rest unattended — tunnel,
collector placement, first real `--once` post (battery, foreground app,
sensors as permitted), mic/camera probes with their true walls recorded, and
the VM-side readback proof. No retries were hammered: one pass per lane only.

**Durable fix (noted, NOT done — separate decision, needs the headset in
hand):** install Termux:Boot on the Quest and open it once, so `sshd`
self-starts after reboot instead of dying with the overnight reap. Per the
hard lines on this commission, that install was not attempted.
