# Day 3 — H5 block routines proof

Build under test: v0.3.3 (versionCode 30), ROUTINES probe,
routines.json, 2026-11-25 22:2x CST (re-run green on the same code
path at 22:33). The engine (src/routines/Routines.kt) is new code —
TRULY ZERO. Queue, dead-letter shelf, flags, and routine log are
files in the app's own storage; no state lives only in the process.

## The proof run, assertion by assertion

| Check | Result |
|---|---|
| Idempotent enqueue — same key twice | `idempotentSameEntry=true`, `queueSizeAfterDoubleEnqueue=1` |
| Demo routine (TRIGGER → LOG → SET_FLAG) drains | `demoState=DONE`, `flagDemoRan=yes`, `logLines=1` |
| CONDITION block (FLAG_EQUALS demoRan=yes) gates an action | `condState=DONE` |
| FAIL_ONCE action | first drain `RETRY`, second drain `DONE` |
| FAIL_ALWAYS action | after 3 attempts: `doomedStillQueued=false`, `deadShelfSize=1`, `deadReason="injected permanent failure"` |
| APPROVAL block parks the entry | `gatedParkedState=AWAITING_APPROVAL` |
| Approve once | `approveFirst=APPROVED`, entry resumes → `gatedAfterApprove=DONE` |
| Approve the same entry again | `approveSecond=ALREADY_CONSUMED` (exactly-once) |
| Expiring approval (1 s deadline, never approved) | shelved on the next drain: `expiringStillQueued=false`, `deadShelfAfterExpiry=2`, `expiryReason=APPROVAL_EXPIRED` |

## Verdict

**PROVEN.** Durable idempotent queue, retry-with-cap, dead-letter
shelf with reasons, and the expiring exactly-once approval lifecycle
all behave as designed on the device.
