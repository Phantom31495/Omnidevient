# SPLIT-BRAIN + LEARNING MEMORY — DESIGN — 2026-12-02

Status: **DESIGN ONLY.** No source was edited and nothing was built for this
document. It is written against Omnidevient **v2.5.1 (251)** as it stands in
the VM tree `~/workspace/works/projects/omnidevient/` (the tree the BRAIN
log, Entry 005, records as carrying the shipped 2.5.1 sources), the hub
server at `~/workspace/tools/hub-sync/hub_server.py` (hub v2.3), and the
phone-side Termux hub client `hub_client_v2.py`.

Commission: flip-program lane 1+2 —

- **(a) SPLIT-BRAIN.** Make the tiering that v2.5.x grew into *explicit*:
  an **organ tier** (exact commands, verified readbacks, no model), a
  **reflex tier** (the small on-device model — `qwen2.5-coder:1.5b` via the
  phone's Ollama at `127.0.0.1:11434`, `num_thread=4`, `keep_alive=10m`,
  measured 4.9–8.6 tok/s in-app; `BRAIN-BENCHMARKS-2026-12-02.md`) that
  answers locally with **no network wait**, and a **deep tier** (Muse via
  the hub) for reasoning/conversation beyond reflex depth — chosen by
  intent class, with graceful degradation when the hub link is down and
  every reply naming which mind answered.
- **(b) LEARNING MEMORY.** Grow the existing `LearnedStore` from a
  write-mostly log into a persistent on-device memory — learned flows,
  approved routines, Zachary's corrections, command outcomes — in
  JSON/JSONL in Omni's existing data layer (**no SQL, by design**),
  consulted *before* acting, reviewable and erasable from the face.

House laws this design is bound by (all already in force in the code or in
his standing orders, named here so the builder does not re-derive them):

1. **Q7:** the on-device mind is primary; the hub is depth, never the
   front door (`Brain.kt:10-14`, `Planner.kt:12-20`).
2. **Say it once / no echo:** no reply repeats Zachary's words back, no
   canned paragraph is ever substituted for an answer, nothing is spoken
   twice (`Brain.kt:24-35`, `Planner.kt:16-20`; BRAIN-LOG Entries 002–003).
   This law governs §2.4's "thinking" behaviour directly.
3. **Apply → readback → verify:** a result is claimed only from a verified
   readback (VoiceActions header; Forge header; Chains header). Memory
   writes and erases obey the same law (§3.5).
4. **ASK-first class is untouched:** force-stop of another app, debloat
   disable, arbitrary shell, screen-off still park for his explicit
   Confirm. Learned approvals **never** auto-approve this class (§3.4.3).
   Q3 response-mode weights are **not** invented here — they remain his
   to set (VoiceActions.kt header, "Q3 LINE, HELD").
5. **No SQL.** Every store in the app is append-only JSONL or a small
   JSON file (EventOutbox, LearnedStore, FeedbackStore, Routines,
   Chains prefs). This design adds no new storage shape.
6. **Proofs on-device only.** A proof step that cannot run says so and
   fails; nothing is faked (§4).

---

## 1. Current-state truth table

Everything in this section was read in full on 2026-12-02. Line numbers
are the VM tree's. "Wired" means a live call site exists outside the
file itself.

### 1.1 Brain.kt (244 lines) — the reflex mind, as built

| Claim | Truth | Evidence |
|---|---|---|
| Runtime | Ollama on the phone itself, `BASE = "http://127.0.0.1:11434"`, localhost — works with the WAN down | `Brain.kt:51` |
| Model | His pick in prefs `brain_model`; until he picks, `AUTO_ORDER = ["qwen2.5-coder", "qwen3-vl", "qwen"]` prefix-matched against `/api/tags`. The 1.5b is the benchmark winner, not a hardcode | `Brain.kt:57, 83-99` |
| Inference params | `num_ctx=2048`, `num_predict=220`, `num_thread=4`, `temperature=0.4`, `keep_alive="10m"` — the measured thread/cold-load fixes | `Brain.kt:149-156` |
| Timeouts | connect 5 s, **read 150 s** on `/api/chat`; `/api/tags` 4 s/8 s. A single `think()` can therefore block a caller for ~2.5 minutes | `Brain.kt:158`, `http()` `:185-205` |
| Contract | `think(context, history, userText): Reply` where `Reply = Answered(text, doPhrase, model, evalTps, totalMs) \| Down(reason)`. One `DO: <phrase>` first line delegates one device action back through the organs | `Brain.kt:66-71, 133-183` |
| History | Accepted as a parameter, truncated to last 6 turns × 600 chars — **but the only production caller passes `emptyList()`** (see Planner), so in practice the brain has no conversation memory at all | `Brain.kt:140-144`; `Planner.kt:69` |
| Honesty on down | `Down` carries a plain reason + recovery action ("open Termux once"); nothing canned is substituted. Disabled-in-prefs is also a `Down` | `Brain.kt:134-138, 158-161, 182` |
| Telemetry | Every answer records `EventOutbox` type `BRAIN` {model, evalTps, ms, do}; `lastModel/lastEvalTps/lastReplyMs` are `@Volatile` for the face's brain line | `Brain.kt:60-65, 168-175` |
| System prompt | Fixed string: brief plain answers, no echo, the DO: contract, "never claim an action happened". **No depth-escalation instruction exists** — the model is never told it may decline and ask for depth | `Brain.kt:118-126` |
| Probe | `runProbe()` — serverUp / answerCheck (exact-word "ONLINE") / plannerRoutesToBrain; writes `probe/brain.json` write-ahead per step | `Brain.kt:214-243` |

### 1.2 Planner.kt (112 lines) — routing today

| Claim | Truth | Evidence |
|---|---|---|
| Split | `execute()` splits on `and then` / `then` / `;` (max 6 parts), runs each part through `VoiceActions.executePhrase(fromPlanner=true)` | `Planner.kt:38-47` |
| Unknown → brain first | A step whose VoiceActions intent is `"unknown"` goes to `askBrain()` → `Brain.think()`. **The hub is reached only when `Brain.think` returns `Down`** — the Q7 inversion of the pre-2.5 planner is fixed | `Planner.kt:48-52, 67-90` |
| DO: delegation | A brain `DO:` phrase is re-run through VoiceActions; ASK-mode results park for Confirm; an unknown delegation is refused in plain words; otherwise the report is *verified result + brain's closing line* | `Planner.kt:70-82` |
| Hub handoff | `handToHub()` posts **one job** via `HubClient.postJob("Brain depth request", "brain", {request, from:"omnidevient-planner"})` and **blocks on a `CountDownLatch` for up to 10 s** waiting only for the *post* to complete. It returns a verdict string ("job job_… posted", "hub unreachable (transport)", "no hub secret provisioned — depth unavailable", "hub heart not running — depth unavailable", "hub refused (code …)") | `Planner.kt:92-111` |
| **The hub handoff has no return path** | **Nothing anywhere polls for, receives, or surfaces the job's answer.** The spoken/shown reply is the *Down reason + the post verdict* and that is the end of the exchange. The deep tier today is fire-and-forget: Muse may answer on the board and Omnidevient will never bring the answer back to the conversation | `Planner.kt:84-88`; no other caller of `fetchJobs` consumes `service=="brain"` results — `JobBoard` is display-only (§1.4) |
| Learning write | Every plan step — organ, brain, or failed — is recorded: `LearnedStore.record(context, "plan-step", outcome.intent, line, !line.startsWith("FAILED"))`. Note the `verified` flag is a *prefix heuristic on the report line*, not a readback flag, for brain steps | `Planner.kt:54` |
| Learning read | **None.** The Planner never reads LearnedStore before acting. A correction, a past failure, a learned flow — none of them can change what the Planner does next | whole file; no `entries/find/lookup` call |
| Which-mind labelling | **Partial — exactly one case is labelled.** Brain-down → the reply names it ("My local brain is down: … For depth I handed this to the hub (…)"). A successful brain answer is returned **bare** (`r.text`, `:73`), indistinguishable in the conversation from an organ readback; an organ result is likewise unlabelled. The only standing label is out-of-band: the face's quiet brain line shows `Brain.lastModel` + tok/s after the fact (`MainActivity.kt:256-267`) | `Planner.kt:69-88`; `MainActivity.kt:256-267` |
| Event record | `EventOutbox` type `PLAN` {phrase (160 ch), steps, report (300 ch)} per `execute()` | `Planner.kt:57-58` |
| Multi-step detection | `isMultiStep()` is a substring check for `and then`/`then`/`;` — used by CallSession to decide Planner vs VoiceActions | `Planner.kt:33-36`; `CallSession.kt:31-33` |

### 1.3 VoiceActions.kt — the organ tier's routing contract

| Claim | Truth | Evidence |
|---|---|---|
| Pipeline | phrase → chain hook (exact match via `Chains.matchVoice`, approval chains answer ASK, never execute) → substring intent match over battery / storage / trim / load / foreground / settings / timeout / wifi / home / back / scroll / force-stop → catalogue or organ call → verified readback is the result | `VoiceActions.kt:64-133` |
| ASK class | `force stop <target>` parks `pendingAsk`/`pendingRun`; only `confirmPending()` (face Confirm tap) executes; `cancelPending()` drops it. Both record to the outbox | `VoiceActions.kt:108-127, 136-149` |
| Unknown contract | With `fromPlanner=true`, unknown returns intent `"unknown"` plainly and lets the Planner route. Called directly (voice), unknown **itself calls `Planner.execute()`** and returns intent `"brain"` with the Planner's report — so the voice path and the typed path converge on the Planner | `VoiceActions.kt:128-133` |
| Result type | `Outcome(heard, intent, mode, result)`; `mode` is `"ACT"` or `"ASK"`. Every outcome records `EventOutbox` type `VOICE_ACTION` | `VoiceActions.kt:49, 59-63` |
| Speech privacy | The phrase is matched and discarded; only action + verified outcome are stored | header; `listenOnce()` `:157-207` |
| Known wart for the builder | The storage branch's operator precedence — `p.contains("storage") \|\| p.contains("free space") && !p.contains("trim")` — binds `&&` tighter than `||`, so a phrase containing "storage" *and* "trim" takes the storage branch, not trim. Out of scope for this design; flagged, not fixed here | `VoiceActions.kt:79` |
| CallSession is stale | `CallSession.route()`'s conversation fallback still says "Conversation beyond my own state is the brain's work, and **it is not fitted yet**" — unreachable for most phrases now (VoiceActions routes unknowns to the Planner and returns intent `"brain"`, which `route()` returns directly at `:36-38`), but the sentence is false on its face in v2.5.1 and must die in the flip (§2.7, change C-8) | `CallSession.kt:44-56` |

