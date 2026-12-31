# Create My Widget — QUEUED (2026-12-22)

Zachary's tap, 2026-12-21 00:09 CST (Omni chat): "Queue it — add Create My Widget to the Omni parity list and the Gemini Part 2 questions." The reply hit the weekly usage limit; filed 2026-12-22 morning. Seed note: `~/workspace/proactivity/2026-12-17-create-my-widget/create-my-widget-omni-parity-2026-12-17.md`.

## Parity-list entry
- **Function:** Build a home-screen widget from a plain-language description, live-bound to granted data (Gmail / Calendar / Search / system settings).
- **Source exemplar:** Google Create My Widget (Gemini Intelligence; Pixel 10 / motorola signature 27 / Galaxy S26-class gate — S24 excluded, verified 2026-12-17).
- **House state:** Viewpoint layer + live categories + Gmail/Calendar connectors exist on Merlin's side; no prompt→widget organ in Omni. Nothing built.
- **Grade: DESIGN-ONLY** (seed note + this queue entry; no mechanism extracted, no code). Counts as a miss until mechanism + on-phone parity proof.
- **Exact reformat:** Prompt → viewpoint selection → declarative widget spec (layout + data bindings) stored inspectable/versioned in the Part 1 SQL registry → Compose render on Omni's face, preview before apply, readback after. Generated widget reads only granted scopes; no unseen actions.
- **Parity proof (filed before code):** Describe a trip-dashboard / countdown widget in plain words on the S24; widget appears with current values (readback vs source), refresh semantics stated, out-of-scope data refused visibly, spec editable in registry and re-renders.

## Gemini Part 2 questions (queued with this entry)
1. Widget spec format: declarative layout + data bindings (Gmail/Calendar/Search/system) Omni can render in Compose and re-bind live — schema?
2. Generation route: on-device model tier vs Gemini relay, with prompt + spec in the SQL registry (inspectable, editable, versioned, not black-box)?
3. Refresh semantics: pull-on-open vs scheduled, battery cost, readback proof of current values?
4. Safety: scope grants per widget; no action fires unseen (grayscale standard: click does the thing, visibly)?

Note: Blueprint Part 2 + Master Index (Parts 1–10) arrived by relay 2026-12-21, so these questions now go in the reply to that delivery, alongside the Everything Estate Part 1 placeholder gap. Draft: `~/workspace/proactivity/2026-12-22-create-my-widget-queued/gemini-relay-reply-draft-2026-12-22.md`.
