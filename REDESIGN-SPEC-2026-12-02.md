# Omnidevient — Brain + Full Redesign Spec (2026-12-02, live voice call)

Zachary's orders this call, in order given:

1. **No repetition.** "Why does Omnidevient keep repeating back to me?" — the echo/confirm-back behavior is wrong at every level: no voice parroting, no repetitive UI/status loops. Say/do a thing once, then be quiet.

2. **Put the brain inside it.** The on-device LLM brain goes into Omnidevient as its primary mind (foundation Q7: when Muse is unreachable, it does nearly everything alone). Benchmark-first on the S24 per the plan of record; local inference, works with the network down.

3. **Redesign the complete UI setup — completely differently.** His words: "I want it completely done differently. The dashboard's wrong, the commands layer is wrong. The way it repeats itself is wrong. I just want it to function slightly different."
   - A change of FUNCTIONING, not cosmetics. The dashboard model and the commands-layer model are both rejected — rethought from zero.
   - Brain-led interaction: he intends, Omnidevient understands and acts — no dashboard of controls to scan, no command layer to fight.
   - The proven organs/capabilities stay underneath; the Forge's real apply→readback functions stay available, but not as the front door.

4. **Contextual elements + algorithmic prospect-filling (03:51 CST, verbatim):** "Every needed UI element is to be CONTEXTUAL, and use algorithmic prospects to fill inputs — like sliders, multiple switches/on-offs — and use your most creative design and the technology you're built upon to make me feel understandable [understood]."

## Design law derived from order 4

1. **Contextual surfaces:** controls appear because of current context (screen, task, time, device state, his intent). The brain decides what is relevant now and presents only that.
2. **Algorithmic prospect-filling:** inputs arrive PRE-FILLED with the system's best inferred values — sliders at predicted positions, switches pre-toggled to predicted states, grouped multi-switch panels generated from context. He adjusts or confirms instead of entering from zero. Every prospect is visibly a suggestion (easy one-tap undo/override), never silently committed where it matters.
3. **Creative, native-feeling design:** full Android/Compose-era capability — dynamic layout generated at runtime from context, smooth transitions as surfaces morph between contexts, glanceable hierarchy, big touch targets (his hands hurt — taps and drags only, minimal typing).
4. **Felt understanding is the acceptance test:** the UI succeeds when Zachary feels understood — it anticipates, speaks his language, never echoes/repeats him back, and shows its reasoning only as quiet confidence (the pre-filled values themselves), not chatter.

## How the build conforms (v2.5.0, builder's record)

- **Talk is the front door** (orders 2–3): intent → brain/organs → one answer. Dashboard and commands layers are abolished as surfaces; their proven functions live behind the brain and in the Hands workbench (brain controls, Forge, system manager, jobs board, settings pages, developer options, console).
- **The "For right now" strip** (order 4): between the conversation and the input row, the being renders prospect controls generated at that moment by `src/face/Prospects.kt` from live context — time of day, battery, storage, current setting values read from the device, his learned successful actions (LearnedStore). Shipping prospects: screen-timeout slider, font-scale slider, night-mode switch, immersive switch, grayscale switch, cache-trim action when storage is tight. Each arrives set to the CURRENT value with the suggested value named on its face; moving it applies through the same verified organ paths as the Forge (apply → settled readback); every applied prospect carries **Undo** (exact prior value, same path back).
- **Morphing, not looping:** the strip's container animates layout changes (LayoutTransition) and regenerates on resume, on state change, and after actions — never on a timer. What is not relevant now is absent, not greyed.
- **Quiet confidence:** no card explains itself at length; the pre-filled value IS the reasoning. Nothing repeats his words or restates state in loops.

## What changed because of order 4

Before order 4 the redesign was Talk (conversation) + Hands (workbench) — brain-led, but the Talk surface itself was static. Order 4 made the surface itself alive: the prospect engine and the "For right now" strip were added, and "he confirms/adjusts" replaced "he navigates/enters" as the primary interaction verb outside the conversation. Hands is unchanged by order 4 — the deliberate, complete toolbox; prospects are the contextual, partial, everyday surface.

## Standing constraints carried in

- Human-centered design (AGENTS.md): readable, touchable, comfortable, attention-aware.
- Product standard: Developer Options screen, in-app console, GODMODE layer, all tunables configurable via UI, first-run onboarding, human-readable errors.
- Study-before-code law; builds on the phone; apk-build-gate + apk-preflight; proofs on-device only (held with reason if a proof cannot run).