### 1.4 HubClient.kt + hub_server.py — the deep lane, both ends

**Phone side (`src/hub/HubClient.kt`, 300 lines):**

| Claim | Truth | Evidence |
|---|---|---|
| Identity | Omni registers as node **`omnidevient`** — *not* `ziggy_phone`. `ziggy_phone` is the separate Termux client (`hub_client_v2.py:16`, `NODE = "ziggy_phone"`, heartbeats 60 s with battery/RAM/storage vitals). Two nodes, one phone; the design must not conflate them | `HubClient.kt:47`; `hub_client_v2.py:4-16` |
| Transport | `BASE = "http://127.0.0.1:18443"` — the phone-side end of the reverse SSH tunnel to the VM hub on 8443. **Hardcoded**: no prefs override exists (this matters for §4's offline proof) | `HubClient.kt:48` |
| Heart | Own `HandlerThread`; `start()` posts `tick()` every 60 s: register if needed (`POST /register {node_id, meta}`), then `POST /heartbeat {node_id, vitals}` (battery %, charging, app version, uptime). 404 → re-register next tick; 401 → hard stop `AUTH_FAILED`, never a retry loop; no secret file → `UNPROVISIONED`, loop keeps watching | `HubClient.kt:96-168` |
| Secret | Read per-call from `hub_secret` in the app's external files dir; never hardcoded, never logged. Absence maps to code **-3** in the one-shot APIs | `HubClient.kt:184-194, 218-231` |
| One-shot APIs | `fetchJobs(cb)` → `GET /jobs?limit=100`; `postJob(title, service, payload, cb)` → `POST /jobs {node_id, service, title, payload}` → `{job_id}`. Both run on the heart thread; callback fires on that thread. Codes: HTTP code, or **-1** transport, **-2** heart not running, **-3** no secret | `HubClient.kt:205-249` |
| Timeouts | 8 s connect / 8 s read on every hub call | `HubClient.kt:253-300` |
| Board consumer | `JobBoard.refresh()` (min interval 8 s, single-flight) parses `GET /jobs` into `BoardJob`s and files them by status string into NEEDS_INPUT / WORKING / DONE / FAILED / OTHER. **Display only — "It never creates, updates, or acts on a job"** | `JobBoard.kt` header, `:99-130` |

**VM side (`hub_server.py`, hub v2.3):**

| Claim | Truth | Evidence |
|---|---|---|
| Auth | Bearer shared secret (`HUB_SECRET` env) on every route, `hmac.compare_digest`; 401 otherwise | `hub_server.py:225-232` |
| Registry | `POST /register`, `POST /heartbeat` (404 if unregistered), persisted to `nodes.json`; `GET /nodes`, `GET /status` | `hub_server.py` `do_POST`/`do_GET` |
| Job board | `POST /jobs` → creates `job_<12 hex>` in append-only `jobs.jsonl` {op:create, ts, seq, job_id, node_id, service, title, payload}, status starts `queued`. `POST /jobs/update {job_id, status?, progress?, result?, service?}` folds updates in. `GET /jobs?service=&status=&limit=` returns the folded current state (default limit 100, max 500) | `hub_server.py` `_jobs_current()`, `do_GET /jobs`, `do_POST /jobs`, `/jobs/update` |
| Mailbox | `POST /mail {node_id, to, kind, payload, ttl_s?}` → `mail_<12 hex>` in `mail.jsonl`; `GET /mail?to=X` returns un-acked, unexpired sends; `POST /mail/ack {mail_id}`. **Omni's HubClient has no mail methods at all** — the mailbox is unused by the app today | `hub_server.py` `do_GET /mail`, `do_POST /mail`, `/mail/ack`; absent from `HubClient.kt` |
| Events / replay | Every append carries a host-assigned monotonic `seq`; `GET /events?since_seq=` replays across sync/jobs/mail. Sessions (AHP P1) exist but are out of scope for this design | `hub_server.py` header, `_append()`, `do_GET /events` |
| LLM proxy | `POST /api/v1/llm/chat` proxies to `HUB_LLM_UPSTREAM` (default `127.0.0.1:8080`). **Not used by Omni** and **not** the deep path in this design — the deep tier is Muse working the job board, not an HTTP LLM endpoint | `hub_server.py` `_llm_chat()` |
| **Who answers a `brain` job?** | **Nobody, automatically.** The server only stores and folds jobs. A deep answer exists only when some worker on the VM side — in practice the main Muse session, or a future hub worker — polls `GET /jobs?service=brain&status=queued`, does the reasoning, and posts `POST /jobs/update {job_id, status:"done", result:{…}}`. That worker contract is *assumed* by today's Planner and *specified* by this design (§2.5.3); it does not exist as code on either side yet | whole file — no worker loop |

### 1.5 LearnedStore.kt (67 lines) — what exists vs what is missing

**What it already does:**

| Capability | Truth | Evidence |
|---|---|---|
| Storage | Append-only JSONL at `getExternalFilesDir(null)/learned/learned.jsonl` — same shape as EventOutbox/FeedbackStore, no SQL | `LearnedStore.kt:27-30` |
| Schema (v1) | One object per line: `{kind, key, detail (≤240 ch), verified, atMs}`. `kind`/`key` are free strings — there are **no record types** | `LearnedStore.kt:33-44` |
| Cap | `MAX_LINES = 1000`; on overflow the file is rewritten to the last 1000 lines (oldest silently dropped, corrections included — there is no type-aware retention) | `LearnedStore.kt:25, 41-42` |
| Write discipline | **Synchronous file IO on the caller's thread** (append + a full `readLines()` on *every* record to check the cap). Unlike EventOutbox (single-thread executor) and FeedbackStore (documented "call off the main thread"), LearnedStore has no executor and no threading contract in its header | `LearnedStore.kt:33-44` |
| Reads | `entries()` (torn-line tolerant), `count()`, `renderTail(n=8)` — all *display-shaped*. **There is no query API**: no lookup by kind, by key, by recency, no "latest correction for X" | `LearnedStore.kt:46-60` |
| Erase | `eraseAll()` deletes the whole file, returns Boolean. **No per-entry, per-kind, or per-key erase exists** | `LearnedStore.kt:62-66` |
| Failure posture | Every operation swallows exceptions and degrades to empty/false — a broken memory never takes a caller down | `LearnedStore.kt:43, 46-52, 62-66` |

**Call sites — it is wired, not dead code (grep of `src/`, 2026-12-02):**

| Site | Direction | What it does |
|---|---|---|
| `Planner.kt:54` | write | Every plan step → `record("plan-step", outcome.intent, line, …)` |
| `door/A11yEngine.kt:239` | write | A `clickText` act that *verified by screen change* → `record("flow", query, "clickText in <fgPkg>", true)` — the only true "learned flow" writer |
| `chains/Chains.kt:359-361` | write + verify | The `LEARN` chain verb → `record("chain", def.id, note, true)`, then reads `entries()` back to confirm its own entry landed (apply → readback, in miniature) |
| `face/Prospects.kt:219-226` | **read (the only behavioural read)** | Last 40 entries, verified only, mapped to `kind:key` strings — used for exactly one thing: a +5 priority boost for the *trim* prospect if any learned entry mentions trim/storage. Nothing else in the app lets a learned entry change behaviour |
| `face/MainActivity.kt:1094-1106` | read + erase (face) | System layer section "What Omni has learned": count + `renderTail()` on a background thread, and an "Erase everything Omni has learned" button → `eraseAll()` with a spoken-style result line. **This — not Forge.kt — is where memory review/erase lives today** |

**What is missing (the gap §3 designs against):**

1. **No record types.** Flows, outcomes, approvals, and corrections are
   indistinguishable except by ad-hoc `kind` strings (`"plan-step"`,
   `"flow"`, `"chain"`). No writer anywhere records a *correction* or a
   *routine approval*.
2. **No consultation before acting.** Planner, VoiceActions, and Chains
   never look anything up. A mistake Zachary corrected yesterday is
   re-made today; a flow that verified 10 times is never replayed or
   even preferred.
3. **No correction semantics.** Nothing can suppress a past mistake —
   there is no writer for corrections, no matcher, no suppression path.
4. **No per-entry erase.** Review is tail-8-or-nothing; erase is
   all-or-nothing.
5. **Rotation is type-blind.** At 1000 lines the oldest entry dies
   whatever it is — a one-off outcome and his standing correction are
   equal under the cap.
6. **Writers are missing where outcomes happen.** `Chains.record()`
   (`Chains.kt`, the private fun) writes every chain run to EventOutbox
   and the Routines queue but **not** to LearnedStore (only the explicit
   `LEARN` verb does). `VoiceActions.done()` writes direct (non-Planner)
   voice outcomes to EventOutbox only. `confirmPending()` — the moment
   Zachary *approves* an ASK-class act — records nothing learned.
   `cancelPending()` — the closest thing to a correction signal today —
   records nothing learned either.
7. **Neighbouring stores are not consulted either.** `FeedbackStore`
   (`feedback/feedback.jsonl`, {part, kind, rating, words, atMs}, cap 500,
   torn-line tolerant) holds his "Change I want" entries — corrections in
   everything but name — and nothing reads them on-device; they leave
   only by clipboard to the chat. Chains prefs
   (`files/chains/prefs.json`: per-chain `enabled`, `params`, `lastRunMs`,
   `lastDay`) hold his standing routine decisions and are likewise
   invisible to LearnedStore.

### 1.6 EventOutbox.kt — the pattern memory rides on

Append-only JSONL (`outbox/events.jsonl`, cap 2000), writes serialized on
a single daemon executor (`omni-outbox`) so sense threads never block,
`record(context, type, detail)` fire-and-forget, synchronous `tail()` /
`count()` for probes and the face (`EventOutbox.kt:24-78`). LearnedStore
already copies its file shape; §3.6 aligns its *threading* with this
pattern too. EventOutbox is the audit trail; LearnedStore is the memory.
They stay separate files with separate caps — an outbox event is evidence
something happened, a learned entry is a claim the being will act on.

---

## 2. Split-brain design

### 2.1 The three tiers, named

| Tier | Name in replies | Engine | Network | Latency budget |
|---|---|---|---|---|
| **ORGAN** | *(unlabelled — the readback speaks for itself; mind recorded in the PLAN event, §2.6)* | `VoiceActions` exact intents + `Chains.matchVoice` exact triggers, verified readbacks | none | the organ's own (all are local, seconds) |
| **REFLEX** | "On this phone" | `Brain.think()` — Ollama, `qwen2.5-coder:1.5b` unless he picked otherwise | **none — localhost only, and the tier is forbidden from touching HubClient** | hard budget **45 s** wall (§2.3) |
| **DEEP** | "Muse, through the hub" | A hub job, `service="brain"`, answered by the VM-side worker (§2.5.3) | hub tunnel; **fully asynchronous** — never waited on in the turn that asked | none in-turn; answer surfaces when it lands (§2.5.4) |

Plus two non-tier outcomes that must stay distinct in code and in words:
**ASK** (the existing park-for-Confirm class — not a tier, a gate) and
**QUEUED** (a deep ask that could not even be posted yet — §2.5.2).

### 2.2 Intent classification

Classification happens **per plan step** in the Planner, after the
existing deterministic layers have had first claim. Order is load-bearing
— earlier layers are cheaper, more certain, and already proven:

```
step phrase
  │
  1. CORRECTION GATE (§3.4.1) — a learned correction matches this step
     → suppress, answer with the correction. Nothing else runs.
  │
  2. CHAIN HOOK — Chains.matchVoice() exact trigger / "run chain <name>"
     → ORGAN (approval chains answer ASK).        [exists: VoiceActions:70-73]
  │
  3. ORGAN MATCH — VoiceActions substring intents
     → ORGAN, or ASK for the ask-first class.     [exists: VoiceActions:74-127]
  │
  4. LEARNED FLOW (§3.4.2) — a verified flow matches the step's
     normalized key with ≥2 verified successes and no correction
     against it → replay through A11yEngine, verified as always.
  │
  5. CLASSIFY (new, §2.2.1) — deterministic rules, no model call:
     DEEP markers present → DEEP.
     Otherwise → REFLEX.
  │
  6. REFLEX — Brain.think() under the reflex budget.
     ├─ Answered, no escalation line → reply (labelled REFLEX).
     ├─ Answered with DO: → organ delegation as today (the act is
     │   ORGAN; the step's mind is REFLEX — the brain decided, the
     │   organ acted; the label says so, §2.6).
     ├─ Answered with DEEP: (§2.2.2) → enqueue DEEP, reply is the
     │   queueing statement (§2.4).
     └─ Down → REFLEX is unavailable: enqueue DEEP *and* say plainly
         the local brain is down + why + that the ask is queued
         (today's behaviour, minus the 10 s block, plus the queue).
```

#### 2.2.1 The DEEP markers (deterministic, in code, tunable in one place)

A step goes DEEP **before** the reflex model is consulted when any of
these holds. This list is deliberately small, literal, and in the house
style (substring rules like VoiceActions' own) — a learned, fuzzy
classifier is exactly what this design refuses to invent:

- **Explicit depth:** the phrase contains `ask claude`, `ask the hub`,
  `ask deep`, `think hard`, `think deeply`, `use the hub`.
- **Long-form production:** contains `write me`, `write a`, `draft`,
  `compose`, `essay`, `letter to`, `story`, `poem`, `script for` —
  generation tasks whose honest length exceeds the reflex model's
  220-token reply cap by design.
- **Reasoning shapes:** contains `why does`, `why is`, `explain in
  depth`, `compare`, `pros and cons`, `should i`, `what would happen
  if`, `plan for`, `plan a`, `steps to`, `debug`, `what's wrong with`
  (when no organ owns it — organ match at layer 3 already claimed the
  device-state readings).
- **Length:** the step is longer than **280 characters** — past what a
  2048-token-context, 220-token-reply reflex turn serves honestly.
- **Multi-step residue:** a step that is itself a question about a
  *previous* step's result (`and what about that`, `why did it…`) —
  conversation-dependent reasoning; the reflex tier is stateless today
  (history is `emptyList()`, §1.1) and must not fake continuity.

Everything else unknown is REFLEX: short factual questions, definitions,
arithmetic, unit conversions, smalltalk, one-line knowledge, and any
request the reflex model can satisfy with a `DO:` delegation.

**What is *not* a marker:** topic. "Tell me about the moon" is reflex
(the existing BRAIN probe's routing phrase, `Brain.kt:233`). "Compare
the moon landings' budgets and argue which program was better run" is
deep — by the `compare` marker and by length, not by subject.

#### 2.2.2 Reflex self-escalation — the `DEEP:` line

Deterministic markers cannot catch everything, so the reflex model gets
the same delegation contract it already honours for actions, pointed the
other way. The Brain's system prompt gains one paragraph (§2.7, C-2):

> If the request needs long reasoning, outside knowledge you do not
> have, or a long piece of writing, put exactly one first line of the
> form `DEEP: <the request, restated plainly>` and nothing after it.
> Do not attempt an answer you cannot stand behind.

`Brain.think()` parses `DEEP:` exactly as it parses `DO:` today
(first line, prefix match, remainder discarded — an escalation carries
no partial answer). `Reply.Answered` gains a nullable `deepRequest`
field beside `doPhrase`. The Planner treats it as a DEEP enqueue
(§2.5). This keeps the honesty law inside the model contract: a reflex
answer it cannot stand behind is never spoken as one.

### 2.3 Timeouts — the reflex tier must not wait on the network

Today's defect, stated plainly: an unknown step can block **150 s** in
`Brain.think()` (read timeout), and a brain-down step blocks a further
**10 s** in `handToHub()`'s latch — on the caller's thread (the face
spawns a thread, `MainActivity.kt:340-356`; CallSession does not have
that luxury in a live call). The flip's budgets:

| Path | Budget | Mechanism |
|---|---|---|
| ORGAN | unchanged | organs already return or park |
| REFLEX think | **45 s total wall**: connect 3 s, read 45 s, `num_predict` **120** for reflex turns (down from 220 — a reflex answer is short by definition; long answers are DEEP's job) | new `Brain.Budget` parameter (§2.7, C-1). At the measured 4.9–8.6 tok/s, 120 tokens is ~14–25 s of decode; 45 s leaves room for prefill under load. A cold model load (258 s worst measured) **cannot** fit this budget and must not be waited out in-turn: the timeout returns `Down("…still loading…")` and the ask falls to the DEEP-enqueue path with the loading state named |
| REFLEX → hub | **0 s.** The reflex path never calls `postJob` synchronously and never awaits a latch | `handToHub()` is deleted; replaced by `DeepQueue.enqueue()` (§2.5), a local file append |
| DEEP post | the hub client's own 8 s/8 s, **on the hub heart thread**, driven by the queue pump — never on a conversation thread | `HubClient.postJob` as-is |
| DEEP answer wait | **none in-turn.** The turn ends with the queueing statement (§2.4). Answers surface asynchronously (§2.5.4) | — |

`Brain.runProbe()`'s answerCheck keeps the *default* (generous) budget —
the probe measures the model's real answer, not the reflex SLA — via the
same parameter, defaulting to today's values so the probe's contract is
unchanged.

### 2.4 The "thinking" behaviour — honest, said once, never filler

The say-it-once law bans canned filler; it does not ban *information*.
The design is: **silence while working, one factual sentence when the
state changes, the answer once when it exists.**

- **ORGAN / REFLEX turns:** nothing is spoken while thinking. The face
  already shows a *visual* status — `Omni is thinking — on this phone…`
  (`MainActivity.kt:337`) — which is a label on a screen, not speech,
  and it is already true (the thinking *is* on this phone). Keep it,
  unchanged, for organ+reflex turns. In a voice session, the turn is
  simply quiet until the answer; SpeakBack speaks the answer once, as
  today (`VoiceActions.listenOnce` speaks only `outcome.result`).
- **DEEP turns:** the turn's reply *is* the one factual sentence, spoken
  and shown once, at enqueue time. It is a state report with a name and
  a next step — not a holding line:
  - Link up: `That's beyond my local depth, so I've asked Muse
    through the hub (job <job_id>). The answer will come to this
    conversation when it lands — nothing more to do.`
  - Link down / unprovisioned / heart stopped: `That's beyond my
    local depth. The hub link is down, so I've queued it on this
    phone — it goes to Muse when the link returns, and the answer
    will come to this conversation then.`
  - Reflex down *and* deep queued: both facts, one sentence each, in
    that order: the Down reason first (it carries its own recovery
    action, e.g. open Termux), then the queueing sentence.
- **Never:** no "still thinking", no progress narration, no repeated
  status on any timer (the face's ticker-loop deletion in v2.5.0 stands),
  no speaking the queueing sentence again when the answer arrives — the
  answer's own delivery (§2.5.4) is a separate, single utterance.

### 2.5 The deep queue

#### 2.5.1 Why a local queue, and where it lives

`HubClient.postJob` alone cannot be the queue: when the link is down the
post returns -1/-2/-3 and the *request itself* exists only in a local
variable — close the conversation and it is gone. Graceful degradation
requires the ask to be durable on the phone first, posted when possible,
and tracked until answered.

New file **`src/brain/DeepQueue.kt`**, built exactly like LearnedStore /
Routines (the two existing durable-queue shapes in this app):

- Storage: `getExternalFilesDir(null)/deepqueue/deep-queue.jsonl`,
  append-only state lines folded on read (the hub server's own
  `_jobs_current()` fold is the model: one `create` line, then `update`
  lines per job id; current state = the fold). Cap 200 lines folded —
  deep asks are rare and heavy; overflow drops the oldest **DELIVERED**
  entries first, never a pending one.
- Threading: writes serialized on a single daemon executor named
  `omni-deepqueue`, copied from EventOutbox (`EventOutbox.kt:24-27`) —
  enqueue is called from conversation threads and must not block on IO.

Entry schema (one JSON object per state line; `op` folds):

```json
{"op":"create","localId":"dq-<uuid12>","request":"<text ≤1200 ch>",
 "from":"planner|call|probe","enqueuedAtMs":…}
{"op":"update","localId":"dq-…","state":"SENT","jobId":"job_…","atMs":…}
{"op":"update","localId":"dq-…","state":"ANSWERED","answer":"<text ≤4000 ch>","atMs":…}
{"op":"update","localId":"dq-…","state":"DELIVERED","atMs":…}
{"op":"update","localId":"dq-…","state":"FAILED","reason":"<plain reason>","atMs":…}
```

States: `QUEUED` (on phone, not yet posted) → `SENT` (posted, has a
hub `jobId`, awaiting the worker) → `ANSWERED` (result fetched, not yet
surfaced) → `DELIVERED` (surfaced exactly once, §2.5.4). `FAILED` is
terminal with a plain reason (post refused with a non-transport code,
job folded to `failed` on the board, or answer TTL exceeded — 24 h in
`SENT`, after which the entry fails honestly rather than pending
forever). Expiry is evaluated by the pump, not a timer thread.

#### 2.5.2 The pump

`DeepQueue.pump(context)` — idempotent, safe to call from anywhere,
single-flight by an `AtomicBoolean`:

1. Fold the queue. For each `QUEUED` entry (oldest first, max 3 per
   pump): `HubClient.postJob("Brain depth request", "brain",
   {request, from, localId})` — the payload gains **`localId`** so the
   worker's answer can be correlated even across hub restarts (job ids
   are hub-assigned per post; a re-post after a transport failure would
   otherwise orphan the first job). On 2xx + jobId → `SENT`. On
   -1/-2/-3 → leave `QUEUED`, stop pumping (the link is down; retrying
   the rest this pass is waste). On any other code → `FAILED` with the
   code named.
2. For each `SENT` entry: one `HubClient.fetchJobs` per pump (not per
   entry), find the job by `jobId`; if its folded status is in
   JobBoard's DONE vocabulary and `result.answer` is non-empty →
   `ANSWERED` with the answer text. If FAILED vocabulary → `FAILED`
   with `result.reason` or the status string.
3. `ANSWERED` entries are handed to the surfacer (§2.5.4).

**Pump call sites** (all existing rhythms; no new timer is created):

- `HubClient.beat()` on a 200 heartbeat — *after* `setState(LIVE)`:
  the link just proved itself; this is the natural "link returned"
  trigger. (One-line hook; HubClient already owns the thread the posts
  must run on. DeepQueue's post calls go through `HubClient.postJob`,
  which re-posts onto that same thread — no deadlock, it is a queue.)
- `Planner.execute()` entry — a new conversation turn is a fine moment
  to retry a stuck queue (cheap: fold + early-exit when empty).
- Face resume — beside the existing `JobBoard.refresh(this)` call in
  `MainActivity` (same cadence discipline, 8 s floor inherited from
  the pump's single-flight + the fetch's own cost).
- `EngineService`'s existing 30 s supervisor tick — one line beside
  the Chains tick that already runs there.

#### 2.5.3 The VM-side worker contract (specification, not code in this app)

The deep tier exists only if something works the board. The contract
the phone side is built against — for the main Muse session today, or
a hub worker later, identically:

1. Poll `GET /jobs?service=brain&status=queued` (Bearer secret) on a
   sane cadence (the hub is local to the VM; 15–30 s is plenty) —
   **only jobs whose `node_id` is `omnidevient`** are Omni's deep asks.
   (`ziggy_phone` posts nothing to `brain`; the Termux client is a
   heartbeat node, not a worker.)
2. For each: do the reasoning, then `POST /jobs/update` with
   `{"job_id": "…", "status": "done", "result": {"answer": "<the
   answer, plain text>", "mind": "claude-via-hub", "localId": "<echoed
   from payload>"}}`. On genuine inability: `status:"failed"`,
   `result: {"reason": "<plain reason>"}`.
3. The worker never edits the payload, never answers a job twice
   (a second update would fold over the first — the phone takes the
   first ANSWERED transition and ignores later folds for that jobId
   once DELIVERED).

Until a worker is actually running against this contract, every deep
ask behaves exactly as §2.4's sentences describe and eventually fails
its 24 h TTL honestly. The proof in §4.2 is written to detect precisely
this condition and name it, not to paper over it.

*Alternative considered and not chosen:* the hub's addressed mailbox
(`POST /mail`, `GET /mail?to=omnidevient`, `POST /mail/ack`) as the
answer channel. It is a cleaner fit for answers (addressed, acked,
TTL'd) but HubClient has no mail methods today, so it costs three new
client methods and a second correlation scheme; the job board already
carries status + result in one fold that JobBoard already parses.
Mailbox stays available as a future migration; the queue's fold does
not care which channel filled `ANSWERED`.

#### 2.5.4 How an answer surfaces

Exactly once, through the conversation — the surface the ask came from:

- The pump's surfacer step: for the oldest `ANSWERED` entry, (a) record
  `EventOutbox` type `DEEP_ANSWER` {localId, jobId, answer (300 ch)};
  (b) set a new volatile on `BeingState`: `pendingDeep: String?` =
  the labelled answer text (§2.6); (c) transition the entry to
  `DELIVERED` **in the same fold write** — the state line is written
  before any UI sees it, so a process death between surface and speak
  loses the utterance, never duplicates it. (At-most-once speech,
  at-least-once record: the answer remains readable in the queue fold
  and the outbox even if the spoken moment is lost. That is the right
  side to err on under say-it-once.)
- The face: `MainActivity` already listens to `BeingState.changed()`
  (its `stateListener` pattern beside `refreshHeader()`); on change,
  if `pendingDeep != null`, it appends one conversation bubble
  (`appendConvo("Omnidevient", …)` + `renderConversation()`, the exact
  calls the Send path uses at `MainActivity.kt:348-353`), clears the
  volatile, and — only if a call session is live — speaks it once via
  SpeakBack. If the face is not in the conversation layer, the bubble
  still appends; it is there when he comes back. No notification, no
  badge, no repetition.
- CallSession: at the top of `route()`, if `pendingDeep != null`, the
  *next* turn first returns the pending answer (cleared as above)
  before routing the new phrase — a call is a conversation, and the
  answer belongs in it ahead of new business.

### 2.6 Which-mind labelling — the exact rule

Verify-first summary of today (§1.2): only the brain-down path names
its mind. The flip makes labelling a property of the *report value*,
not of ad-hoc strings:

- `Planner.PlanResult` gains `minds: List<String>` — one per step,
  each `"ORGAN" | "REFLEX" | "DEEP" | "ASK" | "SUPPRESSED"` (§3.4.1).
  The `PLAN` EventOutbox record gains the same list. This is the
  machine-readable label; probes assert on it (§4).
- The human-readable label, spoken and shown, said once as part of the
  answer itself:
  - ORGAN: no prefix (a verified readback — "Battery is at 62%" —
    needs no byline, and adding one to every command would be exactly
    the repetitive chatter he banned).
  - REFLEX: the answer is prefixed `On this phone: ` **only when the
    step is a knowledge/conversation answer** (not when it is a DO:
    delegation — there the verified organ result leads, and the
    brain's closing line follows as today; the step's `minds` entry
    still records REFLEX).
  - DEEP (on delivery, §2.5.4): prefixed `Muse, through the hub: `.
  - QUEUED / reflex-down: the §2.4 sentences are the label — they name
    both minds and both states in plain words.
  - SUPPRESSED: the correction sentence (§3.4.1) names the memory as
    the source.
- The face's quiet brain line (`MainActivity.kt:256-267`) is unchanged;
  it remains the standing, glanceable version of the same fact.

### 2.7 Code changes — Planner / Brain / HubClient (minimal, existing style)

No new packages. Two new files (`DeepQueue.kt`, and the probe in §4).
Everything else is edits inside existing objects, in their existing
idioms (sealed replies, `JSONObject` payloads, latch-free callbacks,
header comments updated where behaviour changes — the headers are
contracts in this codebase and must be re-truthed in the same change).

**C-1 — `Brain.kt`: budgets + DEEP: parsing.**
```kotlin
// new, beside Reply:
data class Budget(val connectMs: Int, val readMs: Int, val numPredict: Int)
val BUDGET_DEFAULT = Budget(5_000, 150_000, 220)   // today's values; probe + Hands keep them
val BUDGET_REFLEX  = Budget(3_000, 45_000, 120)

// Reply.Answered gains: val deepRequest: String? = null
fun think(context: Context, history: List<Pair<String, String>>, userText: String,
          budget: Budget = BUDGET_DEFAULT): Reply
```
`think()` uses `budget` for the `/api/chat` http timeouts and
`num_predict`. First-line parsing extends: `DEEP:` handled in the same
block as `DO:` (`Brain.kt:172-177`); an escalation returns
`Answered(text="", doPhrase=null, deepRequest=<restated request>, …)`
— `text` empty by contract, the Planner must not speak it.
`systemPrompt()` gains the §2.2.2 paragraph. The `BRAIN` outbox record
gains `"deep": deepRequest != null`.

**C-2 — `Planner.kt`: tiering, labelling, no blocking hub.**
```kotlin
data class PlanResult(val steps: List<String>, val report: String, val minds: List<String>)

enum class Tier { ORGAN, REFLEX, DEEP }            // file-private is fine
fun classify(part: String): Tier                    // §2.2.1 markers; internal for the probe
private fun askBrain(context: Context, request: String): Pair<String, String>  // (line, mind)
private fun enqueueDeep(context: Context, request: String, why: String): String // §2.4 sentence
```
- `execute()`: per part — correction gate (§3.4.1) → VoiceActions →
  on `"unknown"`: `classify()`; DEEP → `enqueueDeep(...)`; REFLEX →
  `askBrain()` under `Brain.BUDGET_REFLEX`. `handToHub()` and its
  `CountDownLatch`/`TimeUnit` imports are **deleted**. The 10 s block
  dies with them.
- `askBrain()`: `Answered` with `deepRequest != null` → `enqueueDeep`
  (mind DEEP). `Answered` plain → labelled per §2.6 (mind REFLEX).
  `Down` → `enqueueDeep` with the Down reason prepended (mind DEEP,
  sentence per §2.4). DO: handling unchanged (mind REFLEX).
- `execute()` calls `DeepQueue.pump(context)` once at entry (§2.5.2).
- Header comment re-truthed: tier order, budgets, "the hub is never
  waited on".

**C-3 — `DeepQueue.kt`: new file** per §2.5.1–2.5.2.
```kotlin
object DeepQueue {
    fun enqueue(context: Context, request: String, from: String): String  // returns localId
    fun pending(context: Context): List<JSONObject>   // folded, state in {QUEUED, SENT, ANSWERED}
    fun pump(context: Context)                        // §2.5.2; single-flight
    fun runProbe(context: Context): String            // §4 — or fold into Brain.runProbe; builder's choice, one probe file only
}
```

**C-4 — `HubClient.kt`: two one-line hooks, no API change.**
- In `beat()`'s 200 branch, after `setState(LIVE, …)`:
  `DeepQueue.pump(ctx)` (import only; pump is single-flight and
  early-exits on an empty fold).
- `base()` seam for the proof (§4.1): `BASE` becomes
  `private fun base(context: Context): String =
  context.getSharedPreferences("omnidevient", MODE_PRIVATE)
      .getString("hub_base_override", null) ?: BASE_CONST`
  and the three call sites (`post`, `get`, `postWithBody`) use it.
  Default behaviour is byte-identical when the pref is absent; the
  pref is written by nothing except the §4 probe. This is the one
  deliberate test seam in the design — named here so it is reviewed
  as such, not smuggled in.

**C-5 — `BeingState.kt`:** add `@Volatile var pendingDeep: String? = null`
(set only by DeepQueue's surfacer, cleared only by its consumer, both
under the existing `changed()` listener fan-out).

**C-6 — `MainActivity.kt`:** in the existing BeingState listener,
consume `pendingDeep` per §2.5.4 (append bubble once, clear). No new
views, no ticker.

**C-7 — `CallSession.kt`:** consume `pendingDeep` at the top of
`route()` per §2.5.4.

**C-8 — `CallSession.kt`:** delete the stale "brain … is not fitted
yet" fallback sentence (§1.3). With VoiceActions routing unknowns to
the Planner, `route()`'s `else` branch becomes unreachable for
knowledge questions; the remaining hardcoded state answers (name,
status, hello, thanks) are ORGAN-class conversation and stay, labelled
ORGAN in their own right — they are true-state answers, not filler.

**Explicitly not changed:** `Brain.models()/resolveModel()/health()`,
the Hands brain section, `HubClient` register/heartbeat/auth semantics,
`JobBoard` (the pump does its own fold-read via `fetchJobs`; the board
stays display-only), VoiceActions' intent table and ASK mechanics,
Chains, the BRAIN probe's existing three steps.

---

## 3. Learning memory design

### 3.1 Principle

LearnedStore today is a *log that a human can read*. The flip makes it a
*memory the being consults*, under three constraints that keep it
house-shaped:

1. **Same file, same shape, evolved schema.** v1 lines stay readable
   forever (readers use `optString/optBoolean` throughout this
   codebase; new fields are additive). No migration, no second file.
2. **Memory advises and suppresses; it never silently acts.** A learned
   flow is *replayed through the same verified organ path* as a fresh
   command. A learned approval never bypasses an ASK gate. A correction
   can only *stop* or *redirect* — the safe direction.
3. **Every memory effect is sayable in one line.** When memory changes
   what happens, the reply names it ("Not doing that — you corrected
   me…", "Doing the flow that worked in Settings…"). Silent behavioural
   drift from a log file is how a being becomes untrustworthy.

### 3.2 Record types and JSONL schema (v2)

Common envelope — v1's five fields, kept, plus `v` and `type`:

```json
{"v":2, "type":"outcome|flow|routine-approval|correction",
 "kind":"<v1 compat: the writer's short class>", "key":"<normalized lookup key>",
 "detail":"<≤240 ch, human-readable>", "verified":true, "atMs":…}
```

`kind` is retained and set equal to a per-type constant so every v1
reader (renderTail, Prospects) keeps working untouched: outcomes write
`kind="plan-step"`/`"voice"`/`"chain-run"` as today, flows keep
`kind="flow"`, approvals write `kind="approval"`, corrections write
`kind="correction"`. Old lines have no `v`/`type`; readers infer
`type` from `kind` (`flow→flow`, `plan-step|voice|chain|chain-run→outcome`,
anything else → outcome). One inference function, in LearnedStore.

Per type, the additional fields:

**`outcome`** — a command/act and how it ended. Written for *every*
organ, brain, chain, and voice outcome (success and failure alike —
a memory of only successes teaches nothing).
```json
{"v":2,"type":"outcome","kind":"plan-step","key":"battery",
 "detail":"Battery is at 62% …","verified":true,"atMs":…,
 "intent":"battery","source":"planner|voice|chain|call","ok":true}
```
`key` = the VoiceActions intent (or `chain:<id>`, or `"brain"`).
`verified` keeps its v1 meaning (readback-verified) and `ok` is the
plain success bit — today Planner conflates them via a `startsWith`
heuristic (§1.2); v2 writers set both explicitly: `ok` from the
outcome's own success signal, `verified` true only when a readback
confirmed it.

**`flow`** — a UI flow that verified end-to-end.
```json
{"v":2,"type":"flow","kind":"flow","key":"clicktext:<label-lowercased>",
 "detail":"clickText in <foreground pkg>","verified":true,"atMs":…,
 "verb":"clickText|clickExactText","label":"<element label>","pkg":"<foreground pkg>",
 "successes":3}
```
v1 flow lines carry only verb+label+pkg in prose (`detail="clickText in
$fgPkg"`, `A11yEngine.kt:239`); v2 writers populate the structured
fields, and `successes` is **not stored cumulatively** — it is computed
at read time by counting verified flow entries with the same `key`
(append-only stores don't maintain counters honestly; the count is the
fold, like the hub's job board).

**`routine-approval`** — Zachary approved a named routine/chain/ASK to
run, or revoked one.
```json
{"v":2,"type":"routine-approval","kind":"approval","key":"chain:<chain-id>",
 "detail":"approved from FORGE|VOICE-CONFIRM|SEED","verified":true,"atMs":…,
 "subject":"chain:<id>|ask:<intent>","approved":true,"source":"FORGE|VOICE|SEED"}
```
`approved:false` is a revocation — a first-class entry, not a deletion,
so the record shows the decision changed.

**`correction`** — Zachary corrected the being: do not do X; do Y
instead; never Z.
```json
{"v":2,"type":"correction","kind":"correction",
 "key":"<normalized phrase or intent the correction binds to>",
 "detail":"<his correction, in his words, ≤240 ch>","verified":true,"atMs":…,
 "match":"phrase|intent","suppress":"<intent or normalized phrase>",
 "instead":"<replacement intent/phrase, or empty>","source":"VOICE|TALK|FORGE|FEEDBACK|SEED"}
```
`verified:true` on a correction means *he said it* (it was captured from
his explicit act — §3.3), never that a model inferred it. Seeded or
feedback-derived corrections (§3.5.3) carry `verified:false` and
**advisory-only** status (§3.4.1) until he confirms them on the face.

### 3.3 Write points — who writes, when

| # | Writer (call site) | Type | Trigger |
|---|---|---|---|
| W-1 | `Planner.execute()` — replaces today's `Planner.kt:54` call | outcome | Every plan step, as today, but via `recordOutcome(...)` with explicit `ok`/`verified` (organ: from the Outcome; brain: `ok = Answered`, `verified=false` — a brain answer is not a readback) |
| W-2 | `VoiceActions.done()` — **new** LearnedStore call, guarded `if (!fromPlanner)` | outcome | Direct voice outcomes (today: outbox only). The guard prevents double-recording Planner steps, which W-1 already covers |
| W-3 | `Chains.record()` — **new** call beside the EventOutbox write | outcome | Every chain run, any source, any terminal status (`OK/FAILED/ASK/HELD/DISABLED/SKIPPED`), key `chain:<id>` |
| W-4 | `A11yEngine.clickText()` `:239` + `clickExactText()` (same treatment — today only clickText writes) | flow | As today: only when the act **verified by screen change**. Unverified acts write an outcome (W-2 path via their caller), never a flow |
| W-5 | `VoiceActions.confirmPending()` — **new** | routine-approval | His Confirm tap on a parked ASK: `subject="ask:<intent>"`, `approved:true`, source `VOICE`. The approval is of *that act, that time* (see §3.4.3 — it does not become a standing bypass) |
| W-6 | `Chains.setEnabled()` — **new** write in the same `synchronized(lock)` block as the prefs write | routine-approval | Enabling a chain in the Forge = approval (`approved:true`); disabling = revocation (`approved:false`). Prefs remain the operational store; this is the memory of the decision |
| W-7 | `VoiceActions.cancelPending()` — **new** | correction | Cancelling a parked ASK is the strongest on-device correction signal that exists today: `match="intent"`, `suppress=<the parked intent>`, detail = the parked ask's label. One tap, no new UI |
| W-8 | Correction capture in Planner — **new** pre-pass (§3.4.1) | correction | A step whose phrase matches the correction grammar: starts with `never `, `don't `, `do not `, `stop `, or `no, ` **and** references a known intent/chain/flow key (substring match against the catalogue of keys) → record the correction, apply it to *this* turn if it binds to a pending/just-stated act, and answer confirming what was learned — once |
| W-9 | Forge/face "Add a correction" row (§3.5) | correction | His explicit typed correction on the face — the deliberate path, `match` chosen by a phrase/intent toggle, `verified:true` |
| W-10 | `FeedbackStore.add()` — **new** mirror, only when `kind == "Change I want"` | correction (advisory) | `verified:false`, `source="FEEDBACK"`, key from the entry's `part`. It surfaces in the Forge review list as *unconfirmed* until he confirms it (one tap → a v2 line with `verified:true` supersedes it in reads — latest-per-key wins, §3.4.1) |

No other writers. In particular: **the reflex model never writes
memory.** A `DO:` delegation's outcome is recorded by the organ path
(W-1/W-2) like any other act; the brain proposing something is not a
learning event, and model-generated "corrections" are a contradiction
in terms under this design.

### 3.4 Read points — how memory changes behaviour

#### 3.4.1 The correction gate (Planner layer 1 — §2.2)

At the head of each plan step, before the chain hook:

```kotlin
LearnedStore.correctionFor(context, normalizedPhrase, candidateIntentKeys): JSONObject?
```

- Matching: a correction binds when `match="phrase"` and the step's
  normalized phrase **contains** the correction's normalized `key`, or
  `match="intent"` and any candidate intent for this step (chain id,
  VoiceActions intent once known, flow key) equals `suppress`. Because
  intent is only known after VoiceActions runs, the gate runs **twice,
  cheaply**: phrase-match before VoiceActions; intent-match on the
  returned `Outcome.intent` before its result is *executed* — for
  ACT-mode organ results the act has already happened by then, so
  intent-corrections apply to the two places they can still bite:
  (a) ASK-mode outcomes — a correction against the intent **drops the
  park**: `cancelPending()` semantics, reply per below; (b) brain
  steps — a correction whose `instead` is non-empty rewrites the
  request to the brain; one with empty `instead` suppresses the step.
  This two-point placement is honest about the pipeline's shape rather
  than pretending a pre-check the substring router cannot support.
- Effect, phrase-match (the common case — his corrections are phrases):
  the step does not run. Reply, said once:
  `Not doing that — you told me: "<detail>".` plus, when `instead` is
  non-empty: ` Doing this instead: ` + the instead-step executed as a
  normal step (its own tier, its own label). Mind recorded:
  `SUPPRESSED`.
- Latest-per-key wins: if two corrections share a `key`, only the
  newest applies (a later correction *is* him changing his mind; the
  older line stays in the file as history and in the review list,
  struck by recency, never silently deleted).
- Advisory corrections (`verified:false` — feedback mirrors and seeds)
  **never suppress**. They do exactly one thing: when a step's phrase
  matches one, the reply gains a single clause — `You flagged this in
  feedback: "<words>".` — after the normal result. Suppression begins
  only when he confirms the correction (face, §3.5) or re-states it
  (W-8).

#### 3.4.2 Learned-flow preference (Planner layer 4 — §2.2)

When VoiceActions returns `unknown` for a step:

```kotlin
LearnedStore.flowFor(context, normalizedPhrase): JSONObject?  // newest verified flow
                                                              // whose key's label is
                                                              // contained in the phrase,
                                                              // with successes >= 2
```

- Hit → replay through the organ that proved it:
  `A11yEngine.clickText(context, label)` (or `clickExactText` per the
  entry's `verb`), verified by the engine's own re-read as always.
  The reply leads with the verified result and names the source in
  one clause: `(The flow that worked in <pkg> before.)` Mind: ORGAN.
- Miss or replay-unverified → fall through to classification (§2.2.1)
  exactly as if the flow did not exist, and the failed replay writes
  its outcome (W-2 path). A flow that stops working decays naturally:
  §3.6's read-time `successes` counts only verified entries, and the
  gate requires the **two most recent** entries for the key to both be
  verified successes — one fresh failure closes the gate until two
  fresh successes reopen it. (Rule stated here in full so the builder
  implements this, not a counter.)
- Prospects' existing boost (`Prospects.kt:219-226`) is untouched; it
  already reads the same store in the same spirit.

#### 3.4.3 Approvals — consulted, never a bypass

- `Chains.runChain()`: for an approval chain, before returning the
  ASK result, consult
  `LearnedStore.latestApproval(context, "chain:<id>")`. If a standing
  approval exists, the ASK text gains one factual clause — `You
  approved this chain on <date> in the Forge.` — and **still parks**.
  House law (§0.4) is explicit: ask-first actions run only on an
  explicit approval at the moment of use; memory informs the ask, it
  does not answer it.
- `VoiceActions` ASK parking: same consultation, same clause, for
  `ask:<intent>` subjects approved before (W-5). A *revoked* approval
  (newest entry `approved:false`) adds the opposite clause: `You
  revoked this on <date>.` — and if a correction also binds, the
  correction gate (§3.4.1) drops the park entirely.
- Face: the Jobs/Forge surfaces may *display* standing approvals from
  the store; display is a read, already covered by §3.5.

#### 3.4.4 Reflex context — memory as briefing, in bounds

`Planner.askBrain()` gains the only model-facing read: up to **3**
entries relevant to the step (corrections binding the phrase, then the
newest outcomes for the step's likely keys), rendered as short lines
and passed via the new `Brain.think()` parameter
`learnedContext: List<String>` (default `emptyList()`; the system
prompt gains: `Things Zachary has taught you, which outrank your own
judgement: …` followed by the lines, each truncated to 120 chars).
Budget: the 2048-token context is real — 3 lines × 120 chars is the
cap, corrections first. This is how a correction also suppresses a
*past mistake of phrasing* (the brain re-answering a question the same
wrong way), which no organ gate can reach.

### 3.5 Review + erase surface

**Where it lives — correction of the brief's assumption, from the
code:** memory review/erase is **not in Forge.kt today**. Forge.kt is
the settings/toolkit editor object (EDIT_ROWS, debloat, shell, spoofs)
and contains no LearnedStore reference at all. The review surface that
exists is the **System layer section in MainActivity**
(`MainActivity.kt:1094-1106`: count + tail + erase-all button). The
design therefore extends *that* section — same layer, same `act()` /
`bodyText()` idioms — and puts the *backing operations* in
LearnedStore, following the Forge law that a row's function lives in
an organ object and the face only calls it (the pattern of
`Forge.setRow()` → `MainActivity` editor rows, and of Chains verbs
calling `Forge.*`).

**The Forge law applied to memory rows:** every row below *applies and
reads back* — the row's result text is the readback (a count, a tail,
a presence check), never a bare "done". Erase rows are two-step
exactly where the Forge is two-step for destructive acts (arm →
confirm), because erasing his corrections is destructive in the only
sense that matters here.

| Row | Control (existing idioms) | Apply → readback |
|---|---|---|
| Memory summary | `bodyText`, refreshed on layer show (existing pattern) | `LearnedStore.countByType()` rendered: `Outcomes N · Flows N · Approvals N · Corrections N (M unconfirmed)` — the read is the row |
| Review list | `bodyText` + filter buttons: All / Corrections / Flows / Approvals / Outcomes | `renderList(context, type, n=20)` — newest first, each line `[type] key — detail (date)`; unconfirmed corrections marked `UNCONFIRMED` |
| Confirm a correction | Button per unconfirmed correction in the filtered list (the list is capped at 20; a button row per entry follows the existing per-prospect card pattern in the Talk layer) | Writes the confirming v2 line (W-10) → readback: `correctionFor()` now returns it as verified; row result shows `Confirmed — this now suppresses: <key>` |
| Add a correction | `EditText` (his words) + phrase/intent toggle + Add button — the Forge editor-row shape | `recordCorrection(...)` → readback: entry count for that key before/after + the gate's own verdict (`correctionFor()` hit) printed in the row |
| Erase one entry | Button per entry in the review list, two-step (first tap arms the row: `Erase this one? tap again`; second tap within the same layer visit fires) — the Chains approval posture, face-side | `eraseWhere(key, atMs)` returns count removed → readback: re-rendered list + `count()` delta shown in the row result |
| Erase a type | Button per type in the summary row, two-step as above | `eraseType(type)` → readback: `countByType()` after, showing that type at 0 and the others unchanged |
| Erase everything | **Exists** (`MainActivity.kt:1102-1106`) — keep, add the same two-step arm the rows above use | `eraseAll()` → existing result line, plus `count()==0` readback |
| Copy memory out | Button — the FeedbackStore `renderAll()` → clipboard pattern, verbatim in spirit | `renderList(context, null, Int.MAX_VALUE)` to clipboard; row result shows the character count copied |

No new UI language: every control above is a Button, EditText,
CheckBox-style toggle, or bodyText — the face's existing vocabulary.

#### 3.5.3 Seed content (first run of the new store — and only then)

Seeding runs **once**, guarded by a prefs flag
`learned_seeded_v2` in the existing `omnidevient` prefs, called from
`EngineService.onCreate()` beside `EventOutbox.init(...)`. Seeds are
*his existing records*, re-expressed — nothing is invented:

1. **Chains prefs** (`files/chains/prefs.json`, read via the existing
   `Chains` prefs path — the seeder calls a new internal reader, it
   does not re-parse the file behind Chains' back if a getter can be
   added in one line): every chain with an explicit `enabled:true`
   whose trigger is TIME/INTERVAL/NOTIF (a schedule he switched on is
   a standing decision; MANUAL/VOICE chains are enabled *by default*
   and prove nothing) → one `routine-approval` entry,
   `source="SEED"`, detail naming the prefs as origin.
2. **FeedbackStore**: every entry with `kind="Change I want"` → one
   advisory correction (W-10 shape, `source="SEED"` until W-10's live
   mirror exists, then `"FEEDBACK"`), key from `part`, detail = his
   `words`. Unconfirmed by construction.
3. **Project-log corrections** — the standing corrections already
   recorded in this project's own logs, entered as **advisory**
   corrections (`source="SEED"`, `verified:false`) for him to confirm
   or erase on the face, because they were said to Muse, not yet
   captured by the being itself:
   - "Never repeat my words back to me" (BRAIN-LOG Entry 002;
     `match="intent"`, `suppress="echo"` — binds the reply layer, and
     §3.4.4's briefing is its enforcement path).
   - "No canned answers — answer what I asked" (BRAIN-LOG Entry 003,
     the `localReply()` finding; `suppress="canned-reply"`).
   - "The brain's proposed action must be a real organ command"
     (BRAIN-LOG Entry 005: the poetic non-command DO: — already
     enforced by the Planner guard; seeded so the *record* lives
     where the being can read it).
   No other log lines are seeded. The DECODE's open items, Q3 weights,
   and anything not a correction of the being's behaviour are out of
   scope by definition.

### 3.6 Caps, rotation, threading — LearnedStore v2 mechanics

- **Caps:** global cap rises **1000 → 2000** lines (corrections and
  approvals are small and precious; outcomes are the bulk). Rotation
  becomes type-aware in a new `trimToCap()` run inside the write
  executor: when over cap, drop oldest **outcome** lines first; then
  oldest **flow** lines; approvals and corrections are dropped only
  when they *alone* exceed 1600 lines (80% of the file) — a state the
  review surface would have shown him long before. `renderTail()` and
  all v1 readers are unaffected (they read whatever lines exist).
- **Threading:** `record()` moves onto a single daemon executor
  (`omni-learned`, copied from EventOutbox `:24-27`); the v1 signature
  stays as a delegating wrapper so existing call sites compile
  untouched, and the typed writers (§3.7) enqueue on the same executor.
  Reads (`entries`, `count`, queries) stay synchronous — callers
  already read off the main thread (Planner, A11yEngine, the face's
  own background threads at `MainActivity.kt:1097-1101`).
- **Durability:** unchanged posture — torn lines skipped on read,
  exceptions swallowed into empty results. One addition: `eraseAll /
  eraseWhere / eraseType` return the **count actually removed**
  (eraseAll: prior count, or -1 on failure) so the face's readback is
  a number, not a hope. File deletion failure keeps today's Boolean
  path via count semantics (0 removed + file still present = the row
  says FAILED with the reason the current code already produces).

### 3.7 Code changes — LearnedStore extensions + call sites

**LearnedStore.kt** (the only heavily-touched file; ~67 → ~230 lines,
all in its existing idiom):

```kotlin
// schema / inference
fun typeOf(e: JSONObject): String            // "type" field, else infer from "kind" (§3.2)
// typed writers (all delegate to one private append(line: JSONObject))
fun recordOutcome(context: Context, source: String, intent: String,
                  detail: String, ok: Boolean, verified: Boolean)
fun recordFlow(context: Context, verb: String, label: String, pkg: String)
fun recordApproval(context: Context, subject: String, approved: Boolean, source: String)
fun recordCorrection(context: Context, match: String, key: String, suppress: String,
                     instead: String, words: String, source: String, verified: Boolean)
// queries (read points, §3.4)
fun correctionFor(context: Context, phraseNorm: String, intentKeys: List<String>): JSONObject?
fun flowFor(context: Context, phraseNorm: String): JSONObject?
fun latestApproval(context: Context, subject: String): JSONObject?
fun relevantTo(context: Context, phraseNorm: String, limit: Int = 3): List<JSONObject>
// review / erase (§3.5)
fun countByType(context: Context): Map<String, Int>
fun renderList(context: Context, type: String?, n: Int): String
fun eraseWhere(context: Context, key: String, atMs: Long): Int
fun eraseType(context: Context, type: String): Int
fun seedIfNeeded(context: Context)           // §3.5.3, prefs-guarded
// kept, unchanged signatures: record(...) (wrapper), entries(), count(),
// renderTail(), eraseAll() (return widened per §3.6 — keep Boolean for
// the existing MainActivity call site; add eraseAllCount() beside it
// rather than breaking the caller)
```

**Call-site changes** (each is one to five lines, at the sites §1.5's
table names): Planner W-1 + gates §3.4.1/§3.4.2/§3.4.4; VoiceActions
W-2/W-5/W-7 + §3.4.3 clause; Chains W-3/W-6 + §3.4.3 clause;
A11yEngine W-4 (clickText call becomes `recordFlow`, clickExactText
gains the same); FeedbackStore W-10 mirror (one call in `add()` on
success); EngineService `seedIfNeeded()` beside `EventOutbox.init`;
MainActivity §3.5 rows. **Brain.kt** gains only the `learnedContext`
parameter (C-1's sibling): appended to the messages array as one extra
system message when non-empty.

**Explicitly not changed:** the file location, the v1 line format's
readability, EventOutbox (memory ≠ audit), FeedbackStore's own file
and face, Chains prefs (operational state stays there; LearnedStore
records the *decisions*), Prospects.

---

## 4. Proof design — on-device only

One new probe, following the house pattern exactly (Brain.runProbe /
Forge.runProbe are the templates): an object with `runProbe(context)`
that writes `probe/splitbrain.json` **write-ahead after every step**
via `ProbeSink.write`, each step `{step, ok, detail}`, `allOk` = every
step ok. Wiring, all of it existing seams: `ProbeReceiver` gains
`ACTION_SPLITBRAIN = "com.zachery.omnidevient.probe.SPLITBRAIN"`;
`ProbeDispatch` gains the long-probe branch (this probe can wait on a
hub worker — it belongs with BRAIN/CHAINS in the long set);
`Suite.RUNS` gains `"SPLITBRAIN" to "splitbrain.json"` after `BRAIN`;
MainActivity's developer-options list gains the entry beside the brain
proof's (`MainActivity.kt:877` pattern). The probe lives in
`src/brain/SplitBrainProbe.kt` and calls only public surfaces
(Planner, DeepQueue, LearnedStore, HubClient prefs seam) — a proof
that reaches into privates proves nothing about the shipped paths.

**Probe hygiene law for every step below:** fixtures use the reserved
key prefix `probe:` / phrase prefix `probephrase` so no fixture can
collide with a real memory or a real command; every step that writes
state restores or erases it in a `finally`; the probe never calls
`eraseAll()` on the real store (§4.4's backup method instead); the
probe never fires an ASK-class act.

### 4.1 (a) Reflex answers with the hub link down

**Method — the dead-port test pref (C-4's seam), chosen because it is
the only on-device method that takes the hub down without touching
anything else:** airplane mode would also kill the phone's other
radios and cannot be toggled by the app; killing the tunnel or the
hub is VM-side action, not an on-device proof; unprovisioning the
secret conflates LINK_DOWN with UNPROVISIONED. The seam repoints
*Omni's own client only* at a port where nothing listens, and the
heartbeat itself then proves the link is down — the proof uses the
being's real state machine as its instrument.

Steps:
1. `reflexBaseline` — with the link in its normal state,
   `Planner.execute(ctx, "tell me something true about the moon")`
   (the BRAIN probe's own routing phrase) returns a report whose
   `PlanResult.minds == ["REFLEX"]` and which contains no hub text.
   Records the baseline latency.
2. `linkDownForced` — write pref `hub_base_override =
   "http://127.0.0.1:9"` (port 9, discard — nothing on this phone
   serves it), `HubClient.stop(); HubClient.start(ctx)`, poll
   `BeingState.link` for up to 75 s (one heartbeat cycle + margin)
   until it is `LINK_DOWN`. **If it never leaves LIVE, the step
   fails** — the seam or the heart is broken, and the proof says so.
3. `reflexAnswersOffline` — the same Planner phrase again:
   `minds == ["REFLEX"]`, report non-empty, and — the load-bearing
   assertion — **no `PLAN`-adjacent hub traffic**: the step reads
   `EventOutbox.tail()` across the call and asserts no `BRAIN` Down
   record and no DeepQueue entry was created by this step (reflex
   success must not enqueue depth). Latency recorded; asserted
   `< 120 s` (generous against the 45 s budget + model variance —
   the budget itself is asserted in step 5).
4. `organAnswersOffline` — `Planner.execute(ctx, "what is the battery
   level")` → `minds == ["ORGAN"]`, result is the catalogue readback.
   (The organ tier never needed the network; the proof makes it a
   record, not an assumption.)
5. `reflexBudgetHonoured` — a `Brain.think(ctx, emptyList(),
   "Reply with exactly this one word: ONLINE", Brain.BUDGET_REFLEX)`
   call completes (Answered or an honest Down) in `< 60 s` wall.
6. `linkRestored` — **in `finally`:** clear the pref, stop/start the
   heart, poll up to 90 s for `BeingState.link == LIVE`. The probe
   fails overall if the being is left pointing at a dead port —
   restoring the link is part of the proof, not cleanup etiquette.

### 4.2 (b) Deep ask round-trips via the hub

Precondition, stated in the step's detail either way: a worker must
be honouring §2.5.3 on the VM side. The probe detects its absence
honestly (step 3's timeout) rather than simulating an answer —
**the probe never posts a job update itself**; a self-answered job
would prove the fold, not the tier.

Steps:
1. `deepClassify` — `Planner.classify("compare the two plans and tell
   me which I should choose, and why") == DEEP` and
   `Planner.classify("what is the capital of France") == REFLEX`
   (deterministic rules, no model, no network — this step is instant
   and isolates the classifier from everything downstream).
2. `deepEnqueueAndPost` — `Planner.execute(ctx, "ask claude: <a
   unique probe question containing a nonce, e.g. 'reply with the
   word <nonce>'>")`: report is the §2.4 queueing sentence;
   `DeepQueue.pending()` contains the entry; pump until the entry is
   `SENT` with a non-empty `jobId` (≤ 30 s — the post is one hub
   round-trip on a live link; if the link is down at proof time the
   step fails naming `BeingState.link`, it does not wait out §4.1's
   territory).
3. `deepAnswerReturns` — poll the queue fold every 10 s for up to
   **300 s** for the entry to reach `ANSWERED`, then assert:
   `BeingState.pendingDeep` (or its delivered bubble record in the
   outbox, `DEEP_ANSWER`) contains the nonce from the worker's answer
   and carries the `Muse, through the hub: ` label; the entry then
   folds to `DELIVERED` and a second pump does **not** re-surface it
   (pendingDeep stays null — say-it-once, proven). On timeout the
   step fails with detail `no worker answered job <jobId> in 300 s —
   the §2.5.3 contract is not being worked`, which is the truth the
   flip needs, in the record.
4. `deepQueueSurvivesRestart` — enqueue a second probe ask, do
   **not** pump, re-fold the queue from disk with a fresh read
   (`DeepQueue.pending()` after `HubClient.stop()` — process death
   is not simulated by killing the being mid-proof; the fold-from-disk
   read is the durability claim, and it is the same read the next
   real start performs), assert the entry is present and `QUEUED`;
   then pump it to `SENT` and leave it for the worker (its eventual
   answer surfacing later is correct behaviour, and the step says so
   in its detail).

### 4.3 (c) A learned correction changes behaviour on the second occurrence

Uses a harmless, reserved behaviour as the sacrificial target: the
probe phrase `probephrase battery dance` — a phrase that today routes
to REFLEX (unknown to organs, no DEEP marker) and after the fixture
correction must not.

Steps:
1. `correctionBaseline` — `Planner.execute(ctx, "probephrase battery
   dance")` → `minds == ["REFLEX"]` (the brain may answer anything;
   only the routing is asserted). Baseline outbox position marked.
2. `correctionRecorded` — `LearnedStore.recordCorrection(ctx,
   match="phrase", key="probephrase battery dance", suppress="brain",
   instead="", words="probe correction fixture — do not answer this
   phrase", source="PROBE", verified=true)`; readback:
   `correctionFor(...)` returns the entry.
3. `correctionSuppresses` — the same `Planner.execute` again →
   `minds == ["SUPPRESSED"]`, report contains `you told me` and the
   fixture's words, and **no new `BRAIN` EventOutbox record** exists
   past the baseline mark (the model was never consulted — suppression
   happened at the gate, not by asking the brain to behave).
4. `correctionErasureRestores` — `eraseWhere(key, atMs)` (§4.4's
   path) removes the fixture; `correctionFor(...)` is null. (Routing
   restoration is not re-executed against the live model — the null
   lookup *is* the gate's input, and step 1 already proved what the
   gate does with a null. This keeps the proof from depending on a
   second 20 s model turn to prove a lookup.)

### 4.4 (d) Memory erase works — per-entry, per-type, and all

The all-erase step uses **backup → erase → verify → restore**, because
`eraseAll()` on Zachary's real memory as a test fixture would destroy
the thing the feature exists to protect. The backup is the file's raw
bytes, taken and restored by the probe on-device; the restore is
verified by count and by a known-entry presence check, and a failed
restore fails the whole probe loudly (it is the one step whose failure
must never be quiet).

Steps:
1. `eraseOneFixture` — record two fixture outcomes with distinct
   `probe:` keys; `eraseWhere(keyA, atMsA)` returns **1**;
   `entries()` contains keyB and not keyA; `count()` delta is exactly
   1. (This is the Forge per-entry row's code path, §3.5.)
2. `eraseTypeFixture` — `eraseType("outcome")` is **not** run against
   the real store (his real outcomes are in it). Instead: the step
   records fixtures, snapshots `countByType()`, runs
   `eraseWhere` on each fixture (the per-entry path again), and
   asserts `renderList(ctx, "outcome", …)` no longer contains the
   fixture keys. `eraseType` itself is proven in step 3's sandbox:
   see below.
3. `eraseAllSandboxed` — (i) read the raw bytes of `learned.jsonl`
   (if absent, the step records one fixture first so the file
   exists); (ii) write those bytes to `learned.jsonl.probe-backup`
   in the same directory; (iii) `eraseAll()` → `count() == 0` and the
   file absent; (iv) **type-erase within the sandbox:** before
   restoring, record one fixture outcome + one fixture correction
   into the now-empty store, `eraseType("correction")` returns 1,
   the outcome remains, the correction is gone — `eraseType` proven
   on a store containing only fixtures; (v) delete the store file,
   restore the backup bytes to `learned.jsonl`, delete the backup;
   (vi) readback: `count()` equals the pre-step count and a sentinel
   (the newest pre-step entry's `atMs`) is present in `entries()`.
   Any exception in (iii)–(v) still attempts (v)'s restore in
   `finally` before the step records its failure.
4. `eraseReadbackOnFace` — `LearnedStore.count(ctx)` and
   `renderTail(ctx)` agree with the post-restore state (the same two
   calls the System-layer section makes at `MainActivity.kt:1098-1099`
   — the face's readback is the probe's last assertion, closing the
   apply → readback loop at the surface he actually uses).

### 4.5 Regression discipline

The flip touches the routing every other organ depends on, so the
build that implements this design runs the **full existing Suite**
(`Suite.RUNS`) plus SPLITBRAIN, and the design calls out the three
existing probes most likely to move: **BRAIN** (its
`plannerRoutesToBrain` step asserts an unmatched phrase's report is
non-empty and not a no-command answer — still true under tiering, and
now also assertable via `minds`; the step itself is not redesigned),
**VOICEACT** (its `unknownHonest` step accepts intent `"brain"` with a
non-empty result — a SUPPRESSED or DEEP-queued result must not be fed
to it; the probe's phrase `dance a little jig` matches no fixture and
no marker, so it stays REFLEX), and **CHAINS** (W-3 adds a LearnedStore
write inside `Chains.record()` — the chains proof's own assertions are
about chain results, but its `LEARN`-verb step counts store entries;
a count-sensitive assertion there must be read before the build, per
§1.5's table).

---

## 5. Build order for the implementer (dependencies, not a schedule)

1. **LearnedStore v2 mechanics** (§3.6–3.7: executor, typed writers,
   queries, trim, seed) — everything else reads or writes through it.
   Existing call sites compile untouched against the kept signatures.
2. **Writers** (W-2…W-10) — memory starts accumulating truthfully
   before any reader depends on it.
3. **DeepQueue + HubClient seam/hooks** (§2.5, C-3/C-4) — the queue
   exists before the Planner is taught to use it.
4. **Planner tiering + Brain budgets/DEEP:** (§2.2–2.4, C-1/C-2) —
   the flip itself, including the correction gate and flow preference
   (§3.4.1–3.4.2) and reflex context (§3.4.4).
5. **Surfacing** (C-5/C-6/C-7/C-8) — answers land in conversations.
6. **Face memory rows** (§3.5) — review/confirm/erase.
7. **SPLITBRAIN probe + Suite row** (§4), then the full Suite (§4.5).

**Open item the design deliberately leaves to Zachary, named once:**
the §2.5.3 worker. The phone side is fully specified and degrades
honestly without it, but the deep tier *answers* only when a worker —
his main Muse session working the board, or a future hub worker —
takes the contract on. That is an operational decision on the VM
side, not a code gap on the phone, and §4.2's proof will keep saying
so until it is taken.

---

*End of design. Files read in full for this document: `src/brain/Brain.kt`,
`src/brain/Planner.kt`, `src/core/LearnedStore.kt`, `src/core/EventOutbox.kt`,
`src/hub/HubClient.kt`, `src/chains/Chains.kt`, `src/forge/Forge.kt`,
`src/voice/VoiceActions.kt`, `src/feedback/FeedbackStore.kt`,
`src/board/JobBoard.kt`, `src/routines/Routines.kt`, `src/call/CallSession.kt`,
`src/core/State.kt`, `src/face/Prospects.kt`, `hub_server.py`,
`hub_client_v2.py`, `BRAIN-BENCHMARKS-2026-12-02.md`, `BRAIN-LOG-2026-12-02.md`;
call-site greps over `src/` for LearnedStore / Brain / Planner / HubClient;
targeted reads of `MainActivity.kt` (brain line, conversation send path,
Hands brain section, learned section), `A11yEngine.kt` (flow writer),
`EngineService.kt` (heart start, supervisor tick), `Suite.kt` /
`ProbeDispatch.kt` / `ProbeReceiver.kt` (probe pattern). No source files
were modified.*
