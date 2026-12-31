# Day 3 — F5 console behind the hidden gate proof

Build under test: v0.3.3 (versionCode 30), CONSOLE probe,
console.json, 2026-11-25 22:2x CST.

## The gate

The console face (ConsoleActivity) is not exported and has no
button anywhere on the face — by design (Q46). It opens only from
the main face's hidden gate: five taps on the title inside 3 s.
The dashboard states this in plain text ("The console is behind
its hidden gate… there is no button for it") so the absence is
honest, not a dead end.

## The engine

One registry (ConsoleEngine, 17 commands) powers the console face
and this probe, so the proof exercises exactly what the face can
do. Probe script results, verbatim from console.json:

- `help` — lists all 17 commands with usages.
- `id` — `exit=0 uid=2000(shell) gid=2000(shell) groups=…` through
  the being's own broker.
- `get global omnidevient_tweak_probe` — `exit=0 … = null` (the
  F2 proof key, correctly unset after its cycle reverted).
- `state` — every organ's true state, read from OrganState.
- `bogus-command` — `unknown command: bogus-command — type 'help'`
  (plain error, recovery named — F6 shape).

The registry also carries every organ probe as a command
(probe-e3/e2/door/voice/pipe/hands/gest/routines/editor/dash/
powers/console) and `sh <command…>` for raw broker shell with the
exit code and output shown.

## Verdict

**PROVEN** for the engine and its command set. The gate gesture
itself is exercised in the skin interaction sweep (or recorded
UNEXERCISED there with its reason — see DAY3-SKIN-PROOF.md).
