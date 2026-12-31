# OMNIDEVIENT — DATABASE / DATA COMPONENTS STUDY (2026-11-30)

Ordered by Zachary (Omni side chat, 2026-11-30 ~11:18 CST): complete
all Omni tasks and improve everything with actual study of the
database components. Method: his Meant-vs-Real study law — what each
component is architecturally MEANT to do vs what it does exposed to
REAL life (live runs on the real phone), plus the contrast; every
divergence ends with what the world/sources offer and what we take.
Study-before-code: no code in the follow-up build is written from
training memory; the study map below names the exact files studied.

## Study map (module → exact source files studied)

| Module | Files studied on disk |
|---|---|
| Event outbox | `src/core/EventOutbox.kt` (80 lines, full); `src/probe/FoldProbe.kt` usage; proof `proof/DREAM-FOLD-PROOF.md` (marker read back, events.jsonl 83 lines on device) |
| Shared being state | `src/core/State.kt` (BeingState: volatile fields + listeners, in-memory only); `src/core/OrganState.kt` (Day-2 organ summaries, hardcoded proof-cited strings) |
| Version snapshots | `src/system/VersionWatch.kt` (120 lines, full): snapshot = one JSONObject pkg→versionCode in `probe/version-snapshot.json`; pure diff proven synthetic + stable on device |
| Job board storage | `src/board/JobBoard.kt`: NO local storage — read-only live view of hub `GET /jobs`, in-memory list, true status strings filed verbatim |
| Hub data | `src/hub/HubClient.kt` (260 lines): registration meta + vitals JSON over the hub line; `APP_VERSION = "0.4.0"` constant (line 40) |
| Probe evidence store | `src/probe/ProbeSink.kt`: one JSON file per organ in external-files `probe/`, writeText whole-file |
| Conversation store | `src/face/MainActivity.kt` companion + convoLines/appendConvo: SharedPreferences `omnidevient`, key `convo_log`, pipe-joined lines, capped at 50 |
| System manager (data-adjacent) | `src/system/SystemManager.kt` (363 lines, full) — esp. runProbe's evidence-write placement and step 4 |
| Design intent | `~/workspace/goals/ziggy-assist-system-utility-app/files/OMNIDEVIENT-DESIGN-SYNTHESIS-2026-11-19.md` (data mentions: outbox/snapshots only — no SQL/Room anywhere in the design); `FEEDBACK-WHILE-TESTING.md` (feedback = outbox-pattern JSONL, specified) |
| Face / SYSTEM layer | `src/face/MainActivity.kt` lines 582–763 (renderSystem, act() helper, layer wiring) — the insertion surface for the feedback panel |

**Headline finding: Omnidevient has NO SQL database.** No Room, no
SQLiteOpenHelper, no ContentProvider store anywhere in `src/`
(grep-verified). Its "database" is a deliberate file-based data
layer: append-only JSONL (outbox), single-JSON snapshots
(VersionWatch), per-organ JSON evidence files (ProbeSink),
SharedPreferences for tiny state (conversation, onboarding), and
volatile in-memory state objects (BeingState/OrganState). That
shape matches the design synthesis, which never calls for SQL.

## Meant vs Real, per component

### 1. EventOutbox — MEANT: durable, inspectable trail of every sense event, capped, never blocks a caller. REAL: proven on device (FOLD probe: marker read back from events.jsonl). Divergences: (a) `trim()` re-reads and rewrites the whole file on the IO thread once over 2,000 lines — O(file) per append thereafter, acceptable at this scale, a real cost at 10×; (b) a crash mid-append can leave a torn last line — readers use readLines + JSONObject-per-line in probes, a torn line would fail parsing silently in tail consumers.
- **World offers:** Android's own guidance for append-only logs is exactly this pattern; SQLite/WAL would give atomic appends and indexed queries. **We take:** keep JSONL (it is the proven, human-inspectable record and the hub consumes the same shape), but harden the reader side — the new FeedbackStore (below) parses line-by-line skipping torn lines. No SQL migration: nothing queries the outbox by key, so SQL buys nothing and risks the proven FOLD behaviour.

### 2. VersionWatch — MEANT: notice app version changes as events. REAL: proven (715 packages, synthetic diff ok, second run stable). Divergence: the snapshot is one whole-file JSON rewrite per run — fine at 715 entries; first run has no baseline by design (recorded as hadBaseline=false, honest).
- **World offers:** nothing better at this size; a DB would be ceremony. **We take:** no change.

