# Assist → Omni merge (Zachary's order 2026-12-25 14:00 CST)

One full-access easy-to-get-to main system. Ziggster Assist inside
Omnidevient, not separate. **All accessibility functions combined
into ONE accessibility service** — Omni already declares exactly one
(`door/OmniAccessibilityService`); Assist adds no second service, one
grant routes everything.

## Inventory
- Omni: `src/` 31 organ dirs (door, sense, voice, hands, brain,
  appsense, crown, toolbox…), manifest services incl. ONE
  AccessibilityService, OmniNotificationListener,
  OmniVoiceInteraction, AssistActivity (assistant role door).
- Assist: goal `ziggy-assist-system-utility-app`, live v3.9.2 APKs in
  goal files/, inventory 2026-11-18. No separate source tree found —
  APK + inventory are the mechanism record; decompile with pinned
  jadx 1.5.7/apktool 3.0.3 before deeper absorption.

## Function map (grade today)
| Assist function | Omni organ | Grade |
|---|---|---|
| Verification-code extraction tap-to-copy | assist/AssistCore + OmniNotificationListener | PARTIAL (core tested 10/10 host, phone proof owed) |
| Smart replies learned | assist/AssistCore.rankReplies | PARTIAL (ranking only; history store + intent push MISSING) |
| Screen-aware text-field context | door/OmniAccessibilityService + A11yAwareness | PARTIAL (exists, Assist parity unproven) |
| Termux error → fix | assist/AssistCore.termuxFix | PARTIAL (8 patterns, host-tested) |
| Shell autocorrect | assist/AssistCore.autocorrectShell | PARTIAL (host-tested; keyboard hook MISSING) |
| Gestures/macros IFTTT | hands/Gestures + chains + routines | PARTIAL |
| Notification stream/triggers | door/OmniNotificationListener + chains | PARTIAL |
| Voice speak-back/agent step | voice/SpeakBack, VoiceGate, AssistActivity | PARTIAL |
| Privilege ladder/installs | crown + shizuku + broker | PARTIAL (dedupe: Omni ladder wins) |
| Event outbox/heartbeat | engine/EngineService + exit-reason log | PARTIAL |

## Duplicates deduped
- Accessibility: ONE service (Omni's). Assist's unified a11y service
  folds in as event consumers, never a second declaration.
- Notification listener: Omni's only.
- Privilege ladder / Device Owner: Omni crown only (Assist held slot
  historically; crown already Omni's).
- Speak-back, heartbeat, outbox: Omni engine/voice only.

## First slice DONE 2026-12-25
`src/assist/AssistCore.kt` + `tests/AssistCoreTest.kt` (PASS 10/10),
wired into `tests/run-tests.sh`. Snapshot
`~/.nexus/rollback/2026-12-25-assist-merge/`. No install/HOME/crown/
grants. Grade PARTIAL — host proof caps here.

## Next slices
1. Wire AssistCore into OmniNotificationListener (code → tap-to-copy
   notification) + OmniAccessibilityService field context.
2. Decompile Assist v3.9.2 (pin gate), mechanism records per function.
3. Smart-reply history store + pushable-intent replies.
4. Keyboard autocorrect hook (Joker redo compartment).
5. On-phone differential vs Assist v3.9.2 → EXACT or named divergence;
   only then Assist app retires (his pick).

## Slice 2 DONE 2026-12-27 (staged, PARTIAL)
AssistShell wired: OmniNotificationListener -> code tap-to-copy
notification (AssistCopyReceiver, code never logged);
OmniAccessibilityService (ONE declared service, verified in APK
manifest) -> field-context consumer, in-memory, passwords skipped.
Host tests PASS (AssistCore 10/10), build GATE PASS,
build/omnidevient-v2.13.8.apk 38,911,435 B, UNINSTALLED.
Checklist: ~/workspace/your_files/omni-assist-differential-proof-checklist-2026-12-27.md
Install/grant = Zachary taps. Assist not retired.
