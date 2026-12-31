# HOUSE-BRAIN BENCH — AirLLM on this VM as Omni's deep-brain endpoint

Date: 2026-12-02 (~06:15–07:35 CST). Lane: VM-side only. No Omni source
edited, no phone changes, hub production behavior untouched.
Method: firsthand verification + measured runs on this VM, temperature 0,
same prompts to every route. Numbers below are measured, not published.

## Verdict (one line)

**Keep Muse (via the Muse session) as Omni's deep-brain primary.
The VM local route is NOT viable as primary and is only a weak fallback —
and AirLLM specifically is disqualified: 0.07 tok/s. If a local fallback is
wanted at all, it is the same small model run plainly (transformers,
~3–5 tok/s), behind the hub endpoint shape in §5. Separately: the hub's
configured LLM route is dead today (see §3) — the deep tier currently
works only because the Muse session itself answers through the
mailbox/job path, not through `/api/v1/llm/chat`.**

## 1. AirLLM state — verified firsthand

- **Installed: yes.** `~/workspace/integrated-base/llm/venv/` —
  airllm 4.0.1, torch 2.15.0+cpu, transformers 5.25.0, accelerate 1.16.0.
  Import-verified again in this lane (`import airllm, torch, transformers`
  OK). The earlier daily-log claim "installed + verified 2026-12-02" is
  TRUE for the library.
- **Serves an HTTP API: no.** AirLLM is a Python library, not a server.
  Nothing was listening for it; no wrapper exists on this box.
- **Models: none were downloaded** (the integrated-base README says so,
  and the disk agreed). The HuggingFace cache held only
  Qwen/Qwen2.5-0.5B-Instruct *tokenizer/config files* plus three stale
  `.incomplete` weight shards (860 MB + 730 MB + 128 MB, timestamps
  05:26–05:49 CST) — an earlier download attempt that never finished.
  For this bench the weights were completed firsthand:
  `model.safetensors` = 988,097,824 bytes exactly, via resumable
  HTTP-Range download (urllib; the HF snapshot downloader stalled
  through the proxy, and `/tmp` is a 512 MB tmpfs that filled and killed
  the first attempts — scratch moved to `~/workspace/sets/scratch/house-brain-scratch/`).
- Model used for the bench: **Qwen2.5-0.5B-Instruct (bf16)** — chosen
  because it is the only size class this VM can hold beside the hub with
  margin, and it is the model someone had already started fetching.
  AirLLM's design point (70B-class in a few GB) is irrelevant here: a
  bigger model only makes its per-token layer streaming slower.

VM during the bench: 4 visible cores throttled to **1.5 shared vCPUs**,
~7.7 GB RAM total (~2.1–3.0 GB available), load average 4–10 (other
lanes active — these are working-load numbers, the condition a house
brain would actually serve under). All local runs: 2 torch threads,
nice 10, so the hub kept its share (hub answered in 3–6 ms throughout).

## 2. Measured — local routes (Qwen2.5-0.5B-Instruct, temp 0, ≤80 out tokens)

| Route | Load | TTFT (reasoning) | Decode | Wall for 80 tok | Peak RSS |
|---|---|---|---|---|---|
| **AirLLM 4.0.1** (layer streaming) | 42.1 s (incl. one-time layer split, +943 MB on disk) | **22.9 s** | **0.07 tok/s** | **1,082.9 s (~18 min)** | 709 MB |
| transformers plain (same venv, same weights, fully resident) | 13.9 s | 2.9 s | **5.4 tok/s** (reasoning), 3.0 tok/s (conversation) | 17.5 s / 26.4 s | 1,372 MB |

- AirLLM was timeboxed at 1,500 s: it finished exactly one prompt
  (reasoning) and was killed during the second. At ~14 s per token, a
  normal 150-token deep answer would take ~35 minutes. **That is the
  wall, measured — not a tuning problem.** Layer streaming re-reads and
  re-materializes every layer for every token; on a throttled shared
  CPU that trade (RAM for speed) collapses.
- Plain transformers on identical weights is ~45–75× faster and still
  slow in absolute terms. One plain run (knowledge prompt) degraded to
  0.19 tok/s / 305 s wall — host contention from parallel lanes, not
  the model; the two clean runs (3.0–5.4 tok/s) are the governing
  numbers, and even they mean ~30–60 s for a full deep answer.
- RAM is **not** the wall for a 0.5B: 0.7 GB (AirLLM) / 1.4 GB (plain).
  CPU is the wall. A 1.5–3B model plain would fit RAM-wise (~2–4 GB)
  but decode proportionally slower (~1–2 tok/s class) — still not a
  deep brain, and it would squeeze the hub's headroom.

## 3. Measured — hub-to-Muse route

- Hub itself healthy: `GET /status` → 200 (4 nodes, v2.3).
- **`POST /api/v1/llm/chat` → 502 in 10–20 ms, both test prompts.**
  Cause, from `hub_server.py` read firsthand: the route proxies to
  `HUB_LLM_UPSTREAM` (default `http://127.0.0.1:8080`, no override in
  `run_hub.sh`/service) and **nothing listens on 8080**
  (`ConnectionRefusedError`; `ss -tln` shows only 5901/6080/8443/5037).
  So the hub's API-shaped deep route has been dead-ended at a missing
  upstream — today the deep tier's real path is the Muse session
  answering via hub mailbox/jobs, whose latency is agent-turn scale
  (minutes, human-in-loop class), not API seconds. There is no honest
  API latency to quote for Muse from inside this VM; what can be
  stated: when Muse answers, a comparable reply is generated in
  seconds of model time, and the quality gap below is decisive.