### 3. HubClient registration data — MEANT: the hub registry describes the being truthfully. REAL: **DIVERGENCE FOUND LIVE** — the smoke (DREAM-STATE-LOG entry 008) caught the hub node still registering version **"0.4.0"** on v2.0.0: `APP_VERSION` is a hand-maintained constant in HubClient.kt line 40, stale across five releases, and it also flows into the vitals body (`app_version`).
- **World offers:** the platform's own answer — read the version from PackageManager at runtime (or BuildConfig, which this no-Gradle pipeline doesn't generate). **We take:** HubClient resolves its version from PackageManager (`packageInfo.versionName`) with the constant only as a pre-init fallback, and the constant is bumped to the shipping version. Fixed in v2.1.0.

### 4. SystemManager probe evidence (ProbeSink usage) — MEANT: the handover proof writes durable evidence of every step. REAL: **THE DREAM-STATE BLOCKER** — runProbe accumulated steps in memory and wrote evidence only after step 6; step 4 revoked a runtime permission on Omni's OWN package, the platform killed the process mid-step, and steps 5–7 never ran and left no evidence (DREAM-SYSTEM-PROOF, FAIL). The data-layer lesson is the same as the outbox's: evidence that lives only in memory dies with the process.
- **World offers:** write-ahead logging — the database world's oldest rule: flush the record BEFORE the risky mutation (the probe already did this for step 7 only). **We take:** (a) flush the steps JSON to ProbeSink after EVERY step; (b) step 4 cycles the permission on a non-running third-party package whose permission is currently denied, restoring that exact state — never on self; (c) step 7's result is additionally written by the broker shell into the probe dir, so it survives even if the install ends the process. Implemented in v2.1.0.

### 5. Powers tattoo (OrganState-adjacent face data) — MEANT: every row's state is set only from real device evidence. REAL: **DIVERGENCE** — Powers.kt row "System manager" already read PROVEN citing DREAM-SYSTEM-PROOF.md while that proof's verdict is FAIL (steps 5–7 unproven). The tattoo claimed ahead of its evidence.
- **World offers:** none needed — the house law already governs (flip only on evidence). **We take:** the row's note is corrected in v2.1.0 to name the partial state; it flips to a full PROVEN note only when the fixed SYSTEM probe passes on device in this run — decided by the probe JSON, not by intention.

### 6. JobBoard — MEANT: the hub is the one source of truth; the board only reads. REAL: matches (no local store to diverge). **We take:** no change — adding a local cache would create a second truth.

### 7. Feedback data (new) — MEANT (FEEDBACK-WHILE-TESTING.md): in-app feedback stored locally in the outbox pattern, copy-all export, no new permissions, no network send. REAL: not built in v2.0.0 (specified only).
- **World offers:** the app's own proven EventOutbox pattern (JSONL append on a single IO executor, line-capped). **We take:** a dedicated `FeedbackStore` in that exact pattern — `feedback/feedback.jsonl` in external files, one JSON object per entry {part, kind, rating, words, atMs}, torn-line-tolerant reads, render-all for clipboard copy. Built in v2.1.0.

## What v2.1.0 changes (all from this study, nothing else)
1. SystemManager.runProbe: per-step evidence flush; permission cycle moved off self onto a non-running denied-permission package with exact state restore; install-step result also written via the broker shell.
2. FeedbackStore + feedback panel on the SYSTEM layer (part/kind/rating/words, Add, Copy all, live count) + a "Give feedback on Omni" entry button on the conversation layer that opens the SYSTEM layer. Every control bound to the real store.
3. HubClient: version resolved from PackageManager; stale "0.4.0" constant retired as the source of truth.
4. Powers: system-manager row note corrected to the evidence; flipped only if the new probe passes.

## Addendum — v2.2.0 workstream study (same day, Zachary's second order)

