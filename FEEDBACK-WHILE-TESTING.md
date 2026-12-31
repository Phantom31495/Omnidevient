# Omnidevient — Feedback While Testing

**Requirement added:** 2026-11-29, by Zachary's order (moved from the checkers test chat): "Let have feedback inputs while testing for greater updates and insights while working" — applied to Omni the same as checkers.

This is part of the Omni process, not a one-off. Feedback is collected WHILE testing, not after, so it can shape updates while the work is still in motion.

## The loop

1. Zachary tests Omnidevient — v1.0.2 live now; v2.0.0 Dream State when it is installed/proven after his Shizuku+ Start tap (that tap is NOT done; do not treat it as done).
2. He records feedback as he goes, in either input below. Tap ratings first — his hands hurt, tapping beats typing. Words boxes are optional, in his own words.
3. When he says **"feedback done"** in the Omni side chat, Muse in that chat:
   - reads ALL feedback saved in the in-chat editor (and any in-app feedback list exported / copied from the app),
   - turns it into concrete updates to Omnidevient,
   - reports back the insights his testing produced — what works, what's broken, what to change first — before / alongside making those updates,
   - then further rounds continue the same way.
4. No round is closed from one screen or one entry point alone (device-smoke law). Feedback about a part is checked against that part's actual on-device behaviour before a fix is claimed.

## Input 1 — In-chat structured feedback editor (live)

Presented in the Omni side chat ("Omni — Omnidevient"). Saves as he goes via the widget state bridge.

Tap ratings (Works well / Okay / Problem / Not tested yet) for each part:
- Voice
- Accessibility engine
- System manager
- Face / UI
- Shutoff
- Broker / privilege
- Hub link

His-words boxes:
- What works best
- Biggest problem
- Most-wanted change
- Ideas while using it

## Input 2 — In-app feedback input (specified, to build with next Omni update)

Consistent with Omni's existing design and gates — no dead controls, every control bound to a real function:

- A **Feedback** entry on the Face / main layer and in the SYSTEM layer, opening a panel inside Omnidevient.
- In the panel: pick a part (same seven parts as above), pick a kind (Works well / Problem / Idea / Change I want), tap a rating, and an optional words box.
- Each entry is appended to a running local list stored with Omni's existing EventOutbox pattern (JSONL, on-device), timestamped, with a **Copy all** / export action so nothing is lost mid-test and it can be handed to Muse in the Omni chat.
- No new permissions, no network send on its own, no change to Q3 response-mode weights, no H4 real-display dispatch, and no Device Owner / crown action — feedback is a sense/input organ only, like the existing outbox.
- Build gate: this in-app panel ships only with a normal phone build + apk-preflight + apk-build-gate + device smoke across face + service, same as every Omni release. It is NOT claimed built or installed until that proof exists. Current status: **specified here, not yet built into v1.0.2 / v2.0.0.**

## Scope / compartment

This requirement lives in the Omni project only. It does not merge with the checkers feedback — each product's feedback stays in its own chat and its own project documents.