## 4. Quality spot-check — same 3 prompts, plainly judged

Local answers are the plain-transformers run (identical weights to the
AirLLM run; AirLLM's one completed answer was lost when the timebox
killed the process before it wrote results — noted, not hidden).
Muse answers are the Muse route's own output for the same prompts.

**P1 — Reasoning:** *"Packs of 6 for $4, packs of 10 for $6. Cheapest way
to buy exactly 46 pencils, and the cost?"*
- Local 0.5B: spent all 80 tokens setting up floor division, never
  reached an answer. **Fail (incomplete).**
- Muse: four 10-packs + one 6-pack = 46 pencils, **$28** (the only
  other exact fit, 1×10 + 6×6, costs $30). **Correct, complete.**

**P2 — Conversation:** *"Tired, hands hurt, still want one useful thing
done tonight — what should I do? Two or three sentences."*
- Local 0.5B: generic wellness list (stretch, sleep, eat well,
  meditate); ignores the hands, never picks the one thing. **Weak.**
- Muse: pick the smallest completable thing and do it by voice —
  e.g. dictate tomorrow's single priority as a voice note, then stop;
  hands rest, day still ends with a win. **Useful, personal.**

**P3 — Knowledge:** *"Why is the sky blue, for a smart 10-year-old,
two or three sentences."*
- Local 0.5B: "reflects sunlight… water vapor scatters blue light" —
  mechanism garbled/wrong. **Incorrect.**
- Muse: sunlight is scattered by air molecules, blue scatters far
  more than other colors (Rayleigh), so blue reaches your eyes from
  every direction. **Correct.**

Judgment: at 0.5B the local model is not a deep brain at any speed —
it fails arithmetic word problems, gives boilerplate for personal
context, and gets basic science wrong. Muse wins quality outright;
the local route's only honest selling points are offline operation and
zero marginal cost.

## 5. Wiring recommendation (ready step — NOT applied in this lane)

**Primary: Muse. Fallback (optional): local plain-transformers server.**
AirLLM: do not wire, in any position.

If Zachary wants the offline fallback wired, it is a pure hub-side
config + one small service, no Omni/phone change:

1. A tiny stdlib/venv HTTP server on the VM exposing the OpenAI shape
   the hub already expects:
   `POST /v1/chat/completions` on `127.0.0.1:8080`
   body `{model, messages[], max_tokens, temperature}` →
   `{choices:[{message:{role:"assistant", content}}], usage:{...}}`.
   Implementation sketch: the bench's `bench_plain.py` engine
   (transformers, Qwen2.5-0.5B-Instruct, temp passthrough, 2 threads)
   behind `http.server`, model kept resident, one request at a time
   (a lock — concurrent requests would thrash the shared CPU).
   Files/weights already on disk: `~/workspace/sets/scratch/house-brain-scratch/`
   (bench scripts + `qwen/model.safetensors`, 988,097,824 B).
2. Point the hub at it — env only, in `run_hub.sh`'s launch env:
   `HUB_LLM_UPSTREAM=http://127.0.0.1:8080` (that is already the
   default; if the server binds 8080, **zero hub change is needed** —
   `/api/v1/llm/chat` starts proxying the moment something listens).
   `HUB_LLM_UPSTREAM_TIMEOUT` should rise from 100 s to ~300 s for
   local-generation walls (§2).
3. Routing policy for the build lane: deep asks go to Muse first;
   the local endpoint is used only when the Muse route is
   unreachable or Zachary explicitly asks for offline. Never silently
   substitute local answers for deep asks — §4 is why.
4. Guardrails if ever run as a service: cap it at 2 threads / nice 10
   (as benched), keep the 0.5B size class (larger starves the hub),
   and expect 3–5 tok/s on a quiet box, less under load.

Expected effect of wiring the fallback: Omni gains an always-on,
offline, free — but shallow — answerer for simple prompts when Muse
is unreachable. It does not gain a second deep brain. The VM cannot
host one: 1.5 shared vCPUs is the hard wall, and AirLLM's streaming
makes it ~50× worse, not better.

## Appendix — evidence on disk

- Bench scripts + raw results: `~/workspace/sets/scratch/house-brain-scratch/`
  (`bench.py` AirLLM, `bench_plain.py`, `results_plain.json`,
  `dl_chunk.py` resumable fetcher).
- AirLLM run line, verbatim: `LOAD_S 42.1 RSS_MB 549` /
  `reasoning: ttft=22.85s wall=1082.91s out=80 decode=0.07tok/s rss=709MB`
  (run then killed at the 1,500 s timebox during prompt 2).
- Hub timings: `/status` 200; `/api/v1/llm/chat` 502 at 10 ms and 20 ms
  (`upstream unreachable: ConnectionRefusedError`, upstream
  `http://127.0.0.1:8080`).
- Hub unharmed throughout: unauthenticated `/status` probes answered
  401 in 3–6 ms during both local runs.
- Phone-side comparison already on record (context, not re-measured):
  the S24's Ollama qwen2.5-coder:1.5b does 4.9–7.0 tok/s decode warm —
  the phone's silicon outruns this VM, which is why heavy local
  inference belongs there first (integrated-base `llm/README.md`).