| Topic | Sources studied on disk |
|---|---|
| Liquid-glass UI | `src/face/Themes.kt` (Palette: bg/surface/text/muted/accent — glass is palette colour at alpha + accent rim, so every theme glasses consistently); `src/face/MainActivity.kt` (root layout, strip-tab styling in showLayer, conversation bubble drawable, glassBg helper added there); human-centered rules in AGENTS.md (readable sizes, glanceable) — glass must not drop contrast: text stays full-alpha on top of translucent panels |
| Cross-app engine | `src/door/A11yEngine.kt` full API (snapshot walks ALL windows; clickText/longClickText/setText/scrollForward/global are already foreground-general and verify by re-read signature; the v2.0.0 A11Y probe limited itself to Omni's face by choice, not by engine limit); DREAM-STATE-LOG entry 003 (the Q23 sanctioned scope: node/global actions, verified — coordinate dispatch excluded) |
| Command catalogue | `src/console/Console.kt` (F5 registry shape: name + one-line detail + executor); `src/system/SystemManager.kt` (verified surfaces reused, not re-implemented); `src/editor/TermuxBridge.kt` + `src/editor/EditorProbeImpl.kt` (RUN_COMMAND dispatch + result-file readback pattern); `src/broker/BrokerLane.kt` (exec contract) |

Cleanup recorded for v2.2.0: stale OrganState Day-2 summaries updated
to Dream-State truth; the Powers system-manager row's stale claim
corrected then re-proven; HubClient's stale version constant retired
(v2.1.0); a duplicate stale broker process on the device removed
during the v2.2.0 smoke (the attached broker verified by E2 after).
No dead controls were found on the face — every button traces to a
real function (face law); the catalogue and cross-app sections were
added only with working executors behind them.

## Addendum 2 — voice actions + resource manager study (2026-11-30)

| Topic | Sources studied on disk |
|---|---|
| Voice session | `src/voice/VoiceGate.kt` (monitor + recognizer handoff: SpeechRecognizer created on the main looper — main-thread law; RMS only, nothing stored; `lastHeard` transcript); `src/voice/SpeakBack.kt` (speakAndAwait, onDone-verified TTS — confirmation is spoken only from the verified result) |
| Response modes | `src/pipeline/Pipeline.kt` (classify → mode → binary gate; weights explicitly NOT set — Q3 doctrine owed; ASK never self-delivers). VoiceActions therefore hard-codes only the conservative defaults Zachary named (reversible = act + report; outward/irreversible-class = park as ASK for his Confirm tap) and invents no weights |
| Resource manager | `src/system/SystemManager.kt` (forceStop/setAppEnabled/setAppOp reused verbatim); `src/authority/Authority.kt` (Rung A own-UID / B shell / C crown declarations); `src/dashboard/TweakRegistry.kt` (apply → readback → revert → validate pattern); capability atlas resource surfaces (dumpsys battery/meminfo, /proc/loadavg, df, pm trim-caches) via the goal workspace references |

## Addendum 3 — call + live video chat study (2026-11-30)

| Topic | Sources studied on disk |
|---|---|
| Streaming voice / endpointing | `~/workspace/intuition/research-2026-11-13/streaming-voice-pipeline.md` + proposals (two-stage endpointing: tentative end ~600 ms + transcript-finished check, hard cap 2.5 s; reply gap ≤1.2 s target; barge-in detect-to-stop <350 ms target; sherpa-onnx vendored at `tools/sherpa-onnx/`). Taken: the endpointing SHAPE on the platform recognizer (partials + early-finish on a complete command via CallSession.looksFinished; Interrupt button = barge-in stop via SpeakBack.stop()). Not taken: sherpa-onnx integration — the platform recognizer is the proven leg (VoiceGate/VOICE60); swapping the ASR engine is a build of its own and is recorded as held, not silently substituted |
| Camera rules | AGENTS.md (Android 14+ FGS camera rule: declare types + start from a VISIBLE Activity; MediaProjection consent is his tap — not used at all here); `src/hands/OcrEngine.kt` (recognize(Bitmap) → verdict, the fused OCR leg reused for sampled frames); `src/hands/HandsDisplay.kt` (ImageReader sampling pattern on device) |
| Q29 | Design synthesis Q29 (remote view = casting only, sandboxed) — the video chat is local and in-person on his own phone; no remote path was built |

## Addendum 4 — gap workstreams study (2026-11-30)

| Topic | Sources studied on disk |
|---|---|
| Brain / on-device LLM | `~/workspace/intuition/research-2026-11-13/on-device-llm-android.md` (LiteRT-LM+Gemma 16–33 tok/s, llama.cpp Vulkan/Hexagon, ExecuTorch QNN; published NPU numbers inflated 2–2.5×; benchmark-on-S24-first path); hub server `~/workspace/tools/hub-sync/hub_server.py` (POST /jobs contract {node_id, service, title, payload} → {job_id, seq}; /jobs/update for progress/result — the shared job contract the Planner hands depth work through) |
| Resilience | `src/engine/EngineService.kt` BootReceiver (BOOT_COMPLETED → EngineService.start, fitted); AGENTS.md Termux Boot Chain research (one automatic boot leg exists; force-stop suppresses it — platform facts); `src/broker/SelfStart.kt` (own ADB self-start leg, NO_ENDPOINT — first pairing code is his-only); `src/broker/BrokerClient.kt` (attach/isGranted) |
| Learning memory | This study §1 (EventOutbox pattern) — LearnedStore is that pattern with kind/key/detail/verified rows; A11yEngine records only VERIFIED flows |
| Harness | `src/probe/ProbeDispatch.kt` + `ProbeReceiver.kt` (the one dispatch table the Suite reuses); house Remove-the-Fix gate (regression probes ride in the same run) |
