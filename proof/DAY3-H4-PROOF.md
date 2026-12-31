# Day 3 — H4 gesture compiler proof

Build under test: v0.3.2 (versionCode 29). GEST probe, gestures.json,
2026-11-25 22:13 CST, hands display 64 (shell mode).

## Compiler (validate before dispatch, chunk to the AOSP caps)

| Plan | Strokes | Total ms | Chunks | Validate |
|---|---|---|---|---|
| tap | 1 | 60 | 1 | OK |
| doubleTap | 2 | 190 | 1 | OK |
| longPress | 1 | 600 | 1 | OK |
| scrollDown | 1 | 320 | 1 | OK |
| stress45 (deliberately oversized) | 45 | 4480 | **3** | OK |
| invalidNegative (negative point bounds) | 1 | 100 | 1 | **rejected: "negative point bounds"** |

Chunking respects ≤20 strokes and ≤60 s span per chunk (stress45 → 3
chunks); invalid plans are refused before any dispatch.

## Verified dispatch — own display (the H1 workplace)

scrollDown on MP Manager's surface via the broker `input -d` lane:
- transport=BROKER_INPUT, strokes=1, allExit0=true
- **verification by fused re-read, not by dispatch return:** the
  content signature changed — ink 0.0528 → 0.0755 and the OCR'd file
  listing scrolled (new rows "Pictures", "Podcasts",
  "QuestSync-Mailbox", "QuestSync-Outbox" entered the read).
  ok=true on content change, the designed evidence.

## Real-display path (D1 dispatchGesture)

- Probe result: **GATED_NO_WORD** — "his word for the real screen has
  not been given; nothing dispatched." The gate held; his real screen
  was not touched.
- The callback-verified dispatch code (GestureResultCallback
  onCompleted/onCancelled per chunk, never accepted==executed) is
  fitted but **UNPROVEN by design**: it cannot run until he gives the
  word for the real screen (Q23). Recorded as such, not claimed.

## Inbound vocabulary

Touch classifier fixtures: tapSeq→tap, longSeq→longPress,
swipeUpSeq→swipeUp (all correct). Live inbound counts from the D1
event stream at probe time: windowChanged=48, inboundScroll=94,
inboundTap=14.

## Verdict

**PROVEN** for the compiler and the own-display verified dispatch.
The real-display D1 path is fitted and correctly gated — UNPROVEN
until his word, by design.
