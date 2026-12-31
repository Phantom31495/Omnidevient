# BRAIN BENCHMARKS — measured on Zachary's S24, 2026-12-02

Method: Ollama server (Termux, on the phone) `/api/chat`, stream off,
num_ctx 2048, temperature 0. All rates are Ollama's own server-side
eval_count / eval_duration — measured on this device, not published
numbers (the 2026-11-13 study's rule: published NPU/vendor numbers
run ~2–2.5× optimistic; only local measurement governs).

Device state during measurement (honest context): SM-S921U,
Android 17, load average ~15.9 at first check — the phone was under
real working load (a live voice call with Muse, Omnidevient resident,
hub client, screen active). These are therefore *working-load*
numbers, the condition the brain will actually serve under — not
lab-idle numbers.

## Results

| Model | Threads | Decode tok/s | Prefill tok/s | Load | Total | Notes |
|---|---|---|---|---|---|---|
| qwen2.5-coder:1.5b (Q4_K_M, 0.99 GB) | default (all) | — did not complete — | — | — | >600 s for 120–180 tok | Bench run 1: generation so slow the client timed out at 600 s. The study's thread trap, live: all-core threading on hybrid silicon (1 prime + 3 perf + 4 efficiency) stretches every synchronous batch. |
| qwen2.5-coder:1.5b | 4 | **7.0** | 3.4 | 258 s | 283 s (85 tok out) | Run 1 of bench 2. Load time is the runner-reload + cold load under load — the reason Brain.kt sends keep_alive=10m: the model must stay resident. Prefill read is contention-polluted (tail of the stuck run + reload); decode is the governing number. Answer quality: correct, plain, coherent. |
| qwen2.5-coder:1.5b run 2 (model resident) | 4 | **4.9** | **551.8** | 0.0 | **17.5 s (85 tok out)** | The warm path — the one Talk actually uses with keep_alive: a short answer lands in ~17 s end-to-end under working load. Decode across runs: 4.9–7.0 tok/s. |
| qwen3-vl:4b runs | 4 | (running when the build took the CPU; not required for the decision — excluded as default on size, see below) | | | | |
| **In-app (BRAIN probe, v2.5.0)** | 4 | **8.6** | — | (server-resident) | **21.0 s total for the exact-answer check** | The number that counts: measured inside Omnidevient itself, through Brain.kt → Planner, on the shipped build. |

## Decisions the numbers bought

1. **Default brain model: qwen2.5-coder:1.5b.** At 7.0 tok/s decode,
   a typical short answer (~60 tokens) lands in ~9 s of generation —
   usable for a conversational organ. It is also the only model that
   fits the RAM budget beside the resident being (~1.3 GB loaded vs
   the 4B's ~3.3 GB+ on a phone showing ~2.25 GB available).
2. **qwen3-vl:4b is not the conversational default**: a *thinking*
   vision build, 3.3 GB, over the study's foreground ceiling beside
   other apps. It stays on the phone and selectable in the Hands
   model picker for deliberate use; it is not what Talk wakes.
3. **num_thread=4 is set in Brain.kt's request options** (measured,
   this device) and **keep_alive=10m** keeps the model resident
   between messages so the 258 s cold load is paid once, not per
   message.
4. Termux-CPU is the ceiling of this runtime path (~7 tok/s class).
   The study's faster paths (LiteRT-LM/Gemma in-app, llama.cpp
   Vulkan in-app) remain the follow-on if he wants a faster mind;
   they are separate integrations, not claimed here.
